package fr.vetbrain.vetnutri_mp.AccesPublics

import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Sync.corpsJson
import fr.vetbrain.vetnutri_mp.Sync.lire
import fr.vetbrain.vetnutri_mp.Sync.siPresente
import fr.vetbrain.vetnutri_mp.Utils.ouNullSiVide
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.Serializable

/**
 * Fiche rangée dans un accès public ; [animalId] : fiche d'origine (null pour un visiteur). [number] :
 * son numéro dans l'accès, jamais réattribué, à la fin de son lien (0 : serveur antérieur, sans numéros).
 */
@Serializable
data class FicheDAcces(
    val id: String = "",
    val number: Int = 0,
    val title: String = "",
    val animalId: String? = null,
    val bytes: Int = 0,
    val updatedAt: String? = null
)

/**
 * Accès public d'un enseignant ([state] : `open`, `closed`, `expired`). [book] : livre, sans date de
 * fin ; tant qu'il est ouvert, le serveur refuse ce qui casserait un QR code imprimé ([protege]).
 */
@Serializable
data class AccesPublic(
    val id: String = "",
    val code: String = "",
    val title: String = "",
    val instructions: String? = null,
    val state: String = OUVERT,
    val createdAt: String? = null,
    val expiresAt: String? = null,
    val book: Boolean = false,
    val opens: Int = 0,
    val lastOpenedAt: String? = null,
    val files: List<FicheDAcces> = emptyList()
) {
    val ouvert: Boolean get() = state == OUVERT

    /** Ni nouveau code, ni durée, ni fiche retirée, ni suppression : il faut d'abord le fermer. */
    val protege: Boolean get() = book && ouvert

    companion object {
        const val OUVERT = "open"
        const val FERME = "closed"
        const val ECHU = "expired"
    }
}

/**
 * Accès publics du compte ; [canCreate] : le compte peut en ouvrir (enseignant, responsable d'une
 * école…) ; [books] : il peut aussi publier un livre (administrateur du site ; faux d'un serveur antérieur).
 */
@Serializable
data class AccesDuCompte(
    val canCreate: Boolean = false,
    val books: Boolean = false,
    val accesses: List<AccesPublic> = emptyList()
)

/** Fin d'un accès : [jours] jours à partir d'aujourd'hui, ou jamais (null) pour un livre. */
data class FinDAcces(val jours: Int?) {
    val livre: Boolean get() = jours == null

    companion object {
        val LIVRE = FinDAcces(null)
    }
}

/**
 * Accès publics d'un enseignant (travaux pratiques, travaux dirigés, livre) : fiches anonymisées lues sans
 * compte par un code. Avec la session du compte ; la lecture par un visiteur est ailleurs, dans
 * [LecteurAccesPublic], qui n'a aucune session.
 */
interface ServiceAccesPublics {
    /** Null si le serveur ne connaît pas les accès publics (version antérieure). */
    suspend fun mesAcces(): AccesDuCompte?

    suspend fun creer(titre: String, consigne: String?, fin: FinDAcces): AccesPublic

    /** Null : valeur gardée ; une [consigne] vide l'efface. */
    suspend fun modifier(
        id: String,
        titre: String? = null,
        consigne: String? = null,
        fin: FinDAcces? = null,
        ferme: Boolean? = null
    ): AccesPublic

    /** L'ancien code ne répond plus. */
    suspend fun nouveauCode(id: String): AccesPublic

    suspend fun supprimer(id: String)

    /** Ajoute la fiche, ou la remplace si l'accès en a déjà une de [animalId]. */
    suspend fun mettreFiche(id: String, titre: String, animalId: String?, contenu: String): AccesPublic

    suspend fun retirerFiche(id: String, ficheId: String): AccesPublic
}

/** Durées proposées (365 jours au plus côté serveur). */
val DUREES_ACCES_PUBLIC = listOf(7, 30, 120, 365).map(::FinDAcces)

/** Durée proposée d'abord. */
val DUREE_ACCES_PUBLIC_PAR_DEFAUT = FinDAcces(30)

private const val LONGUEUR_CODE = 10
private const val CHIFFRES_NUMERO = 4

/** Code tel qu'il se dicte : « ABCDE-FGHJK ». */
fun codeLisible(code: String): String =
    if (code.length == LONGUEUR_CODE) code.take(5) + "-" + code.drop(5) else code

