package fr.vetbrain.vetnutri_mp.Utils

/** Vrai sur iPhone et iPad. */
expect val isIosPlatform: Boolean

/** Vrai si l'écran se touche du doigt : téléphone, tablette, ou navigateur dont le pointeur principal est le doigt. */
expect val ecranTactile: Boolean

/** Vrai pour l'application de bureau, ou le navigateur, sous Windows. */
expect val isWindowsPlatform: Boolean

/** Vrai pour l'application Windows installée, et mise à jour, par le Microsoft Store. */
expect val installeeParMicrosoftStore: Boolean
