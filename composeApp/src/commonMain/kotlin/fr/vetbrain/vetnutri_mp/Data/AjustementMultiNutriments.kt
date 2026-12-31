package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMin
import fr.vetbrain.vetnutri_mp.Enumer.NutrientOther
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.TextUtils
import fr.vetbrain.vetnutri_mp.Utils.arrondirA
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlin.math.abs
import kotlin.math.round

/*
 * Ajustement multi-nutriments d'une ration : chaque nutriment choisi est couvert à son tour, puis l'énergie. Sans
 * interface ; [adjustRationByConstraints] fait le même travail en respectant toutes les bornes à la fois.
 */

/** Manque (dans l'unité du nutriment, ou en kcal) en dessous duquel un besoin est tenu pour couvert. */
private const val MANQUE_NEGLIGEABLE = 0.01

private const val ESSAIS_RAPPORT_CA_P = 10

/** Marge prise sur la quantité qui donne tout juste le rapport Ca:P demandé. */
private const val MARGE_RAPPORT_CA_P = 1.2

/** Groupes de nutriments, dans l'ordre où ils sont ajustés : la base de la ration d'abord. */
private val GROUPES_AJUSTES: List<List<Nutrient>> = listOf(
    NutrientMain.entries, NutrientMacro.entries, NutrientMin.entries, NutrientVitam.entries, NutrientLipid.entries,
    AAEnum.entries, NutrientOther.entries
)

/** Rôle d'un aliment dans l'ajustement : [selectedNutrient] est l'étiquette du nutriment qu'il doit couvrir. */
data class AlimentAdjustmentData(
    val alimentRation: AlimentRation,
    val selectedNutrient: String? = null,
    val isLocked: Boolean = false,
    /** Peut compléter l'énergie quand aucun aliment n'est choisi pour elle. */
    val isEnergyAdjustable: Boolean = true
)

/** La cellulose est ajustée à un objectif clinique de cinq fois le besoin de référence. */
internal fun adjustmentNeedMultiplier(nutrient: Nutrient): Double =
    if (nutrient == NutrientMain.CELLULOSE) 5.0 else 1.0

/** Résultat d'un ajustement de ration. */
data class RationAdjustmentResult(
    val success: Boolean,
    val message: String,
    val adjustedAliments: List<AlimentRation>? = null
)

/** Même résultat, les contraintes en cause énumérées dans le message. */
internal fun ConstraintAdjustmentResult.toRationAdjustmentResult(): RationAdjustmentResult = RationAdjustmentResult(
    success = success,
    message = (listOf(message) + violatedConstraints.map { "• ${it.libelle}" }).joinToString("\n"),
    adjustedAliments = adjustedAliments
)

/**
 * Étiquette du nutriment qu'un aliment devrait couvrir, d'après sa composition rapportée à la matière sèche ; null sans
 * aliment. Un nutriment sans seuil dans le référentiel n'est jamais proposé, l'énergie l'est à défaut.
 */
fun suggestDefaultTargetNutrient(alimentRation: AlimentRation, referenceUtilisee: ReferenceEv): String? {
    val aliment = alimentRation.aliment ?: return null
    fun teneur(nutriment: Nutrient): Double = aliment.valMap[nutriment]?.value ?: 0.0
    val matiereSeche = 100.0 - teneur(NutrientMain.HUMIDITE).coerceIn(0.0, 99.9)
    fun surSec(nutriment: Nutrient): Double = (100.0 * teneur(nutriment)) / matiereSeche
    fun aUnSeuil(nutriment: Nutrient): Boolean =
        Reflevel.entries.any { referenceUtilisee.contientNutriment(nutriment, it) }

    val lipides = surSec(NutrientMain.LIPIDE)
    val cible = when {
        // Le sel ne doit jamais servir de source d'énergie
        surSec(NutrientMacro.NA) > 20.0 && aUnSeuil(NutrientMacro.NA) -> NutrientMacro.NA
        aliment.typeAliment == FoodKind.COMPLET -> NutrientMain.ENERGIE
        // Le calcium lui-même, et non les cendres : un légume en conserve en a beaucoup sans être une source minérale
        surSec(NutrientMacro.CAL) >= 5.0 && aUnSeuil(NutrientMacro.CAL) -> NutrientMacro.CAL
        surSec(NutrientMain.PROTEINE) > 30.0 && aUnSeuil(NutrientMain.PROTEINE) -> NutrientMain.PROTEINE
        lipides > 30.0 && surSec(NutrientLipid.O6) > 15.0 && aUnSeuil(NutrientLipid.O6) -> NutrientLipid.O6
        lipides > 30.0 && teneur(NutrientLipid.EPADHA) > 0.0 && aUnSeuil(NutrientLipid.EPADHA) -> NutrientLipid.EPADHA
        lipides > 40.0 && aUnSeuil(NutrientMain.LIPIDE) -> NutrientMain.LIPIDE
        surSec(NutrientMain.CELLULOSE) > 20.0 && aUnSeuil(NutrientMain.CELLULOSE) -> NutrientMain.CELLULOSE
        else -> NutrientMain.ENERGIE
    }
    return cible.label
}

