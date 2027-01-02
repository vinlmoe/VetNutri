package fr.vetbrain.vetnutri_mp.Data

import kotlinx.serialization.Serializable

/** Barème de l'exercice [exerciseId] de l'examen [examId] : une règle par critère et la note maximale. */
@Serializable
data class ExamGradingRuleSet(
    val examId: String,
    val exerciseId: String,
    val label: String = "",
    val autoScoreMax: Double = NOTE_MAX_PAR_DEFAUT,
    val ingredientRule: IngredientRule = IngredientRule(),
    val rationQuantityRule: MinMaxPointsRule = MinMaxPointsRule(points = 5),
    val energyDensityRule: MinMaxPointsRule = MinMaxPointsRule(points = 5),
    val nutrientRules: List<NutrientRule> = emptyList(),
    val referenceRule: ReferenceRule = ReferenceRule(points = 0),
    val adviceRule: AdviceRule = AdviceRule(points = 3),
    val customCriteria: List<FlexibleCriterionRule> = emptyList(),
    /** Vrai : note = points obtenus × note maximale / total du barème. Faux : points plafonnés. */
    val notationProportionnelle: Boolean = false
)

/** Ce que mesure un critère personnalisé. */
@Serializable
enum class FlexibleMetricKind {
    TOTAL_RATION_QUANTITY,
    ENERGY_DENSITY,
    BEE_KCAL,
    ENERGY_INTAKE_KCAL,
    PROTEIN_INTAKE_G,
    ANIMAL_WEIGHT_KG,
    NUTRIENT_TOTAL,
    RATION_COUNT,
    INGREDIENT_KEYWORDS,
    ADVICE_KEYWORDS,
    REFERENCE_ID;

    /** Vrai si le critère cherche des mots (inclus, exclus), faux s'il compare un nombre à des bornes. */
    val textuelle: Boolean
        get() = this == INGREDIENT_KEYWORDS || this == ADVICE_KEYWORDS || this == REFERENCE_ID
}

/** Rations de la consultation sur lesquelles porte un critère personnalisé. */
@Serializable
enum class RationScope {
    ALL,
    CURRENT_ONLY,
    PROPOSED_ONLY,
    FIRST_PROPOSED
}

/**
 * Critère personnalisé : une mesure ([metric], sur [rationScope]) comparée à [min] et [max] ou, pour un
 * texte, à des mots à trouver ([includes]) et à ne pas trouver ([excludes]).
 */
@Serializable
data class FlexibleCriterionRule(
    val id: String = "",
    val label: String = "",
    val enabled: Boolean = true,
    val metric: FlexibleMetricKind = FlexibleMetricKind.TOTAL_RATION_QUANTITY,
    val rationScope: RationScope = RationScope.ALL,
    val nutrientLabel: String = "",
    val includes: List<String> = emptyList(),
    val excludes: List<String> = emptyList(),
    val requireAllIncludes: Boolean = true,
    val min: Double? = null,
    val max: Double? = null,
    val points: Double = 0.0
)

/** Ingrédients exigés et interdits, par nom exact (casse et accents ignorés). */
@Serializable
data class IngredientRule(
    val enabled: Boolean = true,
    val required: List<String> = emptyList(),
    val forbidden: List<String> = emptyList(),
    val points: Int = 5
)

/** Valeur attendue entre [min] et [max] ; sans borne, la règle ne rapporte rien. */
@Serializable
data class MinMaxPointsRule(
    val enabled: Boolean = true,
    val min: Double? = null,
    val max: Double? = null,
    val points: Int = 0
)

/** Apport attendu d'un nutriment ([nutrientLabel] : son code), toutes rations confondues. */
@Serializable
data class NutrientRule(
    val nutrientLabel: String,
    val enabled: Boolean = true,
    val min: Double? = null,
    val max: Double? = null,
    val points: Int = 1
)

/** Référentiels acceptés pour la consultation. */
@Serializable
data class ReferenceRule(
    val enabled: Boolean = true,
    val allowedReferenceIds: List<String> = emptyList(),
    val points: Int = 0
)

