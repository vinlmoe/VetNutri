package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.translate
import kotlin.math.abs

/*
 * Matière sèche d'une ration, pour les seuils « par kg de matière sèche » (UnitReqEnum.PERKGDM). Le seuil par jour
 * est la valeur × les kg de matière sèche de la ration : il se compare à l'apport du jour, comme les autres. Un
 * aliment dont l'humidité est inconnue rend la matière sèche inconnue : ces seuils ne sont alors pas comparés, et
 * l'aliment est nommé (jamais compté pour zéro).
 */

/** Constituants dont la somme et l'humidité font 100 %. */
private val CONSTITUANTS =
    listOf(NutrientMain.PROTEINE, NutrientMain.LIPIDE, NutrientMain.ENA, NutrientMain.CELLULOSE, NutrientMain.CENDRE)

private const val ESSAIS_MATIERE_SECHE = 60

/**
 * Humidité d'un aliment (%) : valeur saisie, sinon matière sèche, sinon complément à 100 des autres constituants
 * quand ils sont tous connus. Null si rien ne permet de la connaître.
 */
fun humiditeMatiere(aliment: AlimentEv): Double? {
    aliment.valMap[NutrientMain.HUMIDITE]?.value?.let { return it.coerceIn(0.0, 100.0) }
    aliment.valMap[NutrientMain.DM]?.value?.let { return (100.0 - it).coerceIn(0.0, 100.0) }
    return (100.0 - CONSTITUANTS.sumOf { aliment.valMap[it]?.value ?: return null }).coerceIn(0.0, 100.0)
}

/** Matière sèche d'un aliment, en g pour 100 g de produit ; null si son humidité est inconnue. */
fun matiereSechePour100g(aliment: AlimentEv?): Double? = aliment?.let(::humiditeMatiere)?.let { 100.0 - it }

/**
 * Matière sèche de la ration (kg) ; null si l'humidité d'un de ses aliments est inconnue, ou sans aliment distribué.
 */
fun Ration.matiereSecheKg(): Double? = alimentMutableList.matiereSecheKg()

fun List<AlimentRation>.matiereSecheKg(): Double? =
    filter { it.quantite > 0.0 }
        .sumOf { it.quantite * (matiereSechePour100g(it.aliment) ?: return null) / 100_000.0 }
        .takeIf { it > 0.0 }

/** Noms des aliments distribués dont l'humidité est inconnue. */
fun Ration.alimentsSansHumidite(): List<String> =
    alimentMutableList.filter { it.quantite > 0.0 && matiereSechePour100g(it.aliment) == null }
        .map { it.aliment?.nom?.takeIf(String::isNotBlank) ?: it.refAlimUnif.orEmpty() }.distinct()

/**
 * Part (%) de [fourrageG] grammes de matière sèche de fourrage dans une ration ; null si la matière sèche de la ration
 * est inconnue ou nulle.
 */
fun partDeFourrage(fourrageG: Double, matiereSecheKg: Double?): Double? =
    matiereSecheKg?.takeIf { it > 0.0 }?.let { 100.0 * fourrageG / (1000.0 * it) }

/** Seuil par kg de matière sèche, ou part de fourrage : il dépend de la matière sèche de la ration. */
private fun dependDeLaMatiereSeche(nutriment: Nutrient, seuil: ReferenceEv.Nut4Ref): Boolean =
    seuil.uniteReq == UnitReqEnum.PERKGDM || nutriment == NutrientAnalysis.PartFourrage

/** Vrai si un seuil de ce nutriment dépend de la matière sèche de la ration. */
fun ReferenceEv.parMatiereSeche(nutriment: Nutrient, niveaux: List<Reflevel> = Reflevel.entries): Boolean =
    niveaux.mapNotNull { obtenirNutrimentRef(nutriment, it) }.any { dependDeLaMatiereSeche(nutriment, it) }

/** Vrai si un seuil au moins dépend de la matière sèche de la ration. */
fun ReferenceEv.aSeuilsParMatiereSeche(): Boolean =
    listOf(getRefMapMin(), getRefMapOMin(), getRefMapMax(), getRefMapOMax()).any { seuils ->
        seuils.any { (nutriment, seuil) -> dependDeLaMatiereSeche(nutriment, seuil) }
    }

/**
 * Pourquoi les seuils qui dépendent de la matière sèche ne sont pas comparés pour cette ration ; null s'ils le sont, ou
 * s'il n'y en a pas.
 */
fun List<ReferenceEv>.texteMatiereSecheInconnue(ration: Ration): String? {
    if (none { it.aSeuilsParMatiereSeche() }) return null
    return ration.alimentsSansHumidite().takeIf { it.isNotEmpty() }
        ?.let { translate("matiereSeche.humiditeInconnue", it.joinToString()) }
}

/**
 * Quantités calculées sur des seuils qui dépendent de la matière sèche qu'elles forment : le calcul est refait avec
 * la matière sèche obtenue, jusqu'à ce qu'elle ne change plus. [matiereSeche] null : résultat sans ration, rendu tel
 * quel.
 */
internal suspend fun <T> stabiliserMatiereSeche(
    depart: Double,
    calculer: suspend (Double) -> T,
    matiereSeche: (T) -> Double?
): T {
    var kg = depart
    repeat(ESSAIS_MATIERE_SECHE) {
        val resultat = calculer(kg)
        val obtenue = matiereSeche(resultat) ?: return resultat
        if (abs(obtenue - kg) <= 1e-7 * obtenue) return resultat
        kg = obtenue
    }
    return calculer(kg)
}
