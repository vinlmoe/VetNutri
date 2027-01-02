package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import fr.vetbrain.vetnutri_mp.Utils.EquationEvaluator
import fr.vetbrain.vetnutri_mp.Utils.VariablesEquation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/**
 * Part de fourrage dans la matière sèche : un rapport comme Ca/P, donné par une équation, sur lequel un référentiel
 * pose un besoin.
 */
class PartFourrageTest {

    private val equations = InMemoryEquationRepository()
    private val part = NutrientAnalysis.PartFourrage
    private val fourrage = NutrientAnalysis.MSFourrage

    private fun aliment(nom: String, type: FoodKind, vararg teneurs: Pair<Nutrient, Double>) =
        aliment(nom, *teneurs).copy(typeAliment = type)

    private val foin = aliment("foin", FoodKind.FOURRAGE, NutrientMain.HUMIDITE to 12.0)
    private val herbe = aliment("herbe", FoodKind.FOURRAGE, NutrientMain.HUMIDITE to 80.0)
    private val avoine = aliment("avoine", FoodKind.MATIERE_PREMIERE, NutrientMain.HUMIDITE to 12.0)
    private val inconnu = aliment("mélange", FoodKind.MATIERE_PREMIERE, NutrientMain.PROTEINE to 15.0)

    /** 6 kg de foin, 10 kg d'herbe et 2 kg d'avoine : 7,28 kg de matière sèche de fourrage sur 9,04. */
    private val melee = ration(foin to 6000.0, herbe to 10_000.0, avoine to 2000.0)

    private fun reference(
        vararg seuils: Triple<Nutrient, Reflevel, Double>,
        equation: String? = "100*FOURRAGEDM/DM",
        unite: UnitReqEnum = UnitReqEnum.RATIO
    ) = ReferenceEv(uuid = "cheval", nom = "Cheval", espece = Espece.CHEVAL).apply {
        equationsNut = listOfNotNull(equation).map {
            Equation(
                equationScript = it, specie = Espece.CH, kind = EquationKind.COMPLEMENTARY_NUTRIENT, nutrient = part,
                ratio = true
            )
        }.toMutableList()
        seuils.forEach { (nutriment, niveau, valeur) -> poserSeuil(nutriment, niveau, valeur, unite) }
    }

    private suspend fun valeurs(ration: Ration, reference: ReferenceEv?) =
        analyserValeursNutritionnellesRationAvecEquations(ration, equations, reference)

    /** Jugement pour un cheval de 500 kg dont l'entretien demande 16 000 kcal. */
    private suspend fun jugement(ration: Ration, ref: ReferenceEv, nutriment: Nutrient = part): ConformiteStatus? {
        val valeur = valeurs(ration, ref).getValue(nutriment.label)
        return calculerConformite(valeur, ref, 16_000.0, 500.0, 105.7, ration.matiereSecheKg())?.status
    }

    @Test
    fun surLaMatiereSeche_avecOuSansEquation() = runTest {
        val attendue = 100 * 7.28 / 9.04
        listOf(reference(), reference(equation = null), null).forEach { r ->
            val v = valeurs(melee, r)
            assertEquals(attendue, v.getValue(part.label).valeur, 1e-9)
            assertTrue(v.getValue(part.label).complete)
            assertEquals(7280.0, v.getValue(fourrage.label).valeur, 1e-9)
            assertEquals(9040.0, v.getValue(NutrientMain.DM.label).valeur, 1e-9)
            val seule = analyserValeursNutritionnellesRationSelective(melee, listOf(part.label), equations, r)
            assertEquals(attendue, seule.getValue(part.label).valeur, 1e-9)
        }
        // L'équation du référentiel décide
        val sansPourcentage = valeurs(melee, reference(equation = "FOURRAGEDM/DM"))
        assertEquals(0.728 / 0.904, sansPourcentage.getValue(part.label).valeur, 1e-9)
    }

