package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Compte.VERSION_CONDITIONS
import fr.vetbrain.vetnutri_mp.Utils.PreuveDeTravail
import fr.vetbrain.vetnutri_mp.Utils.requis
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import java.io.IOException
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** Réponse JSON d'un faux serveur. */
internal fun MockRequestHandleScope.repondre(
    statut: Int,
    contenu: String,
    entetes: Map<String, List<String>> = emptyMap()
): HttpResponseData {
    val tous = entetes + ("Content-Type" to listOf("application/json"))
    return respond(contenu, HttpStatusCode.fromValue(statut), headersOf(*tous.toList().toTypedArray()))
}

/** Erreur au format de l'API. */
internal fun MockRequestHandleScope.erreur(statut: Int, code: String, message: String = code): HttpResponseData =
    repondre(statut, buildJsonObject { put("error", code); put("message", message) }.toString())

/**
 * Faux serveur (Ktor MockEngine) qui reproduit la sémantique de l'API décrite dans
 * server/README.md pour un espace : session et CSRF, révisions, réception paginée par révision
 * (409 `sync_reset_required`), envoi par lots (création, mise à jour sur la bonne version, conflit
 * avec `serverRow`, suppression logique en cascade, restauration, `row_missing`, `parent_missing`,
 * `read_only` des lignes partagées, `versioned_row_in_use`), instantané du catalogue (ETag, 304),
 * fiches de groupe (empreinte) et nouvelle version d'une fiche personnelle.
 */
class FauxServeur(val espace: String = "ws-1") {

    data class LigneServeur(
        var row: JsonObject,
        var rowVersion: Long,
        var deleted: Boolean,
        var revision: Long,
        var updatedAt: Long,
        var server: InfosServeur? = null,
        var auteur: String? = null
    )

    /** Ligne du catalogue partagé ; [server] : infos d'une fiche, null pour ses lignes rattachées. */
    class LigneCatalogue(val table: String, val row: JsonObject, val server: InfosServeur? = null)

    /** État complet, pour simuler la restauration d'une sauvegarde. */
    class Sauvegarde(val lignes: Map<Pair<String, String>, LigneServeur>, val revision: Long)

    /** Lignes de l'espace par table et clé. */
    val lignes = LinkedHashMap<Pair<String, String>, LigneServeur>()
    var revision = 0L
        private set

    /** Compte qui écrit (envois et [ecrireDirectement]) ; ses lignes portent son nom. */
    var auteur = "u-1"

    /** Horloge (ms) : chaque écriture prend cette date, puis elle avance d'une seconde. */
    var horloge: Long = System.currentTimeMillis()

    /** Requêtes reçues ; les essais la lisent pendant que des lectures de fond écrivent encore. */
    val requetes: MutableList<String> = CopyOnWriteArrayList()

    /** Lignes reçues par envoi (`POST /sync`), dans l'ordre. */
    val envois = mutableListOf<List<Pair<String, String>>>()

    /** Envois reçus en mode tout ou rien (`atomic`). */
    var envoisAtomiques = 0

    /** Faux : serveur ancien, qui ignore la révision de base d'un envoi. */
    var connaitRevisionDeBase = true

    /** Exécutée une fois, juste avant le prochain envoi (modification faite ailleurs au même moment). */
    var avantEnvoi: (() -> Unit)? = null

    /** L'envoi est traité mais sa réponse n'arrive jamais (réseau coupé). */
    var perdreReponseEnvoi = false

    /** Faux : serveur plus ancien, sans `…/sync/state`. */
    var connaitEtat = true
    var autrePosteActif = false

    /** Tables dont toute écriture est refusée (`forbidden`, rôle sans droit d'écriture). */
    val tablesInterdites = mutableSetOf<String>()

    /** Tables dont toute écriture est refusée pour une donnée invalide (`rejected`, `validation_error`). */
    val tablesInvalides = mutableSetOf<String>()

    /** Identifiants déjà pris par un autre espace (`id_unavailable`). */
    val identifiantsPris = mutableSetOf<String>()

    var catalogue: List<LigneCatalogue> = emptyList()
        set(value) {
            field = value
            clesPartagees = value.map { it.table to CleSync.deLigne(it.table, it.row) }.toSet()
        }
    private var clesPartagees: Set<Pair<String, String>> = emptySet()
    var versionCatalogue = 1
    var telechargementsInstantane = 0
    var telechargementsInstantaneAllege = 0

    /** Faux : serveur dont la version publiée n'a pas d'instantané allégé (404 dédié). */
    var instantaneAllegeDisponible = true
    var appelsValeursNutritives = 0
    var appelsColonneNutritive = 0
    val alimentsDemandes = mutableListOf<String>()

    /** Fiches de groupe visibles et leur empreinte. */
    var fichesDeGroupe: List<ChangementRecu> = emptyList()
    var empreinteGroupe = "fp-0"

    /** Propositions reçues (corps des requêtes). */
    val propositionsRecues = mutableListOf<JsonObject>()

    /** Autres espaces du compte (JSON). */
    var autresEspaces: List<String> = emptyList()