/** Ce qu'ouvre un lien ou un code tapé : l'accès [code] et, si le lien en désigne une, sa fiche [numero]. */
data class CodeSaisi(val code: String, val numero: Int? = null) {
    /** Tel qu'il s'écrit dans un lien : « ABCDEFGHJK » ou « ABCDEFGHJK-3 ». */
    val adresse: String get() = code + numero?.let { "-$it" }.orEmpty()

    /** Tel qu'il se lit et se recopie : « ABCDE-FGHJK » ou « ABCDE-FGHJK-3 ». */
    val lisible: String get() = codeLisible(code) + numero?.let { "-$it" }.orEmpty()
}

/**
 * Lit un code tapé ou collé : casse, espaces, tirets, lien entier, et numéro de la fiche après un
 * tiret (« ABCDE-FGHJK-3 », imprimé dans un livre). Null : ce n'est pas un code.
 */
fun codeSaisi(texte: String): CodeSaisi? {
    val saisi = texte.substringAfter(ANCRE_ACCES_PUBLIC).uppercase().filterNot { it.isWhitespace() }
    codeSeul(saisi)?.let { return CodeSaisi(it) }
    val numero = saisi.substringAfterLast('-', "")
        .takeIf { n -> n.length in 1..CHIFFRES_NUMERO && n.all { it in '0'..'9' } }
        ?.toInt()?.takeIf { it > 0 } ?: return null
    return codeSeul(saisi.substringBeforeLast('-'))?.let { CodeSaisi(it, numero) }
}

private fun codeSeul(texte: String): String? = texte.filterNot { it == '-' }
    .takeIf { code -> code.length == LONGUEUR_CODE && code.all { it in '2'..'9' || it in 'A'..'Z' } }

/** Début de l'ancre d'un lien d'accès public : le code après `#` ne part jamais au serveur avec l'adresse. */
const val ANCRE_ACCES_PUBLIC = "#tp="

/** Lien à donner aux étudiants ou aux lecteurs ; avec [numero], il ouvre directement cette fiche. */
fun lienDAccesPublic(site: String, code: String, numero: Int? = null): String =
    "${site.trimEnd('/')}/$ANCRE_ACCES_PUBLIC${CodeSaisi(code, numero).adresse}"

/** [ServiceAccesPublics] par l'API, pour les deux clients (voir [AppelApi]). */
class ClientAccesPublics(private val api: AppelApi) : ServiceAccesPublics {
    private fun adresse(id: String) = "/public-accesses/${id.encodeURLPathPart()}"

    private suspend fun lireAcces(methode: String, chemin: String, corps: String? = null): AccesPublic =
        api.lire<Reponse>(methode, chemin, corps).access

    override suspend fun mesAcces(): AccesDuCompte? = siPresente { api.lire("GET", "/public-accesses") }

    override suspend fun creer(titre: String, consigne: String?, fin: FinDAcces): AccesPublic {
        val corps = corpsJson(Creation(titre.trim(), consigne.ouNullSiVide(), fin.jours, fin.livre))
        return lireAcces("POST", "/public-accesses", corps)
    }

    override suspend fun modifier(
        id: String,
        titre: String?,
        consigne: String?,
        fin: FinDAcces?,
        ferme: Boolean?
    ): AccesPublic {
        val corps = corpsJson(Changement(titre?.trim(), consigne?.trim(), fin?.jours, fin?.livre, ferme))
        return lireAcces("PATCH", adresse(id), corps)
    }

    override suspend fun nouveauCode(id: String): AccesPublic = lireAcces("POST", "${adresse(id)}/code", "{}")

    override suspend fun supprimer(id: String) {
        api.appelJson("DELETE", adresse(id))
    }

    override suspend fun mettreFiche(id: String, titre: String, animalId: String?, contenu: String): AccesPublic =
        lireAcces("POST", "${adresse(id)}/files", corpsJson(Fiche(titre.trim(), animalId, contenu)))

    override suspend fun retirerFiche(id: String, ficheId: String): AccesPublic =
        lireAcces("DELETE", "${adresse(id)}/files/${ficheId.encodeURLPathPart()}")

    @Serializable
    private data class Reponse(val access: AccesPublic = AccesPublic())

    @Serializable
    private data class Creation(
        val title: String,
        val instructions: String?,
        val expiresInDays: Int?,
        val book: Boolean
    )

    @Serializable
    private data class Changement(
        val title: String?,
        val instructions: String?,
        val expiresInDays: Int?,
        val book: Boolean?,
        val closed: Boolean?
    )

    @Serializable
    private data class Fiche(val title: String, val animalId: String?, val content: String)
}
