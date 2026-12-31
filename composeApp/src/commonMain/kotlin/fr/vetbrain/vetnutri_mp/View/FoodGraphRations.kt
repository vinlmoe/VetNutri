package fr.vetbrain.vetnutri_mp.View

import androidx.compose.ui.graphics.Color
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.EquationsMemorisees
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.origineEnergie
import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMin
import fr.vetbrain.vetnutri_mp.Enumer.NutrientOther
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.CouleurSelection
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.RationPlacee
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.estSommeGraphique
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.prepareGraphConsultations
import kotlinx.coroutines.withContext

/** Humidité (%) à partir de laquelle un aliment prend la couleur des aliments humides. */
private const val HUMIDITE_DES_HUMIDES = 20.0

/** Nutriments saisis sur une fiche d'aliment, par catégorie, dans l'ordre des tableaux d'aliments. */
internal val NUTRIMENTS_DES_FICHES: List<Nutrient> = NutrientMain.entries + NutrientMacro.entries +
    NutrientMin.entries + NutrientVitam.entries + NutrientLipid.entries + AAEnum.entries + NutrientOther.entries

/** Repère sur les graphiques : numéro de l'aliment, « R1 » pour une ration, « Σ » pour une somme. */
internal val AlimentAnalyseData.graphLabel: String
    get() = if (isRationSum) "Σ" else if (rationActual != null) "R$numero" else numero.toString()

/** Nom sans le « Σ » des sommes, que leur repère porte déjà. */
internal val AlimentAnalyseData.nomSansRepere: String
    get() = aliment.nom.orEmpty().let { if (isRationSum) it.removePrefix("Σ").trim() else it }

/** Couleur du statut d'une ration, null pour un aliment. */
internal val AlimentAnalyseData.rationColor: Color?
    get() = rationActual?.let { if (it) VetNutriColors.RationActuelle else VetNutriColors.Primary }

/** Couleur du point ou de la barre : statut de la ration ; pour un aliment, choisi, puis sec ou humide. */
internal fun AlimentAnalyseData.couleur(selection: String?): Color = rationColor ?: when {
    aliment.uuid == selection -> CouleurSelection
    (aliment.getNutrient(NutrientMain.HUMIDITE) ?: 0.0) < HUMIDITE_DES_HUMIDES -> VetNutriColors.FoodAnalysisDry
    else -> VetNutriColors.FoodAnalysisWet
}

/** Rations parmi les [aliments], à leurs [places] sur un nuage : une seule consultation, celle de l'écran. */
internal fun rationsPlacees(
    aliments: List<AlimentAnalyseData>,
    places: List<Pair<Float, Float>>
): List<RationPlacee> = aliments.zip(places).mapNotNull { (donnees, place) ->
    donnees.rationActual?.let { RationPlacee(place.first, place.second, "", it, donnees.isRationSum) }
}

/**
 * Ration placée parmi les aliments comme un aliment de même composition, jamais ajouté au catalogue ; null si son
 * énergie, ou sa matière sèche quand elle sert de base, n'est pas calculable.
 */
internal suspend fun rationFoodGraphData(
    ration: Ration,
    number: Int,
    isSum: Boolean,
    reference: ReferenceEv?,
    equations: EquationSource?,
    dryMatter: Boolean
): AlimentAnalyseData? {
    val lignes = ration.alimentMutableList
        .filter { it.aliment != null && it.quantite.isFinite() && it.quantite > 0 }
    val masse = lignes.sumOf { it.quantite }
    if (masse <= 0 || !masse.isFinite()) return null
    val energie = lignes.sumOf { it.getEnergie(reference, equations) } * 100.0 / masse
    if (!energie.isFinite() || energie <= 0) return null

    val melange = AlimentEv(uuid = "graph-ration-${ration.uuid}", nom = ration.name)
    NUTRIMENTS_DES_FICHES.forEach { nutriment ->
        melange.setNutrient(
            nutriment,
            lignes.sumOf { (it.teneurCompletee(nutriment, equations, reference) ?: 0.0) * it.quantite / masse }
        )
    }
    melange.setNutrient(NutrientMain.ENERGIE, energie)
    fun teneur(nutriment: Nutrient) = melange.getNutrient(nutriment) ?: 0.0
    val seche = 100.0 - teneur(NutrientMain.HUMIDITE)
    if (dryMatter && seche <= 0) return null
    fun valeur(teneur: Double) = rameneeALaBase(teneur, seche, energie, dryMatter) ?: 0.0

    val origine = lignes.origineEnergie(reference, equations)
    return AlimentAnalyseData(
        aliment = melange,
        numero = number,
        densiteEnergetique = if (dryMatter) valeur(energie) else energie,
        pourcentageProteines = origine.pourcentageProteines,
        pourcentageLipides = origine.pourcentageLipides,
        phosphorePer1000Kcal = valeur(teneur(NutrientMacro.PHOS)),
        proteinePer1000Kcal = valeur(teneur(NutrientMain.PROTEINE)),
        calciumPer1000Kcal = valeur(teneur(NutrientMacro.CAL)),
        lipidePer1000Kcal = valeur(teneur(NutrientMain.LIPIDE)),
        rationActual = ration.actual,
        isRationSum = isSum,
        energyAsFed = energie
    )
}

/** Rations de la consultation, puis somme des actuelles et somme des proposées, à placer parmi les aliments. */
internal suspend fun rationsParmiLesAliments(
    consultation: ConsultationEv,
    reference: ReferenceEv?,
    equations: EquationSource,
    dryMatter: Boolean
): List<AlimentAnalyseData> {
    val memorisees = EquationsMemorisees(equations)
    val rations = prepareGraphConsultations(emptyList(), consultation, currentOnly = true, includeSums = true)
        .single().rations
    return withContext(AppDispatchers.Default) {
        var numero = 0
        rations.mapNotNull { ration ->
            val somme = estSommeGraphique(ration.uuid)
            if (!somme) numero++
            rationFoodGraphData(ration, numero, somme, reference, memorisees, dryMatter)
        }
    }
}
