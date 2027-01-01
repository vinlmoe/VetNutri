package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentEvJson
import fr.vetbrain.vetnutri_mp.Data.AlimentEvLight
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.DataBase.AlimentBiblioRefDao
import fr.vetbrain.vetnutri_mp.DataBase.AlimentBiblioRefEntity
import fr.vetbrain.vetnutri_mp.DataBase.BiblioRefDao
import fr.vetbrain.vetnutri_mp.DataBase.CustomNutrientDao
import fr.vetbrain.vetnutri_mp.DataBase.CustomNutrientEntity
import fr.vetbrain.vetnutri_mp.DataBase.EnergyPerSpeciesDao
import fr.vetbrain.vetnutri_mp.DataBase.EnergyPerSpeciesEntity
import fr.vetbrain.vetnutri_mp.DataBase.EspeceAlimentEntity
import fr.vetbrain.vetnutri_mp.DataBase.FoodDao
import fr.vetbrain.vetnutri_mp.DataBase.FoodEntity
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toAlimentEv
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toAlimentEvLight
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toDomain
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toFoodEntity
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toNutrientValueEntities
import fr.vetbrain.vetnutri_mp.DataBase.NutrientValueDao
import fr.vetbrain.vetnutri_mp.DataBase.NutrientValueEntity
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrientRegistry
import fr.vetbrain.vetnutri_mp.Enumer.MainNutrientEnum
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.DatabaseChangeNotifier
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

private const val TAG = "DatabaseFoodRepository"

/** Durée pendant laquelle [DatabaseFoodRepository.getAllFoods] ne relit pas la base, sauf écriture par le dépôt. */
private val DUREE_CACHE = 5.minutes

/** Aliments écrits par lot lors d'un import de modèles du domaine : borne la mémoire prise par leurs valeurs. */
private const val TAILLE_LOT_IMPORT = 200

/**
 * Implémentation Room de [FoodRepository]. Un DAO absent (constructions partielles des tests et des outils)
 * laisse vide ce qu'il lit. Imports et écritures : figés par `ImportAlimentsTest`.
 */
