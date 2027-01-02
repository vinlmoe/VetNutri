package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Référentiel : seuils par nutriment et niveau, équations rassemblées, coefficients K sans doublon. */
class ReferenceEvTest {

    private val biblio = BiblioRef(firstAuthor = "Dupont", year = 2020, consistent = 1)
    private val reference = ReferenceEv(nom = "Ref test", espece = Espece.CHIEN)

    private fun proteines(niveau: Reflevel, valeur: Double) =
        reference.definirNutriment(valeur, NutrientMain.PROTEINE, niveau, UnitReqEnum.PERKG, biblio)

    @Test
    fun seuilAbsent() {
        assertFalse(reference.contientNutriment(NutrientMain.PROTEINE, Reflevel.MIN))
        assertEquals(-1.0, reference.obtenirNutriment(NutrientMain.PROTEINE, Reflevel.MIN))
        assertNull(reference.obtenirNutrimentRef(NutrientMain.PROTEINE, Reflevel.MIN))
        assertEquals("", reference.obtenirBiblioNutriment(NutrientMain.PROTEINE, Reflevel.MIN).firstAuthor)
    }

    @Test
    fun seuilDefini_seRelitAvecSaSource() {
        proteines(Reflevel.MIN, 20.0)
        assertTrue(reference.contientNutriment(NutrientMain.PROTEINE, Reflevel.MIN))
        assertEquals(20.0, reference.obtenirNutriment(NutrientMain.PROTEINE, Reflevel.MIN))
        assertNotNull(reference.obtenirNutrimentRef(NutrientMain.PROTEINE, Reflevel.MIN))
        assertEquals(biblio, reference.obtenirBiblioNutriment(NutrientMain.PROTEINE, Reflevel.MIN))
    }

    @Test
    fun seuils_independantsParNiveauEtParNutriment() {
        proteines(Reflevel.MIN, 10.0)
        proteines(Reflevel.MAX, 30.0)
        reference.definirNutriment(1.5, NutrientMacro.CAL, Reflevel.MIN, UnitReqEnum.PERKG, biblio)
        assertEquals(10.0, reference.obtenirNutriment(NutrientMain.PROTEINE, Reflevel.MIN))
        assertEquals(30.0, reference.obtenirNutriment(NutrientMain.PROTEINE, Reflevel.MAX))
        assertEquals(1.5, reference.obtenirNutriment(NutrientMacro.CAL, Reflevel.MIN))
    }

    @Test
    fun seuilRedefini_remplaceLePrecedent() {
        proteines(Reflevel.MIN, 20.0)
        proteines(Reflevel.MIN, 35.0)
        assertEquals(35.0, reference.obtenirNutriment(NutrientMain.PROTEINE, Reflevel.MIN))
    }

    @Test
    fun seuilSupprime_aSonSeulNiveau() {
        proteines(Reflevel.MIN, 10.0)
        proteines(Reflevel.MAX, 30.0)
        reference.supprimerNutriment(NutrientMain.PROTEINE, Reflevel.MIN)
        assertFalse(reference.contientNutriment(NutrientMain.PROTEINE, Reflevel.MIN))
        assertTrue(reference.contientNutriment(NutrientMain.PROTEINE, Reflevel.MAX))
    }

    @Test
    fun toutesLesEquations_seulementCellesQuiOntUnNom() {
        assertTrue(reference.obtenirToutesEquations().isEmpty())
        reference.equationBEE = Equation(name = "", equationScript = "BW * 70")
        assertTrue(reference.obtenirToutesEquations().isEmpty())
        reference.equationBEE = Equation(name = "BEE", equationScript = "BW * 70")
        reference.equationBW = Equation(name = "BW", equationScript = "BW ^ 0.75")
        reference.equationsNut.add(Equation(name = "Prot", equationScript = "BW * 2"))
        assertEquals(3, reference.obtenirToutesEquations().size)
    }

    @Test
    fun coefficients_memeDescriptionEtMemeValeurGardesUneFois() {
        val cas = listOf(
            Triple("Normal" to 1.0, "Élevé" to 1.2, 2),
            Triple("Normal" to 1.0, "Normal" to 1.0, 1),
            Triple("normal" to 1.0, "NORMAL" to 1.0, 1),
            Triple("Normal" to 1.0, "Normal" to 1.2, 2)
        )
        for ((premier, second, attendu) in cas) {
            reference.modk1 = coefficients(premier, second)
            reference.deduplicateCoefficients()
            assertEquals(attendu, reference.modk1.size, "$premier et $second")
        }
    }

    @Test
    fun coefficients_dedoublonnesDansChaqueListe() {
        reference.modk2 = coefficients("A" to 1.0, "A" to 1.0)
        reference.modk3 = coefficients("B" to 1.0, "B" to 1.0)
        reference.deduplicateCoefficients()
        assertEquals(1, reference.modk2.size)
        assertEquals(1, reference.modk3.size)
    }

    private fun coefficients(vararg valeurs: Pair<String, Double>) =
        valeurs.map { (nom, k) -> CoefP(description = nom, coef = k, groupUUID = 0) }.toMutableList()
}