    /** Plafond de requêtes : les [refusDebitRestants] prochaines reçoivent 429, `Retry-After` = cette valeur (s). */
    var debitRefuse: Int? = null
    var refusDebitRestants = 0

    /** Version demandée aux applications (`Sync/AppVersion` du serveur) ; null : aucune. */
    var versionDemandee: String? = null

    /** Requêtes où elle est demandée (le site peut changer de version pendant un passage). */
    var versionDemandeeSur: (chemin: String) -> Boolean = { true }

    /** Jeton d'appareil présenté à chaque connexion réussie (null : aucun). */
    val appareilsPresentes = mutableListOf<String?>()

    /** Défi anti-robot de l'inscription : bits exigés ; null : pas de défi ([defiConnu] faux : route absente). */
    var difficulteDefi: Int? = null
    var defiConnu = true
    var defisRemis = 0
    val defisValides = mutableSetOf<String>()

    /** Corps des inscriptions reçues (`POST /auth/register`). */
    val inscriptions = mutableListOf<JsonObject>()

    /** Version des conditions acceptée par le compte de test (null : compte antérieur à la 3.4.0). */
    var conditionsAcceptees: String? = null

    /** Version des conditions publiée par le serveur. */
    var versionConditionsServeur = VERSION_CONDITIONS

    /** Préférences de la version web gardées avec le compte ; null s'il n'y en a pas. */
    var preferences: JsonObject? = null

    /** Compte supprimé par `POST /account/delete` : plus aucune connexion. */
    var compteSupprime = false

    /** Groupe de partage dont le compte est le seul responsable : visible après la lecture des conséquences. */
    var groupeSansAutreResponsable = false

    /** Connexion par Google ou Apple : le navigateur a fini (sinon `external_login_pending`). */
    var externePret = true

    /** Corps reçus par `POST /auth/external/complete`. */
    val connexionsExternes = mutableListOf<JsonObject>()

    private var consequencesLues = false
    private var externeInscrit = false
    private var compteurCopies = 0
    private var compteurVersions = 0
    private val jetons = mutableSetOf<String>()
    private val json = Json { ignoreUnknownKeys = true }

    val engine = MockEngine { requete -> traiter(requete) }

    fun client(): HttpClient = HttpClient(engine) { configurerClientSync() }

    fun ligne(table: String, cle: String): LigneServeur? = lignes[table to cle]

    /** Valeur d'une colonne de la ligne vivante [id] de [table] ; null si elle manque. */
    fun texte(table: String, id: String, colonne: String): String? =
        ligne(table, CleSync.simple(id))?.takeIf { !it.deleted }?.row?.texte(colonne)

    fun vivantes(table: String): List<JsonObject> =
        lignes.filter { (cle, l) -> cle.first == table && !l.deleted }.map { it.value.row }

    /** Écriture faite ailleurs (site, autre appareil) dans une nouvelle révision. */
    fun ecrireDirectement(table: String, row: JsonObject) {
        revision++
        ecrire(table, row)
    }

    /** Comme [ecrireDirectement] : [valeurs] changées dans la ligne [id] de [table]. */
    fun modifierAilleurs(table: String, id: String, vararg valeurs: Pair<String, Any>) {
        val changees = valeurs.associate { (colonne, v) ->
            colonne to if (v is Number) JsonPrimitive(v) else JsonPrimitive(v.toString())
        }
        ecrireDirectement(table, JsonObject(ligne(table, CleSync.simple(id))!!.row + changees))
    }

    /** Suppression faite ailleurs de la ligne [id] de [table], sans ses enfants. */
    fun supprimerAilleurs(table: String, id: String) {
        val row = ligne(table, CleSync.simple(id))!!.row
        revision++
        ecrire(table, row, deleted = true)
    }

    /** Publie un catalogue d'un seul aliment, « std-1 », et ses valeurs, lus d'une base Room. */
    suspend fun publierAlimentStandard(calcium: Double = 1.0, version: Int = 1) = BaseDeTest().use { source ->
        source.aliment("std-1", "Aliment standard", calcium)
        val aliment = source.store.lireLigne("FOOD", CleSync.simple("std-1"))!!
        catalogue = listOf(LigneCatalogue("FOOD", aliment, InfosServeur(version, false, null))) +
            source.store.lireEnfants("NUTRIENT_VALUES", "refAliment", "std-1")
                .map { LigneCatalogue("NUTRIENT_VALUES", it) }
    }

    fun sauvegarder() = Sauvegarde(lignes.mapValues { it.value.copy() }, revision)

    fun restaurer(sauvegarde: Sauvegarde) {
        lignes.clear()
        sauvegarde.lignes.forEach { (cle, l) -> lignes[cle] = l.copy() }
        revision = sauvegarde.revision
    }

    /** Ferme toutes les sessions (expiration). */
    fun expirerSessions() = jetons.clear()

    private fun racinePartagee(def: TableSync, row: JsonObject): Boolean {
        val racine = TablesSynchronisees.racineCatalogue(def.nom) ?: return false
        val id = CatalogueSync.idRacine(def, row) ?: return false
        return (racine.nom to CleSync.simple(id)) in clesPartagees
    }

