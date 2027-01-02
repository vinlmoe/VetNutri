package fr.vetbrain.vetnutri_mp.Export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import fr.vetbrain.vetnutri_mp.SelecteursFichiers
import fr.vetbrain.vetnutri_mp.enregistrerDocument
import java.io.ByteArrayOutputStream

actual fun encoderJpeg(image: ImageBitmap, qualite: Int): ByteArray {
    // Une capture peut être un bitmap matériel : copie logicielle avant de dessiner dessus
    val source = image.asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
    val resultat = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    Canvas(resultat).apply {
        drawColor(Color.WHITE)
        drawBitmap(source, 0f, 0f, null)
    }
    return ByteArrayOutputStream().use { sortie ->
        resultat.compress(Bitmap.CompressFormat.JPEG, qualite, sortie)
        sortie.toByteArray()
    }
}

actual suspend fun exporterZip(contenu: ByteArray, nomFichier: String): Boolean =
        enregistrerDocument(nomFichier, { SelecteursFichiers.enregistrerZip(nomFichier) }) { it.write(contenu) }

actual suspend fun exporterPdf(contenu: ByteArray, nomFichier: String): Boolean =
        enregistrerDocument(nomFichier, { SelecteursFichiers.enregistrerPdf(nomFichier) }) { it.write(contenu) }

actual suspend fun exporterTexte(contenu: String, nomFichier: String): Boolean =
        enregistrerDocument(nomFichier, { SelecteursFichiers.enregistrerTexte(nomFichier) }) {
            it.write(contenu.encodeToByteArray())
        }
