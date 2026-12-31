package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Compte.DemandeConnexionExterne
import fr.vetbrain.vetnutri_mp.Compte.InscriptionExterne
import fr.vetbrain.vetnutri_mp.Compte.ResultatConnexionExterne
import fr.vetbrain.vetnutri_mp.Data.LignesFiche
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.Utils.ouNullSiVide
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonObject

/**
 * Ce que l'interface utilise de la synchronisation : [SyncManager] (applications installées) ou
 * [fr.vetbrain.vetnutri_mp.EnLigne.SynchronisationEnLigne] (version web).
 */
interface SynchronisationService : ServicesDuCompte {
    val etat: StateFlow<EtatSynchronisation>

    /**
     * Change quand des données faites ailleurs sont arrivées, ou quand un conflit a été tranché :
     * les listes et la fiche affichées sont alors relues.
     */
    val receptions: StateFlow<Reception>

    /**
     * Reçoit ce qui a été fait sur les autres postes, sans geste de l'utilisateur : retour dans
     * l'application, ouverture d'une fiche, puis à chaque [prochaineReception]. Rend la main à la fin
     * du passage. Sans effet hors session, ou si la dernière réception date de moins de
     * [ECART_RECEPTIONS_MS] ; un réseau coupé n'est pas signalé.
     */
    suspend fun recevoirModifications()

    /** Heure de la prochaine réception régulière ([RythmeReception]) ; 0 : aucune avant un premier passage. */
    val prochaineReception: StateFlow<Long>

    /** Démarrage de l'application : relit l'état et synchronise si l'appareil est associé. */
    suspend fun demarrer()

    /** Fermeture de l'application. */
    fun arreter()

    /**
     * L'appareil est associé à un espace : le catalogue vient du serveur, la mise à jour
     * automatique de la base intégrée au démarrage ne doit plus le remplacer.
     */
    suspend fun catalogueGereParLeServeur(): Boolean

    /** Enregistre l'adresse du serveur. Retourne un message d'erreur, ou null si elle est acceptée. */
    suspend fun definirServeur(adresse: String): String?

    /** [codeTotp] : après [ResultatConnexion.CodeRequis]. */
    suspend fun connecter(email: String, motDePasse: String, codeTotp: String? = null): ResultatConnexion

    /** Relit la liste des espaces du compte. */
    suspend fun rechargerEspaces(): List<EspaceApi>

    /** Fournisseurs d'identité proposés par le serveur (« Continuer avec Google / Apple »). */
    suspend fun fournisseursExternes(): List<String> = emptyList()

    /**
     * Commence une connexion par Google ou Apple : adresse à ouvrir dans le navigateur du système
     * et code de contrôle à montrer ; null si c'est impossible (raison dans [etat]).
     */
    suspend fun commencerConnexionExterne(fournisseur: String): DemandeConnexionExterne? = null

    /**
     * Essaie de terminer la connexion [demande] : [ResultatConnexionExterne.EnAttente] tant que
     * le navigateur n'a pas fini ; [codeTotp] et [inscription] si le serveur les a demandés.
     */
    suspend fun terminerConnexionExterne(
            demande: DemandeConnexionExterne,
            codeTotp: String? = null,
            inscription: InscriptionExterne? = null
    ): ResultatConnexionExterne =
            ResultatConnexionExterne.Erreur(translate("enLigne.sessionDansLaPage"), definitive = true)

    /** Nombre de lignes de l'appareil par table, montré avant le premier envoi. */
    suspend fun apercuEnvoiInitial(): ApercuEnvoiInitial

    /** Associe l'appareil à l'espace (aucun envoi : voir [envoyerDonneesLocales]). */
    suspend fun choisirEspace(espaceId: String): String?

    /**
     * Quitte l'espace associé (file d'attente et suivi effacés, compte et session gardés) puis
     * associe l'appareil à [espaceId]. Le premier envoi reste à faire.
     */
    suspend fun changerEspace(espaceId: String): String?

    /** Premier envoi de toutes les données de l'appareil vers l'espace choisi. */
    fun envoyerDonneesLocales(): Job