/** Rôle de chaque aliment de la ration avant tout réglage : couvrir le nutriment que sa composition suggère. */
fun rolesProposes(ration: Ration, reference: ReferenceEv): List<AlimentAdjustmentData> =
    ration.alimentMutableList.map { AlimentAdjustmentData(it, suggestDefaultTargetNutrient(it, reference)) }

/**
 * Nutriments qu'un aliment peut couvrir : ceux qu'il contient et qui ont un seuil, dans l'ordre d'ajustement, puis
 * l'énergie, toujours proposée.
 */
internal fun nutrimentsAjustables(aliment: AlimentEv, reference: ReferenceEv): List<Nutrient> {
    val disponibles = aliment.valMap.filter { (nutriment, teneur) ->
        teneur.value > 0 && Reflevel.entries.any { reference.contientNutriment(nutriment, it) }
    }.keys - NutrientMain.ENERGIE
    return dansLOrdreDAjustement { it in disponibles } + NutrientMain.ENERGIE
}

/**
 * Pourquoi une ration ne peut pas être ajustée, null si elle peut l'être : sans besoin énergétique (une
 * variable de l'animal n'est pas saisie), l'ajustement ramènerait tous les aliments à 0 g.
 */
fun raisonAjustementImpossible(
    besoinEnergetiqueTotal: Double?,
    besoinEnergetiqueStandard: Double?,
    references: List<ReferenceEv>
): String? {
    if ((besoinEnergetiqueTotal ?: 0.0) > 0.0 && (besoinEnergetiqueStandard ?: 0.0) > 0.0) return null
    return listOfNotNull(
        translate("ajustement.besoinInconnu"), references.distinctBy { it.uuid }.texteBesoinsNonCalcules()
    ).joinToString(" ")
}

/** Nutriments à [garder], par groupe d'ajustement, puis par étiquette. */
private fun dansLOrdreDAjustement(garder: (Nutrient) -> Boolean): List<Nutrient> =
    GROUPES_AJUSTES.flatMap { groupe -> groupe.filter(garder).sortedBy { it.label } }

/** Nutriments choisis pour les aliments, sans l'énergie, dans l'ordre d'ajustement. */
private fun nutrimentsChoisis(aliments: List<AlimentAdjustmentData>): List<Nutrient> {
    val choisis = aliments.mapNotNull { it.selectedNutrient }.toSet() - NutrientMain.ENERGIE.label
    return dansLOrdreDAjustement { it.label in choisis }
}

/** Seuil à couvrir : au niveau choisi par l'utilisateur, sinon la borne basse. */
private fun ReferenceEv.seuilVise(nutriment: Nutrient, niveaux: Map<String, Reflevel>): ReferenceEv.Nut4Ref? =
    seuilChoisi(nutriment, niveaux) ?: seuilBas(nutriment)

private fun List<AlimentAdjustmentData>.choisisPour(nutriment: Nutrient): List<AlimentAdjustmentData> =
    filter { it.selectedNutrient == nutriment.label }

/**
 * Ajuste la ration : les aliments non verrouillés partent de 0 g et couvrent chacun le nutriment choisi pour lui.
 * [pourcentageEnergieAlimentsComplets] (0 à 100) fixe d'abord la part du besoin énergétique des aliments complets.
 * [niveaux] : par étiquette de nutriment, niveau du référentiel à viser au lieu de [niveauVise].
 */