    private fun ecrire(
        table: String,
        row: JsonObject,
        deleted: Boolean = false,
        server: InfosServeur? = null
    ): LigneServeur {
        val cle = table to CleSync.deLigne(table, row)
        val l = lignes[cle]?.also {
            it.rowVersion++
            if (!deleted) it.row = normaliser(table, row)
        } ?: LigneServeur(normaliser(table, row), 1, deleted, revision, horloge).also { lignes[cle] = it }
        l.deleted = deleted
        l.revision = revision
        l.updatedAt = horloge
        l.auteur = auteur
        if (server != null) l.server = server
        horloge += 1000
        return l
    }

    /** ESPECES_ALIMENTS.id toujours échangé à null. */
    private fun normaliser(table: String, row: JsonObject): JsonObject =
        if (table == "ESPECES_ALIMENTS") JsonObject(row + ("id" to JsonNull)) else row

    private fun MockRequestHandleScope.traiter(r: HttpRequestData): HttpResponseData {
        val chemin = r.url.encodedPath.removePrefix("/api/v1")
        requetes += "${r.method.value} $chemin"
        val delai = debitRefuse
        if (delai != null && refusDebitRestants > 0) {
            refusDebitRestants--
            return repondre(
                429, """{"error": "rate_limited", "message": "Trop de requêtes."}""",
                mapOf("Retry-After" to listOf("$delai"))
            )
        }
        when (chemin) {
            "/auth/register/challenge" -> return defi()
            "/auth/register" -> return inscrire(r.corps())
            "/auth/external/providers" ->
                return repondre(200, """{"providers": ["google", "apple"], "appLink": true}""")
            "/auth/external/complete" -> return terminerConnexionExterne(r.corps())
            "/auth/login" -> return connecter(r)
        }
        val cookie = r.headers["Cookie"].orEmpty()
        val jeton = cookie.removePrefix("$COOKIE=")
        if (jeton == cookie || jeton !in jetons) return erreur(401, "unauthenticated", "Connexion requise.")
        if (r.method != HttpMethod.Get && r.headers["X-CSRF-Token"] != CSRF) return erreur(403, "csrf_invalid")
        versionDemandee?.takeIf { estEchange(chemin) && versionDemandeeSur(chemin) }?.let { demandee ->
            val annoncee = r.headers["User-Agent"].orEmpty().removePrefix("VetNutriMP/")
            if (numero(annoncee) < numero(demandee)) return repondre(403, buildJsonObject {
                put("error", "app_update_required")
                put("message", "Synchronisation suspendue.")
                put("requiredVersion", demandee)
            }.toString())
        }
        return repondreConnecte(r, chemin, jeton)
    }

    /** Routes d'échange de données, suspendues pour une application plus ancienne que [versionDemandee]. */
    private fun estEchange(chemin: String) = chemin.endsWith("/new-version") || chemin in setOf(
        "/catalog/version", "/catalog/snapshot", "/workspaces/$espace/sync", "/workspaces/$espace/sync/state",
        "/workspaces/$espace/catalog/visible", "/workspaces/$espace/catalog/duplicate"
    )

    private fun numero(version: String) = version.split(".").fold(0L) { n, partie -> n * 1000 + partie.toLong() }

    private fun MockRequestHandleScope.defi(): HttpResponseData {
        if (!defiConnu) return erreur(404, "not_found")
        val bits = difficulteDefi ?: return repondre(200, """{"required": false}""")
        val defi = "v1.0.$bits.defi${++defisRemis}"
        defisValides += defi
        return repondre(
            200,
            """{"required": true, "challenge": "$defi", "difficulty": $bits, "minDelay": 0, "expiresIn": 1800}"""
        )
    }

    private fun MockRequestHandleScope.inscrire(o: JsonObject): HttpResponseData {
        inscriptions += o
        difficulteDefi?.let { bits ->
            val defi = o.texte("challenge")
            val solution = o.texte("solution")
            if (defi == null || solution == null) {
                return erreur(422, "challenge_required", "Vérification anti-robot manquante.")
            }
            // Usage unique, comme le serveur.
            if (!defisValides.remove(defi) || !PreuveDeTravail.verifie(defi, solution, bits)) {
                return erreur(422, "challenge_invalid", "Vérification anti-robot invalide.")
            }
        }
        if (!o.vrai("acceptTerms")) return conditionsNonAcceptees()
        if (o.texte("termsVersion").let { it != null && it != versionConditionsServeur }) return conditionsChangees()
        return repondre(201, """{"status": "pending_email", "message": "Courriel de confirmation envoyé."}""")
    }

    private fun MockRequestHandleScope.conditionsNonAcceptees() =
        erreur(422, "terms_not_accepted", "Acceptez les conditions.")

    private fun MockRequestHandleScope.conditionsChangees() = erreur(409, "terms_outdated", "Conditions changées.")

