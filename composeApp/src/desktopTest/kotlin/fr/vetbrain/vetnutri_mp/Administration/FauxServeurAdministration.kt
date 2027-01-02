package fr.vetbrain.vetnutri_mp.Administration

import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Utils.enJson
import fr.vetbrain.vetnutri_mp.Utils.lireJson
import fr.vetbrain.vetnutri_mp.Utils.listeJson
import fr.vetbrain.vetnutri_mp.Utils.requis
import fr.vetbrain.vetnutri_mp.Utils.routeInconnue
import fr.vetbrain.vetnutri_mp.ViewModel.AdministrationSiteViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.JsonObject

/** Écran d'administration branché sur ce serveur. */
internal fun AppelApi.ecranAdministration() =
    AdministrationSiteViewModel({ ClientAdministration(this) }, Dispatchers.Unconfined)

internal suspend fun AppelApi.ecranAdministrationCharge() = ecranAdministration().also { it.charger().join() }

/**
 * Faux serveur de l'administration : comptes, organisations, propositions et fiches partagées, état du
 * serveur, extractions et statistiques. Répond comme `server/src/Routes/admin*.php` et `auth.php`.
 */
internal class FauxServeurAdministration : AppelApi {
    class Appel(val methode: String, val chemin: String, val corps: String?)

    val appels = mutableListOf<Appel>()

    /** Corps du dernier envoi dont le chemin finit par [fin]. */
    fun envoi(fin: String): JsonObject =
        lireJson(appels.last { it.methode == "POST" && it.chemin.endsWith(fin) }.corps)

    fun aRecu(fin: String): Boolean = appels.any { it.chemin.endsWith(fin) }

    /** Vrai : le compte n'est pas administrateur, toute route d'administration est refusée. */
    var interdit = false

    /** Faux : version antérieure, sans état du serveur, organisations, fiches partagées ni fiche d'un compte. */
    var serveurRecent = true

    /** Compte (`u-…`) → état, rôle, et pré-tri de l'inscription en JSON (absent : serveur plus ancien). */
    val statuts = mutableMapOf("u-1" to "pending_admin", "u-2" to "pending_admin", "u-3" to "active")
    val roles = mutableMapOf("u-3" to "user")
    val preTris = mutableMapOf<String, String>()
    var cleRevoquee = false
        private set

    /** Double authentification du compte connecté. */
    private var totpActif = false
    private var sessionValidee = false

    /** Profil du compte connecté et changement de type demandé. */
    var typeProfil = "veterinaire"
        private set
    private var nomProfil = "Dr Moi"
    private var ecoleProfil: String? = null
    private var typeDemande: String? = null

    /** Demandes d'organisation : identifiant → état. */
    val demandes = mutableMapOf("d-1" to "pending")
    private var motifRefus: String? = null

    /** Membres de la clinique `w-1` : compte → rôle. */
    val membres = linkedMapOf("u-9" to "veterinaire")

    /** Proposition `p-1`, qui révise la fiche partagée `f-1`. */
    var versionProposition = 3
    var statutProposition = "pending"

    /** Faux : le serveur ne rend pas le contenu de la proposition (comparaison seule). */
    var contenuLisible = true

    /** Vrai : un changement de la fiche `f-1` attend la publication. */
    var ficheEnAttente = false
    var changements = 0
        private set
    private var versionCatalogue = 7

    /** Recherche : null = serveur sans la route ; sinon la voie web est ouverte ou non. */
    var voieWebRecherche: Boolean? = true

    /** Seul code de double authentification accepté, consommé à chaque action (anti-rejeu). */
    private var codeRecherche = "111111"
    private val extractions = mutableListOf("e-1")

    /** Références d'engagement des transmissions de l'extraction `e-1`. */
    private val transmissions = mutableListOf<String>()

    /** Faux : serveur d'une version antérieure, sans `/admin/stats`. */
    var pilotageDisponible = true

    /** Migrations en attente. */
    val migrations = mutableListOf("0027_administration")
    var courrielPart = true

