package fr.vetbrain.vetnutri_mp.View

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate

/** Ordonnance d'une fiche ouverte pendant que ses rations changent. */
@OptIn(ExperimentalTestApi::class)
class EtatOrdonnanceTest {
    @BeforeTest fun francais() = LocalizationManager.initialize("fr")

    @Test
    fun rationsProposeesCreeesFicheOuverte_sontCochees() = BaseDeTest().use { base ->
        val depots = RoomRepositories(base.db)
        val actuelle = Ration(uuid = "r", idConsult = "c", name = "Croquettes", actual = true)
        val consultation = ConsultationEv(
            uuid = "c", idAnim = "a", date = LocalDate(2027, 1, 2), rations = mutableListOf(actuelle)
        )
        val animal = AnimalEv(uuid = "a", nom = "Rex", consultations = mutableListOf(consultation))
        runBlocking {
            depots.animalRepository.saveAnimal(animal)
            depots.consultationRepository.saveConsultation(consultation)
        }
        val vm = base.ficheAnimal(depots)
        runDesktopComposeUiTest(1000, 900) {
            vm.setAnimal(animal)
            setContent { SectionOrdonnance(rememberEtatOrdonnance(vm, false), vm, animal, examen = false) {} }
            fun resume(rations: Int) = translate("animalDetail.prescription.summary", "$rations", "0")
            fun attendre(texte: String) = waitUntil(timeoutMillis = 10_000) {
                onNodeWithText(texte).runCatching { assertExists() }.isSuccess
            }
            waitUntil(timeoutMillis = 10_000) { vm.selectedConsultation.value?.rations?.size == 1 }
            // La ration actuelle n'est pas le traitement : rien de coché, et c'est dit
            attendre(translate("ordonnance.aucuneRationCochee"))
            vm.addRationToConsultation(Ration(uuid = "p1", idConsult = "c", name = "Ménagère", actual = false))
            attendre(resume(1))
            // Un choix est fait : la ration actuelle aussi
            onNodeWithText("Croquettes").performClick()
            attendre(resume(2))
            vm.addRationToConsultation(Ration(uuid = "p2", idConsult = "c", name = "Humide", actual = false))
            attendre(resume(3))
            waitUntil(timeoutMillis = 10_000) {
                vm.selectedConsultation.value?.prescriptionSelectedRationIds?.toSet() == setOf("r", "p1", "p2")
            }
            assertEquals(3, vm.selectedConsultation.value?.rations?.size, "l'enregistrement n'a perdu aucune ration")
        }
    }
}
