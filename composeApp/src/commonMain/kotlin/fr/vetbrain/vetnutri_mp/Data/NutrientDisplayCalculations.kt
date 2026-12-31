package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.MainNutrientEnum
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientEnergy
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMin
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.symbole
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import fr.vetbrain.vetnutri_mp.Utils.NutrientUtils
import fr.vetbrain.vetnutri_mp.Utils.TextUtils

/*
 * Calculs d'affichage et de conformité partagés entre l'écran d'analyse de ration et les documents, sans dépendance à
 * Compose : c'est ce qui garantit que le document ne peut pas diverger de l'écran.
 */

enum class ConformiteStatus { CONFORME, CARENCE, EXCES, CARENCE_MALADIE, EXCES_MALADIE }

/** Seuil non respecté. [isCritical] : minimum ou maximum (icône double), sinon optimum (icône simple). */
data class ConformiteResult(
    val status: ConformiteStatus,
    val isCritical: Boolean,
    val description: String
) {
    /** Apport trop bas, et non trop haut. */
    val carence: Boolean get() = status == ConformiteStatus.CARENCE || status == ConformiteStatus.CARENCE_MALADIE

    /** Nature du seuil franchi, dont dépend la couleur de l'alerte. */
    val niveau: NiveauBorne
        get() = when (status) {
            ConformiteStatus.CARENCE_MALADIE, ConformiteStatus.EXCES_MALADIE -> NiveauBorne.MALADIE
            else -> if (isCritical) NiveauBorne.CRITIQUE else NiveauBorne.OPTIMAL
        }
}

/** Vrai pour une borne basse. */
internal val Reflevel.basse: Boolean get() = this == Reflevel.MIN || this == Reflevel.OPTIMIN

/** Vrai si l'[apport] ne respecte pas ce [seuil]. */
internal fun Reflevel.franchi(apport: Double, seuil: Double): Boolean =
    if (basse) apport < seuil else apport > seuil

/**
 * Vrai seulement pour les rapports de NutrientAnalysis (`unite` vide), jamais sommés d'un aliment à l'autre ; ses
 * valeurs absolues (nonOsPhos, nonOsProt, MethCys, PhenTyr) le sont comme un nutriment normal. Point d'entrée unique de
 * cette distinction : ne pas tester `is NutrientAnalysis` seul.
 */
fun estNutrimentAnalysisRatio(nutriment: Nutrient): Boolean =
    nutriment is NutrientAnalysis && nutriment.unite.isBlank()

/**
 * Seuil d'un rapport, comparé tel quel. La part de fourrage d'une ration dont la matière sèche est inconnue
 * ([matiereSecheKg] null) n'est pas comparée.
 */
fun seuilRapport(nutriment: Nutrient, valeurRef: Double, matiereSecheKg: Double?): Double? =
    valeurRef.takeUnless { nutriment == NutrientAnalysis.PartFourrage && matiereSecheKg == null }

/**
 * Convertit une valeur de référence + son unité en besoin absolu (même unité que l'apport). [matiereSecheKg] : celle
 * de la ration jugée ([Ration.matiereSecheKg]) ; null si elle est inconnue ou s'il n'y a pas de ration, et un seuil par
 * kg de matière sèche n'est alors pas comparé.
 */
fun calculerBesoinAbsolu(
    valeurRef: Double,
    uniteRef: UnitReqEnum,
    besoinEnergetiqueEntretien: Double?,
    poidsAnimal: Double?,
    poidsMetabolique: Double?,
    matiereSecheKg: Double?
): Double? = when (uniteRef) {
    UnitReqEnum.PERKCAL -> besoinEnergetiqueEntretien?.let { (valeurRef * it) / 1000.0 }
    UnitReqEnum.PERKJ -> besoinEnergetiqueEntretien?.let { (valeurRef * enKj(it)) / 1000.0 }
    UnitReqEnum.PERKG -> poidsAnimal?.let { valeurRef * it }
    UnitReqEnum.PERMS -> poidsMetabolique?.let { valeurRef * it }
    UnitReqEnum.PERKGDM -> matiereSecheKg?.let { valeurRef * it }
    UnitReqEnum.ABSOLUTE -> valeurRef
    UnitReqEnum.RATIO -> null
}

private fun enKj(kcal: Double): Double = kcal * UnitReqEnum.KCAL_TO_KJ_FACTOR

