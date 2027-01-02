package fr.vetbrain.vetnutri_mp.Localization

import fr.vetbrain.vetnutri_mp.Data.Labelable
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin

private val HORS_CLE = Regex("[^A-Za-z0-9]")

/**
 * Nom affiché d'une valeur d'énumération. Premier texte trouvé parmi `enum.{Classe}.{label}`, celui d'un nutriment
 * principal, `enum.{Classe}.{NOM}` et le label en minuscules (anciennes clés) ; sans texte, le label lui-même.
 */
fun Labelable.translateEnum(): String {
    // Même libellé que l'unité dont il est tiré
    if (this is TypeExpressionBesoin) return unitReqEnum.translateEnum()
    val classe = this::class.simpleName ?: "Enum"
    val cles = sequence {
        yield("enum.${classe.replace(HORS_CLE, "")}.${label.replace(HORS_CLE, "")}")
        (this@translateEnum as? NutrientMain)?.cleNutrition()?.let { yield(it) }
        (this@translateEnum as? Enum<*>)?.let { yield("enum.$classe.${it.name}") }
        yield(label.lowercase())
    }
    // Une clé sans texte revient telle quelle
    return cles.firstNotNullOfOrNull { cle -> LocalizationManager.translate(cle).takeIf { it != cle } } ?: label
}

/** Nom affiché de l'espèce, suivi de son état si elle est en test ou expérimentale : « Cheval (en test) ». */
fun Espece.nomAvecStatut(): String {
    val nom = translateEnum()
    return statut?.cleNom?.let { translate(it, nom) } ?: nom
}

/** Nutriments principaux nommés avec les textes de l'analyse plutôt que par leur énumération. */
private fun NutrientMain.cleNutrition(): String? = when (this) {
    NutrientMain.HUMIDITE -> "nutrition.moisture"
    NutrientMain.PROTEINE -> "nutrition.proteins"
    NutrientMain.LIPIDE -> "nutrition.lipids"
    NutrientMain.GLUCIDE -> "nutrition.carbohydrates"
    NutrientMain.CENDRE -> "nutrition.ash"
    NutrientMain.ENERGIE -> "nutrition.energy"
    NutrientMain.DM -> "nutrition.dryMatter"
    else -> null
}