    /** Lance un passage (ou retourne celui en cours). */
    fun synchroniserMaintenant(): Job

    /** Interrompt le passage en cours ; rien n'est perdu. */
    fun annuler()

    /** Ferme la session ; l'appareil reste associé à l'espace. */
    suspend fun deconnecter()

    /**
     * Ferme la session et quitte l'espace. Les données restent sur l'appareil, rattachées à cet
     * espace : elles ne partiront que vers lui, si l'appareil y est de nouveau associé.
     */
    suspend fun dissocier()

    /**
     * Retire de l'appareil les lignes des espaces quittés (gardées après une dissociation ou un
     * changement d'espace, jamais envoyées ailleurs), sauf les fiches encore citées. Retourne le
     * nombre de lignes retirées.
     */
    suspend fun supprimerDonneesAnciensEspaces(): Int

    /** Versions écartées, avec le nom de leur fiche. */
    suspend fun conflitsAffiches(): List<ConflitAffiche>

    /** Conflits d'information consultés ; ceux où il faut choisir restent signalés. */
    suspend fun marquerConflitsVus()

    /** Les deux versions du conflit, champ par champ ou aliment par aliment. */
    suspend fun detailConflit(conflit: ConflitSync): DetailConflit

    /**
     * Choix de l'utilisateur ; [colonnes] : champs dont il reprend la version écartée
     * ([ChoixConflit.REPRENDRE]). Retourne un message d'erreur, ou null si c'est enregistré.
     */
    suspend fun trancherConflit(conflit: ConflitSync, choix: ChoixConflit, colonnes: Set<String> = emptySet()): String?

    /** Modifications refusées par le serveur. */
    suspend fun refusAffiches(): List<RefusAffiche>

    /** Remet les modifications refusées dans la file et relance un passage. */
    suspend fun reessayerRefus(): Job

    /** Portée d'une fiche du catalogue ; null si l'appareil n'est associé à aucun espace. */
    suspend fun statutFiche(table: String, id: String): StatutFicheSync?

    /**
     * Fiches remplacées par une nouvelle version présente sur l'appareil : identifiant cité →
     * identifiant de la version vivante la plus récente (chaîne `remplacePar` suivie).
     */
    suspend fun remplacements(table: String, ids: Collection<String>): Map<String, String>

    /** « Dupliquer dans ma base » : copie personnelle, reçue au passage suivant (lancé ici). */
    suspend fun dupliquer(table: String, id: String): ResultatActionSync

    /**
     * Lignes de la fiche [table]/[id] telle qu'elle est enregistrée (table → lignes, enfants
     * compris), au format des lignes Room ; null si la fiche est inconnue ou sans espace associé.
     */
    suspend fun lireFiche(table: String, id: String): LignesFiche? = null

    /**
     * Proposition pour la base partagée : [revision] = demande de révision d'une fiche partagée,
     * sinon fiche personnelle de l'espace à partager. [lignes] : contenu proposé d'une révision
     * (la fiche avec les corrections saisies) ; null : la fiche enregistrée, sans modification
     * (la demande ne porte alors que la justification).
     */
    suspend fun proposer(
            table: String,
            id: String,
            revision: Boolean,
            justification: String,
            source: String?,
            lignes: LignesFiche? = null
    ): ResultatActionSync

    /** Propositions du compte pour la base partagée. */
    suspend fun mesPropositions(): ResultatPropositions

    /**
     * Une base locale par espace (applications installées) : [changerEspace] ouvre la base de l'autre
     * espace, sans envoi ni mise de côté de l'espace actuel.
     */
    val basesParEspace: Boolean get() = false
}

/** Données arrivées d'ailleurs ; [catalogue] : aliments, référentiels ou autres fiches du catalogue compris. */
data class Reception(val numero: Long = 0, val catalogue: Boolean = false)

/** Deux réceptions sans geste de l'utilisateur ne se suivent pas de plus près. */
const val ECART_RECEPTIONS_MS = 20_000L

