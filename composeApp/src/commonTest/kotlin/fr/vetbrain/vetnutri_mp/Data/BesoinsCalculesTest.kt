package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toDomain
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toEntity
import fr.vetbrain.vetnutri_mp.Enumer.ActivitePhysique
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Export.DocumentType
import fr.vetbrain.vetnutri_mp.Export.ExportData
import fr.vetbrain.vetnutri_mp.Export.HtmlDocumentBuilder
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import fr.vetbrain.vetnutri_mp.Utils.VariablesEnergie
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

/** Équations « Besoin nutritionnel » : elles donnent le seuil du référentiel pour l'animal analysé. */
class BesoinsCalculesTest {

    private fun besoin(
        nutriment: Nutrient,
        script: String,
        ratio: Boolean = false,
        nom: String = "Besoin en ${nutriment.label}"
    ) = Equation(
        uuid = "$nom $script", name = nom, equationScript = script, kind = EquationKind.NEED, nutrient = nutriment,
        ratio = ratio
    )

    private fun maximum(nutriment: Nutrient, script: String) =
        besoin(nutriment, script, nom = "Maximum").copy(kind = EquationKind.NEEDMAX)

    private fun reference(vararg equations: Equation, maladie: Boolean = false, uuid: String = "ref") =
        ReferenceEv(uuid = uuid, nom = "Référentiel test", espece = Espece.CHIEN, maladie = maladie)
            .avecBesoinDuChien()
            .apply { equationsNut = equations.toMutableList() }

    private fun activite(a: ActivitePhysique) = SupplementalvariableP(VariableKind.Activity, a.valeur)

    private fun ReferenceEv.pour16kg(vararg variables: SupplementalvariableP) =
        avecBesoinsCalcules(16.0, 8.0, 800.0, variables.toList())

    private fun ReferenceEv.seuil(n: Nutrient, niveau: Reflevel): Pair<Double, UnitReqEnum>? =
        if (!contientNutriment(n, niveau)) null
        else obtenirNutriment(n, niveau) to UnitReqEnum.getById(obtenirUniteNutriment(n, niveau))

    private fun variableManquante(nutriment: Nutrient, variable: VariableKind) = translate(
        "besoins.nonCalcules.variables", nomTraduitNutriment(nutriment), translate("variable.nom.${variable.name}")
    )

    @Test
    fun besoinCalcule_devientLOptimumMinimumParJour() {
        val calcium = besoin(NutrientMacro.CAL, "0.04 * BW")
        val vue = reference(calcium).pour16kg()
        assertEquals(0.64 to UnitReqEnum.ABSOLUTE, vue.seuil(NutrientMacro.CAL, Reflevel.OPTIMIN))
        assertNull(vue.seuil(NutrientMacro.CAL, Reflevel.MIN))
        assertEquals(calcium, vue.equationDuSeuil(NutrientMacro.CAL, Reflevel.OPTIMIN))
        assertNull(vue.equationDuSeuil(NutrientMacro.CAL, Reflevel.MAX))
        assertNull(listOf(vue).texteBesoinsNonCalcules())
    }

    @Test
    fun referentielDeMaladie_leBesoinCalculeEstUnMinimum() {
        val vue = reference(besoin(NutrientMacro.CAL, "0.04 * BW"), maladie = true).pour16kg()
        assertEquals(0.64 to UnitReqEnum.ABSOLUTE, vue.seuil(NutrientMacro.CAL, Reflevel.MIN))
        assertNull(vue.seuil(NutrientMacro.CAL, Reflevel.OPTIMIN))
    }

