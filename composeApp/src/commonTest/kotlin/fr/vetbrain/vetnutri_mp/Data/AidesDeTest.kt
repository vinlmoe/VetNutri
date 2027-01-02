package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum

/** Aliment dont [nom] est aussi l'identifiant ; teneurs pour 100 g. */
internal fun aliment(nom: String, vararg teneurs: Pair<Nutrient, Double>): AlimentEv =
    AlimentEv(uuid = nom, nom = nom).avecTeneurs(*teneurs)

/** Écrit les teneurs (pour 100 g) dans l'aliment et le rend. */
internal fun AlimentEv.avecTeneurs(vararg teneurs: Pair<Nutrient, Double>): AlimentEv =
    apply { teneurs.forEach { (nutriment, valeur) -> setNutrient(nutriment, valeur) } }

/** Ration composée de ces aliments, quantités en grammes. */
internal fun ration(vararg lignes: Pair<AlimentEv, Double>): Ration =
    Ration(alimentMutableList = lignes.map { (a, g) -> AlimentRation(aliment = a, quantite = g) }.toMutableList())

/** BEE = 100 × BW^0,75 : 800 kcal pour un chien de 16 kg. */
internal fun ReferenceEv.avecBesoinDuChien(): ReferenceEv = apply {
    equationBW = Equation(equationScript = "BW ^ 0.75")
    equationBEE = Equation(equationScript = "100 * BW ^ 0.75")
}

/** Énergie des aliments du chien : deux fois les protéines pour un aliment industriel, trois fois pour un brut. */
internal fun referenceAvecEquationsEnergie(): ReferenceEv = ReferenceEv(espece = Espece.CHIEN).apply {
    equationDEcom = Equation(equationScript = "PROTEINE*2")
    equationDEraw = Equation(equationScript = "PROTEINE*3")
}

/** Besoins que l'exploration doit ignorer pour ne viser que l'énergie et les nutriments de ces rôles. */
internal fun besoinsIgnoresSauf(vararg vises: RoleExploration): Set<String> = RoleExploration.entries
    .filter { !it.estEnergie && it !in vises }
    .map { it.nutrimentParDefaut.label }
    .toSet()

internal fun ReferenceEv.poserSeuil(
    nutriment: Nutrient,
    niveau: Reflevel,
    valeur: Double,
    unite: UnitReqEnum = UnitReqEnum.PERKCAL
) = definirNutriment(valeur, nutriment, niveau, unite, BiblioRef())
