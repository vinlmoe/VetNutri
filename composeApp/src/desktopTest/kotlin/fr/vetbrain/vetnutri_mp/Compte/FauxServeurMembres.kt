package fr.vetbrain.vetnutri_mp.Compte

import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Sync.SyncException
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Utils.enJson
import fr.vetbrain.vetnutri_mp.Utils.lireJson
import fr.vetbrain.vetnutri_mp.Utils.listeJson
import fr.vetbrain.vetnutri_mp.Utils.requis
import fr.vetbrain.vetnutri_mp.Utils.routeInconnue
import fr.vetbrain.vetnutri_mp.Utils.textes
import kotlinx.serialization.json.JsonObject

/** Faux serveur des espaces partagés du compte `moi` : une clinique (`cli`) et une école (`eco`). */
internal class FauxServeurMembres(
    private val roleClinique: String = "responsable",
    var roleEcole: String = "veterinaire",
    /** Faux : serveur d'une version antérieure, sans vue d'ensemble ni journal. */
    private val recent: Boolean = true,
    /** Serveur avec groupes, sécurité et fermeture (migrations 0030 et 0031). */
    private val complet: Boolean = false
) : AppelApi {
    class Cle(val id: String, val role: String, var revoquee: Boolean = false)

    val appels = mutableListOf<String>()
    var dernierCorps: String? = null
        private set

    /** Message de refus de toute écriture ; null : acceptée. */
    var refus: String? = null
    var ecoleQuittee = false
    var courrielPart = true
    val etudiants = mutableListOf("e1", "e2")
    var closingAt: String? = null
        private set

    /** Parties reçues d'une promotion : lot et adresses ; [panneApres] : le réseau tombe ensuite. */
    val parties = mutableListOf<Pair<String?, List<String>>>()
    var panneApres = Int.MAX_VALUE

    private val roles = linkedMapOf("moi" to roleClinique, "prof" to "assistant")
    private val cles = mutableListOf<Cle>()
    private var nomClinique = "Clinique du Parc"
    private val groupes = linkedMapOf<String, MutableSet<String>>()
    private var totpDepuis: String? = null

    override suspend fun appelJson(methode: String, chemin: String, corps: String?): String {
        val appel = "$methode $chemin"
        appels += appel
        if (methode != "GET") {
            dernierCorps = corps
            refus?.let { throw SyncException(it) }
        }
        val recu = if (corps == null) JsonObject(emptyMap()) else lireJson(corps)
        if (!recent && methode == "GET" && (chemin.endsWith("/overview") || "/log" in chemin)) routeInconnue()
        return when {
            appel == "GET /workspaces" -> listeJson(
                "workspaces",
                listOfNotNull(
                    """{"id":"perso","type":"personal","name":"Moi","role":"responsable"}""",
                    clinique(),
                    ecole().takeUnless { ecoleQuittee }
                )
            )
            appel == "POST /invitations/redeem" -> {
                ecoleQuittee = false
                val role = if (recu.requis("key") == "ETUDIANT") "etudiant" else "assistant"
                """{"workspace":{"id":"eco","type":"ecole","name":"École","role":"$role","coordonnees":null}}"""
            }
            chemin.startsWith("/workspaces/cli") -> repondreClinique(appel, recu)
            chemin.startsWith("/workspaces/eco") -> repondreEcole(appel, recu)
            else -> inattendu(appel)
        }
    }

    private fun repondreClinique(appel: String, recu: JsonObject): String = when {
        appel == "PATCH /workspaces/cli" -> {
            nomClinique = recu.requis("name")
            clinique()
        }
        appel == "GET /workspaces/cli/overview" -> APERCU
        appel == "GET /workspaces/cli/members" -> listeJson("members", roles.map { (id, role) -> membre(id, role) })
        appel.startsWith("PATCH /workspaces/cli/members/") -> {
            val id = appel.substringAfterLast('/')
            roles[id] = recu.requis("role")
            """{"userId":"$id","role":"${roles[id]}"}"""
        }
        appel.startsWith("DELETE /workspaces/cli/members/") -> "".also { roles.remove(appel.substringAfterLast('/')) }
        appel == "GET /workspaces/cli/invitations" -> listeJson("invitations", cles.map(::invitation))
        appel == "POST /workspaces/cli/invitations" -> creerCle(recu)
        appel.startsWith("DELETE /workspaces/cli/invitations/") ->
            "".also { cles.single { it.id == appel.substringAfterLast('/') }.revoquee = true }
        appel == "GET /workspaces/cli/log" -> listeJson("entries", (100 downTo 51).map(::changementDeRole))
        appel == "GET /workspaces/cli/log?before=51" ->
            """{"entries":[{"id":50,"action":"member_remove","actorName":null,"targetName":null,"bySite":true,
                "details":{},"createdAt":null}]}"""
        else -> inattendu(appel)
    }

    private fun repondreEcole(appel: String, recu: JsonObject): String = when {
        appel == "GET /workspaces/eco/overview" -> if (complet) apercuComplet() else APERCU
        appel == "GET /workspaces/eco/members" -> listeJson("members", listOf(membre("moi", "veterinaire")))
        appel == "DELETE /workspaces/eco/members/moi" -> "".also { ecoleQuittee = true }
        appel == "GET /workspaces/eco/invitations" -> listeJson("invitations", emptyList())
        appel == "POST /workspaces/eco/invitations" -> creerCle(recu)
        appel == "POST /workspaces/eco/invitations/batch" -> inviterPartie(recu)
        appel == "GET /workspaces/eco/students" -> listeJson("students", etudiants.map(::etudiant))
        appel == "POST /workspaces/eco/students/remove" -> {
            val ids = recu.textes("userIds").toSet()
            etudiants.removeAll(ids)
            """{"removed":${ids.size}}"""
        }
        appel.startsWith("DELETE /workspaces/eco/students/") ->
            "".also { etudiants.remove(appel.substringAfterLast('/')) }
        appel == "GET /workspaces/eco/student-groups" && complet -> listeJson("groups", groupes.keys.map(::groupe))
        appel == "POST /workspaces/eco/student-groups" -> {
            val nom = recu.requis("name")
            groupes[nom] = linkedSetOf()
            groupe(nom)
        }
        appel.startsWith("POST /workspaces/eco/student-groups/") -> {
            val nom = appel.removeSuffix("/students").substringAfterLast('/')
            groupes.getValue(nom) += recu.textes("add")
            groupes.getValue(nom) -= recu.textes("remove").toSet()
            groupe(nom)
        }
        appel.startsWith("DELETE /workspaces/eco/student-groups/") ->
            "".also { groupes.remove(appel.substringAfterLast('/')) }
        appel == "PUT /workspaces/eco/security" -> {
            val exiger = recu.requis("requireTotp") == "true"
            if (!exiger) verifierIdentite(recu)
            totpDepuis = if (exiger) "2026-12-22T08:00:00Z" else null
            """{"workspace":${ecole()}}"""
        }
        appel == "POST /workspaces/eco/closure" -> {
            verifierIdentite(recu)
            closingAt = "2027-01-14T08:00:00Z"
            """{"workspace":${ecole()}}"""
        }
        appel == "DELETE /workspaces/eco/closure" -> {
            closingAt = null
            """{"workspace":${ecole()}}"""
        }
        appel == "POST /workspaces/eco/export" -> {
            verifierIdentite(recu)
            """{"format":"vetnutri-workspace-export"}"""
        }
        appel == "POST /workspaces/eco/transfer" -> {
            verifierIdentite(recu)
            roleEcole = recu.requis("myRole")
            ecoleQuittee = roleEcole == "leave"
            """{"workspace":${if (ecoleQuittee) "null" else ecole()}}"""
        }
        else -> inattendu(appel)
    }

    private fun verifierIdentite(recu: JsonObject) {
        if (recu.texte("password") != "bon") throw ApiException(403, "invalid_password", "Mot de passe incorrect.")
        if (recu.texte("totp") != "123456") throw ApiException(401, "totp_required", "Code demandé.")
    }

    private fun creerCle(recu: JsonObject): String {
        val cle = Cle("c${cles.size + 1}", recu.requis("role"))
        cles += cle
        val courriel = if ("email" in recu) ""","emailed":$courrielPart""" else ""
        return """{"id":"${cle.id}","role":"${cle.role}","expiresAt":"2027-01-14T00:00:00Z","maxUses":3,"uses":0,
            "key":"VN-CLE-BRUTE"$courriel}"""
    }

    private fun inviterPartie(recu: JsonObject): String {
        if (parties.size >= panneApres) throw SyncException("Serveur injoignable.")
        val adresses = recu.textes("emails")
        parties += recu.texte("batchId") to adresses
        val resultats = adresses.joinToString(",") {
            val statut = when {
                it.startsWith("inscrit") -> "enrolled"
                it.startsWith("plafond") -> "limited"
                else -> "sent"
            }
            """{"email":"$it","status":"$statut"}"""
        }
        return """{"batchId":"lot-1","results":[$resultats]}"""
    }

    private fun clinique() =
        """{"id":"cli","type":"cabinet","name":"$nomClinique","role":"$roleClinique","coordonnees":null}"""

    private fun ecole() =
        """{"id":"eco","type":"ecole","name":"École","role":"$roleEcole","closingAt":${enJson(closingAt)},
            "totpRequiredFrom":${enJson(totpDepuis)}}"""

    private fun membre(id: String, role: String) =
        """{"userId":"$id","displayName":"Nom $id","profession":"${if (id == "prof") "enseignant" else "veterinaire"}",
            "role":"$role","joinedAt":"2026-12-01T10:00:00Z","inconnu":1}"""

    private fun invitation(cle: Cle): String {
        val revocation = enJson("2026-12-15T00:00:00Z".takeIf { cle.revoquee })
        return """{"id":"${cle.id}","role":"${cle.role}","expiresAt":"2027-01-14T00:00:00Z","maxUses":3,"uses":1,
            "revokedAt":$revocation}"""
    }

    private fun etudiant(id: String): String {
        val siens = groupes.filterValues { id in it }.keys.joinToString { enJson(it) }
        return """{"userId":"$id","displayName":"Nom $id","email":"$id@test.invalid","studentNumber":"42",
            "enrolledAt":"2026-10-01T10:00:00Z","groupIds":[$siens]}"""
    }

    private fun groupe(nom: String) =
        """{"id":"$nom","name":"$nom","students":${groupes.getValue(nom).size},"exams":0}"""

    private fun changementDeRole(id: Int) =
        """{"id":$id,"action":"member_role","actorName":"Nom moi","targetName":"Nom prof","bySite":false,
            "details":{"from":"lecture","to":"assistant"},"createdAt":"2026-12-10T10:00:00Z"}"""

    private fun apercuComplet() =
        """{"overview":{"membersByRole":{"responsable":1},"activeManagers":1,"classInviteSize":2,
            "studentGroups":${groupes.size},"withoutTotp":1,"totpGraceDays":7,"closureDelayDays":30}}"""

    private fun inattendu(appel: String): Nothing = error("Appel inattendu : $appel")

    private companion object {
        const val APERCU =
            """{"overview":{"membersByRole":{"responsable":1,"veterinaire":0,"assistant":1,"lecture":0},
                "activeManagers":1,"students":2,"activeKeys":0,"animals":12,"consultations":30,"consultations30":4,
                "exams":1,"classInviteSize":2,"lastActivityAt":"2026-12-14T10:00:00Z"}}"""
    }
}
