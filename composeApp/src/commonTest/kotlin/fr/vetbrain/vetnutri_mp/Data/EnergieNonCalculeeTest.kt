package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrientRegistry
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import fr.vetbrain.vetnutri_mp.Utils.EquationEvaluator
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

/**
 * Énergie dont une variable n'est pas renseignée : inconnue et signalée, jamais calculée avec zéro (une chienne
 * gestante sans semaine saisie n'a pas le besoin de l'entretien, ni une allaitante celui d'une chienne sans petit).
 */
class EnergieNonCalculeeTest {

    private val gestation = "if(wG >= 5, 130*BW^0.75 + 26*BW, 130*BW^0.75)"
    private val croissance = "(254-135*BW/AW)*BW^0.75"

    private fun reference(bee: String, bw: String = "BW^0.75", vararg besoins: Equation, uuid: String = "ref") =
        ReferenceEv(uuid = uuid, nom = "Référentiel test", espece = Espece.CHIEN).apply {
            equationBW = Equation(uuid = "bw", name = "Poids métabolique", equationScript = bw, kind = EquationKind.MW)
            equationBEE = Equation(uuid = "bee", name = "BEE", equationScript = bee)
            equationsNut = besoins.toMutableList()
            poserSeuil(NutrientMain.PROTEINE, Reflevel.OPTIMIN, 50.0)
        }

    private fun maladie(vararg scripts: String) = ReferenceEv(uuid = "mal", nom = "Maladie", maladie = true).apply {
        equationsNut = scripts.map {
            Equation(uuid = it, name = "Complément", equationScript = it, kind = EquationKind.ENERCOMP)
        }.toMutableList()
    }

    private fun v(variable: VariableKind, valeur: Double?) = SupplementalvariableP(variable, valeur)
    private fun bee(script: String, vararg variables: SupplementalvariableP) =
        CalculMetabolique.besoinEnergetiqueStandard(20.0, reference(script), variables.toList())
    private fun aRenseigner(vararg variables: VariableKind, besoins: List<Nutrient> = listOf(NutrientMain.ENERGIE)) =
        translate(
            "besoins.nonCalcules.variables", besoins.joinToString { nomTraduitNutriment(it) },
            variables.joinToString { translate("variable.nom.${it.name}") }
        )

    @Test
    fun variableAbsente_besoinInconnu_etVariableSaisie_besoinCalcule() {
        val entretien = 130 * 20.0.pow(0.75)
        assertNull(bee(gestation))
        assertNull(bee(gestation, v(VariableKind.WeekGestation, null)), "champ laissé vide")
        assertEquals(entretien, bee(gestation, v(VariableKind.WeekGestation, 4.0))!!, 1e-9)
        assertEquals(entretien + 520.0, bee(gestation, v(VariableKind.WeekGestation, 5.0))!!, 1e-9)
        // Zéro saisi est une valeur
        assertEquals(entretien, bee(gestation, v(VariableKind.WeekGestation, 0.0))!!, 1e-9)
        assertNull(bee(croissance))
        assertEquals((254 - 135 * 0.5) * 20.0.pow(0.75), bee(croissance, v(VariableKind.AdultWeight, 40.0))!!, 1e-9)
        assertNull(bee("145*BW^0.75 + L*wL*BW", v(VariableKind.LitterSize, 6.0)), "une seule des deux variables")
    }

    @Test
    fun anciennesEquations_variablesSansChamp_gardentLeurValeurNeutre_etLeNomLongEstLu() {
        assertEquals(20.0 * 5, bee("BW * BCS * AF"))
        assertEquals(20.0 * 30, bee("BW * adultWeight", v(VariableKind.AdultWeight, 30.0)))
        // Poids métabolique cité par l'équation d'énergie : fourni, au lieu de compter zéro
        assertEquals(110 * 20.0.pow(0.75), bee("110 * MW")!!, 1e-9)
        assertNull(bee("110 * INCONNUE"))
    }

    @Test
    fun poidsMetabolique_suitLaMemeRegle() {
        val r = reference("100*MW", bw = "AW^0.75")
        assertNull(CalculMetabolique.poidsMetabolique(20.0, r))
        assertNull(CalculMetabolique.besoinEnergetiqueStandard(20.0, r))
        val adulte = listOf(v(VariableKind.AdultWeight, 40.3174735966359))
        assertEquals(1600.0, CalculMetabolique.besoinEnergetiqueStandard(20.0, r, adulte)!!, 1e-6)
    }

