package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Utils.LinearProgrammingSolver
import fr.vetbrain.vetnutri_mp.Utils.LpConstraint
import fr.vetbrain.vetnutri_mp.Utils.LpConstraintSense
import fr.vetbrain.vetnutri_mp.Utils.LpModel
import fr.vetbrain.vetnutri_mp.Utils.LpSolution
import fr.vetbrain.vetnutri_mp.Utils.LpVariable
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation

/**
 * Besoin par jour d'un seuil ([ReferenceEv.Nut4Ref]), dans l'unité du nutriment, celle des teneurs des
 * aliments : un besoin en mg se compare à des teneurs en mg. Partagé par les deux ajustements. Sans [matiereSecheKg],
 * un seuil par kg de matière sèche vaut 0 : l'appelant l'a écarté, ou le traite comme un rapport.
 */
fun computeAbsoluteNeed(
    nutrimentRef: ReferenceEv.Nut4Ref,
    poidsAnimal: Double?,
    poidsMetabolique: Double?,
    besoinEnergetiqueReference: Double,
    matiereSecheKg: Double?
): Double {
    val quantite = quantiteDansLUniteDuNutriment(nutrimentRef)
    return when (nutrimentRef.uniteReq) {
        UnitReqEnum.PERKG -> quantite * (poidsAnimal ?: 0.0)
        UnitReqEnum.PERMS -> quantite * (poidsMetabolique ?: 0.0)
        UnitReqEnum.PERKCAL -> quantite / 1000.0 * besoinEnergetiqueReference
        UnitReqEnum.PERKJ -> quantite / 1000.0 * besoinEnergetiqueReference * UnitReqEnum.KCAL_TO_KJ_FACTOR
        UnitReqEnum.PERKGDM -> quantite * (matiereSecheKg ?: 0.0)
        UnitReqEnum.ABSOLUTE, UnitReqEnum.RATIO -> quantite
    }
}

/** Quantité du seuil dans l'unité du nutriment. */
private fun quantiteDansLUniteDuNutriment(nutrimentRef: ReferenceEv.Nut4Ref): Double =
    nutrimentRef.quantite * facteurDeConversion(nutrimentRef.unite, nutrimentRef.nutrient.ue)

/** D'une unité à l'autre d'une même famille (mg vers g) ; 1 pour la même unité, ou sans rapport connu. */
private fun facteurDeConversion(de: UnitEnum, vers: UnitEnum): Double =
    if (de == vers || de.getIDFamily() != vers.getIDFamily() || vers.conv == 0.0) 1.0 else de.conv / vers.conv

/** Seuil d'un nutriment au niveau optimal s'il est fixé, sinon au niveau critique, même nul. */
private fun ReferenceEv.seuil(nutriment: Nutrient, optimal: Reflevel, critique: Reflevel): ReferenceEv.Nut4Ref? =
    obtenirNutrimentRef(nutriment, optimal)?.takeIf { it.quantite > 0.0 } ?: obtenirNutrimentRef(nutriment, critique)

/** Borne basse d'un nutriment, que visent les deux ajustements : l'optimum, ou le minimum à défaut. */
internal fun ReferenceEv.seuilBas(nutriment: Nutrient): ReferenceEv.Nut4Ref? =
    seuil(nutriment, Reflevel.OPTIMIN, Reflevel.MIN)

private fun ReferenceEv.seuilHaut(nutriment: Nutrient): ReferenceEv.Nut4Ref? =
    seuil(nutriment, Reflevel.OPTIMAX, Reflevel.MAX)

/** Niveau que l'ajustement vise si l'utilisateur n'en choisit pas ; null si le nutriment n'a pas de borne basse. */
internal fun ReferenceEv.niveauVise(nutriment: Nutrient): Reflevel? =
    seuilBas(nutriment)?.takeIf { it.quantite > 0.0 }?.niveauRelatif

/** Seuil au niveau choisi pour ce nutriment dans [niveaux] (par étiquette), s'il est permis et fixé. */
internal fun ReferenceEv.seuilChoisi(
    nutriment: Nutrient,
    niveaux: Map<String, Reflevel>,
    permis: Collection<Reflevel> = Reflevel.entries
): ReferenceEv.Nut4Ref? = niveaux[nutriment.label]?.takeIf { it in permis }
    ?.let { obtenirNutrimentRef(nutriment, it) }?.takeIf { it.quantite > 0.0 }

