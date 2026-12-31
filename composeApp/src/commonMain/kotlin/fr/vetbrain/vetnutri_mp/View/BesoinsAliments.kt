package fr.vetbrain.vetnutri_mp.View

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.EquationsMemorisees
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.besoinDuSeuil
import fr.vetbrain.vetnutri_mp.Data.matiereSechePour100g
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Data.teneurPour100g
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Export.TableauExporte
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.uniteLisible
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import kotlinx.coroutines.withContext

/** Besoin énergétique d'entretien (kcal/j) et poids (kg) auxquels se rapportent les seuils du référentiel. */
internal data class EntretienAnimal(
    val besoinEnergetique: Double?,
    val poids: Double?,
    val poidsMetabolique: Double?
)

/**
 * Apport d'un nutriment par chaque aliment (identifiant), rapporté au besoin du référentiel quand l'aliment couvre à
 * lui seul le besoin d'entretien. [optimum] : besoin pris à l'optimum minimum, sinon au minimum. [besoin] : le texte
 * de ce besoin, vide s'il ne se calcule pas ; les documents en relisent le nombre et l'unité.
 */
internal class ApportsAuBesoin(
    val nutriment: Nutrient,
    val optimum: Boolean,
    val besoin: String,
    val rapports: Map<String, Double>
) {
    /** Nom écrit du seuil retenu, le même dans toutes les langues. */
    val niveau: String get() = if (optimum) "OPTIMIN" else "MIN"
}

/** Besoin ([valeur]) pour 1000 kcal du besoin d'entretien, ou par kg de matière sèche si [parKgSec]. */
private class BesoinRamene(val valeur: Double, val parKgSec: Boolean) {
    fun texte(nutriment: Nutrient): String {
        val unite = uniteLisible(nutriment.unite) + if (parKgSec) translate("affichageUnite.kgMatiereSeche") else ""
        return "${GraphFormattingUtils.formatDecimal(valeur, 2)} $unite"
    }
}

private fun ReferenceEv.besoinRamene(
    nutriment: Nutrient,
    niveau: Reflevel,
    besoinEnergetique: Double,
    poids: Double?,
    poidsMetabolique: Double?
): BesoinRamene? {
    val seuil = obtenirNutrimentRef(nutriment, niveau)?.takeIf { it.quantite >= 0 } ?: return null
    if (seuil.uniteReq == UnitReqEnum.PERKGDM) return BesoinRamene(seuil.quantite, parKgSec = true)
    return besoinDuSeuil(nutriment, niveau, besoinEnergetique, poids, poidsMetabolique, matiereSecheKg = null)
        ?.let { BesoinRamene(it * 1000.0 / besoinEnergetique, parKgSec = false) }
}

/**
 * Couverture des besoins par chaque aliment, pour les nutriments du référentiel dont au moins un aliment donne la
 * teneur : besoin pris à l'optimum minimum s'il existe, sauf [utiliserSeulementMin], sinon au minimum.
 */
internal suspend fun apportsAuxBesoins(
    alimentsAnalyses: List<AlimentAnalyseData>,
    referenceEv: ReferenceEv?,
    equations: EquationSource,
    besoinEnergetiqueEntretien: Double?,
    poidsAnimal: Double?,
    poidsMetabolique: Double?,
    utiliserSeulementMin: Boolean
): List<ApportsAuBesoin> {
    if (referenceEv == null || besoinEnergetiqueEntretien == null || besoinEnergetiqueEntretien <= 0) {
        return emptyList()
    }
    val niveaux = if (utiliserSeulementMin) listOf(Reflevel.MIN) else listOf(Reflevel.OPTIMIN, Reflevel.MIN)
    val memorisees = EquationsMemorisees(equations)
    return withContext(AppDispatchers.Default) {
        NUTRIMENTS_DES_FICHES.mapNotNull { nutriment ->
            val niveau = niveaux.firstOrNull { referenceEv.contientNutriment(nutriment, it) }
                ?: return@mapNotNull null
            val besoin = referenceEv.besoinRamene(
                nutriment, niveau, besoinEnergetiqueEntretien, poidsAnimal, poidsMetabolique
            )
            val rapports = alimentsAnalyses.associate {
                // Teneurs pour 100 g d'aliment tel quel : son énergie aussi, même quand la base est la matière sèche
                it.aliment.uuid to rapportAuBesoin(
                    it.aliment, nutriment, besoin, referenceEv, memorisees, it.energyAsFed ?: it.densiteEnergetique
                )
            }
            if (rapports.values.none { it > 0 }) null
            else ApportsAuBesoin(
                nutriment, niveau == Reflevel.OPTIMIN, besoin?.texte(nutriment).orEmpty(), rapports
            )
        }
    }
}