    @Test
    fun maximumCalcule_devientLeMaximumEtLaisseLeBesoin() {
        val equations = arrayOf(
            besoin(NutrientMacro.CAL, "0.04 * BW"),
            maximum(NutrientMacro.CAL, "0.2 * BW"),
            maximum(NutrientMacro.CAL, "0.1 * BW")
        )
        for (maladie in listOf(false, true)) {
            val vue = reference(*equations, maladie = maladie)
                .apply { poserSeuil(NutrientMacro.CAL, Reflevel.MAX, 9.0) }
                .pour16kg()
            // Le plus petit des deux maximums, à la place du seuil fixe
            assertEquals(1.6 to UnitReqEnum.ABSOLUTE, vue.seuil(NutrientMacro.CAL, Reflevel.MAX))
            assertEquals(equations[2], vue.equationDuSeuil(NutrientMacro.CAL, Reflevel.MAX))
            val bas = if (maladie) Reflevel.MIN else Reflevel.OPTIMIN
            assertEquals(0.64 to UnitReqEnum.ABSOLUTE, vue.seuil(NutrientMacro.CAL, bas))
            assertEquals(equations[0], vue.equationDuSeuil(NutrientMacro.CAL, bas))
        }
    }

    @Test
    fun maximumSansSaVariable_gardeLeSeuilFixeEtLeDit() {
        val vue = reference(maximum(NutrientMacro.CAL, "0.1 * BW * ACT"))
            .apply { poserSeuil(NutrientMacro.CAL, Reflevel.MAX, 9.0) }
            .pour16kg()
        assertEquals(9.0 to UnitReqEnum.PERKCAL, vue.seuil(NutrientMacro.CAL, Reflevel.MAX))
        assertNull(vue.equationDuSeuil(NutrientMacro.CAL, Reflevel.MAX))
        assertEquals(listOf("ACT"), vue.besoinsNonCalcules().single().manquantes)
        val parRapport = maximum(NutrientMacro.CAL, "0.1 * BW").copy(ratio = true)
        assertNull(reference(parRapport).pour16kg().seuil(NutrientMacro.CAL, Reflevel.MAX))
        assertEquals(translate("equation.besoin.ratio"), BesoinsCalcules.raisonIgnoree(parRapport))
    }

    /** Une application 3.4.3 ou plus ancienne s'arrête au démarrage sur une nature inconnue reçue en synchronisant. */
    @Test
    fun natureEnregistree_luePartoutEtJamaisInconnueDUneAncienneVersion() {
        val connues =
            setOf("ENERGYNEED", "ENERGYDENSITY", "MW", "INDICATOR", "NEED", "COMPLEMENTARY_NUTRIENT", "ENERCOMP")
        EquationKind.entries.forEach { nature ->
            val equation = besoin(NutrientMacro.CAL, "BW").copy(kind = nature)
            val ligne = equation.toEntity()
            assertTrue(ligne.kind in connues, "$nature écrite ${ligne.kind}")
            assertEquals(nature, ligne.toDomain().kind)
            assertEquals(nature, equation.toApi().toDomain().kind)
            assertEquals(nature, nature.toEquationType().toEquationKind())
        }
        // Nature d'une version plus récente : sans effet, et rendue telle quelle
        val future = besoin(NutrientMacro.CAL, "BW").toEntity().copy(kind = "FUTURE").toDomain()
        assertEquals(EquationKind.INDICATOR, future.kind)
        assertEquals("FUTURE", future.toEntity().kind)
        assertEquals("NEED", future.copy(kind = EquationKind.NEED).toEntity().kind)
    }

    @Test
    fun poidsMetabolique_beeEtVariables_nomCourtOuLong() {
        fun valeur(script: String, vararg v: SupplementalvariableP) =
            reference(besoin(NutrientMacro.CAL, script)).pour16kg(*v).seuil(NutrientMacro.CAL, Reflevel.OPTIMIN)?.first
        assertEquals(16.0, valeur("2 * MW")!!, 1e-12)
        assertEquals(4.0, valeur("5 * BEE / 1000")!!, 1e-12)
        assertEquals(3.0, valeur("ACT", activite(ActivitePhysique.TRAVAIL_INTENSE)))
        assertEquals(3.0, valeur("activity", activite(ActivitePhysique.TRAVAIL_INTENSE)))
        // Le poids de l'animal n'est jamais remplacé par une saisie
        assertEquals(16.0, valeur("BW", SupplementalvariableP(VariableKind.BW, 99.0)))
        // … même quand il manque
        val sansPoids = reference(besoin(NutrientMacro.CAL, "BW"))
            .avecBesoinsCalcules(null, null, null, listOf(SupplementalvariableP(VariableKind.BW, 99.0)))
        assertNull(sansPoids.seuil(NutrientMacro.CAL, Reflevel.OPTIMIN))
    }

