package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Sync.texte
import java.io.File
import kotlin.test.assertNotNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue

/** Racine du dépôt, que Gradle lance les essais depuis elle ou depuis `composeApp`. */
val racineDepot: File by lazy {
    File(System.getProperty("user.dir")).absoluteFile.let { if (File(it, "settings.gradle.kts").isFile) it else it.parentFile }
}

/** Ignore l'essai en cours dans le dépôt public, où [dossier], lu par l'essai, n'est pas recopié. */
fun exigerLeDossier(dossier: String) =
    assumeTrue("$dossier/ absent de ce dépôt", File(racineDepot, dossier).isDirectory)

fun exigerLeServeur() = exigerLeDossier("server")

/** Attend que [condition] soit vraie, 20 s au plus ; [message] dit ce qui n'est pas arrivé. */
suspend fun attendre(message: String = "état jamais atteint", condition: suspend () -> Boolean) {
    withTimeoutOrNull(20_000) { while (!condition()) delay(10) } ?: throw AssertionError(message)
}

/** API répondant par [reponse] à chaque appel. */
fun apiDeTest(reponse: suspend (methode: String, chemin: String, corps: String?) -> String): AppelApi =
    object : AppelApi {
        override suspend fun appelJson(methode: String, chemin: String, corps: String?): String =
            reponse(methode, chemin, corps)
    }

/** Réponse d'un serveur antérieur à la route demandée. */
fun routeInconnue(): Nothing = throw ApiException(404, "not_found", "Route inconnue")

/** Objet JSON lu dans [texte], corps d'une requête ou contenu envoyé. */
internal fun lireJson(texte: String?): JsonObject = Json.parseToJsonElement(assertNotNull(texte)).jsonObject

internal fun JsonObject.requis(cle: String): String = texte(cle) ?: error("champ absent : $cle")

internal fun JsonObject.textes(cle: String): List<String> = getValue(cle).jsonArray.map { it.jsonPrimitive.content }

internal fun JsonObject.objets(cle: String): List<JsonObject> = this[cle]?.jsonArray.orEmpty().map { it.jsonObject }

/** [valeur] écrite en JSON : chaîne entre guillemets, ou `null`. */
internal fun enJson(valeur: String?): String = JsonPrimitive(valeur).toString()

/** Réponse JSON d'un seul champ [cle], liste d'[elements] déjà en JSON. */
internal fun listeJson(cle: String, elements: Collection<String>): String =
    """{"$cle": [${elements.joinToString()}]}"""