    @Test
    fun unBesoinSurLaPartSeJuge() = runTest {
        assertEquals(ConformiteStatus.CARENCE, jugement(melee, reference(Triple(part, Reflevel.MIN, 81.0))))
        assertNull(jugement(melee, reference(Triple(part, Reflevel.MIN, 80.0))))
        assertEquals(ConformiteStatus.EXCES, jugement(melee, reference(Triple(part, Reflevel.MAX, 80.0))))
        // Sans fourrage, la part est de 0 et se juge ; elle n'est pas « inconnue »
        val sans = ration(avoine to 3000.0)
        assertEquals(0.0, valeurs(sans, reference()).getValue(part.label).valeur)
        assertTrue(valeurs(sans, reference()).getValue(part.label).complete)
        assertEquals(ConformiteStatus.CARENCE, jugement(sans, reference(Triple(part, Reflevel.MIN, 50.0))))
    }

    @Test
    fun humiditeInconnue_partNonCompareeEtAlimentNomme() = runTest {
        val r = reference(Triple(part, Reflevel.MIN, 90.0), Triple(part, Reflevel.MAX, 10.0))
        val ration = ration(foin to 6000.0, inconnu to 1000.0)
        val v = valeurs(ration, r).getValue(part.label)
        assertFalse(v.complete)
        assertNull(jugement(ration, r))
        for ((matiereSecheKg, absent) in listOf(null to true, 5.28 to false)) {
            val graphique = calculerBulletGraphData(
                v, r, TypeExpressionBesoin.PAR_KCAL, 500.0, 105.7, 16_000.0, 16_000.0, matiereSecheKg
            )
            val positions = calculerPositionsReferences(listOf(v), r, 16_000.0, 500.0, 105.7, matiereSecheKg).first
            val seuils = seuilsTroupeau(r, part, 16_000.0, 500.0, 105.7, matiereSecheKg)
            assertEquals(absent, (graphique?.minRef ?: graphique?.maxRef) == null, "graphique, $matiereSecheKg kg")
            assertEquals(absent, positions.isEmpty(), "positions, $matiereSecheKg kg")
            assertEquals(absent, seuils.isEmpty(), "troupeau, $matiereSecheKg kg")
        }
        assertEquals(translate("matiereSeche.humiditeInconnue", "mélange"), listOf(r).texteMatiereSecheInconnue(ration))
        assertNull(listOf(r).texteMatiereSecheInconnue(melee))
        assertNull(listOf(reference()).texteMatiereSecheInconnue(ration))
        // Un fourrage à humidité inconnue n'apporte pas « 0 » : sa quantité est incomplète
        val foinInconnu = ration(aliment("foin sans analyse", FoodKind.FOURRAGE) to 5000.0, avoine to 1000.0)
        assertFalse(valeurs(foinInconnu, r).getValue(fourrage.label).complete)
        assertFalse(valeurs(foinInconnu, r).getValue(part.label).complete)
        // Les autres rapports ne dépendent pas de la matière sèche
        val rapport = reference(Triple(NutrientAnalysis.PCa, Reflevel.MIN, 1.0))
        assertEquals(1.0, seuilsTroupeau(rapport, NutrientAnalysis.PCa, 16_000.0, 500.0, 105.7, null)[Reflevel.MIN])
    }

    /** L'éditeur d'un référentiel n'a pas d'unité pour un rapport : il l'enregistre « par kg », sans effet. */
    @Test
    fun seuilDeLaCourbeDExploration() = runTest {
        listOf(UnitReqEnum.RATIO, UnitReqEnum.PERKG).forEach { unite ->
            val r = reference(
                Triple(part, Reflevel.MIN, 60.0), Triple(NutrientAnalysis.PCa, Reflevel.MIN, 1.2), unite = unite
            )
            fun seuil(ration: Ration, nutriment: Nutrient): Double? {
                val scenario = ScenarioExploration(
                    "s", 1, r, 500.0, 1.0, 16_000.0, 16_000.0, 105.7, ration, emptyList(), null, StatutScenario.CONFORME
                )
                return seuilCourbeExploration(scenario, nutriment, Reflevel.MIN)
            }
            assertEquals(60.0, seuil(melee, part))
            assertNull(seuil(ration(inconnu to 1000.0), part))
            assertEquals(1.2, seuil(ration(inconnu to 1000.0), NutrientAnalysis.PCa))
            assertEquals(ConformiteStatus.CARENCE, jugement(ration(avoine to 3000.0), r))
            assertNull(jugement(melee, r))
            // Exploration et prévision du poids s'en servent pour dire un seuil « non comparé »
            assertTrue(r.parMatiereSeche(part))
            assertTrue(r.parMatiereSeche(part, listOf(Reflevel.MIN)))
            assertFalse(r.parMatiereSeche(part, listOf(Reflevel.MAX)))
            assertFalse(r.parMatiereSeche(NutrientAnalysis.PCa))
        }
    }

