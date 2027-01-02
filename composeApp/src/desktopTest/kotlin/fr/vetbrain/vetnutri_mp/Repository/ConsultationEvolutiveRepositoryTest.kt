package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.SupplementalvariableP
import fr.vetbrain.vetnutri_mp.Enumer.ProfilEvolutif
import fr.vetbrain.vetnutri_mp.Enumer.TypeConsultation
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest

/** Consultation évolutive en base : type et profil, étapes avec leur poids et leurs variables d'énergie. */
class ConsultationEvolutiveRepositoryTest {
    private val base = BaseDeTest()
    private val repository = RoomRepositories(base.db).consultationRepository

    private val adulte25 = SupplementalvariableP(VariableKind.AdultWeight, 25.0)
    private val variablesEtape8 = listOf(
        SupplementalvariableP(VariableKind.AdultWeight, 30.0), SupplementalvariableP(VariableKind.D, 12.5)
    )
    private val consultation = ConsultationEv(
        uuid = "c1", idAnim = "a1", weight = 5.2,
        typeConsultation = TypeConsultation.EVOLUTIVE, profilEvolutif = ProfilEvolutif.CROISSANCE,
        suppVarp = mutableListOf(adulte25),
        rations = mutableListOf(
            Ration(uuid = "r-reel", idConsult = "c1", name = "Réel", etapeEvolutive = true, refRationParente = "r-std"),
            Ration(
                uuid = "r-8", idConsult = "c1", name = "8 kg", etapeEvolutive = true, poids = 8.0,
                refRationParente = "r-std", suppVarp = variablesEtape8.toMutableList()
            ),
            Ration(uuid = "r-std", idConsult = "c1", name = "Actuelle", actual = true)
        )
    )

    @BeforeTest
    fun animal() = runBlocking { base.inserer("ANIMALS", "uuid" to "a1", "nom" to "Chiot", "specieId" to "CHIEN") }

    @AfterTest
    fun fermer() = base.close()

    private suspend fun relue() = assertNotNull(repository.getConsultationById("c1"))
    private fun ConsultationEv.ration(uuid: String) = rations.first { it.uuid == uuid }

    @Test
    fun saveAndReload_preservesEvolutiveFields() = runTest {
        repository.saveConsultation(consultation)
        val relue = relue()

        assertEquals(TypeConsultation.EVOLUTIVE, relue.typeConsultation)
        assertEquals(ProfilEvolutif.CROISSANCE, relue.profilEvolutif)
        assertEquals(setOf("r-reel", "r-8"), relue.etapesEvolutives.map { it.uuid }.toSet())
        assertNull(relue.ration("r-reel").poids)
        assertTrue(relue.ration("r-reel").suppVarp.isEmpty())
        assertEquals(8.0, relue.ration("r-8").poids)
        assertEquals("r-std", relue.ration("r-8").refRationParente)
        // Les variables de la consultation restent distinctes de celles des étapes
        assertEquals(variablesEtape8.toSet(), relue.ration("r-8").suppVarp.toSet())
        assertEquals(listOf(adulte25), relue.suppVarp)
        assertFalse(relue.ration("r-std").etapeEvolutive)
    }

    @Test
    fun resave_replacesStepVariablesWithoutLeftovers() = runTest {
        repository.saveConsultation(consultation)
        val d20 = SupplementalvariableP(VariableKind.D, 20.0)
        consultation.ration("r-8").suppVarp = mutableListOf(d20)
        // Suppression d'une étape : ses variables doivent disparaître en cascade
        consultation.rations.removeAll { it.uuid == "r-reel" }
        repository.saveConsultation(consultation)

        assertEquals(listOf(d20), relue().ration("r-8").suppVarp)
        assertTrue(base.db.consultationDao().getSupplementalVariablesForRations(listOf("r-reel")).isEmpty())
    }

    @Test
    fun standardConsultation_defaultsAreKept() = runTest {
        repository.saveConsultation(
            ConsultationEv(
                uuid = "c2", idAnim = "a1", weight = 12.0,
                rations = mutableListOf(Ration(uuid = "r1", idConsult = "c2"))
            )
        )
        val relue = repository.getConsultationsForAnimal("a1").single()
        assertEquals(TypeConsultation.STANDARD, relue.typeConsultation)
        assertNull(relue.profilEvolutif)
        assertFalse(relue.rations.single().etapeEvolutive)
        assertNull(relue.rations.single().poids)
    }
}
