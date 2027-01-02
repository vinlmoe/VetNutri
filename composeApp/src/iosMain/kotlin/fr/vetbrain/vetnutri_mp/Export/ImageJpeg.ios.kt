package fr.vetbrain.vetnutri_mp.Export

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import fr.vetbrain.vetnutri_mp.exportJsonToFile
import fr.vetbrain.vetnutri_mp.partagerFichier
import okio.FileSystem
import okio.Path.Companion.toPath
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
        partagerFichier(nomFichier.ifBlank { "vetnutri_graphiques.zip" }) { chemin ->
            FileSystem.SYSTEM.write(chemin.toPath()) { write(contenu) }
        }

actual suspend fun exporterPdf(contenu: ByteArray, nomFichier: String): Boolean =
        partagerFichier(nomFichier.ifBlank { "vetnutri.pdf" }) { chemin ->
            FileSystem.SYSTEM.write(chemin.toPath()) { write(contenu) }
        }

actual suspend fun exporterTexte(contenu: String, nomFichier: String): Boolean = exportJsonToFile(contenu, nomFichier)