    /** Chaque calcul qui évalue une équation connaît la matière sèche de fourrage. */
    @Test
    fun variableDesEquations() = runTest {
        assertEquals(7.28, EquationEvaluator.evaluerRapportRation("FOURRAGEDM/1000", melee, equations)!!, 1e-9)
        val energie = reference()
            .apply { equationDEraw = Equation(equationScript = "2*FOURRAGEDM+DM", nutrient = NutrientMain.ENERGIE) }
        listOf(foin to 88.0, avoine to 0.0).forEach { (a, seche) ->
            val ligne = AlimentRation(aliment = a, quantite = 100.0)
            assertEquals(
                seche, EquationEvaluator.evaluerBesoinNutritionnelPourAliment("FOURRAGEDM", aliment = ligne)
            )
            assertEquals(2 * seche + 88.0, EquationEvaluator.calculerEnergiePour100g(ligne, equations, energie))
        }
    }

    /** Le besoin peut lui-même être une équation : une part, ou des grammes par jour de matière sèche de fourrage. */
    @Test
    fun besoinDonneParUneEquation() = runTest {
        fun besoin(script: String, nutriment: Nutrient) =
            Equation(equationScript = script, specie = Espece.CHEVAL, kind = EquationKind.NEED, nutrient = nutriment)
        suspend fun statuts(poids: Double): List<ConformiteStatus?> {
            // 80 % à 500 kg, 90 % à 400 kg ; 1,5 % du poids
            val r = reference()
                .apply { equationsNut += listOf(besoin("130-0.1*BW", part), besoin("15*BW", fourrage)) }
            val vue = r.avecBesoinsCalcules(poids, 100.0, 16_000.0)
            assertEquals(130 - 0.1 * poids, vue.obtenirNutriment(part, Reflevel.OPTIMIN), 1e-9)
            assertEquals(15 * poids, vue.obtenirNutriment(fourrage, Reflevel.OPTIMIN), 1e-9)
            assertEquals(emptyList(), vue.besoinsNonCalcules())
            val v = valeurs(melee, vue)
            return listOf(part, fourrage).map {
                calculerConformite(v.getValue(it.label), vue, 16_000.0, poids, 100.0, melee.matiereSecheKg())?.status
            }
        }
        assertEquals(listOf(null, ConformiteStatus.CARENCE), statuts(500.0))
        assertEquals(listOf(ConformiteStatus.CARENCE, null), statuts(400.0))
    }

    @Test
    fun partDesAnalysesCroisees() {
        assertEquals(100 * 7.28 / 9.04, partDeFourrage(7280.0, melee.matiereSecheKg())!!, 1e-9)
        assertNull(partDeFourrage(7280.0, null))
        assertNull(partDeFourrage(0.0, 0.0))
    }

    /** 1,5 % du poids en matière sèche de fourrage : 7,5 kg pour 500 kg, contre 7,28 kg dans la ration. */
    @Test
    fun besoinParKgDePoids() = runTest {
        suspend fun jugement(minimum: Double): ConformiteStatus? {
            val reference = reference(Triple(fourrage, Reflevel.MIN, minimum), unite = UnitReqEnum.PERKG)
            return jugement(melee, reference, fourrage)
        }
        assertEquals(ConformiteStatus.CARENCE, jugement(15.0))
        assertNull(jugement(14.0))
    }

    @Test
    fun valeurSaisieEtMatiereSeche() = runTest {
        // Un aliment composé dont le fabricant donne la part de foin : la valeur saisie compte
        val compose = aliment("floconné", FoodKind.COMPLET, NutrientMain.HUMIDITE to 10.0, fourrage to 45.0)
        assertEquals(50.0, valeurs(ration(compose to 1000.0), reference()).getValue(part.label).valeur, 1e-9)
        assertEquals(0.0, avoine.getNutrient(fourrage))
        assertEquals(88.0, avoine.getNutrient(NutrientMain.DM))
        // « 100 - HUMIDITE » ne rend pas sec un aliment dont l'humidité est inconnue
        val r = reference().apply {
            equationsNut += Equation(
                equationScript = "100-HUMIDITE", specie = Espece.CHEVAL, kind = EquationKind.COMPLEMENTARY_NUTRIENT,
                nutrient = NutrientMain.DM
            )
        }
        suspend fun seche(aliment: AlimentEv) = AlimentRation(aliment = aliment, quantite = 100.0)
            .getNutrientWithComplementary(NutrientMain.DM, equations, r)
        assertNull(seche(inconnu))
        assertEquals(88.0, seche(avoine))
    }

