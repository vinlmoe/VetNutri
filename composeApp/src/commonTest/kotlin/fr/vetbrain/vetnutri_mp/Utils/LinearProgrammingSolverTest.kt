package fr.vetbrain.vetnutri_mp.Utils

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Programmation linéaire : optimum calculé à la main, bornes, contraintes incompatibles et modèles de formule. */
class LinearProgrammingSolverTest {

    private val tolerance = 1e-4

    private fun contrainte(nom: String, sens: LpConstraintSense, borne: Double, vararg coefficients: Double) =
        LpConstraint(nom, coefficients, sens, borne)

    private fun optimum(variables: List<LpVariable>, vararg contraintes: LpConstraint) =
        assertIs<LpSolution.Optimal>(LinearProgrammingSolver.solve(LpModel(variables, contraintes.toList())))

    private fun enCause(variable: LpVariable, vararg contraintes: LpConstraint): List<String> {
        val solution = LinearProgrammingSolver.solve(LpModel(listOf(variable), contraintes.toList()))
        return assertIs<LpSolution.Infeasible>(solution).violatedConstraints
    }

    @Test
    fun uneVariable_versLaBorneQuiLaRetient() {
        val cas = listOf(
            Triple(LpVariable("x", upperBound = 100.0), contrainte("x >= 10", LpConstraintSense.GE, 10.0, 1.0), 10.0),
            Triple(LpVariable("x", upperBound = 50.0), contrainte("x = 7", LpConstraintSense.EQ, 7.0, 1.0), 7.0),
            // Maximiser x : sa borne propre passe avant la contrainte
            Triple(
                LpVariable("x", upperBound = 3.0, objectiveCoefficient = -1.0),
                contrainte("x <= 10", LpConstraintSense.LE, 10.0, 1.0), 3.0
            )
        )
        for ((variable, contrainte, attendu) in cas) {
            assertEquals(attendu, optimum(listOf(variable), contrainte).values.single(), tolerance, contrainte.name)
        }
    }

    @Test
    fun sommeMinimale_atteintExactementSaBorne() {
        val variables = listOf("x", "y").map { LpVariable(it, upperBound = 6.0, objectiveCoefficient = 1.0) }
        val solution = optimum(variables, contrainte("x + y >= 10", LpConstraintSense.GE, 10.0, 1.0, 1.0))
        assertEquals(10.0, solution.objectiveValue, tolerance)
        assertEquals(10.0, solution.values.sum(), tolerance)
    }

    /** Protéines et fibres au gramme : A (0,3 ; 0,05), B (0,1 ; 0,2), C sans rien ; la masse totale est minimale. */
    @Test
    fun troisAliments_leSeulPlusRicheEnProteines() {
        val solution = optimum(
            listOf("A", "B", "C").map { LpVariable(it, objectiveCoefficient = 1.0) },
            contrainte("protéines >= 60", LpConstraintSense.GE, 60.0, 0.3, 0.1, 0.0),
            contrainte("fibres >= 8", LpConstraintSense.GE, 8.0, 0.05, 0.2, 0.0),
            contrainte("fibres <= 30", LpConstraintSense.LE, 30.0, 0.05, 0.2, 0.0)
        )
        // 200 g de A : 60 g de protéines avec le moins de matière, et 10 g de fibres
        listOf(200.0, 0.0, 0.0).forEachIndexed { i, attendu -> assertEquals(attendu, solution.values[i], tolerance) }
        assertEquals(200.0, solution.objectiveValue, tolerance)
    }

    @Test
    fun contraintesIncompatibles_nommees() {
        val conflit = enCause(
            LpVariable("x", upperBound = 100.0),
            contrainte("x <= 5", LpConstraintSense.LE, 5.0, 1.0), contrainte("x >= 10", LpConstraintSense.GE, 10.0, 1.0)
        )
        assertTrue("x >= 10" in conflit, "$conflit")
        // Un aliment verrouillé dépasse déjà le maximum : il ne reste qu'une quantité négative aux autres
        val depasse = contrainte("x <= -5", LpConstraintSense.LE, -5.0, 1.0)
        assertTrue("x <= -5" in enCause(LpVariable("x", objectiveCoefficient = 1.0), depasse))
    }

