package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import fr.vetbrain.vetnutri_mp.View.calculerRatioHeatMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/**
 * Seuils par kg de matière sèche, sur un lapin de 2 kg (FEDIAF 2024 : énergie digestible 105 kcal/kg^0,75, seuils de
 * l'adulte par kg à 12 % d'humidité, divisés par 0,88) nourri d'un seul fourrage déshydraté, à son besoin d'énergie.
 */
class MatiereSecheTest {

    private val equations = InMemoryEquationRepository()
    private val poids = 2.0
    private val metabolique = 1.681792830507429
    private val bee = 105.0 * metabolique

    /** Fourrage ou concentré du lapin : énergie digestible en kcal/100 g, puis teneurs en %. */
    private fun fourrage(nom: String, kcal: Double, humidite: Double, proteines: Double, ndf: Double, calcium: Double) =
        aliment(
            nom, NutrientMain.HUMIDITE to humidite, NutrientMain.PROTEINE to proteines, NutrientMain.NDF to ndf,
            NutrientMacro.CAL to calcium
        ).apply { energieParEspece = mapOf("LAPIN" to kcal) }

    private val herbe = fourrage("herbe", 196.0, humidite = 10.0, proteines = 14.6, ndf = 48.8, calcium = 0.53)
    private val luzerne = fourrage("luzerne", 179.0, humidite = 9.4, proteines = 16.2, ndf = 40.9, calcium = 2.12)
    private val tourteau = fourrage("tourteau", 300.0, humidite = 12.0, proteines = 44.0, ndf = 12.0, calcium = 0.3)

    /** Aliment dont l'humidité n'est pas connue. */
    private val inconnu = aliment("mélange", NutrientMain.PROTEINE to 15.0)
        .apply { energieParEspece = mapOf("LAPIN" to 250.0) }
    private val humiditeInconnue = translate("matiereSeche.humiditeInconnue", "mélange")

    private fun reference(
        vararg seuils: Triple<Nutrient, Reflevel, Double>,
        unite: UnitReqEnum = UnitReqEnum.PERKGDM,
        facteur: Double = 1.0
    ) = ReferenceEv(uuid = "lapin", nom = "Lapin adulte", espece = Espece.LAPIN).apply {
        equationBW = Equation(equationScript = "BW ^ 0.75")
        equationBEE = Equation(equationScript = "105 * BW ^ 0.75")
        seuils.forEach { (nutriment, niveau, valeur) -> poserSeuil(nutriment, niveau, valeur * facteur, unite) }
    }

    private val calciumMaximal = Triple(NutrientMacro.CAL, Reflevel.MAX, 10 / 0.88)
    private val fediaf = arrayOf<Triple<Nutrient, Reflevel, Double>>(
        Triple(NutrientMain.PROTEINE, Reflevel.MIN, 120 / 0.88),
        Triple(NutrientMain.PROTEINE, Reflevel.OPTIMAX, 170 / 0.88),
        Triple(NutrientMain.NDF, Reflevel.MIN, 300 / 0.88),
        Triple(NutrientMain.NDF, Reflevel.OPTIMAX, 450 / 0.88),
        Triple(NutrientMacro.CAL, Reflevel.MIN, 5 / 0.88),
        calciumMaximal
    )

    private fun statut(valeur: ValeurNutritionnelle, reference: ReferenceEv, ration: Ration) =
        calculerConformite(valeur, reference, bee, poids, metabolique, ration.matiereSecheKg())?.status

    private suspend fun conformites(ration: Ration, reference: ReferenceEv): Map<String, ConformiteStatus?> {
        val valeurs = analyserValeursNutritionnellesRationAvecEquations(ration, equations, reference)
        return listOf(NutrientMain.PROTEINE.label, NutrientMain.NDF.label, NutrientMacro.CAL.label)
            .associateWith { statut(valeurs.getValue(it), reference, ration) }
    }