    /** Connexion par Google ou Apple (`ExternalLoginController` du serveur, simplifié). */
    private fun MockRequestHandleScope.terminerConnexionExterne(o: JsonObject): HttpResponseData {
        connexionsExternes += o
        if (!externePret) return erreur(409, "external_login_pending", "Terminez la connexion dans le navigateur.")
        if (!externeInscrit) {
            if (!o.vrai("register")) {
                return repondre(409, """{"error": "registration_required", "message": "Complétez votre inscription.",
                    "provider": "google", "email": "veto@test.invalid", "displayName": "Camille Martin"}""")
            }
            if (!o.vrai("acceptTerms")) return conditionsNonAcceptees()
            externeInscrit = true
        }
        return repondre(200, profil(), mapOf("Set-Cookie" to listOf(ouvrirSession())))
    }

    private fun MockRequestHandleScope.connecter(r: HttpRequestData): HttpResponseData {
        val o = r.corps()
        if (compteSupprime || o.texte("password") != MOT_DE_PASSE) {
            return erreur(401, "invalid_credentials", "Adresse ou mot de passe incorrect.")
        }
        if (o.texte("email")?.startsWith("admin") == true) {
            val code = o.texte("totp") ?: return erreur(401, "totp_required", "Code de double authentification requis.")
            val normalise = code.uppercase().filterNot { it == '-' || it.isWhitespace() }
            if (code != "123456" && normalise != CODE_DE_SECOURS) return erreur(401, "invalid_totp", "Code incorrect.")
        }
        appareilsPresentes += r.headers["Cookie"]?.takeIf { it.startsWith("$COOKIE_APPAREIL=") }?.substringAfter('=')
        val appareil = "$COOKIE_APPAREIL=appareil-${appareilsPresentes.size}$PORTEE_COOKIE"
        return repondre(200, profil(), mapOf("Set-Cookie" to listOf(ouvrirSession(), appareil)))
    }

    /** Ouvre une session et renvoie le cookie qui la porte. */
    private fun ouvrirSession(): String {
        val jeton = "jeton-${System.nanoTime()}"
        jetons += jeton
        return "$COOKIE=$jeton$PORTEE_COOKIE"
    }

    private fun MockRequestHandleScope.repondreConnecte(
        r: HttpRequestData,
        chemin: String,
        jeton: String
    ): HttpResponseData {
        val ws = "/workspaces/$espace"
        val poste = r.method == HttpMethod.Post
        return when {
            chemin == "/auth/me" -> repondre(200, profil())
            chemin == "/auth/logout" -> {
                jetons -= jeton
                repondre(204, "", finDeSession())
            }
            chemin == "/account/export" -> repondre(200, """{"format": "vetnutri-account-export",
                "exportedAt": "2026-12-14T10:00:00Z", "profile": {"email": "veto@test.invalid"},
                "workspaces": [{"id": "$espace", "rows": {}}]}""")
            chemin == "/account/deletion" -> repondre(200, consequencesDeSuppression())
            chemin == "/account/delete" -> supprimerCompte(r.corps())
            chemin == "/account/preferences" -> {
                if (r.method == HttpMethod.Put) preferences = r.corps().getValue("preferences").jsonObject
                repondre(200, """{"preferences": $preferences}""")
            }
            chemin == "/account/terms" -> {
                val version = r.corps().texte("termsVersion")
                if (version != versionConditionsServeur) return conditionsChangees()
                conditionsAcceptees = version
                repondre(200, conditions())
            }
            chemin == "/workspaces" -> repondre(200, """{"workspaces": [${espaces()}]}""")
            chemin == "/catalog/version" ->
                if (catalogue.isEmpty()) erreur(404, "catalog_not_published") else repondre(200, versionPubliee())
            chemin == "/catalog/snapshot" -> envoyerInstantane(r)
            chemin == "/catalog/nutrient-values" ->
                repondre(200, if (poste) valeursParAliment(r.corps()) else valeursDe(r.url.parameters["label"]))
            chemin == "/catalog/proposals" ->
                if (poste) recevoirProposition(r.corps()) else repondre(200, propositions())
            chemin == "$ws/catalog/visible" -> repondre(200, fichesVisibles(depuis = r.url.parameters["since"]))
            chemin == "$ws/sync/state" && connaitEtat -> {
                val publiee = if (catalogue.isEmpty()) "null" else versionPubliee()
                repondre(200, """{"revision": $revision, "catalog": $publiee, "groups": "$empreinteGroupe",
                    "othersActive": $autrePosteActif}""")
            }
            chemin == "$ws/sync" && poste -> recevoirEnvoi(r.corps())
            chemin == "$ws/sync" -> {
                val depuis = r.url.parameters["since"]!!.toLong()
                if (depuis > revision) return revisionInconnue()
                repondre(200, reception(depuis, limite = r.url.parameters["limit"]?.toInt() ?: 500))
            }
            chemin.startsWith("$ws/catalog/") && chemin.endsWith("/new-version") -> {
                val (table, id) = chemin.removePrefix("$ws/catalog/").split("/")
                repondre(201, nouvelleVersion(table, id, r.corps()["content"]!!.jsonObject))
            }
            chemin == "$ws/catalog/duplicate" && poste -> {
                val o = r.corps()
                val copie = dupliquer(o.requis("table"), o.requis("rowId"))
                if (copie != null) repondre(201, copie) else erreur(404, "fiche_not_found")
            }
            else -> erreur(404, "not_found")
        }
    }

