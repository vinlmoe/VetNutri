package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Data.AdviceRule
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.ExamGrade
import fr.vetbrain.vetnutri_mp.Data.ExamGradingRuleSet
import fr.vetbrain.vetnutri_mp.Data.FlexibleCriterionRule
import fr.vetbrain.vetnutri_mp.Data.FlexibleMetricKind
import fr.vetbrain.vetnutri_mp.Data.IngredientRule
import fr.vetbrain.vetnutri_mp.Data.MinMaxPointsRule
import fr.vetbrain.vetnutri_mp.Data.NutrientRule
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.RationScope
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.ReferenceRule
import fr.vetbrain.vetnutri_mp.Data.criteresBareme
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Service.ExamGradingCsvService
import fr.vetbrain.vetnutri_mp.Service.FileService
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import fr.vetbrain.vetnutri_mp.Utils.DossierPersonnelDeTest
import fr.vetbrain.vetnutri_mp.Utils.attendre
import fr.vetbrain.vetnutri_mp.View.mesureCritere
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.ConsultationItem
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.IngredientSummary
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.RationSummary
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate

/**
 * Notes des copies d'examen : chaque type de règle, chaque mesure de critère personnalisé, bornes comprises et portée
 * des rations ; distributions de l'analyse, lecture du CSV Moodle, sessions d'import et versions du barème relues.
 */
class CorrectionCopiesTest {
    private val maison = DossierPersonnelDeTest()
    private val base = BaseDeTest()

    @AfterTest
    fun fermer() {
        base.close()
        maison.close()
    }

    private fun viewModel(): ExamGradingViewModel {
        val depots = RoomRepositories(base.db)
        return base.suivre(
            ExamGradingViewModel(depots.examGradingRepository, depots.exportImportRepository, FileService())
        )
    }

    private fun ration(
        id: String,
        actuelle: Boolean,
        quantite: Double,
        densite: Double?,
        kcal: Double?,
        bee: Double?,
        poids: Double?,
        proteines: Double?,
        nutriments: Map<String, Double?>,
        vararg ingredients: String
    ) = RationSummary(
        rationId = id, name = id, actual = actuelle, quantity = quantite, energyTotalKcal = kcal,
        energyDensity = densite, beeKcal = bee, animalWeightKg = poids, animalMetabolicWeightKg = poids,
        proteins = proteines,
        nutrientValues = nutriments, ratioValues = emptyMap(),
        ingredients = ingredients.map { IngredientSummary(it, 1.0) },
        animalName = "", consultationDate = "", referenceLabel = null, speciesLabel = ""
    )

    private fun copie(
        animal: String,
        nom: String,
        rations: List<RationSummary>,
        etudiant: String? = null,
        date: LocalDate? = null,
        reference: String? = null,
        conseils: String = ""
    ) = ConsultationItem(
        consultationId = "$animal-$date", animalId = animal, animalName = nom, objective = "", dateLabel = "",
        referenceLabel = null, referenceId = reference, speciesLabel = "", rationCount = rations.size,
        totalRationQuantity = rations.sumOf { it.quantity }, rations = rations, espece = Espece.CHIEN,
        rawDate = date, keywordIds = emptyList(), studentIdentifier = etudiant, adviceText = conseils
    )

    private val actuelle = ration(
        "r1", true, 200.0, 3.5, 700.0, 800.0, 10.0, 40.0, mapOf("PROT" to 40.0, "CAL" to 2.0),
        "Croquettes", "Œuf entier"
    )
    private val proposee = ration(
        "r2", false, 100.0, 4.0, 400.0, 850.0, 9.0, 30.0, mapOf("PROT" to 30.0, "CAL" to 1.0), "Riz blanc"
    )
    private val vide = ration("r3", false, 0.0, null, null, null, null, null, mapOf("PROT" to null))

