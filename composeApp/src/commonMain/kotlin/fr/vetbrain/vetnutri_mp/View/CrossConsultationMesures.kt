package fr.vetbrain.vetnutri_mp.View

import androidx.compose.ui.graphics.Color
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMin
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.uniteLisible
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.RationSummary

/** Couleurs des rations actuelles et proposées, dans la liste, les graphiques et les statistiques. */
internal val couleurActuelle = VetNutriColors.Primary
internal val couleurProposee = Color(0xFFE07B39)

internal val RationSummary.couleur: Color get() = if (actual) couleurActuelle else couleurProposee

internal val RationSummary.libelleStatut: String
    get() = translate(if (actual) "crossConsultation.actuelle" else "crossConsultation.proposee")

/** Nutriment ou rapport à comparer d'une ration à l'autre. */
internal class MetriqueCroisee(
    val cle: String,
    val libelle: String,
    val unite: String,
    /** Groupe affiché dans le sélecteur (macronutriments, minéraux…). */
    val groupe: String,
    /** Un rapport ne se rapporte ni à l'énergie ni au poids : l'expression des apports ne le change pas. */
    val estRapport: Boolean,
    private val valeurs: (RationSummary) -> Map<String, Double?>,
    private val label: String
) {
    /** Valeur dans la ration entière ; zéro si elle n'y est pas. */
    fun lire(ration: RationSummary): Float = (valeurs(ration)[label] ?: 0.0).toFloat().coerceAtLeast(0f)
}

internal fun cleNutriment(nutriment: Nutrient): String = "n:${nutriment.label}"

/** Nutriments puis rapports, dans l'ordre du sélecteur. */
internal fun metriquesCroisees(): List<MetriqueCroisee> {
    val nutriments = listOf(
        "principaux" to NutrientMain.entries,
        "macro" to NutrientMacro.entries,
        "oligo" to NutrientMin.entries,
        "vitamines" to NutrientVitam.entries,
        "lipides" to NutrientLipid.entries
    ).flatMap { (groupe, liste) ->
        val titre = translate("crossConsultation.groupe.$groupe")
        liste.map { n ->
            MetriqueCroisee(
                cleNutriment(n), nomTraduitNutriment(n), uniteLisible(n.unite), titre,
                estRapport = false, valeurs = { it.nutrientValues }, label = n.label
            )
        }
    }
    val titreRapports = translate("crossConsultation.groupe.rapports")
    return nutriments + NutrientAnalysis.entries.map { r ->
        MetriqueCroisee(
            "r:${r.label}", nomTraduitNutriment(r), r.unite.ifBlank { "ratio" }, titreRapports,
            estRapport = true, valeurs = { it.ratioValues }, label = r.label
        )
    }
}

/** À quoi se rapportent les apports comparés. */
internal enum class ApportExpression {
    ABSOLU,
    PER_MCAL_RATION,
    PER_100G_RATION,
    PER_MCAL_REF,
    PER_KG_ANIMAL,
    PER_KG_METAB;

    val libelle: String get() = translate("crossConsultation.expression.$name")
}

/** Ce par quoi l'apport est divisé ; null si cette ration ne l'a pas (besoin non calculé, poids absent). */
internal fun baseDExpression(item: RationSummary, expression: ApportExpression): Double? =
    when (expression) {
        ApportExpression.ABSOLU -> 1.0
        ApportExpression.PER_MCAL_RATION -> item.energyTotalKcal?.div(1000.0)
        ApportExpression.PER_100G_RATION -> item.quantity / 100.0
        ApportExpression.PER_MCAL_REF -> item.beeKcal?.div(1000.0)
        ApportExpression.PER_KG_ANIMAL -> item.animalWeightKg
        ApportExpression.PER_KG_METAB -> item.animalMetabolicWeightKg
    }?.takeIf { it > 0.0 }

/** Ration et sa valeur, telle qu'elle est tracée. */
internal data class RationMesuree(val ration: RationSummary, val valeur: Float)

/** Métrique et façon d'exprimer les apports. */
internal data class MesureCroisee(val metrique: MetriqueCroisee, val expression: ApportExpression) {
    private val suffixe: String
        get() = if (metrique.estRapport || expression == ApportExpression.ABSOLU) "" else " • ${expression.libelle}"

    val titre: String get() = "${metrique.libelle} (${metrique.unite})$suffixe"

    /** NaN quand l'apport ne s'exprime pas ainsi : ni tracé, ni compté pour zéro. */
    fun valeur(ration: RationSummary): Float {
        val brute = metrique.lire(ration)
        if (metrique.estRapport) return brute
        return baseDExpression(ration, expression)?.let { (brute / it).toFloat() } ?: Float.NaN
    }

    /** Rations où la mesure existe. */
    fun mesurer(rations: List<RationSummary>): List<RationMesuree> =
        rations.map { RationMesuree(it, valeur(it)) }.filter { it.valeur.isFinite() }

    /** Ration, valeur mesurée et ingrédients, un par ligne. */
    fun infobulle(mesuree: RationMesuree): String {
        val ration = mesuree.ration
        val unite = if (metrique.unite.isBlank()) "" else " ${metrique.unite}"
        return buildList {
            add(ration.name)
            add("${ration.animalName} • ${ration.consultationDate}")
            add("${metrique.libelle}${deuxPoints()} ${nombreCourt(mesuree.valeur.toDouble(), 1)}$unite$suffixe")
            if (ration.ingredients.isNotEmpty()) add(translate("crossConsultation.ingredients"))
            ration.ingredients.forEach {
                add("- ${it.name}${deuxPoints()} ${nombreCourt(it.quantity, 1)} g")
            }
            add(ration.libelleStatut)
        }.joinToString("\n")
    }
}