    @Test
    fun formuleParPaliers_selonLActivite() {
        // Entretien à trois niveaux, puis travail : les paliers du NRC 2007 s'écrivent avec if
        val reference = reference(besoin(NutrientMain.PROTEINE, "if(ACT <= -1, 1.08, if(ACT <= 0, 1.26, 1.44)) * BW"))
        fun proteines(a: ActivitePhysique) =
            reference.pour16kg(activite(a)).seuil(NutrientMain.PROTEINE, Reflevel.OPTIMIN)!!.first
        assertEquals(1.08 * 16, proteines(ActivitePhysique.CALME), 1e-12)
        assertEquals(1.26 * 16, proteines(ActivitePhysique.MOYENNE), 1e-12)
        assertEquals(1.44 * 16, proteines(ActivitePhysique.VIVE), 1e-12)
    }

    @Test
    fun plusieursEquationsPourUnNutriment_laPlusExigeante() {
        val forte = besoin(NutrientMacro.CAL, "0.09 * BW", nom = "forte")
        val faible = besoin(NutrientMacro.CAL, "0.04 * BW", nom = "faible")
        for (ordre in listOf(listOf(faible, forte), listOf(forte, faible))) {
            val vue = reference(*ordre.toTypedArray()).pour16kg()
            assertEquals(1.44, vue.seuil(NutrientMacro.CAL, Reflevel.OPTIMIN)!!.first, 1e-12)
            assertEquals("forte", vue.equationDuSeuil(NutrientMacro.CAL, Reflevel.OPTIMIN)?.name)
        }
    }

    @Test
    fun rapport_gardeSonUniteDeRapport() {
        val vue = reference(besoin(NutrientAnalysis.PCa, "1 + ACT")).pour16kg(activite(ActivitePhysique.TRAVAIL_LEGER))
        assertEquals(2.0 to UnitReqEnum.RATIO, vue.seuil(NutrientAnalysis.PCa, Reflevel.OPTIMIN))
    }

    @Test
    fun variableManquante_neComptePasPourZero_etLeSeuilFixeReste() {
        val reference = reference(besoin(NutrientMacro.CAL, "0.04 * BW + ACT"))
            .apply { poserSeuil(NutrientMacro.CAL, Reflevel.OPTIMIN, 5.0) }
        val vue = reference.pour16kg()
        assertEquals(5.0 to UnitReqEnum.PERKCAL, vue.seuil(NutrientMacro.CAL, Reflevel.OPTIMIN))
        assertEquals(listOf("ACT"), vue.besoinsNonCalcules().single().manquantes)
        assertNull(vue.equationDuSeuil(NutrientMacro.CAL, Reflevel.OPTIMIN))
        assertEquals(
            variableManquante(NutrientMacro.CAL, VariableKind.Activity), listOf(vue).texteBesoinsNonCalcules()
        )
        // « Entretien, activité moyenne » vaut 0 : saisi, il compte
        val moyenne = reference.pour16kg(activite(ActivitePhysique.MOYENNE))
        assertEquals(0.64, moyenne.seuil(NutrientMacro.CAL, Reflevel.OPTIMIN)!!.first, 1e-12)
    }

    @Test
    fun equationInutilisable_estNommee() {
        for (script in listOf("0.04 * INCONNUE", "0.04 * BE", "0.04 * * BW", "1 / 0", "-1 * BW")) {
            val vue = reference(besoin(NutrientMacro.CAL, script, nom = "Fausse")).pour16kg()
            assertNull(vue.seuil(NutrientMacro.CAL, Reflevel.OPTIMIN), script)
            assertEquals(
                translate("besoins.nonCalcules.equations", nomTraduitNutriment(NutrientMacro.CAL), "Fausse"),
                listOf(vue).texteBesoinsNonCalcules(), script
            )
        }
    }