/** Besoin absolu que donne un seuil du référentiel ; null si le seuil est absent ou ne peut pas être comparé. */
internal fun ReferenceEv.besoinDuSeuil(
    nutriment: Nutrient,
    niveau: Reflevel,
    besoinEnergetiqueEntretien: Double?,
    poidsAnimal: Double?,
    poidsMetabolique: Double?,
    matiereSecheKg: Double?
): Double? {
    val seuil = obtenirNutrimentRef(nutriment, niveau) ?: return null
    return if (estNutrimentAnalysisRatio(nutriment)) seuilRapport(nutriment, seuil.quantite, matiereSecheKg)
    else calculerBesoinAbsolu(
        seuil.quantite, seuil.uniteReq, besoinEnergetiqueEntretien, poidsAnimal, poidsMetabolique, matiereSecheKg
    )
}

/** [besoinDuSeuil], mais tout seuil saisi en rapport est comparé tel quel ; null s'il n'est pas fini. */
internal fun ReferenceEv.seuilAbsolu(
    nutriment: Nutrient,
    niveau: Reflevel,
    besoinEnergetiqueEntretien: Double?,
    poidsAnimal: Double?,
    poidsMetabolique: Double?,
    matiereSecheKg: Double?
): Double? {
    val seuil = obtenirNutrimentRef(nutriment, niveau) ?: return null
    val valeur =
        if (seuil.uniteReq == UnitReqEnum.RATIO) seuilRapport(nutriment, seuil.quantite, matiereSecheKg)
        else besoinDuSeuil(
            nutriment, niveau, besoinEnergetiqueEntretien, poidsAnimal, poidsMetabolique, matiereSecheKg
        )
    return valeur?.takeIf { it.isFinite() }
}

/**
 * Convertit une valeur de référence (stockée dans son unité `uniteRef`) vers l'unité des
 * préférences utilisateur `unitePreferences`, en passant par une valeur absolue intermédiaire.
 * Utilisé pour aligner les bornes de référence (MIN/OPTIMIN/OPTIMAX/MAX) sur la même échelle que
 * l'apport affiché dans le bullet graph.
 */
fun convertirVersUnitePreferences(
    valeurRef: Double,
    uniteRef: UnitReqEnum,
    unitePreferences: UnitReqEnum,
    besoinEnergetiqueEntretien: Double?,
    poidsAnimal: Double?,
    poidsMetabolique: Double?,
    matiereSecheKg: Double?
): Double? {
    if (uniteRef == unitePreferences) return valeurRef
    val absolue = calculerBesoinAbsolu(
        valeurRef, uniteRef, besoinEnergetiqueEntretien, poidsAnimal, poidsMetabolique, matiereSecheKg
    ) ?: return null
    return when (unitePreferences) {
        UnitReqEnum.PERKG -> absolue.par(poidsAnimal)
        UnitReqEnum.PERMS -> absolue.par(poidsMetabolique)
        UnitReqEnum.PERKGDM -> absolue.par(matiereSecheKg)
        UnitReqEnum.PERKCAL -> (absolue * 1000.0).par(besoinEnergetiqueEntretien)
        UnitReqEnum.PERKJ -> (absolue * 1000.0).par(besoinEnergetiqueEntretien?.let(::enKj))
        UnitReqEnum.ABSOLUTE -> absolue
        UnitReqEnum.RATIO -> null
    }
}

/** Quotient, null si le diviseur est inconnu ou nul. */
private fun Double.par(diviseur: Double?): Double? = diviseur?.takeIf { it > 0.0 }?.let { this / it }

/** Vrai si l'énergie se juge sur la bande de ±10 % autour du besoin, et non sur un seuil du référentiel. */
fun hasDefaultEnergyReferenceLevels(nutriment: Nutrient, besoinEnergetiqueEntretien: Double?): Boolean =
    nutriment == NutrientMain.ENERGIE && besoinEnergetiqueEntretien != null && besoinEnergetiqueEntretien > 0.0

/** Bornes de cette bande, en part du besoin ; null pour un autre nutriment ou un niveau optimal. */
internal fun partDuBesoinEnergetique(nutriment: Nutrient, niveau: Reflevel, besoin: Double?): Double? = when {
    !hasDefaultEnergyReferenceLevels(nutriment, besoin) -> null
    niveau == Reflevel.MIN -> 0.9
    niveau == Reflevel.MAX -> 1.1
    else -> null
}

