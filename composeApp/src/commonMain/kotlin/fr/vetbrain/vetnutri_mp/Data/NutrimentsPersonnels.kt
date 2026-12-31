package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrientRegistry
import fr.vetbrain.vetnutri_mp.Enumer.MainNutrientEnum
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum
import kotlinx.serialization.Serializable

/**
 * Définition d'un nutriment personnel cité par un fichier de l'application. Sans elle, la base qui
 * reçoit le fichier ne connaît que son code, ni son nom ni son unité.
 */
@Serializable
data class CustomNutrientApi(
    val label: String,
    val name: String,
    val unit: String = "g",
    /** Nom de [UnitEnum] et de [MainNutrientEnum]. */
    val unitCode: String = UnitEnum.BUg.name,
    val category: String = MainNutrientEnum.OTHER.name
)

/** Limites d'un fichier reçu : nombre de définitions lues, longueur d'un nom, forme d'un code. */
private const val DEFINITIONS_MAX = 500
private const val NOM_MAX = 200
private val CODE_PERSONNEL = Regex("[A-Z0-9_\\u4E00-\\u9FFF]{1,80}")

private val codesCourants: Set<String> by lazy {
    NutrientResolver.nutrimentsStandard.mapTo(mutableSetOf()) { it.label.uppercase() }
}

/** Vrai si ce code, ou une de ses écritures, est celui d'un nutriment de l'application. */
private fun estCourant(code: String): Boolean =
    code.uppercase() in codesCourants || NutrientResolver.normalizeLabel(code).uppercase() in codesCourants

/** Définitions des nutriments personnels cités par ces fiches, à joindre au fichier. */
fun nutrimentsPersonnelsCites(
    foods: List<FoodApi>,
    references: List<ReferenceEvApi> = emptyList(),
    equations: List<EquationApi> = emptyList()
): List<CustomNutrientApi> =
    codesCites(foods, references, equations).sorted().filterNot(::estCourant)
        .mapNotNull(CustomNutrientRegistry::getByLabel).distinct()
        .map { CustomNutrientApi(it.label, it.nameToString(), it.unite, it.ue.name, it.getMNE().name) }

/** Codes de nutriments cités par ces fiches. */
internal fun codesCites(
    foods: List<FoodApi>,
    references: List<ReferenceEvApi>,
    equations: List<EquationApi>
): Set<String> = buildSet {
    foods.forEach { addAll(it.nutrients.keys) }
    references.forEach { r -> r.nutrients.forEach { add(it.nutrientLabel) } }
    equations.forEach { e -> e.nutrient?.let(::add) }
}

/**
 * Fait connaître les nutriments personnels du fichier avant de lire ses fiches. Une définition ne
 * remplace jamais un nutriment courant (un fichier reçu ne doit pas redéfinir le calcium) ni un
 * nutriment personnel déjà connu : dans une autre unité, la valeur du fichier est convertie, ou
 * retirée si elle ne peut pas l'être.
 */
fun ApiEnvelope.avecNutrimentsPersonnels(): ApiEnvelope {
    if (customNutrients.isEmpty()) return this
    // Par code : ce qui convertit la valeur du fichier ; null si elle est à retirer
    val facteurs = mutableMapOf<String, Double?>()
    val cites = codesCites(foods, references, equations)
    val definitions = customNutrients.asSequence()
        .filter { it.label in cites && CODE_PERSONNEL.matches(it.label) && !estCourant(it.label) }.take(DEFINITIONS_MAX)
    for (definition in definitions) {
        val code = definition.label
        val unite = UnitEnum.entries.find { it.name == definition.unitCode } ?: UnitEnum.BUg
        val connu = CustomNutrientRegistry.getByLabel(code)
        when {
            connu == null -> CustomNutrientRegistry.register(
                CustomNutrient(
                    displayName = definition.name.trim().take(NOM_MAX).ifEmpty { code },
                    label = code,
                    unite = unite.displayName,
                    ue = unite,
                    category =
                        MainNutrientEnum.entries.find { it.name == definition.category } ?: MainNutrientEnum.OTHER
                )
            )
            connu.ue == unite -> Unit
            connu.ue.getIDFamily() == unite.getIDFamily() && connu.ue.conv > 0 ->
                facteurs[code] = unite.conv / connu.ue.conv
            else -> facteurs[code] = null
        }
    }
    if (facteurs.isEmpty()) return this
    return copy(foods = foods.map { fiche ->
        if (fiche.nutrients.keys.none { it in facteurs }) fiche
        else fiche.copy(nutrients = buildMap {
            fiche.nutrients.forEach { (code, valeur) ->
                if (code !in facteurs) put(code, valeur) else facteurs[code]?.let { put(code, valeur * it) }
            }
        })
    })
}

/** Nutriment d'un fichier de l'application, par son code ou un nom courant ; null s'il n'est pas connu. */
internal fun nutrimentDuFichier(code: String): Nutrient? =
    CustomNutrientRegistry.getByLabel(code) ?: NutrientResolver.AllNutrientResolver(code)
