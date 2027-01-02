package fr.vetbrain.vetnutri_mp.Examens

import fr.vetbrain.vetnutri_mp.Data.jsonEchange
import fr.vetbrain.vetnutri_mp.Sync.SyncApiClient
import fr.vetbrain.vetnutri_mp.Sync.configurerClientSync
import fr.vetbrain.vetnutri_mp.Sync.erreur
import fr.vetbrain.vetnutri_mp.Sync.repondre
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Utils.lireJson
import fr.vetbrain.vetnutri_mp.Utils.listeJson
import fr.vetbrain.vetnutri_mp.Utils.objets
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpMethod
import io.ktor.http.content.TextContent
import kotlin.time.Instant
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Faux serveur (Ktor MockEngine) de la notation d'examen en ligne : reproduit les règles de
 * `server/src/Routes/exams.php` utiles aux clients (session et CSRF, école, clé « etudiant »,
 * étudiants sans appartenance à l'école, examens par état et période, dernière remise seule,
 * notes visibles de l'étudiant après publication seulement).
 */
class FauxServeurExamens {
    /** Horloge du serveur. */
    var maintenant: Instant = Instant.parse("2026-12-13T12:00:00Z")

    private class Compte(val id: String, val courriel: String, val nom: String)

    private class Ecole(val id: String, val nom: String, val membres: MutableMap<String, String>)

    private class Examen(
        val id: String,
        val ecole: String,
        var saisie: SaisieExamen,
        var version: Int = 1,
        var notesPubliees: String? = null
    )

    class Remise(
        val id: String,
        val examen: String,
        val etudiant: String,
        var attempt: Int,
        var copie: String,
        val premiere: String,
        var date: String,
        var numero: String?
    )

    private class Refus(val statut: Int, val code: String) : Exception(code)

    private val comptes = listOf(
        Compte("u-prof", "prof@test.invalid", "Pr Enseignant"),
        Compte("u-eleve", "eleve@test.invalid", "Élève Un"),
        Compte("u-autre", "autre@test.invalid", "Autre Élève")
    )

    /** Jeton de session → compte. */
    private val sessions = mutableMapOf<String, String>()
    private val ecoles = mutableListOf<Ecole>()

    /** Clé d'invitation → (école, rôle). */
    private val cles = mutableMapOf<String, Pair<String, String>>()

    /** (école, compte) → numéro d'étudiant. */
    private val inscrits = mutableMapOf<Pair<String, String>, String?>()
    private val examens = mutableListOf<Examen>()
    val remises = mutableListOf<Remise>()

    /** Remise → note enregistrée. */
    private val notes = mutableMapOf<String, NoteAEnvoyer>()
    private var compteur = 0

    /** null : serveur antérieur, sans groupes d'étudiants (404). */
    var groupes: List<GroupeEtudiants>? = null

    private val engine = MockEngine { traiter(it) }

    fun client(): HttpClient = HttpClient(engine) { configurerClientSync() }

    /** Copie conservée de la dernière remise d'un compte. */
    fun copieDe(courriel: String): String? =
        remises.lastOrNull { compte(it.etudiant).courriel == courriel }?.copie

    private fun compte(id: String) = comptes.first { it.id == id }

    /** Identifiant de 36 caractères, comme un UUID du serveur. */
    private fun id(prefixe: String) = "$prefixe-" + (++compteur).toString().padStart(35 - prefixe.length, '0')

    private fun MockRequestHandleScope.traiter(r: HttpRequestData): HttpResponseData {
        val chemin = r.url.encodedPath.removePrefix("/api/v1").trim('/').split('/')
        val corps = (r.body as? TextContent)?.text
        val recu = if (corps.isNullOrBlank()) JsonObject(emptyMap()) else lireJson(corps)
        if (chemin == listOf("auth", "login")) {
            val compte = comptes.firstOrNull { it.courriel == recu.texte("email") }?.id
                ?: return erreur(401, "invalid_credentials")
            val jeton = "jeton-${++compteur}"
            sessions[jeton] = compte
            val cookie = "${SyncApiClient.COOKIE}=$jeton; Path=/; Secure; HttpOnly"
            return repondre(200, profil(compte), mapOf("Set-Cookie" to listOf(cookie)))
        }
        val cookie = r.headers["Cookie"].orEmpty()
        val compte = sessions[cookie.substringAfter("${SyncApiClient.COOKIE}=").substringBefore(';')]
            ?: return erreur(401, "unauthenticated")
        if (r.method != HttpMethod.Get && r.headers["X-CSRF-Token"] != CSRF) return erreur(403, "csrf_invalid")
        return try {
            val avecCopies = r.url.parameters["withCopies"] == "1"
            val (statut, contenu) = router(compte, r.method.value, chemin, recu, avecCopies)
            repondre(statut, contenu)
        } catch (e: Refus) {
            erreur(e.statut, e.code)
        }
    }

    private fun router(
        compte: String,
        methode: String,
        chemin: List<String>,
        recu: JsonObject,
        avecCopies: Boolean
    ): Pair<Int, String> = when {
        chemin == listOf("auth", "me") -> 200 to profil(compte)
        chemin == listOf("workspaces") && methode == "GET" -> 200 to """{"workspaces": [${espaces(compte)}]}"""
        chemin == listOf("workspaces") && methode == "POST" -> {
            val ecole = Ecole(id("ecole"), recu.champ("name"), mutableMapOf(compte to "responsable"))
            ecoles += ecole
            201 to espace(ecole, "responsable")
        }
        chemin == listOf("invitations", "redeem") -> {
            val (id, role) = cles[recu.champ("key")] ?: throw Refus(422, "invalid_invitation")
            val ecole = ecole(id)
            if (role == "etudiant") {
                if ((id to compte) in inscrits) throw Refus(409, "already_enrolled")
                inscrits[id to compte] = null
            } else {
                ecole.membres[compte] = role
            }
            200 to """{"workspace": ${espace(ecole, role)}}"""
        }
        chemin[0] == "student" -> etudiant(compte, methode, chemin.drop(1), recu)
        chemin[0] == "workspaces" -> enseignant(compte, methode, chemin[1], chemin.drop(2), recu, avecCopies)
        else -> throw Refus(404, "not_found")
    }

    private fun etudiant(compte: String, methode: String, chemin: List<String>, recu: JsonObject): Pair<Int, String> {
        val id = chemin.getOrNull(1)
        return when {
            chemin == listOf("schools") -> 200 to listeJson(
                "schools", inscrits.keys.filter { it.second == compte }.map { ecoleEtudiant(it.first, compte) }
            )
            chemin.size == 2 && chemin[0] == "schools" && methode in setOf("PATCH", "DELETE") -> {
                val inscription = chemin[1] to compte
                if (inscription !in inscrits) throw Refus(404, "school_not_found")
                if (methode == "DELETE") {
                    inscrits -= inscription
                    204 to ""
                } else {
                    inscrits[inscription] = recu.champ("studentNumber")
                    200 to ecoleEtudiant(chemin[1], compte)
                }
            }
            chemin == listOf("exams") ->
                200 to listeJson("exams", examensVisibles(compte).map { examenEtudiant(it, compte) })
            chemin.size == 2 && chemin[0] == "exams" -> 200 to examenEtudiant(examenVisible(compte, id), compte)
            chemin.size == 3 && chemin[2] == "submission" && methode == "POST" -> {
                val examen = examenVisible(compte, id)
                remettre(examen, compte, recu)
                201 to examenEtudiant(examen, compte)
            }
            else -> throw Refus(404, "not_found")
        }
    }

    private fun remettre(examen: Examen, compte: String, recu: JsonObject) {
        if (!ouvert(examen)) {
            val pasEncore = maintenant < Instant.parse(examen.saisie.opensAt)
            throw Refus(409, if (pasEncore) "exam_not_open" else "exam_closed")
        }
        val copie = recu.champ("copy")
        val animal = lireJson(copie).objets("animals").singleOrNull()
        if (animal == null || animal.objets("consultations").isEmpty()) throw Refus(422, "validation_error")
        recu.texte("studentNumber")?.let { inscrits[examen.ecole to compte] = it }
        val numero = inscrits[examen.ecole to compte]
        val date = maintenant.toString()
        val precedente = remise(examen, compte)
        if (precedente == null) {
            remises += Remise(id("remise"), examen.id, compte, 1, copie, date, date, numero)
        } else {
            precedente.attempt++
            precedente.copie = copie
            precedente.date = date
            precedente.numero = numero
        }
    }

    private fun enseignant(
        compte: String,
        methode: String,
        ecoleId: String,
        chemin: List<String>,
        recu: JsonObject,
        avecCopies: Boolean
    ): Pair<Int, String> {
        val role = ecoles.firstOrNull { it.id == ecoleId }?.membres?.get(compte)
            ?: throw Refus(404, "workspace_not_found")
        fun verifierEcriture() {
            if (role !in setOf("responsable", "veterinaire")) throw Refus(403, "forbidden")
        }
        fun examen() = examens.firstOrNull { it.id == chemin[1] && it.ecole == ecoleId }
            ?: throw Refus(404, "exam_not_found")
        fun saisie() = jsonEchange.decodeFromJsonElement(SaisieExamen.serializer(), recu)
        return when {
            chemin == listOf("invitations") && methode == "POST" -> {
                verifierEcriture()
                val cle = "CLE-${++compteur}"
                val roleOffert = recu.champ("role")
                cles[cle] = ecoleId to roleOffert
                val usages = recu["maxUses"]?.jsonPrimitive?.intOrNull ?: 1
                201 to """{"id": "inv", "role": "$roleOffert", "key": "$cle", "maxUses": $usages}"""
            }
            chemin == listOf("students") -> {
                verifierEcriture()
                val siens = inscrits.filterKeys { it.first == ecoleId }.map { (inscription, numero) ->
                    val c = compte(inscription.second)
                    json(EtudiantInscrit(c.id, c.nom, c.courriel, numero))
                }
                200 to listeJson("students", siens)
            }
            chemin == listOf("student-groups") -> {
                val connus = groupes ?: throw Refus(404, "not_found")
                200 to listeJson("groups", connus.map { json(it) })
            }
            chemin == listOf("exams") && methode == "GET" ->
                200 to listeJson("exams", examens.filter { it.ecole == ecoleId }.map(::examenEnseignant))
            chemin == listOf("exams") && methode == "POST" -> {
                verifierEcriture()
                val examen = Examen(id("examen"), ecoleId, saisie())
                examens += examen
                201 to examenEnseignant(examen)
            }
            chemin.size == 2 && methode == "PATCH" -> {
                verifierEcriture()
                val examen = examen()
                val saisie = saisie()
                if (saisie.rowVersion != examen.version) throw Refus(409, "exam_version_mismatch")
                // Champ absent : réservation inchangée
                examen.saisie = saisie.copy(groupIds = saisie.groupIds ?: examen.saisie.groupIds)
                examen.version++
                200 to examenEnseignant(examen)
            }
            chemin.size == 3 && chemin[2] == "submissions" -> {
                val examen = examen()
                200 to listeJson("submissions", remises.filter { it.examen == examen.id }.map { copie(it, avecCopies) })
            }
            chemin.size == 3 && chemin[2] == "results" && methode == "PUT" -> {
                verifierEcriture()
                val examen = examen()
                val envoyees = jsonEchange.decodeFromJsonElement(
                    ListSerializer(NoteAEnvoyer.serializer()), recu.getValue("results")
                )
                val perimees = envoyees.count { noter(examen, it) }
                200 to """{"saved": ${envoyees.size}, "outdated": $perimees, "exam": ${examenEnseignant(examen)}}"""
            }
            chemin.size == 4 && chemin[2] == "results" && chemin[3] == "publish" -> {
                verifierEcriture()
                val examen = examen()
                // Publication après la clôture seulement
                if (methode == "POST" && ouvert(examen)) throw Refus(409, "exam_still_open")
                examen.notesPubliees = if (methode == "POST") maintenant.toString() else null
                200 to examenEnseignant(examen)
            }
            else -> throw Refus(404, "not_found")
        }
    }

    /** Enregistre [note] ; vrai si elle porte sur une remise remplacée depuis. */
    private fun noter(examen: Examen, note: NoteAEnvoyer): Boolean {
        val remise = remises.firstOrNull { it.id == note.submissionId && it.examen == examen.id }
        // Remise notée : celle de la copie chargée par l'enseignant (jamais une remise future)
        if (remise == null || note.attempt !in 1..remise.attempt) throw Refus(422, "validation_error")
        notes[remise.id] = note
        return note.attempt < remise.attempt
    }

    private fun JsonObject.champ(cle: String) = texte(cle) ?: throw Refus(422, "validation_error")

    private fun ecole(id: String) = ecoles.first { it.id == id }

    private fun ouvert(examen: Examen) = examen.saisie.status == EtatExamen.PUBLIE &&
        maintenant >= Instant.parse(examen.saisie.opensAt) && maintenant < Instant.parse(examen.saisie.closesAt)

    private fun examensVisibles(compte: String) =
        examens.filter { (it.ecole to compte) in inscrits && it.saisie.status != EtatExamen.BROUILLON }

    private fun examenVisible(compte: String, id: String?) =
        examensVisibles(compte).firstOrNull { it.id == id } ?: throw Refus(404, "exam_not_found")

    private fun remise(examen: Examen, compte: String) =
        remises.firstOrNull { it.examen == examen.id && it.etudiant == compte }

    private fun note(remise: Remise): NotePubliee? = notes[remise.id]?.let {
        NotePubliee(it.score, it.maxScore, it.detail, it.comment, it.attempt, it.attempt < remise.attempt)
    }

    private inline fun <reified T> json(valeur: T): String = jsonEchange.encodeToString(valeur)

    private fun examenEnseignant(examen: Examen): String {
        val saisie = examen.saisie
        val siennes = remises.filter { it.examen == examen.id }
        return json(
            ExamenEnLigne(
                id = examen.id, workspaceId = examen.ecole, examCode = saisie.examCode,
                exerciseCode = saisie.exerciseCode, title = saisie.title, instructions = saisie.instructions,
                opensAt = saisie.opensAt, closesAt = saisie.closesAt, status = saisie.status, open = ouvert(examen),
                gradesPublished = examen.notesPubliees != null, gradesPublishedAt = examen.notesPubliees,
                submissions = siennes.size, results = siennes.count { it.id in notes }, rowVersion = examen.version,
                groupRestricted = saisie.groupIds.orEmpty().isNotEmpty(), groupIds = saisie.groupIds.orEmpty()
            )
        )
    }

    private fun examenEtudiant(examen: Examen, compte: String): String {
        val saisie = examen.saisie
        val remise = remise(examen, compte)
        return json(
            ExamenEtudiant(
                id = examen.id, schoolId = examen.ecole, schoolName = ecole(examen.ecole).nom,
                examCode = saisie.examCode, exerciseCode = saisie.exerciseCode, title = saisie.title,
                instructions = saisie.instructions, opensAt = saisie.opensAt, closesAt = saisie.closesAt,
                status = saisie.status, open = ouvert(examen), gradesPublished = examen.notesPubliees != null,
                submission = remise?.let {
                    RemiseEtudiant(it.attempt, it.premiere, it.date, it.copie.length, "copie")
                },
                // La note n'est visible de l'étudiant qu'après publication
                result = remise?.takeIf { examen.notesPubliees != null && !ouvert(examen) }?.let(::note)
            )
        )
    }

    private fun copie(remise: Remise, avecCopie: Boolean): String {
        val etudiant = compte(remise.etudiant)
        return json(
            CopieRemise(
                id = remise.id, studentUserId = etudiant.id, displayName = etudiant.nom, email = etudiant.courriel,
                studentNumber = remise.numero, attempt = remise.attempt, firstSubmittedAt = remise.premiere,
                submittedAt = remise.date, bytes = remise.copie.length, result = note(remise),
                copy = remise.copie.takeIf { avecCopie }
            )
        )
    }

    private fun ecoleEtudiant(id: String, compte: String) =
        json(EcoleEtudiant(id, ecole(id).nom, inscrits[id to compte]))

    private fun espace(ecole: Ecole, role: String) =
        """{"id": "${ecole.id}", "type": "ecole", "name": "${ecole.nom}", "role": "$role"}"""

    private fun espaces(compte: String): String {
        val perso = """{"id": "perso-$compte", "type": "personal", "name": "Mon espace", "role": "responsable"}"""
        val siennes = ecoles.mapNotNull { ecole -> ecole.membres[compte]?.let { espace(ecole, it) } }
        return (listOf(perso) + siennes).joinToString()
    }

    private fun profil(id: String) = with(compte(id)) {
        """{"user": {"id": "$id", "email": "$courriel", "displayName": "$nom", "status": "active"},
            "status": "active", "workspaces": [${espaces(id)}], "csrfToken": "$CSRF"}"""
    }

    private companion object {
        const val CSRF = "csrf-examens"
    }
}