    @Test
    fun matiereSecheDeLaRation() {
        assertEquals(0.09 + 0.0453, ration(herbe to 100.0, luzerne to 50.0).matiereSecheKg()!!, 1e-12)
        // Un aliment à humidité inconnue : rien n'est supposé ; à 0 g il ne compte pas
        val partielle = ration(herbe to 100.0, inconnu to 10.0)
        assertNull(partielle.matiereSecheKg())
        assertEquals(listOf("mélange"), partielle.alimentsSansHumidite())
        assertEquals(0.09, ration(herbe to 100.0, inconnu to 0.0).matiereSecheKg()!!, 1e-12)
        assertNull(ration().matiereSecheKg())
        // Matière sèche saisie, ou complément des constituants
        assertEquals(80.0, matiereSechePour100g(aliment("a", NutrientMain.DM to 80.0))!!, 1e-12)
    }

    @Test
    fun fourragesAuBesoinDEnergie() = runTest {
        val seuils = reference(*fediaf)
        // Herbe : 81,1 g de matière sèche, NDF 542 g/kg au-dessus de 511
        val herbeAuBesoin = ration(herbe to bee / 1.96)
        assertEquals(81.086, herbeAuBesoin.matiereSecheKg()!! * 1000, 1e-3)
        val jugementHerbe = mapOf("PROTEINE" to null, "NDF" to ConformiteStatus.EXCES, "CAL" to null)
        assertEquals(jugementHerbe, conformites(herbeAuBesoin, seuils))
        // Luzerne : calcium 23,4 g/kg, le double du maximum
        val luzerneAuBesoin = ration(luzerne to bee / 1.79)
        assertEquals(89.379, luzerneAuBesoin.matiereSecheKg()!! * 1000, 1e-3)
        assertEquals(
            mapOf("PROTEINE" to null, "NDF" to null, "CAL" to ConformiteStatus.EXCES),
            conformites(luzerneAuBesoin, seuils)
        )
        // Moitié de la quantité : mêmes concentrations, même jugement ; la quantité se juge sur l'énergie
        assertEquals(jugementHerbe, conformites(ration(herbe to bee / 3.92), seuils))
        // Les mêmes seuils pour 1000 kcal (aliment de référence à 10 MJ/kg et 12 % d'humidité) déclarent l'herbe trop
        // riche en protéines
        val parEnergie = reference(*fediaf, unite = UnitReqEnum.PERKCAL, facteur = 0.88 / 2.390)
        assertEquals(ConformiteStatus.EXCES, conformites(herbeAuBesoin, parEnergie)["PROTEINE"])
    }

    @Test
    fun humiditeInconnue_seuilNonCompareEtAlimentNomme() = runTest {
        val seuils = reference(*fediaf)
        val ration = ration(luzerne to 100.0, inconnu to 10.0)
        for (nutriment in listOf<Nutrient>(NutrientMain.PROTEINE, NutrientMacro.CAL)) {
            val valeur = ValeurNutritionnelle(nutriment, nutriment.ue, 1000.0, "", complete = true)
            assertNull(statut(valeur, seuils, ration), nutriment.label)
        }
        assertEquals(humiditeInconnue, listOf(seuils).texteMatiereSecheInconnue(ration))
        assertNull(listOf(seuils).texteMatiereSecheInconnue(ration(luzerne to 100.0)))
        // Sans seuil par kg de matière sèche, l'humidité n'a pas à être connue
        assertNull(listOf(reference(*fediaf, unite = UnitReqEnum.PERKCAL)).texteMatiereSecheInconnue(ration))
    }