    private fun finDeSession() = mapOf("Set-Cookie" to listOf("$COOKIE=; Path=/; Max-Age=0"))

    private fun MockRequestHandleScope.revisionInconnue() = erreur(409, "sync_reset_required", "Révision inconnue.")

    private fun consequencesDeSuppression(): String {
        val obstacle = groupeSansAutreResponsable && consequencesLues
        consequencesLues = true
        return """{"canDelete": ${!obstacle}, "blockers": [], "lastAdmin": false,
            "groupBlockers": ${if (obstacle) """[{"id": "g1", "name": "Club", "otherMembers": 1}]""" else "[]"},
            "groupsDeleted": [{"id": "g2", "name": "Solo"}],
            "groupsLeft": [{"id": "g3", "name": "Réseau", "sharesRemoved": 2}],
            "workspacesDeleted": [${espaceJson()}], "workspacesLeft": [], "examSubmissionsDeleted": 0,
            "totpRequired": false}"""
    }

    private fun MockRequestHandleScope.supprimerCompte(o: JsonObject): HttpResponseData {
        if (o.texte("password") != MOT_DE_PASSE) return erreur(403, "invalid_password", "Mot de passe incorrect.")
        if (groupeSansAutreResponsable) {
            return erreur(409, "sole_group_responsible", "Seul responsable d'un groupe de partage.")
        }
        compteSupprime = true
        jetons.clear()
        return repondre(200, """{"deleted": true, "workspacesDeleted": 1, "workspacesLeft": 0}""", finDeSession())
    }

    private fun versionPubliee() =
        """{"version": $versionCatalogue, "publishedAt": "2026-12-13T12:00:00Z", "sha256": "$SHA_CATALOGUE"}"""

    private fun MockRequestHandleScope.envoyerInstantane(r: HttpRequestData): HttpResponseData {
        val allege = r.url.parameters["light"] == "1"
        if (allege && !instantaneAllegeDisponible) return erreur(404, "light_snapshot_unavailable")
        val etag = "W/\"$versionCatalogue-$SHA_CATALOGUE${if (allege) "-light" else ""}\""
        if (r.headers["If-None-Match"] == etag) return respond("", HttpStatusCode.NotModified)
        telechargementsInstantane++
        if (allege) telechargementsInstantaneAllege++
        return repondre(200, instantane(allege), mapOf("ETag" to listOf(etag)))
    }

    private fun lignesDuCatalogue(table: String) = catalogue.filter { it.table == table }.map { it.row }

    /** Valeurs des aliments demandés, par aliment ; les libellés y sont cités par leur rang. */
    private fun valeursParAliment(o: JsonObject): String {
        appelsValeursNutritives++
        val demandes = o["foods"]!!.jsonArray.map { it.jsonPrimitive.content }
        alimentsDemandes += demandes
        val libelles = LinkedHashMap<String, Int>()
        val valeurs = LinkedHashMap<String, MutableList<JsonArray>>()
        for (row in lignesDuCatalogue("NUTRIENT_VALUES")) {
            val aliment = row.requis("refAliment")
            if (aliment !in demandes) continue
            val rang = libelles.getOrPut(row.requis("nutrientLabel")) { libelles.size }
            valeurs.getOrPut(aliment) { mutableListOf() } += JsonArray(listOf(JsonPrimitive(rang), row["value"]!!))
        }
        return buildJsonObject {
            put("labels", JsonArray(libelles.keys.map { JsonPrimitive(it) }))
            put("values", JsonObject(valeurs.mapValues { JsonArray(it.value) }))
        }.toString()
    }

    private fun valeursDe(libelle: String?): String {
        appelsColonneNutritive++
        val lignes = lignesDuCatalogue("NUTRIENT_VALUES").filter { it.requis("nutrientLabel") == libelle }
        return buildJsonObject {
            put("label", libelle)
            put("values", JsonObject(lignes.associate { it.requis("refAliment") to it["value"]!! }))
        }.toString()
    }

    private fun fichesVisibles(depuis: String?): String {
        if (depuis == empreinteGroupe) return """{"unchanged": true, "fingerprint": "$empreinteGroupe"}"""
        val reponse = ReponseVisible(false, empreinteGroupe, emptyList(), fichesDeGroupe)
        return json.encodeToString(ReponseVisible.serializer(), reponse)
    }