suspend fun calculerAjustement(
    ration: Ration,
    adjustmentData: List<AlimentAdjustmentData>,
    referenceUtilisee: ReferenceEv,
    besoinEnergetiqueTotal: Double,
    besoinEnergetiqueStandard: Double,
    poidsAnimal: Double?,
    poidsMetabolique: Double?,
    equations: EquationSource?,
    pourcentageEnergieAlimentsComplets: Double? = null,
    niveaux: Map<String, Reflevel> = emptyMap()
): RationAdjustmentResult {
    if (!(besoinEnergetiqueTotal > 0.0)) return echecAjustement(translate("ajustement.besoinInconnu"))

    suspend fun essai(matiereSecheKg: Double?) = calculerAjustementPourMatiereSeche(
        ration, adjustmentData, referenceUtilisee, besoinEnergetiqueTotal, besoinEnergetiqueStandard,
        poidsAnimal, poidsMetabolique, matiereSecheKg, equations, pourcentageEnergieAlimentsComplets, niveaux
    )

    val libres = adjustmentData.filter { !it.isLocked }
    val energieChoisie = libres.choisisPour(NutrientMain.ENERGIE).isNotEmpty()
    val cibles = nutrimentsChoisis(libres) + listOfNotNull(NutrientMain.ENERGIE.takeIf { energieChoisie })
    if (cibles.none { referenceUtilisee.seuilVise(it, niveaux)?.uniteReq == UnitReqEnum.PERKGDM }) return essai(null)

    // Une cible par kg de matière sèche dépend des quantités qu'elle sert à calculer
    val tous = ration.alimentMutableList.mapTo(mutableListOf()) { it.copy(quantite = 100.0) }
    listOf(referenceUtilisee).texteMatiereSecheInconnue(ration.copy(alimentMutableList = tous))
        ?.let { return echecAjustement(it) }
    val depart = ration.matiereSecheKg() ?: 0.0
    if (!energieChoisie && pourcentageEnergieAlimentsComplets == null) return essai(depart)
    return stabiliserMatiereSeche(depart, { kg ->
        val resultat = essai(kg)
        resultat to resultat.adjustedAliments.orEmpty().energie(referenceUtilisee, equations)
    }) { (resultat, energie) ->
        // Énergie largement dépassée : cible hors de portée de ces aliments, les quantités monteraient sans fin
        if (energie > 1.5 * besoinEnergetiqueTotal) null else resultat.adjustedAliments?.matiereSecheKg()
    }.first
}

/** Amène l'énergie de la ration à [besoin] sans changer les proportions ; quantités arrondies au gramme. */
suspend fun ajusterEnergieAProportions(
    ration: Ration,
    reference: ReferenceEv,
    besoin: Double,
    equations: EquationSource?
): RationAdjustmentResult = try {
    val energie = ration.alimentMutableList.energie(reference, equations)
    if (energie <= 0.0) echecAjustement(translate(LocalizationKeys.AnalNut.ENERGY_NULL_ERROR))
    else {
        val facteur = besoin / energie
        RationAdjustmentResult(
            success = true,
            message = translate(LocalizationKeys.AnalNut.ADJUST_ENERGY_SUCCESS, TextUtils.formatDecimal(facteur, 3)),
            adjustedAliments = ration.alimentMutableList.map {
                it.copy(quantite = round(it.quantite * facteur).coerceAtLeast(0.0))
            }
        )
    }
} catch (e: Exception) {
    e.rethrowIfCancellation()
    echecAjustement("${translate(LocalizationKeys.AnalNut.ADJUST_FAIL)}: ${e.messageLisible()}")
}

private fun echecAjustement(message: String) = RationAdjustmentResult(success = false, message = message)

private suspend fun List<AlimentRation>.energie(reference: ReferenceEv, equations: EquationSource?): Double =
    sumOf { it.getEnergie(reference, equations) }