/**
 * Teneur de l'aliment pour 1000 kcal ([densiteEnergetique] : kcal pour 100 g) rapportée au besoin pour 1000 kcal du
 * besoin d'entretien ; pour un seuil par kg de matière sèche, teneur de sa matière sèche rapportée au seuil. 0 si l'un
 * des deux est inconnu.
 */
internal suspend fun calculerRatioHeatMap(
    aliment: AlimentEv,
    nutriment: Nutrient,
    niveau: Reflevel,
    referenceEv: ReferenceEv,
    equations: EquationSource?,
    besoinEnergetiqueEntretien: Double,
    poidsAnimal: Double?,
    poidsMetabolique: Double?,
    densiteEnergetique: Double
): Double = rapportAuBesoin(
    aliment,
    nutriment,
    referenceEv.besoinRamene(nutriment, niveau, besoinEnergetiqueEntretien, poidsAnimal, poidsMetabolique),
    referenceEv,
    equations,
    densiteEnergetique
)

private suspend fun rapportAuBesoin(
    aliment: AlimentEv,
    nutriment: Nutrient,
    besoin: BesoinRamene?,
    reference: ReferenceEv,
    equations: EquationSource?,
    densiteEnergetique: Double
): Double {
    if (besoin == null || besoin.valeur <= 0) return 0.0
    val base = (if (besoin.parKgSec) matiereSechePour100g(aliment) else densiteEnergetique) ?: 0.0
    if (base <= 0) return 0.0
    val portion = AlimentRation(aliment = aliment, quantite = 100.0)
    val teneur = teneurPour100g(
        aliment, nutriment, portion.getNutrientWithComplementary(nutriment, equations, reference)
    )
    return teneur * 1000.0 / base / besoin.valeur
}

/**
 * Tableau exporté de la couverture des besoins : un nutriment par ligne (niveau et besoin pour 1000 kcal), un aliment
 * par colonne sous son repère, et le rapport apport / besoin × [coefficient] écrit par [nombre], « - » s'il est
 * inconnu. Null s'il n'y a rien à montrer.
 */
internal suspend fun tableauHeatMap(
    aliments: List<AlimentAnalyseData>,
    reference: ReferenceEv?,
    equations: EquationSource,
    entretien: EntretienAnimal,
    auMinimum: Boolean,
    coefficient: Double,
    nombre: (Double) -> String
): TableauExporte? {
    val apports = apportsAuxBesoins(
        aliments,
        reference,
        equations,
        entretien.besoinEnergetique,
        entretien.poids,
        entretien.poidsMetabolique,
        auMinimum
    ).ifEmpty { return null }
    return TableauExporte(
        titre = translate("graphAliments.export.heatmapTitle"),
        note = translate("graphAliments.export.heatmapNote", nombre(coefficient)),
        entetes = listOf(translate("graphAliments.export.nutrient")) + aliments.map { it.graphLabel },
        lignes = apports.map { apport ->
            val seuil = listOf(apport.niveau, apport.besoin).filter { it.isNotEmpty() }.joinToString(", ")
            listOf("${nomTraduitNutriment(apport.nutriment)} ($seuil)") + aliments.map {
                val rapport = apport.rapports[it.aliment.uuid] ?: 0.0
                if (rapport > 0) nombre(rapport * coefficient) else "-"
            }
        }
    )
}
