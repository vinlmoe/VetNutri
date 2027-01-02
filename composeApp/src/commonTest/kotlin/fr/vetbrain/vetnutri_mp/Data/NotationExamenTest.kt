package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Localization.translate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Barème, note automatique, statistiques, dossier de notation et rattachement des copies à un examen. */
class NotationExamenTest {

    private val bareme = ExamGradingRuleSet(
        examId = "E1", exerciseId = "X1",
        ingredientRule = IngredientRule(forbidden = listOf("chocolat"), points = 5),
        // Sans bornes : ne rapporte jamais de points, donc hors barème
        rationQuantityRule = MinMaxPointsRule(points = 5),
        energyDensityRule = MinMaxPointsRule(min = 1.0, max = 2.0, points = 4),
        nutrientRules = listOf(
            NutrientRule("PROTEINE", min = 20.0, points = 3), NutrientRule("", min = 1.0, points = 9)
        ),
        adviceRule = AdviceRule(enabled = false, requiredWords = listOf("eau"), points = 3),
        customCriteria = listOf(
            FlexibleCriterionRule(
                id = "c1", label = "Poids", metric = FlexibleMetricKind.ANIMAL_WEIGHT_KG, min = 5.0, points = 1.5
            )
        )
    )

    @Test
    fun pointsBareme_neCompteQueLesCriteresActifsEtConfigures() {
        // ingrédients 5 + densité 4 + protéines 3 + critère perso 1,5
        assertEquals(13.5, pointsBareme(bareme), 1e-9)
        assertEquals(4, criteresBareme(bareme).size)
    }

    @Test
    fun noteAutomatique_plafonneeOuProportionnelle() {
        // Barème de 13,5 points, note sur 20
        assertEquals(9.0, noteAutomatique(9.0, bareme), 1e-9)
        assertEquals(20.0, noteAutomatique(25.0, bareme), 1e-9)
        val proportionnel = bareme.copy(notationProportionnelle = true)
        assertEquals(13.33, noteAutomatique(9.0, proportionnel), 1e-9)
        assertEquals(20.0, noteAutomatique(13.5, proportionnel), 1e-9)
    }

    private fun note(etudiant: String, finale: Double, ingredientOk: Boolean, energyOk: Boolean) = ExamGrade(
        examId = "E1", exerciseId = "X1", studentId = etudiant, animalId = etudiant, animalName = etudiant,
        consultationId = null, autoScore = finale, manualScore = null, finalScore = finale,
        detail = ExamGradeDetail(
            ingredientOk = ingredientOk, energyOk = energyOk,
            nutrientResults = listOf(NutrientResult("PROTEINE", 25.0, true, 3)),
            customCriteriaResults = listOf(
                FlexibleCriterionResult(
                    "c1", "Poids", FlexibleMetricKind.ANIMAL_WEIGHT_KG, RationScope.ALL, ok = false
                )
            )
        )
    )

    @Test
    fun statistiquesNotes_moyenneMedianeEcartTypeEtReussiteParCritere() {
        val notes = listOf(
            note("a", 8.0, true, false), note("b", 12.0, true, true),
            note("c", 16.0, false, true), note("d", 20.0, true, true)
        )
        val stats = statistiquesNotes(notes, bareme)!!
        assertEquals(4, stats.copies)
        assertEquals(14.0, stats.moyenne, 1e-9)
        assertEquals(14.0, stats.mediane, 1e-9)
        assertEquals(4.47213595499958, stats.ecartType, 1e-12, "écart-type de population")
        assertEquals(3, stats.auDessusMoyenne)
        assertEquals(4, stats.histogramme.sumOf { it.copies })
        assertEquals(1, stats.histogramme.last().copies) // 20/20 dans la dernière classe
        val parType = stats.reussites.associate { it.critere.type to it.valides }
        assertEquals(3, parType[TypeCritereNotation.INGREDIENTS])
        assertEquals(3, parType[TypeCritereNotation.DENSITE])
        assertEquals(4, parType[TypeCritereNotation.NUTRIMENT])
        assertEquals(0, parType[TypeCritereNotation.PERSONNALISE])
        assertNull(statistiquesNotes(emptyList(), bareme))
    }

    @Test
    fun critereValide_reglesDuMemeNutrimentEtCriteresDeMemeLibelle() {
        val memes = ExamGradingRuleSet(
            examId = "E1", exerciseId = "X1",
            nutrientRules = listOf(NutrientRule("CAL", min = 1.0), NutrientRule("CAL", max = 2.0)),
            customCriteria = listOf(
                FlexibleCriterionRule(id = "a", label = "Seuil", min = 1.0),
                FlexibleCriterionRule(id = "b", label = "Seuil", max = 2.0)
            )
        )
        fun resultat(id: String, ok: Boolean) =
            FlexibleCriterionResult(id, "Seuil", FlexibleMetricKind.TOTAL_RATION_QUANTITY, RationScope.ALL, ok = ok)
        val detail = ExamGradeDetail(
            nutrientResults = listOf(NutrientResult("CAL", 3.0, true, 1), NutrientResult("CAL", 3.0, false, 0)),
            customCriteriaResults = listOf(resultat("a", true), resultat("b", false))
        )
        assertEquals(listOf(true, false, true, false), criteresBareme(memes).map { critereValide(it, detail) })
    }

