package fr.vetbrain.vetnutri_mp.DataBase

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * Aliment du catalogue ; ses nutriments sont dans [NutrientValueEntity]. Prix par conditionnement, dates en
 * ISO 8601 ; [consistent] et [deprecated] valent 0 ou 1.
 */
@Serializable
@Entity(
        tableName = "FOOD",
        foreignKeys =
                [
                        ForeignKey(
                                entity = RationEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["RefRation"],
                                onDelete = ForeignKey.SET_NULL
                        )],
        indices =
                [
                        Index("RefRation"),
                        Index(value = ["uuid"], unique = true),
                        Index("groupAlim"),
                        Index("typeAlim"),
                        Index("brand"),
                        Index("name"),
                        Index("especesJson"),
                        Index("deprecated")
                ]
)
data class FoodEntity(
        @PrimaryKey val uuid: String,
        val groupAlim: Int,
        val typeAlim: Int,
        val ingredients: String,
        val price: Double,
        val categPrice: String,
        val brand: String,
        val gamme: String,
        val cont: String,
        val unitPres: Int,
        val quantityPres: Double,
        val version: Int,
        val date: String,
        val nameDef: String,
        val consistent: Int,
        val deprecated: Int,
        val DataB: String,
        val RefRation: String? = null,
        val RefAlimUnif: String? = null,
        val especesJson: String? = null,
        val indicationsJson: String? = null,
        val name: String? = null,
        val quantite: Double = 0.0,
        val lastUpdateDate: String? = null,
        val imageRef: String? = null
)

/** Animal ou troupeau, avec son rattachement à un examen s'il vient d'une copie d'étudiant. */
@Serializable
@Entity(tableName = "ANIMALS")
data class AnimalEntity(
        @PrimaryKey val uuid: String,
        val nom: String?,
        val dead: Boolean = false,
        val id: String?,
        val sexId: Int = 0,
        val specieId: String?,
        val ownerName: String?,
        val birthdate: String?,
        val race: String?,
        val summary: String?,
        val jsonbinId: String? = null, // document jsonbin.io du partage en ligne
        val exam: Boolean = false, // copie d'examen
        val examStudentId: String? = null,
        val examStudentNumber: String? = null,
        val examExerciseId: String? = null,
        // Troupeau (v41) : types d'animaux en JSON ; null = individu
        val herdTypesJson: String? = null
)

/** Barème d'un exercice d'examen, en JSON. */
@Serializable
@Entity(tableName = "EXAM_GRADING_RULES", primaryKeys = ["examId", "exerciseId"])
data class ExamGradingRuleEntity(
        val examId: String,
        val exerciseId: String,
        val rulesJson: String,
        val updatedAtEpochMs: Long
)

/** Note d'une copie : calculée ([autoScore]), corrigée à la main ([manualScore]) et retenue ([finalScore]). */
@Serializable
@Entity(tableName = "EXAM_GRADES", primaryKeys = ["examId", "exerciseId", "studentId"])
data class ExamGradeEntity(
        val examId: String,
        val exerciseId: String,
        val studentId: String,
        val animalId: String? = null,
        val animalName: String = "",
        val consultationId: String? = null,
        val autoScore: Double = 0.0,
        val manualScore: Double? = null,
        val finalScore: Double = 0.0,
        val detailsJson: String = "",
        val updatedAtEpochMs: Long
)

/**
 * Consultation d'un animal. Poids en kg ; k1 à k5 : coefficients retenus du référentiel ; les champs « …Json » et
 * « prescription… » gardent l'état de l'écran et de l'ordonnance.
 */
