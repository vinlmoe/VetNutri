package fr.vetbrain.vetnutri_mp.Data.PoidsChien

import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.TypeAnimalTroupeau
import fr.vetbrain.vetnutri_mp.Data.WeightDate
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.StadePhysio
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Préparation des entrées depuis la fiche, refus, plancher et ration proposée. */
class PrevisionPoidsChienTest {

    private val debut = LocalDate(2026, 1, 5)
    private val adulte =
        ReferenceEv(uuid = "adulte", nom = "Chien adulte", espece = Espece.CHIEN, stadePhysio = StadePhysio.ADULTE)

    /** Ration du cas A : 620 kcal/j, 10,4 g de protéines et 3,3 g de lipides pour 100 kcal. */
    private val apports = mapOf("rA" to ApportRation(620.0, 10.4 * 6.2, 3.3 * 6.2))

    private fun consultation(jour: Int, poids: Double?, ideal: Double? = 22.0) = ConsultationEv(
        uuid = "c$jour", date = debut + DatePeriod(days = jour), weight = poids, idealWeight = ideal,
        referenceGeneraleId = "adulte",
        rations = mutableListOf(Ration(uuid = "rA", name = "Ration A", actual = true)),
        selectionPrevisionPoids = SelectionRationsPrevision(actuelles = listOf("rA"), proposees = listOf("rA"))
    )

    /** Chien du cas C : 30 kg, poids idéal 22 kg, pesées à J28 et J56. */
    private fun chienCasC(vararg jours: Pair<Int, Double>) = AnimalEv(uuid = "chien", nom = "Rex").apply {
        consultations = (listOf(consultation(0, 30.0)) + jours.map { (j, p) -> consultation(j, p) }).toMutableList()
    }

    /** Chien venu à une seule consultation, au jour 0. */
    private fun chienVuUneFois(poids: Double?, ideal: Double? = 22.0) =
        AnimalEv(uuid = "chien").apply { consultations = mutableListOf(consultation(0, poids, ideal)) }

    private fun pesee(jour: Int, poids: Double) =
        mutableListOf(WeightDate(refAnimal = "chien", date = debut + DatePeriod(days = jour), value = poids))

    private fun preparer(
        animal: AnimalEv,
        reference: ReferenceEv? = adulte,
        apports: Map<String, ApportRation> = this.apports
    ) = PreparateurPrevision.preparer(animal, animal.consultations.associate { it.uuid to reference }, apports)

    private fun pret(
        animal: AnimalEv,
        reference: ReferenceEv? = adulte,
        apports: Map<String, ApportRation> = this.apports
    ) = preparer(animal, reference, apports)
        .let { assertIs<PreparationPrevision.Pret>(it, "préparation refusée : $it") }

    private fun assertRefus(motif: MotifRefus, animal: AnimalEv, reference: ReferenceEv? = adulte) {
        val refus = assertIs<PreparationPrevision.Refus>(preparer(animal, reference), motif.name)
        assertEquals(listOf(motif), refus.motifs)
    }

    private fun calculer(preparation: PreparationPrevision.Pret) =
        CalculPrevision.calculer(preparation, ReglagesPrevisionPoids(), 26)

    @Test
    fun casC_depuisLaFiche_rationProposeeEtBlocageSousPlancher() {
        val p = pret(chienCasC(28 to 28.4, 56 to 27.0))
        assertEquals(listOf(PeriodeRation(0, 620.0)), p.entrees.rations)
        assertEquals(56, p.entrees.jourConsultation)
        assertEquals(ModePrevision.PERTE_DE_POIDS, p.entrees.mode)
        val semaines = (182 - 56) / 7
        val r = CalculPrevision.calculer(p, ReglagesPrevisionPoids(EtatModulePrevision.ACTIF, 55.0), semaines)
        assertEquals(2, r.peseesUtilisees.size)
        assertEquals(97.3726, r.mApparent.moyenne, 0.01)
        val proposition = assertNotNull(r.proposition)
        assertEquals(182, proposition.jourCible)
        assertEquals(444.80, proposition.kcalParJour, 0.5)
        // 55 × 22^0,75 ≈ 559 kcal/j : la ration à 445 kcal/j est bloquée
        assertTrue(proposition.sousPlancher)
        assertTrue(proposition.bloquee)

        val permissif = CalculPrevision.calculer(p, ReglagesPrevisionPoids(EtatModulePrevision.ACTIF, 30.0), semaines)
        assertFalse(permissif.proposition!!.bloquee)
    }

    @Test
    fun sansPeseeUtilisable_aucuneRationProposee() {
        // Seule la consultation de début : prévision et déficits, mais pas de ration calculée
        val r = calculer(pret(chienCasC()))
        assertTrue(r.peseesUtilisees.isEmpty())
        assertNull(r.proposition)
        assertEquals(4, r.niveauxDeficit.size)
        assertTrue(r.bande.isNotEmpty())
        // Une pesée à J10 (moins de 14 j après le début) n'est pas utilisable non plus
        val r2 = calculer(pret(chienCasC().apply { weightHistory = pesee(10, 29.5) }))
        assertTrue(r2.peseesUtilisees.isEmpty())
        assertNull(r2.proposition)
    }

