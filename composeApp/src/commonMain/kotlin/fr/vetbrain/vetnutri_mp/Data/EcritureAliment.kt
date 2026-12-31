package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.ContEnum

/** Quantité comptée en [nombre] d'unités du conditionnement (sachets, cuillères…) de [masse] g chacune. */
data class QuantiteEnUnites(val unite: ContEnum, val nombre: Double, val masse: Double)

/** Null si l'aliment n'a pas de conditionnement ou si la masse d'une unité est inconnue. */
fun AlimentRation.quantiteEnUnites(): QuantiteEnUnites? {
    val unite = aliment?.cont?.takeIf { it != ContEnum.NO } ?: return null
    val masse = aliment?.quantInt?.takeIf { it > 0 } ?: return null
    return QuantiteEnUnites(unite, quantite / masse, masse)
}

private val valeursAbsentes = setOf("null", "none", "na")

/** « Marque, gamme, nom » sans les guillemets ni les « null » d'un fichier importé ; null si rien n'est renseigné. */
fun AlimentEv.nomComplet(): String? = listOfNotNull(brand, gamme, nom)
    .map { texte -> texte.trim { it.isWhitespace() || it in "\"'`" }.replace('\u00A0', ' ') }
    .filter { it.isNotEmpty() && it.lowercase().filter(Char::isLetterOrDigit) !in valeursAbsentes }
    .joinToString(", ")
    .ifEmpty { null }
