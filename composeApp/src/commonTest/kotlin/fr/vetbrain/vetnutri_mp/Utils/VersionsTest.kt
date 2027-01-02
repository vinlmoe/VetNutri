package fr.vetbrain.vetnutri_mp.Utils

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [compareVersions] décide si les données intégrées (`vetnutri_export_init.json`) sont proposées en réimport au
 * démarrage, et si une nouvelle version de l'application est annoncée : trop stricte, elle les proposerait à chaque
 * lancement ; trop laxiste, jamais.
 */
class VersionsTest {

    @Test
    fun versionsComparees_nombreParNombre() {
        val cas = listOf(
            Triple("2.5.1", "2.5.1", 0),
            Triple("3.0.0", "2.9.9", 1),
            Triple("2.10.0", "2.9.0", 1), // l'inverse de l'ordre des textes
            Triple("1.0.0", "1.0.1", -1),
            Triple("1.2", "1.2.0", 0),
            Triple("1.x.0", "1.0.0", 0) // une partie illisible compte pour zéro
        )
        for ((a, b, attendu) in cas) assertEquals(attendu, compareVersions(a, b), "$a face à $b")
    }
}