    @Test
    fun identifiantsCopies_uniquesMemeSansNumeroOuEnDoublon() {
        val ids = identifiantsCopies(listOf("a1" to "123", "a2" to "", "a3" to null, "a4" to "456", "a5" to "456"))
        assertEquals("123", ids["a1"])
        assertEquals("animal:a2", ids["a2"])
        assertEquals("animal:a3", ids["a3"])
        assertEquals("456 (a4)", ids["a4"])
        assertEquals("456 (a5)", ids["a5"])
        assertEquals(5, ids.values.toSet().size)
    }

    @Test
    fun examensDisponibles_compteLesAnimauxDistincts() {
        val copies = listOf(
            Triple("E1", "X1", "a1"), Triple("E1", "X1", "a1"), Triple("E1", "X1", "a2"),
            Triple("E1", "X2", "a3"), Triple(null, "X1", "a4"), Triple("E2", " ", "a5")
        )
        val attendus = listOf(ExamenDisponible("E1", "X1", 2), ExamenDisponible("E1", "X2", 1))
        assertEquals(attendus, examensDisponibles(copies))
    }

    @Test
    fun dossierNotation_allerRetourEtRefusDesAutresJson() {
        val dossier = DossierNotation(
            enregistreLeEpochMs = 42, examId = "E1", exerciseId = "X1",
            bareme = bareme.copy(notationProportionnelle = true),
            notes = listOf(note("a", 12.5, true, false).copy(manualScore = 14.0, finalScore = 14.0)),
            copiesJson = "{\"animals\":[]}"
        )
        val relu = decoderDossierNotation(encoderDossierNotation(dossier))
        assertEquals(dossier, relu)
        assertNull(decoderDossierNotation("{\"animals\":[]}"))
        assertNull(decoderDossierNotation("pas du json"))
        assertNull(decoderDossierNotation(encoderDossierNotation(dossier.copy(format = "autre"))))
    }

    private fun envelope(vararg animaux: AnimalApi) = jsonEchange.encodeToString(
        ApiEnvelope.serializer(), ApiEnvelope(version = "3", generatedAtEpochMs = 0, animals = animaux.toList())
    )

    private fun animalApi(
        uuid: String,
        examen: String? = null,
        exercice: String? = null,
        etudiant: String? = null
    ) = AnimalApi(
        uuid = uuid, name = uuid, isDead = false, sexId = 0, specieId = "CHIEN", ownerName = "", breed = "",
        summary = "", exam = examen != null, examStudentNumber = examen, examExerciseId = exercice,
        examStudentId = etudiant
    )

    private fun animauxDe(copie: CopiePreparee) =
        jsonEchange.decodeFromString(ApiEnvelope.serializer(), copie.json!!).animals

    @Test
    fun preparerCopieJson_rattacheLesCopiesSansExamen() {
        fun preparer(nom: String, rattacher: Boolean) =
            preparerCopieJson(FichierJson(nom, envelope(animalApi("a"))), "NUT2026", "EX1", rattacher)
        val copie = preparer("22015.json", rattacher = true)
        assertEquals(1, copie.rattaches)
        val a = animauxDe(copie).single()
        assertEquals("NUT2026", a.examStudentNumber)
        assertEquals("EX1", a.examExerciseId)
        assertEquals("22015", a.examStudentId) // numéro tiré du nom du fichier
        assertEquals(true, a.exam)
        // Sans rattachement : l'animal est laissé tel quel et signalé
        val brut = preparer("x.json", rattacher = false)
        assertEquals(0, brut.rattaches)
        assertEquals(1, brut.autreExamen)
    }

    @Test
    fun preparerCopieJson_respecteLesCopiesDejaRattachees() {
        val json = envelope(animalApi("a", "NUT2026", "EX1", "22001"), animalApi("b", "AUTRE", "EX9", "7"))
        // Enveloppe jsonbin { "record": … } acceptée
        val lot = FichierJson("lot.json", "{\"record\": $json}")
        val copie = preparerCopieJson(lot, "nut2026", "ex1", rattacher = true)
        assertNull(copie.erreur)
        assertEquals(2, copie.animaux)
        assertEquals(0, copie.rattaches)
        assertEquals(1, copie.autreExamen)
        assertEquals(listOf("22001", "7"), animauxDe(copie).map { it.examStudentId })
        assertEquals("AUTRE", animauxDe(copie)[1].examStudentNumber)
    }

    @Test
    fun preparerCopieJson_signaleLesFichiersIllisibles() {
        fun erreur(contenu: String) = preparerCopieJson(FichierJson("f.json", contenu), "E", "X", true).erreur
        assertEquals(translate("copie.aucunAnimal"), erreur(envelope()))
        assertNotNull(erreur("pas du json"))
        assertNotNull(erreur("{\"a\": 1}"))
    }

    @Test
    fun preparerCopieJson_litUneRationSansEspece() {
        // L'export n'écrit pas un champ nul
        val consultation = ConsultationEv(rations = mutableListOf(Ration())).toApi()
        val copie = envelope(animalApi("a").copy(consultations = listOf(consultation)))
        assertNull(preparerCopieJson(FichierJson("22015.json", copie), "NUT2026", "EX1", rattacher = true).erreur)
    }
}
