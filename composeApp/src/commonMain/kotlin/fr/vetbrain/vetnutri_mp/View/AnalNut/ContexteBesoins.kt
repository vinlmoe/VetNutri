package fr.vetbrain.vetnutri_mp.View.AnalNut

import androidx.compose.runtime.Immutable
import fr.vetbrain.vetnutri_mp.Data.AlimentAdjustmentData
import fr.vetbrain.vetnutri_mp.Data.BulletGraphData
import fr.vetbrain.vetnutri_mp.Data.ConformiteResult
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.RationAdjustmentResult
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.ValeurNutritionnelle
import fr.vetbrain.vetnutri_mp.Data.adjustRationByConstraints
import fr.vetbrain.vetnutri_mp.Data.calculerAffichageNutriment
import fr.vetbrain.vetnutri_mp.Data.calculerAjustement
import fr.vetbrain.vetnutri_mp.Data.calculerBesoinAbsolu
import fr.vetbrain.vetnutri_mp.Data.calculerBulletGraphData
import fr.vetbrain.vetnutri_mp.Data.calculerConformite
import fr.vetbrain.vetnutri_mp.Data.convertirVersUnitePreferences
import fr.vetbrain.vetnutri_mp.Data.estNutrimentAnalysisRatio
import fr.vetbrain.vetnutri_mp.Data.matiereSecheKg
import fr.vetbrain.vetnutri_mp.Data.seuilRapport
import fr.vetbrain.vetnutri_mp.Data.toRationAdjustmentResult
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum

/**
 * Ce qui sert à juger et à exprimer l'apport d'une ration : l'animal, ses besoins d'énergie (standard, qui convertit
 * les seuils, et cible, à laquelle se compare l'énergie), les référentiels, et la matière sèche de la ration ([pour]).
 */
@Immutable
internal data class ContexteBesoins(
    val reference: ReferenceEv?,
    val poidsAnimal: Double?,
    val poidsMetabolique: Double?,
    val besoinStandard: Double?,
    val besoinCible: Double? = besoinStandard,
    val expression: TypeExpressionBesoin = TypeExpressionBesoin.DEFAULT,
    val maladies: List<ReferenceEv> = emptyList(),
    val matiereSecheKg: Double? = null
) {
    /** Le même contexte, avec la matière sèche de cette ration. */
    fun pour(ration: Ration): ContexteBesoins = copy(matiereSecheKg = ration.matiereSecheKg())

    /** Seuil que l'apport ne respecte pas ; null s'il les respecte tous. */
    fun conformite(valeur: ValeurNutritionnelle): ConformiteResult? = calculerConformite(
        valeur, reference, besoinStandard, poidsAnimal, poidsMetabolique, matiereSecheKg, maladies, besoinCible
    )

    /** Valeur et unité de l'apport, dans l'expression choisie. */
    fun affichage(valeur: ValeurNutritionnelle): Pair<String, String> = calculerAffichageNutriment(
        valeur, expression, poidsMetabolique, poidsAnimal, besoinStandard, matiereSecheKg, reference
    )

    /** Repère à tracer, le même que dans les documents ; null s'il n'y a rien à tracer. */
    fun repere(valeur: ValeurNutritionnelle): BulletGraphData? = calculerBulletGraphData(
        valeur, reference, expression, poidsAnimal, poidsMetabolique, besoinStandard, besoinCible, matiereSecheKg
    )

    /** Seuil en quantité par jour ; null s'il ne se convertit pas. */
    fun parJour(seuil: Double, unite: UnitReqEnum): Double? =
        calculerBesoinAbsolu(seuil, unite, besoinStandard, poidsAnimal, poidsMetabolique, matiereSecheKg)

    /**
     * [ration] ajustée, un nutriment à la fois ; null s'il manque le référentiel ou un besoin d'énergie. [niveaux] :
     * niveau du référentiel choisi par étiquette de nutriment.
     */
    suspend fun ajuster(
        ration: Ration,
        roles: List<AlimentAdjustmentData>,
        equations: EquationSource?,
        partDesComplets: Double? = null,
        niveaux: Map<String, Reflevel> = emptyMap()
    ): RationAdjustmentResult? = calculerAjustement(
        ration, roles, reference ?: return null, besoinCible ?: return null, besoinStandard ?: return null,
        poidsAnimal, poidsMetabolique, equations, partDesComplets, niveaux
    )

    /** Même ajustement, en respectant toutes les bornes du référentiel à la fois. */
    suspend fun ajusterSousContraintes(
        ration: Ration,
        roles: List<AlimentAdjustmentData>,
        equations: EquationSource?,
        partDesComplets: Double?,
        niveaux: Map<String, Reflevel>
    ): RationAdjustmentResult? = adjustRationByConstraints(
        ration, roles, reference ?: return null, besoinCible ?: return null, besoinStandard ?: return null,
        poidsAnimal, poidsMetabolique, equations, partDesComplets, niveaux
    ).toRationAdjustmentResult()

    /** Seuils des référentiels de maladie, dans l'expression choisie ; un seuil qui ne se convertit pas est omis. */
    fun seuilsMaladies(nutriment: Nutrient): List<Double> = maladies.flatMap { maladie ->
        Reflevel.entries.mapNotNull { niveau ->
            val seuil = maladie.obtenirNutrimentRef(nutriment, niveau)?.takeIf { it.quantite > 0.0 }
            when {
                seuil == null -> null
                estNutrimentAnalysisRatio(nutriment) -> seuilRapport(nutriment, seuil.quantite, matiereSecheKg)
                else -> convertirVersUnitePreferences(
                    seuil.quantite, seuil.uniteReq, expression.unitReqEnum, besoinStandard, poidsAnimal,
                    poidsMetabolique, matiereSecheKg
                )
            }
        }
    }
}
