package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.Data.toApi
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** Reprise des aliments de VetNutri 2 (`Data-Food.db`, `ref.db`) : chaque champ et le lien bibliographique suivent. */
class LegacyV2FoodMigrationTest {
    private val base = BaseDeTest()
    private val dossierV2 = Files.createTempDirectory("vetnutri-v2-migration-test").toFile()

    @AfterTest
    fun fermer() {
        base.close()
        dossierV2.deleteRecursively()
    }

    private fun creerBaseV2(nom: String, vararg requetes: String) {
        Class.forName("org.sqlite.JDBC")
        DriverManager.getConnection("jdbc:sqlite:${File(dossierV2, nom).absolutePath}").use { connexion ->
            connexion.createStatement().use { s -> requetes.forEach { s.execute(it) } }
        }
    }

    @Test
    fun runV2Migration_preservesEveryFoodFieldAndBiblioLink() = runTest {
        creerBaseV2(
            "Data-Food.db",
            """
            CREATE TABLE FOOD (
                UUID TEXT PRIMARY KEY, groupAlim INTEGER, typeAlim INTEGER, ingredients TEXT, price REAL,
                categPrice TEXT, brand TEXT, gamme TEXT, cont TEXT, unitPres INTEGER, quantityPres REAL,
                version INTEGER, date TEXT, nameDef TEXT, consistent INTEGER, deprecated INTEGER, DataB TEXT,
                lastUpdateDate TEXT, imageRef TEXT, refBiblio TEXT
            )
            """,
            """
            INSERT INTO FOOD VALUES (
                'food-1', 3, 1, 'Poulet, riz', 12.34, 'Premium', 'Marque V2', 'Gamme V2', 'CAN', 7, 395.0, 4,
                '2024-05-01', 'Nom V2', 1, 1, 'VF2024', '2026-07-31T10:20:30Z', 'images/food-1.png', 'biblio-1'
            )
            """
        )
        creerBaseV2(
            "ref.db",
            """
            CREATE TABLE BIBLIO_REFS (
                UUID TEXT PRIMARY KEY, fAuthor TEXT, year INTEGER, fullRef TEXT, comments TEXT, consistent INTEGER
            )
            """,
            """
            INSERT INTO BIBLIO_REFS VALUES (
                'biblio-1', 'Auteur V2', 2024, 'Référence bibliographique V2', 'Commentaire V2', 1
            )
            """
        )

        val bilan = runV2Migration(dossierV2.absolutePath, base.db) {}

        assertTrue(bilan.errors.isEmpty(), bilan.errors.joinToString())
        assertEquals(1, bilan.imported.foods)
        assertEquals(1, bilan.imported.biblioRefs)
        with(assertNotNull(base.db.foodDao().getFoodById("food-1"))) {
            assertEquals(3 to 1, groupAlim to typeAlim)
            assertEquals("Poulet, riz", ingredients)
            assertEquals(12.34 to "Premium", price to categPrice)
            assertEquals("Marque V2" to "Gamme V2", brand to gamme)
            assertEquals(Triple("CAN", 7, 395.0), Triple(cont, unitPres, quantityPres))
            assertEquals(4 to "2024-05-01", version to date)
            assertEquals("Nom V2", nameDef)
            assertEquals(1 to 1, consistent to deprecated)
            assertEquals("VF2024", DataB)
            assertEquals("2026-07-31T10:20:30Z", lastUpdateDate)
            assertEquals("images/food-1.png", imageRef)
        }
        assertEquals(listOf("biblio-1"), base.db.alimentBiblioRefDao().getBiblioRefUuids("food-1"))

        val exporte = RoomRepositories(base.db).foodRepository.getAllFoods().single().toApi()
        assertEquals(listOf("biblio-1"), exporte.biblioRefIds)
        assertEquals("2026-07-31T10:20:30Z", exporte.lastUpdateDate)
        assertEquals("images/food-1.png", exporte.imageRef)
        assertEquals(true, exporte.consistent)
    }
}