    @Test
    fun energieRatioEtAutresNatures_neSontPasDesBesoins() {
        val reference = reference(
            besoin(NutrientMain.ENERGIE, "50 * BW"),
            besoin(NutrientMacro.CAL, "0.04 * BW", ratio = true),
            besoin(NutrientMacro.PHOS, " "),
            besoin(NutrientMacro.MG, "0.01 * BW").copy(kind = EquationKind.COMPLEMENTARY_NUTRIENT)
        )
        // Rien à calculer : le référentiel lui-même
        assertSame(reference, reference.pour16kg())
    }

    @Test
    fun leReferentielDeLaBaseNeChangePas_etDeuxAnimauxDonnentDeuxVues() {
        val reference = reference(besoin(NutrientMacro.CAL, "0.04 * BW"))
        val seize = reference.avecBesoinsCalcules(16.0, 8.0, 800.0)
        val vingt = reference.avecBesoinsCalcules(20.0, 9.46, 946.0)
        assertFalse(reference.contientNutriment(NutrientMacro.CAL, Reflevel.OPTIMIN))
        assertTrue(reference.besoinsCalcules.isEmpty())
        // Un StateFlow n'annonce que les valeurs différentes : l'écran garderait l'ancien seuil
        assertNotEquals(seize, vingt)
        assertEquals(seize, reference.avecBesoinsCalcules(16.0, 8.0, 800.0))
        assertEquals(seize.hashCode(), reference.avecBesoinsCalcules(16.0, 8.0, 800.0).hashCode())
        assertEquals(seize.besoinsCalcules, seize.deepCopy().besoinsCalcules)
    }

    @Test
    fun conformite_compareLApportAuBesoinCalcule() {
        val vue = reference(besoin(NutrientMacro.CAL, "0.04 * BW")).pour16kg()
        fun statut(apport: Double) = calculerConformite(
            ValeurNutritionnelle(NutrientMacro.CAL, NutrientMacro.CAL.ue, apport, "", complete = true),
            vue, 800.0, 16.0, 8.0, matiereSecheKg = null
        )?.status
        assertEquals(ConformiteStatus.CARENCE, statut(0.63))
        assertNull(statut(0.65))
    }

    /** Cochée « de type ratio » par erreur, une équation de besoin ne donne pas la valeur de la ration elle-même. */
    @Test
    fun equationDeBesoinDeTypeRatio_neRemplacePasLApportDeLaRation() = runTest {
        val reference = reference(
            besoin(NutrientMacro.CAL, "50", ratio = true), maximum(NutrientMacro.CAL, "60").copy(ratio = true)
        )
        val ration = ration(aliment("a", NutrientMacro.CAL to 2.0) to 100.0)
        val valeurs =
            analyserValeursNutritionnellesRationAvecEquations(ration, InMemoryEquationRepository(), reference)
        assertEquals(2.0, valeurs.getValue(NutrientMacro.CAL.label).valeur, 1e-12)
    }

    @Test
    fun variablesASaisir_cellesDesBesoins_consultationEtEtapeDuPlan() {
        val general =
            reference(besoin(NutrientMacro.CAL, "ACT + MW"), besoin(NutrientMain.PROTEINE, "gestationWeek * BW"))
        val maladie = reference(besoin(NutrientMacro.PHOS, "AW"), maladie = true)
        val attendues = setOf(VariableKind.Activity, VariableKind.WeekGestation, VariableKind.AdultWeight)
        assertEquals(attendues, VariablesEnergie.variablesRequises(general, listOf(maladie)).toSet())
        assertEquals(attendues, VariablesEnergie.variablesEnergieRequises(general, listOf(maladie)).toSet())
        assertEquals(setOf("ACT", "wG"), variablesEquationsTroupeau(general).toSet())
    }

