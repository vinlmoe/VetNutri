package fr.vetbrain.vetnutri_mp.Utils

import kotlin.math.abs

/** Écriture des nombres et des exposants. */
object TextUtils {

    private const val PUISSANCE_PAR_DEFAUT = "0.75"

    private val EXPOSANTS = "0123456789.,-+".toList().zip("⁰¹²³⁴⁵⁶⁷⁸⁹··⁻⁺".toList()).toMap()

    private val PUISSANCE_BW = Regex("""BW\s*\^\s*([0-9]+\.?[0-9]*)""", RegexOption.IGNORE_CASE)

    /** Écrit les chiffres et les signes de [text] en exposants Unicode ; le reste ne change pas. */
    fun toSuperscript(text: String): String = text.map { EXPOSANTS[it] ?: it }.joinToString("")

    /** [value] avec exactement [decimales] décimales, un point et aucun séparateur de milliers. */
    fun formatDecimal(value: Double, decimales: Int = 2): String {
        if (!value.isFinite()) return value.toString()
        val echelle = moitieEnHaut(abs(value) * puissanceDe10(decimales)).toLong()
        return texteDecimal(if (value < 0) -echelle else echelle, decimales)
    }

    /**
     * Quantité affichée sans le bruit des nombres flottants (104.60000000000001 → « 104.6 ») ni
     * perte des petites valeurs (0.04 → « 0.04 ») : 1 décimale à partir de 10, 2 à partir de 1,
     * 4 en dessous, zéros finaux retirés.
     */
    fun formatQuantite(value: Double): String {
        val decimales = when {
            abs(value) >= 10.0 -> 1
            abs(value) >= 1.0 -> 2
            else -> 4
        }
        return nombreCourt(value, decimales)
    }

    /** Puissance écrite dans l'équation du poids métabolique (« BW ^ 0.67 » → « 0.67 »), « 0.75 » à défaut. */
    fun extrairePuissanceEquationBW(equationScript: String?): String =
        PUISSANCE_BW.find(equationScript.orEmpty())?.groupValues?.get(1) ?: PUISSANCE_PAR_DEFAUT

    /** Poids métabolique avec l'exposant de son équation : « 12.34 kg⁰·⁷⁵ ». */
    fun formatKgAvecPuissanceDynamique(value: Double, equationScript: String?, decimales: Int = 2): String =
        "${formatDecimal(value, decimales)} kg${toSuperscript(extrairePuissanceEquationBW(equationScript))}"
}

/** Retire les crochets et les guillemets d'une liste enregistrée en texte ; sans rien à retirer, ne copie pas. */
internal fun String.sansCrochets(): String = if (none { it in "[]\"" }) this else filterNot { it in "[]\"" }
