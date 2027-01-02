package fr.vetbrain.vetnutri_mp.Cas

import fr.vetbrain.vetnutri_mp.Data.AnimalApi
import fr.vetbrain.vetnutri_mp.Data.ConsultationApi
import fr.vetbrain.vetnutri_mp.Data.FoodApi
import fr.vetbrain.vetnutri_mp.Data.RationItemApi
import fr.vetbrain.vetnutri_mp.Data.ficheAnimal
import fr.vetbrain.vetnutri_mp.Data.ficheRation
import fr.vetbrain.vetnutri_mp.Data.fichier
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Utils.lireJson
import fr.vetbrain.vetnutri_mp.Utils.listeJson
import fr.vetbrain.vetnutri_mp.Utils.requis
import fr.vetbrain.vetnutri_mp.Utils.routeInconnue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun rationDeCas(id: String, consultation: String, numero: Int) =
    ficheRation(id, consultation, "Ration $numero", listOf(RationItemApi("l-$id", "f-1", 120.0, 1.0)), numero)

/** « Rex », beagle numéro 250268 de [proprietaire]. */
internal fun animalDeCas(proprietaire: String, vararg consultations: ConsultationApi): AnimalApi =
    ficheAnimal("a-1", consultations.toList()).copy(ownerName = proprietaire, breed = "Beagle", externalId = "250268")

/** Export de Rex, copie d'examen : deux consultations, dont la première a deux rations du même aliment. */
internal fun exportDeCas(): String = fichier(
    animalDeCas(
        "Mme Durand",
        ConsultationApi(
            uuid = "c-1", objective = "Surpoids", weightKg = 14.0,
            rations = listOf(rationDeCas("r-1", "c-1", 1), rationDeCas("r-2", "c-1", 2))
        ),
        ConsultationApi(uuid = "c-2", objective = "Contrôle")
    ).copy(exam = true, examStudentNumber = "EX1"),
    aliments = listOf(FoodApi(uuid = "f-1", name = "Croquettes test"))
)

/** Faux serveur : un cas (`k-1`), son lien, ses commentaires, et des boîtes de dépôt. */
internal class FauxServeurCas : AppelApi {
    private class Commentaire(val id: String, val saisie: JsonObject, var traite: Boolean = false)

    var contenu: String? = null
        private set
    var vivant = false
        private set
    var misesAJour = 0
        private set
    var retire = false
        private set

    /** Lien de la boîte où le cas a été déposé. */
    var depot: String? = null
        private set

    /** Noms des boîtes ; leur jeton est `BOITE-<rang>`. */
    val boites = mutableListOf<String>()
    private val commentaires = mutableListOf<Commentaire>()

    override suspend fun appelJson(methode: String, chemin: String, corps: String?): String {
        val recu = if (corps.isNullOrBlank()) JsonObject(emptyMap()) else lireJson(corps)
        val appel = "$methode $chemin"
        return when {
            appel == "GET /cases" ->
                """{"sent": [${if (contenu == null) "" else cas(mien = true)}], "received": []}"""
            appel == "POST /cases" -> {
                contenu = recu.requis("content")
                vivant = recu.texte("live") == "true"
                depot = recu.texte("dropbox")
                """{"case": ${cas(mien = true)}, "token": "$JETON"}"""
            }
            appel == "GET /cases/k-1" -> """{"case": ${cas(mien = false, avecContenu = true)}}"""
            chemin == "/cases/k-1/content" -> {
                if (!vivant) throw ApiException(409, "shared_case_frozen", "Ce cas est figé.")
                contenu = recu.requis("content")
                misesAJour++
                """{"case": ${cas(mien = true)}}"""
            }
            chemin == "/cases/k-1/revoke" -> "".also { retire = true }
            chemin == "/cases/open" -> {
                if (retire || JETON !in corps.orEmpty()) {
                    throw ApiException(404, "shared_case_not_found", "Ce lien n'est pas valable.")
                }
                """{"case": ${cas(mien = false)}}"""
            }
            chemin.startsWith("/cases/k-1/comments") -> repondreCommentaire(appel, recu)
            chemin.startsWith("/case-dropboxes") -> repondreBoite(appel, recu, corps.orEmpty())
            else -> routeInconnue()
        }
    }

    private fun repondreCommentaire(appel: String, recu: JsonObject): String = when {
        appel == "GET /cases/k-1/comments" ->
            listeJson("comments", commentaires.map(::commentaire))
        appel == "POST /cases/k-1/comments" -> {
            commentaires += Commentaire("m-${commentaires.size + 1}", recu)
            commentaire(commentaires.last())
        }
        appel.endsWith("/resolve") -> {
            val vise = commentaires.single { "/${it.id}/" in appel }
            vise.traite = recu.texte("resolved") == "true"
            commentaire(vise)
        }
        appel.startsWith("DELETE") -> "".also { commentaires.removeAll { appel.endsWith(it.id) } }
        else -> routeInconnue()
    }

    private fun repondreBoite(appel: String, recu: JsonObject, corps: String): String = when {
        appel == "GET /case-dropboxes" ->
            listeJson("dropboxes", boites.indices.map(::boite))
        appel == "POST /case-dropboxes" -> {
            boites += recu.requis("title")
            """{"dropbox": ${boite(boites.lastIndex)}}"""
        }
        appel == "POST /case-dropboxes/check" -> {
            val boite = boites.withIndex().firstOrNull { "BOITE-${it.index}" in corps }
                ?: throw ApiException(404, "dropbox_not_found", "Ce lien de dépôt n'est pas valable.")
            """{"title": "${boite.value}", "owner": {"userId": "u-9", "displayName": "Pr Martin"}}"""
        }
        appel.startsWith("DELETE") -> "".also { boites.clear() }
        else -> routeInconnue()
    }

    private fun cas(mien: Boolean, avecContenu: Boolean = false) = buildJsonObject {
        put("id", "k-1")
        put("title", "Rex")
        put("mine", mien)
        put("open", !retire)
        put("revoked", retire)
        put("comments", commentaires.size)
        put("live", vivant)
        if (mien) put("animalId", "a-1")
        if (misesAJour > 0) put("updatedAt", "2026-12-14T10:00:00Z")
        if (avecContenu) put("content", contenu)
    }.toString()

    private fun boite(rang: Int) =
        """{"id": "b-$rang", "title": "${boites[rang]}", "token": "BOITE-$rang", "cases": 0}"""

    private fun commentaire(c: Commentaire) = buildJsonObject {
        put("id", c.id)
        put("resolved", c.traite)
        put("mine", true)
        for (cle in listOf("anchorType", "anchorId", "kind", "body", "parentId")) c.saisie[cle]?.let { put(cle, it) }
    }.toString()

    private companion object {
        const val JETON = "JETON"
    }
}
