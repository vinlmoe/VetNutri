package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

// Format des fichiers de VetNutri V2 et des premières versions de l'application (lus par Utils/ImportUtils).
// Les noms de champs et les valeurs par défaut sont ceux des fichiers existants : ils ne changent pas, même
// pour un champ que plus aucun écran ne lit.

/** Aliment d'un ancien fichier ; teneurs de [valMap] dans l'unité du nutriment, pour 100 g. */
@Serializable
data class AlimentEvJson(
    val UUID: String,
    val nom: String = "",
    val group: String,
    val foodKind: String,
    val ingredients: String = "",
    val prix: Double = 0.0,
    val categoriePrix: String = "i",
    val marque: String = "",
    val indication: List<String> = listOf(),
    val espece: Int,
    val Especes: List<String> = listOf(),
    val gamme: String = "",
    val dateMaj: String = "",
    val imageRef: String = "",
    val presentation: String = "",
    val quantInt: Double = 0.0,
    val cont: String = "NO",
    val deprecated: Boolean = false,
    val DataB: String = "6",
    val valMap: Map<String, NutrientQuantity> = mapOf(),
    val energieParEspece: Map<String, Double> = emptyMap()
)

/** Animal d'un ancien fichier ; ses consultations sont dans [consultations] ou, avant, dans [list]. */
@Serializable
data class AnimalEvJson(
    val UUID: String,
    val version: String = "22.1",
    val nom: String = "",
    val dead: Boolean = false,
    val id: String? = null,
    val sex: Int = 0,
    val espece: String = "1",
    val nomProprio: String = "",
    @Serializable(with = LocalDateSerializer::class)
    val dateNaiss: LocalDate = LocalDate(2023, 1, 1),
    val race: String = "",
    val resume: String = "",
    val jsonbinId: String? = null, // ID du bin jsonbin.io pour le partage en ligne
    val exam: Boolean = false, // Fiche créée en mode examen
    val examStudentId: String? = null,
    val examStudentNumber: String? = null,
    val examExerciseId: String? = null,
    val listWeight: List<WeightDateJson> = listOf(),
    val list: ListConsultEvJson? = null,
    val consultations: List<ConsultationEvJson>? = null,
    // Troupeau : types d'animaux (absent = individu)
    val herdTypes: List<TypeAnimalTroupeau>? = null
)

/** Consultation d'un ancien fichier ; poids en kg, [TauxMG] en %, rations rangées par UUID. */
@Serializable
data class ConsultationEvJson(
    val UUID: String,
    val date: LocalDate,
    val pdate: LocalDate = LocalDate(2023, 1, 1),
    val objet: String? = null,
    val observation: String? = null,
    val CRendu: String = "",
    val Poids: Double = 0.0,
    val PoidsIdeal: Double = 0.0,
    val PoidsIdealex: Boolean = false,
    val Boisson: Double = 0.0,
    val TauxMG: Double = 20.0,
    val suivi: Boolean = false,
    val bcs: String = "",
    val MCS: Int = 3,
    val k1value: Double = 1.0,
    val k2value: Double = 1.0,
    val k3value: Double = 1.0,
    val k4value: Double = 1.0,
    val k5value: Double = 1.0,
    val rationList: Map<String, RationJson> = mapOf(),
    val diseaseRef: List<String> = listOf(),
    val svp: List<SupplementalvariablePJson> = listOf(),
    val RefString: String? = null,
    val k1d: String? = null,
    val k2d: String? = null,
    val k3d: String? = null,
    val k4d: String? = null,
    val k5d: String? = null,
    val k6d: Int = 0,
    val previousBE: Double = 0.0,
    val previousRation: RationJson? = null,
    val ky: Double = 0.0,
    val newBE: Double = 0.0,
    val newRation: List<RationJson> = listOf(),
    val keywords: List<String> = listOf(),
    // Ordonnance enregistrée avec la consultation
    val prescriptionAnamnese: String = "",
    val prescriptionExamenClinique: String = "",
    val prescriptionFacteurNutritionnelClef: String = "",
    val prescriptionAdditionalText: String = "",
    val prescriptionSelectedConseilIds: List<String> = listOf(),
    val prescriptionLocalHtmlSections: List<HtmlSection> = listOf(),
    val prescriptionSelectedRationIds: List<String> = listOf(),
    // Troupeau : paramètres de chaque type d'animaux
    val herdParameters: List<ParametresTypeTroupeau> = listOf()
)

/** Ligne de ration d'un ancien fichier, avec une copie de son aliment ; [quantite] en g. */
@Serializable
data class AlimentRationJson(
    val UUID: String,
    val UUIDunif: String,
    val quantite: Double,
    val prop: Double,
    val alime: AlimentEvJson,
    val weight: Double = 1.0,
    val categ: Int = 0,
    val density: Double = 0.0
)

/** Pesée d'un ancien fichier, en kg. */
@Serializable
data class WeightDateJson(val UUID: String, val date: LocalDate, val value: Double)

/** Enveloppe des consultations des plus anciens fichiers. */
@Serializable
data class ListConsultEvJson(val consultations: List<ConsultationEvJson>)

/** Ration d'un ancien fichier. */
@Serializable
data class RationJson(
    val UUID: String,
    val Nom: String = "",
    val alimentList: List<AlimentRationJson> = listOf(),
    val actual: Boolean = false
)

/** Variable d'équation propre à une consultation ; [variable] est un nom de VariableKind. */
@Serializable
data class SupplementalvariablePJson(val variable: String, val value: Double)

/** Teneur d'un aliment en un nutriment ; [nut] est son étiquette (ancien format) ou son unité (domaine). */
@Serializable
data class NutrientQuantity(val value: Double, val nut: String) {
    /** L'unité, quand la teneur vient du domaine. */
    val unit: String
        get() = nut
}