    @Test
    fun activite_afficheeEnToutesLettres() {
        assertEquals(
            translate("variable.activite.TRAVAIL_LEGER"), valeurDeVariable(VariableKind.Activity, 1.0) { "nombre" }
        )
        assertEquals("nombre", valeurDeVariable(VariableKind.Activity, 1.7) { "nombre" })
        assertEquals("nombre", valeurDeVariable(VariableKind.AdultWeight, 1.0) { "nombre" })
        assertEquals(ActivitePhysique.entries.size, ActivitePhysique.entries.map { it.valeur }.distinct().size)
        ActivitePhysique.entries.forEach { assertEquals(it, ActivitePhysique.deValeur(it.valeur)) }
    }

    private val riz =
        aliment("riz", NutrientMain.ENERGIE to 400.0, NutrientMain.PROTEINE to 10.0, NutrientMacro.CAL to 0.1)

    @Test
    fun troupeau_chaqueGroupeASonBesoinCalcule() = runTest {
        val reference = reference(besoin(NutrientMain.PROTEINE, "(1 + ACT) * BW"))
        val types = listOf(
            TypeAnimalTroupeau(id = "A", nom = "Repos", nombre = 2, poids = 16.0),
            TypeAnimalTroupeau(id = "B", nom = "Travail", nombre = 1, poids = 16.0),
            TypeAnimalTroupeau(id = "C", nom = "Oubli", nombre = 1, poids = 16.0)
        )
        fun etat(id: String, nombre: Int, variables: Map<String, Double>) = ParametresTypeTroupeau(
            id, nombre = nombre, poids = 16.0, referenceId = reference.uuid, k = 1.0, variables = variables
        )
        val consultation = ConsultationEv(
            uuid = "c", date = LocalDate(2026, 12, 28),
            parametresTroupeau = mutableListOf(
                etat("A", 2, mapOf("ACT" to 0.0)), etat("B", 1, mapOf("ACT" to 1.0)), etat("C", 1, emptyMap())
            )
        )
        suspend fun analyser(types: List<TypeAnimalTroupeau>) = AnalyseurTroupeau(InMemoryEquationRepository())
            .analyser(types, consultation, ration(riz to 800.0), mapOf(reference.uuid to reference))
        val analyse = analyser(types)
        fun seuil(id: String) =
            analyse.type(id)!!.lignes.first { it.nutriment == NutrientMain.PROTEINE }.seuils[Reflevel.OPTIMIN]
        assertEquals(16.0, seuil("A")!!, 1e-9)
        assertEquals(32.0, seuil("B")!!, 1e-9)
        assertNull(seuil("C"))
        // Le groupe sans activité est nommé, et le troupeau entier n'additionne pas un besoin incomplet
        val message = analyse.problemes.single()
        val raison = listOf(analyse.type("C")!!.reference!!).texteBesoinsNonCalcules()!!
        assertTrue(message.startsWith("Oubli") && message.endsWith(raison), message)
        fun AnalyseTroupeau.seuilsProteines() =
            apportsTroupeauEntier().first { it.nutriment == NutrientMain.PROTEINE }.seuils
        assertTrue(analyse.seuilsProteines().isEmpty())
        val complets = analyser(types.take(2))
        assertTrue(complets.problemes.isEmpty())
        assertEquals(2 * 16.0 + 32.0, complets.seuilsProteines().getValue(Reflevel.OPTIMIN), 1e-9)
    }

    @Test
    fun exploration_viseLeBesoinCalculePourChaquePoids() = runTest {
        val viande = aliment("viande", NutrientMain.PROTEINE to 50.0, NutrientMain.ENERGIE to 100.0)
        val config = ConfigurationExploration(
            references = listOf(reference(besoin(NutrientMain.PROTEINE, "2.5 * BW"))),
            poids = listOf(16.0, 81.0), coefficientsK = listOf(1.0), arrondir = false,
            listes = mapOf(RoleExploration.PROTEINES to listOf(viande), RoleExploration.ENERGIE to listOf(riz)),
            besoinsIgnores = besoinsIgnoresSauf(RoleExploration.PROTEINES)
        )
        val scenarios = ExplorateurMultiration(InMemoryEquationRepository()).explorer(config).scenarios
        // 2,5 g/kg : 40 g pour 16 kg, 202,5 g pour 81 kg ; 50 g pour 100 g de viande
        assertEquals(
            listOf(80.0, 405.0),
            scenarios.map { s -> s.ration.alimentMutableList.first { it.aliment?.uuid == "viande" }.quantite }
        )
    }

