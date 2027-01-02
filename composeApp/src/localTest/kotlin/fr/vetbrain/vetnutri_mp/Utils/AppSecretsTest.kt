package fr.vetbrain.vetnutri_mp.Utils

import kotlin.test.Test
import kotlin.test.assertFalse

/** Clés jsonbin fournies à la compilation, sans lesquelles aucune copie d'examen ne s'envoie ni ne se relit. */
class AppSecretsTest {

    private fun verifier(cle: String?, variable: String, propriete: String) = assertFalse(
        cle.isNullOrBlank(),
        "$variable absente ou vide : ajouter « $propriete=… » dans local.properties, ou définir la variable " +
            "d'environnement $variable."
    )

    @Test
    fun jsonbinCreateKey_isConfigured() =
        verifier(AppSecrets.jsonbinCreateKey, "JSONBIN_CREATE_KEY", "jsonbin.create.key")

    @Test
    fun jsonbinReadKey_isConfigured() = verifier(AppSecrets.jsonbinReadKey, "JSONBIN_READ_KEY", "jsonbin.read.key")
}
