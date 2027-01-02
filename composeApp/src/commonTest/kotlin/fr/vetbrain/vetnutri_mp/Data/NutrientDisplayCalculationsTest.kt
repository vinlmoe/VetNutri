package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/**
 * Contribution de chaque ingrédient, conformité d'un apport et graphique à seuils.
 *
 * Chien rapporté par un utilisateur : 28 kg, besoin d'entretien 1497 kcal/j, besoin réel 1078 kcal/j (K2 0,90 × K3
 * 0,80), minimum optimal de 65 g de protéines pour 1000 kcal. Le seuil se calcule sur l'entretien (97,305 g) ; sur le
 * besoin réel (70,07 g), 88 g de protéines paraîtraient suffisants.
 */
class NutrientDisplayCalculationsTest {

    private val depot = InMemoryEquationRepository()
    private val beeChien = 1497.0
    private val besoinReelChien = 1078.0

    private fun alimentAvecProteine(proteine: Double = 20.0) =
        AlimentEv().avecTeneurs(NutrientMain.PROTEINE to proteine)

    /** Référentiel du chien dont une équation complémentaire, enregistrée aussi au dépôt, donne [nutriment]. */
    private suspend fun referenceAvecEquation(nutriment: Nutrient, script: String): ReferenceEv {
        val equation = Equation(
            uuid = "eq", equationScript = script, kind = EquationKind.COMPLEMENTARY_NUTRIENT, nutrient = nutriment,
            ratio = false, specie = Espece.CHIEN
        )
        depot.saveEquation(equation)
        return ReferenceEv(espece = Espece.CHIEN).apply { equationsNut = mutableListOf(equation) }
    }

    /** Une équation du dépôt ne sert que par le référentiel : sans lui, le nutriment reste à zéro. */
    @Test
    fun contributionIngredient_equationComplementaireDuSeulReferentiel() = runTest {
        val ligne = AlimentRation(aliment = alimentAvecProteine(), quantite = 200.0)
        val reference = referenceAvecEquation(NutrientMacro.MG, "PROTEINE*0.1")
        assertEquals(0.0, calculerContributionIngredient(ligne, NutrientMacro.MG, null, depot), 0.001)
        // 20 × 0,1 = 2 pour 100 g, dans 200 g
        assertEquals(4.0, calculerContributionIngredient(ligne, NutrientMacro.MG, reference, depot), 0.001)
    }

    @Test
    fun equationComplementaire_seulementSansValeurEnregistree() = runTest {
        val reference = referenceAvecEquation(
            NutrientMain.ENA, "100-PROTEINE-HUMIDITE-CELLULOSE-CENDRE-LIPIDE"
        )
        suspend fun ena(aliment: AlimentEv) = AlimentRation(aliment = aliment, quantite = 100.0)
            .getNutrientWithComplementary(NutrientMain.ENA, depot, reference)
        assertEquals(0.0, ena(AlimentEv().avecTeneurs(NutrientMain.ENA to 0.0)), "un zéro saisi reste un zéro")
        val sansEna = AlimentEv().avecTeneurs(
            NutrientMain.PROTEINE to 20.0, NutrientMain.HUMIDITE to 10.0, NutrientMain.CELLULOSE to 5.0,
            NutrientMain.CENDRE to 5.0, NutrientMain.LIPIDE to 10.0
        )
        assertEquals(50.0, ena(sansEna))
    }

    @Test
    fun contributionsIngredients_sommeEgaleApportTotal() = runTest {
        val reference = referenceAvecEquation(NutrientMacro.MG, "PROTEINE*0.1")
        val ration = ration(alimentAvecProteine(20.0) to 200.0, alimentAvecProteine(30.0) to 100.0)

        val total = analyserValeursNutritionnellesRationAvecEquations(ration, depot, reference)
            .getValue(NutrientMacro.MG.label).valeur
        val contributions = calculerContributionsIngredients(ration, NutrientMacro.MG, reference, depot)

        assertEquals(7.0, total, 0.001)
        assertEquals(total, contributions.sumOf { it.contribution }, 0.001)
    }

    @Test
    fun contributionsIngredients_aucunePourUnRapport() = runTest {
        val ration = ration(alimentAvecProteine() to 100.0)
        assertTrue(calculerContributionsIngredients(ration, NutrientAnalysis.PCa, null, null).isEmpty())
    }

    private fun referenceProteineOptimin() =
        ReferenceEv(espece = Espece.CHIEN).apply { poserSeuil(NutrientMain.PROTEINE, Reflevel.OPTIMIN, 65.0) }

    private fun apport(nutriment: Nutrient, valeur: Double) = ValeurNutritionnelle(
        nutriment = nutriment, unite = nutriment.ue, valeur = valeur, description = "", complete = true
    )

    private fun conformite(
        apport: ValeurNutritionnelle,
        reference: ReferenceEv = referenceProteineOptimin(),
        cible: Double = besoinReelChien
    ) = calculerConformite(
        apport, reference, beeChien, 28.0, poidsMetabolique = null, matiereSecheKg = null,
        besoinEnergetiqueCible = cible
    )

