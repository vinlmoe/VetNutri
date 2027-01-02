package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.ConstantesChienV2
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.EtatModulePrevision
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.PropositionRation
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.ReglagesPrevisionPoids
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.SelectionRationsPrevision
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.aliment
import fr.vetbrain.vetnutri_mp.Data.avecTeneurs
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Data.poserSeuil
import fr.vetbrain.vetnutri_mp.Data.ration
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.StadePhysio
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.EquationRepository
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import fr.vetbrain.vetnutri_mp.Repository.InMemoryPrevisionPoidsRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** Les trois états du drapeau et la journalisation des calculs. */
@OptIn(ExperimentalCoroutinesApi::class)
class PrevisionPoidsViewModelTest {

    private val reference = ReferenceEv(uuid = "adulte", espece = Espece.CHIEN, stadePhysio = StadePhysio.ADULTE)

    /** 400 kcal, 26 g de protéines et 8 g de lipides pour 100 g ; 155 g = 620 kcal/j. */
    private val croquettes = aliment(
        "Croquettes", NutrientMain.ENERGIE to 400.0, NutrientMain.PROTEINE to 26.0, NutrientMain.LIPIDE to 8.0
    )

    private fun animal(): AnimalEv {
        val debut = LocalDate(2026, 1, 5)
        fun consultation(jour: Int, poids: Double) = ConsultationEv(
            uuid = "c$jour", idAnim = "chien", date = debut + DatePeriod(days = jour), weight = poids,
            idealWeight = 22.0, referenceGeneraleId = "adulte",
            rations = mutableListOf(ration(croquettes to 155.0).copy(uuid = "r$jour", name = "R", actual = true)),
            selectionPrevisionPoids = SelectionRationsPrevision(listOf("r$jour"), listOf("r$jour"))
        )
        return AnimalEv(uuid = "chien", nom = "Rex").apply {
            consultations = mutableListOf(consultation(0, 30.0), consultation(28, 28.4), consultation(56, 27.0))
        }
    }

    private fun depot(etat: EtatModulePrevision) = InMemoryPrevisionPoidsRepository(ReglagesPrevisionPoids(etat))

    private fun viewModel(
        depot: InMemoryPrevisionPoidsRepository,
        reference: ReferenceEv = this.reference,
        equations: EquationRepository? = null
    ) = UnconfinedTestDispatcher().let { d ->
        PrevisionPoidsViewModel({ id -> reference.takeIf { it.uuid == id } }, equations, depot, d, d)
    }

    private fun referenceQuiExige(
        nutriment: Nutrient,
        seuil: Double = 500.0,
        unite: UnitReqEnum = UnitReqEnum.PERKCAL,
        bee: String = "130*BW^0.75"
    ) = ReferenceEv(uuid = "adulte", espece = Espece.CHIEN, stadePhysio = StadePhysio.ADULTE).apply {
        equationBW = Equation(uuid = "bw", equationScript = "BW^0.75")
        equationBEE = Equation(uuid = "bee", equationScript = bee)
        poserSeuil(nutriment, Reflevel.MIN, seuil, unite)
    }

    /** Ration proposée par le module actif. */
    private suspend fun proposition(
        reference: ReferenceEv,
        chien: AnimalEv = animal(),
        equations: EquationRepository? = null
    ): PropositionRation {
        val vm = viewModel(depot(EtatModulePrevision.ACTIF), reference, equations)
        val etat = assertIs<EtatPrevision.Resultat>(vm.calculerPour(chien, vm.reglages.value, 18))
        return assertNotNull(etat.resultat.proposition)
    }

    private fun teneursInconnues(nutriment: Nutrient) =
        translate("prevision.propose.teneursInconnues", nomTraduitNutriment(nutriment))

    @Test
    fun off_aucunCalcul() = runTest {
        val depot = depot(EtatModulePrevision.OFF)
        val vm = viewModel(depot)
        vm.calculer(animal())
        assertEquals(EtatPrevision.Inactif, vm.etat.value)
        assertTrue(depot.calculs.isEmpty())
        assertFalse(vm.reglages.value.calculer)
        assertFalse(vm.reglages.value.afficher)
    }

    @Test
    fun silencieux_calculeEtJournaliseSansAfficher() = runTest {
        val depot = depot(EtatModulePrevision.SILENCIEUX)
        val vm = viewModel(depot)
        val etat = vm.calculerPour(animal(), vm.reglages.value, 18)
        assertIs<EtatPrevision.Resultat>(etat)
        assertFalse(vm.reglages.value.afficher)
        assertEquals(1, depot.calculs.size)
        val calcul = depot.calculs.single()
        assertEquals(ConstantesChienV2.VERSION, calcul.modelVersion)
        assertEquals("SILENCIEUX", calcul.moduleState)
        assertTrue("\"pesees\"" in calcul.inputsJson && "\"rations\"" in calcul.inputsJson)
        assertTrue("\"mApparent\"" in calcul.resultsJson && "\"rationProposee\"" in calcul.resultsJson)
        // Un même calcul n'est pas journalisé deux fois
        vm.calculerPour(animal(), vm.reglages.value, 18)
        assertEquals(1, depot.calculs.size)
    }

