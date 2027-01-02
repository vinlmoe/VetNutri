package fr.vetbrain.vetnutri_mp.Export

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.FileUtils
import java.io.File
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Color
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface

actual fun encoderJpeg(image: ImageBitmap, qualite: Int): ByteArray {
    val source = image.asSkiaBitmap()
    val surface = Surface.makeRasterN32Premul(source.width, source.height)
    surface.canvas.clear(Color.WHITE)
    surface.canvas.drawImage(Image.makeFromBitmap(source), 0f, 0f)
    return surface.makeImageSnapshot().encodeToData(EncodedImageFormat.JPEG, qualite)?.bytes
            ?: error("Encodage JPEG impossible")
}

actual suspend fun exporterZip(contenu: ByteArray, nomFichier: String): Boolean =
    enregistrerOctets(contenu, nomFichier, "zip", "ZIP (*.zip)")

actual suspend fun exporterPdf(contenu: ByteArray, nomFichier: String): Boolean =
    enregistrerOctets(contenu, nomFichier, "pdf", "PDF (*.pdf)")

private suspend fun enregistrerOctets(
    contenu: ByteArray, nomFichier: String, extension: String, type: String
): Boolean {
    // Tests automatisés (pilote de captures) : enregistrement sans dialogue
    val dossier = System.getenv("VETNUTRI_TEST_EXPORT_DIR")?.takeIf { it.isNotBlank() }
        ?: return FileUtils.enregistrer(translate("fichier.enregistrer"), nomFichier, extension, type) {
            it.writeBytes(contenu)
        }
    withContext(AppDispatchers.IO) {
        File(dossier).mkdirs()
        File(dossier, nomFichier).writeBytes(contenu)
    }
    return true
}

actual suspend fun exporterTexte(contenu: String, nomFichier: String): Boolean =
    FileUtils.enregistrer(translate("fichier.enregistrer"), nomFichier, "txt", translate("fichier.typeTexte")) {
        it.writeText(contenu)
    }