    /** Résumé quotidien de l'administrateur ; null : migration pas encore appliquée. */
    var resume: String? = "daily"
    val annonces = mutableListOf<String>()
    private var essaiRestauration: String? = null

    override suspend fun appelJson(methode: String, chemin: String, corps: String?): String {
        appels += Appel(methode, chemin, corps)
        if (interdit && chemin.startsWith("/admin")) {
            throw ApiException(403, "admin_required", "Réservé aux administrateurs.")
        }
        val route = chemin.substringBefore('?')
        val parametres = chemin.substringAfter('?', "").split('&').associate {
            it.substringBefore('=') to it.substringAfter('=')
        }
        val recu = if (corps.isNullOrEmpty()) JsonObject(emptyMap()) else lireJson(corps)
        fun commence(vararg prefixes: String) = prefixes.any { route.startsWith(it) }
        return when {
            commence("/auth/") -> authentification(route, recu)
            route == "/account/profile" -> {
                if (methode == "POST") modifierProfil(recu)
                """{"user": ${profil()}}"""
            }
            commence("/workspace-requests") -> mesDemandes(methode, route)
            commence("/admin/workspace-requests") -> demandesDOrganisation(route, parametres["status"], recu)
            commence("/admin/catalog/fiches") -> fichesPartagees(route)
            commence("/admin/catalog/", "/catalog/") -> catalogue(route, parametres["status"], recu)
            commence("/admin/research/exports") -> recherche(methode, route, recu)
            route == "/admin/stats" -> statistiques(parametres.getValue("months").toInt())
            commence("/admin/server") -> etatDuServeur(route, recu)
            commence("/admin/notices") -> annonces(methode, recu)
            commence("/admin/workspaces") -> organisations(methode, route, recu)
            route == "/admin/log" -> JOURNAL
            else -> comptes(route, parametres["status"], recu)
        }
    }

    private fun exigerServeurRecent() {
        if (!serveurRecent) routeInconnue()
    }

    private fun authentification(route: String, recu: JsonObject): String = when (route) {
        "/auth/me" -> """{"user": {"id": "u-0", "email": "moi@test.invalid", "role": "admin",
            "totpEnabled": $totpActif}, "role": "admin",
            "session": {"totpVerified": $sessionValidee}, "csrfToken": "c"}"""
        "/auth/totp/setup" -> {
            if (recu.texte("password") != "secret") {
                throw ApiException(403, "invalid_password", "Mot de passe incorrect.")
            }
            """{"secret": "JBSWY3DPEHPK3PXP", "uri": "otpauth://totp/x", "enabled": false}"""
        }
        "/auth/totp/confirm" -> {
            if (recu.texte("code") != "123456") throw ApiException(422, "validation_error", "Code incorrect.")
            totpActif = true
            sessionValidee = true
            """{"enabled": true, "recoveryCodes": ["AAAA-BBBB", "CCCC-DDDD"]}"""
        }
        else -> routeInconnue()
    }

    private fun modifierProfil(recu: JsonObject) {
        recu.texte("displayName")?.let { nomProfil = it }
        recu.texte("school")?.let { ecoleProfil = it.ifEmpty { null } }
        recu.texte("profession")?.let { demandee -> typeDemande = demandee.takeIf { it != typeProfil } }
    }