    private fun graphique(apport: ValeurNutritionnelle, reference: ReferenceEv, expression: TypeExpressionBesoin) =
        assertNotNull(
            calculerBulletGraphData(
                apport, reference, expression, 28.0, poidsMetabolique = null, matiereSecheKg = null,
                besoinEnergetiqueEntretien = beeChien, besoinEnergetiqueCible = besoinReelChien
            )
        )

    @Test
    fun conformite_seuilPour1000Kcal_surLeBesoinDEntretien() {
        // 5000 kcal : besoin réel absurde, sans effet sur un nutriment
        for (cible in listOf(besoinReelChien, 5000.0)) {
            val resultat = assertNotNull(conformite(apport(NutrientMain.PROTEINE, 88.0), cible = cible), "$cible kcal")
            assertEquals(ConformiteStatus.CARENCE, resultat.status, "$cible kcal")
            assertFalse(resultat.isCritical, "un minimum optimal n'est pas critique")
        }
        assertNull(conformite(apport(NutrientMain.PROTEINE, 100.0)))
    }

    /** Sans seuil d'énergie : bande de ±10 % autour du besoin réel, soit 970,2 à 1185,8 kcal. */
    @Test
    fun conformite_energie_autourDuBesoinReel() {
        assertNull(conformite(apport(NutrientMain.ENERGIE, 1000.0), ReferenceEv(espece = Espece.CHIEN)))
    }

    @Test
    fun graphique_seuilPour1000Kcal_convertiParKgSurLeBesoinDEntretien() {
        val apport = apport(NutrientMain.PROTEINE, 88.0)
        val donnees = graphique(apport, referenceProteineOptimin(), TypeExpressionBesoin.PAR_KG)
        // 65 × 1,497 / 28 et 88 / 28
        assertEquals(3.4752, donnees.optiminRef!!, 0.001)
        assertEquals(3.1429, donnees.apport, 0.001)
    }

    @Test
    fun graphique_energie_enPourcentageDuBesoinReel() {
        val donnees = graphique(
            apport(NutrientMain.ENERGIE, 1000.0), ReferenceEv(espece = Espece.CHIEN), TypeExpressionBesoin.PAR_KCAL
        )
        assertEquals(90.0, donnees.minRef!!, 0.001)
        assertEquals(110.0, donnees.maxRef!!, 0.001)
        assertEquals(1000.0 / 1078.0 * 100.0, donnees.apport, 0.001)
    }

    /**
     * Besoin d'entretien inconnu : ni seuil pour 1000 kcal, ni apport pour 1000 kcal ; jamais deux unités sur un
     * même axe.
     */
    @Test
    fun graphique_seuilNonConvertible_nEstPasTrace() {
        val reference = referenceProteineOptimin()
        reference.poserSeuil(NutrientMain.PROTEINE, Reflevel.MIN, 5.0, UnitReqEnum.PERKG)
        val apport = apport(NutrientMain.PROTEINE, 100.0)
        fun donnees(type: TypeExpressionBesoin, bee: Double?) =
            calculerBulletGraphData(apport, reference, type, 10.0, 5.6, bee, bee, matiereSecheKg = null)

        val parKg = donnees(TypeExpressionBesoin.PAR_KG, null)!!
        assertEquals(10.0, parKg.apport, 0.001)
        assertEquals(5.0, parKg.minRef!!, 0.001)
        assertNull(parKg.optiminRef, "65 g pour 1000 kcal ne se compare pas à 10 g/kg")
        assertEquals(11.0, parKg.maxAxis, 0.001)
        assertNull(donnees(TypeExpressionBesoin.PAR_KCAL, null), "apport non convertible")
        assertEquals(6.5, donnees(TypeExpressionBesoin.PAR_KG, 1000.0)!!.optiminRef!!, 0.001)
    }

    /** Un besoin calculé peut dépasser le maximum du référentiel : l'excès, critique, se dit d'abord. */
    @Test
    fun conformite_maximumDepasse_avantLOptimumMinimum() {
        val reference = ReferenceEv(espece = Espece.CHIEN).apply {
            poserSeuil(NutrientMain.PROTEINE, Reflevel.MIN, 20.0, UnitReqEnum.ABSOLUTE)
            poserSeuil(NutrientMain.PROTEINE, Reflevel.OPTIMIN, 150.0, UnitReqEnum.ABSOLUTE)
            poserSeuil(NutrientMain.PROTEINE, Reflevel.MAX, 90.0, UnitReqEnum.ABSOLUTE)
        }
        fun statut(grammes: Double) =
            conformite(apport(NutrientMain.PROTEINE, grammes), reference)?.let { it.status to it.isCritical }
        assertEquals(ConformiteStatus.EXCES to true, statut(100.0))
        assertEquals(ConformiteStatus.CARENCE to false, statut(80.0))
        assertEquals(ConformiteStatus.CARENCE to true, statut(10.0))
    }