    @Test
    fun actif_calculeAfficheEtJournalise() = runTest {
        val depot = depot(EtatModulePrevision.ACTIF)
        val vm = viewModel(depot)
        assertTrue(vm.reglages.value.afficher)
        val etat = vm.calculerPour(animal(), vm.reglages.value, 18)
        assertIs<EtatPrevision.Resultat>(etat)
        // 155 g à 400 kcal/100 g = 620 kcal/j ; 26 g/100 g ⇒ 6,5 g de protéines pour 100 kcal
        assertEquals(620.0, etat.resultat.entrees.rations.single().kcalParJour, 1e-9)
        assertEquals(6.5, etat.resultat.entrees.chien.composition.proteines, 1e-9)
        assertNotNull(etat.resultat.proposition)
        assertEquals("ACTIF", depot.calculs.single().moduleState)
    }

    @Test
    fun desactiver_remetInactif() = runTest {
        val depot = depot(EtatModulePrevision.ACTIF)
        val vm = viewModel(depot)
        vm.modifierReglages(ReglagesPrevisionPoids(EtatModulePrevision.OFF))
        assertEquals(EtatPrevision.Inactif, vm.etat.value)
        assertEquals(EtatModulePrevision.OFF, depot.lireReglages().etat)
    }

    /** Sans besoin d'entretien, les apports essentiels ne sont pas contrôlés : la proposition le dit. */
    @Test
    fun controleDesApports_impossible_estDit() = runTest {
        val controlee = proposition(referenceQuiExige(NutrientMain.PROTEINE))
        assertEquals(listOf(nomTraduitNutriment(NutrientMain.PROTEINE)), controlee.carences)
        assertNull(controlee.controleImpossible)
        val inconnue = proposition(referenceQuiExige(NutrientMain.PROTEINE, bee = "130*BW^0.75 + wG"))
        assertTrue(inconnue.carences.isEmpty())
        assertTrue(assertNotNull(inconnue.controleImpossible).isNotBlank())
        // Calcium absent de la fiche de l'aliment : ni carence annoncée, ni silence
        val teneurInconnue = proposition(referenceQuiExige(NutrientMacro.CAL))
        assertTrue(teneurInconnue.carences.isEmpty())
        assertEquals(teneursInconnues(NutrientMacro.CAL), teneurInconnue.controleImpossible)
    }

    /** Rapport Ca/P et aliment à 0 g : une teneur inconnue ne compte que si elle change l'apport. */
    @Test
    fun controleDesApports_rapportEtAlimentNonDistribue() = runTest {
        val equations = InMemoryEquationRepository()
        fun chienNourri(modifier: MutableList<AlimentRation>.() -> Unit) =
            animal().apply { consultations.last().rations.single().alimentMutableList.modifier() }

        // Protéines sûrement insuffisantes : l'aliment sans teneur n'est pas distribué
        val avecNonDistribue = chienNourri { add(AlimentRation(aliment = aliment("Sans teneur"), quantite = 0.0)) }
        val carence = proposition(referenceQuiExige(NutrientMain.PROTEINE), avecNonDistribue, equations)
        assertEquals(listOf(nomTraduitNutriment(NutrientMain.PROTEINE)), carence.carences)
        assertNull(carence.controleImpossible)

        fun viande(nom: String, vararg teneurs: Pair<Nutrient, Double>) = aliment(
            nom, NutrientMain.ENERGIE to 100.0, NutrientMain.PROTEINE to 10.0, NutrientMain.LIPIDE to 5.0
        ).avecTeneurs(*teneurs)
        // Ca/P de 1 dans l'aliment de base ; l'autre a les teneurs données
        suspend fun rapport(seuil: Double, vararg teneurs: Pair<Nutrient, Double>): PropositionRation {
            val lignes = ration(
                viande("base", NutrientMacro.CAL to 1.0, NutrientMacro.PHOS to 1.0) to 400.0,
                viande("viande", *teneurs) to 200.0
            ).alimentMutableList
            val chien = chienNourri {
                clear()
                addAll(lignes)
            }
            return proposition(referenceQuiExige(NutrientAnalysis.PCa, seuil, UnitReqEnum.RATIO), chien, equations)
        }
        // Phosphore inconnu (rapport trop haut), puis calcium inconnu (trop bas)
        for (seulConnu in listOf<Nutrient>(NutrientMacro.CAL, NutrientMacro.PHOS)) {
            val inconnu = rapport(0.9, seulConnu to 1.0)
            assertTrue(inconnu.carences.isEmpty(), seulConnu.label)
            assertEquals(teneursInconnues(NutrientAnalysis.PCa), inconnu.controleImpossible, seulConnu.label)
        }
        // Tout est connu : contrôle ordinaire
        val connu = rapport(0.9, NutrientMacro.CAL to 1.0, NutrientMacro.PHOS to 1.0)
        assertTrue(connu.carences.isEmpty())
        assertNull(connu.controleImpossible)
        val insuffisant = rapport(1.1, NutrientMacro.CAL to 1.0, NutrientMacro.PHOS to 1.0)
        assertEquals(listOf(nomTraduitNutriment(NutrientAnalysis.PCa)), insuffisant.carences)
    }
}
