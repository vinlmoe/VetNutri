package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.VariablesEnergie
import fr.vetbrain.vetnutri_mp.View.AnalNut.ContexteBesoins
import fr.vetbrain.vetnutri_mp.View.AnalNut.SectionAlimentsRation
import fr.vetbrain.vetnutri_mp.View.ConsultationFullScreenEditView
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/**
 * Ce qui a été saisi n'est jamais perdu sans que l'utilisateur l'ait demandé : éditeur de consultation (retour, coche,
 * abandon, champ manquant), quantités tapées dans la liste des aliments, et ajustement rapide par kg de poids.
 */
@OptIn(ExperimentalTestApi::class)
class SaisieConsultationRationTest {
    private val brouillon = ConsultationEv(uuid = "c", date = LocalDate(2026, 12, 22))

    @BeforeTest
    fun francais() = LocalizationManager.initialize("fr")

    /** Éditeur affiché seul ; rend ce qui a été enregistré et le nombre d'abandons. */
    private fun essaiEditeur(
        consultation: ConsultationEv,
        nouvelle: Boolean = false,
        suivi: Boolean = false,
        action: ComposeUiTest.() -> Unit
    ): Pair<List<ConsultationEv>, Int> {
        val references = listOf(ReferenceEv(uuid = "ref", nom = "Entretien", espece = Espece.CHIEN))
        val recues = mutableListOf<ConsultationEv>()
        var abandons = 0
        runDesktopComposeUiTest(1000, 1600) {
            var affichee by mutableStateOf(true)
            setContent {
                if (affichee) ConsultationFullScreenEditView(
                    consultation = consultation, animalEspece = Espece.CHIEN, availableReferences = references,
                    nouvelle = nouvelle, suivi = suivi,
                    onBackPressed = { recues += it; affichee = false }, onCancel = { abandons++; affichee = false }
                )
            }
            waitForIdle()
            action()
            waitForIdle()
        }
        return recues to abandons
    }

