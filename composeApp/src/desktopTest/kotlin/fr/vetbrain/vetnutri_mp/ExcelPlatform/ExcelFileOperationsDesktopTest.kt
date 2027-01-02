package fr.vetbrain.vetnutri_mp.ExcelPlatform

import fr.vetbrain.vetnutri_mp.Utils.FileUtils
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import java.io.File
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext

/** Enregistrement d'un fichier sur ordinateur : nom proposé, échec annoncé, fenêtre ouverte sur le fil de Swing. */
class ExcelFileOperationsDesktopTest {

    @Test
    fun avecExtension_ajouteeSeulementSiElleManque() {
        val cas = mapOf(
            "references_export" to "references_export.csv", "references_export.csv" to "references_export.csv",
            // Une autre extension n'est pas remplacée
            "notes.xlsx" to "notes.xlsx.csv"
        )
        for ((nom, attendu) in cas) assertEquals(attendu, FileUtils.avecExtension(nom, "csv"), nom)
    }

    /** Une date écrite avec des « / » viserait un dossier inexistant : rien ne serait enregistré. */
    @Test
    fun nomPropose_sansCaractereInterdit() {
        assertEquals("12_Rex_23-12-2026.pdf", FileUtils.nomPropose("12_Rex_23/12/2026.pdf", "pdf"))
        assertEquals("vetnutri.json", FileUtils.nomPropose("", "json"))
    }

    @Test
    fun echecDEcriture_estDit() {
        UserErrors.dismiss()
        assertFalse(FileUtils.ecrire(File("/dossier-absent/x.pdf")) { it.writeText("x") })
        assertTrue(UserErrors.current.value.orEmpty().contains("x.pdf"))
        UserErrors.dismiss()
    }

    @Test
    fun runSwingDialog_calledFromSwingCoroutine_executesOnEdtWithoutDeadlock() = runBlocking {
        val result = withContext(Dispatchers.Swing) {
            runSwingDialog {
                assertTrue(SwingUtilities.isEventDispatchThread())
                "dialog-result"
            }
        }

        assertEquals("dialog-result", result)
    }
}
