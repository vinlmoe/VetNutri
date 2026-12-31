package fr.vetbrain.vetnutri_mp.Utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import fr.vetbrain.vetnutri_mp.ecranAuPremierPlan
import fr.vetbrain.vetnutri_mp.feuilleDePartage
import platform.Foundation.NSURL

@Composable
actual fun rememberShareLauncher(): (String) -> Unit = remember {
    { texte ->
        // Une adresse partagée comme telle propose aussi le navigateur et les favoris
        val element: Any = texte.takeIf { it.startsWith("http") }?.let { NSURL.URLWithString(it) } ?: texte
        ecranAuPremierPlan()?.let { it.presentViewController(feuilleDePartage(listOf(element), it), true, null) }
    }
}
