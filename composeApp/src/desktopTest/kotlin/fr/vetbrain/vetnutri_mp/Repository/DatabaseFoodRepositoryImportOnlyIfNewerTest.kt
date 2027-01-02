package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentEvJson
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

/**
 * Réimport d'un aliment déjà en base (JSON livré relu au démarrage, tableur) : avec `importOnlyIfNewer`, une fiche
 * modifiée ici après la donnée importée n'est jamais écrasée.
 */
class DatabaseFoodRepositoryImportOnlyIfNewerTest {
    private val base = BaseDeTest()
    private val repository = RoomRepositories(base.db).foodRepository

    @AfterTest
    fun fermer() = base.close()

    private suspend fun enBase(nom: String, date: String, obsolete: Boolean = false) = base.inserer(
        "FOOD", "uuid" to "food-1", "nameDef" to nom, "name" to nom, "cont" to "NO", "version" to 1L, "DataB" to "6",
        "lastUpdateDate" to date, "deprecated" to obsolete
    )

    private suspend fun fiche() = base.db.foodDao().getFoodById("food-1")

    /** Importe la fiche « Nom importé » datée [dateImport] et vérifie si elle remplace celle du [dateLocale]. */
    private fun verifierImport(dateLocale: String, dateImport: String, siPlusRecent: Boolean, remplacee: Boolean) =
        runTest {
            enBase("Nom local", dateLocale)
            val importe = AlimentEvJson(
                UUID = "food-1", nom = "Nom importé", group = "AutreCereal", foodKind = "COMPLET", espece = 0,
                dateMaj = dateImport
            )
            val bilan =
                repository.importFoods(listOf(importe), mergeNutrients = false, importOnlyIfNewer = siPlusRecent)
            assertEquals(if (remplacee) 1 else 0, bilan.updatedCount)
            assertEquals(if (remplacee) "Nom importé" else "Nom local", fiche()?.nameDef)
        }

    @Test
    fun importFoods_olderIncomingData_withImportOnlyIfNewer_doesNotOverwriteLocalEdit() =
        verifierImport("2024-06-01", "2024-01-01", siPlusRecent = true, remplacee = false)

    @Test
    fun importFoods_newerIncomingData_withImportOnlyIfNewer_appliesUpdate() =
        verifierImport("2024-01-01", "2024-06-01", siPlusRecent = true, remplacee = true)

    @Test
    fun importFoods_incomingDataWithoutDate_withImportOnlyIfNewer_doesNotOverwrite() =
        verifierImport("2024-06-01", "", siPlusRecent = true, remplacee = false)

    @Test
    fun importFoods_withImportOnlyIfNewerDisabled_alwaysOverwritesRegardlessOfDate() =
        verifierImport("2024-06-01", "2024-01-01", siPlusRecent = false, remplacee = true)

    @Test
    fun importFoodsDomain_existingFood_updatesBrandAndDatabase() = runTest {
        enBase("Aliment existant", "2024-01-01")
        val bilan = repository.importFoodsDomain(
            listOf(
                AlimentEv(
                    uuid = "food-1", nom = "Aliment existant", brand = "Nouvelle marque", dataB = "VF2026",
                    lastUpdateDate = "2026-01-01"
                )
            ),
            importOnlyIfNewer = false
        )
        assertEquals(1, bilan.updatedCount)
        assertEquals("Nouvelle marque", fiche()?.brand)
        assertEquals("VF2026", fiche()?.DataB)
    }

    @Test
    fun importFoodsDomain_existingDeprecatedFood_incomingActiveDoesNotReactivateIt() = runTest {
        enBase("Aliment obsolète", "2024-01-01", obsolete = true)
        val bilan = repository.importFoodsDomain(
            listOf(
                AlimentEv(
                    uuid = "food-1", nom = "Aliment obsolète", brand = "Marque importée", deprecated = false,
                    lastUpdateDate = "2026-01-01"
                )
            ),
            importOnlyIfNewer = true
        )
        assertEquals(1, bilan.updatedCount)
        assertEquals("Marque importée", fiche()?.brand)
        assertEquals(1, fiche()?.deprecated)
    }
}
