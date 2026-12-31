package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.nombreLisible
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Localization.virguleDecimale
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round

/*
 * Seuils d'un référentiel réécrits dans une autre unité, pour un adulte à l'entretien (K = 1) qui mange exactement son
 * besoin d'énergie. Ce que mange l'animal relie les unités : son besoin (équation du référentiel) donne les kcal, la
 * densité de l'aliment en tire les kg de matière sèche. Un seuil passe par sa valeur par jour, comme dans l'analyse.
 */

/**
 * Adulte proposé pour une espèce : poids (kg) et énergie de l'aliment (kcal par kg de matière sèche, digestible chez le
 * lapin et le cheval, métabolisable chez le chien et le chat). Densités : celles pour lesquelles les recommandations
 * sont publiées. Chien et chat, 4 kcal/g (FEDIAF 2025) ; lapin, 10 MJ/kg à 12 % d'humidité (FEDIAF 2025) ; cheval,
 * 16,65 Mcal dans 10 kg pour 500 kg (NRC 2007, tableau 16-3 : besoin moyen, matière sèche égale à 2 % du poids).
 */
enum class AdulteDeReference(val espece: Espece, val poids: Double, val kcalParKgMs: Double) {
    CHIEN(Espece.CHIEN, 10.0, 4000.0),
    CHAT(Espece.CHAT, 4.0, 4000.0),
    LAPIN(Espece.LAPIN, 2.0, 2716.0),
    CHEVAL(Espece.CHEVAL, 500.0, 1665.0);

    companion object {
        /** Adulte de cette espèce, null si aucun n'est proposé. */
        fun de(espece: Espece): AdulteDeReference? = entries.firstOrNull { it.espece == espece }
    }
}

/** Unités dans lesquelles un seuil peut être réécrit. */
val UNITES_DE_CONVERSION: List<UnitReqEnum> =
    listOf(UnitReqEnum.PERKCAL, UnitReqEnum.PERKJ, UnitReqEnum.PERKG, UnitReqEnum.PERMS, UnitReqEnum.PERKGDM)

/** Ce que choisit l'utilisateur ; [sources] : les seuils à réécrire, selon leur unité actuelle. */
data class SaisieConversion(
    val vers: UnitReqEnum,
    val sources: Set<UnitReqEnum>,
    val poids: Double?,
    val kcalParKgMs: Double?,
    /** Variables des équations d'énergie, par nom court (« ACT »). */
    val variables: Map<String, Double> = emptyMap()
)

/** Seuil avant sa conversion, et [valeur] qu'il prend dans la nouvelle unité. */
data class SeuilConverti(
    val nutriment: Nutrient,
    val niveau: Reflevel,
    val avant: ReferenceEv.Nut4Ref,
    val valeur: Double
)

/** Ce que donnerait une conversion, ou ce qui l'empêche. */
data class ApercuConversion(
    /** kcal par jour. */
    val besoin: Double? = null,
    val matiereSecheKg: Double? = null,
    val lignes: List<SeuilConverti> = emptyList(),
    /** Les valeurs obtenues ne sont justes que pour ce poids. */
    val dependDuPoids: Boolean = false,
    /** Ce qui empêche la conversion ; null si elle est possible. */
    val probleme: String? = null
)

/** Seuils du référentiel qu'une conversion peut réécrire : ni énergie, ni rapport entre deux nutriments. */
fun ReferenceEv.seuilsConvertibles(): List<ReferenceEv.Nut4Ref> =
    listOf(getRefMapMin(), getRefMapOMin(), getRefMapOMax(), getRefMapMax()).flatMap { it.values }.filter {
        it.nutrient != NutrientMain.ENERGIE && it.uniteReq != UnitReqEnum.RATIO &&
            !estNutrimentAnalysisRatio(it.nutrient)
    }

/** Pour un adulte à l'entretien, son poids adulte et son poids idéal sont son poids. */
private val poidsDeLAdulte = listOf(VariableKind.AdultWeight, VariableKind.iBW)

/** Variables à saisir pour connaître le besoin d'énergie de l'adulte (activité, distance…). */
fun ReferenceEv.variablesDeConversion(): List<VariableKind> =
    listOfNotNull(equationBW, equationBEE)
        .flatMap { CalculMetabolique.variablesManquantes(it.equationScript, emptySet()) }
        .mapNotNull(VariableKind::parNom).distinct().sorted()
        .filter { it !in BesoinsCalcules.calculees && it !in poidsDeLAdulte }

