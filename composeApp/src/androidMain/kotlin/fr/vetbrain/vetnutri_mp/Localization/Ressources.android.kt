package fr.vetbrain.vetnutri_mp.Localization

import okio.Source
import okio.source

internal actual fun ouvrirRessource(name: String): Source = AndroidContext.appContext.assets.open(name).source()
