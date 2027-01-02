package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.LocalEcranTactile
import fr.vetbrain.vetnutri_mp.Components.RationItem
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import fr.vetbrain.vetnutri_mp.View.AnalNut.AnalyseNutritionnelleCard
import fr.vetbrain.vetnutri_mp.View.AnalNut.BasculeAffichage
import fr.vetbrain.vetnutri_mp.View.AnalNut.ContexteBesoins
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailSection
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate

/** Onglet Rations sur un téléphone : actions qui se touchent sans erreur, rien hors de l'écran. */
@OptIn(ExperimentalTestApi::class)
class RationsTelephoneTest {
    @BeforeTest fun francais() = LocalizationManager.initialize("fr")

    private fun ComposeUiTest.boutons(description: String) =
        onAllNodesWithContentDescription(description, useUnmergedTree = true).fetchSemanticsNodes().size

    @Test
    fun actionsDUneRation_dansUnMenuSurTelephone() = runDesktopComposeUiTest(400, 800) {
        val gestes = mutableListOf<String>()
        var tactile by mutableStateOf(true)
        setContent {
            RationItem(
                ration = Ration(uuid = "r", name = "Croquettes"), isSelected = false, tactile = tactile,
                onClick = { gestes += "choisir" }, onEdit = { gestes += "éditer" },
                onDelete = { gestes += "supprimer" }, onDuplicate = { gestes += "dupliquer" },
                onAjouterEtape = { gestes += "étape" }
            )
        }
        val supprimer = translate("general.delete")
        assertEquals(0, boutons(supprimer))
        val menu = translate("menu.autresActions")
        for (libelle in listOf("general.edit", "general.delete", "ration.duplicateAction", "evolutive.addStepTo")) {
            onNodeWithContentDescription(menu)
                .assertTouchHeightIsEqualTo(48.dp).assertTouchWidthIsEqualTo(48.dp).performClick()
            onNodeWithText(translate(libelle)).performClick()
            waitForIdle()
        }
        assertEquals(listOf("éditer", "supprimer", "dupliquer", "étape"), gestes)
        // Écran large : les icônes restent à portée de souris
        tactile = false
        waitForIdle()
        assertEquals(1, boutons(supprimer))
        assertEquals(0, boutons(menu))
    }

    @Test
    fun rationEnLectureSeule_sansAction() = runDesktopComposeUiTest(400, 800) {
        setContent {
            RationItem(
                ration = Ration(uuid = "r", name = "Croquettes"), isSelected = false, tactile = true,
                lectureSeule = true, onClick = {}, onEdit = {}, onDelete = {}, onDuplicate = {}, onAjouterEtape = {}
            )
        }
        assertEquals(0, boutons(translate("menu.autresActions")))
    }

