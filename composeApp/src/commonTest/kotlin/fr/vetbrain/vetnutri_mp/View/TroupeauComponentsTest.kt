package fr.vetbrain.vetnutri_mp.View

import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.ParametresTypeTroupeau
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.TypeAnimalTroupeau
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Groupes d'un troupeau dont le besoin ne peut pas être calculé, et nombres affichés. */
class TroupeauComponentsTest {

    private val brebis = TypeAnimalTroupeau(id = "b", nom = "Brebis", nombre = 30, poids = 60.0)
    private val agneaux = TypeAnimalTroupeau(id = "a", nom = "Agneaux", nombre = 40, poids = 15.0)

    private val parametresBrebis = ParametresTypeTroupeau("b", nombre = 30, poids = 60.0, referenceId = "ref")

    private fun consultation(vararg parametres: ParametresTypeTroupeau) =
        ConsultationEv(parametresTroupeau = mutableListOf(*parametres))

    private fun incomplets(consultation: ConsultationEv, references: List<ReferenceEv>? = null) =
        groupesIncompletsTroupeau(listOf(brebis, agneaux), consultation, references)

    @Test
    fun groupesIncomplets_referentielOuPoidsManquant() {
        val sansPoids = ParametresTypeTroupeau("a", nombre = 40, poids = 0.0, referenceId = "ref")
        assertEquals(listOf("Agneaux"), incomplets(consultation(parametresBrebis, sansPoids)))
        // Sans paramètres : valeurs du troupeau, sans référentiel → tous incomplets
        assertEquals(listOf("Brebis", "Agneaux"), incomplets(ConsultationEv()))
    }

    @Test
    fun groupesIncomplets_groupeSansIndividuIgnore() {
        val sansIndividu = ParametresTypeTroupeau("a", nombre = 0)
        assertTrue(incomplets(consultation(parametresBrebis, sansIndividu)).isEmpty())
    }

    @Test
    fun groupesIncomplets_referentielIntrouvableOuKNonPositif() {
        val consultation = consultation(
            parametresBrebis.copy(referenceId = "supprime"),
            ParametresTypeTroupeau("a", nombre = 40, poids = 15.0, referenceId = "ref", k = 0.0)
        )
        assertEquals(listOf("Brebis", "Agneaux"), incomplets(consultation, listOf(ReferenceEv(uuid = "ref"))))
        // Référentiels non chargés : l'existence n'est pas vérifiée, seul K reste bloquant
        assertEquals(listOf("Agneaux"), incomplets(consultation))
    }

    @Test
    fun typesParDefaut_especeDeLaFiche() {
        val types = typesTroupeauParDefaut(Espece.CHEVAL)
        assertEquals(Espece.CHEVAL, types.single().especeEnum())
        assertNull(typesTroupeauParDefaut().single().espece)
    }

    @Test
    fun formatage_nombresEtGrammes() {
        val nombres = mapOf(
            1234.6 to "1235", 12.5 to "12.5", 0.125 to "0.125", null to "—", Double.NaN to "—", -2.5 to "-2.50",
            0.0 to "0"
        )
        for ((nombre, attendu) in nombres) assertEquals(attendu, formaterNombreTroupeau(nombre), "$nombre")
        assertEquals("250.0 g", formaterGrammesTroupeau(250.0))
        assertEquals("1.50 kg", formaterGrammesTroupeau(1500.0))
    }

    /** Une variable non saisie laisse le besoin du groupe inconnu, donc le troupeau sans répartition. */
    @Test
    fun groupesIncomplets_variableNonSaisie() {
        fun complement(uuid: String, script: String) = ReferenceEv(uuid = uuid, maladie = true).apply {
            equationsNut = mutableListOf(Equation(equationScript = script, kind = EquationKind.ENERCOMP))
        }
        val references = listOf(
            ReferenceEv(uuid = "ref").apply { equationBEE = Equation(equationScript = "100 * BW ^ 0.75 + wG") },
            complement("mal", "D * BW"),
            complement("autre", "CW * BW") // non retenu par la consultation
        )
        fun incomplets(variables: Map<String, Double>, references: List<ReferenceEv>?): List<String> {
            val consultation = consultation(parametresBrebis.copy(variables = variables))
                .copy(referencesMaladies = mutableListOf("mal"))
            return groupesIncompletsTroupeau(listOf(brebis), consultation, references)
        }
        assertEquals(listOf("Brebis"), incomplets(emptyMap(), references))
        assertEquals(listOf("Brebis"), incomplets(mapOf("wG" to 3.0), references), "distance du référentiel de maladie")
        assertTrue(incomplets(mapOf("wG" to 0.0, "D" to 2.0), references).isEmpty())
        assertTrue(incomplets(emptyMap(), null).isEmpty(), "référentiels pas encore lus")
    }
}
