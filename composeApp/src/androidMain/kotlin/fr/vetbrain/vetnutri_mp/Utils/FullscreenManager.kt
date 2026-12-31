package fr.vetbrain.vetnutri_mp.Utils

import android.app.Activity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** Affichage plein écran de l'application Android. */
object FullscreenManager {

    /** Vrai si l'application tourne dans le conteneur Android (ARC) de Chrome OS. */
    private fun isRunningOnChromeOS(activity: Activity): Boolean =
        activity.packageManager.hasSystemFeature("org.chromium.arc")

    /**
     * Masque les barres d'état et de navigation. Sans effet sur Chrome OS, qui gère ses barres : la barre des tâches
     * serait cachée et la fenêtre ne pourrait plus être déplacée.
     */
    fun enableFullscreen(activity: Activity) {
        if (isRunningOnChromeOS(activity)) return
        val window = activity.window
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}
