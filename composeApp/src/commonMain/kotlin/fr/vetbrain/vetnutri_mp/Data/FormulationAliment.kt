package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Utils.LinearProgrammingSolver
import fr.vetbrain.vetnutri_mp.Utils.LpConstraint
import fr.vetbrain.vetnutri_mp.Utils.LpConstraintSense
import fr.vetbrain.vetnutri_mp.Utils.LpModel
import fr.vetbrain.vetnutri_mp.Utils.LpSolution
import fr.vetbrain.vetnutri_mp.Utils.LpVariable
import kotlin.math.abs

// Formule d'un aliment complet : part de chaque matière première pour que le produit fini couvre,
// à énergie égale, les seuils de tous les profils (référentiel × poids × K). Calcul pur.

/** Comment la formule est choisie parmi celles qui respectent les seuils. */
enum class ModeFormule {
    /** La plus proche des parts souhaitées. */
    PROCHE_RECETTE,
    /** La moins chère pour 1000 kcal (tous les prix sont nécessaires). */
    MOINDRE_COUT,
    /** Les parts souhaitées telles quelles, ramenées à 100 % : aucun seuil n'est recherché. */
    RECETTE_FIXE
}

/** Matière première : bornes et part souhaitée en % du mélange de départ, avant eau et séchage. */
data class MatierePremiere(
    val aliment: AlimentEv,
    val minPct: Double = 0.0,
    val maxPct: Double = 100.0,
    val ciblePct: Double? = null,
    val prixKg: Double? = null,
    /** Rang de l'étape où elle entre : elle ne subit pas la chaleur des étapes d'avant. */
    val etape: Int = 0
) {
    val nom: String
        get() = aliment.nom ?: aliment.uuid
}

/**
 * Seuil du produit fini, le plus exigeant des profils du référentiel : pour 1000 kcal, par kg de
 * matière sèche ([parMatiereSeche]) ou rapport entre deux nutriments ([ratio]).
 */
data class SeuilFormule(
    val nutriment: Nutrient,
    val niveau: Reflevel,
    val valeur: Double,
    val ratio: Boolean,
    val reference: ReferenceEv,
    /** Profil qui impose ce seuil. */
    val poids: Double,
    val k: Double,
    /** Le même pour tous les profils : il ne dépend pas de l'énergie mangée. */
    val parMatiereSeche: Boolean = false
) {
    val minimum: Boolean
        get() = niveau == Reflevel.MIN || niveau == Reflevel.OPTIMIN

    /** Minimum et maximum passent avant les seuils optimaux. */
    val prioritaire: Boolean
        get() = niveau == Reflevel.MIN || niveau == Reflevel.MAX
}

/** Un poids de la grille : besoins de l'animal, et [vue] du référentiel avec les seuils calculés pour lui. */
internal class AnimalGrille(val poids: Double, val bee: Double, val metabolique: Double?, val vue: ReferenceEv)

/** Animal de [poids] kg ; lance [FabricationException] si le référentiel ne donne pas son besoin énergétique. */
internal fun ReferenceEv.animalDe(poids: Double, variables: List<SupplementalvariableP>): AnimalGrille {
    val bee = CalculMetabolique.besoinEnergetiqueStandard(poids, this, variables)
    if (bee == null || !bee.isFinite() || bee <= 0.0) throw FabricationException("beeAbsente", listOf(nom))
    val metabolique = CalculMetabolique.poidsMetabolique(poids, this, variables)
    return AnimalGrille(poids, bee, metabolique, avecBesoinsCalcules(poids, metabolique, bee, variables))
}

/**
 * Seuils d'un référentiel ramenés à 1000 kcal ingérées, le plus exigeant sur la grille poids × K.
 *
 * Un animal qui mange K × BEE doit trouver son besoin dans cette énergie : à K faible la densité
 * minimale monte, à K élevé la densité maximale descend. Un seuil par kg de matière sèche garde son unité.
 */
