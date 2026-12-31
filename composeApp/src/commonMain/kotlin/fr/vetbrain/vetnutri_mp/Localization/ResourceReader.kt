package fr.vetbrain.vetnutri_mp.Localization

import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.jsonEchange
import fr.vetbrain.vetnutri_mp.Utils.decoderEnveloppe
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import okio.Source
import okio.buffer
import okio.use

/** Ouvre la ressource [name] ; lève une exception si elle n'est pas livrée avec l'application. */
internal expect fun ouvrirRessource(name: String): Source

/** Ressources livrées avec l'application : traductions et données initiales. */
class ResourceReader {
    fun readResource(name: String): String = ouvrirRessource(name).buffer().use { it.readUtf8() }

    /** Décode un export livré avec l'application (20 Mo), au fil de la lecture quand la plateforme le permet. */
    fun readApiEnvelopeOptimized(name: String): ApiEnvelope =
            ouvrirRessource(name).buffer().use { jsonEchange.decoderEnveloppe(it) }

    /** Version d'un export, cherchée dans son début seulement ; null si elle n'y est pas ou si le fichier manque. */
    fun readJsonVersion(name: String): String? = lireOuNull("ResourceReader", "Version illisible ($name)") {
        ouvrirRessource(name).buffer().use { source ->
            source.request(DEBUT_LU)
            VERSION.find(source.buffer.readUtf8())?.groupValues?.get(1)
        }
    }

    private companion object {
        /** Octets lus pour trouver la version, écrite en tête du fichier. */
        const val DEBUT_LU = 16_384L
        val VERSION = """"version"\s*:\s*"([^"]+)"""".toRegex()
    }
}
