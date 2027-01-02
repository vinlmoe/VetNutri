package fr.vetbrain.vetnutri_mp.Recherche

import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Sync.cheminEspace
import fr.vetbrain.vetnutri_mp.Sync.corpsJson
import fr.vetbrain.vetnutri_mp.Sync.lire
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.Serializable

/**
 * Programmes de recherche vus de la fiche d'un animal : critères, documents, inclusion et retrait.
 * Tenus par le serveur, hors du schéma Room et de la synchronisation ; l'inclusion ne transmet
 * aucune donnée du dossier. Conception : docs/PROGRAMMES_DE_RECHERCHE.tex.
 */
interface ServiceProgrammes {
    /** Programmes ouverts à cet animal, et ceux où il est inclus. */
    suspend fun programmes(animalId: String): ProgrammesAnimal

    /**
     * Inclut l'animal, tous les critères de [programme] vérifiés ; [dateConsentement] (AAAA-MM-JJ) :
     * signature du consentement, si le programme le demande.
     */
    suspend fun inclure(programme: ProgrammeRecherche, animalId: String, dateConsentement: String?)

    /** Retire l'animal du programme. */
    suspend fun retirer(programmeId: String, animalId: String)

    suspend fun document(programmeId: String, documentId: String): FichierProgramme
}

/** Programmes de recherche vus de l'administration du site. */
interface ServiceProgrammesAdmin {
    /** Tous les programmes, brouillons compris. */
    suspend fun programmes(): List<ProgrammeRecherche>

    /** Crée un brouillon, ou change le programme [id] lu dans sa [version]. */
    suspend fun enregistrer(id: String?, version: Int, champs: ChampsProgramme)

    /** Ouvre le programme aux vétérinaires, ou le clôt. */
    suspend fun changerEtat(id: String, etat: String)

    /** Supprime un programme sans aucune inclusion. */
    suspend fun supprimer(id: String)

    /** Joint un PDF, en base64. */
    suspend fun ajouterDocument(id: String, nature: String, titre: String, pdf: String)

    suspend fun retirerDocument(id: String, documentId: String)

    suspend fun document(programmeId: String, documentId: String): FichierProgramme

    /** Suivi des inclusions : numéros, espaces et vétérinaires, jamais l'animal. */
    suspend fun inclusions(id: String): List<InclusionSuivie>
}

/** Programme de recherche : ce qu'en lit le vétérinaire avant d'inclure un animal. */
@Serializable
data class ProgrammeRecherche(
        val id: String,
        val status: String,
        /** Change avec le texte, les critères ou les documents ; une inclusion cite la version lue. */
        val version: Int = 1,
        val title: String,
        val description: String = "",
        val contact: String = "",
        /** Codes de `ESPECES_RECHERCHE`. */
        val species: List<String> = emptyList(),
        val inclusionCriteria: List<String> = emptyList(),
        val exclusionCriteria: List<String> = emptyList(),
        val consentRequired: Boolean = true,
        /** Nombre d'animaux visé ; indicatif. */
        val targetInclusions: Int? = null,
        val documents: List<DocumentProgramme> = emptyList(),
        /** Inclusion en cours de l'animal affiché. */
        val inclusion: InclusionAnimal? = null,
        /** Administration seulement. */
        val inclusions: CompteInclusions? = null
) {
    val brouillon: Boolean get() = status == BROUILLON
    val ouvert: Boolean get() = status == OUVERT

    companion object {
        const val BROUILLON = "draft"
        const val OUVERT = "open"
        const val CLOS = "closed"
    }
}

/** Document PDF d'un programme. */
@Serializable
data class DocumentProgramme(
        val id: String,
        val kind: String,
        val title: String,
        val fileName: String = "",
        val bytes: Long = 0,
        /** Retiré après une première inclusion : gardé pour l'administration. */
        val archivedAt: String? = null
) {
    companion object {
        const val CONSENTEMENT = "consent"
        val NATURES = listOf(CONSENTEMENT, "description", "protocol", "other")

        /** Taille acceptée par le serveur, en octets. */
        const val TAILLE_MAX = 5_000_000
    }
}

/** [active] : animaux inclus aujourd'hui ; [total] : avec ceux qui ont été retirés. */
@Serializable
data class CompteInclusions(val active: Int = 0, val total: Int = 0)

/** Inclusion de l'animal affiché ; [number] le désigne auprès de l'équipe de recherche. */
@Serializable
data class InclusionAnimal(
        val number: Int,
        val programVersion: Int = 1,
        val consentDate: String? = null,
        val includedAt: String? = null
)

/** Inclusion suivie par l'administration. */
@Serializable
data class InclusionSuivie(
        val number: Int,
        val programVersion: Int = 1,
        val consentDate: String? = null,
        val includedAt: String? = null,
        val workspaceName: String = "",
        val includedBy: String? = null,
        val withdrawnAt: String? = null,
        val withdrawnReason: String? = null
)

