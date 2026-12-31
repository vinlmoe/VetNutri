package fr.vetbrain.vetnutri_mp.Utils

import kotlin.math.abs

/** Sens d'une contrainte : Σ coefficientⱼ · xⱼ ≤, ≥ ou = second membre. */
enum class LpConstraintSense {
    LE,
    GE,
    EQ
}

/** Contrainte du modèle ; son nom doit être unique, il désigne la contrainte dans [LpSolution.Infeasible]. */
data class LpConstraint(
    val name: String,
    val coefficients: DoubleArray,
    val sense: LpConstraintSense,
    val rhs: Double
)

/** Variable de décision : ses bornes et son coefficient dans l'objectif, à minimiser. */
data class LpVariable(
    val name: String,
    val lowerBound: Double = 0.0,
    val upperBound: Double = Double.POSITIVE_INFINITY,
    val objectiveCoefficient: Double = 0.0
)

/** Modèle complet : minimiser la somme des coûts sous les contraintes, bornes incluses. */
data class LpModel(val variables: List<LpVariable>, val constraints: List<LpConstraint>)

/** Résultat d'une résolution. */
sealed class LpSolution {
    /** Une valeur par variable, dans l'ordre de [LpModel.variables]. */
    data class Optimal(val values: DoubleArray, val objectiveValue: Double) : LpSolution()

    /**
     * Aucune solution ne satisfait à la fois toutes les contraintes : [violatedConstraints] nomme celles en conflit.
     */
    data class Infeasible(val violatedConstraints: List<String>) : LpSolution() {
        /** Vrai si la résolution n'a pas abouti : aucune contrainte n'est alors en cause. */
        val sansConvergence: Boolean get() = this == NON_CONVERGENT
    }

    internal companion object {
        val NON_CONVERGENT = Infeasible(listOf("__non_convergent__"))
    }
}

/**
 * Programmation linéaire sans dépendance native, pour quelques dizaines de variables et de contraintes. Simplex primal
 * à variables bornées, en une seule boucle de pivotage : une variable artificielle amorce chaque ligne qui n'est pas
 * satisfaite à l'origine, et la somme des artificielles passe avant le coût (comparaison lexicographique). Pas de
 * pénalité Big-M ajoutée au coût : 10¹⁰ dans un double efface les écarts de coût, et le pivotage pouvait partir dans
 * une direction sans limite.
 */
object LinearProgrammingSolver {

    private const val TOLERANCE = 1e-6

    /** Deux limites plus proches que cela sont à égalité. */
    private const val EGALITE = 1e-9

    /** Pivots entre deux recalculs du tableau depuis le modèle : les arrondis ne s'accumulent pas. */
    private const val PIVOTS_AVANT_RECALCUL = 40

    fun solve(model: LpModel, maxIterations: Int = 10_000): LpSolution = Tableau(model).solve(maxIterations)

    /**
     * Forme standard du modèle : chaque contrainte devient une égalité, par une colonne d'écart (sauf si elle en est
     * déjà une) puis, si la ligne n'est pas satisfaite à l'origine, une colonne artificielle. Une ligne ≤ peut l'être
     * elle aussi : un aliment verrouillé dépasse parfois seul un maximum. Toutes les colonnes sont des variables
     * bornées.
     */
    private class Tableau(model: LpModel) {
        private val structuralCount = model.variables.size
        private val numRows = model.constraints.size
        private val rowNames = model.constraints.map { it.name }

        private val numCols: Int
        private val a: Array<DoubleArray>
        private val rhs = DoubleArray(numRows) { model.constraints[it].rhs }
        private val lower: DoubleArray
        private val upper: DoubleArray

        /** Coût réel de chaque colonne ; les artificielles se comptent à part. */
        private val cost: DoubleArray
        private val isArtificial: BooleanArray

        /** Colonne de base de chaque ligne. */
        private var basis = IntArray(numRows)

        /** Variables hors base posées à leur borne supérieure. */
        private val atUpperBound: BooleanArray
        private val value: DoubleArray

        // Modèle d'origine, pour recalculer le tableau
        private val a0: Array<DoubleArray>
        private val rhs0: DoubleArray
        private var pivotsDepuisRecalcul = 0