/** Bornes de la même bande, en kcal. */
internal fun defaultEnergyNeed(nutrient: Nutrient, level: Reflevel, besoinEnergetiqueEntretien: Double?): Double? =
    partDuBesoinEnergetique(nutrient, level, besoinEnergetiqueEntretien)?.let { besoinEnergetiqueEntretien?.times(it) }

/** Données prêtes à tracer pour un bullet graph (apport + bornes de référence, même échelle). */
data class BulletGraphData(
    val apport: Double,
    val minRef: Double?,
    val optiminRef: Double?,
    val optimaxRef: Double?,
    val maxRef: Double?,
    val maxAxis: Double
) {
    /** Seuils à marquer d'un trait, du minimum au maximum. */
    val seuils: List<Double> get() = listOfNotNull(minRef, optiminRef, optimaxRef, maxRef)

    /** Zones colorées, de zéro au bout de l'axe. */
    fun zones(): List<ZoneRepere> = (listOf(0.0) + seuils + maxAxis).distinct().sorted().zipWithNext { debut, fin ->
        ZoneRepere(
            debut, fin,
            when {
                debut == 0.0 && fin == minRef || debut == maxRef && fin == maxAxis -> NiveauZone.HORS_LIMITES
                debut == (minRef ?: 0.0) && fin == optiminRef -> NiveauZone.HORS_OPTIMUM
                debut == optimaxRef && fin == (maxRef ?: maxAxis) -> NiveauZone.HORS_OPTIMUM
                else -> NiveauZone.OPTIMUM
            }
        )
    }
}

/** Ce que vaut une zone du repère : hors minimum ou maximum, hors de l'optimum seulement, ou à l'optimum. */
enum class NiveauZone { HORS_LIMITES, HORS_OPTIMUM, OPTIMUM }

/** Zone du repère entre deux valeurs de l'axe. */
data class ZoneRepere(val debut: Double, val fin: Double, val niveau: NiveauZone)

/**
 * Données du bullet graph d'un nutriment, pour l'écran (`ReferenceBulletGraph`) et les documents :
 * apport et bornes de référence convertis dans la même unité de préférences, échelle
 * 0..max(valeurs)*1.1. Une borne qui ne se convertit pas (besoin énergétique inconnu) n'est pas
 * tracée : dans son unité d'origine, elle se comparerait à un apport d'une autre unité. Retourne null
 * si rien à tracer (aucune référence, apport non convertible, ou toutes les valeurs à 0).
 */
fun calculerBulletGraphData(
    valeurNutritionnelle: ValeurNutritionnelle,
    reference: ReferenceEv?,
    typeExpressionBesoin: TypeExpressionBesoin?,
    poidsAnimal: Double?,
    poidsMetabolique: Double?,
    besoinEnergetiqueEntretien: Double?,
    besoinEnergetiqueCible: Double?,
    matiereSecheKg: Double?
): BulletGraphData? {
    if (reference == null) return null
    val nutriment = valeurNutritionnelle.nutriment
    val rapport = estNutrimentAnalysisRatio(nutriment)

    fun convertir(valeur: Double, unite: UnitReqEnum): Double? = convertirVersUnitePreferences(
        valeur, unite, (typeExpressionBesoin ?: TypeExpressionBesoin.DEFAULT).unitReqEnum,
        besoinEnergetiqueEntretien, poidsAnimal, poidsMetabolique, matiereSecheKg
    )

    /** Seuil du référentiel ; à défaut, bande de l'énergie, en % du besoin comme l'apport. */
    fun borne(niveau: Reflevel): Double? {
        val seuil = reference.obtenirNutrimentRef(nutriment, niveau)?.takeIf { it.quantite > 0.0 }
        return when {
            seuil == null -> partDuBesoinEnergetique(nutriment, niveau, besoinEnergetiqueCible)?.times(100.0)
            rapport -> seuilRapport(nutriment, seuil.quantite, matiereSecheKg)
            else -> convertir(seuil.quantite, seuil.uniteReq)
        }
    }

    val apport = when {
        besoinEnergetiqueCible != null && hasDefaultEnergyReferenceLevels(nutriment, besoinEnergetiqueCible) ->
            (valeurNutritionnelle.valeur / besoinEnergetiqueCible) * 100.0
        rapport -> valeurNutritionnelle.valeur
        else -> convertir(valeurNutritionnelle.valeur, UnitReqEnum.ABSOLUTE)
    } ?: return null
    val min = borne(Reflevel.MIN)
    val optimin = borne(Reflevel.OPTIMIN)
    val optimax = borne(Reflevel.OPTIMAX)
    val max = borne(Reflevel.MAX)
    val maxAxis = listOfNotNull(apport, min, optimin, optimax, max).max() * 1.1
    return if (maxAxis <= 0.0) null else BulletGraphData(apport, min, optimin, optimax, max, maxAxis)
}