/** Mots exigés et interdits dans les conseils écrits par l'étudiant. */
@Serializable
data class AdviceRule(
    val enabled: Boolean = true,
    val requiredWords: List<String> = emptyList(),
    val forbiddenWords: List<String> = emptyList(),
    val points: Int = 0
)

/** Valeurs relevées dans une copie (null : inconnue, sans point) et points obtenus à chaque critère du barème. */
@Serializable
data class ExamGradeDetail(
    val ingredientOk: Boolean = false,
    val ingredientPoints: Int = 0,
    val rationQuantity: Double? = null,
    val rationOk: Boolean = false,
    val rationPoints: Int = 0,
    val energyDensity: Double? = null,
    val energyOk: Boolean = false,
    val energyPoints: Int = 0,
    val nutrientResults: List<NutrientResult> = emptyList(),
    val referenceId: String? = null,
    val referenceOk: Boolean = false,
    val referencePoints: Int = 0,
    val adviceOk: Boolean = false,
    val advicePoints: Int = 0,
    val customCriteriaResults: List<FlexibleCriterionResult> = emptyList(),
    /** Questions d'une épreuve sans compte. */
    val questionResults: List<QuestionResult> = emptyList()
)

/** Résultat d'une [NutrientRule], dans l'ordre du barème. */
@Serializable
data class NutrientResult(
    val nutrientLabel: String,
    val value: Double?,
    val ok: Boolean,
    val points: Int
)

/** Résultat d'un [FlexibleCriterionRule] : nombre ou texte relevé dans la copie, et points. */
@Serializable
data class FlexibleCriterionResult(
    val id: String,
    val label: String,
    val metric: FlexibleMetricKind,
    val rationScope: RationScope,
    val measuredNumber: Double? = null,
    val measuredText: String = "",
    val ok: Boolean = false,
    val pointsAwarded: Double = 0.0
)

/** Note d'une copie : [finalScore] vaut la note saisie ([manualScore]) si elle existe, sinon la note calculée. */
@Serializable
data class ExamGrade(
    val examId: String,
    val exerciseId: String,
    val studentId: String,
    val animalId: String?,
    val animalName: String,
    val consultationId: String?,
    val autoScore: Double,
    val manualScore: Double?,
    val finalScore: Double,
    val detail: ExamGradeDetail
)

/** Ligne d'un export Moodle : l'étudiant et sa réponse, l'enregistrement jsonbin de sa copie ([binId]). */
@Serializable
data class ExamCsvRow(
    val nom: String = "",
    val prenom: String = "",
    val email: String = "",
    val binId: String
)

/** Résultat de l'import d'une copie ; [binId] : enregistrement jsonbin, fichier ou remise d'où elle vient. */
@Serializable
data class ExamCopyImportEntry(
    val nom: String = "",
    val prenom: String = "",
    val email: String = "",
    val binId: String,
    val success: Boolean,
    val fromCache: Boolean = false,
    val error: String = "",
    val importedAtEpochMs: Long
)

/** Import d'un lot de copies, gardé dans l'historique de l'examen. */
@Serializable
data class ExamCopyImportSession(
    val sessionId: String = "",
    val examId: String,
    val exerciseId: String,
    val sourceFileName: String = "moodle.csv",
    val importedAtEpochMs: Long,
    val forceRefresh: Boolean = false,
    val offlineOnly: Boolean = false,
    val entries: List<ExamCopyImportEntry> = emptyList()
) {
    val total: Int get() = entries.size
    val successCount: Int get() = entries.count { it.success }
    val errorCount: Int get() = entries.count { !it.success }
}

/** Version du barème gardée à chaque enregistrement. */
@Serializable
data class RuleSnapshotEntry(
    val snapshotId: String,
    val savedAtEpochMs: Long,
    val rule: ExamGradingRuleSet
)

/** Vrai si [valeur] est connue et entre [min] et [max] ; faux sans aucune borne. */
internal fun dansBornes(valeur: Double?, min: Double?, max: Double?): Boolean =
    valeur != null && (min != null || max != null) && (min == null || valeur >= min) && (max == null || valeur <= max)