    private fun ComposeUiTest.bouton(cle: String) {
        onNodeWithText(translate(cle)).performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.icone(cle: String) {
        onNodeWithContentDescription(translate(cle)).performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.retour() = icone("commun.retour")

    private fun ComposeUiTest.valider() = icone(LocalizationKeys.ConsultationEdit.CONFIRM_VALIDE)

    private fun ComposeUiTest.poids(valeur: String) {
        val champ = hasSetTextAction() and hasText(translate("consultation.edit.weightLabel"))
        onNode(champ).performTextReplacement(valeur)
    }

    @Test
    fun variableManquante_quitterLEcranEnregistreQuandMeme() = runDesktopComposeUiTest(1400, 900) {
        val reference = ReferenceEv(uuid = "ref", nom = "Croissance", espece = Espece.CHIEN)
            .apply { equationBEE = Equation(equationScript = "(254-135*BW/AW)*BW^0.75") }
        assertTrue(VariablesEnergie.variablesRequises(reference).isNotEmpty(), "le référentiel demande une variable")
        val references = listOf(reference)
        val recues = mutableListOf<ConsultationEv>()
        var affichee by mutableStateOf(true)
        setContent {
            if (affichee) ConsultationFullScreenEditView(
                consultation = brouillon.copy(weight = 5.0, referenceGeneraleId = "ref"),
                animalEspece = Espece.CHIEN, availableReferences = references,
                onBackPressed = { recues += it }, onCancel = {}
            )
        }
        poids("6")
        valider()
        assertEquals(0, recues.size, "variable manquante : le dire avant d'enregistrer")
        affichee = false
        waitForIdle()
        assertEquals(listOf("c"), recues.map { it.uuid })
    }

    @Test
    fun retour_enregistreLeBrouillonIncomplet() {
        val (recues, abandons) = essaiEditeur(brouillon, nouvelle = true) {
            poids("12,5")
            retour()
        }
        assertEquals(listOf(12.5 to null), recues.map { it.weight to it.referenceGeneraleId })
        assertEquals(0, abandons)
    }

    @Test
    fun nouvelleConsultationSansSaisie_nEstPasCreee() =
        assertEquals(emptyList<ConsultationEv>() to 1, essaiEditeur(brouillon, nouvelle = true) { retour() })

    @Test
    fun consultationDeSuivi_enregistreeMemeSansSaisie() {
        val (recues, _) = essaiEditeur(brouillon, nouvelle = true, suivi = true) { retour() }
        assertEquals(listOf("c"), recues.map { it.uuid })
    }

    @Test
    fun coche_enregistreAussiUneConsultationACompleter() {
        val (recues, _) = essaiEditeur(brouillon) {
            poids("12")
            valider()
            bouton("consultation.edit.completeLater")
        }
        assertEquals(listOf(12.0), recues.map { it.weight })
    }

    @Test
    fun completerMaintenant_conduitAuChampManquant() {
        val (recues, _) = essaiEditeur(brouillon.copy(referenceGeneraleId = "ref")) {
            valider()
            bouton("consultation.edit.completeNow")
            mainClock.advanceTimeBy(500)
            waitForIdle()
            onNode(isFocused() and hasSetTextAction()).performTextReplacement("8")
            waitForIdle()
            retour()
        }
        assertEquals(listOf(8.0), recues.map { it.weight })
    }

    @Test
    fun abandonner_demandeEtNEnregistreRien() {
        val resultat = essaiEditeur(brouillon) {
            poids("12")
            waitForIdle()
            bouton("consultation.edit.abandon")
            bouton(LocalizationKeys.ConsultationEdit.CANCEL_DIALOG_CONFIRM)
        }
        assertEquals(emptyList<ConsultationEv>() to 1, resultat)
    }

    /** Liste des aliments d'une ration, réduite à ce que règlent les essais. */
    @Composable
    private fun Aliments(
        ration: Ration,
        reference: ReferenceEv? = null,
        besoin: Double? = null,
        poids: Double? = null,
        compacte: Boolean = true,
        onAliments: (List<AlimentRation>) -> Unit = {},
        onQuantite: (String, Double) -> Unit = { _, _ -> }
    ) = SectionAlimentsRation(
        ration = ration,
        besoins = ContexteBesoins(reference, poidsAnimal = poids, poidsMetabolique = null, besoinStandard = besoin),
        equations = null, onAddAliment = {}, onMultiNutrientAdjustment = {}, onOpenRecipeDialog = {},
        onSaveRecipe = {}, showSnackbar = {}, isCompact = compacte,
        onUpdateAliments = { _, aliments -> onAliments(aliments) },
        onUpdateQuantite = onQuantite, onRemoveAliment = {}
    )

    private fun aliment(id: String, quantite: Double, contenu: AlimentEv.() -> Unit = {}) =
        AlimentRation(
            uuid = id, refAlimUnif = id, quantite = quantite, aliment = AlimentEv(uuid = id, nom = id).apply(contenu)
        )

    private fun ration(id: String, vararg aliments: AlimentRation) =
        Ration(uuid = id, name = id, alimentMutableList = aliments.toMutableList())

    private fun ComposeUiTest.crayon(n: Int) {
        onAllNodesWithContentDescription(translate("alimentItem.editQuantity"))[n].performClick()
        mainClock.advanceTimeBy(500)
        waitForIdle()
    }

    /**
     * Deux rations, a et b (affichée) puis c, 100 g partout : tape 350 pour a, joue [action], puis vérifie les
     * quantités de a, b et c.
     */
    private fun essaiQuantite(
        vararg attendues: Double,
        compacte: Boolean = true,
        action: ComposeUiTest.(changerDeRation: () -> Unit) -> Unit
    ) {
        val rations = mutableStateMapOf(
            "r1" to ration("r1", aliment("a", 100.0), aliment("b", 100.0)), "r2" to ration("r2", aliment("c", 100.0))
        )
        runDesktopComposeUiTest(1000, 800) {
            var affichee by mutableStateOf("r1")
            setContent {
                val ration = rations.getValue(affichee)
                Aliments(ration, compacte = compacte, onQuantite = { id, quantite ->
                    val aliments = rations.getValue(ration.uuid).alimentMutableList
                        .map { if (it.uuid == id) it.copy(quantite = quantite) else it }
                    rations[ration.uuid] = ration.copy(alimentMutableList = aliments.toMutableList())
                })
            }
            crayon(0)
            onNode(hasSetTextAction()).performTextReplacement("350")
            waitForIdle()
            action { affichee = "r2" }
            waitForIdle()
        }
        val quantites = listOf("r1", "r2").flatMap { rations.getValue(it).alimentMutableList }
        assertEquals(listOf("a", "b", "c").zip(attendues.asList()), quantites.map { it.uuid to it.quantite })
    }

    private fun passerALAlimentSuivant(compacte: Boolean) =
        essaiQuantite(350.0, 100.0, 100.0, compacte = compacte) {
            // La ligne en cours de saisie n'a plus de crayon : le seul restant est celui de b
            crayon(0)
            onNode(hasSetTextAction()).assertExists("l'aliment suivant passe en édition")
        }

    @Test
    fun quantiteTapee_gardeeEnPassantALAlimentSuivant() = passerALAlimentSuivant(compacte = true)

    @Test
    fun quantiteTapee_listeDefilante() = passerALAlimentSuivant(compacte = false)

    @Test
    fun entree_valideEtPasseALAlimentSuivant() = essaiQuantite(350.0, 80.0, 100.0) {
        onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Enter) }
        mainClock.advanceTimeBy(500)
        waitForIdle()
        onNode(hasSetTextAction()).performTextReplacement("80")
        onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Enter) }
        waitForIdle()
        onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun boutonPlusDUneAutreLigne_gardeLaQuantiteTapee() = essaiQuantite(350.0, 110.0, 100.0) {
        onNodeWithContentDescription(translate("alimentItem.increase", "b")).performClick()
    }

    @Test
    fun quantiteTapee_gardeeEnChangeantDeRation() = essaiQuantite(350.0, 100.0, 100.0) { changer -> changer() }

    /** Ajustement rapide d'une ration de cheval dont les protéines ont un seuil par kg de poids. */
    private fun ajustementRapide(poids: Double?, niveau: Reflevel): Map<String, Double> {
        val reference = ReferenceEv(uuid = "ref", nom = "Entretien", espece = Espece.CHEVAL)
            .apply { definirNutriment(1.26, NutrientMain.PROTEINE, niveau, UnitReqEnum.PERKG, BiblioRef()) }
        fun aliment(nom: String, proteines: Double, energie: Double) = aliment(nom, 1000.0) {
            setNutrient(NutrientMain.PROTEINE, proteines)
            setNutrient(NutrientMain.ENERGIE, energie)
        }
        val ration = ration("r", aliment("foin", 5.0, 180.0), aliment("soja", 45.0, 300.0))
        var recus = emptyList<AlimentRation>()
        runDesktopComposeUiTest(1000, 800) {
            setContent { Aliments(ration, reference, besoin = 16000.0, poids = poids, onAliments = { recus = it }) }
            icone(LocalizationKeys.AnalNut.QUICK_MULTI_NUTRIENT_ADJUSTMENT)
            waitUntil(timeoutMillis = 20_000) { recus.isNotEmpty() }
        }
        return recus.associate { it.uuid to it.quantite }
    }

    /** Un poids oublié met le besoin par kg à zéro : l'aliment riche en protéines tombe alors à 0 g sans le dire. */
    @Test
    fun ajustementRapide_seuilParKgDePoids() {
        // 500 kg × 1,26 g = 630 g de protéines, 1400 g de tourteau à 45 %
        for (niveau in listOf(Reflevel.OPTIMIN, Reflevel.MIN)) {
            val soja = ajustementRapide(500.0, niveau).getValue("soja")
            assertTrue(soja in 1300.0..1600.0, "$niveau : $soja g")
        }
        assertEquals(0.0, ajustementRapide(null, Reflevel.OPTIMIN).getValue("soja"))
    }
}
