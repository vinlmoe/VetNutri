package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

class DonneesPoidsTest {
    private val naissance = LocalDate(2020, 1, 1)
    private val courbe = courbesCroissanceChien.first()

    private fun pesee(jours: Int, poids: Double, uuid: String? = null) =
        PeseeAnimal(naissance.plus(DatePeriod(days = jours)), poids, uuid)

    private fun Double.proche(attendu: Double) = assertEquals(attendu, this, 1e-3)

    @Test
    fun `avant un an l age s ecrit en mois puis en annees`() {
        val jeune = preparerPoidsSelonAge(naissance, listOf(pesee(61, 3.0)), courbe, ReglageCone())
        assertFalse(jeune.enAnnees)
        jeune.pesees.single().x.toDouble().proche(61 / 30.44)
        val adulte = preparerPoidsSelonAge(naissance, listOf(pesee(61, 3.0), pesee(731, 8.0)), courbe, ReglageCone())
        assertTrue(adulte.enAnnees)
        adulte.pesees.last().x.toDouble().proche(731 / 365.25)
        // La courbe de croissance suit l'unité de l'axe
        assertEquals(jeune.references.first().last().x / 12, adulte.references.first().last().x, 1e-3f)
        assertEquals(courbe.params.size, adulte.references.size)
    }

    @Test
    fun `les axes couvrent les pesees et le cone`() {
        val depart = DepartDuCone(pesee(800, 10.0).date, 10.0, objectif = 8.0)
        val trace = preparerPoidsSelonAge(
            naissance, listOf(pesee(731, 9.0), pesee(800, 10.0)), courbe, ReglageCone(depart, 1.0, 2.0)
        )
        val cone = assertNotNull(trace.cone)
        // Perdre 2 kg sur 10 à 2 % ou à 1 % du poids de départ par semaine
        cone.rapide.last().x.toDouble().proche((800 + 10 * 7) / 30.44 / 12)
        cone.lent.last().x.toDouble().proche((800 + 20 * 7) / 30.44 / 12)
        assertEquals(8f, cone.lent.last().y)
        (trace.pesees + cone.points).forEach {
            assertTrue(it.x in trace.plageX && it.y in trace.plageY, "$it hors de ${trace.plageX} × ${trace.plageY}")
        }
    }

    @Test
    fun `sans pesee ni naissance le graphique garde des axes`() {
        val vide = preparerPoidsSelonAge(naissance, emptyList(), null, ReglageCone())
        assertTrue(vide.plageX.etendue > 0 && vide.plageY.etendue > 0)
        val inconnu = preparerPoidsSelonAge(null, listOf(pesee(10, 5.0)), courbe, ReglageCone())
        assertTrue(inconnu.pesees.isEmpty())
        assertNull(inconnu.cone)
    }

    @Test
    fun `la vue du cone part de la pesee de depart avec une pesee par jour`() {
        val depart = DepartDuCone(pesee(100, 10.0).date, 10.0, objectif = null)
        val pesees = listOf(pesee(50, 11.0), pesee(100, 10.0), pesee(100, 10.1, "autre"), pesee(121, 9.6, "x"))
        val suivi = preparerZoomCone(pesees, ReglageCone(depart, 0.5, 2.0), depart)
        assertEquals(listOf(0f to 10f, 3f to 9.6f), suivi.points.map { it.x to it.y })
        assertEquals(26f, suivi.plageX.endInclusive)
        assertTrue(assertNotNull(suivi.cone).points.all { it.x in suivi.plageX && it.y in suivi.plageY })
    }

    @Test
    fun `la vue de la croissance place les pesees en semaines devant les centiles`() {
        val suivi = preparerZoomCroissance(listOf(pesee(70, 2.5)), naissance, courbe)
        assertEquals(10f to 2.5f, suivi.points.single().let { it.x to it.y })
        assertEquals(courbe.params.map { it.name }.toSet(), suivi.references.keys)
        val mediane = suivi.references.getValue(MEDIANE)
        assertEquals(DEBUT_COURBE_SEMAINES.toFloat(), mediane.first().x)
        assertTrue(suivi.references.values.flatten().all { it.y in suivi.plageY })
    }

    @Test
    fun `le SVG reprend chaque pesee`() {
        val suivi = preparerZoomCroissance(listOf(pesee(70, 2.5), pesee(140, 4.0)), naissance, courbe)
        val svg = svgPoidsParSemaine(suivi, "Semaines")
        assertTrue(svg.startsWith("<svg") && svg.trimEnd().endsWith("</svg>"))
        assertEquals(suivi.points.size, svg.split("<circle").size - 1)
        assertTrue("Semaines" in svg)
        assertFalse("NaN" in svg)
    }

    @Test
    fun `l age s ecrit en mois la premiere annee`() {
        val mois = translate(LocalizationKeys.General.UNIT_MONTH)
        assertEquals("3 $mois", texteAge(100))
        assertEquals("1 ${translate(LocalizationKeys.General.UNIT_YEAR)}", texteAge(370))
        assertEquals("2 ${translate(LocalizationKeys.General.UNIT_YEARS)} 5 $mois", texteAge(900))
    }
}
