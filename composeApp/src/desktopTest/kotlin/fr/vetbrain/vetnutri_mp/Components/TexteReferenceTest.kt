package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Un clic sur le DOI ouvre la publication ; ailleurs sur la carte, il garde son effet habituel. */
@OptIn(ExperimentalTestApi::class)
class TexteReferenceTest {
    private val ouvertes = mutableListOf<String>()
    private var cartes = 0
    private val navigateur = object : UriHandler {
        override fun openUri(uri: String) {
            ouvertes += uri
        }
    }

    @BeforeTest fun francais() = LocalizationManager.initialize("fr")

    private fun ComposeUiTest.afficher(contenu: @Composable () -> Unit) =
        setContent { CompositionLocalProvider(LocalUriHandler provides navigateur, contenu) }

    @Test
    fun leDoiSOuvre_etLeResteDeLaCarteModifieLaReference() = runDesktopComposeUiTest(width = 900, height = 300) {
        afficher {
            Column(Modifier.clickable { cartes++ }) {
                TexteReference(BiblioRef(uuid = "a", completeRef = "10.1234/abcdefghij. Suite de la référence"))
            }
        }
        val texte = onNode(hasText("Suite de la référence", substring = true), useUnmergedTree = true)
        texte.performMouseInput { click(Offset(20f, height / 2f)) }
        assertEquals(listOf("https://doi.org/10.1234/abcdefghij") to 0, ouvertes.toList() to cartes)
        texte.performMouseInput { click(Offset(width - 10f, height / 2f)) }
        assertEquals(1 to 1, ouvertes.size to cartes)
    }

    @Test
    fun boutonsPresentsSeulementQuandIlYAQuelqueChoseAOuvrir() = runDesktopComposeUiTest(width = 900, height = 400) {
        afficher {
            Column {
                IconeOuvrirReference(BiblioRef(uuid = "a", completeRef = "NRC2006"))
                BoutonOuvrirReference("Product Book scientifique 2026.pdf")
                IconeOuvrirReference(BiblioRef(uuid = "b", completeRef = "Voir https://exemple.test/a."))
                BoutonOuvrirReference("Freeman 2006", "doi = {10.1111/x},")
            }
        }
        // Un seul de chaque : les deux premiers n'ont rien à ouvrir
        onNodeWithContentDescription(translate("biblioRef.ouvrir")).performClick()
        onNodeWithText(translate("biblioRef.ouvrir")).performClick()
        assertEquals(listOf("https://exemple.test/a", "https://doi.org/10.1111/x"), ouvertes)
    }

    @Test
    fun ladresseDUneFicheDansUneCompositionSOuvre() = runDesktopComposeUiTest(width = 900, height = 300) {
        val fiche = "https://exemple.test/fr/boutique/aliment-cheval-1/care-one,300.html"
        afficher {
            Column {
                TexteAvecLiens("$fiche : fiche consultée le 29/12/2026. Composition : orge")
                TexteAvecLiens("Composition : avoine")
                BoutonOuvrirReference("Composition : orge. Fiche : $fiche", libelle = "Ouvrir la fiche")
                BoutonOuvrirReference("Composition : avoine", libelle = "Ouvrir la fiche")
            }
        }
        val texte = onNodeWithText("fiche consultée", substring = true)
        texte.performMouseInput { click(Offset(20f, height / 2f)) }
        assertEquals(listOf(fiche), ouvertes)
        texte.performMouseInput { click(Offset(width - 5f, height / 2f)) }
        onNodeWithText("Composition : avoine").performMouseInput { click(Offset(20f, height / 2f)) }
        assertEquals(listOf(fiche), ouvertes)
        // Un seul bouton : l'autre composition n'a pas d'adresse
        onNodeWithText("Ouvrir la fiche").performClick()
        assertEquals(listOf(fiche, fiche), ouvertes)
    }

    /** Loupe d'un aliment dans une ration : la fiche s'ouvre sans faire défiler les nutriments. */
    @Test
    fun laLoupeDUnAlimentOuvreSaFiche() = runDesktopComposeUiTest(width = 900, height = 700) {
        val fiche = "https://exemple.test/care-one,300.html"
        var aliment by mutableStateOf(
            AlimentEv(
                uuid = "a", nom = "Care One",
                ingredients = "Composition : orge. Fiche consultée le 29/12/2026 : $fiche"
            )
        )
        afficher { IngredientCompositionDialog(aliment, null, onDismiss = {}) }
        onNodeWithText("Composition : orge", substring = true).assertExists()
        onNodeWithText(translate("food_edit.ouvrir_fiche")).performClick()
        assertEquals(listOf(fiche), ouvertes)
        aliment = AlimentEv(uuid = "b", nom = "Avoine")
        onNodeWithText(translate("food_edit.ouvrir_fiche")).assertDoesNotExist()
        onNodeWithText(translate("recipe.detail.ingredients")).assertDoesNotExist()
    }
}
