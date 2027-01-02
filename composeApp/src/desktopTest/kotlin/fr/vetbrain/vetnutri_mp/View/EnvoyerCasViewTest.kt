package fr.vetbrain.vetnutri_mp.View

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Cas.ClientCas
import fr.vetbrain.vetnutri_mp.Cas.FauxServeurCas
import fr.vetbrain.vetnutri_mp.Cas.exportDeCas
import fr.vetbrain.vetnutri_mp.Components.AnonymizationDialog
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.NOM_ANIMAL_ANONYME
import fr.vetbrain.vetnutri_mp.Data.lireFichier
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.ViewModel.CasViewModel
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers

/** Ce que l'anonymisation retire et garde, dans l'envoi d'un cas pour avis et dans le partage en ligne. */
@OptIn(ExperimentalTestApi::class)
class EnvoyerCasViewTest {
    @BeforeTest fun francais() = LocalizationManager.initialize("fr")

    private val rex = AnimalEv(
        uuid = "a-1", id = "250268", nom = "Rex", ownerName = "Mme Durand",
        consultations = mutableListOf(ConsultationEv(uuid = "c-1", objectConsult = "Rex, puce 250268, à Durand"))
    )

    @Test
    fun leNomDeLAnimalSeGardeParDefautEtSeRetireAuChoix() = runDesktopComposeUiTest(900, 1600) {
        val api = FauxServeurCas()
        val modele = CasViewModel({ ClientCas(api) }, { "https://vetnutri.fr" }, Dispatchers.Unconfined)
        setContent { DialogueEnvoyerCas(modele, rex, { exportDeCas() }, {}) }

        val garder = onNodeWithText("Garder le nom de l'animal")
        garder.performScrollTo().assertIsOn()
        onNodeWithText("Le nom de l'animal est gardé.", substring = true).assertExists()
        // Sans anonymisation, rien à garder : la case disparaît
        onNodeWithText("Anonymiser (recommandé)").performScrollTo().performClick()
        garder.assertDoesNotExist()
        onNodeWithText("Anonymiser (recommandé)").performClick()
        garder.performScrollTo().performClick().assertIsOff()
        onNodeWithText("Retirés : noms de l'animal et du propriétaire", substring = true).assertExists()

        onNodeWithText("Envoyer").performClick()
        waitUntil("cas envoyé", 20_000) { api.contenu != null }
        assertEquals(NOM_ANIMAL_ANONYME, lireFichier(api.contenu).animals.single().name)
    }

    @Test
    fun leTitreProposePerdLesMemesNomsQueLaFiche() {
        fun titre(anonymiser: Boolean, garderNom: Boolean = true) =
            titreProposeDuCas(rex, anonymiser, garderNom, retourDe = null)
        assertEquals("Rex · Chien · Rex, puce […], à […]", titre(anonymiser = true))
        assertEquals("Cas pour avis · Chien · […], puce […], à […]", titre(anonymiser = true, garderNom = false))
        assertEquals("Rex · Chien · Rex, puce 250268, à Durand", titre(anonymiser = false))
    }

    /** Partage en ligne : la fenêtre dit exactement ce que fait anonymizeExportJson. */
    @Test
    fun laFenetreDuPartageDitCeQuiEstRetireEtCeQuiReste() = runDesktopComposeUiTest(700, 900) {
        setContent { AnonymizationDialog({ _, _ -> }, {}) }
        onNodeWithText("Retirés : le nom du propriétaire et le numéro d'identification", substring = true)
            .assertExists()
        onNodeWithText("Conservés : le nom de l'animal, sa date de naissance", substring = true).assertExists()
    }
}