/** Programmes à montrer sur la fiche d'un animal. */
@Serializable
data class ProgrammesAnimal(
        /** Le compte peut inclure et retirer (vétérinaire de l'espace). */
        val canChange: Boolean = false,
        /** Ce qui empêche toute inclusion (`programme.blocage.…`) ; null : rien. */
        val blocked: String? = null,
        val programs: List<ProgrammeRecherche> = emptyList()
)

/** Contenu d'un document, en base64. */
@Serializable
data class FichierProgramme(val fileName: String, val data: String)

/** Texte et critères saisis par l'administrateur. */
@Serializable
data class ChampsProgramme(
        val title: String = "",
        val description: String = "",
        val contact: String = "",
        val species: List<String> = emptyList(),
        val inclusionCriteria: List<String> = emptyList(),
        val exclusionCriteria: List<String> = emptyList(),
        val consentRequired: Boolean = true,
        val targetInclusions: Int? = null
)

/** [ServiceProgrammes] par l'API. */
class ClientProgrammes(private val api: AppelApi, private val espaceId: String) : ServiceProgrammes {
    private fun chemin(animalId: String) =
            cheminEspace(espaceId, "/research/animals/${animalId.encodeURLPathPart()}/programs")

    override suspend fun programmes(animalId: String): ProgrammesAnimal = api.lire("GET", chemin(animalId))

    override suspend fun inclure(programme: ProgrammeRecherche, animalId: String, dateConsentement: String?) {
        val corps = corpsJson(CorpsInclusion(programme.version, true, dateConsentement))
        api.appelJson("PUT", "${chemin(animalId)}/${programme.id}", corps)
    }

    override suspend fun retirer(programmeId: String, animalId: String) {
        api.appelJson("DELETE", "${chemin(animalId)}/$programmeId")
    }

    override suspend fun document(programmeId: String, documentId: String): FichierProgramme =
            api.lire("GET", "/research/programs/$programmeId/documents/$documentId")

    @Serializable
    private data class CorpsInclusion(
            val version: Int, val criteriaConfirmed: Boolean, val consentDate: String? = null
    )
}

/** [ServiceProgrammesAdmin] par l'API (`/admin/research/programs`). */
class ClientProgrammesAdmin(private val api: AppelApi) : ServiceProgrammesAdmin {
    override suspend fun programmes(): List<ProgrammeRecherche> = api.lire<Programmes>("GET", RACINE).programs

    override suspend fun enregistrer(id: String?, version: Int, champs: ChampsProgramme) {
        val corps = corpsJson(
                CorpsProgramme(
                        version, champs.title, champs.description, champs.contact, champs.species,
                        champs.inclusionCriteria, champs.exclusionCriteria, champs.consentRequired,
                        champs.targetInclusions
                )
        )
        if (id == null) api.appelJson("POST", RACINE, corps) else api.appelJson("PUT", "$RACINE/$id", corps)
    }

    override suspend fun changerEtat(id: String, etat: String) {
        api.appelJson("PATCH", "$RACINE/$id", corpsJson(CorpsEtat(etat)))
    }

    override suspend fun supprimer(id: String) {
        api.appelJson("DELETE", "$RACINE/$id")
    }

    override suspend fun ajouterDocument(id: String, nature: String, titre: String, pdf: String) {
        api.appelJson("POST", "$RACINE/$id/documents", corpsJson(CorpsDocument(nature, titre, "$titre.pdf", pdf)))
    }

    override suspend fun retirerDocument(id: String, documentId: String) {
        api.appelJson("DELETE", "$RACINE/$id/documents/$documentId")
    }

    override suspend fun document(programmeId: String, documentId: String): FichierProgramme =
            api.lire("GET", "$RACINE/$programmeId/documents/$documentId")

    override suspend fun inclusions(id: String): List<InclusionSuivie> =
            api.lire<Inclusions>("GET", "$RACINE/$id/inclusions").inclusions

    @Serializable
    private data class Programmes(val programs: List<ProgrammeRecherche>)

    @Serializable
    private data class Inclusions(val inclusions: List<InclusionSuivie>)

    @Serializable
    private data class CorpsEtat(val status: String)

    @Serializable
    private data class CorpsDocument(val kind: String, val title: String, val fileName: String, val data: String)

    /** [ChampsProgramme] et la version lue (ignorée à la création). */
    @Serializable
    private data class CorpsProgramme(
            val version: Int, val title: String, val description: String, val contact: String,
            val species: List<String>, val inclusionCriteria: List<String>, val exclusionCriteria: List<String>,
            val consentRequired: Boolean, val targetInclusions: Int?
    )

    private companion object {
        const val RACINE = "/admin/research/programs"
    }
}
