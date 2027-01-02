package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Utils.moduleComposeApp
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * `src/commonMain/resources` est la source unique des données initiales et des traductions : le projet Xcode y prend ses
 * fichiers, et les copies d'Android sont produites au build.
 */
class InitialDataSyncTest {

    /** Fichiers JSON cités par le projet Xcode : chacun est l'original, et il est joint aux deux applications. */
    @Test
    fun leProjetXcodePrendLesOriginaux() {
        val iosApp = File(moduleComposeApp.parentFile, "iosApp")
        val projet = File(iosApp, "iosApp.xcodeproj/project.pbxproj").readText()
        val cites = Regex("""lastKnownFileType = text\.json;.*? path = ([^;]+);""").findAll(projet)
            .map { File(iosApp, "iosApp/${it.groupValues[1]}").canonicalFile }.toSet()
        val originaux = listOf("fr", "en", "zh")
            .map { File(moduleComposeApp, "src/commonMain/resources/strings_$it.json") } + DonneesInitiales.fichier

        assertEquals(originaux.map { it.canonicalFile }.toSet(), cites)
        originaux.forEach {
            assertTrue(it.isFile, "Source absente : $it")
            assertFalse(File(iosApp, "iosApp/${it.name}").exists(), "Copie iOS manuelle : ${it.name}")
            assertEquals(2, Regex("isa = PBXBuildFile; .*/\\* ${Regex.escape(it.name)} ").findAll(projet).count(), it.name)
        }
    }

    @Test
    fun aucuneCopieManuelleCoteAndroid() = assertFalse(
        File(moduleComposeApp, "src/androidMain/assets/data/${DonneesInitiales.fichier.name}").exists(),
        "Copie Android manuelle détectée : elle est générée au build (syncInitialDataAndroidAssets)"
    )

    @Test
    fun aucuneTraductionManuelleCoteAndroid() {
        val copies = File(moduleComposeApp, "src/androidMain/assets").listFiles { f -> f.name.startsWith("strings_") }
        assertTrue(
            copies.isNullOrEmpty(),
            "Traductions Android manuelles détectées : elles sont générées au build (syncInitialDataAndroidAssets)"
        )
    }
}