@Serializable
@Entity(
        tableName = "CONSULTATIONS",
        foreignKeys =
                [
                        ForeignKey(
                                entity = AnimalEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["idAnim"],
                                onDelete = ForeignKey.CASCADE
                        )],
        indices = [Index("idAnim")]
)
data class ConsultationEntity(
        @PrimaryKey val uuid: String,
        val idAnim: String,
        val date: String?,
        val objectConsult: String?,
        val observation: String?,
        val cRendu: String?,
        val weight: Double = 0.0,
        val idealWeight: Double = 0.0,
        val water: Double = 0.0,
        val bodyFat: Double = 0.0,
        val methodAnalysis: String?,
        val BCS: Int = 0,
        val k1Id: String?,
        val k1Value: Double = 0.0,
        val k2Id: String?,
        val k2Value: Double = 0.0,
        val k3Id: String?,
        val k3Value: Double = 0.0,
        val k4Id: String?,
        val k4Value: Double = 0.0,
        val k5Id: String?,
        val k5Value: Double = 0.0,
        val nLittle: Int = 0,
        val pAdult: Double = 0.0,
        val coefGes: Int = 0,
        val coefLact: Int = 0,
        val MCS: Int = 0,
        val referenceGeneraleId: String? = null,
        val referencesMaladiesJson: String? = null,
        val keywordsJson: String? = null,
        val coefficientAjustement: Double = 1.0,
        // Ordonnance: état sauvegardé par consultation
        val prescriptionAnamnese: String? = null,
        val prescriptionExamenClinique: String? = null,
        val prescriptionFacteurNutritionnelClef: String? = null,
        val prescriptionAdditionalText: String? = null,
        val prescriptionSelectedConseilIdsJson: String? = null,
        val prescriptionLocalHtmlSectionsJson: String? = null,
        val prescriptionSelectedRationIdsJson: String? = null,
        // Consultation évolutive (v37) : nom de TypeConsultation / ProfilEvolutif
        val typeConsultation: String = "STANDARD",
        val profilEvolutif: String? = null,
        // Troupeau (v41) : paramètres de chaque type d'animaux (effectif, poids, référentiel, K)
        val herdParamsJson: String? = null,
        // Prévision du poids (v43) : rations retenues pour le modèle chien-v2 (null = choix par défaut)
        val weightForecastJson: String? = null
)

/** Mot-clé proposé dans les consultations. */
@Serializable
@Entity(
        tableName = "CONSULTATION_KEYWORDS",
        indices = [Index(value = ["label"], unique = true)]
)
data class ConsultationKeywordEntity(
        @PrimaryKey val uuid: String,
        val label: String
)

/** Mots-clés d'une consultation (identifiants séparés par des virgules), pour les fusionner. */
data class ConsultationKeywordLink(val uuid: String, val keywordsJson: String)

/** Ce que la liste des animaux lit d'une consultation (animal, date, mots-clés), sans ses rations. */
data class ConsultationSummaryRow(val uuid: String, val idAnim: String, val date: String?, val keywordsJson: String?)

/** Pesée d'un animal, en kg. */
@Serializable
@Entity(
        tableName = "WEIGHT",
        foreignKeys =
                [
                        ForeignKey(
                                entity = AnimalEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["refAnimal"],
                                onDelete = ForeignKey.CASCADE
                        )],
        indices = [Index("refAnimal")]
)
data class WeightEntity(
        @PrimaryKey val uuid: String,
        val refAnimal: String,
        val date: String,
        val value: Double
)

/** Ration d'une consultation, ou étape de son plan évolutif. */
@Serializable
@Entity(
        tableName = "RATIONS",
        foreignKeys =
                [
                        ForeignKey(
                                entity = ConsultationEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["idConsult"],
                                onDelete = ForeignKey.CASCADE
                        )],
        indices = [Index("idConsult")]
)
data class RationEntity(
        @PrimaryKey val uuid: String,
        var idConsult: String,
        val name: String?,
        val coef: Double = 0.0,
        val actual: Boolean = false,
        val number: Int = 0,
        val espece: String?,
        val recette: Boolean = false,
        val description: String?,
        // Étape de plan évolutif (v37) ; poids null = poids réel de la consultation
        val etapeEvolutive: Boolean = false,
        val poids: Double? = null,
        // Plan évolutif (v38) : ration parente de l'étape
        val refRationParente: String? = null,
        // Plan évolutif (v39) : nom libre de l'étape
        val nomLibre: String? = null
)

