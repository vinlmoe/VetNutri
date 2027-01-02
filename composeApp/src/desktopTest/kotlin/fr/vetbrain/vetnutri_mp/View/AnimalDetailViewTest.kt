package fr.vetbrain.vetnutri_mp.View

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import fr.vetbrain.vetnutri_mp.Export.PractitionerInfo
import fr.vetbrain.vetnutri_mp.Export.RichTextContent
import fr.vetbrain.vetnutri_mp.Export.TextBlock
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Animal
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnimalDetail
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.PreferencesRepository
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import fr.vetbrain.vetnutri_mp.Utils.PreferencesStorage
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate

/** Fiche d'un animal : navigation entre ses sections, identité, ordonnance et compte rendu. */
@OptIn(ExperimentalTestApi::class)
class AnimalDetailViewTest {
    @BeforeTest fun francais() = LocalizationManager.initialize("fr")

    private val ration = Ration(
        uuid = "r", idConsult = "c1", name = "Midi & soir",
        alimentMutableList = mutableListOf(
            AlimentRation(
                uuid = "l", aliment = AlimentEv(uuid = "x", nom = "Bœuf <cru>"), refRation = "r", quantite = 12.25
            )
        )
    )
    private val animal = AnimalEv(
        uuid = "a", id = "42", nom = "Rex", ownerName = "M. O'Neil",
        consultations = mutableListOf(
            ConsultationEv(uuid = "c1", idAnim = "a", date = LocalDate(2026, 12, 29), prescriptionAnamnese = "Maigrit"),
            ConsultationEv(uuid = "c2", idAnim = "a", date = LocalDate(2026, 11, 2), prescriptionAnamnese = "Va bien")
        )
    )

    private fun avecFiche(essai: ComposeUiTest.(AnimalDetailViewModel, RoomRepositories) -> Unit) =
        BaseDeTest().use { base ->
            val depots = RoomRepositories(base.db)
            runBlocking {
                depots.animalRepository.saveAnimal(animal)
                animal.consultations.forEach { depots.consultationRepository.saveConsultation(it) }
            }
            val preferences = PreferencesRepository(PreferencesStorage())
            val vm = base.suivre(
                AnimalDetailViewModel(
                    depots.consultationRepository, depots.animalRepository, depots.referenceRepository,
                    preferences, depots.foodRepository, depots.equationRepository
                )
            )
            val reglages = base.suivre(SettingsViewModel(depots.animalRepository, depots.foodRepository))
            runDesktopComposeUiTest(1300, 1000) {
                vm.setAnimal(animal, consultationASelectionner = "c1")
                setContent {
                    AnimalDetailView(viewModel = vm, settingsViewModel = reglages, onNavigateBack = {})
                }
                waitUntil(timeoutMillis = 5_000) { vm.selectedConsultation.value?.uuid == "c1" }
                waitForIdle()
                essai(vm, depots)
            }
        }

    /** Anamnèse enregistrée de la consultation [id]. */
    private fun RoomRepositories.anamnese(id: String): String? =
        runBlocking { consultationRepository.getConsultationById(id) }?.prescriptionAnamnese

    private fun ComposeUiTest.menu(cle: String) {
        onAllNodesWithText(translate(cle)).onFirst().performClick()
        waitForIdle()
    }

    @Test
    fun chaqueSectionSOuvreDepuisLeMenu() = avecFiche { vm, _ ->
        onNodeWithText(translate(Animal.IDENTIFICATION_TITLE)).assertExists()
        for (cle in listOf(
            AnimalDetail.CONSULTATIONS, AnimalDetail.RATIONS, AnimalDetail.GRAPH, AnimalDetail.FOOD_GRAPH,
            AnimalDetail.EXPORT, AnimalDetail.IDENTIFICATION
        )) menu(cle)
        onNodeWithText(translate(Animal.IDENTIFICATION_TITLE)).assertExists()
        assertEquals("a", vm.animal.value?.uuid)
    }

