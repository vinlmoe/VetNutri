package fr.vetbrain.vetnutri_mp.Enumer

import fr.vetbrain.vetnutri_mp.Data.Labelable

/**
 * Expression d'un besoin rapporté à une grandeur (poids, énergie, matière sèche) : les unités de [UnitReqEnum], sans le
 * rapport ni la valeur absolue.
 */
enum class TypeExpressionBesoin(val unitReqEnum: UnitReqEnum) : Labelable {
    PAR_KG(UnitReqEnum.PERKG),
    PAR_KCAL(UnitReqEnum.PERKCAL),
    PAR_KG_METABOLIQUE(UnitReqEnum.PERMS),
    PAR_KJ(UnitReqEnum.PERKJ),
    PAR_KG_MS(UnitReqEnum.PERKGDM);

    val id: Int = unitReqEnum.id
    override val label: String = unitReqEnum.label

    companion object {
        val DEFAULT = PAR_KG

        fun getById(id: Int): TypeExpressionBesoin = entries.find { it.id == id } ?: DEFAULT
    }
}
