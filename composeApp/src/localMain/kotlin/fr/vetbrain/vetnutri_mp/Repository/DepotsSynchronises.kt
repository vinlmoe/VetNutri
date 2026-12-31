package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.DataBase.JournalReceptions
import fr.vetbrain.vetnutri_mp.DataBase.RoomSyncLocalStore
import fr.vetbrain.vetnutri_mp.Sync.CleLigne
import fr.vetbrain.vetnutri_mp.Sync.TablesSynchronisees

// Fiches des patients dans les applications installées : une fiche retient le moment où elle a été lue
// (`ouverture`). Si la synchronisation l'a changée avant son enregistrement, les deux versions sont
// fusionnées par `RoomSyncLocalStore.enregistrerFiche`. Sans synchronisation, rien ne change.

private val TABLES_ANIMAL = setOf("ANIMALS", "WEIGHT")

/** Animaux : l'identité et les pesées s'enregistrent ensemble, les consultations de leur côté. */
class AnimalRepositorySynchronise(
        private val interne: AnimalRepository,
        private val store: RoomSyncLocalStore,
        private val receptions: JournalReceptions
) : AnimalRepository by interne {

    private fun AnimalEv.lue(moment: Long): AnimalEv = also { a ->
        a.ouverture = moment
        a.consultations.forEach { it.ouverture = moment }
    }

    override suspend fun getAllAnimals(): List<AnimalEv> {
        val moment = receptions.jeton()
        return interne.getAllAnimals().onEach { it.lue(moment) }
    }

    override suspend fun getAnimalById(id: String): AnimalEv? {
        val moment = receptions.jeton()
        return interne.getAnimalById(id)?.lue(moment)
    }

    override suspend fun updateAnimal(animal: AnimalEv) {
        enregistrerAnimal(animal)
    }

    override suspend fun enregistrerAnimal(animal: AnimalEv): Boolean {
        val moment = animal.ouverture ?: return interne.enregistrerAnimal(animal)
        return store.enregistrerFiche(CleLigne.animal(animal.uuid), TABLES_ANIMAL, moment) {
            interne.updateAnimal(animal)
        }
    }

    override suspend fun modifieAilleurs(animal: AnimalEv): Boolean {
        val moment = animal.ouverture ?: return false
        return store.ficheModifieeDepuis(CleLigne.animal(animal.uuid), TablesSynchronisees.fichesPatients, moment)
    }

    override suspend fun deleteAnimal(animal: AnimalEv) {
        val moment = animal.ouverture ?: return interne.deleteAnimal(animal)
        store.enregistrerFiche(CleLigne.animal(animal.uuid), TablesSynchronisees.fichesPatients, moment) {
            interne.deleteAnimal(animal)
        }
    }
}

/** Consultations, avec leurs rations et leurs variables. */
class ConsultationRepositorySynchronise(
        private val interne: ConsultationRepository,
        private val store: RoomSyncLocalStore,
        private val receptions: JournalReceptions
) : ConsultationRepository by interne {

    override suspend fun getConsultationsForAnimal(animalId: String): List<ConsultationEv> {
        val moment = receptions.jeton()
        return interne.getConsultationsForAnimal(animalId).onEach { it.ouverture = moment }
    }

    override suspend fun getConsultationById(id: String): ConsultationEv? {
        val moment = receptions.jeton()
        return interne.getConsultationById(id)?.also { it.ouverture = moment }
    }

    override suspend fun saveConsultation(consultation: ConsultationEv) {
        enregistrerConsultation(consultation)
    }

    override suspend fun enregistrerConsultation(consultation: ConsultationEv): Boolean {
        val moment = consultation.ouverture ?: return interne.enregistrerConsultation(consultation)
        return store.enregistrerFiche(
                CleLigne.consultation(consultation.uuid), TablesSynchronisees.consultations, moment,
                parent = CleLigne.animal(consultation.idAnim)
        ) { interne.saveConsultation(consultation) }
    }

    override suspend fun deleteConsultation(consultation: ConsultationEv) {
        val moment = consultation.ouverture ?: return interne.deleteConsultation(consultation)
        store.enregistrerFiche(CleLigne.consultation(consultation.uuid), TablesSynchronisees.consultations, moment) {
            interne.deleteConsultation(consultation)
        }
    }
}