    @Test
    fun peseeMoinsDe14JoursApresUnChangement_exclueDepuisLaFiche() {
        val animal = chienCasC(28 to 28.4, 56 to 27.0).apply {
            // À J28, la ration passe à 530 kcal/j (ration actuelle de J56) ; pesée à J40 dans l'historique
            consultations[2].rations = mutableListOf(Ration(uuid = "rB", name = "B", actual = true))
            consultations[2].selectionPrevisionPoids =
                SelectionRationsPrevision(actuelles = listOf("rB"), proposees = listOf("rB"))
            weightHistory = pesee(40, 27.6)
        }
        val p = pret(animal, apports = apports + ("rB" to ApportRation(530.0, 10.4 * 5.3, 3.3 * 5.3)))
        assertEquals(listOf(PeriodeRation(0, 620.0), PeriodeRation(28, 530.0)), p.entrees.rations)
        assertEquals(listOf(28, 56), calculer(p).peseesUtilisees.map { it.jour })
    }

    @Test
    fun rationPasseeNonDatee_estimationDesactivee() {
        val animal = chienCasC(28 to 28.4, 56 to 27.0).apply {
            consultations[1].selectionPrevisionPoids =
                SelectionRationsPrevision(actuelles = emptyList(), proposees = listOf("rA"))
        }
        val p = pret(animal)
        assertNotNull(p.estimationDesactivee)
        assertNull(calculer(p).proposition)
    }

    @Test
    fun poidsIdealNonSaisi_entretienAuPoidsActuel() {
        val p = pret(chienVuUneFois(20.0, ideal = null))
        assertEquals(20.0, p.entrees.chien.poidsIdeal)
        assertEquals(ModePrevision.ENTRETIEN, p.entrees.mode)
        assertTrue(Avertissement.POIDS_IDEAL_NON_SAISI in p.avertissements)
    }

    @Test
    fun refus_horsDuDomaineDuModele() {
        assertRefus(MotifRefus.ESPECE, chienCasC().apply { specieId = Espece.CHAT.label })
        assertRefus(MotifRefus.TROUPEAU, chienCasC().apply { typesTroupeau = mutableListOf(TypeAnimalTroupeau()) })
        val malade = chienCasC().apply { consultations[0].referencesMaladies = mutableListOf("renale") }
        assertRefus(MotifRefus.MALADIE, malade)
        assertRefus(MotifRefus.GESTATION_LACTATION, chienCasC().apply { consultations[0].coefGes = 1 })
        assertRefus(MotifRefus.GESTATION_LACTATION, chienCasC().apply { consultations[0].coefLact = 1 })
    }

    @Test
    fun refus_referentielAbsentOuNonAdulte() {
        assertRefus(MotifRefus.REFERENTIEL_ABSENT, chienCasC(), reference = null)
        val stades = listOf(StadePhysio.CROISSANCE, StadePhysio.GESTATION, StadePhysio.LACTATION, StadePhysio.HOSPIT)
        for (stade in stades) {
            val reference = ReferenceEv(uuid = "r", espece = Espece.CHIEN, stadePhysio = stade)
            assertRefus(MotifRefus.STADE_NON_ADULTE, chienCasC(), reference)
        }
    }

    @Test
    fun refus_priseDePoids_etExtrapolation() {
        assertRefus(MotifRefus.PRISE_DE_POIDS, chienVuUneFois(20.0))
        assertTrue(Avertissement.EXTRAPOLATION_NON_VALIDEE in pret(chienVuUneFois(21.5)).avertissements)
    }

    @Test
    fun refus_donneesManquantesOuNonPlausibles() {
        assertRefus(MotifRefus.POIDS_INITIAL_ABSENT, chienVuUneFois(null))
        assertRefus(MotifRefus.DONNEES_NON_PLAUSIBLES, chienVuUneFois(300.0, ideal = 250.0))
        assertRefus(MotifRefus.DONNEES_NON_PLAUSIBLES, chienCasC(28 to 3.0))
        assertRefus(MotifRefus.AUCUNE_CONSULTATION, AnimalEv(uuid = "chien"))
        val sansRation = chienVuUneFois(30.0)
            .apply { consultations.single().selectionPrevisionPoids = SelectionRationsPrevision() }
        assertRefus(MotifRefus.RATION_ABSENTE, sansRation)
    }

    @Test
    fun suiviPlusLongQue52Semaines_refuseSiDebutMarque() {
        val animal = chienCasC(400 to 25.0).apply {
            consultations[0].selectionPrevisionPoids =
                SelectionRationsPrevision(listOf("rA"), listOf("rA"), debutSuivi = true)
        }
        assertRefus(MotifRefus.SUIVI_TROP_LONG, animal)
        // Sans début marqué, le suivi commence à la plus ancienne consultation des 52 dernières semaines
        val libre = chienCasC(400 to 25.0).consultations.sortedBy { it.date }
        assertEquals("c400", PreparateurPrevision.consultationsDuSuivi(libre).first().uuid)
    }

