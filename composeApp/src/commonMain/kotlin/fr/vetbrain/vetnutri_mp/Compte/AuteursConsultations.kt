package fr.vetbrain.vetnutri_mp.Compte

import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Sync.cheminEspace
import fr.vetbrain.vetnutri_mp.Sync.lire
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.Serializable

/** Compte qui a écrit une ligne ; [displayName] null si le compte n'existe plus. */
@Serializable
data class AuteurLigne(val userId: String = "", val displayName: String? = null)

/** Qui a créé et modifié en dernier une consultation (enregistré par le serveur à chaque écriture). */
@Serializable
data class AuteursConsultation(
        val consultationId: String = "",
        val createdBy: AuteurLigne? = null,
        val createdAt: String? = null,
        val updatedBy: AuteurLigne? = null,
        val updatedAt: String? = null
)

/** Traçabilité des consultations d'un espace (compte connecté, espace ouvert ou associé). */
interface ServiceAuteurs {
    /** Auteurs des consultations de l'animal, par identifiant de consultation. */
    suspend fun auteursConsultations(animalId: String): Map<String, AuteursConsultation>
}

/** [ServiceAuteurs] par l'API, pour l'espace [espaceId]. */
class ClientAuteurs(private val api: AppelApi, private val espaceId: String) : ServiceAuteurs {

    override suspend fun auteursConsultations(animalId: String): Map<String, AuteursConsultation> {
        val chemin = cheminEspace(espaceId, "/consultations/authors?animalId=${animalId.encodeURLParameter()}")
        return api.lire<Reponse>("GET", chemin).consultations.associateBy { it.consultationId }
    }

    @Serializable
    private data class Reponse(val consultations: List<AuteursConsultation> = emptyList())
}
