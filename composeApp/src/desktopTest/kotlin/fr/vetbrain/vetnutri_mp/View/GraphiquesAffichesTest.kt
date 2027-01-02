package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Column
import androidx.compose.material.MaterialTheme
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.PreferencesRepository
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import fr.vetbrain.vetnutri_mp.Utils.PreferencesStorage
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.ChartType
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.Histogramme
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.NuageDePoints
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.NumeroCercle
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.PointNuage
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate

private const val CHARGEMENT = "auto.view.analysegraphiquealimentsview.chargement_des_donnees"

/** Graphiques réellement dessinés : numéros à leur place, chaque onglet affiché sans erreur. */
@OptIn(ExperimentalTestApi::class)
class GraphiquesAffichesTest {
    @BeforeTest
    fun francais() = LocalizationManager.initialize("fr")

    /** Rectangle des pixels exactement de cette [couleur]. */
    private fun ImageBitmap.zone(couleur: Color): Rect {
        val pixels = toPixelMap()
        val points = (0 until width).flatMap { x ->
            (0 until height).filter { pixels[x, it] == couleur }.map { x to it }
        }
        assertTrue(points.isNotEmpty(), "Rien en $couleur")
        return Rect(
            points.minOf { it.first }.toFloat(), points.minOf { it.second }.toFloat(),
            points.maxOf { it.first } + 1f, points.maxOf { it.second } + 1f
        )
    }

    @Test
    fun leNumeroDUnPoint_seCentreAuDessusDeLui() = runDesktopComposeUiTest(800, 600) {
        setContent {
            MaterialTheme {
                Column {
                    NuageDePoints(
                        points = listOf(PointNuage(70f, 40f, Color.Red) { NumeroCercle("1", Color.Blue, 12.sp) }),
                        plageX = 0f..100f, plageY = 0f..100f, titreX = "x", titreY = "y", cleZoom = null,
                        hauteurEtiquette = 30.dp
                    )
                }
            }
        }
        waitForIdle()
        val image = onRoot().captureToImage()
        val point = image.zone(Color.Red).center
        val numero = image.zone(Color.Blue).center
        assertEquals(point.x, numero.x, 1.5f)
        assertEquals(point.y - 30f, numero.y, 1.5f)
    }

    @Test
    fun leNumeroDUneBarre_seCentreJusteAuDessusDElle() = runDesktopComposeUiTest(800, 600) {
        setContent {
            MaterialTheme {
                Histogramme(
                    listOf("a", "b", "c"), listOf(12f, 30f, 20f), "g",
                    etiquette = { if (it == 2) NumeroCercle("3", Color.Blue, 12.sp) }
                ) { if (it == 2) Color.Red else Color.Green }
            }
        }
        waitForIdle()
        val image = onRoot().captureToImage()
        val barre = image.zone(Color.Red)
        val numero = image.zone(Color.Blue)
        assertEquals(barre.center.x, numero.center.x, 1.5f)
        assertEquals(barre.top - 4f, numero.bottom, 2f)
    }

    private fun aliment(id: String, proteines: Double, lipides: Double, ena: Double, calcium: Double) =
        AlimentEv(uuid = id, nom = "Aliment $id").apply {
            setNutrient(NutrientMain.PROTEINE, proteines)
            setNutrient(NutrientMain.LIPIDE, lipides)
            setNutrient(NutrientMain.ENA, ena)
            setNutrient(NutrientMain.HUMIDITE, 100 - proteines - lipides - ena)
            setNutrient(NutrientMain.ENERGIE, proteines * 3.5 + lipides * 8.5 + ena * 3.5)
            setNutrient(NutrientMacro.CAL, calcium)
            setNutrient(NutrientMacro.PHOS, calcium / 1.4)
        }

    private val aliments = listOf(
        aliment("A", 28.0, 14.0, 42.0, 1.2), aliment("B", 9.0, 5.0, 4.0, 0.3), aliment("C", 24.0, 20.0, 40.0, 0.9)
    )

    private val source = BiblioRef(uuid = "source", firstAuthor = "Essai", year = 2026)
    private val reference = ReferenceEv(uuid = "ref", nom = "Entretien").apply {
        equationBEE = Equation(uuid = "bee", kind = EquationKind.ENERGYNEED, equationScript = "40*BW", bib = source)
        definirNutriment(45.0, NutrientMain.PROTEINE, Reflevel.MIN, UnitReqEnum.PERKCAL, source)
        definirNutriment(1.0, NutrientMacro.CAL, Reflevel.OPTIMIN, UnitReqEnum.PERKCAL, source)
    }

