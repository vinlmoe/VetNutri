package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Data.PoidsChien.SelectionRationsPrevision
import fr.vetbrain.vetnutri_mp.Enumer.ProfilEvolutif
import fr.vetbrain.vetnutri_mp.Enumer.TypeConsultation
import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import kotlinx.datetime.LocalDate

/**
 * Consultation d'un animal : examen clinique, rations et référentiels. Poids en kg, [bodyFat] en %.
 * Un plan d'étapes peut être rangé sous une ration, chaque étape ayant son propre poids ; [weight] reste le
 * seul poids réel de l'animal.
 */
data class ConsultationEv(
    var uuid: String = genUUID(),
    var idAnim: String = "",
    var date: LocalDate? = null,
    var objectConsult: String = "",
    var observation: String = "",
    var cRendu: String = "",
    var weight: Double? = null,
    var idealWeight: Double? = null,
    var water: Double? = null,
    var bodyFat: Double? = null,
    var methodAnalysis: String = "",
    var BCS: Int? = null,
    var k1Id: String? = null,
    var k1Value: Double? = null,
    var k2Id: String? = null,
    var k2Value: Double? = null,
    var k3Id: String? = null,
    var k3Value: Double? = null,
    var k4Id: String? = null,
    var k4Value: Double? = null,
    var k5Id: String? = null,
    var k5Value: Double? = null,
    var nLittle: Int? = null,
    var pAdult: Double? = null,
    var coefGes: Int? = null,
    var coefLact: Int? = null,
    var MCS: Int? = null,
    var suppVarp: MutableList<SupplementalvariableP> = mutableListOf(),
    var rations: MutableList<Ration> = mutableListOf(),
    var referenceGeneraleId: String? = null,
    var referencesMaladies: MutableList<String> = mutableListOf(),
    var keywordIds: MutableList<String> = mutableListOf(),
    var coefficientAjustement: Double = 1.0,
    // Ordonnance enregistrée avec la consultation
    var prescriptionAnamnese: String = "",
    var prescriptionExamenClinique: String = "",
    var prescriptionFacteurNutritionnelClef: String = "",
    var prescriptionAdditionalText: String = "",
    var prescriptionSelectedConseilIds: MutableList<String> = mutableListOf(),
    var prescriptionLocalHtmlSections: MutableList<HtmlSection> = mutableListOf(),
    var prescriptionSelectedRationIds: MutableList<String> = mutableListOf(),
    // Champs historiques, conservés pour relire les sauvegardes antérieures. Les plans de
    // rations ne dépendent plus d'un type de consultation.
    var typeConsultation: TypeConsultation = TypeConsultation.STANDARD,
    var profilEvolutif: ProfilEvolutif? = null,
    // Troupeau : effectif, poids, référentiel et K de chaque type d'animaux (vide = individu,
    // ou valeurs par défaut du troupeau)
    var parametresTroupeau: MutableList<ParametresTypeTroupeau> = mutableListOf(),
    // Prévision du poids (chien-v2) : rations retenues comme données (passé) et proposées
    // (futur), début du suivi ; null = choix par défaut
    var selectionPrevisionPoids: SelectionRationsPrevision? = null,
    // Version web : version de la ligne CONSULTATIONS sur le serveur quand elle a été lue (base
    // du contrôle de version à l'enregistrement) ; null dans les applications installées.
    var versionEnLigne: Long? = null,
    // Version web : versions des lignes rattachées (rations, lignes de ration, variables) lues à l'ouverture
    // (table → clé → version) ; une ligne absente (ajoutée ailleurs depuis) n'est jamais
    // supprimée par l'enregistrement. Null dans les applications installées.
    var versionsLignesEnLigne: Map<String, Map<String, Long?>>? = null,
    // Applications installées : moment de la lecture dans le journal des réceptions
    // (voir `AnimalEv.ouverture`). Null dans la version web et pour une nouvelle consultation.
    var ouverture: Long? = null
) {

    /** Étapes des plans évolutifs (rations rangées sous une ration parente). */
    val etapesEvolutives: List<Ration>
        get() = rations.filter { it.refRationParente != null }

    /** Poids des calculs (kg) : le poids idéal s'il est saisi, sinon le poids mesuré. */
    val effectiveWeight: Double?
        get() = idealWeight ?: weight
}

/**
 * Seul dans [ConsultationEv.prescriptionSelectedRationIds] : toutes les rations ont été décochées ; une liste
 * vide dit qu'aucun choix n'est fait.
 */
const val AUCUNE_RATION_COCHEE = "-"

/** Rations de l'ordonnance : celles qui y sont cochées ; tant qu'aucun choix n'est fait, les rations proposées. */
fun ConsultationEv.rationsDeLOrdonnance(): Set<String> =
    prescriptionSelectedRationIds.toSet().ifEmpty { rationsProposees() } - AUCUNE_RATION_COCHEE

/** Rations du traitement : la ration actuelle, situation de départ, n'en est pas. */
fun ConsultationEv.rationsProposees(): Set<String> = rations.filter { !it.actual }.map { it.uuid }.toSet()