    private fun comptes(route: String, statut: String?, recu: JsonObject): String {
        val id = route.split('/').getOrElse(3) { "" }
        return when {
            route == "/admin/accounts" -> """{"status": "$statut",
                "accounts": [${statuts.filterValues { it == statut }.keys.joinToString { compte(it) }}]}"""
            route == "/admin/profession-requests" -> listeJson("accounts", listOfNotNull(typeDemande?.let { profil() }))
            route == "/admin/accounts/u-0/profession" -> {
                if (recu.requis("accept") == "true") typeProfil = typeDemande!!
                typeDemande = null
                """{"account": ${profil()}}"""
            }
            route.endsWith("/validate") -> {
                // Adresse non confirmée : seulement à la demande expresse
                if (statuts[id] == "pending_email" && recu.texte("withoutEmail") != "true") {
                    throw ApiException(409, "invalid_status_transition", "Adresse non confirmée.")
                }
                statuts[id] = "active"
                """{"account": ${compte(id)}}"""
            }
            route.endsWith("/refuse") -> {
                statuts[id] = "refused"
                """{"account": ${compte(id)}}"""
            }
            route.endsWith("/role") -> {
                if (statuts[id] != "active") {
                    throw ApiException(403, "totp_required_for_admin", "Double authentification obligatoire.")
                }
                roles[id] = recu.requis("role")
                """{"user": ${compte(id)}}"""
            }
            route.endsWith("/disable") -> {
                statuts[id] = "disabled"
                """{"user": ${compte(id)}}"""
            }
            route == "/admin/invitations" -> INVITATIONS
            else -> {
                exigerServeurRecent()
                when {
                    route.endsWith("/sessions/close") -> """{"closed": 2}"""
                    route.endsWith("/revoke") -> """{"revoked": true}""".also { cleRevoquee = true }
                    route == "/admin/accounts/$id" -> ficheCompte(id)
                    else -> routeInconnue()
                }
            }
        }
    }

    private fun compte(id: String): String {
        val preTri = preTris[id]?.let { """, "screening": $it""" }.orEmpty()
        return """{"id": "$id", "email": "$id@test.invalid", "displayName": "Dr $id", "status": "${statuts[id]}",
            "role": "${roles[id] ?: "user"}", "totpEnabled": false, "createdAt": "2026-12-01T10:00:00Z",
            "invitedOnly": false$preTri}"""
    }

    private fun ficheCompte(id: String) = """{"account": ${compte(id)},
        "workspaces": [{"id": "w-1", "type": "cabinet", "name": "Clinique des Alpes", "role": "veterinaire"}],
        "schools": [{"id": "e-1", "name": "École test", "enrolledAt": "2026-10-01T10:00:00Z"}],
        "sessions": [{"createdAt": "2026-12-10T10:00:00Z", "lastSeenAt": "2026-12-14T10:00:00Z", "persistent": true}],
        "log": [{"id": 9, "adminId": "u-0", "action": "account_validate", "targetType": "user", "targetId": "u-1",
            "details": [], "createdAt": "2026-12-03T10:00:00Z", "adminName": "Dr Moi", "targetName": "Dr u-1",
            "workspaceName": null}]}"""

    private fun profil(): String {
        val demande = typeDemande?.let {
            """{"profession": "$it", "school": null, "requestedAt": "2026-12-14T10:00:00Z"}"""
        }
        return """{"id": "u-0", "email": "moi@test.invalid", "displayName": "$nomProfil", "profession": "$typeProfil",
            "school": ${enJson(ecoleProfil)}, "professionRequest": $demande}"""
    }

    /** Demandes du compte connecté. */
    private fun mesDemandes(methode: String, route: String): String = when {
        route != "/workspace-requests" -> "".also { demandes[route.substringAfterLast('/')] = "cancelled" }
        methode == "GET" -> listeJson("requests", demandes.keys.map(::demande))
        else -> {
            demandes["d-2"] = "pending"
            demande("d-2")
        }
    }

    private fun demandesDOrganisation(route: String, statut: String?, recu: JsonObject): String {
        if (route == "/admin/workspace-requests") {
            val voulues = demandes.filterValues { it == statut }.keys
            return """{"status": "$statut", "requests": [${voulues.joinToString { demande(it) }}]}"""
        }
        val id = route.split('/')[3]
        if (demandes[id] != "pending") {
            throw ApiException(409, "workspace_request_decided", "Cette demande n'est plus en attente.")
        }
        if (route.endsWith("/accept")) {
            demandes[id] = "accepted"
        } else {
            demandes[id] = "refused"
            motifRefus = recu.requis("reason")
        }
        return """{"request": ${demande(id)}}"""
    }

