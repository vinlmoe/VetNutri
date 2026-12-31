package fr.vetbrain.vetnutri_mp.Localization

import android.app.Activity
import android.content.Context
import java.lang.ref.WeakReference

/** Contexte de l'application et activité au premier plan, renseignés par `MainActivity`. */
object AndroidContext {
    lateinit var appContext: Context
    private var currentActivityRef: WeakReference<Activity>? = null

    fun setCurrentActivity(activity: Activity) {
        currentActivityRef = WeakReference(activity)
    }

    fun clearCurrentActivity() {
        currentActivityRef = null
    }

    fun getCurrentActivityOrNull(): Activity? = currentActivityRef?.get()
}