    private fun MockRequestHandleScope.recevoirEnvoi(o: JsonObject): HttpResponseData {
        avantEnvoi?.let { avantEnvoi = null; it() }
        val changes = o["changes"]!!.jsonArray.map { it.jsonObject }
        val atomique = o.vrai("atomic")
        val base = o["baseRevision"]?.jsonPrimitive?.longOrNull?.takeIf { connaitRevisionDeBase }
        if (atomique) envoisAtomiques++
        if (changes.size > 500) return erreur(413, "too_many_changes")
        if (base != null && base < revision) return erreur(409, "sync_stale_revision", "L'espace a changé.")
        if (base != null && base > revision) return revisionInconnue()
        envois += changes.map { c ->
            val table = c.requis("table")
            table to CleSync.deLigne(table, c["row"]!!.jsonObject)
        }
        val reponse = envoi(changes, atomique)
        if (perdreReponseEnvoi) {
            perdreReponseEnvoi = false
            throw IOException("Réponse perdue")
        }
        return repondre(200, reponse)
    }

    private fun MockRequestHandleScope.recevoirProposition(o: JsonObject): HttpResponseData {
        if (o.texte("justification").isNullOrBlank()) {
            return erreur(422, "validation_error", "Justification obligatoire.")
        }
        propositionsRecues += o
        return repondre(201, buildJsonObject { put("proposal", proposition(propositionsRecues.size, o)) }.toString())
    }

    /** Propositions du compte, la plus récente d'abord. */
    private fun propositions() = buildJsonObject {
        put("proposals", JsonArray(propositionsRecues.mapIndexed { i, o -> proposition(i + 1, o) }.reversed()))
    }.toString()

    private fun proposition(numero: Int, o: JsonObject): JsonObject = buildJsonObject {
        put("id", "prop-$numero")
        put("kind", o.requis("kind"))
        put("status", "pending")
        put("workspaceId", o.texte("workspaceId"))
        put("targetTable", o.requis("targetTable"))
        put("targetId", o.texte("targetId"))
        put("label", "Fiche $numero")
        put("justification", o.requis("justification"))
        put("published", false)
        put("createdAt", "2026-12-13T12:00:00Z")
        put("updatedAt", "2026-12-13T12:00:00Z")
        put("rowVersion", 1)
    }

    /** [row] avec un nouvel identifiant, si celui de la table est propre à la ligne (`uuid`). */
    private fun reidentifiee(def: TableSync, row: Map<String, JsonElement>) = JsonObject(
        if (def.cle == listOf("uuid")) row + ("uuid" to JsonPrimitive("u-${System.nanoTime()}")) else row
    )

    /** Copie personnelle d'une fiche du catalogue partagé, dans une nouvelle révision ; null si elle n'y est pas. */
    private fun dupliquer(table: String, rowId: String): String? {
        val def = TablesSynchronisees.requise(table)
        val racine = lignesDuCatalogue(table).firstOrNull { CatalogueSync.idRacine(def, it) == rowId } ?: return null
        revision++
        val nouvelId = JsonPrimitive("dup-${++compteurCopies}")
        ecrire(table, JsonObject(racine + (def.cle.single() to nouvelId)), server = InfosServeur(1, false, null))
        for (enfant in TablesSynchronisees.enfants(table)) {
            val lien = enfant.parent!!.colonne
            lignesDuCatalogue(enfant.nom).filter { it.texte(lien) == rowId }
                .forEach { ecrire(enfant.nom, reidentifiee(enfant, it + (lien to nouvelId))) }
        }
        return buildJsonObject {
            put("id", nouvelId)
            put("table", table)
            put("source", rowId)
            put("revision", revision)
        }.toString()
    }

    private fun espaces() = (listOf(espaceJson()) + autresEspaces).joinToString(", ")

    private fun espaceJson() =
        """{"id": "$espace", "type": "personal", "name": "Espace de test", "role": "responsable"}"""

    private fun profil() = """{"user": {"id": "u-1", "email": "veto@test.invalid", "displayName": "Dr Test",
        "status": "active"}, "status": "active", "workspaces": [${espaces()}], "csrfToken": "$CSRF",
        "terms": ${conditions()}}"""

    private fun conditions() = buildJsonObject {
        put("acceptedVersion", conditionsAcceptees)
        put("acceptedAt", conditionsAcceptees?.let { "2026-12-14T10:00:00Z" })
        put("currentVersion", versionConditionsServeur)
        put("upToDate", conditionsAcceptees == versionConditionsServeur)
    }.toString()

    private fun InfosServeur.enJson() = buildJsonObject {
        put("version", version)
        put("deprecated", deprecated)
        put("remplacePar", remplacePar)
    }

    /** Instantané au format du serveur, une ligne de fichier par ligne de table ; [allege] : sans les valeurs. */
    private fun instantane(allege: Boolean): String = buildString {
        append("{\"format\": \"vetnutri-catalog-snapshot\", \"version\": $versionCatalogue, ")
        append("\"publishedAt\": \"2026-12-13T12:00:00Z\", \"roomVersion\": 43, \"tables\": {\n")
        val tables = TablesSynchronisees.tables.filter { it.catalogue && !(allege && it.nom == "NUTRIENT_VALUES") }
        tables.joinTo(this, ",\n") { t ->
            val lignesTable = catalogue.filter { it.table == t.nom }.map { l ->
                if (l.server == null) l.row else JsonObject(l.row + ("_server" to l.server.enJson()))
            }
            "\"${t.nom}\": [" + if (lignesTable.isEmpty()) "]" else lignesTable.joinToString(",\n", "\n", "\n]")
        }
        append("\n}")
        if (allege) {
            val libelles = lignesDuCatalogue("NUTRIENT_VALUES").map { it.requis("nutrientLabel") }.distinct().sorted()
            append(", \"nutrientLabels\": ${JsonArray(libelles.map { JsonPrimitive(it) })}")
        }
        append("}\n")
    }