    private fun demande(id: String): String {
        val espace = "w-9".takeIf { demandes[id] == "accepted" }
        return """{"id": "$id", "userId": "u-3", "type": "ecole", "name": "École de Lyon",
            "message": "Service de nutrition", "status": "${demandes[id]}", "reason": ${enJson(motifRefus)},
            "workspaceId": ${enJson(espace)}, "createdAt": "2026-12-04T10:00:00Z",
            "requester": {"id": "u-3", "email": "u-3@test.invalid", "displayName": "Dr u-3",
                "profession": "enseignant"}}"""
    }

    private fun organisations(methode: String, route: String, recu: JsonObject): String {
        exigerServeurRecent()
        if (route == "/admin/workspaces") return listeJson("workspaces", listOf(organisation()))
        val compte = route.substringAfterLast('/')
        when (methode) {
            "POST" -> {
                if (recu.requis("email") != "u-3@test.invalid") {
                    throw ApiException(404, "user_not_found", "Aucun compte n'a cette adresse.")
                }
                membres["u-3"] = recu.requis("role")
            }
            "PATCH" -> membres[compte] = recu.requis("role")
            "DELETE" -> membres.remove(compte)
        }
        val liste = membres.map { (id, role) ->
            """{"userId": "$id", "displayName": "Dr $id", "email": "$id@test.invalid", "status": "active",
                "role": "$role", "joinedAt": null, "lastLoginAt": null}"""
        }
        return """{"workspace": ${organisation()}, "members": [${liste.joinToString()}]}"""
    }

    private fun organisation(): String {
        val responsables = membres.count { it.value == "responsable" }
        return """{"id": "w-1", "type": "cabinet", "name": "Clinique des Alpes", "createdAt": "2026-11-01T10:00:00Z",
            "members": ${membres.size}, "activeManagers": $responsables, "students": 0, "activeKeys": 1,
            "lastLoginAt": null}"""
    }

    private fun catalogue(route: String, statut: String?, recu: JsonObject): String = when {
        route == "/admin/catalog/proposals" ->
            """{"proposals": [${if (statut == statutProposition) proposition() else ""}], "total": 1}"""
        route == "/admin/catalog/proposals/p-1/diff" -> comparaison()
        route == "/catalog/proposals/p-1" -> {
            if (!contenuLisible) throw ApiException(404, "not_found", "Proposition introuvable.")
            CONTENU_PROPOSE
        }
        route.startsWith("/admin/catalog/proposals/p-1/") -> {
            if (recu.requis("rowVersion").toInt() != versionProposition) {
                throw ApiException(409, "row_version_mismatch", "Proposition modifiée.")
            }
            statutProposition = when (route.substringAfterLast('/')) {
                "accept" -> "accepted".also { changements++ }
                "refuse" -> "refused"
                else -> "needs_info"
            }
            "{}"
        }
        route == "/admin/catalog/pending" -> listeJson(
            "changes",
            (1..changements).map {
                """{"id": $it, "action": "new_version", "table": "FOOD", "targetId": "f-1",
                    "label": "Croquettes test"}"""
            }
        )
        route.startsWith("/admin/catalog/pending/") -> {
            changements--
            statutProposition = "pending"
            ""
        }
        route == "/admin/catalog/publish" -> {
            val publies = changements
            changements = 0
            """{"version": ${++versionCatalogue}, "publishedAt": "2026-12-14T10:00:00Z", "sha256": null,
                "changes": $publies, "proposals": ["p-1"]}"""
        }
        else -> routeInconnue()
    }

    private fun proposition() = """{"id": "p-1", "kind": "revision", "status": "$statutProposition",
        "targetTable": "FOOD", "targetId": "f-1", "label": "Croquettes test", "justification": "Nouvelle analyse",
        "rowVersion": $versionProposition, "author": {"id": "u-3", "displayName": "Dr u-3"},
        "createdAt": "2026-12-02T10:00:00Z"}"""

