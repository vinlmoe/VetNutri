package fr.vetbrain.vetnutri_mp.Enumer

import fr.vetbrain.vetnutri_mp.Data.Labelable
import fr.vetbrain.vetnutri_mp.Utils.sansCrochets

/**
 * Espèces animales de l'application. [label] : code enregistré ; [categorie] et [id] : codes des anciennes versions.
 *
 * [INCONNUE] n'est pas une espèce : c'est le code d'une fiche écrite par une version plus récente. Elle n'est
 * jamais proposée ([connues]), jamais enregistrée (la fiche garde son code d'origine), et ne vaut pour aucun
 * référentiel ([memeEspece]).
 */
enum class Espece(override val label: String, val categorie: Int, val id: String) : Labelable {
    CH("ALL", 2, "ALL"),
    CHIEN("DOG", 0, "0"),
    CHAT("CAT", 1, "1"),
    PRIMATE("PRIMATE", 3, "3"),
    RAT("RAT", 4, "4"),
    SOURIS("SOURIS", 5, "5"),
    FURET("FURET", 6, "6"),
    LAPIN("LAPIN", 7, "7"),
    CHEVAL("CHEVAL", 8, "8"),
    FELIN("FELIN", 9, "9"),
    CANIN("CANIN", 10, "10"),
    HERBIVORE("HERBIVORE", 11, "11"),
    FOLIVORE("FOLIVORE", 12, "12"),
    INCONNUE("INCONNUE", -1, "-1");

    /**
     * Avancement de l'espèce : expérimentale tant qu'elle n'est pas nommée ici ; null si ce n'est pas une espèce
     * ([CH], [INCONNUE]).
     */
    val statut: StatutEspece?
        get() = when (this) {
            CH, INCONNUE -> null
            CHIEN, CHAT -> StatutEspece.PRISE_EN_CHARGE
            CHEVAL, LAPIN -> StatutEspece.EN_TEST
            else -> StatutEspece.EXPERIMENTALE
        }

    /** Vrai si les deux fiches sont de la même espèce ; deux espèces inconnues peuvent être différentes. */
    fun memeEspece(autre: Espece?): Boolean = this != INCONNUE && this == autre

    companion object {
        /** Espèces que l'application sait nommer, « toutes » ([CH]) comprise. */
        val connues: List<Espece> by lazy { entries.filter { it != INCONNUE } }

        /** Espèces à proposer pour un animal ou un référentiel : celles prises en charge, en test, expérimentales. */
        val parStatut: List<Espece> by lazy { valuesExcept().sortedBy { it.statut } }

        private val parEtiquette by lazy { connues.associateBy { it.label.lowercase() } }
        private val parId by lazy { connues.associateBy { it.id } }
        private val parCategorie by lazy { connues.associateBy { it.categorie } }
        private val parNom by lazy { connues.associateBy { it.name } }

        /**
         * Espèce d'un texte : étiquette, identifiant, catégorie ou nom de l'énumération ; null si rien ne correspond.
         */
        fun getFromString(value: String): Espece? {
            val code = value.sansCrochets().trim()
            if (code.isEmpty()) return null
            return parEtiquette[code.lowercase()]
                ?: parId[code]
                ?: code.toIntOrNull()?.let { parCategorie[it] }
                ?: parNom[code.uppercase()]
        }

        /**
         * Nom de l'espèce d'un texte ; une espèce inconnue garde son texte, sans les crochets ni les guillemets des
         * anciens imports, qui écrivaient les espèces d'un aliment en tableau JSON.
         */
        fun nomOuTexte(texte: String): String = getFromString(texte)?.name ?: texte.sansCrochets().trim()

        /**
         * Espèce d'une fiche enregistrée : le chien si aucune n'y est écrite (anciennes fiches), [INCONNUE] si son code
         * n'est pas connu.
         */
        fun depuisCode(code: String?): Espece =
            if (code.isNullOrBlank()) CHIEN else getFromString(code) ?: INCONNUE

        /** Codes de [codes] qu'aucune espèce connue ne porte, à garder quand on enregistre une fiche modifiée. */
        fun codesInconnus(codes: List<String>): List<String> =
            codes.filter { it.isNotBlank() && getFromString(it) == null }

        /** Toutes les espèces, sauf « toutes » ([CH]). */
        fun valuesExcept(): List<Espece> = valuesExcept(CH)

        /** Toutes les espèces, sauf [exceptions]. */
        fun valuesExcept(vararg exceptions: Espece): List<Espece> = connues.filter { it !in exceptions }

        /** Espèce d'une étiquette exacte, null à défaut. */
        fun getByLabel(label: String): Espece? = connues.firstOrNull { it.label == label }
    }
}