/** Aliment d'une ration ; [quantity] en grammes. */
@Serializable
@Entity(
        tableName = "ALIMENTS",
        foreignKeys =
                [
                        ForeignKey(
                                entity = RationEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["refRation"],
                                onDelete = ForeignKey.CASCADE
                        ),
                        ForeignKey(
                                entity = FoodEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["refAlimUnif"],
                                onDelete = ForeignKey.SET_NULL
                        )],
        indices =
                [
                        Index("refRation"),
                        Index("refAlimUnif"),
                        Index(value = ["refAlimUnif", "refRation"], unique = true)]
)
data class AlimentRationEntity(
        @PrimaryKey val uuid: String,
        val refAlimUnif: String = "",
        val refRation: String,
        val quantity: Double = 0.0,
        val refTarget: Int = 0
)

/** Recette : liste d'aliments réutilisable, hors consultation. */
@Serializable
@Entity(tableName = "RECETTES")
data class RecetteEntity(
        @PrimaryKey val uuid: String,
        val name: String?,
        val number: Int = 0,
        val espece: String?,
        val description: String?
)

/** Aliment d'une recette ; [quantity] en grammes. */
@Serializable
@Entity(
        tableName = "ALIMENTS_RECETTES",
        foreignKeys =
                [
                        ForeignKey(
                                entity = RecetteEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["refRecipe"],
                                onDelete = ForeignKey.CASCADE
                        ),
                        ForeignKey(
                                entity = FoodEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["refAlimUnif"],
                                onDelete = ForeignKey.SET_NULL
                        )],
        indices =
                [
                        Index("refRecipe"),
                        Index("refAlimUnif"),
                        Index(value = ["refAlimUnif", "refRecipe"], unique = true)]
)
data class AlimentRecetteEntity(
        @PrimaryKey val uuid: String,
        val refAlimUnif: String = "",
        val refRecipe: String,
        val quantity: Double = 0.0,
        val refTarget: Int = 0
)

/** Espèce d'un aliment, lue quand [FoodEntity.especesJson] est absent (anciennes bases). */
@Serializable
@Entity(
        tableName = "ESPECES_ALIMENTS",
        foreignKeys =
                [
                        ForeignKey(
                                entity = FoodEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["refAliment"],
                                onDelete = ForeignKey.CASCADE
                        )],
        indices = [Index("refAliment")]
)
data class EspeceAlimentEntity(
        @PrimaryKey(autoGenerate = true) val id: Int = 0,
        val refAliment: String,
        val espece: String
)

/** Indication d'un aliment (anciennes bases ; voir [FoodEntity.indicationsJson]). */
@Serializable
@Entity(
        tableName = "INDICATIONS_ALIMENTS",
        foreignKeys =
                [
                        ForeignKey(
                                entity = FoodEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["refAliment"],
                                onDelete = ForeignKey.CASCADE
                        )],
        indices = [Index("refAliment")],
        primaryKeys = ["refAliment", "indication"]
)
data class IndicationAlimentEntity(val refAliment: String, val indication: Int)

/** Variable d'énergie d'une consultation ; [variableKind] : numéro dans VariableKind. */
@Serializable
@Entity(
        tableName = "SUPPLEMENTAL_VARIABLES",
        foreignKeys =
                [
                        ForeignKey(
                                entity = ConsultationEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["idConsult"],
                                onDelete = ForeignKey.CASCADE
                        )],
        indices = [Index("idConsult")],
        primaryKeys = ["idConsult", "variableKind"]
)
data class SupplementalVariableEntity(
        val idConsult: String,
        val variableKind: Int,
        val value: Double = 0.0
)

/** Variables d'énergie propres à une étape de plan évolutif (prioritaires sur la consultation). */
@Serializable
@Entity(
        tableName = "RATION_SUPPLEMENTAL_VARIABLES",
        foreignKeys =
                [
                        ForeignKey(
                                entity = RationEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["idRation"],
                                onDelete = ForeignKey.CASCADE
                        )],
        indices = [Index("idRation")],
        primaryKeys = ["idRation", "variableKind"]
)
data class RationSupplementalVariableEntity(
        val idRation: String,
        val variableKind: Int,
        val value: Double = 0.0
)

/** Teneur d'un aliment en un nutriment, pour 100 g, dans l'unité du nutriment ; pas de ligne si elle est inconnue. */
@Serializable
@Entity(
        tableName = "NUTRIENT_VALUES",
        foreignKeys =
                [
                        ForeignKey(
                                entity = FoodEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["refAliment"],
                                onDelete = ForeignKey.CASCADE
                        )],
        indices = [Index("refAliment")],
        primaryKeys = ["refAliment", "nutrientLabel"]
)
data class NutrientValueEntity(
        val refAliment: String,
        val nutrientLabel: String,
        val value: Double
)

