package fr.vetbrain.vetnutri_mp.AccesPublics

import fr.vetbrain.vetnutri_mp.Sync.ClientSansCompte
import fr.vetbrain.vetnutri_mp.Sync.decoderReponse
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import io.ktor.client.HttpClient
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable

/** Accès public vu d'un visiteur ; [book] : les corrigés d'un livre, sans date de fin. */
@Serializable
data class AccesVisite(
    val title: String = "",
    val instructions: String? = null,
    val expiresAt: String? = null,
    val book: Boolean = false,
    /** Les corrigés gardés à part se lisent. */
    val corrections: Boolean = false,
    val files: List<FicheDAcces> = emptyList()
)

/** Fiche lue par un visiteur ; [content] : export anonymisé d'un animal ; [correction] : son corrigé, s'il est montré. */
@Serializable
data class FicheVisitee(
    val id: String = "",
    val title: String = "",
    val content: String = "",
    val correction: String? = null
)

/**
 * Lecture d'un accès public, sans compte : deux adresses, en lecture seule. Ce client ne connaît ni
 * session, ni jeton, ni espace, et n'a aucune méthode qui écrive ; le code part dans un en-tête, pas
 * dans l'adresse (que gardent les journaux du serveur et l'historique du navigateur).
 */
class LecteurAccesPublic(http: HttpClient, adresseServeur: String) {
    private val client = ClientSansCompte(http, adresseServeur)

    /** Titre, consigne et fiches de l'accès ouvert par [code] ; [ApiException] 404 s'il n'ouvre rien. */
    suspend fun ouvrir(code: String): AccesVisite = lire("", code, AccesVisite.serializer())

    /** Fiche [ficheId] de l'accès ouvert par [code]. */
    suspend fun fiche(code: String, ficheId: String): FicheVisitee =
        lire("/files/${ficheId.encodeURLPathPart()}", code, FicheVisitee.serializer())

    private suspend fun <T> lire(suite: String, code: String, lecteur: KSerializer<T>): T =
        decoderReponse(client.texte(HttpMethod.Get, "/public/access$suite", EN_TETE to code)) {
            decodeFromString(lecteur, it)
        }

    companion object {
        const val EN_TETE = "X-Public-Code"
    }
}
