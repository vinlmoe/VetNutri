package fr.vetbrain.vetnutri_mp.Enumer

import fr.vetbrain.vetnutri_mp.Data.Labelable

/**
 * Variables qu'une équation peut citer, sous leur nom court ([label]) ou long ([variable]). [uuid] : code enregistré.
 */
enum class VariableKind(val uuid: Int, override val label: String, val variable: String) : Labelable {
    AdultWeight(0, "AW", "adultWeight"),
    LitterSize(1, "L", "litterSize"),
    WeekGestation(2, "wG", "gestationWeek"),
    WeekLactation(3, "wL", "lactationWeek"),
    BEE(4, "BEE", "sandarfEnergyNeed"),
    BE(5, "BE", "energyNeed"),
    BW(6, "BW", "bodyWeight"),
    iBW(7, "iBW", "idealBodyWeight"),
    MW(8, "MW", "metabolicWeight"),
    CW(9, "CW", "CarriedWeiht"),
    D(10, "D", "Distance"),

    /** Entretien, travail ou monte du cheval, choisi dans une liste ([ActivitePhysique]). */
    Activity(11, "ACT", "activity");

    override fun toString() = label

    companion object {
        fun getById(id: Int): VariableKind = entries.find { it.uuid == id } ?: AdultWeight

        /** Variable citée sous [nom], court ou long ; null si aucune. */
        fun parNom(nom: String): VariableKind? = entries.find { it.label == nom || it.variable == nom }
    }
}