    @Test
    fun fabrication_seuilPourMilleKcalSelonLePoids_etAvisSiUneVariableManque() {
        val reference = reference(besoin(NutrientMacro.CAL, "0.04 * BW"))
        // 16 kg : 0,64 g pour 800 kcal, soit 0,8 ; 81 kg : 3,24 g pour 2 700 kcal, soit 1,2, le plus exigeant
        val seuil = seuilsPourMilleKcal(reference, listOf(16.0, 81.0), listOf(1.0)).single()
        assertEquals(1.2, seuil.valeur, 1e-9)
        assertEquals(81.0, seuil.poids)
        assertNull(texteBesoinsSansAnimal(listOf(reference), emptyList()))
        val selonActivite = reference(besoin(NutrientMacro.CAL, "ACT * BW"))
        assertEquals(
            variableManquante(NutrientMacro.CAL, VariableKind.Activity),
            texteBesoinsSansAnimal(listOf(selonActivite), emptyList())
        )
        // Activité choisie dans l'outil : le besoin est calculé (2 × 16 g pour 800 kcal)
        val travail = listOf(activite(ActivitePhysique.TRAVAIL_MODERE))
        assertNull(texteBesoinsSansAnimal(listOf(selonActivite), travail))
        val calcule = seuilsPourMilleKcal(selonActivite, listOf(16.0), listOf(1.0), variables = travail).single()
        assertEquals(40.0, calcule.valeur, 1e-9)
    }

    @Test
    fun formulation_deuxUnitesDuMemeSeuilRestentSeparees() {
        // Besoin calculé possible à 81 kg, impossible à 16 kg : le seuil fixe, par kg de matière sèche, y reste
        val r = reference(besoin(NutrientMacro.CAL, "BW - 20"))
            .apply { poserSeuil(NutrientMacro.CAL, Reflevel.OPTIMIN, 8.0, UnitReqEnum.PERKGDM) }
        val seuils = seuilsPourMilleKcal(r, listOf(16.0, 81.0), listOf(1.0)).associateBy { it.parMatiereSeche }
        assertEquals(setOf(true, false), seuils.keys)
        assertEquals(8.0, seuils.getValue(true).valeur)
        assertEquals(81.0, seuils.getValue(false).poids)
    }

    @Test
    fun planEvolutif_besoinAuPoidsEtAuxVariablesDeLEtape() = runTest {
        val reference = reference(besoin(NutrientMain.PROTEINE, "(1 + ACT) * BW"))
        fun etape(uuid: String, poids: Double? = null, activite: Double? = null) = ration(riz to 320.0).copy(
            uuid = uuid, name = uuid, poids = poids, etapeEvolutive = poids != null,
            refRationParente = if (poids != null) "parent" else null,
            suppVarp = listOfNotNull(activite?.let { SupplementalvariableP(VariableKind.Activity, it) }).toMutableList()
        )
        val consultation = ConsultationEv(
            uuid = "c", date = LocalDate(2026, 12, 28), weight = 16.0,
            suppVarp = mutableListOf(SupplementalvariableP(VariableKind.Activity, 0.0)),
            rations = mutableListOf(etape("parent"), etape("lourd", 32.0), etape("travail", 16.0, 1.0))
        )
        val bilans = BilanPlanEvolutif.calculer(consultation, reference, emptyList(), InMemoryEquationRepository())
        fun couverture(uuid: String) =
            bilans.getValue(uuid).couverturesMin.getValue(NutrientMain.PROTEINE.label).pourcentage
        // 32 g de protéines : 200 % de 16 g, puis 100 % de 32 g (poids doublé ou travail léger)
        assertEquals(200.0, couverture("parent"), 1e-6)
        assertEquals(100.0, couverture("lourd"), 1e-6)
        assertEquals(100.0, couverture("travail"), 1e-6)
    }