    @Test
    fun energieNonCalculee_estNommeeAvecSaVariable() {
        val r = reference(gestation)
        val vue = r.avecBesoinsCalcules(20.0, 9.46, null)
        assertEquals(
            "${aRenseigner(VariableKind.WeekGestation)} ${translate("besoins.nonCalcules.energie")}",
            listOf(vue).texteBesoinsNonCalcules()
        )
        // L'énergie ne remplace aucun seuil, et le référentiel de la base ne change pas
        assertTrue(vue.contientNutriment(NutrientMain.PROTEINE, Reflevel.OPTIMIN))
        assertFalse(vue.contientNutriment(NutrientMain.ENERGIE, Reflevel.OPTIMIN))
        assertTrue(r.besoinsCalcules.isEmpty())
        // Semaine saisie, ou pas encore de poids : rien à signaler, et le référentiel lui-même est rendu
        assertSame(r, r.avecBesoinsCalcules(20.0, 9.46, 1229.5, listOf(v(VariableKind.WeekGestation, 3.0))))
        assertSame(r, r.avecBesoinsCalcules(null, null, null))
    }

    @Test
    fun besoinQuiDependDeLEnergie_nommeLaVariableASaisir_pasLeBesoinDEntretien() {
        val proteines = Equation(
            uuid = "p", name = "Protéines", equationScript = "BEE * 0.05", kind = EquationKind.NEED,
            nutrient = NutrientMain.PROTEINE
        )
        val vue = reference(gestation, "BW^0.75", proteines).avecBesoinsCalcules(20.0, 9.46, null)
        val manque = aRenseigner(
            VariableKind.WeekGestation, besoins = listOf(NutrientMain.PROTEINE, NutrientMain.ENERGIE)
        )
        assertEquals("$manque ${translate("besoins.nonCalcules.energie")}", listOf(vue).texteBesoinsNonCalcules())
    }

    /** Énergie complémentaire d'un animal de 20 kg : besoin 1300 kcal, entretien 1200 kcal. */
    private suspend fun additionnelle(
        maladies: List<ReferenceEv>,
        vararg variables: SupplementalvariableP,
        poidsMetabolique: Double? = 9.46,
        ration: Ration = Ration()
    ) = EquationEvaluator.calculerEnergieAdditionnelle(
        maladies, 20.0, 1300.0, 1200.0, poidsMetabolique, variables.toList(), ration
    )

    private val deplacement = maladie("D*(1.77*BW^0.6+1.25*BW^0.75)*(BW+CW)/BW")

    @Test
    fun energieComplementaire_inconnueSansLaDistance() = runTest {
        assertNull(additionnelle(listOf(deplacement)))
        assertNull(additionnelle(listOf(deplacement), v(VariableKind.D, 10.0)), "charge portée absente")
        val attendue = 10 * (1.77 * 20.0.pow(0.6) + 1.25 * 20.0.pow(0.75)) * 22 / 20
        val complete = additionnelle(listOf(deplacement), v(VariableKind.D, 10.0), v(VariableKind.CW, 2.0))
        assertEquals(attendue, complete!!, 1e-9)
        // Une équation calculable ne cache pas celle qui ne l'est pas
        assertNull(additionnelle(listOf(maladie("0.1*BE"), deplacement)))
        assertEquals(130.0 + 2 * 1200.0, additionnelle(listOf(maladie("0.1*BE", "2*BEE")))!!, 1e-9)
        assertEquals(0.0, additionnelle(emptyList()))
        assertEquals(0.0, additionnelle(listOf(maladie("-5"))))
        // La ration citée n'est pas une variable à saisir
        assertEquals(0.0, additionnelle(listOf(maladie("PROTEINE*4"))))
        // Ancien nom, que personne ne saisit : valeur neutre, jamais zéro
        assertEquals(120.0, additionnelle(listOf(maladie("BEE*0.1*AF")))!!, 1e-9)

        val texte = listOf(deplacement.avecBesoinsCalcules(20.0, 9.46, 1200.0)).texteBesoinsNonCalcules()
        assertEquals(aRenseigner(VariableKind.D, VariableKind.CW), texte)
        val saisies = listOf(v(VariableKind.D, 10.0), v(VariableKind.CW, 0.0))
        assertSame(deplacement, deplacement.avecBesoinsCalcules(20.0, 9.46, 1200.0, saisies))
    }