    private val copies = listOf(
        // Consultation plus ancienne du même animal : ignorée
        copie("a1", "Zoé", listOf(vide), "101", LocalDate(2026, 1, 1)),
        copie(
            "a1", "Zoé", listOf(actuelle, proposee), "101", LocalDate(2026, 3, 1),
            reference = "ref-1", conseils = "Donner de l'eau fraîche"
        ),
        copie("a2", "Médor", listOf(vide))
    )

    private fun critere(
        id: String,
        mesure: FlexibleMetricKind,
        portee: RationScope,
        points: Double,
        min: Double? = null,
        max: Double? = null,
        nutriment: String = "",
        inclus: List<String> = emptyList(),
        exclus: List<String> = emptyList(),
        tous: Boolean = true,
        actif: Boolean = true
    ) = FlexibleCriterionRule(
        id, "Critère $id", actif, mesure, portee, nutriment, inclus, exclus, tous, min, max, points
    )

    private val bareme = ExamGradingRuleSet(
        examId = "NUT", exerciseId = "EX", autoScoreMax = 30.0,
        ingredientRule = IngredientRule(
            required = listOf("oeuf entier", " "), forbidden = listOf("chocolat"), points = 5
        ),
        rationQuantityRule = MinMaxPointsRule(min = 300.0, max = 300.0, points = 4),
        energyDensityRule = MinMaxPointsRule(min = 3.6, max = 3.7, points = 3),
        nutrientRules = listOf(
            NutrientRule("PROT", min = 70.0, points = 2),
            NutrientRule("CAL", max = 2.5, points = 1),
            NutrientRule("PROT", points = 8),
            NutrientRule("PROT", enabled = false, min = 1.0, points = 8)
        ),
        referenceRule = ReferenceRule(allowedReferenceIds = listOf(" ref-1 "), points = 1),
        adviceRule = AdviceRule(requiredWords = listOf("EAU FRAICHE"), forbiddenWords = listOf("sel"), points = 2),
        customCriteria = listOf(
            critere("c1", FlexibleMetricKind.TOTAL_RATION_QUANTITY, RationScope.ALL, 0.5, min = 300.0),
            critere("c2", FlexibleMetricKind.ENERGY_DENSITY, RationScope.CURRENT_ONLY, 0.25, max = 3.5),
            critere("c3", FlexibleMetricKind.BEE_KCAL, RationScope.PROPOSED_ONLY, 1.0, min = 850.0, max = 850.0),
            critere("c4", FlexibleMetricKind.ENERGY_INTAKE_KCAL, RationScope.ALL, 3.0, min = 1200.0),
            critere("c5", FlexibleMetricKind.PROTEIN_INTAKE_G, RationScope.FIRST_PROPOSED, 0.1, min = 30.0),
            critere("c6", FlexibleMetricKind.ANIMAL_WEIGHT_KG, RationScope.ALL, 0.9, max = 9.0),
            critere("c7", FlexibleMetricKind.NUTRIENT_TOTAL, RationScope.ALL, 0.2, min = 3.0, nutriment = " CAL "),
            critere("c8", FlexibleMetricKind.NUTRIENT_TOTAL, RationScope.ALL, 3.0, min = 0.0),
            critere("c9", FlexibleMetricKind.RATION_COUNT, RationScope.PROPOSED_ONLY, 0.3, min = 1.0, max = 1.0),
            critere(
                "c10", FlexibleMetricKind.INGREDIENT_KEYWORDS, RationScope.PROPOSED_ONLY, 0.4,
                inclus = listOf("riz", "oeuf"), tous = false
            ),
            critere(
                "c11", FlexibleMetricKind.INGREDIENT_KEYWORDS, RationScope.ALL, 3.0,
                inclus = listOf("riz", "oeuf"), exclus = listOf("croquette")
            ),
            critere("c12", FlexibleMetricKind.ADVICE_KEYWORDS, RationScope.ALL, 0.6, exclus = listOf("sel")),
            critere("c13", FlexibleMetricKind.REFERENCE_ID, RationScope.ALL, 3.0, inclus = listOf("ref")),
            critere("c14", FlexibleMetricKind.REFERENCE_ID, RationScope.ALL, 0.7, inclus = listOf("REF-1")),
            critere("c15", FlexibleMetricKind.RATION_COUNT, RationScope.ALL, 3.0, min = 0.0, actif = false),
            critere("", FlexibleMetricKind.RATION_COUNT, RationScope.ALL, 3.0)
        )
    )

