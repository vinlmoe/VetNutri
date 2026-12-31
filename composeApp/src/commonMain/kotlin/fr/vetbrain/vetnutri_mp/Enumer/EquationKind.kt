package fr.vetbrain.vetnutri_mp.Enumer

/** Rôle d'une équation dans un référentiel. */
enum class EquationKind {
    ENERGYNEED,
    ENERGYDENSITY,
    MW,
    INDICATOR,
    NEED,
    COMPLEMENTARY_NUTRIENT,
    ENERCOMP,
    NEEDMAX;

    /** L'équation donne un seuil du référentiel : un besoin, ou un maximum à ne pas dépasser. */
    val donneUnSeuil: Boolean get() = this == NEED || this == NEEDMAX

    /** Colonne `kind` de la base ; voir [colonneVariables]. */
    fun colonneNature(): String = if (this == NEEDMAX) INDICATOR.name else name

    /**
     * Colonne `variables` de la base, vide sinon. Les versions 3.4.3 et antérieures s'arrêtent au démarrage sur une
     * nature inconnue, reçue par la synchronisation : un maximum s'y écrit comme un indicateur, qu'elles lisent sans
     * l'utiliser, et cette colonne, qu'elles ne lisent pas, dit ce qu'il est.
     */
    fun colonneVariables(): String = if (this == NEEDMAX) name else ""

    /** Même nature, à afficher ou à choisir dans une liste. */
    fun toEquationType(): EquationType = EquationType.valueOf(name)

    companion object {
        /** Nature écrite dans la base ; null si cette version ne la connaît pas. */
        fun deColonnes(nature: String?, variables: String?): EquationKind? = when {
            nature == null -> ENERGYNEED
            nature == INDICATOR.name && variables == NEEDMAX.name -> NEEDMAX
            else -> entries.find { it.name == nature }
        }
    }
}
