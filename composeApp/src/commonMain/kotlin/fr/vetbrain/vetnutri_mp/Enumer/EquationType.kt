package fr.vetbrain.vetnutri_mp.Enumer

import fr.vetbrain.vetnutri_mp.Data.Labelable

/** [EquationKind] avec un libellé, dans l'ordre des listes de choix. Mêmes noms dans les deux énumérations. */
enum class EquationType(override val label: String) : Labelable {
    ENERGYNEED("Besoin énergétique"),
    ENERGYDENSITY("Densité énergétique"),
    MW("Poids métabolique"),
    INDICATOR("Indicateur"),
    NEED("Besoin nutritionnel"),
    NEEDMAX("Besoin nutritionnel (maximum)"),
    ENERCOMP("Energie complémentaire"),
    COMPLEMENTARY_NUTRIENT("Nutriment complémentaire");

    fun toEquationKind(): EquationKind = EquationKind.valueOf(name)

    override fun toString(): String = label
}
