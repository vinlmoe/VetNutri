package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import kotlinx.serialization.Serializable

/** Équation d'un référentiel : énergie, poids métabolique, besoin ou teneur déduite d'un nutriment, selon [kind]. */
@Serializable
data class Equation(
    val uuid: String = genUUID(),
    var description: String = "",
    var equationScript: String = "",
    var bib: BiblioRef = BiblioRef(),
    var specie: Espece? = Espece.CHIEN,
    var name: String = "",
    var kind: EquationKind = EquationKind.ENERGYNEED,
    var nutrient: Nutrient? = null,
    var consistent: Boolean = true,
    var variables: MutableList<VariableKind> = mutableListOf(),
    var correctionFactor: Double = 1.0,
    var ratio: Boolean = false,
    var creationDate: Long = maintenantMs(),
    var lastUpdate: Long = maintenantMs(),
    /** Espèce telle qu'elle est écrite, quand elle n'est pas connue ([Espece.INCONNUE]). */
    val specieCode: String? = null,
    /** Nutriment tel qu'il est écrit, quand il n'est pas connu ([nutrient] est alors null). */
    val nutrientCode: String? = null,
    /**
     * Nature telle qu'elle est écrite dans la base, quand elle n'est pas connue ([kind] est alors un indicateur, sans
     * effet).
     */
    val kindCode: String? = null
) {
    /** Espèce à écrire dans la base ou dans un fichier : une espèce inconnue garde son code. */
    fun codeEspece(): String? = specieCode?.takeIf { specie == Espece.INCONNUE } ?: specie?.name

    /** Nutriment à écrire dans la base ou dans un fichier. */
    fun codeNutriment(): String? = nutrient?.label ?: nutrientCode

    companion object {
        /** Espèce d'une équation lue : null si aucune n'est écrite (toutes espèces). */
        fun especeLue(code: String?): Espece? = if (code.isNullOrBlank()) null else Espece.depuisCode(code)
    }
}

/**
 * Valeur que donnent ensemble les équations d'un même nutriment, null s'il n'y en a pas : elles s'additionnent, et une
 * équation « de type ratio » remplace celles qui la précèdent. Une équation sans résultat compte pour zéro.
 */
internal inline fun Iterable<Equation>.cumuler(evaluer: (Equation) -> Double?): Double? =
    fold(null as Double?) { cumul, equation ->
        val valeur = evaluer(equation) ?: 0.0
        if (equation.ratio) valeur else (cumul ?: 0.0) + valeur
    }
