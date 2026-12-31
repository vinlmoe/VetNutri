package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Data.PoidsChien.SelectionRationsPrevision
import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/**
 * Fichier d'échange : export, sauvegarde, dépôts en ligne. Les versions déjà installées et le serveur lisent
 * ces noms de champs et ces valeurs par défaut : ne rien renommer.
 */
@Serializable
data class ApiEnvelope(
    val version: String,
    val generatedAtEpochMs: Long,
    val animals: List<AnimalApi>,
    val foods: List<FoodApi> = emptyList(),
    val rations: List<RationApi> = emptyList(),
    val recipes: List<RecipeApi> = emptyList(),
    val equations: List<EquationApi> = emptyList(),
    val biblioRefs: List<BiblioRefApi> = emptyList(),
    val references: List<ReferenceEvApi> = emptyList(),
    val conseils: List<ConseilApi> = emptyList(),
    val consultationKeywords: List<ConsultationKeywordApi> = emptyList(),
    /** Nutriments personnels cités par le fichier (absent des fichiers d'une version antérieure). */
    val customNutrients: List<CustomNutrientApi> = emptyList()
)

/** Fiche d'un animal ou d'un troupeau, avec ses consultations. */
@Serializable
data class AnimalApi(
    val uuid: String,
    val name: String,
    val isDead: Boolean,
    val externalId: String? = null,
    val sexId: Int,
    val specieId: String,
    val ownerName: String,
    @Serializable(with = LocalDateSerializer::class) val birthdate: LocalDate? = null,
    val breed: String,
    val summary: String,
    val exam: Boolean = false,
    val examStudentId: String? = null,
    val examStudentNumber: String? = null,
    val examExerciseId: String? = null,
    val weights: List<WeightEntryApi> = emptyList(),
    val consultations: List<ConsultationApi> = emptyList(),
    // Troupeau : types d'animaux (absent = individu)
    val herdTypes: List<TypeAnimalTroupeau>? = null
)

/** Pesée. */
@Serializable
data class WeightEntryApi(
    val uuid: String,
    @Serializable(with = LocalDateSerializer::class) val date: LocalDate,
    val valueKg: Double
)

/** Consultation et ses rations. Les champs à valeur par défaut manquent aux fichiers des versions antérieures. */
@Serializable
data class ConsultationApi(
    val uuid: String,
    @Serializable(with = LocalDateSerializer::class) val date: LocalDate? = null,
    val objective: String = "",
    val observation: String = "",
    val report: String = "",
    val weightKg: Double? = null,
    val idealWeightKg: Double? = null,
    val waterMl: Double? = null,
    val bodyFatPercent: Double? = null,
    val bcs: Int? = null,
    val mcs: Int? = null,
    val methodAnalysis: String = "",
    val k1Id: String? = null,
    val k1Value: Double? = null,
    val k2Id: String? = null,
    val k2Value: Double? = null,
    val k3Id: String? = null,
    val k3Value: Double? = null,
    val k4Id: String? = null,
    val k4Value: Double? = null,
    val k5Id: String? = null,
    val k5Value: Double? = null,
    val nLittle: Int? = null,
    val pAdult: Double? = null,
    val coefGes: Int? = null,
    val coefLact: Int? = null,
    val referenceGeneraleId: String? = null,
    val diseaseReferences: List<String> = emptyList(),
    val coefficientAjustement: Double = 1.0,
    val keywords: List<String> = emptyList(),
    // Ordonnance: état sauvegardé par consultation
    val prescriptionAnamnese: String = "",
    val prescriptionExamenClinique: String = "",
    val prescriptionFacteurNutritionnelClef: String = "",
    val prescriptionAdditionalText: String = "",
    val prescriptionSelectedConseilIds: List<String> = emptyList(),
    val prescriptionLocalHtmlSections: List<HtmlSection> = emptyList(),
    val prescriptionSelectedRationIds: List<String> = emptyList(),
    val supplementalVariables: List<SupplementalVariableApi> = emptyList(),
    val rations: List<RationApi> = emptyList(),
    // Consultation évolutive (absents des anciens exports → STANDARD)
    val consultationType: String = "STANDARD",
    val evolutiveProfile: String? = null,
    // Troupeau : paramètres de chaque type d'animaux
    val herdParameters: List<ParametresTypeTroupeau> = emptyList(),
    val weightForecastSelection: SelectionRationsPrevision? = null
)

/** Mot clé de consultation, cité par son UUID. */
@Serializable
data class ConsultationKeywordApi(
    val uuid: String,
    val label: String
)

/** Aliment ; [nutrients] : étiquette → valeur pour 100 g, [energyPerSpecies] : espèce → kcal/100 g. */
@Serializable
data class FoodApi(
    val uuid: String,
    val name: String? = null,
    val group: String? = null,
    val kind: String? = null,
    val brand: String? = null,
    val price: Double? = null,
    val categoryPrice: String? = null,
    val ingredients: String? = null,
    val gamme: String? = null,
    val presentation: String? = null,
    val presentationQuantity: Double? = null,
    val deprecated: Boolean? = null,
    val dataB: String? = null,
    val consistent: Boolean? = null,
    val lastUpdateDate: String? = null,
    val imageRef: String? = null,
    val rationId: String? = null,
    val species: List<String> = emptyList(),
    val indications: List<String> = emptyList(),
    val nutrients: Map<String, Double> = emptyMap(),
    val energyPerSpecies: Map<String, Double> = emptyMap(),
    val biblioRefIds: List<String> = emptyList()
)

