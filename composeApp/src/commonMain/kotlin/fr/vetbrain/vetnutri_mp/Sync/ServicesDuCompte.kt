package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.AccesPublics.ClientAccesPublics
import fr.vetbrain.vetnutri_mp.AccesPublics.ServiceAccesPublics
import fr.vetbrain.vetnutri_mp.Administration.ClientAdministration
import fr.vetbrain.vetnutri_mp.Administration.ServiceAdministration
import fr.vetbrain.vetnutri_mp.Cas.ClientCas
import fr.vetbrain.vetnutri_mp.Cas.ServiceCas
import fr.vetbrain.vetnutri_mp.Compte.ClientAnnonces
import fr.vetbrain.vetnutri_mp.Compte.ClientAuteurs
import fr.vetbrain.vetnutri_mp.Compte.ClientCompte
import fr.vetbrain.vetnutri_mp.Compte.ClientIdentiteEspace
import fr.vetbrain.vetnutri_mp.Compte.ClientMembres
import fr.vetbrain.vetnutri_mp.Compte.ServiceAnnonces
import fr.vetbrain.vetnutri_mp.Compte.ServiceAuteurs
import fr.vetbrain.vetnutri_mp.Compte.ServiceCompte
import fr.vetbrain.vetnutri_mp.Compte.ServiceIdentiteEspace
import fr.vetbrain.vetnutri_mp.Compte.ServiceMembres
import fr.vetbrain.vetnutri_mp.Examens.ClientExamens
import fr.vetbrain.vetnutri_mp.Examens.ServiceExamens
import fr.vetbrain.vetnutri_mp.Recherche.ClientProgrammes
import fr.vetbrain.vetnutri_mp.Recherche.ClientProgrammesAdmin
import fr.vetbrain.vetnutri_mp.Recherche.ClientRecherche
import fr.vetbrain.vetnutri_mp.Recherche.ServiceProgrammes
import fr.vetbrain.vetnutri_mp.Recherche.ServiceProgrammesAdmin
import fr.vetbrain.vetnutri_mp.Recherche.ServiceRecherche

/**
 * Services du site offerts à un compte connecté. Chacun est null sans session ouverte (ou sans
 * espace, pour ceux qui en dépendent) : la fonction est alors masquée ou expliquée, et une
 * application sans compte n'appelle jamais le serveur.
 */
interface ServicesDuCompte {

    /** API avec la session du compte ; null sans session ouverte. */
    suspend fun apiDuCompte(): AppelApi?

    /** Espace ouvert dans la page ou associé à l'appareil ; null : aucun. */
    suspend fun espaceCourant(): String?

    /** Notation d'examen en ligne : écoles, copies rendues, notes publiées. */
    suspend fun examens(): ServiceExamens? = apiDuCompte()?.let { ClientExamens(it) }

    /** Recherche sur données anonymisées (accord de l'espace, opposition par animal). */
    suspend fun recherche(): ServiceRecherche? = avecEspace(::ClientRecherche)

    /** Programmes de recherche où un vétérinaire de l'espace inclut ses animaux. */
    suspend fun programmes(): ServiceProgrammes? = avecEspace(::ClientProgrammes)

    /** Programmes de recherche décrits par l'administrateur (mêmes refus que [administration]). */
    suspend fun programmesAdmin(): ServiceProgrammesAdmin? = apiDuCompte()?.let { ClientProgrammesAdmin(it) }

    /** « Mon compte » : export des données, suppression du compte, conditions d'utilisation. */
    suspend fun compte(): ServiceCompte? = apiDuCompte()?.let { ClientCompte(it) }

    /**
     * Administration du site ; le serveur refuse (403) un compte non administrateur ou sans double
     * authentification.
     */
    suspend fun administration(): ServiceAdministration? = apiDuCompte()?.let { ClientAdministration(it) }

    /** Traçabilité des consultations de l'espace : qui a créé, qui a modifié. */
    suspend fun auteurs(): ServiceAuteurs? = avecEspace(::ClientAuteurs)

    /** Cas envoyés pour avis ou correction (hors examen aussi). */
    suspend fun cas(): ServiceCas? = apiDuCompte()?.let { ClientCas(it) }

    /** Accès publics de l'enseignant : fiches lues sans compte en travaux pratiques et dirigés. */
    suspend fun accesPublics(): ServiceAccesPublics? = apiDuCompte()?.let { ClientAccesPublics(it) }

    /** Membres, rôles et clés d'invitation des espaces partagés du compte. */
    suspend fun membres(): ServiceMembres? = apiDuCompte()?.let { ClientMembres(it) }

    /** Coordonnées et logo des espaces (en-tête des comptes rendus et ordonnances). */
    suspend fun identiteEspaces(): ServiceIdentiteEspace? = apiDuCompte()?.let { ClientIdentiteEspace(it) }

    /** Annonces du site : maintenance, nouveauté. */
    suspend fun annonces(): ServiceAnnonces? = apiDuCompte()?.let { ClientAnnonces(it) }

    private suspend fun <T> avecEspace(service: (AppelApi, String) -> T): T? {
        val espace = espaceCourant() ?: return null
        return apiDuCompte()?.let { service(it, espace) }
    }
}
