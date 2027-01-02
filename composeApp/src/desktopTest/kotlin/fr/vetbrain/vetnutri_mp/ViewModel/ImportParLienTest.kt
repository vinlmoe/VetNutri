package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository.ExportSelectionOptions
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Utils.avecDepots
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalListViewModel.ImportResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.fail
import kotlinx.datetime.LocalDate

/** Import d'un partage (lien ou QR code) : son contenu vient d'un tiers. */
class ImportParLienTest {
    private suspend fun RoomRepositories.enregistrer(nomAliment: String, nomAnimal: String) {
        val aliment = AlimentEv(uuid = "aliment", nom = nomAliment)
        foodRepository.insertFood(aliment)
        val animal = AnimalEv(uuid = "animal", nom = nomAnimal)
        animalRepository.saveAnimal(animal)
        consultationRepository.saveConsultation(
            ConsultationEv(
                uuid = "consultation", idAnim = "animal", date = LocalDate(2026, 12, 1),
                rations = mutableListOf(
                    Ration(
                        uuid = "ration", idConsult = "consultation",
                        alimentMutableList = mutableListOf(
                            AlimentRation(uuid = "ligne", refRation = "ration", aliment = aliment, quantite = 100.0)
                        )
                    )
                )
            )
        )
    }

    private fun partage(): String = avecDepots { depots, _ ->
        depots.enregistrer(nomAliment = "Aliment du tiers", nomAnimal = "Rex du tiers")
        depots.exportImportRepository.exportWithSelection(
            ExportSelectionOptions(includeRations = true, animalIds = setOf("animal"))
        )
    }

    private fun RoomRepositories.liste() = AnimalListViewModel(
        animalRepository, foodRepository, recipeRepository, referenceRepository, equationRepository,
        biblioRefRepository, consultationRepository, conseilRepository
    )

    @Test
    fun unAlimentConnuEstCiteJamaisReecrit() {
        val contenu = partage()
        avecDepots { depots, _ ->
            depots.foodRepository.insertFood(AlimentEv(uuid = "aliment", nom = "Mon aliment"))
            val bilan = depots.liste().importerPartage(contenu) { fail("aucun animal à remplacer : $it") }
            assertEquals(listOf("animal"), assertIs<ImportResult.Success>(bilan).animalIds)
            assertEquals("Mon aliment", depots.foodRepository.getAllFoods().single().nom)
            assertEquals("Rex du tiers", depots.animalRepository.getAllAnimals().single().nom)
        }
    }

    @Test
    fun unAnimalConnuNEstRemplaceQuApresAccord() {
        val contenu = partage()
        avecDepots { depots, _ ->
            depots.enregistrer(nomAliment = "Mon aliment", nomAnimal = "Mon Rex")
            val demandes = mutableListOf<List<String>>()

            assertNull(depots.liste().importerPartage(contenu) { noms -> demandes += noms; false })
            assertEquals(listOf(listOf("Mon Rex")), demandes)
            assertEquals("Mon Rex", depots.animalRepository.getAllAnimals().single().nom)

            assertIs<ImportResult.Success>(depots.liste().importerPartage(contenu) { true })
            assertEquals("Rex du tiers", depots.animalRepository.getAllAnimals().single().nom)
            assertEquals("Mon aliment", depots.foodRepository.getAllFoods().single().nom)
        }
    }
}