fun seuilsPourMilleKcal(
    reference: ReferenceEv,
    poids: List<Double>,
    coefficientsK: List<Double>,
    besoinsIgnores: Set<String> = emptySet(),
    ignorerOptimax: Boolean = true,
    variables: List<SupplementalvariableP> = emptyList()
): List<SeuilFormule> {
    val animaux = poids.map { reference.animalDe(it, variables) }
    val niveaux = Reflevel.entries.filterNot { ignorerOptimax && it == Reflevel.OPTIMAX }
    return nutrimentsAvecSeuil(reference).filter { it.label !in besoinsIgnores }.flatMap { n ->
        val ratio = estNutrimentAnalysisRatio(n)
        niveaux.flatMap { niveau ->
            val candidats = animaux.flatMap { a ->
                val seuil = a.vue.obtenirNutrimentRef(n, niveau) ?: return@flatMap emptyList()
                val brut = seuil.quantite
                val seche = !ratio && seuil.uniteReq == UnitReqEnum.PERKGDM
                val besoin = if (ratio || seche) null
                else calculerBesoinAbsolu(brut, seuil.uniteReq, a.bee, a.poids, a.metabolique, matiereSecheKg = null)
                coefficientsK.mapNotNull { k ->
                    val valeur = if (ratio || seche) brut else besoin?.let { it / (a.bee * k) * 1000.0 }
                    valeur?.takeIf { it.isFinite() && it >= 0.0 }
                        ?.let { SeuilFormule(n, niveau, it, ratio, reference, a.poids, k, seche) }
                }
            }
            // Un besoin calculé à un poids et non à l'autre peut donner les deux unités : elles ne se comparent pas
            candidats.groupBy { it.parMatiereSeche }.values.map { memes ->
                if (memes.first().minimum) memes.maxBy { it.valeur } else memes.minBy { it.valeur }
            }
        }
    }
}

/**
 * Ligne du programme linéaire : Σ xᵢ·[coefficients]ᵢ ≥ 0, [echelle] étant la valeur du seuil pour
 * un mélange moyen (l'écart s'exprime donc en fraction du seuil).
 */
internal class LigneFormule(val coefficients: DoubleArray, val echelle: Double, val prioritaire: Boolean)

private fun DoubleArray.moyennePositive(): Double? = filter { it > 0.0 }.takeIf { it.isNotEmpty() }?.average()

private val SeuilFormule.signe: Double
    get() = if (minimum) 1.0 else -1.0

/**
 * Seuil sur une teneur : (teneur − [seuil] × base) ≥ 0 pour un minimum, l'inverse pour un maximum.
 * [teneurs], pertes de fabrication comprises, et [bases] pour 100 g de matière première : kcal pour un
 * seuil pour 1000 kcal, g de matière sèche pour un seuil par kg de matière sèche.
 */
private fun ligneTeneur(s: SeuilFormule, seuil: Double, teneurs: DoubleArray, bases: DoubleArray): LigneFormule? {
    if (s.minimum && seuil <= 0.0) return null
    val baseMoyenne = bases.moyennePositive() ?: return null
    val echelle = (seuil * baseMoyenne / 1000.0).takeIf { it > 1e-12 }
        ?: teneurs.maxOf { abs(it) }.takeIf { it > 0.0 } ?: return null
    val coefficients = DoubleArray(teneurs.size) { s.signe * (teneurs[it] - seuil * bases[it] / 1000.0) }
    return LigneFormule(coefficients, echelle, s.prioritaire)
}

/** Seuil sur un rapport numérateur / dénominateur, linéaire une fois multiplié par le dénominateur. */
private fun ligneRatio(
    s: SeuilFormule, seuil: Double, numerateur: DoubleArray, denominateur: DoubleArray
): LigneFormule? {
    if (seuil <= 0.0) return null
    val moyenne = denominateur.moyennePositive() ?: return null
    val coefficients = DoubleArray(numerateur.size) { s.signe * (numerateur[it] - seuil * denominateur[it]) }
    return LigneFormule(coefficients, seuil * moyenne, s.prioritaire)
}

/**
 * Vrai si un mélange permis par les bornes respecte ce seuil, pris seul. Un minimum que rien ne peut
 * atteindre (iode absent des matières…) ne doit pas peser sur la formule : l'approcher de 1 à 2 %
 * coûterait tout le reste, puisqu'il est prioritaire.
 */
private fun atteignable(ligne: LigneFormule, matieres: List<MatierePremiere>): Boolean {
    var reste = 1.0 - matieres.sumOf { it.minPct } / 100.0
    var meilleur = matieres.indices.sumOf { ligne.coefficients[it] * matieres[it].minPct / 100.0 }
    for (i in matieres.indices.sortedByDescending { ligne.coefficients[it] }) {
        val ajout = minOf(reste, (matieres[i].maxPct - matieres[i].minPct) / 100.0)
        if (ajout <= 0.0) continue
        meilleur += ajout * ligne.coefficients[i]
        reste -= ajout
    }
    return meilleur >= -1e-9 * ligne.echelle
}

/** Écart à un minimum ou un maximum : passe avant tout le reste. */
private const val PENALITE_PRIORITAIRE = 1000.0

/** Écart à un seuil optimal : passe avant la recette souhaitée et le prix. */
private const val PENALITE_OPTIMALE = 50.0

/** Répartition des matières sans part souhaitée : simple départage. */
private const val POIDS_REPARTITION = 0.05

/** Contrainte linéaire : coefficients non nuls, par rang de variable. */
private class Contrainte(val coefficients: Map<Int, Double>, val sens: LpConstraintSense, val membre: Double)