    @Test
    fun compteRendu_nommeLesBesoinsNonCalcules() = runTest {
        val r = reference(besoin(NutrientMacro.CAL, "0.04 * BW + ACT"))
        suspend fun html(vue: ReferenceEv) = HtmlDocumentBuilder.buildHtml(
            DocumentType.RATION_ANALYSIS,
            ExportData(
                animal = null, ration = Ration(uuid = "r", idConsult = "c", name = "Ration"), reference = vue,
                poidsAnimal = 16.0, poidsMetabolique = 8.0, besoinEnergetiqueStandard = 800.0,
                besoinEnergetiqueTotal = 800.0, equations = InMemoryEquationRepository()
            )
        )
        val sansActivite = r.pour16kg()
        val note = listOf(sansActivite).texteBesoinsNonCalcules()!!.substringBefore("\n").take(20)
        assertTrue(html(sansActivite).contains(note))
        assertFalse(html(r.pour16kg(activite(ActivitePhysique.TRAVAIL_LEGER))).contains(note))
    }

    /** La vue sert aussi au choix des K. */
    @Test
    fun vuePourLAnimal_gardeLesCoefficientsK() {
        val r = reference(besoin(NutrientMacro.CAL, "0.04 * BW")).apply {
            nomk1 = "Race"
            nomk5 = "Autre"
            modk1 = mutableListOf(CoefP(description = "Nordique", coef = 0.8, groupUUID = 0))
            modk5 = mutableListOf(CoefP(description = "Chaleur", coef = 1.1, groupUUID = 0))
        }
        val vue = r.pour16kg()
        assertEquals(listOf("Race", "Autre"), listOf(vue.nomk1, vue.nomk5))
        assertEquals(
            listOf("Nordique" to 0.8, "Chaleur" to 1.1), (vue.modk1 + vue.modk5).map { it.description to it.coef }
        )
        vue.modk1.clear()
        assertEquals(1, r.modk1.size, "la copie a ses propres listes")
    }

    @Test
    fun equationSansEffet_estExpliqueeDansLEditeur() {
        assertNull(BesoinsCalcules.raisonIgnoree(besoin(NutrientMacro.CAL, "BW")))
        val entretien = besoin(NutrientMain.ENERGIE, "BW").copy(kind = EquationKind.ENERGYNEED)
        assertNull(BesoinsCalcules.raisonIgnoree(entretien))
        // Même règle que le calcul : une raison donnée si et seulement si l'équation est écartée
        val ecartees = listOf(
            besoin(NutrientMacro.CAL, "BW", ratio = true),
            besoin(NutrientMain.ENERGIE, "BW"),
            besoin(NutrientMacro.CAL, "BW").copy(nutrient = null)
        )
        val raisons = listOf("equation.besoin.ratio", "equation.besoin.energie", "equation.besoin.sansNutriment")
        assertEquals(raisons.map { translate(it) }, ecartees.map { BesoinsCalcules.raisonIgnoree(it) })
        assertTrue(BesoinsCalcules.equations(reference(*ecartees.toTypedArray())).isEmpty())
    }

    /** Les référentiels maladies s'appliquent à chaque groupe : leurs variables s'y saisissent aussi. */
    @Test
    fun troupeau_demandeLesVariablesDesMaladies() {
        val maladie = reference(
            besoin(NutrientMacro.CAL, "ACT * BW"),
            Equation(equationScript = "D * (BW + CW) + 0 * PROTEINE + 0 * BE", kind = EquationKind.ENERCOMP),
            maladie = true, uuid = "mal"
        )
        assertEquals(emptyList(), variablesEquationsTroupeau(reference()))
        assertEquals(setOf("ACT", "D", "CW"), variablesEquationsTroupeau(reference(), listOf(maladie)).toSet())
    }
}
