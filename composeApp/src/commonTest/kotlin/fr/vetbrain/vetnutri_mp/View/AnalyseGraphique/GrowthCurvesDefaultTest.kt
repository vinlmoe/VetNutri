package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.SupplementalvariableP
import fr.vetbrain.vetnutri_mp.Enumer.Sex
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Graph
import fr.vetbrain.vetnutri_mp.Utils.LiensReference
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Courbes de croissance : choix de la courbe d'un animal, valeurs publiées et références citées. */
class GrowthCurvesDefaultTest {

    private val toutesLesCourbes = courbesCroissanceChien + courbesCroissanceChat

    private fun CurveP.mediane() = params.single { it.name == "50%" }

    private fun courbeChien(sexe: Sex, poidsMax: Double?): String =
        courbesCroissanceChien[indexCourbeCroissanceParDefaut(courbesCroissanceChien, sexe, poidsMax)].description

    @Test
    fun `chien male de 32 kg recoit la courbe male 30-40 kg`() {
        assertEquals(Graph.CURVE_DOG_MALE_30_40, courbeChien(Sex.MALE_ENTIER, 32.0))
    }

    @Test
    fun `la classe de poids suit le plus grand poids connu`() {
        assertEquals(Graph.CURVE_DOG_FEMALE_LT_6_5, courbeChien(Sex.FEMELLE_ENTIERE, 4.0))
        assertEquals(Graph.CURVE_DOG_FEMALE_6_5_9, courbeChien(Sex.FEMELLE_STERILISEE, 6.5))
        assertEquals(Graph.CURVE_DOG_MALE_9_15, courbeChien(Sex.MALE_CASTRE, 12.0))
        assertEquals(Graph.CURVE_DOG_MALE_15_30, courbeChien(Sex.MALE_ENTIER, 29.9))
        assertEquals(Graph.CURVE_DOG_FEMALE_30_40, courbeChien(Sex.FEMELLE_ENTIERE, 55.0))
    }

    @Test
    fun `sans poids la plus petite classe du sexe`() {
        assertEquals(Graph.CURVE_DOG_MALE_LT_6_5, courbeChien(Sex.MALE_ENTIER, null))
    }

    @Test
    fun `chat selon le sexe`() {
        val femelle = indexCourbeCroissanceParDefaut(courbesCroissanceChat, Sex.FEMELLE_STERILISEE, 4.0)
        val male = indexCourbeCroissanceParDefaut(courbesCroissanceChat, Sex.MALE_ENTIER, 5.0)
        assertEquals(Graph.CURVE_CAT_FEMALE, courbesCroissanceChat[femelle].description)
        assertEquals(Graph.CURVE_CAT_MALE, courbesCroissanceChat[male].description)
    }

    private fun consultation(
        date: String,
        poidsAdulte: Double?,
        poids: Double? = null,
        nec: Int? = null,
        poidsIdeal: Double? = null
    ) = ConsultationEv(
        date = LocalDate.parse(date),
        weight = poids,
        BCS = nec,
        idealWeight = poidsIdeal,
        suppVarp = listOfNotNull(poidsAdulte?.let { SupplementalvariableP(VariableKind.AdultWeight, it) })
            .toMutableList()
    )

    @Test
    fun `chiot de 8 kg avec un poids adulte de 35 kg recoit la courbe 30-40 kg`() {
        val consultations = listOf(consultation("2026-05-01", 35.0))
        val poids = poidsReferenceCourbeCroissance(consultations, poidsDernierConnu = 8.0)
        assertEquals(35.0, poids)
        assertEquals(Graph.CURVE_DOG_MALE_30_40, courbeChien(Sex.MALE_ENTIER, poids))
    }

    @Test
    fun `le poids adulte de la consultation la plus recente l emporte`() {
        val consultations =
            listOf(consultation("2026-03-01", 20.0), consultation("2026-06-01", 25.0), consultation("2026-07-01", null))
        assertEquals(25.0, poidsReferenceCourbeCroissance(consultations, poidsDernierConnu = 12.0))
    }

    @Test
    fun `chien en surpoids classe d apres son poids ideal estime`() {
        // 32 kg, NEC 7/9 : poids idéal estimé 26,7 kg, donc classe [15-30] kg et non [30-40] kg
        val poids = poidsReferenceCourbeCroissance(listOf(consultation("2026-10-25", null, 32.0, 7)), 32.0)
        assertEquals(32.0 * 100 / 120, poids)
        assertEquals(Graph.CURVE_DOG_MALE_15_30, courbeChien(Sex.MALE_ENTIER, poids))
    }

