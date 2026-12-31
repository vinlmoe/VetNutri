package fr.vetbrain.vetnutri_mp.Utils

/**
 * Version web : vrai tant que fermer la page perdrait quelque chose que l'utilisateur doit encore
 * décider ; le navigateur demande alors confirmation. Sans effet dans les applications installées.
 */
object AvertissementFermeture {
    var actif: Boolean = false
}
