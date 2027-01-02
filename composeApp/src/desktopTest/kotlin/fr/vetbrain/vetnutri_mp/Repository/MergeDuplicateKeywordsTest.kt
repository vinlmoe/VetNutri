package fr.vetbrain.vetnutri_mp.Repository

import androidx.room.useWriterConnection
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationKeyword
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

/**
 * Fusion des mots-clés livrés en double (« hyperthyroidie » / « Hyperthyroïdie », « Insufisance hépatique »…)
 * dans une base existante.
 */
class MergeDuplicateKeywordsTest {
    private val base = BaseDeTest()
    private val repository = RoomRepositories(base.db).consultationRepository

    private val hyperthyroidie = ConsultationKeyword("5353ca07-557b-4b46-afef-8e32d0acdac4", "Hyperthyroïdie")
    private val hyperthyroidieMinuscule = ConsultationKeyword("6af3a494-32c9-42cc-9e14-b49065e84708", "hyperthyroidie")
    private val insufisance = ConsultationKeyword("0e83dbdd-007b-4c1c-a702-141e2f130cf6", "Insufisance hépatique")
    private val celiaque = ConsultationKeyword("053e3e77-361d-48ae-9aaa-49f9e2e283d1", "Maladie celiaque")

    @AfterTest
    fun fermer() = base.close()

    private suspend fun consultation(uuid: String, vararg motsCles: ConsultationKeyword) {
        base.inserer("ANIMALS", "uuid" to "a-$uuid", "nom" to "Rex", "specieId" to "CHIEN")
        repository.saveConsultation(
            ConsultationEv(uuid = uuid, idAnim = "a-$uuid", keywordIds = motsCles.map { it.uuid }.toMutableList())
        )
    }

    private suspend fun motsClesDe(uuid: String): List<String>? = repository.getConsultationById(uuid)?.keywordIds

    @Test
    fun doublonRemplaceParLeMotCleConserveSansRepetition() = runTest {
        listOf(hyperthyroidie, hyperthyroidieMinuscule, celiaque).forEach { repository.saveKeyword(it) }
        consultation("c1", hyperthyroidieMinuscule)
        consultation("c2", hyperthyroidie, hyperthyroidieMinuscule, celiaque)

        assertEquals(2, repository.mergeDuplicateKeywords())

        assertEquals(listOf(hyperthyroidie.uuid), motsClesDe("c1"))
        assertEquals(listOf(hyperthyroidie.uuid, celiaque.uuid), motsClesDe("c2"))
        assertEquals(listOf("Hyperthyroïdie", "Maladie cœliaque"), repository.getAllKeywords().map { it.label })
    }

    @Test
    fun motCleConserveCreeQuandSeulLeDoublonExiste() = runTest {
        repository.saveKeyword(insufisance)
        consultation("c1", insufisance)

        repository.mergeDuplicateKeywords()

        val conserve = "85b8a2d1-4c3b-419b-abd9-1c472f3bf324"
        assertEquals(listOf(conserve), motsClesDe("c1"))
        assertEquals(listOf(ConsultationKeyword(conserve, "Insuffisance hépatique")), repository.getAllKeywords())
    }

    @Test
    fun baseDejaPropreInchangee() = runTest {
        repository.saveKeyword(hyperthyroidie)
        consultation("c1", hyperthyroidie)

        repeat(2) { assertEquals(0, repository.mergeDuplicateKeywords()) }
        assertEquals(listOf(hyperthyroidie.uuid), motsClesDe("c1"))
    }

    /** La fusion passe à chaque lancement : une écriture ferait refaire la sauvegarde, et partirait au serveur. */
    @Test
    fun deuxiemePassageNEcritRien() = runTest {
        listOf(hyperthyroidie, celiaque).forEach { repository.saveKeyword(it) }
        repository.mergeDuplicateKeywords()
        val ecrites = lignesEcrites()
        repository.mergeDuplicateKeywords()
        assertEquals(ecrites, lignesEcrites())
        assertEquals(listOf("Hyperthyroïdie", "Maladie cœliaque"), repository.getAllKeywords().map { it.label })
    }

    private suspend fun lignesEcrites(): Long = base.db.useWriterConnection { connexion ->
        connexion.usePrepared("SELECT total_changes()") { it.step(); it.getLong(0) }
    }
}