    private fun changement(table: String, l: LigneServeur): JsonObject = buildJsonObject {
        put("table", table)
        put("row", l.row)
        put("deleted", l.deleted)
        put("rowVersion", l.rowVersion)
        put("revision", l.revision)
        put("updatedAt", Instant.ofEpochMilli(l.updatedAt).toString())
        put("updatedBy", l.auteur)
        if (TablesSynchronisees.requise(table).versionnee) {
            put("server", (l.server ?: InfosServeur(1, false, null)).enJson())
        }
    }

    /** Lignes changées après la révision [depuis] ; une page ne coupe jamais une révision. */
    private fun reception(depuis: Long, limite: Int): String {
        val parRevision = lignes.entries.filter { it.value.revision > depuis }
            .sortedWith(compareBy({ it.value.revision }, { RANGS[it.key.first] }, { it.key.second }))
            .groupBy { it.value.revision }
        val page = mutableListOf<JsonObject>()
        var derniere = depuis
        var encore = false
        for ((rev, groupe) in parRevision) {
            if (page.isNotEmpty() && page.size + groupe.size > limite) {
                encore = true
                break
            }
            page += groupe.map { changement(it.key.first, it.value) }
            derniere = rev
        }
        return buildJsonObject {
            put("revision", revision)
            put("changes", JsonArray(page))
            put("hasMore", encore)
            put("nextSince", if (encore) derniere else revision)
            put("authors", AUTEURS)
        }.toString()
    }

    /** Applique un lot, parents d'abord et suppressions à la fin ; [atomique] : tout ou rien (`SyncService::push`). */
    private fun envoi(changes: List<JsonObject>, atomique: Boolean): String {
        val avant = if (atomique) sauvegarder() else null
        val horlogeAvant = horloge
        val revisionLot = revision + 1
        val citees = vivantes("ALIMENTS").mapNotNull { it.texte("refAlimUnif") }.toSet()
        val ordre = changes.indices.sortedBy { i ->
            val rang = RANGS[changes[i].requis("table")] ?: 0
            if (changes[i].vrai("deleted")) 1000 - rang else rang
        }
        val parIndex = ordre.associateWith { appliquer(changes[it], citees, revisionLot) }
        var resultats = changes.indices.map { parIndex.getValue(it) }
        if (avant != null && resultats.any { it.statut != "applied" }) {
            restaurer(avant)
            horloge = horlogeAvant
            resultats = resultats.map {
                if (it.statut == "applied") ResultatLigne("not_applied", "batch_rolled_back") else it
            }
        }
        return buildJsonObject {
            put("revision", revision)
            put("results", JsonArray(resultats.mapIndexed { i, resultat -> resultat.enJson(i) }))
            put("authors", AUTEURS)
        }.toString()
    }

    /** Sort d'une ligne envoyée ; [details] : version, ligne du serveur… */
    private class ResultatLigne(
        val statut: String,
        private val code: String? = null,
        private val details: Map<String, JsonElement> = emptyMap()
    ) {
        fun enJson(index: Int) = buildJsonObject {
            put("index", index)
            put("status", statut)
            if (code != null) put("error", buildJsonObject { put("code", code); put("message", "Refus : $code") })
            details.forEach { (cle, valeur) -> put(cle, valeur) }
        }
    }

    /** Vérifie et applique une ligne d'un envoi ; [citees] : aliments cités par une ration avant ce lot. */
    private fun appliquer(change: JsonObject, citees: Set<String>, revisionLot: Long): ResultatLigne {
        val table = change.requis("table")
        val row = change["row"]!!.jsonObject
        val base = change["baseRowVersion"]?.jsonPrimitive?.longOrNull
        val supprimer = change.vrai("deleted")
        val def = TablesSynchronisees.requise(table)
        val cle = CleSync.deLigne(def, row)
        fun refus(code: String) = ResultatLigne("rejected", code)
        fun inchangee(vararg details: Pair<String, JsonElement>) =
            ResultatLigne("applied", details = mapOf("unchanged" to JsonPrimitive(true), *details))

        if (table in tablesInterdites) return ResultatLigne("forbidden", "insufficient_role")
        if (table in tablesInvalides) return refus("validation_error")
        if ((table to cle) in clesPartagees || racinePartagee(def, row)) return ResultatLigne("read_only", "shared_row")
        val existante = lignes[table to cle]
        if (existante == null) {
            if (supprimer) return inchangee()
            if (base != null) return refus("row_missing")
            if (def.cle.any { row.texte(it) in identifiantsPris }) return refus("id_unavailable")
        } else {
            val version = "rowVersion" to JsonPrimitive(existante.rowVersion)
            if (supprimer && existante.deleted) return inchangee()
            if (!supprimer && !existante.deleted && egales(table, existante.row, row)) return inchangee(version)
            if (base != existante.rowVersion) {
                val ligneDuServeur = "serverRow" to changement(table, existante)
                return ResultatLigne("conflict", "row_version_mismatch", mapOf(version, ligneDuServeur))
            }
        }
        if (!supprimer) {
            if (!parentVivant(def, row)) return refus("parent_missing")
            if (violeUnicite(table, cle, row)) return refus("unique_violation")
            val racine = TablesSynchronisees.racineCatalogue(table)
            if (existante != null && racine?.nom == "FOOD" && CatalogueSync.idRacine(def, row) in citees) {
                return refus("versioned_row_in_use")
            }
        }
        revision = revisionLot
        val ecrite = ecrire(table, row, supprimer)
        if (supprimer) cascade(def, row)
        return ResultatLigne("applied", details = mapOf("rowVersion" to JsonPrimitive(ecrite.rowVersion)))
    }

