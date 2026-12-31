package fr.vetbrain.vetnutri_mp.Recherche

import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Sync.cheminEspace
import fr.vetbrain.vetnutri_mp.Sync.corpsJson
import fr.vetbrain.vetnutri_mp.Sync.lire
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.Serializable

/**
 * Version de la règle de confidentialité dont le texte est livré avec l'application
 * (`recherche.info`, `recherche.mention.texte`). C'est elle qu'on envoie avec l'accord : une
 * application ancienne face à un serveur dont la règle a changé reçoit 409 `policy_outdated` au
 * lieu d'enregistrer un accord pour un texte jamais affiché. À changer avec ces textes, en même
 * temps que `ResearchConsents::POLICY_VERSION` du serveur (vérifié par `RechercheTest`).
 */
const val VERSION_TEXTE_RECHERCHE = "2026-12"

/**
 * Recherche sur données anonymisées vue de l'application, pour l'espace ouvert (version web) ou
 * associé (application installée) : accord de l'espace (responsable) et opposition d'un client
 * pour son animal (« Exclure de la recherche »). Les deux sont tenus par le serveur, hors du
 * schéma Room et de la synchronisation. Conception : docs/RECHERCHE_DONNEES_ANONYMISEES.tex.
 */
interface ServiceRecherche {
    /** Accord de l'espace et son historique. */
    suspend fun accord(): AccordRecherche

    /** Donne ([accord] vrai, pour la version [versionRegle] affichée) ou retire l'accord de l'espace. */
    suspend fun definirAccord(accord: Boolean, versionRegle: String): AccordRecherche

    /** Opposition enregistrée pour un animal. */
    suspend fun exclusion(animalId: String): ExclusionRecherche

    /** Enregistre l'opposition du client ([exclu] vrai) ou la retire. */
    suspend fun definirExclusion(animalId: String, exclu: Boolean): ExclusionRecherche
}

/** Accord de l'espace pour la recherche, et ses décisions passées. */
@Serializable
data class AccordRecherche(
        val workspaceId: String = "",
        /** Faux pour une école : jamais extraite. */
        val eligible: Boolean = true,
        /** Responsable de l'espace (titulaire pour un espace personnel). */
        val canDecide: Boolean = false,
        /** Accord en vigueur, donné pour la version actuelle de la règle. */
        val granted: Boolean = false,
        val policyVersion: String? = null,
        val currentPolicyVersion: String = "",
        /** Accord donné pour une version antérieure de la règle : à renouveler. */
        val outdated: Boolean = false,
        val decidedAt: String? = null,
        val decidedByMe: Boolean = false,
        val history: List<DecisionRecherche> = emptyList()
)

/** Accord donné ou retiré, pour une version de la règle. */
@Serializable
data class DecisionRecherche(
        val granted: Boolean,
        val policyVersion: String,
        val decidedAt: String? = null,
        val decidedByMe: Boolean = false
)

/** Opposition d'un client à la réutilisation des données de son animal. */
@Serializable
data class ExclusionRecherche(
        val animalId: String,
        val optedOut: Boolean = false,
        val decidedAt: String? = null,
        /** Faux pour le rôle lecture : l'opposition se lit mais ne se modifie pas. */
        val canChange: Boolean = true
)

/** [ServiceRecherche] par l'API (`/workspaces/{id}/research/…`), pour les deux clients (voir [AppelApi]). */
class ClientRecherche(private val api: AppelApi, private val espaceId: String) : ServiceRecherche {

    private fun cheminOpposition(animalId: String) =
            cheminEspace(espaceId, "/research/opt-outs/${animalId.encodeURLPathPart()}")

    override suspend fun accord(): AccordRecherche = api.lire("GET", cheminEspace(espaceId, "/research/consent"))

    override suspend fun definirAccord(accord: Boolean, versionRegle: String): AccordRecherche =
            api.lire("PUT", cheminEspace(espaceId, "/research/consent"), corpsJson(CorpsAccord(accord, versionRegle)))

    override suspend fun exclusion(animalId: String): ExclusionRecherche = api.lire("GET", cheminOpposition(animalId))

    override suspend fun definirExclusion(animalId: String, exclu: Boolean): ExclusionRecherche =
            if (exclu) api.lire("PUT", cheminOpposition(animalId), "{}")
            else api.lire("DELETE", cheminOpposition(animalId))

    @Serializable
    private data class CorpsAccord(val granted: Boolean, val policyVersion: String)
}
