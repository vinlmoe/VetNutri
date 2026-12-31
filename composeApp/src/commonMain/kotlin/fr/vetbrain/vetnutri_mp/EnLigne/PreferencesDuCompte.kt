package fr.vetbrain.vetnutri_mp.EnLigne

import fr.vetbrain.vetnutri_mp.Repository.StockagePreferences
import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Sync.corpsJson
import fr.vetbrain.vetnutri_mp.Sync.decoderReponse
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Préférences de la version web, gardées sur le serveur avec le compte (`/account/preferences`). */
internal class PreferencesDuCompte(private val api: AppelApi) : StockagePreferences {

    /** Préférences illisibles, renvoyées avec les suivantes sous [CLE_ILLISIBLES]. */
    private var illisibles: Set<JsonElement> = emptySet()

    override suspend fun lire(): String? {
        val lues = decoderReponse(api.appelJson("GET", CHEMIN)) {
            decodeFromString(PreferencesCompte.serializer(), it).preferences
        }
        illisibles = (lues?.get(CLE_ILLISIBLES) as? JsonArray).orEmpty().toSet()
        return lues?.let { JsonObject(it - CLE_ILLISIBLES).toString() }
    }

    override suspend fun ecrire(texte: String) {
        val gardees = if (illisibles.isEmpty()) emptyMap() else mapOf(CLE_ILLISIBLES to JsonArray(illisibles.toList()))
        val envoyees = JsonObject(Json.parseToJsonElement(texte).jsonObject + gardees)
        api.appelJson("PUT", CHEMIN, corpsJson(PreferencesCompte(envoyees)))
    }

    override suspend fun mettreDeCote(texte: String) {
        illisibles += Json.parseToJsonElement(texte)
    }

    @Serializable
    private data class PreferencesCompte(val preferences: JsonObject? = null)

    private companion object {
        const val CHEMIN = "/account/preferences"
        const val CLE_ILLISIBLES = "illisibles"
    }
}
