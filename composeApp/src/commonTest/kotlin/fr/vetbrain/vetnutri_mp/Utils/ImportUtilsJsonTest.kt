package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Lecture des fichiers d'aliments et d'animaux des anciennes versions. */
class ImportUtilsJsonTest {

    private fun foodJson(
        uuid: String = "food-1",
        name: String = "Aliment test",
        valMap: String = """{"PROTEINE":{"value":25.0,"nut":"PROTEINE"}}"""
    ): String = """
        {
          "UUID": "$uuid",
          "nom": "$name",
          "group": "Test",
          "foodKind": "MEN",
          "espece": 0,
          "unknownFutureField": "ignored",
          "valMap": $valMap
        }
    """.trimIndent()

    private fun animalJson(
        directConsultations: Boolean = true,
        duplicatedFood: Boolean = false
    ): String {
        val food = foodJson()
        val secondFood = if (duplicatedFood) food else foodJson("food-2", "Second aliment")
        val consultation = """
            {
              "UUID": "consult-1",
              "date": "2026-01-15",
              "rationList": {
                "ration-1": {
                  "UUID": "ration-1",
                  "Nom": "Ration test",
                  "alimentList": [
                    {
                      "UUID": "item-1",
                      "UUIDunif": "food-1",
                      "quantite": 100.0,
                      "prop": 0.0,
                      "alime": $food
                    },
                    {
                      "UUID": "item-2",
                      "UUIDunif": "food-2",
                      "quantite": 50.0,
                      "prop": 0.0,
                      "alime": $secondFood
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val consultationContainer = if (directConsultations) {
            """"consultations": [$consultation]"""
        } else {
            """"list": {"consultations": [$consultation]}"""
        }

        return """
            {
              "UUID": "animal-1",
              "nom": "Rex",
              "sex": 0,
              "espece": 0,
              "dateNaiss": "2020-05-12",
              "race": "Labrador",
              "listWeight": [],
              $consultationContainer
            }
        """.trimIndent()
    }

    /** Un fichier d'un autre genre ne s'importe pas : chaque import reconnaît le sien. */
    @Test
    fun import_distingueAnimauxEtAliments() {
        assertTrue(ImportUtils.importFoodsFromJson(animalJson()).isEmpty())
        val result = ImportUtils.importAnimalsFromJson(foodJson())
        assertTrue(result.animals.isEmpty() && result.foods.isEmpty())
    }

    @Test
    fun importFoodsFromJson_acceptsSingleFoodAndIgnoresUnknownKeys() {
        val foods = ImportUtils.importFoodsFromJson(foodJson())

        assertEquals(1, foods.size)
        assertEquals("food-1", foods.single().UUID)
        assertEquals(25.0, foods.single().valMap.getValue("PROTEINE").value)
    }

    @Test
    fun importFoodsFromJson_acceptsListAndLegacyNumericNutrientValues() {
        val foods = ImportUtils.importFoodsFromJson(
            "[${foodJson(valMap = """{"proteine":25.5,"lipide":"12.25"}""")}]"
        )

        assertEquals(1, foods.size)
        assertEquals(25.5, foods.single().valMap.getValue("PROTEINE").value)
        assertEquals("PROTEINE", foods.single().valMap.getValue("PROTEINE").nut)
        assertEquals(12.25, foods.single().valMap.getValue("LIPIDE").value)
    }

    @Test
    fun importFoodsFromJson_acceptsLegacyNestedValueWithoutNutrientName() {
        val foods = ImportUtils.importFoodsFromJson(
            foodJson(valMap = """{"cal":{"valeur":2.4}}""")
        )

        assertEquals(2.4, foods.single().valMap.getValue("CAL").value)
        assertEquals("CAL", foods.single().valMap.getValue("CAL").nut)
    }

    private fun valeurs(valMap: String): Map<String, Pair<String, Double>> =
        ImportUtils.importFoodsFromJson(foodJson(valMap = valMap)).single().valMap
            .mapValues { (_, quantite) -> quantite.nut to quantite.value }

    /** Écritures d'une teneur rencontrées dans les anciens fichiers ; clé et nom perdent séparateurs et crochets. */
    @Test
    fun importFoodsFromJson_ecrituresDuneTeneur() {
        val lues = valeurs(
            """{"[Vit_A]": {"value": 1.0, "nut": "vit-a"}, "cal": {"value": 2.5}, "phos": "3.5", "mg": 4,
                "na": {"val": 5.5}, "k": {"v": "6.5"}, "chl": {"valeur": 7.5}, "fe": {"teneur": {"mesure": 8.5}},
                "zn": ["9.5 mg"]}"""
        )
        val attendues = mapOf(
            "VITA" to 1.0, "CAL" to 2.5, "PHOS" to 3.5, "MG" to 4.0, "NA" to 5.5, "K" to 6.5, "CHL" to 7.5,
            "FE" to 8.5, "ZN" to 9.5
        )
        assertEquals(attendues.mapValues { (cle, valeur) -> cle to valeur }, lues.filterKeys { it in attendues })
    }

    /** Sans nombre, la teneur est illisible : l'aliment n'est pas importé. */
    @Test
    fun importFoodsFromJson_teneurSansNombre_alimentRefuse() {
        assertTrue(ImportUtils.importFoodsFromJson(foodJson(valMap = """{"cal": "inconnu"}""")).isEmpty())
    }

    @Test
    fun importFoodsFromJson_nutrimentsEssentielsCompletesAZero() {
        val essentiels = setOf("PROTEINE", "LIPIDE", "HUMIDITE", "CENDRE", "ENA", "CELLULOSE")
        assertEquals(essentiels.associateWith { it to 0.0 }, valeurs("{}"))
        val lues = valeurs("""{"PROTEINE": {"value": 25.0, "nut": "PROTEINE"}}""")
        assertEquals(essentiels, lues.keys)
        assertEquals(mapOf("PROTEINE" to ("PROTEINE" to 25.0)), lues.filterValues { it.second > 0.0 })
    }

    /** Espèces d'un aliment : numéros traduits en étiquettes ; à défaut de liste, l'espèce unique (sauf 0). */
    @Test
    fun importFoodsFromJson_especesDeLAliment() {
        fun especes(espece: Int, liste: String) = ImportUtils.importFoodsFromJson(
            foodJson().replace(""""espece": 0""", """"espece": $espece, "Especes": $liste""")
        ).single().Especes
        fun etiquette(numero: String) = assertNotNull(Espece.getFromString(numero)).label
        assertEquals(listOf(etiquette("1")), especes(1, "[]"))
        assertEquals(emptyList(), especes(0, "[]"))
        assertEquals(listOf("987"), especes(987, "[]"))
        assertEquals(listOf(etiquette("0"), etiquette("1")), especes(0, """[0, "1"]"""))
        assertEquals(listOf("CHIEN", "dragon"), especes(0, """["CHIEN", "dragon"]"""))
        // Liste mêlée : seuls les numéros sont gardés
        assertEquals(listOf(etiquette("1")), especes(0, """["CHIEN", 1]"""))
    }

    @Test
    fun importAnimalsFromJson_importsDirectConsultationsAndEmbeddedFoods() {
        val result = ImportUtils.importAnimalsFromJson(animalJson())

        assertEquals(1, result.animals.size)
        assertEquals("animal-1", result.animals.single().UUID)
        assertEquals(2, result.foods.size)
        assertEquals("Labrador", result.animals.single().race)
    }

    @Test
    fun importAnimalsFromJson_importsConsultationsInsideLegacyListContainer() {
        val result = ImportUtils.importAnimalsFromJson(animalJson(directConsultations = false))

        assertEquals(1, result.animals.size)
        assertEquals(1, result.animals.single().list?.consultations?.size)
        assertEquals(2, result.foods.size)
    }

    @Test
    fun importAnimalsFromJson_deduplicatesIdenticalEmbeddedFoods() {
        val result = ImportUtils.importAnimalsFromJson(animalJson(duplicatedFood = true))

        assertEquals(1, result.foods.size)
    }

    @Test
    fun malformedPayloads_returnEmptyResultsWithoutThrowing() {
        listOf("", "not-json", """{"UUID":""", "[]", "{}", """[{"nom": "sans identifiant"}]""").forEach {
            assertTrue(ImportUtils.importFoodsFromJson(it).isEmpty(), it)
            assertTrue(ImportUtils.importAnimalsFromJson(it).animals.isEmpty(), it)
        }
    }
}