    @Test
    fun identiteModifiee_garderLeResteDeLaFiche() = avecFiche { vm, depots ->
        onNodeWithContentDescription(translate("general.edit")).performClick()
        waitForIdle()
        onNode(hasSetTextAction() and hasText("Rex")).performTextReplacement("Médor")
        onNodeWithText(translate("general.save")).performClick()
        waitUntil(timeoutMillis = 5_000) { vm.animal.value?.nom == "Médor" }
        val lu = runBlocking { depots.animalRepository.getAnimalById("a") }
        assertEquals("Médor", lu?.nom)
        assertEquals("M. O'Neil", lu?.ownerName)
        assertEquals(2, vm.animal.value?.consultations?.size)
    }

    @Test
    fun ordonnance_enregistreeDansLaConsultationOuElleEstSaisie() = avecFiche { vm, depots ->
        menu(AnimalDetail.EXPORT)
        onNode(hasSetTextAction() and hasText("Maigrit")).performTextReplacement("Maigrit depuis un mois")
        waitUntil(timeoutMillis = 5_000) { depots.anamnese("c1") == "Maigrit depuis un mois" }
        assertEquals("Va bien", depots.anamnese("c2"))
    }

    @Test
    fun changerDeConsultationPendantLaFrappe_neMelangePasLesTextes() = avecFiche { vm, depots ->
        menu(AnimalDetail.EXPORT)
        onNode(hasSetTextAction() and hasText("Maigrit")).performTextReplacement("Vomit")
        vm.selectConsultation(animal.consultations[1])
        waitUntil(timeoutMillis = 5_000) { depots.anamnese("c1") == "Vomit" }
        waitForIdle()
        onNode(hasSetTextAction() and hasText("Va bien")).assertExists()
        assertEquals("Va bien", depots.anamnese("c2"))
        assertEquals("c2", vm.selectedConsultation.value?.uuid, "la consultation choisie reste affichée")
    }

    private val conseil = HtmlSection(
        id = "s", title = "Eau",
        content = RichTextContent(
            listOf(
                TextBlock.Paragraph("p", "À volonté"),
                TextBlock.ListBlock("l", listOf("fraîche", "propre"), isOrdered = true),
                TextBlock.TableBlock("t", listOf("Jour", "Dose"), listOf(listOf("1", "50 mL")))
            )
        )
    )
    private val compteRendu get() = CompteRendu(
        animal = animal,
        consultation = animal.consultations[0].copy(rations = mutableListOf(ration)),
        praticien = PractitionerInfo("Dr Petit", "12345", "", "26000", "Valence", "", ""),
        saisie = SaisieOrdonnance(anamnese = "Mange < 50 %\nBoit peu", conseils = listOf(conseil))
    )

    @Test
    fun compteRenduEnTexte() {
        val texte = compteRendu.enTexte()
        assertContains(texte, "${translate(AnimalDetail.CR_LABEL_ANIMAL_ID)}${deuxPoints()} 42\n")
        assertContains(texte, "\nAnamnèse\nMange < 50 %\nBoit peu\n")
        assertContains(texte, "- Midi & soir\n- Bœuf <cru>${deuxPoints()} 12,3 g\n")
        assertContains(texte, "- Eau\nÀ volonté\n- fraîche\n- propre\nJour | Dose\n1 | 50 mL\n")
        // Rien n'est écrit : un tiret
        assertContains(texte, "\n${translate(AnimalDetail.CR_KEY_NUTRITIONAL_FACTOR)}\n-\n")
    }

    @Test
    fun compteRenduEnHtml_echappeCeQuiEstSaisi() {
        val html = compteRendu.enHtml()
        assertContains(html, "<p>Mange &lt; 50 %<br/>Boit peu</p>")
        assertContains(html, "<tr><td>Bœuf &lt;cru&gt;</td><td style='text-align:right'>12,3 g</td></tr>")
        assertContains(html, "<h3>Midi &amp; soir</h3>")
        assertContains(html, "M. O&#39;Neil")
        assertContains(html, "<ol><li>fraîche</li>\n<li>propre</li></ol>")
        assertContains(html, "<thead><tr><th>Jour</th><th>Dose</th></tr></thead>")
        assertFalse("O'Neil" in html)
    }
}