        init {
            var colonnes = structuralCount
            val ecart = IntArray(numRows) {
                if (model.constraints[it].sense == LpConstraintSense.EQ) -1 else colonnes++
            }
            // Ce qu'il reste à couvrir quand chaque variable est à sa borne inférieure
            val manque = DoubleArray(numRows) { i ->
                var somme = 0.0
                model.variables.forEachIndexed { j, variable ->
                    val coefficient = model.constraints[i].coefficients.getOrElse(j) { 0.0 }
                    somme += coefficient * (if (variable.lowerBound.isFinite()) variable.lowerBound else 0.0)
                }
                rhs[i] - somme
            }
            val artificielle = IntArray(numRows) { i ->
                val satisfaite = when (model.constraints[i].sense) {
                    LpConstraintSense.LE -> manque[i] >= -TOLERANCE
                    LpConstraintSense.GE -> manque[i] <= TOLERANCE
                    // Sans colonne d'écart, il lui faut toujours une variable de base
                    LpConstraintSense.EQ -> false
                }
                if (satisfaite) -1 else colonnes++
            }

            numCols = colonnes
            isArtificial = BooleanArray(numCols).also { t -> artificielle.forEach { if (it >= 0) t[it] = true } }
            lower = DoubleArray(numCols) { model.variables.getOrNull(it)?.lowerBound ?: 0.0 }
            upper = DoubleArray(numCols) { model.variables.getOrNull(it)?.upperBound ?: Double.POSITIVE_INFINITY }
            cost = DoubleArray(numCols) { model.variables.getOrNull(it)?.objectiveCoefficient ?: 0.0 }
            a = Array(numRows) { i ->
                val contrainte = model.constraints[i]
                DoubleArray(numCols).also { ligne ->
                    for (j in 0 until structuralCount) ligne[j] = contrainte.coefficients.getOrElse(j) { 0.0 }
                    if (ecart[i] >= 0) ligne[ecart[i]] = if (contrainte.sense == LpConstraintSense.LE) 1.0 else -1.0
                    if (artificielle[i] >= 0) ligne[artificielle[i]] = if (manque[i] < -TOLERANCE) -1.0 else 1.0
                }
            }
            for (i in 0 until numRows) {
                basis[i] = if (artificielle[i] >= 0) artificielle[i] else ecart[i]
                // La variable de base doit valoir exactement 1 dans sa ligne : le surplus d'une contrainte ≥ et
                // certaines artificielles y valent -1
                val pivot = a[i][basis[i]]
                if (pivot != 1.0) {
                    for (j in 0 until numCols) a[i][j] /= pivot
                    rhs[i] /= pivot
                }
            }

            a0 = Array(numRows) { a[it].copyOf() }
            rhs0 = rhs.copyOf()
            atUpperBound = BooleanArray(numCols)
            value = DoubleArray(numCols) { if (lower[it].isFinite()) lower[it] else 0.0 }
            recomputeBasicValues()
        }

        fun solve(maxIterations: Int): LpSolution {
            repeat(maxIterations) {
                if (pivotsDepuisRecalcul >= PIVOTS_AVANT_RECALCUL) refactoriser()
                var entrante = selectEnteringColumn()
                if (entrante == null && pivotsDepuisRecalcul > 0) {
                    // L'optimum se confirme sur un tableau recalculé, sinon on repart de lui
                    refactoriser()
                    entrante = selectEnteringColumn()
                }
                val (colonne, augmente) = entrante ?: return classifyOptimal()
                if (!pivotOrBoundFlip(colonne, augmente)) return LpSolution.NON_CONVERGENT
            }
            return LpSolution.NON_CONVERGENT
        }

        /**
         * Reprend le modèle d'origine et y refait l'élimination pour la base courante (pivot
         * partiel), puis les valeurs des variables de base.
         */
        private fun refactoriser() {
            pivotsDepuisRecalcul = 0
            val m = Array(numRows) { a0[it].copyOf() }
            val b = rhs0.copyOf()
            val libre = BooleanArray(numRows) { true }
            val nouvelleBase = IntArray(numRows)
            for (col in basis) {
                var ligne = -1
                for (i in 0 until numRows) {
                    if (libre[i] && (ligne == -1 || abs(m[i][col]) > abs(m[ligne][col]))) ligne = i
                }
                // Base devenue singulière aux arrondis près : garder le tableau actuel
                if (abs(m[ligne][col]) < 1e-11) return
                libre[ligne] = false
                nouvelleBase[ligne] = col
                eliminer(m, b, ligne, col)
                for (i in 0 until numRows) if (i != ligne) m[i][col] = 0.0
            }
            for (i in 0 until numRows) m[i].copyInto(a[i])
            b.copyInto(rhs)
            basis = nouvelleBase
            recomputeBasicValues()
        }

        /** Divise la ligne du pivot par lui, puis retire cette ligne des autres (et de [membres], s'il y en a). */
        private fun eliminer(m: Array<DoubleArray>, membres: DoubleArray?, ligne: Int, col: Int) {
            val pivot = m[ligne][col]
            for (j in 0 until numCols) m[ligne][j] /= pivot
            if (membres != null) membres[ligne] /= pivot
            for (i in 0 until numRows) {
                val facteur = m[i][col]
                // Un petit coefficient s'élimine aussi : le négliger fausse peu à peu tout le tableau
                if (i == ligne || facteur == 0.0) continue
                for (j in 0 until numCols) m[i][j] -= facteur * m[ligne][j]
                if (membres != null) membres[i] -= facteur * membres[ligne]
            }
        }

        private fun colonnesDeBase() = BooleanArray(numCols).also { enBase -> basis.forEach { enBase[it] = true } }

        /** Recalcule les variables de base d'après les autres. */
        private fun recomputeBasicValues() {
            val enBase = colonnesDeBase()
            for (i in 0 until numRows) {
                var sum = rhs[i]
                for (j in 0 until numCols) if (!enBase[j] && value[j] != 0.0) sum -= a[i][j] * value[j]
                value[basis[i]] = sum / a[i][basis[i]]
            }
        }

