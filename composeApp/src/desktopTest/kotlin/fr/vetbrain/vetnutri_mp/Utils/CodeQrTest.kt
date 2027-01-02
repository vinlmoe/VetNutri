package fr.vetbrain.vetnutri_mp.Utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import qrcode.QRCode
import qrcode.raw.ErrorCorrectionLevel
import qrcode.raw.MaskPattern

/** [CodeQr] comparé module par module à qrcode-kotlin (même version, niveau M, même masque). */
class CodeQrTest {
    private fun dessin(lignes: List<List<Boolean>>) =
        lignes.joinToString("\n") { l -> l.joinToString("") { if (it) "#" else "." } }

    /** Début de [source], complété pour faire exactement [longueur] octets UTF-8 (le « é » en compte deux). */
    private fun texteDe(longueur: Int, source: String): String {
        var texte = source.take(longueur)
        while (texte.encodeToByteArray().size > longueur) texte = texte.dropLast(1)
        return texte + "x".repeat(longueur - texte.encodeToByteArray().size)
    }

    @Test
    fun memeCodeQueLaBibliothequeDeReferencePourChaqueVersionEtMasque() {
        val source = "otpauth://totp/VetNutri:é@example.org?secret=JBSWY3DPEHPK3PXP&issuer=VetNutri".repeat(4)
        // Longueurs qui couvrent les versions 1 à 10 (dont les limites de capacité).
        val longueurs = listOf(1, 14, 15, 26, 42, 62, 84, 106, 122, 152, 180, 181, 213)
        val versions = mutableSetOf<Int>()
        for (longueur in longueurs) {
            val texte = texteDe(longueur, source)
            assertEquals(longueur, texte.encodeToByteArray().size)
            for (masque in 0..7) {
                val matrice = assertNotNull(CodeQr.matrice(texte, masque), "longueur $longueur")
                val version = (matrice.size - 17) / 4
                versions += version
                val reference = QRCode.ofSquares()
                    .withErrorCorrectionLevel(ErrorCorrectionLevel.MEDIUM)
                    .withInformationDensity(version)
                    .withMaskPattern(MaskPattern.entries[masque])
                    .build(texte).rawData
                assertEquals(
                    dessin(reference.map { l -> l.map { it.dark } }), dessin(matrice.map { it.toList() }),
                    "longueur $longueur, version $version, masque $masque"
                )
            }
        }
        assertEquals((1..10).toSet(), versions)
    }

    @Test
    fun texteTropLongRefuse() {
        assertNotNull(CodeQr.matrice("a".repeat(CodeQr.OCTETS_MAX)))
        assertNull(CodeQr.matrice("a".repeat(CodeQr.OCTETS_MAX + 1)))
    }

    @Test
    fun masqueChoisiDonneUnCodeDeLaBonneTaille() {
        val adresse = "otpauth://totp/VetNutri:a@b.fr?secret=JBSWY3DPEHPK3PXP&issuer=VetNutri"
        val matrice = assertNotNull(CodeQr.matrice(adresse))
        assertEquals(matrice.size, matrice[0].size)
        assertEquals(0, (matrice.size - 17) % 4)
    }
}