    private fun comparaison() = """{"proposal": ${proposition()}, "base": "shared", "tables": [
        {"table": "NUTRIENT_VALUES", "unchanged": 40, "rows": [
            {"key": {"nutrientLabel": "Calcium"}, "status": "changed",
             "columns": [{"column": "value", "before": 1.0, "after": 1.2, "deltaPercent": 20}]},
            {"key": {"nutrientLabel": "Zinc"}, "status": "added",
             "row": {"refAliment": "f-1", "nutrientLabel": "Zinc", "value": 12}}]}],
        "summary": {"added": 1, "removed": 0, "changed": 1, "unchanged": 40}}"""

    private fun fichesPartagees(route: String): String {
        exigerServeurRecent()
        return when (route) {
            "/admin/catalog/fiches" -> """{"fiches": [{"table": "FOOD", "rowId": "f-1", "label": "Croquettes test",
                "detail": "Marque", "version": 3, "pending": $ficheEnAttente}], "more": true}"""
            "/admin/catalog/fiches/FOOD/f-1" -> """{"content": {"table": "FOOD", "rowId": "f-1", "rows": {
                "FOOD": [{"uuid": "f-1", "nameDef": "Croquettes test", "brand": null, "version": 3}],
                "NUTRIENT_VALUES": [{"refAliment": "f-1", "nutrientLabel": "Calcium", "value": 1.2}],
                "ESPECES_ALIMENTS": [{"refAliment": "f-1", "espece": "CHIEN", "id": null}]}},
                "version": 3, "pending": $ficheEnAttente}"""
            "/admin/catalog/fiches/FOOD/f-1/new-version", "/admin/catalog/fiches/FOOD/f-1/deprecate" -> {
                if (ficheEnAttente) throw ApiException(409, "pending_change_exists", "Un changement attend déjà.")
                ficheEnAttente = true
                changements++
                """{"pendingChange": {"id": $changements}}"""
            }
            else -> routeInconnue()
        }
    }

    private fun recherche(methode: String, route: String, recu: JsonObject): String {
        if (methode == "GET") {
            val voieWeb = voieWebRecherche ?: routeInconnue()
            val journal = extractions.reversed().joinToString { extraction(it) }
            return """{"exports": [$journal], "webExport": $voieWeb}"""
        }
        if (voieWebRecherche != true) {
            throw ApiException(403, "research_web_disabled", "Ligne de commande seulement.")
        }
        if (recu.texte("code") != codeRecherche) {
            throw ApiException(403, "totp_invalid", "Code invalide ou déjà utilisé.")
        }
        codeRecherche = (codeRecherche.toInt() + 111111).toString()
        return when {
            route.endsWith("/transmissions") -> {
                transmissions += recu.requis("commitmentRef")
                """{"transmission": {"id": "t-1", "exportId": "e-1", "sha256": "abc123"}}"""
            }
            route.endsWith("/download") ->
                """{"format": "vetnutri-research-dataset", "formatVersion": 3, "animals": []}"""
            else -> {
                val id = "e-${extractions.size + 1}"
                extractions += id
                """{"export": {"id": "$id", "file": "research-$id.json", "sha256": "def456",
                    "report": {"k": 5, "workspacesWithConsent": 3, "animals": 42, "consultations": 120,
                        "generalizedBreeds": 2, "generalizedYears": 1, "generalizedNeutered": 0,
                        "excluded": $EXCLUSIONS, "excludedTotal": 9}}}"""
            }
        }
    }

    /** `e-1` est une ancienne extraction, sans détail des exclusions. */
    private fun extraction(id: String): String {
        val ancienne = id == "e-1"
        val envois = transmissions.takeIf { ancienne }.orEmpty().joinToString {
            """{"id": "t-1", "recipient": null, "commitmentRef": "$it", "commitmentSignedOn": "2026-12-10",
                "transmittedBy": "u-0", "transmittedAt": "2026-12-12T09:00:00Z"}"""
        }
        return """{"id": "$id", "createdBy": "u-0", "createdAt": "2026-12-10T09:00:00Z",
            "purpose": "Rationnement des chiens adultes en surpoids",
            "criteria": {"species": ["CAT", "DOG"], "yearFrom": 2024, "yearTo": null, "minConsultations": 2},
            "policyVersion": "2026-12-13", "k": 5, "animals": 42, "excluded": 9,
            "excludedByReason": ${if (ancienne) "[]" else EXCLUSIONS}, "sha256": "abc123",
            "file": "research-$id.json", "transmissions": [$envois]}"""
    }