    @Test
    fun computeGrades_chaqueRegleEtChaqueCritere() {
        val vm = viewModel()
        vm.updateRule(bareme)
        vm.computeGrades(copies, "NUT", "EX")
        val (medor, zoe) = vm.grades.value
        assertEquals(2, vm.grades.value.size)

        assertEquals("101", zoe.studentId)
        assertEquals("a1-2026-03-01", zoe.consultationId)
        assertEquals(21.05, zoe.autoScore)
        assertEquals(21.05, zoe.finalScore)
        val d = zoe.detail
        assertEquals(
            listOf(5, 4, 3, 1, 2),
            listOf(d.ingredientPoints, d.rationPoints, d.energyPoints, d.referencePoints, d.advicePoints)
        )
        assertEquals(300.0, d.rationQuantity)
        assertEquals(1100.0 / 300.0, assertNotNull(d.energyDensity), 1e-12)
        assertEquals("ref-1", d.referenceId)
        assertEquals(listOf(true, false, false, false), d.nutrientResults.map { it.ok })
        assertEquals(listOf(70.0, 3.0, 70.0, 70.0), d.nutrientResults.map { it.value })
        assertEquals(listOf(2, 0, 0, 0), d.nutrientResults.map { it.points })
        assertEquals(
            listOf("c1", "c2", "c3", "c5", "c7", "c9", "c10", "c12", "c14"),
            d.customCriteriaResults.filter { it.ok }.map { it.id }
        )
        assertEquals(
            listOf(300.0, 3.5, 850.0, 1100.0, 30.0, 10.0, 3.0, null, 1.0, null, null, null, null, null, null, 2.0),
            d.customCriteriaResults.map { it.measuredNumber }
        )
        val mots = d.customCriteriaResults.associate { it.id to it.measuredText }
        assertEquals("Croquettes | Œuf entier | Riz blanc", mots["c11"])
        assertEquals("ref-1", mots["c13"])
        assertEquals("300.0", mots["c1"])
        // Critère sans identifiant : nommé par sa mesure et son libellé
        assertEquals("RATION_COUNT:Critère ", d.customCriteriaResults.last().id)

        assertEquals("animal:a2", medor.studentId)
        // Calcium et poids inconnus : leurs maximums ne sont pas tenus pour respectés
        assertEquals(0.9, medor.autoScore, 1e-9)
        assertNull(medor.detail.energyDensity)
        assertEquals(listOf("c9", "c12"), medor.detail.customCriteriaResults.filter { it.ok }.map { it.id })
        assertEquals(translate("notation.message.notesCalculees", "2"), vm.message.value)
    }