/**
 * Détermine le statut de conformité d'un apport nutritionnel vis-à-vis des références (maladie
 * prioritaire, puis référence principale MIN/MAX/OPTIMIN/OPTIMAX). Retourne null si conforme ou
 * si aucune référence n'est disponible.
 */
fun calculerConformite(
    valeurNutritionnelle: ValeurNutritionnelle,
    referenceUtilisee: ReferenceEv?,
    besoinEnergetiqueEntretien: Double?,
    poidsAnimal: Double?,
    poidsMetabolique: Double?,
    matiereSecheKg: Double?,
    referencesMaladies: List<ReferenceEv> = emptyList(),
    besoinEnergetiqueCible: Double? = besoinEnergetiqueEntretien
): ConformiteResult? {
    val nutriment = valeurNutritionnelle.nutriment

    fun besoin(reference: ReferenceEv, niveau: Reflevel): Double? = reference.besoinDuSeuil(
        nutriment, niveau, besoinEnergetiqueEntretien, poidsAnimal, poidsMetabolique, matiereSecheKg
    )

    for (maladie in referencesMaladies) for (niveau in listOf(Reflevel.MIN, Reflevel.MAX)) {
        if (!niveau.franchi(valeurNutritionnelle.valeur, besoin(maladie, niveau) ?: continue)) continue
        return if (niveau.basse) {
            ConformiteResult(ConformiteStatus.CARENCE_MALADIE, true, translate("conformite.carenceMaladie"))
        } else {
            ConformiteResult(ConformiteStatus.EXCES_MALADIE, true, translate("conformite.excesMaladie"))
        }
    }
    if (referenceUtilisee == null) return null

    // Seuils critiques d'abord : un besoin calculé au-dessus du maximum ne doit pas cacher un excès
    for (niveau in listOf(Reflevel.MIN, Reflevel.MAX, Reflevel.OPTIMIN, Reflevel.OPTIMAX)) {
        val besoin = defaultEnergyNeed(nutriment, niveau, besoinEnergetiqueCible)
            ?: besoin(referenceUtilisee, niveau) ?: continue
        if (!niveau.franchi(valeurNutritionnelle.valeur, besoin)) continue
        return ConformiteResult(
            status = if (niveau.basse) ConformiteStatus.CARENCE else ConformiteStatus.EXCES,
            isCritical = niveau == Reflevel.MIN || niveau == Reflevel.MAX,
            description = when (niveau) {
                Reflevel.MIN -> translate("conformite.carence.minimum")
                Reflevel.MAX -> translate("conformite.exces.maximum")
                Reflevel.OPTIMIN -> translate("conformite.carence.optimum")
                Reflevel.OPTIMAX -> translate("conformite.exces.optimum")
            }
        )
    }
    return null
}

/**
 * Niveau de la borne retenue, dans l'ordre de priorité de l'écran d'analyse (et de ses couleurs) :
 * référence maladie (violet), MIN/MAX (rouge), OPTIMIN/OPTIMAX (bleu).
 */
enum class NiveauBorne { MALADIE, CRITIQUE, OPTIMAL }

/**
 * Position d'un apport par rapport à une borne de référence : [pourcentage] = apport / borne × 100.
 * [horsNorme] = borne non respectée (apport sous un minimum, ou au-dessus d'un maximum).
 */
data class PositionReference(
    val nutriment: Nutrient,
    val pourcentage: Double,
    val niveau: NiveauBorne,
    val horsNorme: Boolean
)

