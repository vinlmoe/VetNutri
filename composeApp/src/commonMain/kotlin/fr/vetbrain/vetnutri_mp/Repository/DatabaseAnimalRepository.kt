package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AlimentEvJson
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.AnimalEvJson
import fr.vetbrain.vetnutri_mp.DataBase.AnimalDao
import fr.vetbrain.vetnutri_mp.DataBase.FoodDao
import fr.vetbrain.vetnutri_mp.DataBase.FoodEntity
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toData
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toEntity
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toSupplementalVariableEntities
import fr.vetbrain.vetnutri_mp.DataBase.NutrientValueDao
import fr.vetbrain.vetnutri_mp.DataBase.WeightEntity
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import kotlinx.coroutines.withContext

/** Implémentation Room de [AnimalRepository]. */
class DatabaseAnimalRepository(
    private val animalDao: AnimalDao,
    private val foodDao: FoodDao,
    private val nutrientValueDao: NutrientValueDao? = null
) : AnimalRepository {

    private val depotAliments by lazy { DatabaseFoodRepository(foodDao, nutrientValueDao) }

    override suspend fun saveAnimal(animal: AnimalEv) = withContext(AppDispatchers.IO) {
        val consultations = animal.consultations.map { it.idAnim = animal.uuid; it.toEntity() }
        animalDao.saveAnimalWithRelations(animal.toEntity(), consultations, animal.pesees())
    }

    override suspend fun getAnimalsCount(): Int = withContext(AppDispatchers.IO) { animalDao.getAnimalsCount() }

    override suspend fun getAllAnimals(): List<AnimalEv> = withContext(AppDispatchers.IO) {
        val pesees = animalDao.getAllWeights().groupBy { it.refAnimal }
        animalDao.getAllAnimals().map { it.toData(weights = pesees[it.uuid].orEmpty()) }
    }

    override suspend fun deleteAnimal(animal: AnimalEv) =
        withContext(AppDispatchers.IO) { animalDao.delete(animal.toEntity()) }

    override suspend fun clearAllAnimals(): Int = withContext(AppDispatchers.IO) { animalDao.deleteAllAnimals() }

    override suspend fun updateAnimal(animal: AnimalEv) = withContext(AppDispatchers.IO) {
        animalDao.update(animal.toEntity())
        animalDao.updateWeightsTransactional(animal.uuid, animal.pesees())
    }

    override suspend fun getAnimalById(id: String): AnimalEv? = withContext(AppDispatchers.IO) {
        animalDao.getAnimalById(id)?.toData(animalDao.getConsultationsForAnimal(id), animalDao.getWeightsForAnimal(id))
    }

    /** Pesées à enregistrer, rattachées à l'animal : un fichier importé ne porte pas ce lien. */
    private fun AnimalEv.pesees(): List<WeightEntity> = weightHistory.map { it.refAnimal = uuid; it.toEntity() }

    override suspend fun importAnimals(animalsJson: List<AnimalEvJson>): AnimalImportResult =
        withContext(AppDispatchers.IO) {
            val alimentsConnus = foodDao.getAllFoodIds().toMutableSet()
            val dejaConnus = alimentsConnus.size
            importerAlimentsManquants(animalsJson, alimentsConnus)
            val importes = animalsJson.count { json ->
                sansInterrompre("Animal ${json.UUID}") { importerAnimal(json, alimentsConnus) }
            }
            AnimalImportResult(
                importedCount = importes,
                updatedCount = 0, // un animal remplacé compte comme importé
                errorCount = animalsJson.size - importes,
                totalCount = animalDao.getAnimalsCount(),
                foodsImportedCount = alimentsConnus.size - dejaConnus
            )
        }

    /** Crée les aliments cités par les rations du fichier et absents de la base ; [connus] est complété. */
    private suspend fun importerAlimentsManquants(animaux: List<AnimalEvJson>, connus: MutableSet<String>) {
        animaux.asSequence()
            .flatMap { it.consultationsDuFichier() }
            .flatMap { it.rationList.values }
            .flatMap { it.alimentList }
            .filter { it.UUIDunif !in connus }
            .associate { it.UUIDunif to it.alime }
            .forEach { (uuid, aliment) ->
                val cree = sansInterrompre("Aliment $uuid") { foodDao.insertFood(ficheMinimale(uuid, aliment)) }
                if (cree) connus += uuid
            }
    }

    /** Remplace l'animal, ses pesées, ses consultations et ses rations ; une ligne sans aliment en base est écartée. */
    private suspend fun importerAnimal(json: AnimalEvJson, alimentsConnus: Set<String>) {
        // Un code d'espèce que cette version ne connaît pas reste tel quel
        val animal = json.versAnimal(specieId = Espece.getFromString(json.espece)?.label ?: json.espece.trim())
        val consultations = json.consultationsDuFichier().map { it.versConsultation(animal.uuid) }
        val rations = consultations.flatMap { it.rations }
        animalDao.importAnimalWithRelations(
            animal = animal.toEntity(),
            weights = animal.pesees(),
            consultations = consultations.map { it.toEntity() },
            suppVars = consultations.flatMap { it.toSupplementalVariableEntities() },
            rations = rations.map { it.toEntity() },
            aliments = rations.flatMap { it.alimentMutableList }
                .filter { it.refAlimUnif in alimentsConnus }
                .map { it.toEntity() }
        )
    }

    /** Exécute [action] ; un échec est journalisé et n'arrête pas l'import. Vrai si elle a abouti. */
    private suspend fun sansInterrompre(element: String, action: suspend () -> Unit): Boolean =
        lireOuNull("DatabaseAnimalRepository", "$element non importé") { action() } != null

    override suspend fun getRacesBySpecies(specieId: String): List<String> = withContext(AppDispatchers.IO) {
        animalDao.getAllAnimals()
            .filter { it.specieId == specieId }
            .mapNotNull { it.race?.ifBlank { null } }
            .distinct()
            .sorted()
    }

    override fun getFoodRepository(): FoodRepository = depotAliments
}

/** Aliment cité par une ration de l'ancien format, réduit à ce que la ligne de ration en dit. */
private fun ficheMinimale(uuid: String, aliment: AlimentEvJson) = FoodEntity(
    uuid = uuid,
    groupAlim = 0,
    typeAlim = 0,
    ingredients = aliment.ingredients,
    price = aliment.prix,
    categPrice = aliment.categoriePrix,
    brand = aliment.marque,
    gamme = aliment.gamme,
    cont = "NO",
    unitPres = 0,
    quantityPres = aliment.quantInt,
    version = 1,
    date = "",
    nameDef = aliment.nom,
    consistent = 1,
    deprecated = if (aliment.deprecated) 1 else 0,
    DataB = aliment.DataB,
    RefAlimUnif = "",
    especesJson = "[]",
    indicationsJson = "[]",
    name = aliment.nom,
    lastUpdateDate = aliment.dateMaj,
    imageRef = aliment.imageRef
)
