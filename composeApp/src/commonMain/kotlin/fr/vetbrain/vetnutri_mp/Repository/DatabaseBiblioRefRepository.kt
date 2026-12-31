package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.DataBase.BiblioRefDao
import fr.vetbrain.vetnutri_mp.DataBase.BiblioRefEntity
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toDomain
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Implémentation Room de [BiblioRefRepository]. */
class DatabaseBiblioRefRepository(
    private val biblioRefDao: BiblioRefDao,
    /** Portée du premier chargement ; [fr.vetbrain.vetnutri_mp.DepotsDonnees] donne la sienne. */
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + AppDispatchers.IO)
) : BiblioRefRepository {

    /** Dernière lecture réussie : évite une requête par référence citée, et sert de secours si une lecture échoue. */
    @Volatile
    private var connues: List<BiblioRef> = emptyList()

    private val ecriture = Mutex()

    // Une lecture à la fois : une lecture plus ancienne ne remplace pas une plus récente
    private val lecture = Mutex()

    init {
        scope.launch { relire() }
    }

    private suspend fun relire(): Unit = lecture.withLock {
        lireOuNull("BiblioRefRepository", "Bibliographie illisible") {
            connues = biblioRefDao.getAllBiblioRefs().map { it.toDomain() }
        }
    }

    /** Écrit dans la base, une écriture à la fois, puis relit les références. */
    private suspend fun <T> ecrire(operation: suspend () -> T): T = withContext(AppDispatchers.IO) {
        ecriture.withLock { operation().also { relire() } }
    }

    override suspend fun getBiblioRefById(uuid: String): BiblioRef? =
        connues.find { it.uuid == uuid } ?: biblioRefDao.getBiblioRefById(uuid)?.toDomain()

    // `connues` n'est pas donné d'abord : un `first()` lirait une bibliographie vide (export, import)
    // tant que la première lecture n'est pas finie.
    override fun getAllBiblioRefs(): Flow<List<BiblioRef>> = flow {
        withContext(AppDispatchers.IO) { relire() }
        emit(connues)
    }

    override suspend fun insertBiblioRef(biblioRef: BiblioRef) = ecrire {
        val entite = biblioRef.versEntite()
        // Pas de REPLACE sur une ligne existante : il supprimerait en cascade ses liens avec les aliments
        if (biblioRefDao.getBiblioRefById(entite.uuid) == null) {
            biblioRefDao.insertBiblioRef(entite)
        } else {
            biblioRefDao.updateBiblioRef(entite)
        }
    }

    override suspend fun updateBiblioRef(biblioRef: BiblioRef) =
        ecrire { biblioRefDao.updateBiblioRef(biblioRef.versEntite()) }

    override suspend fun deleteBiblioRef(biblioRef: BiblioRef) =
        ecrire { biblioRefDao.deleteBiblioRef(biblioRef.versEntite()) }

    override suspend fun clearAllBiblioRefs(): Int = ecrire { biblioRefDao.deleteAllBiblioRefs() }

    /** Une référence incomplète est enregistrée avec des valeurs par défaut plutôt que refusée. */
    private fun BiblioRef.versEntite() = BiblioRefEntity(
        uuid = uuid.ifBlank { genUUID() },
        firstAuthor = firstAuthor.ifBlank { "Auteur inconnu" },
        year = year.takeIf { it > 0 } ?: 2000,
        completeRef = completeRef.ifBlank { "Référence complète non disponible" },
        comments = comments,
        bibtex = bibtex,
        consistent = consistent.coerceAtLeast(1)
    )
}