    /** Référentiel sans poids métabolique : seule l'équation qui le cite reste inconnue. */
    @Test
    fun energieComplementaire_sansPoidsMetabolique() = runTest {
        fun manque(script: String) =
            listOf(maladie(script).avecBesoinsCalcules(20.0, null, 1200.0)).texteBesoinsNonCalcules()
        assertEquals(200.0, additionnelle(listOf(maladie("10*BW")), poidsMetabolique = null))
        assertNull(additionnelle(listOf(maladie("10*MW")), poidsMetabolique = null))
        assertEquals(aRenseigner(VariableKind.MW), manque("10*MW"))
        assertNull(manque("10*BW"))
    }

    @Test
    fun besoinTotal_inconnuDesQuUnePartLEst() {
        assertNull(RationAnalysisCalculations.calculerBesoinTotal(1300.0, null))
        assertNull(RationAnalysisCalculations.calculerBesoinTotal(null, 0.0))
        assertEquals(1310.0, RationAnalysisCalculations.calculerBesoinTotal(1300.0, 10.0))
    }

    private val riz = aliment("riz", NutrientMain.PROTEINE to 20.0, NutrientMain.ENERGIE to 400.0)

    @Test
    fun exploration_calculeAvecLaVariableSaisie_sinonNommeCeQuiManque() = runTest {
        fun config(vararg variables: SupplementalvariableP) = ConfigurationExploration(
            references = listOf(reference(gestation)), poids = listOf(16.0), coefficientsK = listOf(1.0),
            arrondir = false, listes = mapOf(RoleExploration.ENERGIE to listOf(riz)), variables = variables.toList(),
            besoinsIgnores = besoinsIgnoresSauf()
        )
        suspend fun scenario(c: ConfigurationExploration) =
            ExplorateurMultiration(InMemoryEquationRepository()).explorer(c).scenarios.single()
        val sans = scenario(config())
        assertEquals(StatutScenario.NON_CALCULABLE, sans.statut)
        assertTrue(aRenseigner(VariableKind.WeekGestation) in sans.message, sans.message)
        assertEquals(1040.0, scenario(config(v(VariableKind.WeekGestation, 2.0))).besoinTotal!!, 1e-9)
        assertEquals(1040.0 + 416.0, scenario(config(v(VariableKind.WeekGestation, 8.0))).besoinTotal!!, 1e-9)
    }

    @Test
    fun fabrication_seuilsSelonLaVariableSaisie() {
        val r = reference(gestation)
            .apply { poserSeuil(NutrientMain.CENDRE, Reflevel.OPTIMIN, 5.0, UnitReqEnum.PERMS) }
        fun seuils(vararg variables: SupplementalvariableP) =
            seuilsPourMilleKcal(r, listOf(16.0), listOf(1.0), variables = variables.toList())
        fun cendres(semaine: Double) =
            seuils(v(VariableKind.WeekGestation, semaine)).single { it.nutriment == NutrientMain.CENDRE }.valeur
        assertEquals("beeAbsente", assertFailsWith<FabricationException> { seuils() }.cle)
        assertEquals(40 / 1.040, cendres(2.0), 1e-9)
        assertEquals(40 / 1.456, cendres(8.0), 1e-9)
    }

