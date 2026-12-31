package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.AnimalEvJson

/** Bilan d'un import d'animaux ; [totalCount] : animaux en base après l'import. */
data class AnimalImportResult(
    val importedCount: Int,
    val updatedCount: Int,
    val errorCount: Int,
    val totalCount: Int,
    val foodsImportedCount: Int
)

/** Animaux et leurs pesées ; les rations de leurs consultations viennent de [ConsultationRepository]. */
interface AnimalRepository {

    /** Enregistre un nouvel animal, ses consultations (sans leurs rations) et ses pesées. */
    suspend fun saveAnimal(animal: AnimalEv)

    /** Tous les animaux avec leurs pesées, sans leurs consultations. */
    suspend fun getAllAnimals(): List<AnimalEv>

    suspend fun getAnimalsCount(): Int = getAllAnimals().size

    /** Supprime l'animal et tout ce qui lui est rattaché. */
    suspend fun deleteAnimal(animal: AnimalEv)

    /** Supprime tous les animaux et ce qui leur est rattaché ; renvoie leur nombre. */
    suspend fun clearAllAnimals(): Int

    /** Remplace la fiche et les pesées d'un animal existant ; ses consultations ne changent pas. */
    suspend fun updateAnimal(animal: AnimalEv)

    /**
     * Enregistre un animal existant ouvert à l'écran. Vrai si des modifications faites ailleurs
     * depuis son ouverture y ont été réunies : la fiche affichée est à relire.
     */
    suspend fun enregistrerAnimal(animal: AnimalEv): Boolean {
        updateAnimal(animal)
        return false
    }

    /** Vrai si [animal], ses consultations ou ses rations ont été modifiés ailleurs depuis sa lecture. */
    suspend fun modifieAilleurs(animal: AnimalEv): Boolean = false

    /** Animal avec ses pesées et ses consultations (sans leurs rations) ; null s'il n'existe pas. */
    suspend fun getAnimalById(id: String): AnimalEv?

    /** Importe des animaux de l'ancien format JSON ; un animal déjà en base est remplacé avec ses consultations. */
    suspend fun importAnimals(animalsJson: List<AnimalEvJson>): AnimalImportResult

    /** Dépôt des aliments de la même base ; null pour un dépôt en mémoire. */
    fun getFoodRepository(): FoodRepository?

    /** Races saisies pour une espèce ([specieId] : étiquette de l'espèce), triées et sans doublon. */
    suspend fun getRacesBySpecies(specieId: String): List<String>
}
