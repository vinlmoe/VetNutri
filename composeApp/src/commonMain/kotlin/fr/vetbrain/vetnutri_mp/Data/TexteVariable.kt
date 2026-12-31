package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.ActivitePhysique
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.nombreLisible
import fr.vetbrain.vetnutri_mp.Localization.translate

/** Nom d'une activité du cheval dans la langue de l'interface. */
fun libelleActivite(activite: ActivitePhysique): String = translate("variable.activite.${activite.name}")

/** Valeur d'une variable à lire : l'activité en toutes lettres, un nombre pour les autres. */
fun valeurDeVariable(variable: VariableKind, valeur: Double, nombre: (Double) -> String = ::nombreLisible): String =
    ActivitePhysique.deValeur(valeur)?.takeIf { variable == VariableKind.Activity }?.let(::libelleActivite)
        ?: nombre(valeur)

/** « AW 30 », ou « Travail léger » : l'activité se comprend sans son code. */
fun variableCourte(variable: VariableKind, valeur: Double, nombre: (Double) -> String = ::nombreLisible): String {
    val texte = valeurDeVariable(variable, valeur, nombre)
    val seSuffit = variable == VariableKind.Activity && ActivitePhysique.deValeur(valeur) != null
    return if (seSuffit) texte else "${variable.label} $texte"
}
