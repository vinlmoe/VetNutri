package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/** Ce qui manque à une consultation, consultation de suivi et dernier poids connu. */
class EtatConsultationTest {

    private val jour = LocalDate(2026, 12, 22)
    private val croissance = ReferenceEv(uuid = "ref", nom = "Croissance")
        .apply { equationBEE = Equation(equationScript = "(254-135*BW/AW)*BW^0.75") }

    @Test
    fun consultationVide_ditToutCeQuiManque() {
        val m = ConsultationEv(uuid = "c").copy(date = null, weight = null).manques(emptyList())
        assertTrue(m.date)
        assertTrue(m.poids)
        assertTrue(m.referentiel)
    }

    @Test
    fun variableDuReferentiel_manquanteTantQuElleNEstPasSaisie() {
        val c = ConsultationEv(uuid = "c", date = jour, weight = 5.0, referenceGeneraleId = "ref")
        assertEquals(listOf(VariableKind.AdultWeight), c.manques(listOf(croissance)).variables)
        assertTrue(c.manques(emptyList()).complete, "référentiels pas encore lus : rien d'inventé")
        val saisie = c.copy(suppVarp = mutableListOf(SupplementalvariableP(VariableKind.AdultWeight, 25.0)))
        assertTrue(saisie.manques(listOf(croissance)).complete)
    }

    @Test
    fun troupeau_lesGroupesRemplacentPoidsEtReferentiel() {
        val c = ConsultationEv(uuid = "c", date = jour)
        assertTrue(c.manques(emptyList(), emptyList()).complete)
        assertEquals(listOf("Chiots"), c.manques(emptyList(), listOf("Chiots")).groupes)
    }

    @Test
    fun suivi_reprendTraitementMaisPasLesMesures() {
        val origine = ConsultationEv(
            uuid = "c", date = LocalDate(2026, 11, 3), weight = 12.0, idealWeight = 10.0, BCS = 7,
            observation = "Boiterie", referenceGeneraleId = "ref", k1Value = 0.8,
            rations = mutableListOf(Ration(uuid = "r", idConsult = "c", name = "Ménagère"))
        )
        val suivi = origine.consultationDeSuivi(jour)
        assertEquals(jour, suivi.date)
        assertNull(suivi.weight)
        assertNull(suivi.BCS)
        assertEquals("", suivi.observation)
        assertEquals(10.0, suivi.idealWeight)
        assertEquals(0.8, suivi.k1Value)
        assertEquals(listOf("Ménagère"), suivi.rations.map { it.name })
        assertNotEquals("c", suivi.uuid)
        assertTrue(suivi.manques(emptyList()).poids)
        assertEquals(12.0, origine.weight)
        assertEquals(12.0 to LocalDate(2026, 11, 3), dernierPoidsConnu(listOf(origine), suivi))
    }

    @Test
    fun dernierPoids_ignoreLesConsultationsPosterieures() {
        fun c(id: String, mois: Int, poids: Double?) =
            ConsultationEv(uuid = id, date = LocalDate(2026, mois, 1), weight = poids)
        val toutes = listOf(c("a", 3, 10.0), c("b", 5, 11.0), c("s", 6, null), c("z", 9, 14.0))
        assertEquals(11.0, dernierPoidsConnu(toutes, toutes[2])?.first)
        assertNull(dernierPoidsConnu(toutes, toutes[0]))
    }

    /** La semaine de gestation d'il y a un mois donnerait le besoin d'il y a un mois. */
    @Test
    fun suivi_semaineDeGestationOuDeLactationARessaisir() {
        fun v(k: VariableKind, x: Double) = SupplementalvariableP(k, x)
        val origine = ConsultationEv(
            uuid = "c", date = LocalDate(2026, 11, 3), weight = 12.0,
            suppVarp = mutableListOf(
                v(VariableKind.WeekGestation, 3.0), v(VariableKind.WeekLactation, 0.0),
                v(VariableKind.AdultWeight, 25.0), v(VariableKind.LitterSize, 6.0)
            ),
            parametresTroupeau = mutableListOf(
                ParametresTypeTroupeau(
                    "b", nombre = 30, poids = 60.0, variables = mapOf("wG" to 18.0, "wL" to 1.0, "L" to 2.0)
                )
            ),
            rations = mutableListOf(
                Ration(
                    uuid = "e", idConsult = "c", name = "Étape",
                    suppVarp = mutableListOf(v(VariableKind.WeekGestation, 7.0))
                )
            )
        )
        val suivi = origine.consultationDeSuivi(jour)
        assertEquals(listOf(VariableKind.AdultWeight, VariableKind.LitterSize), suivi.suppVarp.map { it.variable })
        assertEquals(mapOf("L" to 2.0), suivi.parametresTroupeau.single().variables)
        assertEquals(listOf(7.0), suivi.rations.single().suppVarp.map { it.varue }, "étape prévue, pas mesurée")
        assertEquals(4, origine.suppVarp.size)
        // Une duplication, elle, reprend tout
        assertEquals(4, origine.dupliquer(jour).suppVarp.size)
    }
}
