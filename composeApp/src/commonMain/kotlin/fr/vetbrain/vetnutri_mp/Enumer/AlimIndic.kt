package fr.vetbrain.vetnutri_mp.Enumer

import fr.vetbrain.vetnutri_mp.Data.Labelable
import fr.vetbrain.vetnutri_mp.Utils.sansCrochets

/** Indications d'un aliment. [coef] : code des bases de la version 2. */
enum class AlimIndic(val coef: Int, override val label: String) : Labelable {
    ALL(999, "All"),
    PED(0, "Pédiatrique"),
    NEUT(1, "Stérilisé"),
    PHYS(2, "Physiologique"),
    SEN(3, "Sénior"),
    CALM(4, "Stress félin"),
    OBES(5, "Obésité"),
    GESTATION(6, "Gestation"),
    SONDE(7, "Sonde"),
    LACT(8, "Lactation"),
    CROISSANCE(9, "Croissance"),
    DENT(11, "Hygiéne Buccodentaire"),
    DIAB(12, "Diabète"),
    INSHEP(25, "Insuffisance Hépatique"),
    HYPO(26, "Hypoallergénique"),
    ART(27, "Soutien Articulaire"),
    MRC(28, "Soutien de la fonction rénale"),
    CONV(30, "Convalescence"),
    MBAUF(32, "MBAUF"),
    URO(33, "Urolithiase"),
    DERM(34, "Affections cutanées"),
    GI(35, "Affections gastro-intestinales"),
    CAR(36, "Affections cardiaques"),
    END(37, "Affections endocriniennes"),
    IPE(38, "Insuffisance pancréatique"),
    DISTRU(39, "Dissolution struvites"),
    REDSTRU(40, "Réduction struvites"),
    REDURA(41, "Réduction urates"),
    REDOXA(42, "Réduction oxalates"),
    REDCYST(43, "Réduction cystines"),
    ACT(45, "Sport"),
    AUTRE(44, "");

    override fun toString() = label

    companion object {
        fun byCoef(coef: Int): AlimIndic = entries.find { it.coef == coef } ?: PHYS

        fun byName(name: String): AlimIndic = entries.find { it.label.equals(name, ignoreCase = true) } ?: AUTRE

        /** Indications à attribuer à un aliment : [ALL] ne sert qu'aux filtres. */
        fun valuesExcept(): List<AlimIndic> = entries.filter { it != ALL }

        /** Indication d'un texte : nom de l'énumération, libellé ou code ; [AUTRE] à défaut. */
        fun getFromString(value: String): AlimIndic {
            val texte = value.sansCrochets().trim()
            // Orthographe des fichiers exportés par d'anciennes versions
            val libelle = texte.replace("Insufisance", "Insuffisance", ignoreCase = true)
            return entries.find { it.name == texte.uppercase() }
                ?: byName(libelle).takeIf { it != AUTRE }
                ?: texte.toIntOrNull()?.let(::byCoef)
                ?: AUTRE
        }
    }
}
