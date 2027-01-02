package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.ParametresTypeTroupeau
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.TypeAnimalTroupeau
import fr.vetbrain.vetnutri_mp.Data.avecParametresType
import fr.vetbrain.vetnutri_mp.Data.manques
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** État d'un troupeau à une consultation : saisie des variables, puis besoin affiché et ce qu'il ne compte pas. */
@OptIn(ExperimentalTestApi::class)
class EtatTroupeauTest {
    @BeforeTest fun francais() = LocalizationManager.initialize("fr")

    private fun brebis(energie: String) =
        ReferenceEv(uuid = "ref", nom = "Brebis").apply { equationBEE = Equation(equationScript = energie) }

    private fun complement(script: String, nom: String = "", uuid: String = "c") =
        Equation(uuid = uuid, name = nom, equationScript = script, kind = EquationKind.ENERCOMP)

    private fun deplacement(vararg complements: Equation) =
        ReferenceEv(uuid = "mal", nom = "Déplacement", maladie = true)
            .apply { equationsNut = complements.toMutableList() }

    private fun groupe(nombre: Int) =
        listOf(TypeAnimalTroupeau(id = "b", nom = "Brebis", nombre = nombre, poids = 60.0))

    private fun etat(nombre: Int, variables: Map<String, Double>) = mutableListOf(
        ParametresTypeTroupeau("b", nombre = nombre, poids = 60.0, referenceId = "ref", variables = variables)
    )

    /** Deux brebis de 60 kg qui se déplacent. */
    private fun consultation(variables: Map<String, Double>) = ConsultationEv(
        uuid = "c", referencesMaladies = mutableListOf("mal"), parametresTroupeau = etat(2, variables)
    )

    /** Une variable effacée sort du calcul ; le poids, obligatoire, garde sa valeur jusqu'à la nouvelle. */
    @Test
    fun variableEffacee_nEstPlusDansLeCalcul_etCelleDUneMaladieSeSaisit() = runDesktopComposeUiTest(900, 900) {
        var consultation by mutableStateOf(
            ConsultationEv(uuid = "c", parametresTroupeau = etat(30, mapOf("wG" to 18.0)))
        )
        setContent {
            Column {
                EditeurEtatTroupeau(
                    types = groupe(30), consultation = consultation,
                    referencesDuGroupe = { listOf(brebis("100 * BW ^ 0.75 + wG")) },
                    onChange = { consultation = consultation.avecParametresType(it) },
                    maladies = listOf(deplacement(complement("D * BW")))
                )
            }
        }
        fun parametres() = consultation.parametresTroupeau.single()
        fun champ(texte: String) = onNode(hasSetTextAction() and hasText(texte))
        champ("wG").performTextClearance()
        waitForIdle()
        assertEquals(emptyMap(), parametres().variables)
        champ("D").performTextInput("2,5")
        waitForIdle()
        assertEquals(mapOf("D" to 2.5), parametres().variables)
        champ("60").performTextClearance()
        waitForIdle()
        assertEquals(60.0, parametres().poids)
    }

    /** Téléphone : le nom du groupe a toute la largeur ; le poids, vide au départ, se tape et s'efface. */
    @Test
    fun groupe_surTelephone_nomSurSaLigneEtPoidsVide() = runDesktopComposeUiTest(360, 900) {
        var types by mutableStateOf<List<TypeAnimalTroupeau>>(typesTroupeauParDefaut())
        setContent { EditeurTypesTroupeau(types, { types = it }, manques = { it.manques() }) }
        fun champ(cle: String) = onNode(hasSetTextAction() and hasText(translate(cle)))
        assertTrue(champ("troupeau.nomGroupe").fetchSemanticsNode().size.width > 300)
        onNodeWithText(translate("troupeau.poidsARenseigner")).assertExists()
        onNodeWithText(translate("troupeau.especeARenseigner")).assertExists()
        champ("troupeau.poidsMoyen").performTextInput("0")
        waitForIdle()
        champ("troupeau.poidsMoyen").performTextInput(".5")
        waitForIdle()
        assertEquals(0.5, types.single().poids)
        onNodeWithText(translate("troupeau.poidsARenseigner")).assertDoesNotExist()
        champ("troupeau.poidsMoyen").performTextClearance()
        waitForIdle()
        assertEquals(0.0, types.single().poids)
        onNodeWithText(translate("troupeau.poidsARenseigner")).assertExists()
    }

    /** Le détail d'une consultation donne le même besoin que l'analyse : énergie de la maladie comprise. */
    @Test
    fun detail_compteLEnergieDUneMaladie() = runDesktopComposeUiTest(900, 900) {
        setContent {
            DetailConsultationTroupeau(
                consultation(mapOf("D" to 2.0)), groupe(2),
                listOf(brebis("10 * BW"), deplacement(complement("D * 100"))), onEdit = {}, onDismiss = {}
            )
        }
        // 600 + 200 kcal par brebis
        onNodeWithText(translate("troupeau.besoinParIndividu", "800")).assertExists()
        onNodeWithText("1600", substring = true).assertExists()
    }

    /** Ce qui n'est pas compté, ou empêche le calcul, est écrit sous le besoin. */
    @Test
    fun detail_ditCeQuiNestPasCompte() = runDesktopComposeUiTest(900, 900) {
        val maladie = deplacement(complement("D * 100", "Trajet"), complement("PROTEINE * 2", "Pertes", uuid = "p"))
        var variables by mutableStateOf(emptyMap<String, Double>())
        setContent {
            DetailConsultationTroupeau(
                consultation(variables), groupe(2), listOf(brebis("10 * BW"), maladie), onEdit = {}, onDismiss = {}
            )
        }
        val distance = translate("variable.nom.D")
        onNodeWithText(translate("troupeau.besoinIncomplet")).assertExists()
        onNodeWithText(distance, substring = true).assertExists()
        onNodeWithText(translate("troupeau.pb.complementRation", "Pertes")).assertExists()
        variables = mapOf("D" to 2.0)
        waitForIdle()
        onNodeWithText(distance, substring = true).assertDoesNotExist()
        onNodeWithText(translate("troupeau.besoinParIndividu", "800")).assertExists()
        onNodeWithText(translate("troupeau.pb.complementRation", "Pertes")).assertExists()
    }
}
