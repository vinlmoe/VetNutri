package fr.vetbrain.vetnutri_mp.View

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.EquationsMemorisees
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.origineEnergie
import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import kotlinx.coroutines.withContext

private const val JOURNAL = "AnalyseGraphiqueAliments"

/**
 * Aliment, ration ou somme de rations sur les graphiques des aliments. [densiteEnergetique] : kcal pour 100 g, de
 * matière sèche si c'est la base choisie, comme les valeurs « Per1000Kcal » (g), alors pour 100 g de matière sèche.
 * [energyAsFed] : kcal pour 100 g tel quel. [rationActual] : null pour un aliment, sinon le statut de la ration.
 */
data class AlimentAnalyseData(
    val aliment: AlimentEv,
    val numero: Int,
    val densiteEnergetique: Double,
    val pourcentageProteines: Double,
    val pourcentageLipides: Double,
    val phosphorePer1000Kcal: Double = 0.0,
    val proteinePer1000Kcal: Double = 0.0,
    val calciumPer1000Kcal: Double = 0.0,
    val lipidePer1000Kcal: Double = 0.0,
    val rationActual: Boolean? = null,
    val isRationSum: Boolean = false,
    val energyAsFed: Double? = null
)

/** Base des valeurs des graphiques des aliments : « /1000 kcal » ou « /100 g MS ». */
internal fun baseAliments(useDryMatterPer100g: Boolean): String =
    translate(if (useDryMatterPer100g) "chart.togglePer100gDm" else "chart.togglePer1000Kcal")

/**
 * [teneur] pour 100 g d'aliment ramenée à 1000 kcal, ou à 100 g de matière sèche si [enMatiereSeche] ; [seche] et
 * [energie] : matière sèche (g) et énergie (kcal) de 100 g. Null sans énergie ; un aliment sans matière sèche garde sa
 * teneur.
 */
internal fun rameneeALaBase(teneur: Double, seche: Double, energie: Double, enMatiereSeche: Boolean): Double? = when {
    enMatiereSeche -> if (seche > 0) teneur * 100.0 / seche else teneur
    energie > 0 -> teneur * 1000.0 / energie
    else -> null
}

/** Aliments mesurés, du plus au moins dense en énergie et numérotés ; un aliment illisible est journalisé et omis. */
internal suspend fun analyserAliments(
    aliments: List<AlimentEv>,
    referenceEv: ReferenceEv?,
    equations: EquationSource,
    useDryMatterPer100g: Boolean
): List<AlimentAnalyseData> {
    // Équations lues une fois pour toute la liste
    val memorisees = EquationsMemorisees(equations)
    return withContext(AppDispatchers.Default) {
        aliments
            .mapNotNull { aliment ->
                lireOuNull(JOURNAL, "Aliment ${aliment.uuid} absent des graphiques") {
                    analyserAliment(aliment, referenceEv, memorisees, useDryMatterPer100g)
                }
            }
            .sortedByDescending { it.densiteEnergetique }
            .mapIndexed { rang, donnees -> donnees.copy(numero = rang + 1) }
    }
}

private suspend fun analyserAliment(
    aliment: AlimentEv,
    reference: ReferenceEv?,
    equations: EquationSource?,
    enMatiereSeche: Boolean
): AlimentAnalyseData {
    val portion = AlimentRation(aliment = aliment, quantite = 100.0)
    suspend fun teneur(nutriment: Nutrient) =
        portion.getNutrientWithComplementary(nutriment, equations, reference) ?: 0.0

    val proteines = teneur(NutrientMain.PROTEINE)
    val lipides = teneur(NutrientMain.LIPIDE)
    val origine = listOf(portion).origineEnergie(reference, equations)
    // Sans référentiel ni valeur sur la fiche, les macronutriments l'estiment ; un référentiel sans équation laisse 0
    val energie = if (reference != null) portion.energiePour100g(reference, equations) ?: 0.0
    else aliment.energieDeLaFiche(espece = null) ?: origine.total
    val seche = 100.0 - teneur(NutrientMain.HUMIDITE)
    fun valeur(teneur: Double) = rameneeALaBase(teneur, seche, energie, enMatiereSeche) ?: 0.0
    return AlimentAnalyseData(
        aliment = aliment,
        numero = 0,
        densiteEnergetique = if (enMatiereSeche) valeur(energie) else energie,
        // Parts de la somme des macronutriments et non de l'énergie du référentiel, qui compte aussi les fibres et
        // déplacerait les aliments par rapport aux rations
        pourcentageProteines = origine.pourcentageProteines,
        pourcentageLipides = origine.pourcentageLipides,
        phosphorePer1000Kcal = valeur(teneur(NutrientMacro.PHOS)),
        proteinePer1000Kcal = valeur(proteines),
        calciumPer1000Kcal = valeur(teneur(NutrientMacro.CAL)),
        lipidePer1000Kcal = valeur(lipides),
        energyAsFed = energie
    )
}

/** Valeur du nutriment [key] ([NUTRIMENT_OPTIONS]) dans la base choisie ; 0 sans nutriment ou sans donnée. */
internal suspend fun AlimentAnalyseData.getNutrimentValue(
    key: String,
    referenceEv: ReferenceEv?,
    equations: EquationSource?,
    useDryMatterPer100g: Boolean = false
): Double {
    val nutriment = nutrimentDeCle(key) ?: return 0.0
    return valeurNutriment(nutriment, referenceEv, equations, useDryMatterPer100g) ?: 0.0
}

/** Valeur de [nutrient] pour 1000 kcal, ou pour 100 g de matière sèche ; null si elle n'est pas connue. */
internal suspend fun AlimentAnalyseData.valeurNutriment(
    nutrient: Nutrient,
    referenceEv: ReferenceEv?,
    equations: EquationSource?,
    useDryMatterPer100g: Boolean
): Double? {
    val portion = AlimentRation(aliment = aliment, quantite = 100.0)
    // Une ration porte déjà ses sommes ; un aliment se complète par les équations du référentiel
    suspend fun teneur(nutriment: Nutrient): Double? =
        if (rationActual != null) aliment.getNutrient(nutriment)
        else portion.teneurCompletee(nutriment, equations, referenceEv)

    val seche = if (useDryMatterPer100g) 100.0 - (teneur(NutrientMain.HUMIDITE) ?: 0.0) else 0.0
    return teneur(nutrient)?.let {
        rameneeALaBase(it, seche, energyAsFed ?: densiteEnergetique, useDryMatterPer100g)
    }
}

/**
 * Teneur pour 100 g d'aliment, équations complémentaires comprises ; null si elle est inconnue. La base garde un acide
 * aminé en g pour 100 g de protéines.
 */
internal suspend fun AlimentRation.teneurCompletee(
    nutriment: Nutrient,
    equations: EquationSource?,
    reference: ReferenceEv?
): Double? {
    val teneur = getNutrientWithComplementary(nutriment, equations, reference)
    if (nutriment !is AAEnum || teneur == null) return teneur
    return getNutrientWithComplementary(NutrientMain.PROTEINE, equations, reference)?.let { teneur * it / 100.0 }
}
