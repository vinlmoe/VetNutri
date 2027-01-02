package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Data.DonneesInitiales
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** L'éditeur d'équations reconnaît exactement les variables que le calcul renseigne. */
class VariablesEquationTest {

    @Test
    fun equationsLivrees_neCitentQueDesVariablesConnues() {
        val scripts = DonneesInitiales.donnees.equations.map { it.script }
        assertTrue(scripts.size > 20)
        val inconnues = scripts.flatMap(ExpressionEvaluator::extraireVariables).distinct()
            .filterNot(VariablesEquation::estConnue)
        assertEquals(emptyList(), inconnues)
    }

    @Test
    fun variablesProposees_toutesReconnuesEtNommees() {
        val proposees = VariablesEquation.proposees()
        assertEquals(proposees.size, proposees.map { it.second }.distinct().size)
        for ((libelle, texte) in proposees) {
            assertTrue(VariablesEquation.estConnue(texte), texte)
            assertTrue("($texte)" in libelle, "« $libelle » montre la variable ajoutée")
        }
        // Chaque variable de l'animal figure dans le menu
        assertTrue(proposees.map { it.second }.containsAll(VariableKind.entries.map { it.label }))
    }

    @Test
    fun variableInconnue_signalee() {
        assertFalse(VariablesEquation.estConnue("POIDS_DE_LA_LUNE"))
        assertNull(VariablesEquation.libelle("POIDS_DE_LA_LUNE"))
    }
}
