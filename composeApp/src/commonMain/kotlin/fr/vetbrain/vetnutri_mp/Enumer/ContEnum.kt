package fr.vetbrain.vetnutri_mp.Enumer

import fr.vetbrain.vetnutri_mp.Data.Labelable

/** Contenants et unités de prise d'un aliment (gélule, boîte, cuillère…). */
enum class ContEnum(override val label: String, private val id: Int) : Labelable {
    NO("no", 0),
    GEL("gel", 9),
    CAN("can", 2),
    SACHET("sachet", 3),
    PRESSION("pressure", 4),
    ML("ml", 5),
    COMP("tablet", 6),
    BOUCH("spoon", 7),
    DOSETTE("dosette", 8);

    companion object {
        fun byId(id: Int): ContEnum = entries.find { it.id == id } ?: NO

        /** Contenant enregistré sous le nom [str] de l'énumération. */
        fun getByName(str: String): ContEnum = entries.find { it.name == str } ?: NO

        fun getByLabel(label: String): ContEnum = entries.find { it.label.equals(label, ignoreCase = true) } ?: NO
    }
}
