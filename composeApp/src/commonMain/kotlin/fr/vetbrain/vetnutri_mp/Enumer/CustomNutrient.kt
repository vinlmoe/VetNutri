package fr.vetbrain.vetnutri_mp.Enumer

import fr.vetbrain.vetnutri_mp.Data.Labelable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

/** Nutriment déclaré par l'utilisateur. Son [label] normalisé l'identifie dans les fiches et les équations. */
data class CustomNutrient(
    private val displayName: String,
    override val label: String,
    override val unite: String,
    override val ue: UnitEnum = UnitEnum.BUg,
    override val coef: Int = 0,
    private val category: MainNutrientEnum = MainNutrientEnum.OTHER
) : Nutrient, Labelable {

    override fun getMNE(): MainNutrientEnum = category

    fun nameToString(): String = displayName

    companion object {
        private val UNITES = listOf("mg", "µg", "kcal")

        /** Nutriment saisi par l'utilisateur : son nom et son unité. */
        fun fromRaw(name: String, unit: String = "g"): CustomNutrient {
            val nom = name.trim().ifBlank { "Nutriment personnalisé" }
            val unite = normalizeUnit(unit)
            return CustomNutrient(
                displayName = nom,
                label = normalizeLabel(nom),
                unite = unite,
                ue = UnitEnum.fromDisplayName(unite).takeIf { it != UnitEnum.NO } ?: UnitEnum.BUg
            )
        }

        /** Nutriment dont seule l'étiquette est connue, en grammes. */
        fun fromLabel(label: String): CustomNutrient {
            val etiquette = normalizeLabel(label)
            return CustomNutrient(displayName = label.trim().ifBlank { etiquette }, label = etiquette, unite = "g")
        }

        /** Gardé dans une étiquette : sans ce caractère, « 维生素K » (vitamine K) serait K, le potassium. */
        internal fun estChinois(c: Char): Boolean = c in '\u4E00'..'\u9FFF'

        private fun normalizeLabel(raw: String): String =
            raw.trim().uppercase().replace(' ', '_').replace('-', '_')
                .filter { it in 'A'..'Z' || it in '0'..'9' || it == '_' || estChinois(it) }
                .ifBlank { "CUSTOM_NUTRIENT" }

        private fun normalizeUnit(raw: String): String {
            val unite = raw.trim()
            return when {
                unite.isEmpty() -> "g"
                unite.equals("ug", ignoreCase = true) -> "µg"
                // Sans tenir compte de la casse, « µ » vaut aussi le mu grec
                else -> UNITES.firstOrNull { it.equals(unite, ignoreCase = true) } ?: unite
            }
        }
    }
}

/** Nutriments personnalisés connus de l'application, dans l'ordre de leur déclaration ; lisible de tout thread. */
object CustomNutrientRegistry {
    private val parEtiquette = MutableStateFlow(emptyMap<String, CustomNutrient>())

    /** Déclare [nutrient], ou remplace celui de même étiquette. */
    fun register(nutrient: CustomNutrient): CustomNutrient {
        parEtiquette.update { it + (nutrient.label to nutrient) }
        return nutrient
    }

    fun registerFromRaw(name: String, unit: String = "g"): CustomNutrient =
        register(CustomNutrient.fromRaw(name, unit))

    fun getByLabel(label: String): CustomNutrient? = parEtiquette.value[cle(label)]

    fun all(): List<CustomNutrient> = parEtiquette.value.values.toList()

    /** Vrai si ce nutriment était déclaré. */
    fun removeByLabel(label: String): Boolean = cle(label) in parEtiquette.getAndUpdate { it - cle(label) }

    private fun cle(label: String) = label.uppercase().trim()
}