    @Test
    fun selectionParDefaut_actuellesEtOrdonnance() {
        val c = ConsultationEv(
            rations = mutableListOf(
                Ration(uuid = "a", actual = true),
                Ration(uuid = "p", actual = false),
                Ration(uuid = "q", actual = false)
            ),
            prescriptionSelectedRationIds = mutableListOf("p")
        )
        assertEquals(SelectionRationsPrevision(listOf("a"), proposees = listOf("p")), c.selectionPrevision())
        // Sans ordonnance : la dernière ration proposée
        c.prescriptionSelectedRationIds = mutableListOf()
        assertEquals(SelectionRationsPrevision(listOf("a"), proposees = listOf("q")), c.selectionPrevision())
    }

    @Test
    fun sommeDeRations_additionneEnergieEtComposition() {
        val apports = mapOf("x" to ApportRation(300.0, 30.0, 10.0), "y" to ApportRation(100.0, 10.0, null))
        val s = PreparateurPrevision.somme(listOf("x", "y"), apports)!!
        assertEquals(400.0, s.kcal)
        assertEquals(40.0, s.proteinesG)
        assertNull(s.lipidesG)
        assertNull(PreparateurPrevision.composition(s))
    }

    @Test
    fun besoinSansDeficit_besoinStandardFoisTousLesKSaufK4() {
        val ref = ReferenceEv(uuid = "adulte", espece = Espece.CHIEN, stadePhysio = StadePhysio.ADULTE).apply {
            equationBEE = Equation(equationScript = "100 * BW ^ 0.75")
        }
        val animal = chienCasC().apply {
            consultations[0].apply {
                k1Value = 1.1
                k2Value = 1.2
                k3Value = 0.9
                k4Value = 0.8
                k5Value = 1.05
                coefficientAjustement = 0.95
            }
        }
        val p = pret(animal, ref)
        // Besoin standard au poids idéal (22 kg) × K1 × K2 × K3 × K5 × ajustement, sans K4
        val attendu = 100 * 22.0.pow(0.75) * 1.1 * 1.2 * 0.9 * 1.05 * 0.95
        assertEquals(attendu, p.entrees.besoinSansDeficit!!, 1e-6)
        assertTrue(Avertissement.BESOIN_STANDARD_INDISPONIBLE !in p.avertissements)
        val niveaux = calculer(p).niveauxDeficit
        assertEquals(4, niveaux.size)
        listOf(0.4, 0.5, 0.6, 0.7).zip(niveaux).forEach { (f, n) -> assertEquals(f * attendu, n.kcalParJour, 1e-6) }
        // Sans équation de besoin : niveaux rapportés à EI0, avec avertissement
        val sans = pret(chienCasC())
        assertNull(sans.entrees.besoinSansDeficit)
        assertTrue(Avertissement.BESOIN_STANDARD_INDISPONIBLE in sans.avertissements)
    }

    @Test
    fun rationProposeeHorsOrdonnance_retenueParDefaut_laCourbeDescend() {
        fun animal(vararg proposees: String): AnimalEv {
            val actuelle = Ration(uuid = "act", name = "Actuelle", actual = true)
            val rations = proposees.map { Ration(uuid = it, name = "Proposée $it", actual = false) }
            val consultation = ConsultationEv(
                uuid = "c", date = debut, weight = 30.0, idealWeight = 22.0, referenceGeneraleId = "adulte",
                rations = (listOf(actuelle) + rations).toMutableList()
            )
            return AnimalEv(uuid = "x", consultations = mutableListOf(consultation))
        }
        val apportsDeficit = mapOf(
            "act" to ApportRation(1250.0, 130.0, 44.0),
            "p1" to ApportRation(620.0, 64.5, 20.5),
            "p2" to ApportRation(700.0, 72.8, 23.1)
        )
        val une = pret(animal("p1"), apports = apportsDeficit)
        assertEquals(listOf(PeriodeRation(0, 620.0)), une.entrees.rations)
        assertEquals("Proposée p1", une.entrees.nomsRationsFutures)
        assertTrue(Avertissement.RATION_ACTUELLE_POURSUIVIE !in une.avertissements)
        val poidsAJ84 = calculer(une).bande.first { it.first == 84 }.second.moyenne
        assertTrue(poidsAJ84 < 27.0, "la ration déficitaire doit faire baisser le poids")

        // Plusieurs propositions sans choix : la dernière, avec un avertissement
        val deux = pret(animal("p1", "p2"), apports = apportsDeficit)
        assertEquals(700.0, deux.entrees.rations.single().kcalParJour)
        assertTrue(Avertissement.DERNIERE_RATION_PROPOSEE_RETENUE in deux.avertissements)
    }
}