/**
 * Parts (somme 1) qui respectent au mieux les [lignes]. Il y a toujours une solution : un seuil
 * inatteignable est approché, les minimums et maximums d'abord. [couts] : coût de chaque matière
 * dans l'objectif (mode moindre coût), null en mode proche de la recette.
 */
private fun optimiserParts(
    matieres: List<MatierePremiere>, lignes: List<LigneFormule>, couts: DoubleArray?
): DoubleArray {
    val rangs = matieres.indices
    val variables = mutableListOf<LpVariable>()
    val contraintes = mutableListOf<Contrainte>()

    /** Ajoute un écart, positif ou nul, qui coûte [penalite] ; renvoie son rang. */
    fun ecart(nom: String, penalite: Double): Int {
        variables += LpVariable(nom, 0.0, Double.POSITIVE_INFINITY, penalite)
        return variables.lastIndex
    }

    matieres.forEachIndexed { i, m ->
        variables += LpVariable("x$i", m.minPct / 100.0, m.maxPct / 100.0, couts?.get(i) ?: 0.0)
    }
    contraintes += Contrainte(rangs.associateWith { 1.0 }, LpConstraintSense.EQ, 1.0)
    lignes.forEachIndexed { i, l ->
        val ecart = ecart("e$i", if (l.prioritaire) PENALITE_PRIORITAIRE else PENALITE_OPTIMALE)
        val parts = rangs.associateWith { l.coefficients[it] / l.echelle }.filterValues { it != 0.0 }
        contraintes += Contrainte(parts + (ecart to 1.0), LpConstraintSense.GE, 0.0)
    }
    if (couts == null) {
        // Écart à la part souhaitée : x ≤ cible + plus et x ≥ cible − moins
        matieres.forEachIndexed { i, m ->
            val cible = m.ciblePct?.div(100.0) ?: return@forEachIndexed
            val plus = ecart("p$i", 1.0)
            val moins = ecart("m$i", 1.0)
            contraintes += Contrainte(mapOf(i to 1.0, plus to -1.0), LpConstraintSense.LE, cible)
            contraintes += Contrainte(mapOf(i to 1.0, moins to 1.0), LpConstraintSense.GE, cible)
        }
        val libres = rangs.filter { matieres[it].ciblePct == null }
        if (libres.isNotEmpty()) {
            val plafond = ecart("t", POIDS_REPARTITION)
            libres.forEach { contraintes += Contrainte(mapOf(it to -1.0, plafond to 1.0), LpConstraintSense.GE, 0.0) }
        }
    }
    val modele = LpModel(variables, contraintes.mapIndexed { i, c ->
        LpConstraint("c$i", DoubleArray(variables.size) { c.coefficients[it] ?: 0.0 }, c.sens, c.membre)
    })
    val solution = LinearProgrammingSolver.solve(modele) as? LpSolution.Optimal
        ?: throw FabricationException("sansSolution")
    val parts = DoubleArray(matieres.size) {
        solution.values[it].coerceIn(variables[it].lowerBound, variables[it].upperBound)
    }
    // Jamais de formule fausse à l'écran, même si le solveur s'égarait
    if (abs(parts.sum() - 1.0) > 1e-4 || parts.any { !it.isFinite() }) throw FabricationException("sansSolution")
    // Résidus de calcul : une part de 10⁻⁹ n'est pas une matière de la formule
    return DoubleArray(parts.size) { if (parts[it] < 1e-8) 0.0 else parts[it] }
}

/** Marge numérique des seuils : la formule tombe sur le seuil, un arrondi ne doit pas la recaler. */
private const val SERRAGE = 2e-4

private const val ITERATIONS_MAX = 40

/** Essais au-delà desquels une formule qui oscille est ramenée entre les deux dernières. */
private const val ITERATIONS_LIBRES = 8

/** Cherche la formule de [config] : les parts du [melange] qui respectent au mieux les seuils. */
internal class RechercheFormule(private val config: ConfigurationFabrication, private val melange: MelangeFabrique) {
    private val matieres = config.matieres
    private val rangs = matieres.indices

    /** Nutriments dont aucun mélange permis n'atteint un seuil : ce seuil est laissé de côté. */
    val horsPortee = mutableSetOf<Nutrient>()

    /** Faux si le calcul s'est arrêté avant que la formule se fixe. */
    var stable = true
        private set

    /** Parts de la formule (somme 1). */
    suspend fun parts(): DoubleArray {
        if (config.mode != ModeFormule.RECETTE_FIXE) return partsOptimales()
        val total = matieres.sumOf { it.ciblePct ?: 0.0 }
        val parts = DoubleArray(matieres.size) { (matieres[it].ciblePct ?: 0.0) / total }
        melange.humide = melange.Essai(parts).estHumide
        return parts
    }

