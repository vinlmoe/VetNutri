package fr.vetbrain.vetnutri_mp.Enumer

import fr.vetbrain.vetnutri_mp.Data.Labelable

/** Unités d'un seuil de référentiel. [id] : code enregistré. */
enum class UnitReqEnum(val id: Int, override val label: String) : Labelable {
    PERKG(0, "par kg poids vif"),
    PERKCAL(1, "par 1000 kcal"),
    PERMS(2, "par kg poids Metabolique"),
    PERKJ(4, "par 1000 kJ"),

    /** Matière sèche de la ration : seuil d'un herbivore ou d'une espèce nourrie sans besoin énergétique établi. */
    PERKGDM(7, "par kg matiere seche"),
    RATIO(5, "ratio"),
    ABSOLUTE(6, "valeur absolue");

    override fun toString(): String = label

    fun getID(): Int = id

    /** Vrai si le seuil se rapporte à l'énergie de la ration. */
    fun isEnergieBased(): Boolean = this == PERKCAL || this == PERKJ

    companion object {
        /** 1 kcal = 4,184 kJ. */
        const val KCAL_TO_KJ_FACTOR: Double = 4.184

        /** Unité d'un identifiant lu dans une base ou un fichier ; null si une version plus récente l'a écrit. */
        fun getByIdOrNull(id: Int): UnitReqEnum? = entries.find { it.id == id }

        /**
         * Unité d'un seuil déjà lu ([fr.vetbrain.vetnutri_mp.Data.ReferenceEv.obtenirUniteNutriment]), dont
         * l'identifiant est donc connu. Pour une donnée lue : [getByIdOrNull], sinon une unité inconnue passerait pour
         * « par kg de poids ».
         */
        fun getById(id: Int): UnitReqEnum = getByIdOrNull(id) ?: PERKG
    }
}
