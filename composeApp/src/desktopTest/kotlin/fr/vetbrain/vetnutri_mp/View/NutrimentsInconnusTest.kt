package fr.vetbrain.vetnutri_mp.View

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Data.AlimentEvJson
import fr.vetbrain.vetnutri_mp.Data.AlimentExcelRow
import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.FoodApi
import fr.vetbrain.vetnutri_mp.Data.NutrientQuantity
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.EnLigne.page
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrientRegistry
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Navigation.ResultatsImports
import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository.ImportProgressListener
import fr.vetbrain.vetnutri_mp.Repository.FoodRepository
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Service.AlimentExcelService
import fr.vetbrain.vetnutri_mp.Service.ExcelFoodService
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import fr.vetbrain.vetnutri_mp.Sync.FauxServeur
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalListViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Nutriments inconnus d'un import d'aliments : créés ou oubliés selon la réponse, jamais pris pour un autre. */
@OptIn(ExperimentalTestApi::class)
class NutrimentsInconnusTest {
    private val base = BaseDeTest()
    private val depots = RoomRepositories(base.db)
    private val aliments = depots.foodRepository
    private val reglages = base.suivre(SettingsViewModel(depots.animalRepository, aliments))
    private val animaux = base.suivre(AnimalListViewModel(depots.animalRepository))

    private val tableau = "UUID;Nom;PROTEINE (g);Bore test (mg/kg);Silice test (%);Stock test\n" +
        "poulet;Poulet;25,5;12;4;3\nriz;Riz;7;;2;"

    @BeforeTest
    fun francais() = LocalizationManager.initialize("fr")

    @AfterTest
    fun fermer() {
        CustomNutrientRegistry.all().filter { it.label.endsWith("_TEST") }
            .forEach { CustomNutrientRegistry.removeByLabel(it.label) }
        base.close()
    }

    private suspend fun FoodRepository.valeurs(): Map<String, Map<String, Double>> =
        getFoodsByUuids(getAllFoodIds().toList()).toSortedMap()
            .mapValues { (_, aliment) -> aliment.valMap.entries.associate { it.key.label to it.value.value } }

    private fun nutrimentsCrees() = runBlocking { base.db.customNutrientDao().getAll() }
        .map { "${it.label}|${it.displayName}|${it.unite}" }

    private fun ComposeUiTest.repondre(cle: String) {
        onNodeWithText(translate(cle)).performClick()
        waitUntil("question fermée", 20_000) { nombreDe(translate("import.inconnus.titre")) == 0 }
    }

    @Test
    fun tableau_nomsAffichesReconnusDansChaqueLangue() {
        val nutriments = AlimentExcelRow.ALL_NUTRIENTS.mapNotNull(AlimentExcelRow::nutrimentExact)
        for (langue in listOf("en", "zh", "fr")) {
            LocalizationManager.initialize(langue)
            val entetes = nutriments.joinToString(";") { "${nomTraduitNutriment(it)} (${it.unite})" }
            val valeurs = nutriments.indices.joinToString(";") { "${it + 1}" }
            val lu = AlimentExcelService().importFromCsv("UUID;Nom;$entetes\na;A;$valeurs")

            assertEquals(emptyList(), lu.inconnues.map { it.nutriment.nameToString() }, langue)
            val lues = lu.aliments.single().valMap.entries.associate { it.key.label to it.value.value }
            val attendues = nutriments.withIndex().associate { (i, nutriment) -> nutriment.label to i + 1.0 }
            assertEquals(attendues, lues, langue)
        }
    }

    @Test
    fun tableau_nutrimentsCochesCreesAvecLeursValeurs() = runDesktopComposeUiTest(width = 900, height = 900) {
        val lues = mapOf("poulet" to mapOf("PROTEINE" to 25.5), "riz" to mapOf("PROTEINE" to 7.0))
        runBlocking {
            ExcelFoodService(aliments, depots.biblioRefRepository).importFoodsFromCsv(tableau)
            assertEquals(lues, aliments.valeurs(), "rien avant la réponse")
        }
        setContent { ResultatsImports(animaux, reglages) }
        attendreTexte("Bore test (mg)")
        onNodeWithText("Stock test (g)").performClick()
        repondre("import.inconnus.creer")

        val attendues = mapOf(
            "poulet" to mapOf("PROTEINE" to 25.5, "BORE_TEST" to 1.2, "SILICE_TEST" to 4.0),
            "riz" to mapOf("PROTEINE" to 7.0, "SILICE_TEST" to 2.0)
        )
        assertEquals(attendues, runBlocking { aliments.valeurs() })
        assertEquals(listOf("BORE_TEST|Bore test|mg", "SILICE_TEST|Silice test|g"), nutrimentsCrees().sorted())

        // Déclarés, ils sont reconnus à l'import suivant
        runBlocking {
            ExcelFoodService(aliments, depots.biblioRefRepository)
                .importFoodsFromCsv("UUID;Nom;Bore test (mg/kg)\nriz;Riz;5", mergeNutrients = true)
            assertEquals(0.5, aliments.valeurs().getValue("riz")["BORE_TEST"])
        }
        assertEquals(emptyList(), aliments.valeursInconnues.value)
    }