/** Énergie que doivent apporter les aliments complets, pour une part de [pourcentage] % du besoin. */
internal fun energieDesComplets(pourcentage: Double, besoinEnergetique: Double): Double {
    require(pourcentage.isFinite() && pourcentage in 0.0..100.0) { translate("ajustement.pourcentageInvalide") }
    return pourcentage / 100.0 * besoinEnergetique
}

/** Énergie d'un gramme d'aliment (kcal), d'après sa fiche ou les équations du référentiel. */
internal suspend fun energieParGramme(
    aliment: AlimentEv?,
    referenceEv: ReferenceEv,
    equations: EquationSource?
): Double = AlimentRation(aliment = aliment, quantite = 100.0).getEnergie(referenceEv, equations) / 100.0

/** Seuil que la ration ne peut pas respecter, montré à l'utilisateur. */
data class NutrientConstraintInfo(val nutrient: Nutrient, val refLevel: Reflevel) {
    val libelle: String get() = "${nomTraduitNutriment(nutrient)} (${refLevel.translateEnum().lowercase()})"
}

/** Résultat de l'ajustement par programmation sous contrainte. */
data class ConstraintAdjustmentResult(
    val success: Boolean,
    val message: String,
    val adjustedAliments: List<AlimentRation>? = null,
    val violatedConstraints: List<NutrientConstraintInfo> = emptyList()
)

/**
 * Modèle linéaire d'une ration. Colonnes : quantité (g) de chaque aliment libre, puis ses écarts en plus et en moins
 * par rapport à la quantité actuelle.
 */
private class ModeleRation(
    private val libres: List<AlimentRation>,
    private val verrouilles: List<AlimentRation>,
    private val reference: ReferenceEv,
    private val equations: EquationSource?
) {
    private val nombre = libres.size
    private val contraintes = mutableListOf<LpConstraint>()

    /** Seuil que représente chaque contrainte, par nom. */
    val seuils = mutableMapOf<String, NutrientConstraintInfo>()

    /** Apport d'un gramme de chaque aliment libre retenu, et apport de tous les aliments verrouillés retenus. */
    suspend fun apports(
        nutriment: Nutrient,
        retenu: (AlimentRation) -> Boolean = { true }
    ): Pair<DoubleArray, Double> {
        suspend fun parGramme(ligne: AlimentRation): Double =
            if (nutriment == NutrientMain.ENERGIE) energieParGramme(ligne.aliment, reference, equations)
            else teneurPour100g(ligne.aliment, nutriment) / 100.0

        val coefficients = DoubleArray(3 * nombre)
        libres.forEachIndexed { i, ligne -> if (retenu(ligne)) coefficients[i] = parGramme(ligne) }
        return coefficients to verrouilles.filter(retenu).sumOf { parGramme(it) * it.quantite }
    }

    /** Ajoute une contrainte sur les aliments libres : [secondMembre] ne compte plus les aliments verrouillés. */
    fun contraindre(
        nutriment: Nutrient,
        niveau: Reflevel,
        sens: LpConstraintSense,
        coefficients: DoubleArray,
        secondMembre: Double
    ) {
        val nom = when (sens) {
            LpConstraintSense.GE -> "MIN(${nutriment.label})"
            LpConstraintSense.LE -> "MAX(${nutriment.label})"
            LpConstraintSense.EQ -> "PART_FIXE(${nutriment.label})"
        }
        contraintes += LpConstraint(nom, coefficients, sens, secondMembre)
        seuils[nom] = NutrientConstraintInfo(nutriment, niveau)
    }

    /**
     * Seuil par kg de matière sèche : Σ qᵢ·(teneurᵢ − seuil·msᵢ) ≥ 0, ou ≤ 0 pour un maximum. Divisée par le seuil,
     * chaque ligne est une masse de matière sèche (g), quelle que soit l'unité du nutriment : un seuil en µg se
     * perdrait dans la tolérance du solveur.
     */
    fun contraindreParMatiereSeche(
        seuil: ReferenceEv.Nut4Ref,
        sens: LpConstraintSense,
        coefficients: DoubleArray,
        apportVerrouille: Double
    ) {
        fun seche(ligne: AlimentRation) = (matiereSechePour100g(ligne.aliment) ?: 0.0) / 100.0
        val seuilParGramme = quantiteDansLUniteDuNutriment(seuil) / 1000.0
        val parSeuil = DoubleArray(3 * nombre)
        libres.forEachIndexed { i, ligne -> parSeuil[i] = coefficients[i] / seuilParGramme - seche(ligne) }
        val secondMembre = verrouilles.sumOf { seche(it) * it.quantite } - apportVerrouille / seuilParGramme
        contraindre(seuil.nutrient, seuil.niveauRelatif, sens, parSeuil, secondMembre)
    }

    /** Cherche les quantités les plus proches des quantités actuelles. */
    fun resoudre(): LpSolution {
        val quantites = libres.map { LpVariable(name = it.uuid) }
        val ecarts = listOf("dPlus", "dMinus").flatMap { signe ->
            libres.map { LpVariable(name = "${signe}_${it.uuid}", objectiveCoefficient = 1.0) }
        }
        // quantité − écart en plus + écart en moins = quantité actuelle
        val liaisons = libres.mapIndexed { i, ligne ->
            val coefficients = DoubleArray(3 * nombre)
            coefficients[i] = 1.0
            coefficients[nombre + i] = -1.0
            coefficients[2 * nombre + i] = 1.0
            LpConstraint("deviation_${ligne.uuid}", coefficients, LpConstraintSense.EQ, ligne.quantite)
        }
        return LinearProgrammingSolver.solve(LpModel(quantites + ecarts, contraintes + liaisons))
    }
}