    @Test
    fun conformite_niveauEtSensDuSeuilFranchi() {
        fun resultat(statut: ConformiteStatus, critique: Boolean) = ConformiteResult(statut, critique, "")
        assertEquals(NiveauBorne.MALADIE, resultat(ConformiteStatus.EXCES_MALADIE, true).niveau)
        assertEquals(NiveauBorne.CRITIQUE, resultat(ConformiteStatus.CARENCE, true).niveau)
        assertEquals(NiveauBorne.OPTIMAL, resultat(ConformiteStatus.EXCES, false).niveau)
        assertTrue(resultat(ConformiteStatus.CARENCE_MALADIE, true).carence)
        assertFalse(resultat(ConformiteStatus.EXCES, true).carence)
    }

    @Test
    fun seuilFranchi_strictement_sousUneBorneBasseOuAuDessusDUneBorneHaute() {
        assertTrue(Reflevel.OPTIMIN.franchi(9.9, 10.0))
        assertFalse(Reflevel.MIN.franchi(10.0, 10.0))
        assertTrue(Reflevel.MAX.franchi(10.1, 10.0))
        assertFalse(Reflevel.OPTIMAX.franchi(10.0, 10.0))
    }

    @Test
    fun zones_duMinimumAuMaximum() {
        val repere =
            BulletGraphData(12.0, minRef = 10.0, optiminRef = 20.0, optimaxRef = 40.0, maxRef = 50.0, maxAxis = 60.0)
        assertEquals(
            listOf(
                ZoneRepere(0.0, 10.0, NiveauZone.HORS_LIMITES), ZoneRepere(10.0, 20.0, NiveauZone.HORS_OPTIMUM),
                ZoneRepere(20.0, 40.0, NiveauZone.OPTIMUM), ZoneRepere(40.0, 50.0, NiveauZone.HORS_OPTIMUM),
                ZoneRepere(50.0, 60.0, NiveauZone.HORS_LIMITES)
            ),
            repere.zones()
        )
    }

    @Test
    fun zones_sansMinimumNiMaximum() {
        val repere =
            BulletGraphData(12.0, minRef = null, optiminRef = 20.0, optimaxRef = null, maxRef = null, maxAxis = 60.0)
        assertEquals(
            listOf(ZoneRepere(0.0, 20.0, NiveauZone.HORS_OPTIMUM), ZoneRepere(20.0, 60.0, NiveauZone.OPTIMUM)),
            repere.zones()
        )
    }

    /** Un diviseur nul ne donne pas de valeur : l'apport brut porterait une unité fausse. */
    @Test
    fun baseQuantite_facteur() {
        fun facteur(base: BaseQuantite) = base.facteur(quantite = 200.0, matiereSeche = 50.0, energieKcal = 800.0)
        assertEquals(0.5, assertNotNull(facteur(BaseQuantite.CENT_G_RATION)), 1e-9)
        assertEquals(2.0, assertNotNull(facteur(BaseQuantite.CENT_G_MATIERE_SECHE)), 1e-9)
        assertEquals(1.25, assertNotNull(facteur(BaseQuantite.MILLE_KCAL)), 1e-9)
        assertEquals(0.2988, assertNotNull(facteur(BaseQuantite.MILLE_KJ)), 0.0005)
        BaseQuantite.entries.forEach { assertNull(it.facteur(0.0, 0.0, 0.0)) }
    }

    @Test
    fun compositionEtOrigineEnergetique_enPartsDuTotal() {
        fun apport(nutriment: NutrientMain, valeur: Double) =
            nutriment.label to ValeurNutritionnelle(nutriment, nutriment.ue, valeur, "", complete = true)
        val valeurs = mapOf(
            apport(NutrientMain.PROTEINE, 20.0), apport(NutrientMain.LIPIDE, 10.0), apport(NutrientMain.HUMIDITE, 70.0)
        )
        assertEquals(
            listOf(NutrientMain.HUMIDITE to 70.0, NutrientMain.PROTEINE to 20.0, NutrientMain.LIPIDE to 10.0),
            calculerComposition(valeurs).map { it.nutriment to it.pourcentage }
        )
        val (proteines, lipides) = calculerOrigineEnergetique(valeurs)
        assertEquals(80.0, proteines.quantite, 1e-9)
        assertEquals(100.0 * 80.0 / 170.0, proteines.pourcentage, 1e-9)
        assertEquals(90.0, lipides.quantite, 1e-9)
        assertTrue(calculerComposition(emptyMap()).isEmpty())
    }

    @Test
    fun valeursParCategorie_categoriesPuisNutrimentsDansLOrdreDAffichage() {
        val valeurs = listOf(NutrientMacro.MG, NutrientMain.LIPIDE, NutrientMain.PROTEINE)
            .associate { it.name to ValeurNutritionnelle(it, it.ue, 1.0, "", complete = true) }
        val groupes = grouperNutrimentsParCategorie(valeurs)
        assertEquals(listOf("BASE", "MACRO"), groupes.keys.toList())
        assertEquals(
            listOf(NutrientMain.PROTEINE, NutrientMain.LIPIDE).sortedBy { it.ordinal },
            groupes.getValue("BASE").map { (_, valeur) -> valeur.nutriment }
        )
    }
}