    private fun ComposeUiTest.present(texte: String) =
        onAllNodesWithText(texte, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.attendre(texte: String) = waitUntil(timeoutMillis = 20_000) { present(texte) }

    private fun ComposeUiTest.cliquer(texte: String) {
        onAllNodes(hasText(texte) and hasClickAction())[0].performClick()
        waitForIdle()
    }

    private fun avecFiche(essai: (RoomRepositories, AnimalDetailViewModel) -> Unit) = BaseDeTest().use { base ->
        val depots = RoomRepositories(base.db)
        fun ration(id: String, aliment: String, actuelle: Boolean) = Ration(
            uuid = id, idConsult = "c2", name = "Ration $aliment", actual = actuelle,
            alimentMutableList = mutableListOf(
                AlimentRation(
                    uuid = "l$id", uuidUnif = aliment, refAlimUnif = aliment, refRation = id, quantite = 250.0
                )
            )
        )
        val animal = AnimalEv(
            uuid = "a", nom = "Rex", birthdate = LocalDate(2023, 1, 1),
            consultations = mutableListOf(
                ConsultationEv(uuid = "c1", idAnim = "a", date = LocalDate(2024, 5, 1), weight = 32.0),
                ConsultationEv(
                    uuid = "c2", idAnim = "a", date = LocalDate(2026, 3, 1), weight = 36.0, idealWeight = 30.0,
                    referenceGeneraleId = "ref",
                    rations = mutableListOf(ration("r1", "A", true), ration("r2", "B", false))
                )
            )
        )
        runBlocking {
            aliments.forEach { depots.foodRepository.insertFood(it) }
            depots.biblioRefRepository.insertBiblioRef(source)
            depots.equationRepository.saveEquation(reference.equationBEE!!)
            depots.referenceRepository.saveReferenceEv(reference)
            depots.animalRepository.saveAnimal(animal)
            animal.consultations.forEach { depots.consultationRepository.saveConsultation(it) }
        }
        val vm = base.suivre(
            AnimalDetailViewModel(
                depots.consultationRepository, depots.animalRepository, depots.referenceRepository,
                PreferencesRepository(PreferencesStorage()), depots.foodRepository, depots.equationRepository
            )
        )
        vm.setAnimal(animal)
        essai(depots, vm)
    }

    /** Aliments et rations de la consultation ouverte, comparés à un second groupe. */
    @Test
    fun chaqueOngletDesAliments_sAffiche() = avecFiche { depots, vm ->
        for (largeur in listOf(400, 1400)) runDesktopComposeUiTest(largeur, 1000) {
            setContent {
                MaterialTheme {
                    AnalyseGraphiqueAlimentsView(
                        aliments, reference, vm, onClose = {},
                        alimentsComparaison = aliments.take(2)
                    )
                }
            }
            attendre("Aliment A")
            waitUntil(timeoutMillis = 20_000) { vm.besoinEnergetiqueStandard.value != null }
            for (onglet in OngletAliments.entries) {
                cliquer(translate(onglet.libelle))
                when (onglet) {
                    OngletAliments.HEATMAP -> attendre("OPTIMIN")
                    OngletAliments.ANALYSE_DETAILLEE -> {
                        cliquer("1. Aliment C")
                        attendre(translate(LocalizationKeys.Chart.RATIO_CA_P))
                    }
                    OngletAliments.COMPARAISON -> attendre(translate("graph.comparaison.addNutrient"))
                    else -> {
                        attendre("R1")
                        waitUntil(timeoutMillis = 20_000) { !present(translate(CHARGEMENT)) }
                    }
                }
            }
        }
    }

    @Test
    fun chaqueGraphiqueDUnAnimal_sAffiche() = avecFiche { depots, vm ->
        for (largeur in listOf(400, 1200)) runDesktopComposeUiTest(largeur, 1600) {
            setContent { MaterialTheme { AnalyseGraphiqueView(vm) } }
            attendre("36")
            for (graphique in ChartType.entries - ChartType.EVOLUTION_POIDS) {
                cliquer(translate(graphique.displayName))
                attendre("Ration A")
            }
            cliquer(translate(ChartType.EVOLUTION_POIDS.displayName))
            cliquer(translate(LocalizationKeys.Graph.ZOOM_GROWTH_PDF))
            attendre(translate(LocalizationKeys.Graph.AXIS_WEEKS_SINCE_BIRTH))
        }
    }
}