    @Test
    fun `le poids ideal saisi passe avant l estimation`() {
        val consultations = listOf(consultation("2026-10-25", null, 32.0, 7, poidsIdeal = 31.0))
        assertEquals(31.0, poidsReferenceCourbeCroissance(consultations, 32.0))
    }

    @Test
    fun `sans NEC le poids de la derniere consultation et non le maximum`() {
        val consultations = listOf(consultation("2025-01-10", null, 40.0), consultation("2026-10-25", null, 28.0))
        assertEquals(28.0, poidsReferenceCourbeCroissance(consultations, 28.0))
    }

    @Test
    fun `sans consultation pesee le dernier poids connu`() {
        assertEquals(12.0, poidsReferenceCourbeCroissance(listOf(consultation("2026-10-25", null)), 12.0))
        assertNull(poidsReferenceCourbeCroissance(emptyList(), null))
    }

    @Test
    fun `les centiles ne se croisent jamais`() {
        for (courbe in toutesLesCourbes) {
            val centiles = listOf("0.4%", "2%", "9%", "25%", "50%", "75%", "91%", "98%", "99.6%")
            assertEquals(centiles, courbe.params.map { it.name }, courbe.description)
            var avant = List(9) { 0.0 }
            for (jours in DEBUT_COURBE_SEMAINES * 7..courbe.ageMax * 30) {
                val poids = courbe.params.map { calculerPoidsCroissanceSemaines(it, jours / 7.0) }
                assertEquals(poids.sorted(), poids, "${courbe.description}, $jours jours")
                assertTrue(poids.zip(avant).all { (p, a) -> p > a }, "${courbe.description}, $jours jours")
                avant = poids
            }
        }
    }

    /** Médianes à 26 semaines relevées sur les figures de Salt et coll. (PLoS ONE 2017 et 2022). */
    @Test
    fun `les medianes suivent les figures publiees en semaines`() {
        val publiees = mapOf(
            Graph.CURVE_DOG_FEMALE_LT_6_5 to 2.20, Graph.CURVE_DOG_MALE_LT_6_5 to 2.51,
            Graph.CURVE_DOG_FEMALE_6_5_9 to 4.10, Graph.CURVE_DOG_MALE_6_5_9 to 4.81,
            Graph.CURVE_DOG_FEMALE_9_15 to 6.40, Graph.CURVE_DOG_MALE_9_15 to 7.70,
            Graph.CURVE_DOG_FEMALE_15_30 to 16.29, Graph.CURVE_DOG_MALE_15_30 to 18.93,
            Graph.CURVE_DOG_FEMALE_30_40 to 20.54, Graph.CURVE_DOG_MALE_30_40 to 23.70,
            Graph.CURVE_CAT_MALE to 3.29, Graph.CURVE_CAT_FEMALE to 2.50
        )
        assertEquals(publiees.keys, toutesLesCourbes.map { it.description }.toSet())
        for (courbe in toutesLesCourbes) {
            val publiee = publiees.getValue(courbe.description)
            // 3 % : écart de lecture et d'ajustement ; quatre semaines par mois donnerait de 4 à 8 % de moins
            val ecart = 0.03 * publiee
            val enMois = calculerPoidsCroissance(courbe.mediane(), 26 * 7 / JOURS_PAR_MOIS)
            assertEquals(publiee, enMois, ecart, courbe.description)
            assertEquals(publiee, calculerPoidsCroissanceSemaines(courbe.mediane(), 26.0), ecart, courbe.description)
        }
    }

    @Test
    fun `un age en mois ou en semaines donne le meme poids`() {
        val mediane = courbesCroissanceChien.first().mediane()
        for (jours in listOf(56, 91, 182, 365)) {
            val enSemaines = calculerPoidsCroissanceSemaines(mediane, jours / 7.0)
            assertEquals(enSemaines, calculerPoidsCroissance(mediane, jours / JOURS_PAR_MOIS), 1e-9, "$jours jours")
        }
    }