/** Lignes de l'appareil par table synchronisée (seulement les tables non vides). */
data class ApercuEnvoiInitial(val lignesParTable: Map<String, Int>) {
    val total: Int get() = lignesParTable.values.sum()
}

/** Portée d'une fiche du catalogue vue de l'appareil. */
enum class PorteeFiche {
    /** Fiche de l'espace, connue du serveur : modifiable, peut être proposée. */
    PERSONNELLE,
    /** Fiche pas encore envoyée : modifiable. */
    LOCALE,
    /** Base partagée : lecture seule. */
    PARTAGEE,
    /** Fiche d'un autre espace partagée par un groupe : lecture seule. */
    GROUPE,
    /** Fiche d'un espace quitté : reste sur l'appareil, n'est plus synchronisée. */
    ANCIEN_ESPACE
}

/** Portée d'une fiche du catalogue et sa place dans la suite des versions. */
data class StatutFicheSync(
        val portee: PorteeFiche,
        val version: Int? = null,
        /** Fiche dépréciée (remplacée ou retirée du marché). */
        val depreciee: Boolean = false,
        val remplacePar: String? = null
) {
    val lectureSeule: Boolean get() = portee == PorteeFiche.PARTAGEE || portee == PorteeFiche.GROUPE
}

/**
 * Issue d'une action sur la base partagée, [message] pour l'utilisateur ; [identifiant] : fiche ou
 * proposition créée.
 */
data class ResultatActionSync(val ok: Boolean, val message: String, val identifiant: String? = null)

/** Propositions du compte, ou [erreur] pour l'utilisateur. */
data class ResultatPropositions(val propositions: List<PropositionApi> = emptyList(), val erreur: String? = null)

/** Conflit et nom de sa fiche. */
data class ConflitAffiche(val conflit: ConflitSync, val libelle: String)

/** Modification refusée et nom de sa ligne. */
data class RefusAffiche(val modification: ModificationLocale, val libelle: String)

/** Libellé lisible d'une ligne (nom d'un aliment, d'un animal, date d'une consultation…). */
object LibellesSync {
    private val colonnes = mapOf(
            "FOOD" to listOf("nameDef", "name"),
            "ANIMALS" to listOf("nom"),
            "CONSULTATIONS" to listOf("date"),
            "WEIGHT" to listOf("date"),
            "RATIONS" to listOf("nomLibre", "name"),
            "RECETTES" to listOf("name"),
            "EQUATIONS" to listOf("name"),
            "REFERENCE_EV" to listOf("nom"),
            "BIBLIO_REFS" to listOf("firstAuthor"),
            "CUSTOM_NUTRIENTS" to listOf("displayName", "label"),
            "CONSULTATION_KEYWORDS" to listOf("label"),
            "HTML_SECTIONS" to listOf("title"),
            "HTML_SECTION_LIBRARIES" to listOf("name"),
            "MULTI_RATION_EXPLORATIONS" to listOf("nom"),
            "NUTRIENT_VALUES" to listOf("nutrientLabel"),
            "EXAM_GRADES" to listOf("animalName")
    )

    /** Première colonne descriptive remplie de [ligne] ; null si aucune ne l'est. */
    fun libelle(table: String, ligne: JsonObject?): String? =
            colonnes[table].orEmpty().firstNotNullOfOrNull { nom ->
                ligne?.texte(nom).ouNullSiVide()
            }
}

/** Nom de la seconde ration (ou recette), quand les deux versions sont gardées. */
fun nomAutreVersion(nom: String): String =
        if (nom.isBlank()) translate("sync.autreVersion") else translate("sync.autreVersionDe", nom)

/** Identité d'une ration gardée en double : elle se range après les [rations] de la consultation. */
fun copieDeRation(rations: Collection<JsonObject>): Fusion.Copie {
    var dernier = rations.maxOfOrNull { it.texte("number")?.toLongOrNull() ?: 0L } ?: 0L
    return Fusion.Copie(nouvelId = { genUUID() }, nom = ::nomAutreVersion, numero = { ++dernier })
}