    @Test
    fun json_refus_rienNEstCree() = runDesktopComposeUiTest(width = 900, height = 900) {
        val lu = AlimentEvJson(
            UUID = "poulet", nom = "Poulet", group = "", foodKind = "", espece = 0,
            valMap = mapOf(
                "a" to NutrientQuantity(25.5, "PROTEINE"), "b" to NutrientQuantity(7.0, "Glucosamine test"),
                "c" to NutrientQuantity(-1.0, "Absent test")
            )
        )
        runBlocking { reglages.importFoodsFromList(listOf(lu)) }
        setContent { ResultatsImports(animaux, reglages) }
        // Le bilan d'abord, la question ensuite
        onNodeWithText(translate("general.ok")).performClick()
        attendreTexte("Glucosamine test (g)")
        assertEquals(0, nombreDe("Absent test (g)"))
        repondre("import.inconnus.refuser")

        assertEquals(mapOf("poulet" to mapOf("PROTEINE" to 25.5)), runBlocking { aliments.valeurs() })
        assertEquals(emptyList(), nutrimentsCrees())
        assertNull(CustomNutrientRegistry.getByLabel("GLUCOSAMINE_TEST"))
        assertEquals(emptyList(), aliments.valeursInconnues.value)
    }

    @Test
    fun seulsLesAlimentsEcritsSontConcernes() = runBlocking {
        val service = ExcelFoodService(aliments, depots.biblioRefRepository)
        service.importFoodsFromCsv("UUID;Nom;Date MAJ\nriz;Riz;2026-05-01")
        service.importFoodsFromCsv(
            "UUID;Nom;Date MAJ;Bore test (mg)\nriz;Riz;2026-01-01;1\nble;Blé;2026-01-01;2", importOnlyIfNewer = true
        )
        assertEquals(listOf("ble" to 2.0), aliments.valeursInconnues.value.map { it.aliment to it.valeur })
    }

    @Test
    fun exportDeLApplication_codeSansDefinitionPropose() = runBlocking {
        val fichier = ApiEnvelope(
            version = "2.0.0", generatedAtEpochMs = 0, animals = emptyList(),
            foods = listOf(FoodApi(uuid = "poulet", name = "Poulet", nutrients = mapOf("K" to 0.7, "BORE_TEST" to 4.0)))
        )
        depots.exportImportRepository.importAll(fichier)
        assertEquals(emptyList(), aliments.valeursInconnues.value, "import que l'utilisateur ne suit pas")
        depots.exportImportRepository.importAll(fichier, ImportProgressListener({}, {}))
        aliments.creerNutriments(aliments.valeursInconnues.value)
        assertEquals(mapOf("K" to 0.7, "BORE_TEST" to 4.0), aliments.valeurs().getValue("poulet"))
    }

    @Test
    fun versionWeb_nutrimentsEtValeursEnregistresSurLeServeur() = runBlocking {
        val serveur = FauxServeur()
        val page = serveur.page()
        ExcelFoodService(page.aliments, page.bibliographie).importFoodsFromCsv(tableau)
        assertEquals(2, serveur.vivantes("NUTRIENT_VALUES").size)
        page.aliments.creerNutriments(page.aliments.valeursInconnues.value.filter { it.nutriment.label == "BORE_TEST" })
        assertEquals("Bore test", serveur.vivantes("CUSTOM_NUTRIENTS").single().texte("displayName"))
        assertEquals(1.2, serveur.page().aliments.valeurs().getValue("poulet")["BORE_TEST"])
    }

    @Test
    fun affichageDUneEtiquetteInconnue_montreLEtiquette() {
        assertEquals("BORE_TEST", nomDuNutriment("BORE_TEST"))
        val ligne = JsonObject(mapOf("nutrientLabel" to JsonPrimitive("BORE_TEST")))
        assertEquals("BORE_TEST", libelleLigneFiche("NUTRIENT_VALUES", ligne))
    }
}