    private fun etatDuServeur(route: String, recu: JsonObject): String {
        exigerServeurRecent()
        return when (route) {
            "/admin/server" -> etat()
            "/admin/server/restore-test" -> {
                essaiRestauration = "2026-12-22T10:00:00Z"
                """{"restoreTest": ${essai()}}"""
            }
            "/admin/server/purge" -> """{"result": {"sessions": 2, "tokens": 5}}"""
            "/admin/server/digest" -> {
                resume = recu.requis("mail")
                """{"digest": {"mail": "$resume", "lastSentAt": null}}"""
            }
            "/admin/server/mail-test" -> """{"sent": $courrielPart}"""
            "/admin/server/migrate" -> {
                if (recu.requis("code") != "123456") throw ApiException(403, "totp_invalid", "Code invalide.")
                listeJson("applied", migrations.map { enJson(it) }).also { migrations.clear() }
            }
            else -> routeInconnue()
        }
    }

    private fun etat(): String {
        val attente = migrations.joinToString { enJson(it) }
        val alertes = listOfNotNull(
            """{"code": "single_admin", "count": null}""",
            """{"code": "migrations_pending", "count": 1}""".takeIf { migrations.isNotEmpty() }
        )
        return """{"generatedAt": "2026-12-15T10:00:00Z", "environment": "production", "phpVersion": "8.3.6",
            "databaseVersion": "8.0.36", "databaseBytes": 3450000000, "diskFreeBytes": null,
            "migrations": {"applied": 26, "last": "0026_connexion_externe", "pending": [$attente]},
            "purge": {"at": "2026-12-15T09:00:00Z", "origin": "cron", "result": {"sessions": 3, "tokens": 0},
                "lastCronAt": "2026-12-15T09:00:00Z"},
            "mail": {"transport": "mail", "from": "no-reply@test.invalid"},
            "accountValidation": true, "workspaceValidation": true, "restoreTest": ${essai()},
            "digest": ${resume?.let { """{"mail": "$it", "lastSentAt": null}""" }}, "alerts": $alertes}"""
    }

    private fun essai() = """{"lastAt": ${enJson(essaiRestauration)}, "days": ${essaiRestauration?.let { 0 }},
        "due": ${essaiRestauration == null}, "everyDays": 180}"""

    private fun annonces(methode: String, recu: JsonObject): String {
        exigerServeurRecent()
        return when (methode) {
            "GET" -> listeJson("notices", annonces)
            "DELETE" -> "".also { annonces.clear() }
            else -> {
                val annonce = """{"id": "n-${annonces.size}", "kind": "${recu.requis("kind")}",
                    "fr": "${recu.requis("fr")}", "startsAt": "2026-12-22T08:00:00Z",
                    "endsAt": "${recu.texte("endsAt") ?: "2027-12-22T08:00:00Z"}"}"""
                annonce.also { annonces += it }
            }
        }
    }