/** Valeurs que donnerait la conversion, sans rien changer au référentiel. */
fun ReferenceEv.apercuConversion(saisie: SaisieConversion): ApercuConversion {
    fun impossible(cle: String, vararg valeurs: String) =
        ApercuConversion(probleme = translate("conversion.probleme.$cle", *valeurs))

    fun variables(poids: Double) =
        variablesSupplementaires(saisie.variables + poidsDeLAdulte.associate { it.label to poids })

    val poids = saisie.poids?.takeIf { it > 0.0 } ?: return impossible("poids")
    val absentes = BesoinsCalcules.energieNonCalculee(this, poids, variables(poids), entretien = true)
        .flatMap { it.manquantes }
        .map { nom -> VariableKind.parNom(nom)?.let { translate("variable.nom.${it.name}") } ?: nom }.distinct()
    if (absentes.isNotEmpty()) return impossible("variables", absentes.joinToString())
    val aConvertir = seuilsConvertibles().filter { it.uniteReq in saisie.sources && it.uniteReq != saisie.vers }
    val unites = aConvertir.map { it.uniteReq }.toSet() + saisie.vers

    /** Besoin (kcal), matière sèche (kg) et seuils pour ce poids ; seuils null si une grandeur nécessaire manque. */
    fun pour(kg: Double): Triple<Double?, Double?, List<Double>?> {
        val besoin = CalculMetabolique.besoinEnergetiqueStandard(kg, this, variables(kg))?.takeIf { it > 0.0 }
        val metabolique = CalculMetabolique.poidsMetabolique(kg, this, variables(kg))?.takeIf { it > 0.0 }
        val sec = saisie.kcalParKgMs?.takeIf { it > 0.0 }?.let { densite -> besoin?.div(densite) }
        val valeurs = aConvertir.mapNotNull {
            convertirVersUnitePreferences(it.quantite, it.uniteReq, saisie.vers, besoin, kg, metabolique, sec)
                ?.takeIf(Double::isFinite)
        }
        return Triple(besoin, sec, valeurs.takeIf { it.size == aConvertir.size })
    }

    val (besoin, sec, valeurs) = pour(poids)
    if (besoin == null && unites.any { it.isEnergieBased() || it == UnitReqEnum.PERKGDM }) return impossible("energie")
    if (sec == null && UnitReqEnum.PERKGDM in unites) return impossible("densite").copy(besoin = besoin)
    if (valeurs == null) return impossible("poidsMetabolique").copy(besoin = besoin, matiereSecheKg = sec)
    val auDouble = pour(2 * poids).third
    return ApercuConversion(
        besoin = besoin,
        matiereSecheKg = sec,
        lignes = aConvertir.zip(valeurs) { seuil, valeur ->
            SeuilConverti(seuil.nutrient, seuil.niveauRelatif, seuil, arrondirSignificatif(valeur))
        },
        dependDuPoids = auDouble == null || valeurs.zip(auDouble).any { (a, b) -> abs(a - b) > 1e-6 * abs(a) }
    )
}

/** Réécrit les seuils de l'aperçu ; unité physique et référence bibliographique gardées. */
fun ReferenceEv.appliquerConversion(apercu: ApercuConversion, vers: UnitReqEnum) =
    apercu.lignes.forEach {
        definirNutriment(it.valeur, it.nutriment, it.niveau, vers, it.avant.biblio, it.avant.unite)
    }

/** Quatre chiffres significatifs : assez pour un besoin, et lisible dans l'éditeur. */
internal fun arrondirSignificatif(valeur: Double, chiffres: Int = 4): Double {
    if (valeur == 0.0 || !valeur.isFinite()) return valeur
    val decimales = chiffres - 1 - floor(log10(abs(valeur))).toInt()
    val facteur = 10.0.pow(abs(decimales))
    return if (decimales >= 0) round(valeur * facteur) / facteur else round(valeur / facteur) * facteur
}

/** Teneur à lire, sans exposant ni zéro inutile : « 0,00045 » en français. */
internal fun texteSeuil(valeur: Double): String {
    if (valeur == 0.0 || !valeur.isFinite()) return nombreLisible(valeur)
    val decimales = (3 - floor(log10(abs(valeur))).toInt()).coerceIn(0, 10)
    return virguleDecimale(nombreCourt(valeur, decimales))
}

/** Ce que la conversion a supposé, ajouté à la description du référentiel : la valeur publiée reste retrouvable. */
fun texteConversion(saisie: SaisieConversion, apercu: ApercuConversion): String {
    val sources = apercu.lignes.map { it.avant.uniteReq }.distinct()
    val phrase = translate(
        "conversion.trace", sources.joinToString { it.translateEnum() }, saisie.vers.translateEnum(),
        nombreLisible(saisie.poids ?: 0.0), texteEntier(apercu.besoin)
    )
    val densite = saisie.kcalParKgMs?.takeIf { UnitReqEnum.PERKGDM in sources + saisie.vers } ?: return phrase
    return phrase + " " + translate("conversion.traceDensite", texteEntier(densite))
}

/** Nombre sans décimale ; « ? » s'il est inconnu. */
internal fun texteEntier(valeur: Double?): String =
    valeur?.let { GraphFormattingUtils.formatDecimal(it, 0) } ?: "?"
