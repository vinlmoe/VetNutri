package fr.vetbrain.vetnutri_mp.DataBase

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.TypeConverters
import androidx.room.useReaderConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import fr.vetbrain.vetnutri_mp.DaosApplication
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.DatabaseChangeNotifier
import fr.vetbrain.vetnutri_mp.Utils.DatabaseChangeNotifier.ChangeType
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withContext

/** Version du schéma Room ; à incrémenter avec chaque nouvelle migration. */
const val DATABASE_SCHEMA_VERSION = 45

/** Base Room des applications installées (Android, iOS, desktop) : entités et DAO. */
@Database(
        entities =
                [
                        AnimalEntity::class,
                        ConsultationEntity::class,
                        WeightEntity::class,
                        RationEntity::class,
                        AlimentRationEntity::class,
                        RecetteEntity::class,
                        AlimentRecetteEntity::class,
                        EspeceAlimentEntity::class,
                        IndicationAlimentEntity::class,
                        SupplementalVariableEntity::class,
                        FoodEntity::class,
                        NutrientValueEntity::class,
                        BiblioRefEntity::class,
                        AlimentBiblioRefEntity::class,
                        EquationEntity::class,
                        ConsultationKeywordEntity::class,
                        ReferenceEvEntity::class,
                        ReferenceEvEquationEntity::class,
                        ReferenceEvCoefficientEntity::class,
                        ReferenceEvNutrientEntity::class,
                        ExamGradingRuleEntity::class,
                        ExamGradeEntity::class,
                        HtmlSectionEntity::class,
                        HtmlSectionLibraryEntity::class,
                        CustomNutrientEntity::class,
                        EnergyPerSpeciesEntity::class,
                        RationSupplementalVariableEntity::class,
                        MultiRationExplorationEntity::class,
                        WeightForecastLogEntity::class,
                        // Tables locales de la synchronisation (jamais envoyées au serveur)
                        SyncStateEntity::class,
                        SyncPendingEntity::class,
                        SyncRowMetaEntity::class,
                        SyncConflictEntity::class,
                        SyncInboxEntity::class,
                        SyncSentEntity::class],
        version = DATABASE_SCHEMA_VERSION,
        exportSchema = true
)
@TypeConverters(Converters::class)
@ConstructedBy(AppDatabaseConstructor::class)
abstract class AppDatabase : RoomDatabase(), DaosApplication {
    /** Lectures que les dépôts de cette base lancent d'eux-mêmes (`RoomRepositories`). */
    val lectures: Job = SupervisorJob()

    /** Fiches de patients changées par la synchronisation depuis l'ouverture de cette base. */
    val receptions = JournalReceptions()

    /** Ce que la dernière sauvegarde automatique contient déjà ; null pour une base ouverte sans [getRoomDatabase]. */
    var memoireDeSauvegarde: TemoinDeCopie? = null
        internal set

    /**
     * Arrête les [lectures], attend leur fin, puis ferme la base. Fermer pendant une lecture fait planter
     * SQLite (SIGSEGV) et le programme : ne pas appeler `close()` sur une base dont des dépôts se servent.
     */
    suspend fun fermer() = withContext(NonCancellable) {
        lectures.cancelAndJoin()
        close()
    }

    abstract override fun foodDao(): FoodDao
    abstract override fun animalDao(): AnimalDao
    abstract override fun consultationDao(): ConsultationDao
    abstract override fun recipeDao(): RecipeDao
    abstract override fun nutrientValueDao(): NutrientValueDao
    abstract override fun customNutrientDao(): CustomNutrientDao
    abstract override fun biblioRefDao(): BiblioRefDao
    abstract override fun alimentBiblioRefDao(): AlimentBiblioRefDao
    abstract override fun equationDao(): EquationDao
    abstract override fun referenceEvDao(): ReferenceEvDao
    abstract override fun htmlSectionDao(): HtmlSectionDao
    abstract override fun examGradingDao(): ExamGradingDao
    abstract override fun energyPerSpeciesDao(): EnergyPerSpeciesDao
    abstract override fun multiRationExplorationDao(): MultiRationExplorationDao
    abstract override fun weightForecastLogDao(): WeightForecastLogDao

    companion object {
        const val DATABASE_NAME = "vetnutri.db"
    }
}

