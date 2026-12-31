package fr.vetbrain.vetnutri_mp.Compte

import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Sync.lire
import fr.vetbrain.vetnutri_mp.Sync.siPresente
import kotlinx.serialization.Serializable

/** Nature d'une annonce ; libellé `annonce.nature.<nature>` (serveur : `Admin/SiteNotices::KINDS`). */
object NatureAnnonce {
    const val INFO = "info"
    const val MAINTENANCE = "maintenance"

    /** Actualité : montrée avec sa date sur la page de connexion de la version web, jamais en bandeau. */
    const val ACTUALITE = "news"
    val TOUTES = listOf(INFO, MAINTENANCE, ACTUALITE)
}

/** Annonce du site : texte brut écrit par un administrateur, montré pendant sa période. */
@Serializable
data class AnnonceSite(
        val id: String,
        val kind: String = NatureAnnonce.INFO,
        val fr: String = "",
        val en: String? = null,
        val zh: String? = null,
        val startsAt: String? = null,
        val endsAt: String? = null
) {
    /** Texte dans la [langue] de l'interface ; sans traduction, l'anglais puis le français. */
    fun texte(langue: String): String = when (langue) {
        "fr" -> fr
        "zh" -> zh ?: en ?: fr
        else -> en ?: fr
    }
}

/** Annonces lues : bandeaux ([notices]) et actualités ([news], absentes d'un serveur antérieur). */
@Serializable
data class ReponseAnnonces(val notices: List<AnnonceSite> = emptyList(), val news: List<AnnonceSite> = emptyList())

/** Annonces en cours ; route publique, lisible avant la connexion. */
interface ServiceAnnonces {
    /** Annonces dont la période couvre l'instant présent. */
    suspend fun enCours(): ReponseAnnonces
}

/** [ServiceAnnonces] par l'API ; aucune annonce d'un serveur qui n'en connaît pas. */
class ClientAnnonces(private val api: AppelApi) : ServiceAnnonces {
    override suspend fun enCours(): ReponseAnnonces =
            siPresente { api.lire<ReponseAnnonces>("GET", "/notices") } ?: ReponseAnnonces()
}
