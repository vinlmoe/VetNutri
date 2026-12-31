package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.PlanEvolutif
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.apportTotal
import fr.vetbrain.vetnutri_mp.Data.origineEnergie
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull

/** Ration à tracer et ses [valeurs]. */
internal data class RationCalculee<T>(val ration: RationGraphique, val valeurs: T)

/** Valeurs de chaque ration, dans l'ordre de l'écran ; celles que [calcul] ne sait pas mesurer sont omises. */
internal suspend fun <T : Any> mesurerRations(
    consultations: List<ConsultationEv>,
    calcul: suspend (Ration) -> T?
): List<RationCalculee<T>> = consultations.flatMapIndexed { rang, consultation ->
    consultation.rations.mapNotNull { ration ->
        lireOuNull("GraphiquesRations", "Ration ${ration.uuid} absente du graphique") { calcul(ration) }?.let {
            val graphique = RationGraphique(
                rationId = ration.uuid,
                consultationId = consultation.uuid,
                consultationDate = consultation.date,
                nom = ration.name.ifEmpty { translate("graph.rationFallbackName", ration.number.toString()) },
                numero = numeroRationGraphique(rang, consultation.rations, ration),
                actuelle = PlanEvolutif.estActuelle(consultation, ration)
            )
            RationCalculee(graphique, it)
        }
    }
}

private suspend fun Ration.energie(reference: ReferenceEv?, equations: EquationSource?): Double =
    alimentMutableList.filter { it.aliment != null }.sumOf { it.getEnergie(reference, equations) }

/** Apports de la ration en chaque [NutrimentRation], équations complémentaires comprises ; null sans énergie. */
internal suspend fun calculerNutrimentsRation(
    ration: Ration,
    reference: ReferenceEv?,
    equations: EquationSource?
): Map<NutrimentRation, Double>? {
    val energie = ration.energie(reference, equations)
    if (energie <= 0) return null
    return NutrimentRation.entries.associateWith {
        if (it == NutrimentRation.ENERGIE) energie
        else ration.alimentMutableList.apportTotal(it.nutriment, equations, reference)
    }
}

/** Origine de l'énergie de la ration, énergie et masses ; null si ses macronutriments n'apportent pas d'énergie. */
internal suspend fun calculerEnergieRation(
    ration: Ration,
    reference: ReferenceEv?,
    equations: EquationSource?
): RationEnergyData? {
    val origine = ration.alimentMutableList.origineEnergie(reference, equations)
    if (origine.total <= 0) return null
    val eau = ration.alimentMutableList.apportTotal(NutrientMain.HUMIDITE, equations, reference)
    val poids = ration.alimentMutableList.filter { it.aliment != null }.sumOf { it.quantite }
    return RationEnergyData(
        pourcentageProteines = origine.pourcentageProteines,
        pourcentageLipides = origine.pourcentageLipides,
        energie = ration.energie(reference, equations),
        poids = poids,
        matiereSeche = (poids - eau).coerceAtLeast(0.0)
    )
}
