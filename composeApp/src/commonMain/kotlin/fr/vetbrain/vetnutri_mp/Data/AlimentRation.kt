package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Utils.EquationEvaluator
import fr.vetbrain.vetnutri_mp.Utils.genUUID

/**
 * Ligne d'une ration : [quantite] grammes d'un aliment. [weight] est enregistré sans servir. [densiteEnergetique]
 * (kcal/g) ne sert que sans référentiel, si la fiche n'a pas d'énergie.
 */
data class AlimentRation(
    val uuid: String = genUUID(),
    val uuidUnif: String = "",
    val quantite: Double = 0.0,
    val proportion: Double = 0.0,
    var aliment: AlimentEv? = null,
    val weight: Double = 1.0,
    val category: Int = 0,
    val densiteEnergetique: Double = 0.0,
    val refAlimUnif: String? = null,
    var refRation: String? = null,
    val refTarget: Int? = null
) {
    /** Teneur pour 100 g d'aliment, voir [AlimentEv.getNutrient]. */
    fun getNutrient(nutrient: Nutrient, referenceEv: ReferenceEv? = null): Double? =
        aliment?.getNutrient(nutrient, referenceEv)

    /**
     * Teneur pour 100 g d'aliment, déduite des équations complémentaires du référentiel si la fiche ne la donne pas ;
     * null si elle reste inconnue. Seules les équations du référentiel servent : sans lui, aucune ne s'applique.
     */
    suspend fun getNutrientWithComplementary(
        nutrient: Nutrient,
        equations: EquationSource? = null,
        referenceEv: ReferenceEv? = null
    ): Double? {
        getNutrient(nutrient, referenceEv)?.let { return it }
        // « 100 - HUMIDITE » sans humidité connue donnerait 100 g de matière sèche pour 100 g
        if (nutrient == NutrientMain.DM || referenceEv == null || equations == null) return null
        // Le référentiel porte déjà ses équations : elles ne se relisent en base (deux requêtes chacune, pour chaque
        // nutriment de chaque aliment) que si l'une n'a pas son calcul
        return referenceEv.equationsNut.associateBy { it.uuid }
            .mapNotNull { (uuid, declaree) ->
                declaree.takeIf { it.equationScript.isNotBlank() } ?: equations.getEquationById(uuid)
            }
            .filter {
                it.kind == EquationKind.COMPLEMENTARY_NUTRIENT && it.nutrient?.label == nutrient.label &&
                    (it.specie == referenceEv.espece || it.specie == Espece.CH)
            }
            .cumuler { EquationEvaluator.evaluerBesoinNutritionnelPourAliment(it.equationScript, this, referenceEv) }
            ?.coerceAtLeast(0.0)
    }

    /**
     * Énergie (kcal pour 100 g), null si elle est inconnue. Sans [equations], les équations complémentaires sans calcul
     * ne sont pas relues en base.
     */
    suspend fun energiePour100g(referenceEv: ReferenceEv?, equations: EquationSource?): Double? = when {
        referenceEv == null ->
            aliment?.energieDeLaFiche(espece = null) ?: (densiteEnergetique * 100.0).takeIf { it > 0.0 }
        equations == null -> getNutrient(NutrientMain.ENERGIE, referenceEv)
        else -> EquationEvaluator.calculerEnergiePour100g(this, equations, referenceEv)
    }

    /** Énergie apportée par la ligne (kcal), 0 si elle est inconnue ; voir [energiePour100g]. */
    suspend fun getEnergie(
        referenceEv: ReferenceEv? = null,
        equations: EquationSource? = null
    ): Double = (energiePour100g(referenceEv, equations) ?: 0.0) * quantite / 100.0
}

/**
 * Ajoute [nouveau] aux aliments d'une ration. Si le même aliment y figure déjà, sa quantité est
 * cumulée sur la ligne existante : la base n'accepte qu'une ligne par aliment et par ration
 * (index unique refAlimUnif + refRation), une seconde ligne serait écrasée à l'enregistrement.
 */
fun ajouterOuCumulerAliment(aliments: List<AlimentRation>, nouveau: AlimentRation): List<AlimentRation> {
    val cle = nouveau.refAlimUnif ?: return aliments + nouveau
    val index = aliments.indexOfFirst { it.refAlimUnif == cle }
    if (index < 0) return aliments + nouveau
    return aliments.toMutableList().also {
        it[index] = it[index].copy(quantite = it[index].quantite + nouveau.quantite)
    }
}
