package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.AnimalEvJson
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEvJson
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.RationJson
import fr.vetbrain.vetnutri_mp.Data.SupplementalvariableP
import fr.vetbrain.vetnutri_mp.Data.WeightDate
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind

/** Fiche et pesées d'un animal de l'ancien format JSON, sans ses consultations. */
internal fun AnimalEvJson.versAnimal(specieId: String): AnimalEv = AnimalEv(
    uuid = UUID,
    nom = nom,
    dead = dead,
    id = id,
    sexId = sex,
    specieId = specieId,
    ownerName = nomProprio,
    birthdate = dateNaiss,
    race = race,
    summary = resume,
    jsonbinId = jsonbinId,
    exam = exam,
    examStudentId = examStudentId,
    examStudentNumber = examStudentNumber,
    examExerciseId = examExerciseId,
    weightHistory = listWeight.mapTo(mutableListOf()) { WeightDate(it.UUID, UUID, it.date, it.value) },
    typesTroupeau = herdTypes?.toMutableList()
)

/** Consultations du fichier : à la racine de l'animal ou, dans les plus anciens, sous `list`. */
internal fun AnimalEvJson.consultationsDuFichier(): List<ConsultationEvJson> =
    consultations ?: list?.consultations.orEmpty()

/** Consultation avec ses rations et ses variables ; une variable au nom inconnu reste sans variable. */
internal fun ConsultationEvJson.versConsultation(idAnimal: String): ConsultationEv = ConsultationEv(
    uuid = UUID,
    idAnim = idAnimal,
    date = date,
    objectConsult = objet ?: "",
    observation = observation ?: "",
    cRendu = CRendu,
    weight = Poids,
    idealWeight = PoidsIdeal,
    water = Boisson,
    bodyFat = TauxMG,
    BCS = bcs.toIntOrNull(),
    MCS = MCS,
    k1Value = k1value,
    k2Value = k2value,
    k3Value = k3value,
    k4Value = k4value,
    k5Value = k5value,
    suppVarp = svp.mapTo(mutableListOf()) { v ->
        SupplementalvariableP(VariableKind.entries.find { it.name == v.variable }, v.value)
    },
    rations = rationList.values.mapTo(mutableListOf()) { it.versRation(UUID) },
    keywordIds = keywords.toMutableList(),
    prescriptionAnamnese = prescriptionAnamnese,
    prescriptionExamenClinique = prescriptionExamenClinique,
    prescriptionFacteurNutritionnelClef = prescriptionFacteurNutritionnelClef,
    prescriptionAdditionalText = prescriptionAdditionalText,
    prescriptionSelectedConseilIds = prescriptionSelectedConseilIds.toMutableList(),
    prescriptionLocalHtmlSections = prescriptionLocalHtmlSections.toMutableList(),
    prescriptionSelectedRationIds = prescriptionSelectedRationIds.toMutableList(),
    parametresTroupeau = herdParameters.toMutableList()
)

private fun RationJson.versRation(idConsultation: String): Ration = Ration(
    uuid = UUID,
    idConsult = idConsultation,
    name = Nom,
    actual = actual,
    alimentMutableList = alimentList.mapTo(mutableListOf()) {
        AlimentRation(uuid = it.UUID, quantite = it.quantite, refAlimUnif = it.UUIDunif, refRation = UUID)
    }
)