/**
 * Pour chaque nutriment ayant une borne basse (MIN maladie, MIN, OPTIMIN) ou haute (MAX maladie,
 * MAX, OPTIMAX), calcule l'apport en % de la borne retenue. Même priorité que
 * [calculerConformite] : la première borne non respectée dans l'ordre maladie → MIN/MAX →
 * OPTIMIN/OPTIMAX est retenue (la plus contraignante si plusieurs références maladies) ; si toutes
 * sont respectées, la plus proche d'être dépassée. L'énergie est exclue (déjà traitée à part).
 * Rend les positions vis-à-vis des bornes basses, puis des bornes hautes, par étiquette.
 */
fun calculerPositionsReferences(
    valeurs: Collection<ValeurNutritionnelle>,
    referenceUtilisee: ReferenceEv?,
    besoinEnergetiqueEntretien: Double?,
    poidsAnimal: Double?,
    poidsMetabolique: Double?,
    matiereSecheKg: Double?,
    referencesMaladies: List<ReferenceEv> = emptyList()
): Pair<Map<String, PositionReference>, Map<String, PositionReference>> {
    fun position(valeur: ValeurNutritionnelle, critique: Reflevel, optimal: Reflevel): PositionReference? {
        fun pourcentage(reference: ReferenceEv, niveau: Reflevel): Double? = reference.besoinDuSeuil(
            valeur.nutriment, niveau, besoinEnergetiqueEntretien, poidsAnimal, poidsMetabolique, matiereSecheKg
        )?.takeIf { it > 0.0 }?.let { valeur.valeur / it * 100.0 }

        fun horsNorme(pourcentage: Double) = critique.franchi(pourcentage, 100.0)

        // Une borne basse est d'autant plus contraignante que le % est bas, une haute qu'il est haut
        fun plusContraignante(bornes: List<Pair<NiveauBorne, Double>>) =
            if (critique.basse) bornes.minByOrNull { it.second } else bornes.maxByOrNull { it.second }

        val bornes = referencesMaladies.mapNotNull { pourcentage(it, critique) }.map { NiveauBorne.MALADIE to it } +
            listOfNotNull(
                referenceUtilisee?.let { pourcentage(it, critique) }?.let { NiveauBorne.CRITIQUE to it },
                referenceUtilisee?.let { pourcentage(it, optimal) }?.let { NiveauBorne.OPTIMAL to it }
            )
        val depassees = bornes.filter { horsNorme(it.second) }
        val prioritaires = depassees.filter { it.first == depassees.first().first }
        val (niveau, pourcentage) = plusContraignante(prioritaires.ifEmpty { bornes }) ?: return null
        return PositionReference(valeur.nutriment, pourcentage, niveau, horsNorme(pourcentage))
    }

    fun positions(critique: Reflevel, optimal: Reflevel): Map<String, PositionReference> =
        valeurs.filter { it.nutriment != NutrientMain.ENERGIE }
            .mapNotNull { valeur -> position(valeur, critique, optimal)?.let { valeur.nutriment.label to it } }.toMap()

    return positions(Reflevel.MIN, Reflevel.OPTIMIN) to positions(Reflevel.MAX, Reflevel.OPTIMAX)
}

/** Nom traduit d'un nutriment, pour les affichages hors écran d'analyse. */
fun nomTraduitNutriment(nutriment: Nutrient): String =
    if (nutriment is CustomNutrient) nutriment.nameToString() else nutriment.translateEnum()

/**
 * Valeur et unité affichées d'un apport, dans l'expression des besoins choisie. Un diviseur inconnu (poids, besoin
 * d'énergie…) laisse la valeur absolue, et l'unité le dit. Un rapport s'affiche tel quel, à 2 décimales, sans unité.
 */
