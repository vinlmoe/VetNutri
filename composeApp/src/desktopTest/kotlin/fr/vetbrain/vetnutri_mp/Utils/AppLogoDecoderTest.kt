package fr.vetbrain.vetnutri_mp.Utils

import androidx.compose.ui.graphics.toComposeImageBitmap
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotSame
import org.jetbrains.skia.Image as SkiaImage

/**
 * Décodage d'un PNG par Skia, tel que le logo sur iPhone et iPad (`AppLogo.ios.kt`) s'en sert : le code iOS lui-même
 * ne s'exécute pas ici.
 */
class AppLogoDecoderTest {

    /** Image d'un seul pixel gris. */
    private val png: ByteArray = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAAC0lEQVQI12NgAAIABQAABjE+ibYAAAAASUVORK5CYII="
    )

    private fun decoder(octets: ByteArray) = SkiaImage.makeFromEncoded(octets).toComposeImageBitmap()

    /** Une erreur, que le logo rattrape pour dessiner une pastille à la place. */
    @Test
    fun octetsIllisibles_refuses() {
        val illisibles = mapOf(
            "aucun octet" to ByteArray(0), "pas une image" to byteArrayOf(0, 1, 2, 3, 4),
            "signature seule" to png.copyOf(8)
        )
        for ((cas, octets) in illisibles) assertFails(cas) { decoder(octets) }
    }

    @Test
    fun imageValide_decodeeASaTaille() {
        val image = decoder(png)
        assertEquals(1 to 1, image.width to image.height)
        assertNotSame(image, decoder(png), "aucune image partagée entre deux lectures")
    }
}
