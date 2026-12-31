package fr.vetbrain.vetnutri_mp.Utils

/** Clés d'API lues à la compilation dans `local.properties` ou l'environnement (hors git) ; null : absente. */
object AppSecrets {
    val jsonbinCreateKey: String? = JSONBIN_CREATE_KEY_VALUE.ifBlank { null }
    val jsonbinReadKey: String? = JSONBIN_READ_KEY_VALUE.ifBlank { null }
}