    @Test
    fun affichageParKgDeMatiereSeche() {
        val seuils = reference(*fediaf)
        val quantite = bee / 1.96
        val kg = ration(herbe to quantite).matiereSecheKg()!!
        val proteines = quantite * 0.146
        val apport =
            ValeurNutritionnelle(NutrientMain.PROTEINE, NutrientMain.PROTEINE.ue, proteines, "", complete = true)
        val (valeur, unite) =
            calculerAffichageNutriment(apport, TypeExpressionBesoin.PAR_KG_MS, metabolique, poids, bee, kg)
        assertEquals(GraphFormattingUtils.formatSmartDecimal(146 / 0.9), valeur)
        assertEquals("g" + translate("affichageUnite.kgMatiereSeche"), unite)
        fun graphique(expression: TypeExpressionBesoin, matiereSecheKg: Double?) =
            calculerBulletGraphData(apport, seuils, expression, poids, metabolique, bee, bee, matiereSecheKg)
        val graphique = graphique(TypeExpressionBesoin.PAR_KG_MS, kg)!!
        assertEquals(162.2222, graphique.apport, 1e-3)
        assertEquals(136.3636, graphique.minRef!!, 1e-3)
        assertEquals(193.1818, graphique.optimaxRef!!, 1e-3)
        // Le même repère pour 1000 kcal : 136,4 g/kg × 0,0811 kg / 0,1766
        val pour1000Kcal = graphique(TypeExpressionBesoin.PAR_KCAL, kg)!!
        assertEquals(136.3636 * kg / bee * 1000, pour1000Kcal.minRef!!, 1e-3)
        // Matière sèche inconnue : ni apport ni seuil dans cette unité
        assertNull(graphique(TypeExpressionBesoin.PAR_KG_MS, null))
    }

    @Test
    fun carteDesAliments_compareSurLaMatiereSecheDeLAliment() = runTest {
        suspend fun rapport(aliment: AlimentEv) = calculerRatioHeatMap(
            aliment, NutrientMain.PROTEINE, Reflevel.MIN, reference(*fediaf), null, bee, poids, metabolique, 1960.0
        )
        assertEquals(146 / 0.9 / (120 / 0.88), rapport(herbe), 1e-9)
        assertEquals(0.0, rapport(inconnu))
    }

    private suspend fun resoudre(
        ration: Ration,
        reference: ReferenceEv,
        energie: Double = bee,
        verrou: AlimentEv? = null
    ) = adjustRationByConstraints(
        ration,
        ration.alimentMutableList.map { AlimentAdjustmentData(alimentRation = it, isLocked = it.aliment === verrou) },
        reference, energie, energie, poids, metabolique, equations
    )

    private fun parKg(lignes: List<AlimentRation>, n: Nutrient): Double =
        lignes.sumOf { it.quantite * (it.aliment!!.getNutrient(n) ?: 0.0) / 100.0 } / lignes.matiereSecheKg()!!

    @Test
    fun ajustementSousContraintes_seuilsLineaires() = runTest {
        // NDF au plus 520 g/kg : au moins 24 % de luzerne ; calcium au plus 11,4 g/kg : au plus 31 %
        val seuils = reference(Triple(NutrientMain.NDF, Reflevel.MAX, 520.0), calciumMaximal)
        val depart = ration(herbe to 90.0, luzerne to 0.0)
        val resultat = resoudre(depart, seuils)
        assertTrue(resultat.success, resultat.message)
        val lignes = resultat.adjustedAliments!!
        assertTrue(parKg(lignes, NutrientMain.NDF) <= 520.0 + 1e-3, "NDF ${parKg(lignes, NutrientMain.NDF)}")
        assertTrue(parKg(lignes, NutrientMacro.CAL) <= 10 / 0.88 + 1e-4)
        assertTrue(lignes[1].quantite > 15.0)
        // NDF au plus 511,4 : plus aucun mélange de ces deux fourrages ne convient
        val impossible =
            resoudre(depart, reference(Triple(NutrientMain.NDF, Reflevel.MAX, 450 / 0.88), calciumMaximal))
        assertFalse(impossible.success)
        // Luzerne imposée : son calcium et sa matière sèche entrent dans la contrainte
        val imposee = resoudre(
            ration(herbe to 10.0, luzerne to 40.0), reference(calciumMaximal), energie = 200.0, verrou = luzerne
        )
        assertTrue(imposee.success, imposee.message)
        val lignesImposees = assertNotNull(imposee.adjustedAliments)
        assertEquals(40.0, lignesImposees.single { it.aliment === luzerne }.quantite)
        assertTrue(parKg(lignesImposees, NutrientMacro.CAL) <= 10 / 0.88 + 1e-4)
        val sans = resoudre(ration(herbe to 90.0, inconnu to 10.0), seuils)
        assertFalse(sans.success)
        assertEquals(humiditeInconnue, sans.message)
    }