    /**
     * L'énergie du produit fini dépend de la formule : point fixe sur le rapport entre l'énergie de
     * l'équation et la somme des matières (et, au moindre coût, sur le coût de l'énergie : Dinkelbach).
     */
    private suspend fun partsOptimales(): DoubleArray {
        val prix = DoubleArray(matieres.size) { matieres[it].prixKg ?: 0.0 }
        val prixMax = prix.max().takeIf { it > 0.0 } ?: 1.0
        val auMoindreCout = config.mode == ModeFormule.MOINDRE_COUT
        val energies = melange.referentiels.first().energies
        var facteurs = DoubleArray(melange.referentiels.size) { 1.0 }
        var coutEnergie = 0.0
        var iterations = 0
        melange.humide = melange.Essai(DoubleArray(matieres.size) { 1.0 / matieres.size }).estHumide
        while (true) {
            iterations++
            val couts = if (!auMoindreCout) null
            else DoubleArray(matieres.size) { (prix[it] - coutEnergie * energies[it] * facteurs[0]) / prixMax }
            val parts = optimiserParts(matieres, lignes(facteurs), couts)
            val essai = melange.Essai(parts)
            val nouveaux = DoubleArray(facteurs.size) { i ->
                val r = melange.referentiels[i]
                val somme = essai.total(r.energies)
                if (somme > 0.0) essai.energie(r, essai.aliment(r)) / somme else 1.0
            }
            val nouveauCout = if (!auMoindreCout) 0.0
            else rangs.sumOf { parts[it] * prix[it] } /
                rangs.sumOf { parts[it] * energies[it] * nouveaux[0] }.coerceAtLeast(1e-9)
            val ecart = facteurs.indices.maxOf { abs(nouveaux[it] / facteurs[it] - 1.0) }
            val ecartCout = if (!auMoindreCout) 0.0 else abs(nouveauCout - coutEnergie) / maxOf(nouveauCout, 1e-12)
            // Une formule qui passe d'un côté à l'autre de la limite est comptée humide : c'est la perte la plus forte
            val devientHumide = essai.estHumide || (melange.humide && iterations >= ITERATIONS_LIBRES)
            stable = ecart < SERRAGE / 4 && ecartCout < 1e-6 && devientHumide == melange.humide
            melange.humide = devientHumide
            if (stable || iterations >= ITERATIONS_MAX) return parts
            facteurs = if (iterations < ITERATIONS_LIBRES) nouveaux
            else DoubleArray(nouveaux.size) { (nouveaux[it] + facteurs[it]) / 2.0 }
            coutEnergie = nouveauCout
        }
    }

    /**
     * Lignes des seuils à portée ; [facteurs] : par référentiel, énergie du produit fini rapportée à la
     * somme des matières.
     */
    private fun lignes(facteurs: DoubleArray): List<LigneFormule> {
        val vues = mutableMapOf<String, LigneFormule>()
        horsPortee.clear()
        melange.referentiels.forEachIndexed { rang, r ->
            for (s in r.seuils) {
                val ligne = ligne(r, s, facteurs[rang]) ?: continue
                if (!atteignable(ligne, matieres)) {
                    horsPortee += s.nutriment
                    continue
                }
                // Deux référentiels peuvent donner la même ligne : une seule suffit
                val cle = "${ligne.prioritaire} ${s.minimum} ${s.nutriment.label} " + ligne.coefficients.joinToString()
                if (cle !in vues) vues[cle] = ligne
            }
        }
        return vues.values.toList()
    }

    /** Ligne du seuil [s] ; null s'il ne contraint rien ou si aucune matière n'est renseignée. */
    private fun ligne(r: ReferentielCalcule, s: SeuilFormule, facteur: Double): LigneFormule? {
        fun conservees(nutriment: Nutrient) = melange.conservees(r, nutriment, stocke = s.minimum)
        val marge = if (s.ratio) 1.0 else 1.0 + config.margeSecurite / 100.0
        val valeur = if (s.minimum) s.valeur * marge * (1.0 + SERRAGE) else s.valeur * (1.0 - SERRAGE)
        if (s.ratio) {
            val (haut, bas) = COMPOSANTS_RATIOS[s.nutriment] ?: return null
            // Part de fourrage : un pourcentage de la matière sèche, que le procédé ne change pas
            return if (bas == NutrientMain.DM) ligneRatio(s, valeur / 100.0, conservees(haut), melange.matieresSeches)
            else ligneRatio(s, valeur, conservees(haut), conservees(bas))
        }
        if (!r.teneurs(s.nutriment).renseignee) return null
        val bases = if (s.parMatiereSeche) melange.matieresSeches
        else DoubleArray(matieres.size) { r.energies[it] * facteur }
        return ligneTeneur(s, valeur, conservees(s.nutriment), bases)
    }
}