fun calculerAffichageNutriment(
    valeurNutritionnelle: ValeurNutritionnelle,
    typeExpressionBesoin: TypeExpressionBesoin?,
    poidsMetabolique: Double?,
    poidsAnimal: Double?,
    besoinEnergetiqueEntretien: Double?,
    matiereSecheKg: Double?,
    referenceUtilisee: ReferenceEv? = null
): Pair<String, String> {
    val valeur = valeurNutritionnelle.valeur
    if (estNutrimentAnalysisRatio(valeurNutritionnelle.nutriment)) {
        return GraphFormattingUtils.formatDecimal(valeur, 2) to ""
    }
    val unite = valeurNutritionnelle.unite.symbole

    /** [suffixe] complète l'unité, [absolue] la remplace si [exprimee] est inconnue. */
    fun affichage(exprimee: Double?, suffixe: String, absolue: String): Pair<String, String> =
        GraphFormattingUtils.formatSmartDecimal(exprimee ?: valeur) to
            if (exprimee == null) absolue else unite + suffixe

    return when (typeExpressionBesoin ?: TypeExpressionBesoin.DEFAULT) {
        TypeExpressionBesoin.PAR_KG ->
            affichage(valeur.par(poidsAnimal), "/kg", translate("affichageUnite.parKg", unite))
        TypeExpressionBesoin.PAR_KG_METABOLIQUE -> {
            val puissance = TextUtils.extrairePuissanceEquationBW(referenceUtilisee?.equationBW?.equationScript)
            affichage(
                valeur.par(poidsMetabolique),
                "/kg${TextUtils.toSuperscript(puissance)}",
                translate("affichageUnite.parKgMetabolique", unite, puissance)
            )
        }
        TypeExpressionBesoin.PAR_KCAL -> affichage(
            valeur.par(besoinEnergetiqueEntretien)?.times(1000),
            "/1000 kcal",
            translate("affichageUnite.par1000kcal", unite)
        )
        TypeExpressionBesoin.PAR_KJ -> affichage(
            valeur.par(besoinEnergetiqueEntretien?.let(::enKj))?.times(1000),
            "/1000 kJ",
            translate("affichageUnite.par1000kJ", unite)
        )
        TypeExpressionBesoin.PAR_KG_MS -> affichage(
            valeur.par(matiereSecheKg),
            translate("affichageUnite.kgMatiereSeche"),
            translate("affichageUnite.parKgMatiereSeche", unite)
        )
    }
}

/** Base à laquelle on ramène les apports d'une ration. */
enum class BaseQuantite { CENT_G_RATION, CENT_G_MATIERE_SECHE, MILLE_KCAL, MILLE_KJ }

/**
 * Facteur qui ramène un apport à cette base ; null si le diviseur ([quantite] et [matiereSeche] en g, [energieKcal])
 * est nul. Ne vaut pas pour un rapport ([estNutrimentAnalysisRatio]).
 */
fun BaseQuantite.facteur(quantite: Double, matiereSeche: Double, energieKcal: Double): Double? = when (this) {
    BaseQuantite.CENT_G_RATION -> 100.0.par(quantite)
    BaseQuantite.CENT_G_MATIERE_SECHE -> 100.0.par(matiereSeche)
    BaseQuantite.MILLE_KCAL -> 1000.0.par(energieKcal)
    BaseQuantite.MILLE_KJ -> 1000.0.par(enKj(energieKcal))
}

/** Codes de catégorie, dans l'ordre d'affichage. */
internal val CATEGORIES_NUTRIMENTS = listOf("BASE", "MACRO", "MIN", "VITAM", "LIPID", "AMA", "ANA", "OTHER", "ENERGY")

/** Code de catégorie d'un nutriment ; un nutriment personnel est rangé dans « Autres ». */
fun determinerCategorieNutriment(nutriment: Nutrient): String = when (nutriment) {
    is NutrientMain -> "BASE"
    is NutrientMacro -> "MACRO"
    is NutrientMin -> "MIN"
    is NutrientVitam -> "VITAM"
    is NutrientLipid -> "LIPID"
    is AAEnum -> "AMA"
    is NutrientAnalysis -> "ANA"
    is NutrientEnergy -> "ENERGY"
    else -> "OTHER"
}

/** Titre affiché d'une catégorie, d'après son code. */
fun obtenirTitreCategorie(categorie: String): String =
    (if (categorie == "ENERGY") MainNutrientEnum.ENERGIE else MainNutrientEnum.entries.find { it.name == categorie })
        ?.let(NutrientUtils::getCategoryDisplayName) ?: categorie

/** Ordre d'affichage d'un nutriment : catégorie, puis ordre de déclaration ; les nutriments personnels en dernier. */
fun ordreNutrimentParType(nutriment: Nutrient): Int =
    if (nutriment is Enum<*>) {
        CATEGORIES_NUTRIMENTS.indexOf(determinerCategorieNutriment(nutriment)) * 1000 + nutriment.ordinal
    } else {
        CATEGORIES_NUTRIMENTS.size * 1000
    }