    /** Des maximums larges : seule une mesure connue les respecte, et une mesure absente se dit inconnue. */
    @Test
    fun computeGrades_mesureInconnue_sansPointEtDiteInconnue() {
        val numeriques = FlexibleMetricKind.entries.filter { !it.textuelle && it != FlexibleMetricKind.RATION_COUNT }
        val maximums = ExamGradingRuleSet(
            examId = "NUT", exerciseId = "EX", autoScoreMax = 100.0,
            rationQuantityRule = MinMaxPointsRule(max = 9_999.0, points = 1),
            energyDensityRule = MinMaxPointsRule(max = 9_999.0, points = 1),
            nutrientRules = listOf(NutrientRule("CAL", max = 9_999.0, points = 1)),
            customCriteria = numeriques.map {
                critere(it.name, it, RationScope.ALL, 1.0, max = 9_999.0, nutriment = "CAL")
            }
        )
        val inconnue = translate("notation.mesureInconnue")
        val criteres = criteresBareme(maximums)
        fun noter(vararg rations: RationSummary): ExamGrade {
            val vm = viewModel()
            vm.updateRule(maximums)
            vm.computeGrades(listOf(copie("a", "A", rations.toList())), "NUT", "EX")
            return vm.grades.value.single()
        }
        val sansRation = noter()
        assertEquals(0.0, sansRation.autoScore)
        assertEquals(List(criteres.size) { inconnue }, criteres.map { mesureCritere(it, sansRation.detail) })
        // Seule la quantité est connue : la règle et le critère qui la lisent
        val sansMesure = noter(ration("r", false, 120.0, null, null, null, null, null, mapOf("CAL" to null)))
        assertEquals(2.0, sansMesure.autoScore)
        assertEquals(criteres.size - 2, criteres.count { mesureCritere(it, sansMesure.detail) == inconnue })
        // Un zéro connu respecte un maximum
        val zero = noter(ration("r", false, 120.0, 0.0, 0.0, 0.0, 5.0, 0.0, mapOf("CAL" to 0.0)))
        assertEquals(criteres.size.toDouble(), zero.autoScore)
        assertTrue(ExamGradingCsvService().exportGradesToCsv(listOf(sansRation)).contains("CAL::false:0"))
    }

    /** Une copie sans poids ni énergie connue, et une ration vide : null, et non zéro. */
    @Test
    fun rationsDesCopies_mesuresInconnuesGardeesNulles() = runBlocking {
        val animal = AnimalEv(uuid = "a", nom = "Rex")
        val aliment = AlimentEv(uuid = "x", nom = "X", typeAliment = FoodKind.COMPLET).apply {
            setNutrient(NutrientMain.CELLULOSE, 0.0)
        }
        val consultation = ConsultationEv(
            uuid = "c", idAnim = "a", referenceGeneraleId = "ref",
            rations = mutableListOf(
                Ration(
                    uuid = "pleine",
                    alimentMutableList = mutableListOf(AlimentRation(aliment = aliment, quantite = 50.0))
                ),
                Ration(uuid = "vide")
            )
        )
        val vm = base.suivre(
            CrossConsultationAnalysisViewModel(
                faux { nom, _ -> if (nom == "getAllAnimals") listOf(animal) else null },
                faux { nom, _ ->
                    if (nom == "getConsultationsForAnimals") mapOf("a" to listOf(consultation)) else null
                },
                faux { nom, _ -> if (nom == "getReferenceEvById") ReferenceEv(uuid = "ref") else null },
                InMemoryEquationRepository()
            )
        )
        vm.loadConsultations()
        attendre { vm.allItems.value.isNotEmpty() }
        val (pleine, vide) = vm.allItems.value.single().rations
        for (r in listOf(pleine, vide)) assertEquals(
            List(6) { null },
            listOf(
                r.animalWeightKg, r.animalMetabolicWeightKg, r.energyDensity, r.energyTotalKcal, r.proteins,
                r.nutrientValues.getValue("CAL")
            )
        )
        assertEquals(50.0, pleine.quantity)
        assertEquals(0.0, pleine.nutrientValues.getValue("CELLULOSE"), "teneur connue, nulle")
        assertNull(vide.nutrientValues.getValue("CELLULOSE"))
    }

    @Test
    fun computeGrades_reglesSansConditionOuInactives() {
        val vm = viewModel()
        vm.updateRule(ExamGradingRuleSet("NUT", "EX"))
        vm.computeGrades(copies, "NUT", "EX")
        assertEquals(listOf(0.0, 0.0), vm.grades.value.map { it.autoScore })

        vm.updateRule(
            bareme.copy(
                ingredientRule = bareme.ingredientRule.copy(enabled = false),
                rationQuantityRule = bareme.rationQuantityRule.copy(enabled = false),
                energyDensityRule = bareme.energyDensityRule.copy(enabled = false),
                nutrientRules = emptyList(),
                referenceRule = bareme.referenceRule.copy(enabled = false),
                adviceRule = bareme.adviceRule.copy(enabled = false),
                customCriteria = emptyList()
            )
        )
        vm.computeGrades(copies, "NUT", "EX")
        assertEquals(listOf(0.0, 0.0), vm.grades.value.map { it.autoScore })
    }