    @Test
    fun enTeteDeLAnalyse_tientEn360Dp() = runDesktopComposeUiTest(360, 800) {
        setContent {
            AnalyseNutritionnelleCard(
                ration = Ration(uuid = "r", name = "Croquettes"),
                besoins = ContexteBesoins(
                    reference = null, poidsAnimal = 8.0, poidsMetabolique = 5.0, besoinStandard = 500.0
                ),
                onNutrimentClick = {}, onVoirComposition = {}, modifier = Modifier.fillMaxWidth(),
                // Sélecteur d'expression des besoins : sa place dans l'onglet Rations
                headerActions = {
                    BasculeAffichage("Par kg de poids métabolique", "expression", false, {}, tactile = true)
                }
            )
        }
        val cartes = translate("analnut.view.cards")
        waitUntil(timeoutMillis = 5_000) {
            boutons(translate("analnut.tooltip.show_bullets")) > 0
        }
        val mot = onNodeWithText(cartes, useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(mot.size.height < mot.size.width, "« $cartes » écrit sur une ligne : ${mot.size}")
        for (cle in listOf("analnut.tooltip.show_all", "analnut.tooltip.show_bullets")) {
            val bascule = onNode(hasContentDescription(translate(cle)) and hasClickAction())
                .assertHeightIsAtLeast(48.dp).fetchSemanticsNode()
            val place = bascule.boundsInRoot
            assertTrue(place.right <= 360f && place.left >= 0f, "$cle dans l'écran : $place")
            assertEquals(place.width, bascule.size.width.toFloat(), "$cle n'est pas coupé")
        }
        // Le mot compte pour la bascule
        onNodeWithText(cartes).performClick()
        waitForIdle()
        onNodeWithText(translate("analnut.view.bullet")).assertExists()
    }

    /** Onglet Rations de l'[animal] enregistré dans la base, à la largeur donnée. */
    private fun rations(
        base: BaseDeTest, depots: RoomRepositories, animal: AnimalEv, largeur: Int, hauteur: Int,
        lectureSeule: Boolean = false, essai: ComposeUiTest.(AnimalDetailViewModel) -> Unit
    ) {
        val vm = base.ficheAnimal(depots)
        runDesktopComposeUiTest(largeur, hauteur) {
            vm.setAnimal(animal, lectureSeule = lectureSeule)
            setContent { RationsView(vm, showSnackbar = {}) }
            essai(vm)
        }
    }

    private fun avecFicheSansConsultation(
        lectureSeule: Boolean = false, essai: ComposeUiTest.(AnimalDetailViewModel) -> Unit
    ) = BaseDeTest().use { base ->
        val depots = RoomRepositories(base.db)
        val animal = AnimalEv(uuid = "a", nom = "Rex")
        runBlocking { depots.animalRepository.saveAnimal(animal) }
        rations(base, depots, animal, 400, 800, lectureSeule) { vm ->
            waitUntil(timeoutMillis = 10_000) { vm.animal.value != null }
            onNodeWithText(translate("consultation.none")).assertExists()
            essai(vm)
        }
    }

    /** Carences affichées pour des protéines dues par kg de poids, animal de 500 kg au poids idéal de 400 kg. */
    private fun carencesAffichees(largeur: Int, proteines: Double): Int = BaseDeTest().use { base ->
        val depots = RoomRepositories(base.db)
        val animal = runBlocking { enregistrerLaJument(depots, proteines) }
        var carences = -1
        rations(base, depots, animal, largeur, 6000) { vm ->
            waitUntil(timeoutMillis = 20_000) { vm.poidsEffectif.value == 400.0 && vm.selectedRation.value != null }
            attendreTexte(nomTraduitNutriment(NutrientMain.PROTEINE), extrait = true)
            waitForIdle()
            carences = boutons(translate("conformite.carence.minimum"))
        }
        carences
    }

    /** Ration de 10 kg de foin, qui apporte [proteines] grammes, et un référentiel qui en demande 1,26 g/kg. */
    private suspend fun enregistrerLaJument(depots: RoomRepositories, proteines: Double): AnimalEv {
        val foin = AlimentEv(uuid = "foin", nom = "Foin").apply {
            setNutrient(NutrientMain.PROTEINE, proteines / 100.0)
            setNutrient(NutrientMain.ENERGIE, 160.0)
        }
        val source = BiblioRef(uuid = "source", firstAuthor = "Essai", year = 2026)
        val besoin = Equation(uuid = "bee", kind = EquationKind.ENERGYNEED, equationScript = "40*BW", bib = source)
        val reference = ReferenceEv(uuid = "ref", nom = "Entretien", espece = Espece.CHEVAL).apply {
            equationBEE = besoin
            definirNutriment(1.26, NutrientMain.PROTEINE, Reflevel.MIN, UnitReqEnum.PERKG, source)
        }
        val ligne = AlimentRation(
            uuid = "l", uuidUnif = "foin", refAlimUnif = "foin", refRation = "r", quantite = 10_000.0
        )
        val ration = Ration(
            uuid = "r", idConsult = "c", name = "Foin", actual = true, alimentMutableList = mutableListOf(ligne)
        )
        val consultation = ConsultationEv(
            uuid = "c", idAnim = "a", date = LocalDate(2026, 12, 29), weight = 500.0, idealWeight = 400.0,
            referenceGeneraleId = "ref", rations = mutableListOf(ration)
        )
        val animal = AnimalEv(
            uuid = "a", nom = "Jument", specieId = Espece.CHEVAL.label, consultations = mutableListOf(consultation)
        )
        depots.foodRepository.insertFood(foin)
        depots.biblioRefRepository.insertBiblioRef(source)
        depots.equationRepository.saveEquation(besoin)
        depots.referenceRepository.saveReferenceEv(reference)
        depots.animalRepository.saveAnimal(animal)
        depots.consultationRepository.saveConsultation(consultation)
        return animal
    }

    /** 1,26 g/kg : 504 g pour 400 kg, 630 g pour 500 kg. Le poids retenu est le même sur les deux écrans. */
    @Test
    fun seuilParKg_surLePoidsIdeal_telephoneEtOrdinateur() {
        for (largeur in listOf(400, 1400)) {
            assertEquals(0, carencesAffichees(largeur, 560.0), "largeur $largeur : 560 g suffisent")
            assertTrue(carencesAffichees(largeur, 480.0) > 0, "largeur $largeur : 480 g ne suffisent pas")
        }
    }

    /** Serveur lent (version web) : « Ration créée » est dit tout de suite, la ration doit donc y être. */
    @Test
    fun rationCreee_afficheeSansAttendreLEnregistrement() = BaseDeTest().use { base ->
        val depots = RoomRepositories(base.db)
        val animal = runBlocking { enregistrerLaJument(depots, 560.0) }
        rations(base, depots, animal, 1400, 1000) { vm ->
            waitUntil(timeoutMillis = 20_000) { vm.selectedRation.value != null }
            waitForIdle()
            onNodeWithContentDescription(translate("analnut.ration.add")).performClick()
            waitForIdle()
            onNodeWithText(translate("general.save")).performClick()
            val affichees = vm.selectedConsultation.value?.rations.orEmpty().map { it.name }
            assertEquals(listOf("Foin", translate("ration.newName")), affichees)
            // Ajoutée sous les autres : la liste défile jusqu'à elle
            waitForIdle()
            onNodeWithText(translate("ration.newName")).assertIsDisplayed()
        }
    }

    /** Tablette : la place d'un écran de bureau, mais les menus et les cibles du téléphone. */
    @Test
    fun tablette_grilleAvecLesMenusDuTelephone() = BaseDeTest().use { base ->
        val depots = RoomRepositories(base.db)
        val animal = runBlocking { enregistrerLaJument(depots, 560.0) }
        val vm = base.ficheAnimal(depots)
        runDesktopComposeUiTest(1400, 1000) {
            vm.setAnimal(animal)
            setContent {
                CompositionLocalProvider(LocalEcranTactile provides true) { RationsView(vm, showSnackbar = {}) }
            }
            waitUntil(timeoutMillis = 20_000) { vm.selectedRation.value != null }
            waitForIdle()
            assertEquals(0, boutons(translate("general.delete")), "supprimer, dans un menu")
            // Ration, aliments de la ration, aliment
            val menus = onAllNodesWithContentDescription(translate("menu.autresActions"))
            assertEquals(3, menus.fetchSemanticsNodes().size)
            repeat(3) { menus[it].assertTouchHeightIsEqualTo(48.dp).assertTouchWidthIsEqualTo(48.dp) }
        }
    }

    @Test
    fun sansConsultation_proposeDeCreerLaPremiere() = avecFicheSansConsultation { vm ->
        onNodeWithText(translate("consultation.add")).performClick()
        waitUntil(timeoutMillis = 10_000) { vm.showFullScreenEdit.value }
        assertEquals(AnimalDetailSection.CONSULTATIONS, vm.currentSection.value)
    }

    @Test
    fun sansConsultation_enLectureSeule_neProposeRien() = avecFicheSansConsultation(lectureSeule = true) {
        onNodeWithText(translate("consultation.add")).assertDoesNotExist()
    }
}