    @Test
    fun ajustementSuccessif_atteintLaConcentrationVisee() = runTest {
        val seuils = reference(Triple(NutrientMain.PROTEINE, Reflevel.OPTIMIN, 200.0))
        suspend fun ajuster(ration: Ration, reference: ReferenceEv = seuils) = calculerAjustement(
            ration,
            ration.alimentMutableList.map {
                val vise = if (it.aliment === tourteau) NutrientMain.PROTEINE else NutrientMain.ENERGIE
                AlimentAdjustmentData(it, vise.label)
            },
            reference, bee, bee, poids, metabolique, equations
        )
        val resultat = ajuster(ration(herbe to 50.0, tourteau to 5.0))
        // Le tourteau couvre à lui seul le seuil de la ration obtenue (l'herbe s'ajoute), au gramme près
        val lignes = assertNotNull(resultat.adjustedAliments, resultat.message)
        val seche = lignes.matiereSecheKg()!!
        assertEquals(200.0 * seche, lignes[1].quantite * 0.44, 0.44)
        assertEquals(0.0661, seche, 0.002)
        assertEquals(bee, lignes[0].quantite * 1.96 + lignes[1].quantite * 3.0, 3.0)
        // 600 g/kg : plus que le tourteau lui-même. Le calcul s'arrête, sans quantité démesurée
        val excessif = reference(Triple(NutrientMain.PROTEINE, Reflevel.OPTIMIN, 600.0))
        val horsPortee = ajuster(ration(herbe to 50.0, tourteau to 5.0), excessif)
        assertTrue(horsPortee.adjustedAliments.orEmpty().all { it.quantite < 1000.0 })
        val sans = ajuster(ration(inconnu to 50.0, tourteau to 5.0))
        assertFalse(sans.success)
        assertEquals(humiditeInconnue, sans.message)
    }

    @Test
    fun exploration_cibleParKgDeMatiereSeche() = runTest {
        val seuils = reference(Triple(NutrientMain.PROTEINE, Reflevel.OPTIMIN, 200.0), calciumMaximal)
        // Seules les protéines comptent : les autres rôles visent la cellulose, ignorée
        val cibles = RoleExploration.entries.filter { !it.estEnergie }
            .associateWith { CibleExploration(NutrientMain.CELLULOSE) } +
            (RoleExploration.PROTEINES to CibleExploration(NutrientMain.PROTEINE, facteur = 1.0))
        fun configuration(energie: AlimentEv) = ConfigurationExploration(
            references = listOf(seuils), poids = listOf(poids), coefficientsK = listOf(1.0), arrondir = false,
            listes = mapOf(RoleExploration.PROTEINES to listOf(tourteau), RoleExploration.ENERGIE to listOf(energie)),
            cibles = cibles, besoinsIgnores = setOf(NutrientMain.CELLULOSE.label)
        )
        suspend fun explorer(energie: AlimentEv) =
            ExplorateurMultiration(equations).explorer(configuration(energie)).scenarios.single()
        val scenario = explorer(herbe)
        assertEquals(StatutScenario.CONFORME, scenario.statut, scenario.message + scenario.seuilsManques)
        // Le tourteau couvre le seuil de la ration obtenue, herbe comprise dans la matière sèche
        val proteinesDuTourteau = scenario.ration.alimentMutableList[0].quantite * 0.44
        assertEquals(200.0 * scenario.ration.matiereSecheKg()!!, proteinesDuTourteau, 1e-4)
        assertEquals(bee, scenario.energie!!, 1e-6)
        // Calcium de la luzerne : jugé sur la matière sèche de la ration
        assertEquals(StatutScenario.SEUILS_NON_RESPECTES, explorer(luzerne).statut)
        val sans = explorer(inconnu)
        assertEquals(StatutScenario.NON_CALCULABLE, sans.statut)
        assertEquals(humiditeInconnue, sans.message)
    }
}
