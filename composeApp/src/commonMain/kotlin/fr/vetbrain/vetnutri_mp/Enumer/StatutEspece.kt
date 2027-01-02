package fr.vetbrain.vetnutri_mp.Enumer

/**
 * Avancement d'une espèce dans l'application, du plus sûr au moins sûr. [cleNom] : texte de son nom suivi de l'état ;
 * [cleExplication] : texte de l'avertissement. Null toutes deux pour une espèce prise en charge, qui n'en a pas besoin.
 */
enum class StatutEspece(val cleNom: String?, val cleExplication: String?) {
    PRISE_EN_CHARGE(null, null),

    /** Référentiels, équations et aliments en place, encore en vérification. */
    EN_TEST("espece.statut.enTest.nom", "espece.statut.enTest.explication"),

    /** Données absentes ou incomplètes. */
    EXPERIMENTALE("espece.statut.experimentale.nom", "espece.statut.experimentale.explication")
}
