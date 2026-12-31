package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrientRegistry
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMin
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.translate

/**
 * Variables qu'une équation peut citer : exactement celles qu'[EquationEvaluator] renseigne au
 * calcul. Une autre variable donnerait une équation sans résultat ; l'éditeur la signale et ne la
 * propose pas.
 */
object VariablesEquation {
    /** Nutriments de l'application renseignés au calcul. */
    val nutrimentsStandard: List<Nutrient> =
        NutrientMain.entries + NutrientLipid.entries + NutrientVitam.entries + NutrientMacro.entries +
            NutrientMin.entries + NutrientAnalysis.VARIABLES

    /** Les mêmes, puis les nutriments personnalisés. */
    fun nutriments(): List<Nutrient> = nutrimentsStandard + CustomNutrientRegistry.all()

    /** Valeurs plausibles données aux variables pour essayer un script. */
    val valeursEssai: Map<String, Double> = mapOf(
        "BW" to 25.0, "BEE" to 400.0, "MW" to 15.0, "iBW" to 20.0, "AW" to 30.0, "L" to 6.0, "wG" to 8.0, "wL" to 4.0,
        "ENA" to 45.0
    )

    fun estNutriment(nom: String): Boolean = nutriments().any { it.label == nom }

    fun estConnue(nom: String): Boolean = VariableKind.parNom(nom) != null || estNutriment(nom)

    /** « Semaine de gestation (wG) », « Protéines (PROTEINE) » ; null si la variable est inconnue. */
    fun libelle(nom: String): String? =
        VariableKind.parNom(nom)?.let { "${translate("variable.nom.${it.name}")} (${it.label})" }
            ?: nutriments().find { it.label == nom }?.let { "${nomTraduitNutriment(it)} ($nom)" }

    /** Liste du menu « Ajouter une variable » : libellé affiché → texte ajouté au script. */
    fun proposees(): List<Pair<String, String>> =
        (VariableKind.entries.map { it.label } + nutriments().map { it.label })
            .distinct()
            .map { (libelle(it) ?: it) to it }
            .sortedBy { Recherche.normaliser(it.first) }
}
