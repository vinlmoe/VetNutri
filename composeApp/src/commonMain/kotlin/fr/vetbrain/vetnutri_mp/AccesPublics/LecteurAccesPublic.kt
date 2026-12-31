package fr.vetbrain.vetnutri_mp.AccesPublics

import fr.vetbrain.vetnutri_mp.Data.jsonEchange
import fr.vetbrain.vetnutri_mp.Sync.decoderReponse
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.RegulateurDebit
import fr.vetbrain.vetnutri_mp.Sync.ReseauException
import fr.vetbrain.vetnutri_mp.Sync.messageDuServeur
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLPathPart
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable

/** Accès public vu d'un visiteur ; [book] : les corrigés d'un livre, sans date de fin. */
@Serializable
data class AccesVisite(
    val title: String = "",
    val instructions: String? = null,
    val expiresAt: String? = null,
    val book: Boolean = false,
    val files: List<FicheDAcces> = emptyList()
)

/** Fiche lue par un visiteur ; [content] : export anonymisé d'un animal. */
@Serializable
data class FicheVisitee(val id: String = "", val title: String = "", val content: String = "")

/**
 * Lecture d'un accès public, sans compte : deux adresses, en lecture seule. Ce client ne connaît ni
 * session, ni jeton, ni espace, et n'a aucune méthode qui écrive ; le code part dans un en-tête, pas
 * dans l'adresse (que gardent les journaux du serveur et l'historique du navigateur).
 */
class LecteurAccesPublic(private val http: HttpClient, adresseServeur: String) {
    private val base = "${adresseServeur.trimEnd('/')}/api/v1/public/access"

    /** Titre, consigne et fiches de l'accès ouvert par [code] ; [ApiException] 404 s'il n'ouvre rien. */
    suspend fun ouvrir(code: String): AccesVisite = lire("", code, AccesVisite.serializer())

    /** Fiche [ficheId] de l'accès ouvert par [code]. */
    suspend fun fiche(code: String, ficheId: String): FicheVisitee =
        lire("/files/${ficheId.encodeURLPathPart()}", code, FicheVisitee.serializer())

    private suspend fun <T> lire(suite: String, code: String, lecteur: KSerializer<T>): T {
        var reprises = 0
        while (true) {
            try {
                return lireUneFois(suite, code, lecteur)
            } catch (e: ApiException) {
                // Toute une classe ouvre la fiche en même temps, derrière la même adresse
                if (!e.debitDepasse || reprises++ >= RegulateurDebit.REPRISES) throw e
                delay(RegulateurDebit.attenteApresRefus(e))
            }
        }
    }

    private suspend fun <T> lireUneFois(suite: String, code: String, lecteur: KSerializer<T>): T =
        withContext(AppDispatchers.IO) {
            val (reponse, texte) = try {
                val r = http.get(base + suite) {
                    header("Accept", "application/json")
                    header(EN_TETE, code)
                }
                r to r.bodyAsText()
            } catch (e: Throwable) {
                // Navigateur : l'échec de fetch arrive en kotlin.Error, pas en Exception
                e.rethrowIfCancellation()
                throw ReseauException(translate("sync.erreur.injoignable"), e)
            }
            val statut = reponse.status.value
            if (statut in 200..299) return@withContext decoderReponse(texte) { decodeFromString(lecteur, it) }
            val erreur = lireErreur(texte)
            throw ApiException(
                statut, erreur.error.ifBlank { "http_$statut" }, messageDuServeur(erreur.error, erreur.message, statut),
                reponse.headers["Retry-After"]?.trim()?.toIntOrNull(), texte
            )
        }

    /** Erreur décrite par le serveur ; vide si la réponse n'est pas du JSON (panne d'un serveur intermédiaire). */
    private fun lireErreur(texte: String): ErreurLue = try {
        jsonEchange.decodeFromString(ErreurLue.serializer(), texte)
    } catch (e: IllegalArgumentException) {
        AppLog.d("LecteurAccesPublic", "Réponse d'erreur illisible : ${e.message}")
        ErreurLue()
    }

    @Serializable
    private data class ErreurLue(val error: String = "", val message: String = "")

    companion object {
        const val EN_TETE = "X-Public-Code"
    }
}
