package fr.vetbrain.vetnutri_mp.Utils

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun rememberShareLauncher(): (String) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { texte ->
            val envoi = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, texte)
            context.startActivity(Intent.createChooser(envoi, null))
        }
    }
}
