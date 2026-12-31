package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.Data.jsonEchange
import fr.vetbrain.vetnutri_mp.Utils.PlatformHttpClient
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Réponse de CrossRef ; seuls les champs utiles à une citation sont décrits. */
@Serializable
private data class CrossRefResponse(val message: CrossRefMessage)

/** Publication décrite par CrossRef. */
@Serializable
private data class CrossRefMessage(
    val author: List<CrossRefAuthor>? = null,
    val title: List<String>? = null,
    @SerialName("container-title") val containerTitle: List<String>? = null,
    val published: CrossRefDate? = null,
    val issued: CrossRefDate? = null,
    val volume: String? = null,
    val issue: String? = null,
    val page: String? = null,
    @SerialName("DOI") val doi: String? = null
)

/** Auteur : nom et prénom. */
@Serializable
private data class CrossRefAuthor(val family: String = "", val given: String = "")

/** Date CrossRef : `[[année, mois, jour]]`, mois et jour facultatifs. */
@Serializable
private data class CrossRefDate(@SerialName("date-parts") val dateParts: List<List<Int>>? = null) {
    val annee: Int?
        get() = dateParts?.firstOrNull()?.firstOrNull()
}

/** Référence bibliographique lue sur CrossRef ; [year] vaut 0 si la publication n'est pas datée. */
data class DoiImportResult(
    val firstAuthor: String,
    val year: Int,
    val completeRef: String
)

/** Recherche d'une publication par son DOI dans l'annuaire public CrossRef. */
object CrossRefService {
    /** Lit la publication [doi] ; échoue si elle est inconnue ou le service injoignable. */
    suspend fun importDoi(doi: String): DoiImportResult {
        val reponse = PlatformHttpClient.fetchJson("https://api.crossref.org/works/${doi.trim()}")
        val publication = jsonEchange.decodeFromString<CrossRefResponse>(reponse).message
        val annee = publication.published?.annee ?: publication.issued?.annee ?: 0
        return DoiImportResult(
            firstAuthor = publication.author?.firstOrNull()?.family.orEmpty(),
            year = annee,
            completeRef = publication.referenceComplete(annee, doi.trim())
        )
    }

    /** « Auteurs (année). Titre. Revue, volume(numéro), pages. DOI: … », sans les éléments absents. */
    private fun CrossRefMessage.referenceComplete(annee: Int, doiDemande: String): String {
        val auteurs = author.orEmpty()
            .map { listOf(it.family.trim(), it.given.trim()).filter(String::isNotEmpty).joinToString(" ") }
            .filter { it.isNotEmpty() }
            .joinToString(", ")
        val titre = title?.firstOrNull().orEmpty()
        val numero = volume?.trim().orEmpty() + issue?.trim().orEmpty().let { if (it.isEmpty()) "" else "($it)" }
        val pages = page?.trim().orEmpty()
        val identifiant = doi?.trim().orEmpty().ifEmpty { doiDemande }
        return buildString {
            if (auteurs.isNotEmpty()) append("$auteurs ")
            if (annee > 0) append("($annee). ")
            if (titre.isNotBlank()) append("$titre. ")
            append(containerTitle?.firstOrNull().orEmpty())
            if (numero.isNotEmpty()) append(", $numero")
            if (pages.isNotEmpty()) append(", $pages")
            if (identifiant.isNotEmpty()) append(". DOI: $identifiant")
        }.trim()
    }
}