/** Constructeur de la base ; Room génère l'implémentation de chaque plateforme. */
@Suppress("NO_ACTUAL_FOR_EXPECT")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}

/**
 * Ouvre la base du fichier [dbPath] : sauvegarde, contrôle du fichier, puis migrations, hors du thread
 * de l'interface. Une base qui ne s'ouvre pas est mise de côté, jamais effacée, et une base vide la
 * remplace.
 */
suspend fun getRoomDatabase(builder: RoomDatabase.Builder<AppDatabase>, dbPath: String): AppDatabase =
        withContext(AppDispatchers.IO) {
            val memoire = TemoinDeCopie(dbPath, "sauvegarde")
            openRoomDatabase(builder, dbPath, memoire).also { it.memoireDeSauvegarde = memoire }
        }

private suspend fun openRoomDatabase(
        builder: RoomDatabase.Builder<AppDatabase>,
        dbPath: String,
        memoire: TemoinDeCopie
): AppDatabase {
    // « Réinitialiser » demandé sur un téléphone ou une tablette au lancement précédent
    appliquerMiseDeCoteDemandee(dbPath)
    // Base créée par une version plus récente (ou retour sur une branche plus ancienne) : la mettre
    // de côté AVANT la sauvegarde .bak et l'ouverture Room, pour ne jamais la perdre.
    val sauvegarde = memoire.copieAJour()
    val echange = protectDatabaseAgainstVersionChange(dbPath, DATABASE_SCHEMA_VERSION)
    if (echange != null) DatabaseChangeNotifier.notifyChange(ChangeType.DATABASE_VERSION_UPDATED, echange)
    backupDatabaseFiles(dbPath)

    // Room ouvre la connexion de façon paresseuse : valider explicitement le fichier ici afin que
    // la récupération ait lieu avant que la première requête DAO ne sorte de cette fonction.
    if (!isDatabaseReadable(dbPath)) {
        rotateCorruptDatabaseFiles(dbPath)
        DatabaseChangeNotifier.notifyChange(
                ChangeType.DATABASE_CORRUPTION_DETECTED,
                "Le fichier SQLite est illisible et a été préservé sous .corrupt"
        )
    } else if (echange == null && sauvegarde != null) {
        // Ces contrôles ont seulement versé le WAL dans la base : le fichier a changé, pas son contenu
        memoire.etat()?.let { memoire.noter(it, sauvegarde) }
    }

    // Pas de `fallbackToDestructiveMigration` : un échec est traité ci-dessous, sans rien effacer.
    val configuration = builder.setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addMigrations(*MIGRATIONS)
            .addCallback(SuiviSynchronisation.callback)
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(AppDispatchers.IO)
    var ouverte: AppDatabase? = null
    return try {
        // Room n'ouvre la base (et ne lance les migrations) qu'à la première requête : l'ouvrir ici
        // pour qu'un échec de migration soit traité par ce catch, et non par l'écran de démarrage.
        configuration.build().also { base ->
            ouverte = base
            base.useReaderConnection { connection -> connection.usePrepared("PRAGMA user_version") { it.step() } }
        }
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        AppLog.e("AppDatabase", "Base non ouverte, mise de côté", e)
        try {
            ouverte?.close()
        } catch (fermeture: Exception) {
            fermeture.rethrowIfCancellation()
            AppLog.w("AppDatabase", "Base non fermée : ${fermeture.message}")
        }
        setAsideDatabaseFiles(dbPath, "migration-failed")
        DatabaseChangeNotifier.notifyChange(ChangeType.DATABASE_MIGRATION_FAILED, e.message)
        // Base vide de la version courante ; le .bak et les sauvegardes JSON permettent la restauration.
        configuration.build()
    }
}

/** Vrai si `PRAGMA integrity_check` ne trouve rien ; faux pour une base corrompue ou inaccessible. */
suspend fun AppDatabase.checkIntegrity(): Boolean = withContext(AppDispatchers.IO) {
    lireOuNull("AppDatabase", "Intégrité de la base non vérifiée") {
        useReaderConnection { connection ->
            connection.usePrepared("PRAGMA integrity_check") { stmt ->
                stmt.step() && stmt.getText(0) == "ok"
            }
        }
    } == true
}
