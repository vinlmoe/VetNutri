package fr.vetbrain.vetnutri_mp.Components

import kotlinx.serialization.Serializable

/** Actualité du site (texte brut), avec sa date déjà mise en forme. */
@Serializable
data class ActualiteConnexion(val date: String, val texte: String)

/**
 * Ce que montre le formulaire de connexion de la page (textes déjà traduits) ; ni l'adresse ni le mot de passe. La page
 * le reçoit en JSON et y lit ces noms.
 */
@Serializable
data class EtatFormulaireConnexion(
    /** Langue des textes, dite au navigateur et au lecteur d'écran. */
    val langue: String,
    val titre: String,
    val intro: String,
    val info: String?,
    val libelleEmail: String,
    val libelleMotDePasse: String,
    val libelleVoir: String,
    val introTotp: String,
    val libelleTotp: String,
    val totpDemande: Boolean,
    val erreur: String?,
    val enCours: Boolean,
    val libelleConnexion: String,
    /** Retour à l'adresse et au mot de passe, quand le code est demandé. */
    val libelleAutreCompte: String,
    val sansCompte: String,
    val libelleInscription: String,
    val libelleConditions: String,
    val adresseConditions: String,
    val libelleConfidentialite: String,
    val adresseConfidentialite: String,
    val titreRessources: String,
    val libelleGuide: String,
    val adresseGuide: String,
    val libelleGuideEnLigne: String,
    val adresseGuideEnLigne: String,
    val libelleTelecharger: String,
    val adresseTelecharger: String,
    /** Séparateur et liens « Continuer avec Google / Apple » (adresse vide : bouton masqué). */
    val libelleOu: String = "",
    val libelleGoogle: String = "",
    val adresseGoogle: String = "",
    val libelleApple: String = "",
    val adresseApple: String = "",
    /** Accès d'un étudiant sans compte (TP, TD) : même page, rechargée. */
    val libelleAccesPublic: String = "",
    val adresseAccesPublic: String = "",
    val libelleExamen: String = "",
    val adresseExamen: String = "",
    /** Nom et titres de l'auteur, au bas de la page. */
    val auteur: String = "",
    /** L'application est gratuite : dit sous le nom. */
    val gratuit: String = "",
    val libelleMotDePasseOublie: String = "",
    val adresseMotDePasseOublie: String = "",
    val libelleCours: String = "",
    val adresseCours: String = "",
    /** Actualités publiées par un administrateur, les plus récentes d'abord ; aucune : bloc masqué. */
    val titreActualites: String = "",
    val actualites: List<ActualiteConnexion> = emptyList()
)

/**
 * Formulaire de connexion en vrais champs de la page (version web), posé au-dessus du canevas de l'application, dont
 * les champs sont invisibles pour le gestionnaire de mots de passe du navigateur. Le mot de passe ne fait que passer :
 * il n'est gardé ni ici ni par l'application.
 */
interface FormulaireConnexionNavigateur {
    /** Montre le formulaire (ou le met à jour) ; [onConnecter] reçoit adresse, mot de passe, code. */
    fun afficher(
        etat: EtatFormulaireConnexion,
        onConnecter: (String, String, String) -> Unit,
        onAutreCompte: () -> Unit,
        onInscription: () -> Unit
    )

    /** Retire le formulaire et vide ses champs secrets. */
    fun masquer()

    /** Connexion acceptée par le serveur : le navigateur peut proposer de retenir l'identifiant. */
    fun connexionReussie()
}

/** Formulaire de la page courante ; null hors navigateur (tests, aperçus) : champs Compose. */
object ConnexionNavigateur {
    var formulaire: FormulaireConnexionNavigateur? = null
}