/** Énergie d'un aliment pour une espèce, en kcal/100 g. */
@Serializable
@Entity(
        tableName = "ENERGY_PER_SPECIES",
        foreignKeys =
                [
                        ForeignKey(
                                entity = FoodEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["refAliment"],
                                onDelete = ForeignKey.CASCADE
                        )],
        indices = [Index("refAliment")],
        primaryKeys = ["refAliment", "espece"]
)
data class EnergyPerSpeciesEntity(
        val refAliment: String,
        val espece: String,
        val value: Double
)

/** Nutriment personnel, créé par l'utilisateur ou à la lecture d'un fichier. */
@Serializable
@Entity(tableName = "CUSTOM_NUTRIENTS")
data class CustomNutrientEntity(
        @PrimaryKey val label: String,
        val displayName: String,
        val unite: String,
        val ueCode: String,
        val categoryCode: String
)

/** Référence bibliographique. */
@Serializable
@Entity(tableName = "BIBLIO_REFS")
data class BiblioRefEntity(
        @PrimaryKey val uuid: String,
        val firstAuthor: String,
        val year: Int,
        val completeRef: String,
        val comments: String,
        val bibtex: String,
        val consistent: Int
)

/** Publication citée par un aliment. */
@Serializable
@Entity(
        tableName = "ALIMENT_BIBLIO_REFS",
        foreignKeys =
                [
                        ForeignKey(
                                entity = FoodEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["alimentUuid"],
                                onDelete = ForeignKey.CASCADE
                        ),
                        ForeignKey(
                                entity = BiblioRefEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["biblioRefUuid"],
                                onDelete = ForeignKey.CASCADE
                        )
                ],
        primaryKeys = ["alimentUuid", "biblioRefUuid"],
        indices = [Index("alimentUuid"), Index("biblioRefUuid")]
)
data class AlimentBiblioRefEntity(
        val alimentUuid: String,
        val biblioRefUuid: String
)

/** Équation de besoin ou de densité énergétique ; [bibRef] : sa publication. */
@Serializable
@Entity(
        tableName = "EQUATIONS",
        foreignKeys =
                [
                        ForeignKey(
                                entity = BiblioRefEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["bibRef"],
                                onDelete = ForeignKey.SET_NULL
                        )],
        indices = [Index("bibRef"), Index(value = ["uuid"], unique = true)]
)
data class EquationEntity(
        @PrimaryKey val uuid: String,
        val name: String,
        val description: String,
        val equationScript: String,
        val specie: String?,
        val kind: String,
        val consistent: Boolean,
        val bibRef: String?,
        val variables: String, // JSON
        val nutrient: String?, // libellé du nutriment calculé
        val ratio: Boolean
)

/** Référentiel nutritionnel d'une espèce ; [nomk1] à [nomk5] nomment ses groupes de coefficients. */
@Serializable
@Entity(tableName = "REFERENCE_EV", indices = [Index(value = ["uuid"], unique = true)])
data class ReferenceEvEntity(
        @PrimaryKey val uuid: String,
        val nom: String,
        val description: String,
        val maladie: Boolean,
        val nomMaladie: String,
        val nomEnergie: String,
        val consistent: Int,
        val espece: String,
        val stadePhysio: String,
        val nomk1: String,
        val nomk2: String,
        val nomk3: String,
        val nomk4: String,
        val nomk5: String
)

/** Équation d'un référentiel, une par usage ([equationType]). */
@Serializable
@Entity(
        tableName = "REFERENCE_EV_EQUATIONS",
        foreignKeys =
                [
                        ForeignKey(
                                entity = ReferenceEvEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["referenceEvId"],
                                onDelete = ForeignKey.CASCADE
                        ),
                        ForeignKey(
                                entity = EquationEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["equationId"],
                                onDelete = ForeignKey.CASCADE
                        )],
        indices = [Index("referenceEvId"), Index("equationId")],
        primaryKeys = ["referenceEvId", "equationType"]
)
data class ReferenceEvEquationEntity(
        val referenceEvId: String,
        val equationId: String,
        val equationType: String // "BW", "BEE", "DEcom", "DEraw", "ME"
)

