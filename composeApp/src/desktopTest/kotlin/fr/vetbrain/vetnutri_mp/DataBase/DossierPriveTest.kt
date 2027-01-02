package fr.vetbrain.vetnutri_mp.DataBase

import fr.vetbrain.vetnutri_mp.Utils.DossierPersonnelDeTest
import java.io.File
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.Assume.assumeTrue

/** Base et sauvegardes : illisibles par les autres comptes du poste. */
class DossierPriveTest {
    @Test
    fun uneInstallationExistanteEstReserveeAuCompteAuLancement() {
        assumeTrue("droits POSIX", "posix" in FileSystems.getDefault().supportedFileAttributeViews())
        assumeTrue("base rangée dans le dossier personnel", System.getenv("VETNUTRI_TEST_DATABASE_DIR").isNullOrBlank())
        DossierPersonnelDeTest().use { maison ->
            val dossier = File(maison.dossier, ".vetnutri_mp")
            File(dossier, "data").mkdirs()
            File(dossier, "backups").mkdirs()
            Files.setPosixFilePermissions(dossier.toPath(), PosixFilePermissions.fromString("rwxr-xr-x"))

            getDatabasePath()

            assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(dossier.toPath())))
        }
    }
}