/**
 * Ajuste les quantités des aliments non verrouillés d'une ration pour respecter à la fois toutes les bornes basses
 * (OPTIMIN, à défaut MIN) et hautes (OPTIMAX, à défaut MAX) de [referenceUtilisee], par programmation linéaire
 * ([LinearProgrammingSolver]). [calculerAjustement], lui, traite un nutriment à la fois et n'impose aucun maximum.
 *
 * L'objectif n'est pas un prix : il minimise l'écart aux quantités actuelles. Les rapports ([NutrientAnalysis] : Ca:P,
 * K:Na…) ne sont pas contraints. Un seuil par kg de matière sèche demande l'humidité de chaque aliment.
 *
 * [pourcentageEnergieAlimentsComplets] (0 à 100) impose la part du besoin énergétique qui vient des aliments complets.
 * [niveaux] : par étiquette de nutriment, niveau qui remplace la borne du même côté.
 */
suspend fun adjustRationByConstraints(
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
): ConstraintAdjustmentResult {
    fun echec(message: String, enCause: List<NutrientConstraintInfo> = emptyList()) =
        ConstraintAdjustmentResult(success = false, message = message, violatedConstraints = enCause)

    try {
        val uuidsVerrouilles = adjustmentData.filter { it.isLocked }.map { it.alimentRation.uuid }.toSet()
        val (verrouilles, libres) = ration.alimentMutableList.partition { it.uuid in uuidsVerrouilles }
        if (libres.isEmpty()) return echec(translate("ajustement.toutVerrouille"))
        val modele = ModeleRation(libres, verrouilles, referenceUtilisee, equations)

        // Tous les nutriments qui ont une borne, et pas seulement ceux choisis pour un aliment
        val nutriments = with(referenceUtilisee) {
            getRefMapMin().keys + getRefMapOMin().keys + getRefMapMax().keys + getRefMapOMax().keys
        }.filter { it !is NutrientAnalysis && it != NutrientMain.ENERGIE }
        val bornes = nutriments.associateWith { nutriment ->
            fun choisi(vararg permis: Reflevel) =
                referenceUtilisee.seuilChoisi(nutriment, niveaux, permis.asList())
            listOf(
                LpConstraintSense.GE to
                    (choisi(Reflevel.MIN, Reflevel.OPTIMIN) ?: referenceUtilisee.seuilBas(nutriment)),
                LpConstraintSense.LE to
                    (choisi(Reflevel.MAX, Reflevel.OPTIMAX) ?: referenceUtilisee.seuilHaut(nutriment))
            ).mapNotNull { (sens, seuil) -> seuil?.takeIf { it.quantite > 0.0 }?.let { sens to it } }
        }

        if (bornes.values.flatten().any { (_, seuil) -> seuil.uniteReq == UnitReqEnum.PERKGDM }) {
            val sansHumidite = ration.alimentMutableList.filter {
                (it.uuid !in uuidsVerrouilles || it.quantite > 0.0) && matiereSechePour100g(it.aliment) == null
            }
            if (sansHumidite.isNotEmpty()) {
                val noms = sansHumidite.map { it.aliment?.nom ?: it.uuid }.distinct().joinToString()
                return echec(translate("matiereSeche.humiditeInconnue", noms))
            }
        }

        if (pourcentageEnergieAlimentsComplets != null) {
            val energie = energieDesComplets(pourcentageEnergieAlimentsComplets, besoinEnergetiqueTotal)
            val (coefficients, verrouille) =
                modele.apports(NutrientMain.ENERGIE) { it.aliment?.typeAliment == FoodKind.COMPLET }
            modele.contraindre(
                NutrientMain.ENERGIE, Reflevel.MIN, LpConstraintSense.EQ, coefficients, energie - verrouille
            )
        }

        for ((nutriment, seuils) in bornes) {
            if (seuils.isEmpty()) continue
            val (coefficients, verrouille) = modele.apports(nutriment)
            for ((sens, seuil) in seuils) {
                if (seuil.uniteReq == UnitReqEnum.PERKGDM) {
                    modele.contraindreParMatiereSeche(seuil, sens, coefficients, verrouille)
                    continue
                }
                val reste = computeAbsoluteNeed(
                    seuil, poidsAnimal, poidsMetabolique, besoinEnergetiqueStandard, matiereSecheKg = null
                ) - verrouille
                // Un minimum déjà couvert par les aliments verrouillés n'est plus à contraindre
                if (sens == LpConstraintSense.LE || reste > 1e-9) {
                    modele.contraindre(nutriment, seuil.niveauRelatif, sens, coefficients, reste)
                }
            }
        }

        // L'énergie est toujours contrainte : son besoin ne vient pas des seuils du référentiel
        val (coefficients, verrouille) = modele.apports(NutrientMain.ENERGIE)
        val reste = besoinEnergetiqueTotal - verrouille
        val maximum = referenceUtilisee.seuilHaut(NutrientMain.ENERGIE)?.takeIf { it.quantite > 0.0 }
        if (reste > 1e-9) {
            modele.contraindre(NutrientMain.ENERGIE, Reflevel.MIN, LpConstraintSense.GE, coefficients, reste)
        }
        if (pourcentageEnergieAlimentsComplets != null || maximum != null) {
            val niveau = maximum?.niveauRelatif ?: Reflevel.MAX
            modele.contraindre(NutrientMain.ENERGIE, niveau, LpConstraintSense.LE, coefficients, reste)
        }
        if (modele.seuils.isEmpty()) return echec(translate("ajustement.aucunSeuil"))

        return when (val solution = modele.resoudre()) {
            is LpSolution.Optimal -> {
                val quantites = libres.map { it.uuid }.zip(solution.values.asIterable()).toMap()
                ConstraintAdjustmentResult(
                    success = true,
                    message = translate("ajustement.contraintesSatisfaites", "${modele.seuils.size}"),
                    adjustedAliments = ration.alimentMutableList.map { ligne ->
                        val quantite = quantites[ligne.uuid] ?: return@map ligne
                        // Une part fixe demande les quantités exactes, un arrondi s'en écarterait
                        val arrondir = pourcentageEnergieAlimentsComplets == null
                        ligne.copy(
                            quantite = if (arrondir) arrondirQuantiteSelonRegles(ligne.aliment, quantite) else quantite
                        )
                    }
                )
            }
            is LpSolution.Infeasible -> {
                if (solution.sansConvergence) return echec(translate("ajustement.sansSolution"))
                val enCause = solution.violatedConstraints.mapNotNull(modele.seuils::get)
                echec(translate("ajustement.contraintesIncompatibles", enCause.joinToString { it.libelle }), enCause)
            }
        }
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        return echec(translate("ajustement.erreurContraintes", e.messageLisible()))
    }
}