private suspend fun calculerAjustementPourMatiereSeche(
    ration: Ration,
    adjustmentData: List<AlimentAdjustmentData>,
    referenceUtilisee: ReferenceEv,
    besoinEnergetiqueTotal: Double,
    besoinEnergetiqueStandard: Double,
    poidsAnimal: Double?,
    poidsMetabolique: Double?,
    matiereSecheKg: Double?,
    equations: EquationSource?,
    pourcentageEnergieAlimentsComplets: Double?,
    niveaux: Map<String, Reflevel>
): RationAdjustmentResult {
    try {
        val verrouilles = adjustmentData.filter { it.isLocked }.map { it.alimentRation.uuid }.toSet()
        val lignes = ration.alimentMutableList
            .mapTo(mutableListOf()) { if (it.uuid in verrouilles) it else it.copy(quantite = 0.0) }
        // Une part fixe demande les quantités exactes, un arrondi s'en écarterait
        val arrondir = pourcentageEnergieAlimentsComplets == null
        val ajustement = AjustementEnCours(lignes, referenceUtilisee, equations, arrondir)

        pourcentageEnergieAlimentsComplets?.let {
            ajustement.fixerComplets(energieDesComplets(it, besoinEnergetiqueTotal), verrouilles)
        }
        // Les étapes suivantes ne doivent plus modifier les aliments complets
        val restants =
            adjustmentData.filter { arrondir || it.alimentRation.aliment?.typeAliment != FoodKind.COMPLET }
        val libres = restants.filter { !it.isLocked }

        var nutrimentsAjustes = 0
        for (nutriment in nutrimentsChoisis(libres)) {
            val seuil = referenceUtilisee.seuilVise(nutriment, niveaux)?.takeIf { it.quantite > 0.0 } ?: continue
            val besoin = adjustmentNeedMultiplier(nutriment) *
                computeAbsoluteNeed(seuil, poidsAnimal, poidsMetabolique, besoinEnergetiqueStandard, matiereSecheKg)
            if (besoin <= 0) continue
            val manque = besoin - lignes.sumOf { it.apport(nutriment) }
            ajustement.couvrir(nutriment, manque, libres.choisisPour(nutriment))?.let { return echecAjustement(it) }
            nutrimentsAjustes++
        }

        val energieDemandee = restants.any { it.selectedNutrient != null } &&
            (restants.choisisPour(NutrientMain.ENERGIE).isNotEmpty() || restants.any { it.isEnergyAdjustable })
        if (energieDemandee || !arrondir) {
            // Un aliment choisi pour l'énergie dispense les autres d'en apporter
            val sources = libres.choisisPour(NutrientMain.ENERGIE).ifEmpty { libres.filter { it.isEnergyAdjustable } }
            val apport = lignes.filter { it.quantite > 0.01 }.energie(referenceUtilisee, equations)
            ajustement.couvrir(NutrientMain.ENERGIE, besoinEnergetiqueTotal - apport, sources)
                ?.let { return echecAjustement("${translate(LocalizationKeys.AnalNut.ADJUST_FAIL)}: $it") }
            nutrimentsAjustes++
        }
        ajustement.releverRapportCaP(libres.choisisPour(NutrientMacro.CAL))

        if (!arrondir) {
            val ecart = lignes.energie(referenceUtilisee, equations) - besoinEnergetiqueTotal
            require(abs(ecart) <= MANQUE_NEGLIGEABLE) { translate("ajustement.besoinInaccessible") }
        }
        return RationAdjustmentResult(
            success = true,
            message = translate("analnut.success.sequential_adjust", nutrimentsAjustes.toString()),
            adjustedAliments = lignes.map {
                if (!arrondir || it.uuid in verrouilles) it
                else it.copy(quantite = arrondirQuantiteSelonRegles(it.aliment, it.quantite))
            }
        )
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        return echecAjustement(translate("analnut.error.sequential_adjust", e.messageLisible()))
    }
}