/** Ration ; [items] cite les aliments par leur UUID. */
@Serializable
data class RationApi(
    val uuid: String,
    val consultationId: String,
    val name: String,
    val coef: Double,
    val isCurrent: Boolean,
    val number: Int,
    val specie: String?,
    val isRecipe: Boolean,
    val description: String,
    val items: List<RationItemApi>,
    // Étape de plan évolutif (absents des anciens exports)
    val isEvolutiveStep: Boolean = false,
    val weightKg: Double? = null,
    val supplementalVariables: List<SupplementalVariableApi> = emptyList(),
    val parentRationId: String? = null,
    val customName: String? = null
)

/** Aliment d'une ration (g par jour). */
@Serializable
data class RationItemApi(
    val uuid: String,
    val foodId: String,
    val quantity: Double,
    val proportion: Double,
    val weight: Double? = null,
    val category: Int? = null,
    val density: Double? = null
)

/** Valeur d'une variable d'équation, par le nom de VariableKind. */
@Serializable
data class SupplementalVariableApi(val variable: String, val value: Double)

/** Équation ; espèce et nutriment par leur code. */
@Serializable
data class EquationApi(
    val uuid: String,
    val name: String,
    val specie: String?,
    val kind: String,
    val nutrient: String?,
    val script: String,
    val variables: List<String>,
    val ratio: Boolean,
    /** Publication de l'équation ; null si aucune n'est citée. */
    val biblioRefId: String? = null
)

/** Référence bibliographique. */
@Serializable
data class BiblioRefApi(
    val uuid: String,
    val firstAuthor: String,
    val year: Int,
    val completeRef: String,
    val comments: String = "",
    val bibtex: String = "",
    val consistent: Int = 1
)

/** Seuil d'un référentiel, dans l'unité [uniteReqId] (UnitReqEnum). */
@Serializable
data class ReferenceNutrientApi(
    val nutrientLabel: String,
    val reflevel: String,
    val quantity: Double,
    val uniteReqId: Int,
    val biblioRefId: String? = null
)

/** Choix proposé pour l'un des coefficients K1 à K5. */
@Serializable
data class ReferenceCoefficientApi(
    val uuid: String,
    val groupType: String, // "k1", "k2", "k3", "k4", "k5"
    val description: String,
    val coef: Double,
    val groupUUID: Int
)

/** Référentiel ; ses équations sont citées par leur UUID. */
@Serializable
data class ReferenceEvApi(
    val uuid: String,
    val nom: String,
    val description: String = "",
    val maladie: Boolean = false,
    val nomMaladie: String = "",
    val nomEnergie: String = "",
    val consistent: Int = 1,
    val espece: String,
    val stadePhysio: String,
    val equationBW: String? = null,
    val equationBEE: String? = null,
    val equationDEcom: String? = null,
    val equationDEraw: String? = null,
    val equationME: String? = null,
    val equationsNut: List<String> = emptyList(),
    val nutrients: List<ReferenceNutrientApi> = emptyList(),
    val coefficients: List<ReferenceCoefficientApi> = emptyList()
)

/** Recette. */
@Serializable
data class RecipeApi(
    val uuid: String,
    val name: String,
    val number: Int = 0,
    val specie: String? = null,
    val description: String? = null,
    val aliments: List<RecipeIngredientApi> = emptyList()
)

/** Aliment d'une recette. */
@Serializable
data class RecipeIngredientApi(
    val uuid: String,
    val foodId: String,
    val quantity: Double,
    val targetRef: Int = 0
)

/** Conseil nutritionnel ; dates en millisecondes depuis 1970. */
@Serializable
data class ConseilApi(
    val id: String,
    val title: String,
    val content: RichTextContentApi,
    val category: String,
    val tags: List<String> = emptyList(),
    val priority: Int = 0,
    val isActive: Boolean = true,
    val targetSpecies: List<String> = emptyList(),
    val targetAgeGroups: List<String> = emptyList(),
    val usageCount: Int = 0,
    val lastUsed: Long? = null,
    val isTemplate: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long
)

/** Contenu d'un conseil, bloc par bloc. */
@Serializable
data class RichTextContentApi(
    val blocks: List<TextBlockApi> = emptyList()
)

/** Bloc de texte ; le nom complet de la classe est écrit dans le fichier : ne pas la changer de paquet. */
@Serializable
sealed class TextBlockApi {
    abstract val id: String

    @Serializable
    data class Paragraph(
        override val id: String,
        val text: String,
        val formatting: TextFormattingApi = TextFormattingApi()
    ) : TextBlockApi()

    @Serializable
    data class Heading(
        override val id: String,
        val level: Int, // 1-6 pour h1-h6
        val text: String
    ) : TextBlockApi()

    @Serializable
    data class ListBlock(
        override val id: String,
        val items: List<String>,
        val isOrdered: Boolean = false
    ) : TextBlockApi()

    @Serializable
    data class TableBlock(
        override val id: String,
        val headers: List<String>,
        val rows: List<List<String>>
    ) : TextBlockApi()

    @Serializable
    data class RawHtml(
        override val id: String,
        val html: String
    ) : TextBlockApi()
}

/** Mise en forme d'un paragraphe ; [alignment] : LEFT, CENTER, RIGHT ou JUSTIFY. */
@Serializable
data class TextFormattingApi(
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val isStrikethrough: Boolean = false,
    val fontSize: Int? = null,
    val color: String? = null,
    val alignment: String = "LEFT"
)
