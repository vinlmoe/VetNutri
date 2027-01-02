package fr.vetbrain.vetnutri_mp.View

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Components.BandeauxStatutEspeces
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.StatutEspece
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.verifierTextes
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** État d'une espèce (prise en charge, en test, expérimentale) montré à l'utilisateur. */
@OptIn(ExperimentalTestApi::class)
class StatutEspeceTest {
    @BeforeTest fun francais() = LocalizationManager.initialize("fr")

    @Test
    fun textesDansLesTroisLangues() =
        verifierTextes(StatutEspece.entries.flatMap { listOfNotNull(it.cleNom, it.cleExplication) })

    @Test
    fun choixDeLEspece_etatDansLaListePuisAvertissement() = runDesktopComposeUiTest(500, 900) {
        var espece by mutableStateOf(Espece.CHIEN)
        setContent { ChampEspece(espece) { espece = it } }
        assertEquals(1, nombreDe("Chien"))
        assertEquals(0, nombreDe("en cours de test", extrait = true))

        fun choisir(texte: String) {
            onNodeWithContentDescription("Espèce").performClick()
            waitForIdle()
            onNodeWithText(texte).performScrollTo().performClick()
            waitForIdle()
        }
        choisir("Cheval (en test)")
        assertEquals(Espece.CHEVAL, espece)
        assertEquals(1, nombreDe("Cheval : en cours de test", extrait = true))
        choisir("Furet (expérimental)")
        assertEquals(1, nombreDe("Furet : expérimental", extrait = true))
        choisir("Chat")
        assertEquals(0, nombreDe("expérimental", extrait = true))
    }

    @Test
    fun troupeauMixte_unAvertissementParEtat() = runDesktopComposeUiTest(500, 400) {
        setContent {
            BandeauxStatutEspeces(
                listOf(Espece.FURET, Espece.CHIEN, Espece.LAPIN, Espece.CHEVAL, Espece.LAPIN, Espece.INCONNUE)
            )
        }
        assertEquals(1, nombreDe("Lapin, Cheval : en cours de test", extrait = true))
        assertEquals(1, nombreDe("Furet : expérimental", extrait = true))
        assertEquals(0, nombreDe("Chien", extrait = true))
    }
}
