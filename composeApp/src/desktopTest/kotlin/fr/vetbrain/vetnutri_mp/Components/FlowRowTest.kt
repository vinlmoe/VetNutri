package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test

/** Rangées avec retour à la ligne : aucun élément, éléments à la ligne, élément trop large. */
@OptIn(ExperimentalTestApi::class)
class FlowRowTest {

    /** Rangées dans un écran de 400 dp de large, espacées de 6 dp en largeur et de 4 dp en hauteur. */
    private fun rangees(contenu: @Composable () -> Unit, verifier: ComposeUiTest.() -> Unit) =
        runDesktopComposeUiTest(width = 400, height = 300) {
            setContent {
                Column {
                    FlowRow(
                        Modifier.testTag("rangees"), mainAxisSpacing = 6.dp, crossAxisSpacing = 4.dp, content = contenu
                    )
                }
            }
            verifier()
        }

    private fun ComposeUiTest.noeud(etiquette: String) = onNodeWithTag(etiquette, useUnmergedTree = true)

    /** Un cas envoyé pour avis sans pastille : une hauteur négative arrêterait tout l'écran. */
    @Test
    fun sansElement_hauteurNulle() = rangees({}) { noeud("rangees").assertHeightIsEqualTo(0.dp) }

    @Test
    fun retourALaLigne() = rangees({ repeat(3) { Box(Modifier.size(150.dp, 20.dp)) } }) {
        noeud("rangees").assertHeightIsEqualTo(44.dp)
    }

    @Test
    fun elementTropLarge_pasDeRangeeVideAvantLui() =
        rangees({ Box(Modifier.size(399.dp, 20.dp).testTag("large")) }) {
            noeud("large").assertTopPositionInRootIsEqualTo(0.dp)
            noeud("rangees").assertHeightIsEqualTo(20.dp)
        }
}