/** Coefficient proposé par un référentiel pour l'un des groupes k1 à k5. */
@Serializable
@Entity(
        tableName = "REFERENCE_EV_COEFFICIENTS",
        foreignKeys =
                [
                        ForeignKey(
                                entity = ReferenceEvEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["referenceEvId"],
                                onDelete = ForeignKey.CASCADE
                        )],
        indices = [Index("referenceEvId")]
)
data class ReferenceEvCoefficientEntity(
        @PrimaryKey val uuid: String,
        val referenceEvId: String,
        val groupType: String, // "k1", "k2", "k3", "k4", "k5"
        val description: String,
        val coef: Double,
        val groupUUID: Int
)

/** Apport recommandé d'un nutriment dans un référentiel, avec sa publication. */
@Serializable
@Entity(
        tableName = "REFERENCE_EV_NUTRIENTS",
        foreignKeys =
                [
                        ForeignKey(
                                entity = ReferenceEvEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["referenceEvId"],
                                onDelete = ForeignKey.CASCADE
                        ),
                        ForeignKey(
                                entity = BiblioRefEntity::class,
                                parentColumns = ["uuid"],
                                childColumns = ["biblioRefId"],
                                onDelete = ForeignKey.SET_NULL
                        )],
        indices = [Index("referenceEvId"), Index("biblioRefId")]
)
data class ReferenceEvNutrientEntity(
        @PrimaryKey val uuid: String,
        val referenceEvId: String,
        val nutrientCode: String,
        val reflevel: String, // "MIN", "MAX", "OPTIMIN", "OPTIMAX"
        val quantite: Double,
        val uniteId: Int,
        val uniteReqId: Int,
        val biblioRefId: String?
)

/** Conseil réutilisable dans les ordonnances ; dates en millisecondes. */
@Serializable
@Entity(
        tableName = "HTML_SECTIONS",
        indices = [Index("category"), Index("isTemplate"), Index("title")]
)
data class HtmlSectionEntity(
        @PrimaryKey val id: String,
        val title: String,
        val contentJson: String, // RichTextContent
        val category: String, // SectionCategory.name
        val tagsJson: String, // liste JSON
        val createdAt: Long,
        val updatedAt: Long,
        val isTemplate: Boolean,
        val priority: Int,
        val isActive: Boolean,
        val targetSpeciesJson: String, // liste JSON
        val targetAgeGroupsJson: String, // liste JSON
        val usageCount: Int,
        val lastUsed: Long? = null
)

/** Recueil de conseils. Table gardée pour le schéma : l'application ne la lit ni ne l'écrit. */
@Serializable
@Entity(tableName = "HTML_SECTION_LIBRARIES")
data class HtmlSectionLibraryEntity(
        @PrimaryKey val id: String,
        val name: String,
        val description: String,
        val sectionIdsJson: String, // liste JSON
        val createdAt: Long,
        val updatedAt: Long
)

/**
 * Journal des calculs de prévision du poids (modèle chien-v2) : entrées et résultats de chaque
 * calcul, pour recaler le modèle et valider l'estimation du besoin. Reste dans la base locale.
 */
@Serializable
@Entity(tableName = "WEIGHT_FORECAST_LOGS")
data class WeightForecastLogEntity(
        @PrimaryKey val uuid: String,
        val animalUuid: String,
        val createdAt: Long,
        val modelVersion: String,
        /** État du module au moment du calcul (SILENCIEUX ou ACTIF). */
        val moduleState: String,
        val inputsJson: String,
        val resultsJson: String
)

/**
 * Configuration nommée d'une exploration multiration (référentiels, grilles poids × K, listes
 * d'ingrédients, cibles, options), sérialisée en JSON. Les résultats ne sont pas stockés : ils se
 * recalculent à partir de la configuration.
 */
@Serializable
@Entity(tableName = "MULTI_RATION_EXPLORATIONS")
data class MultiRationExplorationEntity(
        @PrimaryKey val uuid: String,
        val nom: String,
        val espece: String,
        val configurationJson: String,
        val updatedAt: Long
)
