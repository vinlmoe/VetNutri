package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.AlimIndic
import fr.vetbrain.vetnutri_mp.Enumer.ContEnum
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.GroupAlim
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientEnergy
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Utils.EquationEvaluator
import fr.vetbrain.vetnutri_mp.Utils.genUUID

/**
 * Aliment de la base ou d'une ration. Teneurs de [valMap] pour 100 g d'aliment (acides aminés : pour 100 g de
 * protéines) ; [energieParEspece] en kcal pour 100 g, rangée par nom d'espèce.
 */
data class AlimentEv(
    val uuid: String = genUUID(),
    val group: GroupAlim? = null,
    val typeAliment: FoodKind? = null,
    val ingredients: String? = null,
    val price: Double? = null,
    val categPrice: String? = null,
    val brand: String? = null,
    val gamme: String? = null,
    val nom: String? = null,
    val consistent: Boolean = false,
    val cont: ContEnum? = null,
    var quantInt: Double? = null,
    var deprecated: Boolean = false,
    var dataB: String? = null,
    var lastUpdateDate: String? = null,
    var imageRef: String? = null,
    var especes: MutableList<String> = mutableListOf(),
    var indicat: MutableList<AlimIndic> = mutableListOf(),
    var valMap: MutableMap<Nutrient, NutrientQuantity> = mutableMapOf(),
    val rationUUID: String? = null,
    val biblioRefs: List<BiblioRef> = emptyList(),
    var energieParEspece: Map<String, Double> = emptyMap()
) {
    /**
     * Teneur en [nutrient], jamais négative ; null si elle est inconnue. L'énergie vient de l'espèce de
     * [referenceEv], sinon de la valeur générique, sinon des équations de ce référentiel.
     */
    fun getNutrient(nutrient: Nutrient, referenceEv: ReferenceEv? = null): Double? {
        // Aminogramme de la base VF24 : protégé, jamais montré
        if (nutrient is AAEnum && dataB == "VF24") return null
        if (nutrient is NutrientEnergy || nutrient == NutrientMain.ENERGIE) return energie(nutrient, referenceEv)
        val quantity = valMap[nutrient] ?: return valeurDeduite(nutrient)
        return quantity.value.coerceAtLeast(0.0)
    }

    /**
     * Énergie écrite sur la fiche (kcal/100 g) : celle de l'[espece], ou la valeur générique si aucune espèce n'a la
     * sienne ; null si l'équation du référentiel doit la donner.
     */
    fun energieDeLaFiche(espece: Espece?, nutrient: Nutrient = NutrientMain.ENERGIE): Double? {
        energieParEspece[espece?.name]?.takeIf { it > 0.0 }?.let { return it }
        if (espece != null && energieParEspece.isNotEmpty()) return null
        return valMap[nutrient]?.value?.takeIf { it > 0.0 }
    }

    /** Énergie (kcal/100 g) de la fiche, sinon de l'équation du référentiel. */
    private fun energie(nutrient: Nutrient, referenceEv: ReferenceEv?): Double? =
        energieDeLaFiche(referenceEv?.espece, nutrient) ?: referenceEv?.equationEnergie(typeAliment)
            ?.let { EquationEvaluator.energieParEquation(this, it, referenceEv) }

    /** Valeur qui se déduit du reste de la fiche ; null si rien ne la donne. */
    private fun valeurDeduite(nutriment: Nutrient): Double? = when (nutriment) {
        NutrientMain.DM -> matiereSechePour100g(this)
        NutrientAnalysis.MSFourrage -> if (typeAliment == FoodKind.FOURRAGE) matiereSechePour100g(this) else 0.0
        is NutrientAnalysis -> sommeAcidesAmines(nutriment)
        else -> null
    }

    /**
     * Somme de deux acides aminés (g pour 100 g d'aliment ; chacun est enregistré pour 100 g de protéines) ; null
     * si l'un d'eux ou les protéines sont inconnus.
     */
    private fun sommeAcidesAmines(nutriment: NutrientAnalysis): Double? {
        val parts = nutriment.acidesAmines.ifEmpty { return null }.map { getNutrient(it) ?: return null }
        return parts.sum() * (getNutrient(NutrientMain.PROTEINE) ?: return null) / 100.0
    }

    /** Enregistre la teneur en [nutrient], dans son unité. */
    fun setNutrient(nutrient: Nutrient, value: Double) {
        valMap[nutrient] = NutrientQuantity(value, nutrient.ue.label)
    }

    /** Espèces auxquelles l'aliment est destiné ; un code inconnu est ignoré. */
    fun getEspecesList(): List<Espece> = especes.mapNotNull { Espece.getFromString(it) }

    /** Copie des indications de l'aliment. */
    fun getIndications(): List<AlimIndic> = indicat.toList()
}
