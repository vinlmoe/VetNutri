package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Utils.genUUID

/**
 * Ration d'une consultation : aliments et quantités par jour (g).
 * Étape de plan évolutif : [poids] propre (null = poids réel de la consultation) et variables d'énergie propres
 * ([suppVarp]), prioritaires sur celles de la consultation.
 */
data class Ration(
    var uuid: String = genUUID(),
    var idConsult: String = "",
    var name: String = "",
    var coef: Double = 1.0,
    var actual: Boolean = false,
    var number: Int = 1,
    var espece: String? = null,
    var recette: Boolean = false,
    var description: String = "",
    var alimentMutableList: MutableList<AlimentRation> = mutableListOf(),
    var etapeEvolutive: Boolean = false,
    var poids: Double? = null,
    // Plan évolutif : UUID de la ration sous laquelle cette étape est rangée (null = ration
    // principale). La ration parente est l'étape au poids réel du plan.
    var refRationParente: String? = null,
    var suppVarp: MutableList<SupplementalvariableP> = mutableListOf(),
    // Plan évolutif : nom libre de l'étape (ex. « Croissance »), placé devant son poids et ses
    // variables dans le nom affiché ; null = nom automatique seul
    var nomLibre: String? = null
) {
    /** Copie indépendante comme proposition, sans conserver les liens du plan source. */
    fun copyToConsultation(consultationId: String, order: Int): Ration {
        val newId = genUUID()
        return copy(
            uuid = newId,
            idConsult = consultationId,
            number = order,
            actual = false,
            recette = false,
            etapeEvolutive = false,
            refRationParente = null,
            poids = null,
            suppVarp = mutableListOf(),
            nomLibre = null,
            alimentMutableList = alimentMutableList
                .map { it.copy(uuid = genUUID(), refRation = newId) }
                .toMutableList()
        )
    }

    /** Apport en [nutrient], énergie par les équations de [referenceEv] ; null si aucun aliment ne le donne. */
    fun getNutrient(nutrient: Nutrient, referenceEv: ReferenceEv? = null): Double? =
        alimentMutableList.mapNotNull { it.getNutrient(nutrient, referenceEv)?.times(it.quantite / 100.0) }
            .takeIf { it.isNotEmpty() }?.sum()

    /** Quantité totale d'aliments (g). */
    fun getQuantiteTotale(): Double = alimentMutableList.sumOf { it.quantite }

    /** Densité énergétique moyenne (kcal/g), énergies calculées par le référentiel et ses équations ; 0 si inconnue. */
    suspend fun getDensiteEnergetiqueMoyenne(
        referenceEv: ReferenceEv? = null,
        equations: EquationSource? = null
    ): Double = densiteEnergetiqueConnue(referenceEv, equations) ?: 0.0

    /** Comme [getDensiteEnergetiqueMoyenne], null sans aliment ou si l'énergie d'aucun n'est connue. */
    suspend fun densiteEnergetiqueConnue(referenceEv: ReferenceEv?, equations: EquationSource?): Double? {
        val energies = alimentMutableList
            .mapNotNull { it.energiePour100g(referenceEv, equations)?.times(it.quantite / 100.0) }
        val quantiteTotale = getQuantiteTotale()
        return if (energies.isEmpty() || quantiteTotale <= 0.0) null else energies.sum() / quantiteTotale
    }

    /** Comme la version suspendue, avec les densités énergétiques déjà enregistrées sur les lignes. */
    fun getDensiteEnergetiqueMoyenne(): Double {
        val quantiteTotale = getQuantiteTotale()
        return if (quantiteTotale <= 0.0) 0.0
        else alimentMutableList.sumOf { it.densiteEnergetique * it.quantite } / quantiteTotale
    }
}