    @Test
    fun variablesDemandees_selonLesReferentielsChoisis_etEnregistrees() {
        val chiot = reference(croissance, uuid = "chiot")
        val adulte = reference("130*BW^0.75", uuid = "adulte")
        val references = listOf(chiot, adulte)
        val sansVariable = ParametresExploration(referenceIds = setOf("adulte"))
        assertTrue(sansVariable.variablesDemandees(references).isEmpty())
        assertNull(sansVariable.texteVariablesManquantes(references))
        val vide = ParametresExploration(referenceIds = setOf("chiot", "adulte"))
        assertEquals(listOf(VariableKind.AdultWeight), vide.variablesDemandees(references))
        assertEquals(
            translate("multiration.probleme.variables", translate("variable.nom.AdultWeight")),
            vide.texteVariablesManquantes(references)
        )
        val saisi = vide.copy(variables = mapOf(VariableKind.AdultWeight.label to 30.0))
        assertNull(saisi.texteVariablesManquantes(references))

        fun relire(p: ParametresExploration) = ConfigurationExplorationJson.depuisJson(p.versJson().versJson())
            .versParametres(emptyMap(), setOf("chiot", "adulte")).first
        assertEquals(saisi.variables, relire(saisi).variables)
        assertNotEquals(saisi.variables, relire(vide).variables)
        // Les corrections enregistrées se retrouvent par le texte de la configuration : inchangé sans variable
        assertFalse("variables" in vide.versJson().versJson())
        val fabrication = ParametresFabrication(animaux = saisi).versJson().versJson()
        val relue = FabricationJson.depuisJson(fabrication).versParametres(emptyMap(), setOf("chiot")).first
        assertEquals(saisi.variables, relue.animaux.variables)
    }

    @Test
    fun troupeau_leGroupeSansVariableEstNomme() = runTest {
        val r = reference(gestation)
        val types = listOf(
            TypeAnimalTroupeau(id = "A", nom = "Gestantes", nombre = 3, poids = 16.0),
            TypeAnimalTroupeau(id = "B", nom = "Oubli", nombre = 1, poids = 16.0)
        )
        fun etat(id: String, nombre: Int, variables: Map<String, Double>) = ParametresTypeTroupeau(
            id, nombre = nombre, poids = 16.0, referenceId = "ref", k = 1.0, variables = variables
        )
        val consultation = ConsultationEv(
            uuid = "c", date = LocalDate(2026, 12, 28),
            parametresTroupeau = mutableListOf(etat("A", 3, mapOf("wG" to 6.0)), etat("B", 1, emptyMap()))
        )
        val analyse = AnalyseurTroupeau(InMemoryEquationRepository())
            .analyser(types, consultation, ration(riz to 800.0), mapOf("ref" to r))
        assertEquals(1456.0, assertNotNull(analyse.type("A")).besoinStandard!!, 1e-9)
        val probleme = analyse.problemes.single()
        assertTrue(probleme.startsWith("Oubli") && aRenseigner(VariableKind.WeekGestation) in probleme, probleme)
    }

    /** Consultation sans référentiel général : celui de maladie donne l'entretien, sa variable absente se nomme. */
    @Test
    fun maladieSeule_dontLeBesoinDEntretienNEstPasCalcule() {
        val seule = reference(gestation).copy(maladie = true)
            .apply { equationBEE = Equation(uuid = "bee", equationScript = gestation) }
        assertSame(
            seule, seule.avecBesoinsCalcules(20.0, 9.46, null),
            "à côté d'un référentiel général, son équation ne sert pas"
        )
        val texte = listOf(seule.avecBesoinsCalcules(20.0, 9.46, null, entretien = true)).texteBesoinsNonCalcules()
        assertEquals("${aRenseigner(VariableKind.WeekGestation)} ${translate("besoins.nonCalcules.energie")}", texte)
        // Son énergie complémentaire aussi : la seconde vue du même référentiel n'est pas relue
        val distance = maladie("10*D").avecBesoinsCalcules(20.0, 9.46, null, entretien = true)
        assertEquals(aRenseigner(VariableKind.D), listOf(distance).texteBesoinsNonCalcules())
    }

    @Test
    fun energieComplementaire_nomLongDuBesoin_nutrimentPersonnel_etNutrimentIncalculable() = runTest {
        val nutriment = CustomNutrientRegistry.register(CustomNutrient("Test", "TEST_COMPLEMENT", "g"))
        try {
            val ration = ration(aliment("A", nutriment to 3.0) to 200.0)
            suspend fun additionnelle(script: String) = additionnelle(listOf(maladie(script)), ration = ration)
            assertEquals(130.0, additionnelle("0.1*BE")!!, 1e-9)
            assertEquals(130.0, additionnelle("0.1*energyNeed")!!, 1e-9)
            assertEquals(60.0, additionnelle("10*TEST_COMPLEMENT")!!, 1e-9)
            // Un acide aminé n'est pas fourni aux équations : le complément est inconnu, pas nul
            assertNull(additionnelle("10*LYSINE"))
        } finally {
            CustomNutrientRegistry.removeByLabel("TEST_COMPLEMENT")
        }
    }
}