    @Test
    fun computeGrades_ingredientInterditEtNoteManuelleGardee() {
        val vm = viewModel()
        vm.updateRule(bareme.copy(ingredientRule = IngredientRule(forbidden = listOf("CROQUETTES"), points = 5)))
        vm.computeGrades(copies, "NUT", "EX")
        assertEquals(listOf(false, true), vm.grades.value.map { it.detail.ingredientOk }.reversed())
        assertEquals(16.05, vm.grades.value.last().autoScore)

        vm.updateManualScore("101", 12.5)
        assertEquals(12.5, vm.grades.value.last().finalScore)
        vm.computeGrades(copies, "NUT", "EX")
        assertEquals(12.5, vm.grades.value.last().finalScore)
        assertEquals(16.05, vm.grades.value.last().autoScore)
        vm.updateManualScore("101", null)
        assertEquals(16.05, vm.grades.value.last().finalScore)
    }

    @Test
    fun runRmdLikeAnalysis_quantilesEtHistogramme() {
        val vm = viewModel()
        // La première ration proposée sert de mesure
        fun animal(n: Int, poids: Double) = copie(
            "a$n", "A$n",
            listOf(
                actuelle.copy(animalWeightKg = 99.0),
                proposee.copy(animalWeightKg = poids, beeKcal = null, proteins = 30.0)
            )
        )
        val animaux = (1..11).map { animal(it, it.toDouble()) } + animal(12, Double.NaN)
        vm.runRmdLikeAnalysis(animaux)
        val poids = vm.metricDistributions.value.first()
        assertEquals(ExamAnalysisMetricId.WEIGHT_KG, poids.metricId)
        assertEquals(11, poids.count)
        assertEquals(
            listOf(1.0, 2.0, 6.0, 10.0, 11.0), listOf(poids.min, poids.p10, poids.median, poids.p90, poids.max)
        )
        assertEquals(5.4, poids.suggestedLow, 1e-9)
        assertEquals(6.6, poids.suggestedHigh, 1e-9)
        assertEquals(List(9) { 1 } + 2, poids.histogram.map { it.count })
        // Besoin absent partout : pas de distribution ; valeur unique : une seule classe
        assertEquals(
            listOf("WEIGHT_KG", "ENERGY_INTAKE_KCAL", "ENERGY_DENSITY_KCAL_100", "PROTEIN_G"),
            vm.metricDistributions.value.map { it.metricId.name }
        )
        assertEquals(12, vm.metricDistributions.value.last().histogram.single().count)

        vm.runRmdLikeAnalysis(emptyList())
        assertTrue(vm.metricDistributions.value.isEmpty())
        assertEquals(translate("notation.message.aucuneCopie"), vm.message.value)
    }

    /** Comme les critères qu'elles servent à régler, les distributions ignorent une ration actuelle. */
    @Test
    fun runRmdLikeAnalysis_copieSansRationProposee_compteeAPart() {
        val vm = viewModel()
        vm.runRmdLikeAnalysis(
            listOf(
                copie("a1", "A1", listOf(actuelle, proposee)), copie("a2", "A2", listOf(actuelle)),
                copie("a3", "A3", emptyList())
            )
        )
        assertEquals(listOf(9.0), vm.metricDistributions.value.first().values)
        assertEquals(2, vm.copiesSansProposition.value)
        vm.runRmdLikeAnalysis(listOf(copie("a1", "A1", listOf(proposee))))
        assertEquals(0, vm.copiesSansProposition.value)
    }

