package fr.vetbrain.vetnutri_mp.DataBase

import fr.vetbrain.vetnutri_mp.Utils.moduleComposeApp
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Chaîne complète des migrations Room, de la version 17 à l'actuelle, comme la vit un utilisateur qui saute plusieurs
 * versions : la base de départ suit le schéma 17 exporté par Room, puis s'ouvre par [getRoomDatabase].
 */
class MigrationChainDataPersistenceTest : FichierDeBase() {

    @BeforeTest
    fun creerLaBaseEnVersion17() = executerSql(
        *schema17().toTypedArray(),
        """
        INSERT INTO ANIMALS (uuid, nom, dead, id, sexId, specieId, ownerName, birthdate, race, summary)
        VALUES ('animal-1', 'Rex', 0, NULL, 0, 'CHIEN', 'Jean Dupont', '2020-01-01', 'Labrador', NULL)
        """,
        """
        INSERT INTO FOOD (uuid, groupAlim, typeAlim, ingredients, price, categPrice, brand, gamme, cont, unitPres,
            quantityPres, version, date, nameDef, consistent, deprecated, DataB, RefRation, RefAlimUnif, especesJson,
            indicationsJson, name, quantite)
        VALUES ('food-1', 0, 0, 'Poulet, riz', 12.5, 'i', 'MarqueTest', 'GammeTest', 'NO', 0, 0.0, 1, '',
            'Croquettes historiques', 0, 0, '6', NULL, NULL, '[]', '[]', 'Croquettes historiques', 0.0)
        """,
        "INSERT INTO NUTRIENT_VALUES (refAliment, nutrientLabel, value) VALUES ('food-1', 'Énergie', 350.0)",
        "INSERT INTO NUTRIENT_VALUES (refAliment, nutrientLabel, value) VALUES ('food-1', 'PROT', 25.0)",
        "INSERT INTO ESPECES_ALIMENTS (refAliment, espece) VALUES ('food-1', 'CHIEN')",
        "PRAGMA user_version = 17"
    )

    /** Tables et index du schéma 17, tels que Room les a exportés. */
    private fun schema17(): List<String> {
        val fichier = File(moduleComposeApp, "schemas/${AppDatabase::class.qualifiedName}/17.json")
        val tables = Json.parseToJsonElement(fichier.readText())
            .jsonObject.getValue("database").jsonObject.getValue("entities").jsonArray.map { it.jsonObject }
        fun JsonObject.texte(cle: String) = getValue(cle).jsonPrimitive.content
        return tables.flatMap { table ->
            (listOf(table) + table["indices"]?.jsonArray.orEmpty().map { it.jsonObject })
                .map { it.texte("createSql").replace("\${TABLE_NAME}", table.texte("tableName")) }
        }
    }

    @Test
    fun getRoomDatabase_migratingFromV17_preservesAllExistingData() = runTest {
        avecLaBase { db ->
            val animal = assertNotNull(db.animalDao().getAnimalById("animal-1"), "l'animal doit survivre")
            assertEquals("Rex" to "Jean Dupont", animal.nom to animal.ownerName)

            val aliment = assertNotNull(db.foodDao().getFoodById("food-1"), "l'aliment doit survivre")
            assertEquals("Croquettes historiques" to "MarqueTest", aliment.nameDef to aliment.brand)

            // La migration 32 -> 33 recrée NUTRIENT_VALUES
            val teneurs = db.nutrientValueDao().getNutrientValues("food-1").map { it.nutrientLabel to it.value }
            assertEquals(setOf("Énergie" to 350.0, "PROT" to 25.0), teneurs.toSet())
            assertEquals(2, teneurs.size)

            assertTrue(db.checkIntegrity(), "la base migrée doit rester structurellement saine")
        }
    }

    /** La migration 35 -> 36 recopie l'énergie générique dans ENERGY_PER_SPECIES, pour chaque espèce déclarée. */
    @Test
    fun getRoomDatabase_migratingFromV17_backfillsEnergyPerSpeciesFromLegacyData() = runTest {
        val energies = avecLaBase { it.energyPerSpeciesDao().getForAliment("food-1") }
        assertEquals(listOf("CHIEN" to 350.0), energies.map { it.espece to it.value })
    }

    /** La migration 39 -> 40 crée la table des explorations de plusieurs rations. */
    @Test
    fun getRoomDatabase_migratingFromV17_createsMultiRationExplorationsTable() = runTest {
        avecLaBase { db ->
            val dao = db.multiRationExplorationDao()
            dao.upsert(MultiRationExplorationEntity("expl-1", "Chats adultes", "CHAT", "{}", 1L))
            dao.upsert(MultiRationExplorationEntity("expl-1", "Chats adultes v2", "CHAT", "{\"version\":1}", 2L))

            assertEquals("Chats adultes v2", dao.getById("expl-1")?.nom)
            assertEquals(1, dao.getAll().size)
            dao.deleteById("expl-1")
            assertTrue(dao.getAll().isEmpty())
            assertTrue(db.checkIntegrity())
        }
    }

    /** La migration 40 -> 41 ajoute les types et paramètres de troupeau ; un animal existant reste un individu. */
    @Test
    fun getRoomDatabase_migratingFromV17_storesHerdTypesAndParameters() = runTest {
        avecLaBase { db ->
            suspend fun troupeau() = db.animalDao().getAllAnimals().single { it.uuid == "animal-1" }
            val existant = troupeau()
            assertNull(existant.herdTypesJson)

            val types = """[{"id":"t1","nom":"Vaches","nombre":40,"poids":650.0}]"""
            db.animalDao().update(existant.copy(herdTypesJson = types))
            assertEquals(types, troupeau().herdTypesJson)

            val parametres = """[{"typeId":"t1","nombre":38,"poids":640.0,"referenceId":null,"k":1.1,"variables":{}}]"""
            db.consultationDao().insert(
                ConsultationEntity(
                    uuid = "consult-herd", idAnim = "animal-1", date = "2026-10-10", objectConsult = null,
                    observation = null, cRendu = null, methodAnalysis = null, k1Id = null, k2Id = null, k3Id = null,
                    k4Id = null, k5Id = null, herdParamsJson = parametres
                )
            )
            assertEquals(parametres, db.consultationDao().getConsultationById("consult-herd")?.herdParamsJson)
            assertTrue(db.checkIntegrity())
        }
    }

    /** La migration 41 -> 42 corrige l'équation livrée qui se citait elle-même, et elle seule. */
    @Test
    fun getRoomDatabase_migratingFromV17_approcheLaCelluloseParLaFibreTotale() = runTest {
        val equations = listOf(
            EQUATION_CELLULOSE_APPROCHEE to "Fibretotale approximation sur cellulose", "eq-autre" to "Autre"
        )
        for ((uuid, nom) in equations) executerSql(
            """
            INSERT INTO EQUATIONS (uuid, name, description, equationScript, specie, kind, consistent, bibRef, variables)
            VALUES ('$uuid', '$nom', '', 'CELLULOSE', 'CH', 'COMPLEMENTARY_NUTRIENT', 1, NULL, '')
            """
        )

        avecLaBase { db ->
            assertEquals("FIBRETOT", db.equationDao().getEquationById(EQUATION_CELLULOSE_APPROCHEE)?.equationScript)
            assertEquals("CELLULOSE", db.equationDao().getEquationById("eq-autre")?.equationScript)
        }
    }
}