    private fun egales(table: String, a: JsonObject, b: JsonObject) =
        ComparaisonLignes.egales(table, normaliser(table, a), normaliser(table, b))

    private fun violeUnicite(table: String, cle: String, row: JsonObject): Boolean {
        val colonnes = INDEX_UNIQUES[table] ?: return false
        val valeurs = colonnes.map { row.texte(it) ?: return false }
        return lignes.any { (k, l) ->
            k.first == table && k.second != cle && !l.deleted && colonnes.map { l.row.texte(it) } == valeurs
        }
    }

    private fun parentVivant(def: TableSync, row: JsonObject): Boolean {
        val parent = def.parent ?: return true
        val cle = parent.table to CleSync.simple(row.texte(parent.colonne) ?: return false)
        return lignes[cle]?.deleted == false || cle in clesPartagees
    }

    private fun cascade(def: TableSync, row: JsonObject) {
        val id = row.texte(def.cle.singleOrNull() ?: return) ?: return
        for (enfant in TablesSynchronisees.enfants(def.nom)) {
            for (ligne in vivantes(enfant.nom).filter { it.texte(enfant.parent!!.colonne) == id }) {
                ecrire(enfant.nom, ligne, deleted = true)
                cascade(enfant, ligne)
            }
        }
    }

    /** Nouvelle version d'une fiche personnelle citée : l'ancienne reste, dépréciée et remplacée par elle. */
    private fun nouvelleVersion(table: String, rowId: String, contenu: JsonObject): String {
        revision++
        val nouvelId = "nv-${++compteurVersions}"
        val ancienne = ligne(table, CleSync.simple(rowId))!!
        val versionAncienne = ancienne.server?.version ?: 1
        val version = versionAncienne + 1
        for ((t, liste) in contenu["rows"]!!.jsonObject) {
            val def = TablesSynchronisees.requise(t)
            for (row in liste.jsonArray.map { it.jsonObject }) {
                if (def.parent == null) {
                    val cle = def.cle.single() to JsonPrimitive(nouvelId)
                    val racine = JsonObject(row + cle + ("version" to JsonPrimitive(version)))
                    ecrire(t, racine, server = InfosServeur(version, false, null))
                } else {
                    ecrire(t, reidentifiee(def, row + (def.parent.colonne to JsonPrimitive(nouvelId))))
                }
            }
        }
        val depreciee =
            if (table == "FOOD") JsonObject(ancienne.row + ("deprecated" to JsonPrimitive(1))) else ancienne.row
        ecrire(table, depreciee, server = InfosServeur(versionAncienne, true, nouvelId))
        return buildJsonObject {
            put("id", nouvelId)
            put("replaces", rowId)
            put("version", version)
            put("revision", revision)
        }.toString()
    }

    private fun HttpRequestData.corps(): JsonObject = json.parseToJsonElement((body as TextContent).text).jsonObject

    private fun JsonObject.vrai(cle: String) = this[cle]?.jsonPrimitive?.booleanOrNull == true

    private companion object {
        const val MOT_DE_PASSE = "secret"
        const val CODE_DE_SECOURS = "ABCDEFGHIJ"
        const val CSRF = "csrf-1"
        const val SHA_CATALOGUE = "sha-1"
        const val COOKIE = SyncApiClient.COOKIE
        const val COOKIE_APPAREIL = SyncApiClient.COOKIE_APPAREIL
        const val PORTEE_COOKIE = "; Path=/; Secure; HttpOnly; SameSite=Strict"
        val AUTEURS = buildJsonObject { put("u-1", "Dr Test"); put("u-2", "Dr Claire Petit") }
        val RANGS = TablesSynchronisees.tables.associate { it.nom to it.rang }

        /** Index uniques du serveur (mêmes que ceux de Room), vérifiés sur les lignes vivantes. */
        val INDEX_UNIQUES = mapOf(
            "ALIMENTS" to listOf("refAlimUnif", "refRation"),
            "ALIMENTS_RECETTES" to listOf("refAlimUnif", "refRecipe"),
            "CONSULTATION_KEYWORDS" to listOf("label")
        )
    }
}