        /**
         * Coût réduit de la colonne j, c_j - somme_i(cB_i * a[i][j]) : celui de la somme des
         * artificielles s'il n'est pas nul, sinon celui du coût réel.
         */
        private fun reducedCost(col: Int): Double {
            var infeasibility = if (isArtificial[col]) 1.0 else 0.0
            var reduced = cost[col]
            for (i in 0 until numRows) {
                val basicCol = basis[i]
                if (isArtificial[basicCol]) infeasibility -= a[i][col]
                else if (cost[basicCol] != 0.0) reduced -= cost[basicCol] * a[i][col]
            }
            return if (abs(infeasibility) > TOLERANCE) infeasibility else reduced
        }

        /**
         * Première colonne hors base dont le déplacement réduit le coût, et vrai s'il faut l'augmenter : depuis sa
         * borne inférieure si son coût réduit est négatif, vers le bas depuis sa borne supérieure s'il est positif.
         * Null à l'optimum. Le plus petit index (règle de Bland) garantit la terminaison.
         */
        private fun selectEnteringColumn(): Pair<Int, Boolean>? {
            val enBase = colonnesDeBase()
            for (j in 0 until numCols) {
                if (enBase[j]) continue
                val reduit = reducedCost(j)
                if (if (atUpperBound[j]) reduit > TOLERANCE else reduit < -TOLERANCE) return j to !atUpperBound[j]
            }
            return null
        }

        /**
         * Déplace [enteringCol] jusqu'à la première limite atteinte : sa propre borne opposée (la base ne change pas)
         * ou celle d'une variable de base, qui lui cède alors sa ligne. Faux si rien ne limite le déplacement (modèle
         * non borné).
         */
        private fun pivotOrBoundFlip(enteringCol: Int, increasing: Boolean): Boolean {
            val direction = if (increasing) 1.0 else -1.0
            val enteringRange =
                if (increasing) upper[enteringCol] - value[enteringCol] else value[enteringCol] - lower[enteringCol]

            val ratios = DoubleArray(numRows) { i ->
                val coeff = a[i][enteringCol] * direction
                val basicCol = basis[i]
                // Coefficient positif : la variable de base décroît jusqu'à sa borne inférieure ; sinon la supérieure
                val limite = if (coeff > 0) lower[basicCol] else upper[basicCol]
                if (abs(coeff) < TOLERANCE || !limite.isFinite()) Double.POSITIVE_INFINITY
                else ((value[basicCol] - limite) / coeff).coerceAtLeast(0.0)
            }
            val minRatio = minOf(enteringRange, ratios.minOrNull() ?: Double.POSITIVE_INFINITY)
            if (minRatio == Double.POSITIVE_INFINITY) return false

            // Égalités : règle de Bland — la variable de base d'index le plus petit, pour éviter le
            // cyclage —, sauf si son pivot est minuscule à côté d'un autre (division instable).
            val candidates = (0 until numRows).filter { ratios[it] <= minRatio + EGALITE }
            val meilleurPivot = candidates.maxOfOrNull { abs(a[it][enteringCol]) } ?: 0.0
            val leavingRow = candidates.filter { abs(a[it][enteringCol]) >= meilleurPivot * 1e-3 }
                .minByOrNull { basis[it] }
            if (leavingRow == null) {
                deplacer(enteringCol, direction * minRatio)
                atUpperBound[enteringCol] = increasing
                return true
            }

            deplacer(enteringCol, direction * ratios[leavingRow])
            val leavingCol = basis[leavingRow]
            atUpperBound[leavingCol] = a[leavingRow][enteringCol] * direction < 0
            value[leavingCol] = if (atUpperBound[leavingCol]) upper[leavingCol] else lower[leavingCol]
            pivotsDepuisRecalcul++
            // Le second membre ne sert plus qu'au recalcul, qui repart du modèle d'origine
            eliminer(a, null, leavingRow, enteringCol)
            basis[leavingRow] = enteringCol
            atUpperBound[enteringCol] = false
            return true
        }

        /** Déplace la variable entrante de [delta] et répercute sur les variables de base. */
        private fun deplacer(enteringCol: Int, delta: Double) {
            for (i in 0 until numRows) {
                val coeff = a[i][enteringCol]
                if (coeff != 0.0) value[basis[i]] -= coeff * delta
            }
            value[enteringCol] += delta
        }

        /** Solution de la base finale, ou contraintes dont l'artificielle n'a pas pu être annulée. */
        private fun classifyOptimal(): LpSolution {
            val violated = basis.filter { isArtificial[it] && abs(value[it]) > TOLERANCE }
                .map { col -> rowNames[(0 until numRows).first { a0[it][col] != 0.0 }] }
            if (violated.isNotEmpty()) return LpSolution.Infeasible(violated.distinct())
            var objective = 0.0
            for (j in 0 until structuralCount) objective += cost[j] * value[j]
            return LpSolution.Optimal(value.copyOf(structuralCount), objective)
        }
    }
}