    @Test
    fun appliquerUnCritere_remplaceLePrecedent() {
        val vm = viewModel()
        vm.updateRule(ExamGradingRuleSet("NUT", "EX"))
        vm.applyAnalysisMetricAsCriterion(ExamAnalysisMetricId.ENERGY_DENSITY_KCAL_100, 1.0, 2.0, 1.0)
        vm.applyAnalysisMetricAsCriterion(ExamAnalysisMetricId.ENERGY_DENSITY_KCAL_100, 3.0, 4.0, 2.0)
        vm.applyNutrientCriterion(" CAL / P ", 1.0, null, 0.5)
        vm.applyNutrientCriterion(" ", 1.0, null, 0.5)
        assertEquals(
            listOf(
                FlexibleCriterionRule(
                    id = "analysis_ENERGY_DENSITY_KCAL_100",
                    label = translate("auto.viewmodel.examgradingviewmodel.densite_energie_kcal_100g"),
                    metric = FlexibleMetricKind.ENERGY_DENSITY, rationScope = RationScope.FIRST_PROPOSED,
                    min = 3.0, max = 4.0, points = 2.0
                ),
                FlexibleCriterionRule(
                    id = "analysis_nutrient_cal_p",
                    label = translate("auto.viewmodel.examgradingviewmodel.nutrient_label", "CAL / P"),
                    metric = FlexibleMetricKind.NUTRIENT_TOTAL, rationScope = RationScope.FIRST_PROPOSED,
                    nutrientLabel = "CAL / P", min = 1.0, points = 0.5
                )
            ),
            vm.rule.value?.customCriteria
        )
    }

    /** Hors ligne et sans cache, chaque copie du CSV est en erreur : seule la lecture du fichier compte. */
    private fun lignesLues(csv: String) = runBlocking {
        val vm = viewModel()
        val fini = CompletableDeferred<Unit>()
        vm.importFromMoodleCsv(csv, "NUT", "EX", offlineOnly = true) { fini.complete(Unit) }
        withTimeout(30_000) { fini.await() }
        val session = assertNotNull(vm.lastImportSession.value)
        assertTrue(session.offlineOnly)
        assertEquals("moodle.csv", session.sourceFileName)
        assertTrue(session.entries.none { it.success })
        session.entries.map { listOf(it.nom, it.prenom, it.email, it.binId) }
    }

    @Test
    fun csvMoodle_separateursGuillemetsEtLignesSansReponse() {
        assertEquals(
            listOf(
                listOf("Dupont", "Anne", "anne@x.fr", "https://jsonbin.io/v3/b/1234567890ab"),
                listOf("Le Goff; dit Yann", "Jean", "jb@x.fr", "690a000643b1c97be9982db5"),
                listOf("Retour\nligne", "Léa", "", "abc")
            ),
            lignesLues(
                "\uFEFF\"Nom de famille\";Prénom;\"Adresse de courriel\";\"Réponse 1\"\r\n" +
                    "\"Dupont\"; Anne ;anne@x.fr;\"https://jsonbin.io/v3/b/1234567890ab\"\r\n" +
                    "\"Le Goff; dit Yann\";Jean;jb@x.fr;690a000643b1c97be9982db5\n\n" +
                    "Vide;Paul;p@x.fr;\n" +
                    "\"Retour\nligne\";Léa;;abc"
            )
        )
        assertEquals(listOf(listOf("", "", "e@x.fr", "abc")), lignesLues("email,bin_id\ne@x.fr,abc\n"))
    }

    @Test
    fun sessionsEtVersionsDuBareme_reluesParUnNouvelEcran() = runBlocking {
        lignesLues("nom,bin_id\nDupont,abc\n")
        val vm = viewModel()
        vm.updateRule(bareme)
        vm.saveRule()
        attendre { vm.ruleSnapshotHistory.value.isNotEmpty() }

        val autre = viewModel()
        autre.chargerExamenSiNouveau(" NUT ", "EX")
        attendre { autre.ruleSnapshotHistory.value.isNotEmpty() }
        assertEquals(bareme, autre.rule.value)
        assertEquals(bareme, autre.ruleSnapshotHistory.value.single().rule)
        assertEquals("Dupont", autre.importSessionHistory.value.single().entries.single().nom)
        assertEquals(autre.importSessionHistory.value.single(), autre.lastImportSession.value)
    }
}
