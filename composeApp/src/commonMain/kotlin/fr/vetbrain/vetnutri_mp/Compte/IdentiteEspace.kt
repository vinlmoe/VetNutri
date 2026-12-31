package fr.vetbrain.vetnutri_mp.Compte

import fr.vetbrain.vetnutri_mp.Export.CliniqueInfo
import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Sync.cheminEspace
import fr.vetbrain.vetnutri_mp.Sync.lire
import fr.vetbrain.vetnutri_mp.Sync.siPresente
import fr.vetbrain.vetnutri_mp.Sync.texte
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Coordonnées d'un espace (clinique, école, espace personnel), montrées en tête des comptes rendus
 * et des ordonnances à la place de celles des préférences : elles changent avec l'espace ouvert et
 * sont communes à ses membres. Gardées par le serveur (`workspaces.coordonnees`, chiffrées),
 * modifiées par un responsable.
 */
data class CoordonneesEspace(
        val adresse: String = "",
        val codePostal: String = "",
        val ville: String = "",
        val telephone: String = "",
        val email: String = ""
) {
    val vides: Boolean get() = listOf(adresse, codePostal, ville, telephone, email).all { it.isBlank() }

    companion object {
        val CLES = listOf("adresse", "codePostal", "ville", "telephone", "email")

        /** Lues dans l'objet libre du serveur (autres clés ignorées). */
        fun depuis(objet: JsonObject?): CoordonneesEspace {
            fun champ(cle: String) = objet?.texte(cle).orEmpty()
            return CoordonneesEspace(
                    champ("adresse"), champ("codePostal"), champ("ville"), champ("telephone"), champ("email")
            )
        }
    }

    /** Objet à envoyer : les clés connues remplacées, les autres gardées telles quelles. */
    fun dans(objet: JsonObject?): JsonObject = buildJsonObject {
        objet?.forEach { (cle, valeur) -> if (cle !in CLES) put(cle, valeur) }
        put("adresse", adresse.trim())
        put("codePostal", codePostal.trim())
        put("ville", ville.trim())
        put("telephone", telephone.trim())
        put("email", email.trim())
    }
}

private val FORMATS_LOGO = setOf("image/png", "image/jpeg")

/** Logo d'un espace : PNG ou JPEG en base64 (300 Ko au plus, vérifié par le serveur). */
@Serializable
data class LogoEspace(val mime: String = "", val data: String = "", val updatedAt: String? = null) {
    /** Image à placer dans un document HTML ; null si le logo est vide ou d'un autre format. */
    fun dataUri(): String? = "data:$mime;base64,$data".takeIf { mime in FORMATS_LOGO && data.isNotBlank() }
}

/** Nom, coordonnées et logo d'un espace ; [brut] : coordonnées reçues, à renvoyer avec les modifiées. */
data class IdentiteEspace(
        val nom: String,
        val coordonnees: CoordonneesEspace,
        val logo: LogoEspace?,
        val brut: JsonObject? = null
) {
    /** En-tête des documents ; null s'il n'y a rien à montrer (ni coordonnées ni logo). */
    fun pourDocuments(): CliniqueInfo? {
        val logo = logo?.dataUri()
        if (coordonnees.vides && logo == null) return null
        return with(coordonnees) { CliniqueInfo(nom, adresse, codePostal, ville, telephone, email, logo) }
    }
}

/** Coordonnées et logo d'un espace ; les modifier est réservé à ses responsables. */
interface ServiceIdentiteEspace {
    /** Coordonnées et logo enregistrés ; vides pour un espace qui n'en a pas. */
    suspend fun identite(espaceId: String): IdentiteEspace

    /** Enregistre les coordonnées ; [brut] : dernière version lue, dont les clés inconnues sont gardées. */
    suspend fun modifierCoordonnees(
            espaceId: String,
            coordonnees: CoordonneesEspace,
            brut: JsonObject?
    ): IdentiteEspace

    /** Remplace le logo par une image PNG ou JPEG en [base64]. */
    suspend fun poserLogo(espaceId: String, base64: String): LogoEspace

    /** Retire le logo ; les coordonnées restent. */
    suspend fun retirerLogo(espaceId: String)
}

/** [ServiceIdentiteEspace] sur l'API du serveur (`/workspaces/{id}` et `/workspaces/{id}/logo`). */
class ClientIdentiteEspace(private val api: AppelApi) : ServiceIdentiteEspace {

    private fun lireEspace(o: JsonObject, logo: LogoEspace?): IdentiteEspace {
        val brut = o["coordonnees"] as? JsonObject
        val nom = o.texte("name").orEmpty()
        return IdentiteEspace(nom, CoordonneesEspace.depuis(brut), logo, brut)
    }

    /** null : pas de logo, ou serveur sans logo d'espace. */
    private suspend fun logo(espaceId: String): LogoEspace? =
            siPresente { api.lire<ReponseLogo>("GET", cheminEspace(espaceId, "/logo")).logo }

    override suspend fun identite(espaceId: String): IdentiteEspace =
            lireEspace(api.lire("GET", cheminEspace(espaceId)), logo(espaceId))

    override suspend fun modifierCoordonnees(
            espaceId: String,
            coordonnees: CoordonneesEspace,
            brut: JsonObject?
    ): IdentiteEspace {
        val corps = buildJsonObject { put("coordonnees", coordonnees.dans(brut)) }.toString()
        return lireEspace(api.lire("PATCH", cheminEspace(espaceId), corps), logo(espaceId))
    }

    override suspend fun poserLogo(espaceId: String, base64: String): LogoEspace {
        val corps = buildJsonObject { put("data", base64) }.toString()
        return api.lire<ReponseLogoPose>("PUT", cheminEspace(espaceId, "/logo"), corps).logo
    }

    override suspend fun retirerLogo(espaceId: String) {
        api.appelJson("DELETE", cheminEspace(espaceId, "/logo"))
    }

    @Serializable
    private data class ReponseLogo(val logo: LogoEspace? = null)

    @Serializable
    private data class ReponseLogoPose(val logo: LogoEspace)
}
