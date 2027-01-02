package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Administration.ecranAdministration
import fr.vetbrain.vetnutri_mp.Compte.ClientCompte
import fr.vetbrain.vetnutri_mp.Compte.MessageSite
import fr.vetbrain.vetnutri_mp.Compte.ReponseMessages
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.SynchronisationService
import fr.vetbrain.vetnutri_mp.Theme.VetNutriTheme
import fr.vetbrain.vetnutri_mp.Utils.apiDeTest
import fr.vetbrain.vetnutri_mp.ViewModel.faux
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

/** Fenêtres des messages : un texte long défile dans son champ, sans déplacer le reste. */
@OptIn(ExperimentalTestApi::class)
class MessagesSiteViewTest {
    @BeforeTest
    fun francais() = LocalizationManager.initialize("fr")

    /** Dix messages : plus haut que l'écran d'un téléphone. */
    private val api = apiDeTest { _, _, _ ->
        Json.encodeToString(ReponseMessages((1..10).map { MessageSite("$it", message = "Idée numéro $it") }, 10))
    }

    /** Fenêtre [contenu] sur un téléphone, puis long texte tapé jusqu'au bout ([verifierLaSaisie]). */
    private fun surTelephone(
        contenu: @Composable () -> Unit,
        ouvrir: ComposeUiTest.() -> Unit,
        titre: String,
        repere: String,
        bouton: String
    ) = runDesktopComposeUiTest(width = 390, height = 700) {
        setContent { VetNutriTheme { Surface(Modifier.fillMaxSize(), content = contenu) } }
        ouvrir()
        waitForIdle()
        verifierLaSaisie(translate(titre), translate(repere), translate(bouton))
    }

    /** Rien ne bouge au-dessus du champ pendant la saisie, et les boutons restent sous lui. */
    private fun ComposeUiTest.verifierLaSaisie(titre: String, repere: String, bouton: String) {
        fun haut(texte: String) = onNodeWithText(texte).getBoundsInRoot().top
        // La fenêtre reste centrée : seul l'écart entre le titre et le contenu compte
        fun ecart() = (haut(repere) - haut(titre)).value
        assertTrue(haut(titre) >= 8.dp, "titre coupé : ${haut(titre)}")
        val avant = ecart()
        val champ = onAllNodes(hasSetTextAction()).onLast()
        champ.performClick()
        champ.performTextInput((1..60).joinToString("\n") { "ligne $it" })
        waitForIdle()
        champ.performTextInputSelection(
            TextRange(champ.fetchSemanticsNode().config[SemanticsProperties.EditableText].length)
        )
        waitForIdle()
        assertEquals(avant, ecart(), 1f, "le contenu a glissé sous le titre")
        assertTrue(haut(titre) >= 8.dp, "titre coupé après la saisie : ${haut(titre)}")
        assertTrue(champ.getBoundsInRoot().bottom <= haut(bouton), "le champ passe sous les boutons")
    }

    @Test
    fun ecrireUnLongMessage() {
        val synchronisation = faux<SynchronisationService> { nom, _ -> if (nom == "compte") ClientCompte(api) else null }
        surTelephone(
            { DialogueMessagesSite(synchronisation) {} },
            { attendreTexte(translate("message.miens")) },
            titre = "message.titre", repere = "message.nature.bug", bouton = "commun.envoyer"
        )
    }

    @Test
    fun relireUnLongExport() {
        val viewModel = api.ecranAdministration()
        viewModel.chargerMessages()
        surTelephone(
            { Column { OngletMessages(viewModel, viewModel.ecran.value, "") } },
            { onNodeWithText(translate("admin.messages.ia.exporter", "10")).performClick() },
            titre = "admin.messages.ia.titre", repere = "admin.messages.ia.relire", bouton = "general.copy"
        )
    }
}