    /** Médianes des pesées publiées, triées comme dans les articles (docs/courbes_croissance/recaler_debut.py). */
    @Test
    fun `le debut des courbes suit les pesees publiees`() {
        val a6et9semaines = mapOf(
            Graph.CURVE_DOG_FEMALE_LT_6_5 to (0.77 to 0.95),
            Graph.CURVE_DOG_MALE_LT_6_5 to (0.77 to 1.01),
            Graph.CURVE_DOG_FEMALE_6_5_9 to (1.09 to 1.50),
            Graph.CURVE_DOG_FEMALE_9_15 to (1.41 to 2.22),
            Graph.CURVE_DOG_FEMALE_15_30 to (2.81 to 4.63),
            Graph.CURVE_DOG_FEMALE_30_40 to (3.40 to 5.31),
            Graph.CURVE_DOG_MALE_6_5_9 to (1.18 to 1.72),
            Graph.CURVE_DOG_MALE_9_15 to (1.59 to 2.40),
            Graph.CURVE_DOG_MALE_15_30 to (2.90 to 5.04),
            Graph.CURVE_DOG_MALE_30_40 to (3.49 to 5.83),
            Graph.CURVE_CAT_MALE to (0.68 to 1.00),
            Graph.CURVE_CAT_FEMALE to (0.64 to 1.00)
        )
        for (courbe in toutesLesCourbes) {
            val (a6, a9) = a6et9semaines.getValue(courbe.description)
            // 12 % : la chienne de 15 à 30 kg, dont la courbe est déjà un peu basse à 12 semaines
            assertEquals(a6, calculerPoidsCroissanceSemaines(courbe.mediane(), 6.0), 0.12 * a6, courbe.description)
            assertEquals(a9, calculerPoidsCroissanceSemaines(courbe.mediane(), 9.0), 0.08 * a9, courbe.description)
        }
    }

    @Test
    fun `la partie publiee ne change pas et le raccord est continu`() {
        for (courbe in toutesLesCourbes) {
            val raccord = courbe.debutPublie.toDouble()
            assertEquals(if (courbe in courbesCroissanceChien) 12.0 else 8.0, raccord)
            for (param in courbe.params) {
                val ajustee = param.copy(debut = null)
                for (semaine in listOf(raccord, raccord + 1, 26.0, 52.0)) {
                    val publie = calculerPoidsCroissanceSemaines(ajustee, semaine)
                    assertEquals(publie, calculerPoidsCroissanceSemaines(param, semaine), courbe.description)
                }
                val auRaccord = calculerPoidsCroissanceSemaines(param, raccord)
                val justeAvant = calculerPoidsCroissanceSemaines(param, raccord - 1e-6)
                assertEquals(auRaccord, justeAvant, 1e-5, courbe.description)
            }
        }
    }

    @Test
    fun `rien n est trace avant six semaines`() {
        for (courbe in toutesLesCourbes) {
            assertEquals(6 * 7 / JOURS_PAR_MOIS, courbe.agesTraces.first(), 1e-9)
            assertEquals((2..courbe.ageMax).map { it.toDouble() }, courbe.agesTraces.drop(1))
        }
    }

    /** Adresses citées par ces courbes, sans répétition. */
    private fun adresses(courbes: List<CurveP>, reference: (CurveP) -> String) =
        courbes.flatMap { LiensReference.liens(reference(it)) }.map { it.adresse }.toSet()

    @Test
    fun `chaque courbe cite sa publication et les pesees de son debut`() {
        val plos = "https://doi.org/10.1371/journal.pone"
        val liverpool = "https://doi.org/10.17638/datacat.liverpool.ac.uk"
        assertEquals(setOf("$plos.0182064"), adresses(courbesCroissanceChien) { it.biblioRef })
        assertEquals(setOf("$plos.0277531"), adresses(courbesCroissanceChat) { it.biblioRef })
        assertEquals(setOf("$liverpool/377"), adresses(courbesCroissanceChien) { it.donneesRef })
        assertEquals(setOf("$liverpool/1456"), adresses(courbesCroissanceChat) { it.donneesRef })
    }

    @Test
    fun `chaque courbe a son nom dans un document`() {
        val noms = courbesCroissanceChien.map { it.cle }
        assertEquals(noms.distinct(), noms)
        assertTrue(noms.containsAll(listOf("male-0-6.5", "femelle-6.5-9", "male-15-30")), "$noms")
        assertEquals(setOf("male", "femelle"), courbesCroissanceChat.map { it.cle }.toSet())
    }
}
