package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.AnimalEvJson
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.ExplorationEnregistree
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.ReglagesPrevisionPoids
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

// Dépôts sans base de données, pour les essais de ce qui les utilise.

/** [AnimalRepository] sans base de données ; l'import n'y reprend ni consultation ni aliment. */
class InMemoryAnimalRepository : AnimalRepository {
    private val animals = mutableListOf<AnimalEv>()

    /** Remplace l'animal de même identifiant ; faux s'il n'y en a pas. */
    private fun remplacer(animal: AnimalEv): Boolean {
        val index = animals.indexOfFirst { it.uuid == animal.uuid }
        if (index >= 0) animals[index] = animal
        return index >= 0
    }

    override suspend fun saveAnimal(animal: AnimalEv) {
        if (!remplacer(animal)) animals.add(animal)
    }

    override suspend fun getAllAnimals(): List<AnimalEv> = animals.toList()

    override suspend fun deleteAnimal(animal: AnimalEv) {
        animals.removeAll { it.uuid == animal.uuid }
    }

    override suspend fun clearAllAnimals(): Int = animals.size.also { animals.clear() }

    override suspend fun updateAnimal(animal: AnimalEv) {
        remplacer(animal)
    }

    override suspend fun getAnimalById(id: String): AnimalEv? = animals.find { it.uuid == id }

    override suspend fun importAnimals(animalsJson: List<AnimalEvJson>): AnimalImportResult {
        val avant = animals.size
        animalsJson.forEach { saveAnimal(it.versAnimal(it.espece)) }
        val ajoutes = animals.size - avant
        return AnimalImportResult(
            importedCount = ajoutes,
            updatedCount = animalsJson.size - ajoutes,
            errorCount = 0,
            totalCount = animals.size,
            foodsImportedCount = 0
        )
    }

    override suspend fun getRacesBySpecies(specieId: String): List<String> =
        animals.filter { it.specieId == specieId && it.race.isNotBlank() }.map { it.race }.distinct().sorted()

    override fun getFoodRepository(): FoodRepository? = null
}

class InMemoryEquationRepository : EquationRepository {
    private val equations = MutableStateFlow<List<Equation>>(emptyList())

    override suspend fun getAllEquations(): List<Equation> = equations.value

    override suspend fun getEquationById(uuid: String): Equation? = equations.value.find { it.uuid == uuid }

    override suspend fun saveEquation(equation: Equation) =
        equations.update { liste -> liste.filter { it.uuid != equation.uuid } + equation }

    override suspend fun updateEquation(equation: Equation) =
        equations.update { liste -> liste.map { if (it.uuid == equation.uuid) equation else it } }

    override suspend fun deleteEquation(uuid: String) = equations.update { liste -> liste.filter { it.uuid != uuid } }

    override suspend fun clearAllEquations(): Int = equations.getAndUpdate { emptyList() }.size
}

class InMemoryMultiRationExplorationRepository : MultiRationExplorationRepository {
    private val explorations = mutableMapOf<String, ExplorationEnregistree>()

    override suspend fun getAllExplorations(): List<ExplorationEnregistree> =
        explorations.values.sortedByDescending { it.updatedAt }

    override suspend fun getExplorationById(uuid: String): ExplorationEnregistree? = explorations[uuid]

    override suspend fun saveExploration(exploration: ExplorationEnregistree) {
        explorations[exploration.uuid] = exploration
    }

    override suspend fun deleteExploration(uuid: String) {
        explorations.remove(uuid)
    }
}

class InMemoryPrevisionPoidsRepository(
    private var reglages: ReglagesPrevisionPoids = ReglagesPrevisionPoids()
) : PrevisionPoidsRepository {
    val calculs = mutableListOf<CalculPrevisionJournalise>()

    override suspend fun lireReglages() = reglages

    override suspend fun enregistrerReglages(reglages: ReglagesPrevisionPoids) {
        this.reglages = reglages
    }

    override suspend fun journaliser(calcul: CalculPrevisionJournalise) {
        calculs += calcul
    }

    override suspend fun dernierCalcul(animalUuid: String) = calculs.lastOrNull { it.animalUuid == animalUuid }
}