/** Ration en cours d'ajustement : [lignes] est complétée sur place, nutriment après nutriment. */
private class AjustementEnCours(
    private val lignes: MutableList<AlimentRation>,
    private val reference: ReferenceEv,
    private val equations: EquationSource?,
    private val arrondir: Boolean
) {
    /** Partage [energie] (kcal) entre les aliments complets, à parts égales, en comptant ceux qui sont verrouillés. */
    suspend fun fixerComplets(energie: Double, verrouilles: Set<String>) {
        val (fixes, libres) = lignes.indices.filter { lignes[it].aliment?.typeAliment == FoodKind.COMPLET }
            .partition { lignes[it].uuid in verrouilles }
        val densites = libres.associateWith { energieParGramme(lignes[it].aliment, reference, equations) }
            .filterValues { it > 0.0 }
        val reste = energie - fixes.map { lignes[it] }.energie(reference, equations)
        require(reste >= -1e-6) { translate("ajustement.completsTropVerrouilles") }
        require(reste <= 1e-6 || densites.isNotEmpty()) { translate("ajustement.aucunComplet") }
        for ((index, densite) in densites) {
            lignes[index] = lignes[index].copy(quantite = reste.coerceAtLeast(0.0) / densites.size / densite)
        }
    }

    /**
     * Répartit le [manque] d'un nutriment entre [aliments], du plus riche au moins riche, à parts égales de ce qui
     * reste à couvrir. Rend le message d'échec, null si le besoin est couvert.
     */
    suspend fun couvrir(nutriment: Nutrient, manque: Double, aliments: List<AlimentAdjustmentData>): String? {
        if (manque <= MANQUE_NEGLIGEABLE) return null
        val energie = nutriment == NutrientMain.ENERGIE

        /** Teneur d'un aliment, par gramme pour l'énergie et pour 100 g sinon. */
        suspend fun teneur(aliment: AlimentEv?): Double =
            if (energie) energieParGramme(aliment, reference, equations)
            else teneurPour100g(aliment, nutriment)

        val riches = aliments.map { it.alimentRation.uuid to teneur(it.alimentRation.aliment) }
            .filter { (_, teneur) -> teneur > 0.0 }
        if (riches.isEmpty()) return translate(LocalizationKeys.AnalNut.NO_FOOD_FOR_NUTRIENT, nutriment.label)
        val sources = riches.map { (uuid, teneur) -> lignes.indexOfFirst { it.uuid == uuid } to teneur }
            .filter { (index, _) -> index >= 0 }.sortedByDescending { (_, teneur) -> teneur }
        if (sources.isEmpty()) return translate(LocalizationKeys.AnalNut.NO_CONTRIBUTION_POSSIBLE, nutriment.label)

        var reste = manque
        var ajoute = 0.0
        for ((rang, source) in sources.withIndex()) {
            if (reste <= MANQUE_NEGLIGEABLE) break
            val (index, teneur) = source
            val parts = sources.size - rang
            val quantite = if (energie) reste / teneur / parts else (reste * 100.0) / (teneur * parts)
            val ligne = lignes[index]
            val nouvelle = ligne.quantite + quantite
            lignes[index] = ligne.copy(
                quantite = if (arrondir) arrondirQuantiteSelonRegles(ligne.aliment, nouvelle) else nouvelle
            )
            val apport =
                if (energie) ligne.copy(quantite = quantite).getEnergie(reference, equations)
                else (teneur * quantite) / 100.0
            reste -= apport
            ajoute += apport
        }
        if (reste <= MANQUE_NEGLIGEABLE) return null
        return translate(
            LocalizationKeys.AnalNut.IMPOSSIBLE_COVERAGE, nutriment.label, TextUtils.formatDecimal(reste, 2),
            TextUtils.formatDecimal(ajoute, 2)
        )
    }

    /** Augmente les [sources] de calcium tant que le rapport Ca:P de la ration est sous le seuil bas du référentiel. */
    suspend fun releverRapportCaP(sources: List<AlimentAdjustmentData>) {
        val indices = sources.map { source -> lignes.indexOfFirst { it.uuid == source.alimentRation.uuid } }
            .filter { it >= 0 }
        if (indices.isEmpty()) return
        val rapport = reference.seuilBas(NutrientAnalysis.PCa)?.quantite?.takeIf { it > 0 } ?: 1.0

        suspend fun teneur(ligne: AlimentRation, nutriment: Nutrient): Double =
            ligne.getNutrientWithComplementary(nutriment, equations, reference) ?: 0.0

        repeat(ESSAIS_RAPPORT_CA_P) {
            val calcium = lignes.apportTotal(NutrientMacro.CAL, equations, reference)
            val phosphore = lignes.apportTotal(NutrientMacro.PHOS, equations, reference)
            if (phosphore <= 0.0 || calcium / phosphore >= rapport) return
            for (index in indices) {
                val ligne = lignes[index]
                val ca = teneur(ligne, NutrientMacro.CAL)
                val p = teneur(ligne, NutrientMacro.PHOS)
                val calciumAutres = calcium - (ca * ligne.quantite) / 100.0
                val phosphoreAutres = phosphore - (p * ligne.quantite) / 100.0
                val quantite = MARGE_RAPPORT_CA_P * (rapport * phosphoreAutres - calciumAutres) /
                    ((ca - rapport * p) / 100.0)
                // Un aliment qui a juste le rapport demandé, ou ni calcium ni phosphore, ne le change pas
                if (!quantite.isFinite()) continue
                lignes[index] = ligne.copy(quantite = arrondirA(quantite, 2).coerceAtLeast(0.0))
            }
        }
    }
}