class DatabaseFoodRepository(
    private val foodDao: FoodDao,
    private val nutrientValueDao: NutrientValueDao?,
    private val customNutrientDao: CustomNutrientDao? = null,
    private val alimentBiblioRefDao: AlimentBiblioRefDao? = null,
    private val biblioRefDao: BiblioRefDao? = null,
    private val energyPerSpeciesDao: EnergyPerSpeciesDao? = null,
    /** Portée des lectures lancées sans être attendues ; [fr.vetbrain.vetnutri_mp.DepotsDonnees] donne la sienne. */
    private val coroutineScope: CoroutineScope = CoroutineScope(SupervisorJob() + AppDispatchers.IO)
) : FoodRepository {

    /** Aliments lus par [getAllFoods], et le moment de cette lecture. */
    private class Cache(val aliments: List<AlimentEv>, val lecture: TimeMark)

    @Volatile
    private var cache: Cache? = null

    // Une lecture complète à la fois : les appels simultanés attendent celle qui est en cours
    private val verrouCache = Mutex()

    private val catalogue = MutableStateFlow<List<AlimentEv>>(emptyList())

    /** Séries d'écritures ouvertes par [beginBatch]. */
    private val seriesOuvertes = MutableStateFlow(0)

    private val _valeursInconnues = MutableStateFlow<List<ValeurInconnue>>(emptyList())
    override val valeursInconnues: StateFlow<List<ValeurInconnue>> = _valeursInconnues.asStateFlow()

    // Attendu par les imports : un nutriment personnel pas encore lu y passerait pour inconnu
    private val nutrimentsPersonnels = coroutineScope.launch { chargerNutrimentsPersonnels() }

    init {
        coroutineScope.launch { relireCatalogue() }
    }

    // --- Lecture -------------------------------------------------------------------------------

    override suspend fun getAllFoods(): List<AlimentEv> = withContext(AppDispatchers.IO) {
        cacheValide() ?: verrouCache.withLock {
            cacheValide() ?: completer(foodDao.getAllFoods()).also { aliments ->
                // Une base vide n'est pas mémorisée : un outil peut la remplir sans passer par ce dépôt
                if (aliments.isNotEmpty()) cache = Cache(aliments, TimeSource.Monotonic.markNow())
            }
        }
    }

    private fun cacheValide(): List<AlimentEv>? = cache?.takeIf { it.lecture.elapsedNow() < DUREE_CACHE }?.aliments

    override suspend fun getAllFoodsLight(): List<AlimentEvLight> =
        withContext(AppDispatchers.IO) { foodDao.getAllFoods().map { it.toAlimentEvLight() } }

    override fun observeAllFoods(): Flow<List<AlimentEv>> = catalogue.asStateFlow()

    override suspend fun getAllFoodIds(): Set<String> =
        withContext(AppDispatchers.IO) { foodDao.getAllFoodIds().toSet() }

    override suspend fun getFoodsCount(): Int = withContext(AppDispatchers.IO) { foodDao.getFoodsCount() }

    override suspend fun getFood(uuid: String): AlimentEv? = withContext(AppDispatchers.IO) {
        val fiche = foodDao.getFoodById(uuid) ?: return@withContext null
        completer(listOf(fiche), foodDao.getEspecesForAliment(uuid)).single()
    }

    override suspend fun getFoodsByUuids(uuids: List<String>): Map<String, AlimentEv> =
        withContext(AppDispatchers.IO) { completer(parLots(uuids, foodDao::getFoodsByIds)).associateBy { it.uuid } }

    /** Aliments complets ; valeurs, énergies et publications sont lues en une fois pour toutes les fiches. */
    private suspend fun completer(
        fiches: List<FoodEntity>,
        especes: List<EspeceAlimentEntity> = emptyList()
    ): List<AlimentEv> {
        val ids = fiches.map { it.uuid }
        val valeurs = nutrientValueDao?.let { parLots(ids, it::getNutrientValuesForAliments) }.orEmpty()
            .groupBy { it.refAliment }
        val energies = energyPerSpeciesDao?.let { parLots(ids, it::getForAliments) }.orEmpty()
            .groupBy { it.refAliment }
        val publications = publicationsParAliment(ids)
        return fiches.map {
            it.toAlimentEv(
                especes = especes,
                nutrientValues = valeurs[it.uuid].orEmpty(),
                biblioRefs = publications[it.uuid].orEmpty(),
                energyPerSpecies = energies[it.uuid].orEmpty()
            )
        }
    }

    private suspend fun publicationsParAliment(ids: List<String>): Map<String, List<BiblioRef>> {
        if (alimentBiblioRefDao == null || biblioRefDao == null) return emptyMap()
        val liens = parLots(ids, alimentBiblioRefDao::getBiblioRefsForAliments)
        val publications = parLots(liens.map { it.biblioRefUuid }, biblioRefDao::getBiblioRefsByIds)
            .associate { it.uuid to it.toDomain() }
        return liens.groupBy({ it.alimentUuid }, { publications[it.biblioRefUuid] })
            .mapValues { it.value.filterNotNull() }
    }

    override suspend fun getDistinctNutrientLabels(): List<String> =
        withContext(AppDispatchers.IO) { nutrientValueDao?.getDistinctNutrientLabels().orEmpty() }

    override suspend fun loadNutrientsForFoods(
        foodUuids: List<String>,
        nutrients: List<Nutrient>
    ): Map<String, Map<Nutrient, Double>> = withContext(AppDispatchers.IO) {
        if (nutrientValueDao == null || foodUuids.isEmpty()) return@withContext emptyMap()
        val resultat = mutableMapOf<String, MutableMap<Nutrient, Double>>()
        // Une requête par nutriment : trier ou filtrer une longue liste ne lit que la colonne utile
        nutrients.distinctBy { it.label }.forEach { nutriment ->
            nutrientValueDao.getNutrientValueForAliments(foodUuids, nutriment.label).forEach {
                resultat.getOrPut(it.refAliment) { mutableMapOf() }[nutriment] = it.value
            }
        }
        resultat
    }

    // --- Caches et observateurs ----------------------------------------------------------------

    override fun beginBatch() = seriesOuvertes.update { it + 1 }

    override fun endBatch() {
        if (seriesOuvertes.updateAndGet { it - 1 } == 0) coroutineScope.launch { relireCatalogue() }
    }

    override suspend fun forceRefresh() {
        viderCache()
        relireCatalogue()
    }

    private suspend fun viderCache() = verrouCache.withLock { cache = null }

    /** Après une écriture : les lectures suivantes repartent de la base et les observateurs sont prévenus. */
    private suspend fun signalerEcriture() {
        viderCache()
        if (seriesOuvertes.value == 0) coroutineScope.launch { relireCatalogue() }
    }

    private suspend fun relireCatalogue() {
        lireOuNull(TAG, "Liste des aliments illisible") {
            catalogue.value = getAllFoodsLight().map { it.toAlimentEv() }
        }
    }

    // --- Écriture ------------------------------------------------------------------------------

    override suspend fun insertFood(food: AlimentEv) {
        withContext(AppDispatchers.IO) {
            foodDao.insertFood(food.toFoodEntity().copy(RefRation = null))
            remplacerDetail(food)
        }
        signalerEcriture()
    }

    override suspend fun updateFood(food: AlimentEv) {
        withContext(AppDispatchers.IO) {
            val existante = foodDao.getFoodById(food.uuid)
                ?: throw NoSuchElementException(translate("aliment.introuvable", food.nom ?: food.uuid))
            val fiche = food.toFoodEntity().copy(RefRation = existante.RefRation)
            try {
                foodDao.update(fiche)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                // Une base ancienne peut citer une ration disparue, que la clé étrangère refuse
                AppLog.w(TAG, "Aliment ${food.uuid} détaché de sa ration : ${e.message}")
                foodDao.update(fiche.copy(RefRation = null))
            }
            remplacerDetail(food)
        }
        signalerEcriture()
    }

    /** Remplace les espèces, les valeurs nutritionnelles, les publications et les énergies de l'aliment. */
    private suspend fun remplacerDetail(food: AlimentEv) {
        val ids = listOf(food.uuid)
        foodDao.deleteEspecesForAliment(food.uuid)
        foodDao.insertEspeces(food.especes.map { EspeceAlimentEntity(refAliment = food.uuid, espece = it) })
        nutrientValueDao?.replaceNutrientValues(food.uuid, food.valMap.toNutrientValueEntities(food.uuid))
        enregistrerNutrimentsPersonnels(food.valMap.keys.filterIsInstance<CustomNutrient>())
        alimentBiblioRefDao?.deleteForAliments(ids)
        alimentBiblioRefDao?.insertAll(food.biblioRefs.map { AlimentBiblioRefEntity(food.uuid, it.uuid) })
        energyPerSpeciesDao?.replace(food.uuid, food.energieParEspece.versEntites(food.uuid))
    }

    override suspend fun deleteFood(uuid: String) {
        withContext(AppDispatchers.IO) {
            val rations = foodDao.getRationsCount(uuid)
            val recettes = foodDao.getRecipesCount(uuid)
            check(rations + recettes == 0) { translate("aliment.utilise", "$rations", "$recettes") }
            foodDao.deleteFood(uuid)
        }
        signalerEcriture()
    }

    override suspend fun clearAllFoods(): Int {
        val nombre = withContext(AppDispatchers.IO) { foodDao.deleteUnusedFoods() }
        signalerEcriture()
        DatabaseChangeNotifier.notifyChange(
            DatabaseChangeNotifier.ChangeType.FOOD_DELETED,
            "Les aliments inutilisés ont été supprimés",
            nombre
        )
        return nombre
    }

    /** Énergies connues (strictement positives) de l'aliment [uuid]. */
    private fun Map<String, Double>.versEntites(uuid: String): List<EnergyPerSpeciesEntity> =
        filterValues { it > 0.0 }.map { (espece, valeur) -> EnergyPerSpeciesEntity(uuid, espece, valeur) }

    // --- Import --------------------------------------------------------------------------------

    override suspend fun importFoods(
        foods: List<AlimentEvJson>,
        mergeNutrients: Boolean,
        importOnlyIfNewer: Boolean
    ): FoodImportResult {
        nutrimentsPersonnels.join()
        val inconnues = foods.flatMap { it.valeursInconnues() }
        return importer(sequenceOf(foods.map { it.aImporter() }), mergeNutrients, importOnlyIfNewer, inconnues)
    }

    override suspend fun importFoodsDomain(
        aliments: List<AlimentEv>,
        mergeNutrients: Boolean,
        importOnlyIfNewer: Boolean,
        inconnues: List<ValeurInconnue>
    ): FoodImportResult {
        // Sans leur définition, les nutriments personnels perdraient nom et unité au redémarrage
        val personnels = aliments.flatMapTo(mutableSetOf()) { it.valMap.keys.filterIsInstance<CustomNutrient>() }
        withContext(AppDispatchers.IO) { enregistrerNutrimentsPersonnels(personnels) }
        // Dans l'ordre de la clé des valeurs nutritionnelles : un demi-million de lignes s'ajoutent alors à la fin de
        // l'index au lieu de s'y disperser, un tiers plus vite
        val lots = aliments.sortedBy { it.uuid }.asSequence().map { it.aImporter() }.chunked(TAILLE_LOT_IMPORT)
        return importer(lots, mergeNutrients, importOnlyIfNewer, inconnues, origine = "importFoodsDomain")
    }

    override fun oublierValeursInconnues() {
        _valeursInconnues.value = emptyList()
    }

    override suspend fun creerNutriments(valeurs: List<ValeurInconnue>) {
        withContext(AppDispatchers.IO) {
            val nutriments = valeurs.map { it.nutriment }.distinctBy { it.label }
            enregistrerNutrimentsPersonnels(nutriments)
            nutriments.forEach(CustomNutrientRegistry::register)
            if (nutrientValueDao != null) {
                val lignes = valeurs.map { NutrientValueEntity(it.aliment, it.nutriment.label, it.valeur) }
                ecrireParPaquets(lignes, nutrientValueDao::insertNutrientValues)
            }
        }
        signalerEcriture()
    }

    /**
     * Écrit [lots] l'un après l'autre ; un aliment refusé est compté en erreur sans arrêter l'import.
     * [inconnues] : seules celles des aliments écrits seront proposées. [origine] : nom donné aux observateurs de la
     * base ; null pour ne pas les prévenir.
     */
    private suspend fun importer(
        lots: Sequence<List<AlimentImporte>>,
        fusionner: Boolean,
        seulementPlusRecents: Boolean,
        inconnues: List<ValeurInconnue>,
        origine: String? = null
    ): FoodImportResult = withContext(AppDispatchers.IO) {
        var importes = 0
        var modifies = 0
        var erreurs = 0
        val ecrits = mutableSetOf<String>()
        beginBatch()
        try {
            val connus = foodDao.getAllFoodIds().toSet()
            for (lot in lots) {
                val (identifies, sansIdentifiant) = lot.partition { it.uuid.isNotBlank() }
                val (anciens, nouveaux) = identifies.partition { it.uuid in connus }
                val existantes = parLots(anciens.map { it.uuid }, foodDao::getFoodsByIds).associateBy { it.uuid }
                val aModifier = anciens.filter { aliment ->
                    val existante = existantes[aliment.uuid] ?: return@filter false
                    !seulementPlusRecents || estPlusRecente(aliment.dateMaj, existante.lastUpdateDate)
                }
                val inseres = ecrireParPaquets(nouveaux.map { it.fiche(null) }, foodDao::insertFoods)
                val remplaces = ecrireParPaquets(aModifier.map { it.fiche(existantes[it.uuid]) }, foodDao::updateFoods)
                remplacerDetail(nouveaux + aModifier, fusionner)

                if (inconnues.isNotEmpty()) (nouveaux + aModifier).mapTo(ecrits) { it.uuid }
                importes += inseres
                modifies += remplaces
                erreurs += sansIdentifiant.size + (nouveaux.size - inseres) + (aModifier.size - remplaces)
            }
        } finally {
            endBatch()
            viderCache()
            // Une valeur négative note une analyse absente
            _valeursInconnues.update { deja -> deja + inconnues.filter { it.aliment in ecrits && it.valeur >= 0 } }
            // Prévenir aussi d'un import interrompu : les lots déjà écrits sont en base
            val nombre = importes + modifies
            if (origine != null && nombre > 0) DatabaseChangeNotifier.notifyFoodImport(nombre, origine)
        }
        FoodImportResult(importes, modifies, erreurs, totalCount = foodDao.getFoodsCount())
    }

    /**
     * Remplace les valeurs, énergies et publications des aliments ; en fusion, garde celles que l'import ne cite pas.
     * Un lot sans aucune valeur (ou énergie) ne vide pas celles de la base : son fichier ne les porte pas.
     */
    private suspend fun remplacerDetail(aliments: List<AlimentImporte>, fusionner: Boolean) {
        val ids = if (fusionner) emptyList() else aliments.map { it.uuid }
        val valeurs = aliments.flatMap { it.valeurs() }
        if (nutrientValueDao != null && valeurs.isNotEmpty()) {
            ids.chunked(TAILLE_LOT_SQL).forEach { nutrientValueDao.deleteAllForAliments(it) }
            ecrireParPaquets(valeurs, nutrientValueDao::insertNutrientValues)
        }
        val energies = aliments.flatMap { it.energieParEspece.versEntites(it.uuid) }
        if (energyPerSpeciesDao != null && energies.isNotEmpty()) {
            ids.chunked(TAILLE_LOT_SQL).forEach { energyPerSpeciesDao.deleteForAliments(it) }
            ecrireParPaquets(energies, energyPerSpeciesDao::insert)
        }
        if (alimentBiblioRefDao == null || aliments.any { it.publications == null }) return
        ids.chunked(TAILLE_LOT_SQL).forEach { alimentBiblioRefDao.deleteForAliments(it) }
        val liens = aliments.flatMap { a -> a.publications.orEmpty().map { AlimentBiblioRefEntity(a.uuid, it) } }
        ecrireParPaquets(liens, alimentBiblioRefDao::insertAll)
    }

    /** Écrit [lignes] par paquets, puis une à une celles d'un paquet refusé ; renvoie le nombre de lignes écrites. */
    private suspend fun <T> ecrireParPaquets(lignes: List<T>, ecrire: suspend (List<T>) -> Unit): Int =
        lignes.chunked(TAILLE_LOT_SQL).sumOf { paquet ->
            if (erreurDe { ecrire(paquet) } == null) return@sumOf paquet.size
            val refus = paquet.mapNotNull { ligne -> erreurDe { ecrire(listOf(ligne)) } }
            refus.firstOrNull()?.let { AppLog.w(TAG, "Import : ${refus.size} ligne(s) refusée(s) par la base", it) }
            paquet.size - refus.size
        }

    /** Erreur de la base pendant [ecriture] ; null si tout est écrit. */
    private suspend fun erreurDe(ecriture: suspend () -> Unit): Exception? = try {
        ecriture()
        null
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        e
    }

    /** Une fiche importée sans date lisible ne remplace rien ; une fiche en base sans date est toujours remplacée. */
    private fun estPlusRecente(importee: String?, enBase: String?): Boolean {
        val nouvelle = lireInstant(importee) ?: return false
        return lireInstant(enBase)?.let { nouvelle > it } ?: true
    }

    /** Instant ISO, ou minuit UTC d'une date qui commence le texte ; null si illisible. */
    private fun lireInstant(texte: String?): Instant? {
        val date = texte?.trim().orEmpty()
        return Instant.parseOrNull(date)
            ?: LocalDate.Formats.ISO.parseOrNull(date.take(10))?.let { Instant.parseOrNull("${it}T00:00:00Z") }
    }

    // --- Nutriments personnels -----------------------------------------------------------------

    private suspend fun chargerNutrimentsPersonnels() {
        lireOuNull(TAG, "Nutriments personnels illisibles") {
            customNutrientDao?.getAll()?.forEach { entite ->
                CustomNutrientRegistry.register(
                    CustomNutrient(
                        displayName = entite.displayName,
                        label = entite.label,
                        unite = entite.unite,
                        ue = UnitEnum.entries.find { it.name == entite.ueCode } ?: UnitEnum.BUg,
                        category = MainNutrientEnum.entries.find { it.name == entite.categoryCode }
                            ?: MainNutrientEnum.OTHER
                    )
                )
            }
        }
    }

    private suspend fun enregistrerNutrimentsPersonnels(nutriments: Collection<CustomNutrient>) {
        if (nutriments.isEmpty()) return
        customNutrientDao?.insertOrReplaceAll(
            nutriments.map { CustomNutrientEntity(it.label, it.nameToString(), it.unite, it.ue.name, it.getMNE().name) }
        )
    }
}