/** Vrai pour un nutriment apporté ; un rapport est toujours montré. */
internal fun ValeurNutritionnelle.aMontrer(): Boolean = estNutrimentAnalysisRatio(nutriment) || valeur > 0.0

/** Valeurs nutritionnelles par code de catégorie, catégories et nutriments dans l'ordre d'affichage. */
fun grouperNutrimentsParCategorie(
    valeursNutritionnelles: Map<String, ValeurNutritionnelle>
): Map<String, List<Pair<String, ValeurNutritionnelle>>> =
    valeursNutritionnelles.toList().sortedBy { (_, valeur) -> ordreNutrimentParType(valeur.nutriment) }
        .groupBy { (_, valeur) -> determinerCategorieNutriment(valeur.nutriment) }
        .toList().sortedBy { (categorie, _) -> CATEGORIES_NUTRIMENTS.indexOf(categorie) }.toMap()

/** Part d'un nutriment dans une somme : sa [quantite] et son [pourcentage]. */
data class PartNutriment(val nutriment: NutrientMain, val quantite: Double, val pourcentage: Double)

/** Constituants qui font la masse d'un aliment ou d'une ration, dans l'ordre du graphique « Composition ». */
val CONSTITUANTS_RATION: List<NutrientMain> = listOf(
    NutrientMain.HUMIDITE, NutrientMain.PROTEINE, NutrientMain.LIPIDE, NutrientMain.ENA, NutrientMain.CENDRE,
    NutrientMain.CELLULOSE
)

/** Part de chaque constituant de la ration, pour l'écran et les documents. */
fun calculerComposition(valeurs: Map<String, ValeurNutritionnelle>): List<PartNutriment> =
    enParts(CONSTITUANTS_RATION.map { it to (valeurs[it.label]?.valeur ?: 0.0).coerceAtLeast(0.0) })

/** Part des protéines, des lipides et de l'ENA dans l'énergie (kcal), pour l'écran et les documents. */
fun calculerOrigineEnergetique(valeurs: Map<String, ValeurNutritionnelle>): List<PartNutriment> = enParts(
    COEFFICIENTS_ENERGIE.mapNotNull { coefficient ->
        valeurs[coefficient.nutriment.label]?.let {
            coefficient.nutriment to coefficient.energie(it.valeur - it.industrielle, it.industrielle)
        }
    }
)

/** Part de chaque quantité dans leur somme ; les quantités nulles sont omises. */
private fun enParts(quantites: List<Pair<NutrientMain, Double>>): List<PartNutriment> {
    val total = quantites.sumOf { it.second }
    if (total <= 0.0) return emptyList()
    return quantites.filter { it.second > 0 }
        .map { (nutriment, quantite) -> PartNutriment(nutriment, quantite, (quantite / total) * 100.0) }
}

/** Apport absolu d'un ingrédient de la ration en un nutriment. */
suspend fun calculerContributionIngredient(
    alimentRation: AlimentRation,
    nutriment: Nutrient,
    reference: ReferenceEv?,
    equations: EquationSource?
): Double = when {
    alimentRation.quantite <= 0.0 -> 0.0
    nutriment == NutrientMain.ENERGIE -> alimentRation.getEnergie(reference, equations)
    else -> alimentRation.apport(
        nutriment, alimentRation.getNutrientWithComplementary(nutriment, equations, reference)
    )
}

/** Apport d'un ingrédient, par son [index] dans la ration (qui donne aussi sa couleur). */
data class ContributionIngredient(val index: Int, val contribution: Double)

/**
 * Apports non nuls des ingrédients en un nutriment, dans l'ordre de la ration. Vide pour un rapport, qui n'est pas une
 * somme.
 */
suspend fun calculerContributionsIngredients(
    ration: Ration,
    nutriment: Nutrient,
    reference: ReferenceEv?,
    equations: EquationSource?
): List<ContributionIngredient> {
    if (estNutrimentAnalysisRatio(nutriment)) return emptyList()
    return ration.alimentMutableList
        .mapIndexed { index, ligne ->
            val apport = calculerContributionIngredient(ligne, nutriment, reference, equations)
            ContributionIngredient(index, apport)
        }
        .filter { it.contribution > 0.0 }
}