    /** Deux contraintes identiques donnent deux pivots à égalité : la règle de Bland évite de tourner en rond. */
    @Test
    fun contraintesIdentiques_resolutionQuiSeTermine() {
        val modele = LpModel(
            listOf("x", "y").map { LpVariable(it, objectiveCoefficient = -1.0) },
            listOf("c1", "c2").map { contrainte(it, LpConstraintSense.LE, 10.0, 1.0, 1.0) }
        )
        val solution = assertIs<LpSolution.Optimal>(LinearProgrammingSolver.solve(modele, maxIterations = 500))
        assertEquals(10.0, solution.values.sum(), tolerance)
    }

    /**
     * Modèles de la taille d'une formule d'aliment (parts de somme 1, dizaines de seuils à écart pénalisé), où une
     * pénalité mal dosée donne des parts infinies ou fausses. Aucun mélange tiré au hasard ne doit faire mieux que
     * l'optimum annoncé.
     */
    @Test
    fun modelesDeFormule_resultatFiniEtJamaisBattu() {
        val hasard = Random(7)
        repeat(80) { cas ->
            val n = hasard.nextInt(3, 10)
            val seuils = List(hasard.nextInt(20, 70)) {
                val echelle = if (hasard.nextInt(5) == 0) hasard.nextDouble(0.01, 500.0) else 1.0
                val coefficients = DoubleArray(n) { (hasard.nextDouble() - 0.45) * echelle }
                coefficients to (if (hasard.nextBoolean()) 1000.0 else 50.0)
            }
            val couts = DoubleArray(n) { hasard.nextDouble() - 0.3 }
            val variables = List(n) { LpVariable("x$it", 0.0, 1.0, couts[it]) } +
                seuils.mapIndexed { i, (_, penalite) -> LpVariable("e$i", objectiveCoefficient = penalite) }
            val somme = DoubleArray(variables.size) { if (it < n) 1.0 else 0.0 }
            val contraintes = listOf(LpConstraint("somme", somme, LpConstraintSense.EQ, 1.0)) +
                seuils.mapIndexed { i, (c, _) ->
                    val coefficients =
                        DoubleArray(variables.size) { if (it < n) c[it] else if (it == n + i) 1.0 else 0.0 }
                    LpConstraint("s$i", coefficients, LpConstraintSense.GE, 0.0)
                }
            fun cout(x: DoubleArray): Double = (0 until n).sumOf { couts[it] * x[it] } +
                seuils.sumOf { (c, penalite) -> penalite * maxOf(0.0, -(0 until n).sumOf { c[it] * x[it] }) }

            val resultat = LinearProgrammingSolver.solve(LpModel(variables, contraintes))
            val (valeurs, optimum) = assertIs<LpSolution.Optimal>(resultat, "cas $cas")
            val parts = valeurs.copyOf(n)
            assertEquals(1.0, parts.sum(), 1e-9, "cas $cas")
            assertTrue(parts.all { it > -1e-9 && it < 1.0 + 1e-9 }, "cas $cas")
            assertEquals(optimum, cout(parts), 1e-6 * (1.0 + optimum), "cas $cas")
            repeat(300) { essai ->
                val brut = DoubleArray(n) { hasard.nextDouble().let { v -> v * v * v } }
                // Loin de l'optimum, puis de plus en plus près
                val pas = if (essai < 100) 1.0 else 0.01
                val x = DoubleArray(n) { (1.0 - pas) * parts[it] + pas * brut[it] / brut.sum() }
                assertTrue(cout(x) >= optimum - 1e-7 * (1.0 + optimum), "cas $cas : ${cout(x)} < $optimum")
            }
        }
    }
}