    private fun statistiques(mois: Int): String {
        if (!pilotageDisponible) routeInconnue()
        val inscriptions = statuts.count { it.value == "pending_admin" }
        val plusAncienne = "2026-12-01T10:00:00Z".takeIf { inscriptions > 0 }
        val serie = (0 until mois).joinToString {
            """{"month": "2026-${(it % 12 + 1).toString().padStart(2, '0')}", "signups": $it, "animals": 2,
                "consultations": 3, "proposals": 0, "cases": 1, "submissions": 0}"""
        }
        return """{"generatedAt": "2026-12-15T10:00:00Z", "months": $mois,
            "pending": {"accounts": {"count": $inscriptions, "oldestAt": ${enJson(plusAncienne)}},
                "professionRequests": {"count": 0, "oldestAt": null},
                "workspaceRequests": {"count": ${demandes.count { it.value == "pending" }},
                    "oldestAt": "2026-12-04T10:00:00Z"},
                "proposals": {"count": ${if (statutProposition == "pending") 1 else 0},
                    "oldestAt": "2026-12-02T10:00:00Z"},
                "proposalsNeedingInfo": {"count": 2, "oldestAt": "2026-10-01T10:00:00Z"},
                "catalogChanges": {"count": $changements, "oldestAt": "2026-12-15T09:00:00Z"}},
            "accounts": {"total": 9, "byStatus": {"pending_email": 1, "pending_admin": $inscriptions, "active": 5,
                    "refused": 1, "disabled": 0},
                "byProfession": {"veterinaire": 3, "etudiant": 1, "enseignant": 1, "autre": 0},
                "admins": 1, "totp": 2, "invitedOnly": 1, "neverLoggedIn": 1, "active7": 2, "active30": 4,
                "active90": 5, "validationDelayHours": 5.5},
            "workspaces": {"byType": {"personal": 5, "cabinet": 1, "ecole": 1}, "organisationMembers": 4,
                "students": 12, "active30": 3},
            "data": {"animals": 40, "herds": 2, "consultations": 75, "rations": 120, "personalFoods": 8,
                "personalReferences": 1},
            "catalog": {"version": $versionCatalogue, "publishedAt": "2026-12-10T10:00:00Z", "foods": 5000,
                "references": 30, "equations": 60, "biblio": 200, "groups": 2,
                "proposalsByStatus": {"pending": 1, "needs_info": 2, "accepted": 4, "refused": 1, "withdrawn": 0}},
            "teaching": {"examsByStatus": {"brouillon": 1, "publie": 2, "clos": 3}, "submissions": 25,
                "gradedSubmissions": 20, "cases": 7, "liveCases": 2, "openCases": 6, "caseComments": 15,
                "dropboxes": 1},
            "research": {"consentingWorkspaces": 2, "optOuts": 3, "exports": 1},
            "sessions": {"open": 6, "persistent": 4},
            "futurIndicateur": {"inconnu": 1},
            "series": [$serie]}"""
    }

    private companion object {
        const val EXCLUSIONS = """{"espace_ecole": 4, "opposition": 0, "k_anonymat": 5}"""

        const val CONTENU_PROPOSE = """{"proposal": {"id": "p-1", "content": {"table": "FOOD", "rowId": "f-1", "rows": {
            "FOOD": [{"uuid": "f-1", "nameDef": "Croquettes test", "brand": "Marque"}],
            "NUTRIENT_VALUES": [{"refAliment": "f-1", "nutrientLabel": "Calcium", "value": 1.2},
                {"refAliment": "f-1", "nutrientLabel": "Phosphore", "value": 0.8},
                {"refAliment": "f-1", "nutrientLabel": "Zinc", "value": 12}],
            "ESPECES_ALIMENTS": []}}}}"""

        const val INVITATIONS = """{"invitations": [{"id": "k-1", "workspaceId": "w-1", "role": "etudiant",
            "expiresAt": "2027-01-01T00:00:00Z", "maxUses": 30, "uses": 2, "revokedAt": null, "valid": true,
            "usedBy": [{"userId": "u-3", "usedAt": "2026-12-03T10:00:00Z"}],
            "workspace": {"id": "w-1", "type": "school", "name": "École test"}}]}"""

        const val JOURNAL = """{"entries": [{"id": 5, "adminId": null, "action": "user_role", "targetType": "user",
            "targetId": "u-3", "details": {"from": "user", "to": "admin"}, "createdAt": "2026-12-03T10:00:00Z"},
            {"id": 4, "adminId": "u-0", "action": "catalog_publish", "details": [],
             "createdAt": "2026-12-02T10:00:00Z"}]}"""
    }
}