    @Test
    fun etiquettesVariableEtPreferences() {
        listOf(part, fourrage).forEach {
            assertEquals(it, NutrientResolver.resolveStoredLabel(it.label))
            // Les versions déjà installées ne connaissent pas l'étiquette : sans cette fin, elles liraient du potassium
            assertTrue(it.label.endsWith("DM"))
        }
        assertEquals(NutrientAnalysis.entries.size, NutrientAnalysis.entries.map { it.coef }.distinct().size)
        assertTrue(estNutrimentAnalysisRatio(part) && !estNutrimentAnalysisRatio(fourrage))
        // Une équation cite la matière sèche de fourrage, pas la part, qu'elle calcule
        assertTrue(fourrage in VariablesEquation.nutriments() && part !in VariablesEquation.nutriments())
        val herbivores = setOf(Espece.CHEVAL, Espece.LAPIN, Espece.HERBIVORE)
        (herbivores + Espece.CHIEN + Espece.CHAT).forEach { e ->
            val nutriments = DefaultPreferencesConfig.getDefaultPreferencesForSpecies(e).nutrimentsSelectionnes
            assertEquals(e in herbivores, part.coef in nutriments.getValue("ANA"), e.name)
        }
    }

    @Test
    fun fabrication_minimumDeFourrageTenu() = runTest {
        fun matiere(nom: String, type: FoodKind, humidite: Double, kcal: Double, prix: Double) = MatierePremiere(
            aliment(
                nom, type, NutrientMain.HUMIDITE to humidite, NutrientMain.PROTEINE to 10.0,
                NutrientMain.ENERGIE to kcal
            ),
            prixKg = prix
        )
        val base = listOf(
            matiere("foin", FoodKind.FOURRAGE, 15.0, 180.0, 0.9),
            matiere("orge", FoodKind.MATIERE_PREMIERE, 13.0, 330.0, 0.3)
        )
        suspend fun formule(
            minimum: Double?,
            matieres: List<MatierePremiere> = base,
            mode: ModeFormule = ModeFormule.MOINDRE_COUT
        ): ResultatFabrication {
            val r = reference().apply {
                equationBW = Equation(equationScript = "BW ^ 0.75")
                equationBEE = Equation(equationScript = "33 * BW")
                minimum?.let { poserSeuil(part, Reflevel.MIN, it, UnitReqEnum.RATIO) }
            }
            val configuration = ConfigurationFabrication(
                listOf(r), listOf(500.0), listOf(1.0), matieres, procedeType(ProcedeType.CROQUETTES), mode = mode
            )
            return FabricantAliment(equations).fabriquer(configuration)
        }
        assertEquals(0.0, formule(null).recette.first().part, 1e-6)
        val r = formule(40.0)
        val (f, o) = r.recette.map { it.part }
        assertEquals(40.0, 100 * f * 0.85 / (f * 0.85 + o * 0.87), 0.1)
        assertEquals(40.0, assertNotNull(r.seuils.single { it.seuil.nutriment == part }).valeur, 0.1)
        assertEquals(emptyList(), r.seuilsManques)
        // Le produit fini, un aliment complet, garde la matière sèche de ses fourrages, même sans seuil sur elle
        val sansSeuil = formule(null, base.map { it.copy(ciblePct = 50.0) }, ModeFormule.PROCHE_RECETTE)
        val (foin, orge) = sansSeuil.recette.map { it.part }
        assertTrue(foin > 0.2)
        val partDuProduit = 100 * sansSeuil.produit.getNutrient(fourrage)!! / (100 - sansSeuil.humidite)
        assertEquals(100 * foin * 0.85 / (foin * 0.85 + orge * 0.87), partDuProduit, 0.5)
    }
}
