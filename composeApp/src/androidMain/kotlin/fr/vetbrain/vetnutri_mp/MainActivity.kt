package fr.vetbrain.vetnutri_mp

import android.content.res.Resources
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import fr.vetbrain.vetnutri_mp.Localization.AndroidContext
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Theme.RessourcesALEchelle
import fr.vetbrain.vetnutri_mp.Utils.FullscreenManager

/** Activité unique de l'application Android. */
class MainActivity : ComponentActivity() {
    private val ressourcesALEchelle = RessourcesALEchelle { baseContext }

    override fun getResources(): Resources = ressourcesALEchelle.pour(super.getResources())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FullscreenManager.enableFullscreen(this)

        AndroidContext.appContext = applicationContext
        AndroidContext.setCurrentActivity(this)
        SelecteursFichiers.inscrire(this)

        // Langue du système ; celle qu'a choisie l'utilisateur est chargée ensuite
        LocalizationManager.initialize(resources.configuration.locales[0].language)

        setContent { ApplicationMobile() }
    }

    override fun onDestroy() {
        SelecteursFichiers.desinscrire(this, definitif = !isChangingConfigurations)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        AndroidContext.setCurrentActivity(this)
    }

    override fun onPause() {
        super.onPause()
        AndroidContext.clearCurrentActivity()
    }
}
