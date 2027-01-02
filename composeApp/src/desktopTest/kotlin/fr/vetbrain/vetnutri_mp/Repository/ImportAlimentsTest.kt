package fr.vetbrain.vetnutri_mp.Repository

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentEvJson
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.DonneesInitiales
import fr.vetbrain.vetnutri_mp.Data.NutrientQuantity
import fr.vetbrain.vetnutri_mp.Data.toDomain
import fr.vetbrain.vetnutri_mp.DataBase.AppDatabase
import fr.vetbrain.vetnutri_mp.DataBase.EnergyPerSpeciesEntity
import fr.vetbrain.vetnutri_mp.DataBase.FoodEntity
import fr.vetbrain.vetnutri_mp.DataBase.LecteurLignesRoom
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toEntity
import fr.vetbrain.vetnutri_mp.DataBase.NutrientValueEntity
import fr.vetbrain.vetnutri_mp.Enumer.AlimIndic
import fr.vetbrain.vetnutri_mp.Enumer.ContEnum
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.GroupAlim
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Service.ExcelFoodService
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/**
 * Fige, ligne de table par ligne de table, ce qu'écrivent les imports et les enregistrements d'aliments
 * (`importFoods`, `importFoodsDomain`, `insertFood`, `updateFood`) : nutriments inconnus, nuls ou négatifs,
 * unités, espèces et indications de tous formats, fusion ou remplacement ; et la relecture de la base livrée.
 */
class ImportAlimentsTest {

    private val db = Room.inMemoryDatabaseBuilder<AppDatabase>().setDriver(BundledSQLiteDriver()).build()
    private val depot = DatabaseFoodRepository(
        db.foodDao(), db.nutrientValueDao(), db.customNutrientDao(), db.alimentBiblioRefDao(),
        db.biblioRefDao(), db.energyPerSpeciesDao()
    )

    @AfterTest
    fun fermer() = db.close()

    /** Lignes de [table], valeurs séparées par « | », dans l'ordre de la clé primaire. */
    private suspend fun lignes(table: String): List<String> =
        LecteurLignesRoom(db).readRows(table).map { it.values.joinToString("|") }

    private fun verifierBilan(bilan: FoodImportResult, nouveaux: Int, modifies: Int, erreurs: Int, total: Int) =
        assertEquals(
            listOf(nouveaux, modifies, erreurs, total),
            listOf(bilan.importedCount, bilan.updatedCount, bilan.errorCount, bilan.totalCount)
        )

    private suspend fun semerExistant() {
        db.foodDao().insertFood(
            FoodEntity(
                uuid = "existant", groupAlim = 3, typeAlim = 1, ingredients = "Riz", price = 2.5, categPrice = "a",
                brand = "Marque", gamme = "Gamme", cont = "SACHET", unitPres = 0, quantityPres = 4.0, version = 7,
                date = "2020", nameDef = "Avant",
                consistent = 1, deprecated = 1, DataB = "6", especesJson = "CHIEN", indicationsJson = "PHYS",
                name = "Avant",
                quantite = 9.0, lastUpdateDate = "2024-01-01", imageRef = "avant.png"
            )
        )
        db.nutrientValueDao().insertNutrientValues(
            listOf(NutrientValueEntity("existant", "PROTEINE", 10.0), NutrientValueEntity("existant", "LIPIDE", 5.0))
        )
        db.energyPerSpeciesDao().insert(listOf(EnergyPerSpeciesEntity("existant", "CHAT", 300.0)))
    }

    private val valeursJson = listOf(
        NutrientQuantity(25.5, "PROTEINE"), NutrientQuantity(0.0, "LIPIDE"), NutrientQuantity(-1.0, "CENDRE"),
        NutrientQuantity(3000.0, "Vitamin A"), NutrientQuantity(1.5, "Calcium"), NutrientQuantity(7.0, "zzqxjw 42"),
        NutrientQuantity(9.0, "")
    ).withIndex().associate { (i, v) -> "cle$i" to v }

    private val alimentsJson = listOf(
        AlimentEvJson(
            UUID = "nouveau", nom = "Croquettes", group = "AutreCereal", foodKind = "complète", ingredients = "Maïs",
            prix = 1.2,
            categoriePrix = "b", marque = "M", indication = listOf("[\"Obésité\"]", "uro", "inconnue"), espece = 0,
            Especes = listOf("[\"DOG\"]", "1", "Licorne"), gamme = "G", dateMaj = "2026-01-02", imageRef = "n.png",
            quantInt = 4.0,
            cont = "yes", DataB = "VF24", valMap = valeursJson,
            energieParEspece = mapOf("CHIEN" to 350.0, "CHAT" to 0.0)
        ),
        AlimentEvJson(
            UUID = "minimal", group = "rien", foodKind = "", espece = 0, cont = "bouteille", deprecated = true
        ),
        AlimentEvJson(UUID = " ", nom = "Sans identifiant", group = "", foodKind = "", espece = 0),
        AlimentEvJson(
            UUID = "existant", nom = "Après", group = "AutreCereal", foodKind = "BARF", ingredients = "Blé",
            prix = 3.0, espece = 1,
            Especes = listOf("CHEVAL"), dateMaj = "2026-02-03", imageRef = "apres.png", quantInt = 5.0, cont = "can",
            DataB = "1",
            valMap = mapOf("x" to NutrientQuantity(12.0, "PROTEINE")), energieParEspece = mapOf("CHIEN" to 320.0)
        )
    )

    @Test
    fun importJson_nouveauxEtExistants_lignesEcrites() = runTest {
        semerExistant()

        val bilan = depot.importFoods(alimentsJson)

        verifierBilan(bilan, nouveaux = 2, modifies = 1, erreurs = 1, total = 3)
        assertEquals(LIGNES_JSON, lignes("FOOD"))
        assertEquals(listOf("existant|PROTEINE|12.0") + VALEURS_NOUVEAU_JSON, lignes("NUTRIENT_VALUES"))
        assertEquals(listOf("existant|CHIEN|320.0", "nouveau|CHIEN|350.0"), lignes("ENERGY_PER_SPECIES"))

        assertEquals(3, depot.clearAllFoods())
        assertEquals(emptyList(), lignes("FOOD") + lignes("NUTRIENT_VALUES") + lignes("ENERGY_PER_SPECIES"))
    }

    @Test
    fun importJson_fusion_conserveLesAutresValeurs() = runTest {
        semerExistant()

        depot.importFoods(alimentsJson, mergeNutrients = true)

        assertEquals(LIGNES_JSON, lignes("FOOD"))
        assertEquals(
            listOf("existant|LIPIDE|5.0", "existant|PROTEINE|12.0") + VALEURS_NOUVEAU_JSON,
            lignes("NUTRIENT_VALUES")
        )
        assertEquals(
            listOf("existant|CHAT|300.0", "existant|CHIEN|320.0", "nouveau|CHIEN|350.0"), lignes("ENERGY_PER_SPECIES")
        )
    }

    @Test
    fun importTableur_colonnesConnues_lignesEcrites() = runTest {
        val publications = DatabaseBiblioRefRepository(db.biblioRefDao())

        val bilan = ExcelFoodService(depot, publications).importFoodsFromCsv(
            "UUID;Nom;PROTEINE (g);Calcium (g/kg);Zn (mg);RETINOL (µg);Remarques\npoulet;Poulet;25,5;15;3;40;sans peau"
        )

        assertEquals(listOf(1, 0, 0), listOf(bilan.importedCount, bilan.updatedCount, bilan.errorCount))
        assertEquals(
            listOf("poulet|CAL|1.5", "poulet|PROTEINE|25.5", "poulet|RETINOL|40.0", "poulet|ZN|3.0"),
            lignes("NUTRIENT_VALUES")
        )
    }

    private val personnel = CustomNutrient.fromRaw("Benazepril", "mg")

    private fun alimentDomaine(uuid: String, vararg valeurs: Pair<Nutrient, Double>) = AlimentEv(
        uuid = uuid, group = GroupAlim.AutreCereal, typeAliment = FoodKind.COMPLET, ingredients = "Maïs", price = 1.2,
        categPrice = "b", brand = "M", gamme = "G", nom = "Domaine $uuid", consistent = true, cont = ContEnum.CAN,
        quantInt = 4.0,
        dataB = "VF24", lastUpdateDate = "2026-01-02", imageRef = "n.png", especes = mutableListOf("CHIEN", "Licorne"),
        indicat = mutableListOf(AlimIndic.OBES, AlimIndic.AUTRE), rationUUID = "ration-absente",
        valMap = valeurs.associateTo(mutableMapOf()) { (n, v) -> n to NutrientQuantity(v, n.ue.label) },
        biblioRefs = listOf(PUBLICATION), energieParEspece = mapOf("CHIEN" to 350.0, "CHAT" to 0.0)
    )

    private val alimentsDomaine = listOf(
        alimentDomaine(
            "nouveau", NutrientMain.PROTEINE to 25.5, NutrientMain.LIPIDE to 0.0, NutrientMain.CENDRE to -1.0,
            NutrientVitam.VITA to 3000.0, NutrientLipid.O3 to 1.5, personnel to 7.0
        ),
        AlimentEv(uuid = "minimal", nom = null),
        AlimentEv(uuid = ""),
        alimentDomaine("existant", NutrientMain.PROTEINE to 12.0)
    )

    @Test
    fun importDomaine_nouveauxEtExistants_lignesEcrites() = runTest {
        semerExistant()
        db.biblioRefDao().insertBiblioRef(PUBLICATION.toEntity())

        val bilan = depot.importFoodsDomain(alimentsDomaine)

        verifierBilan(bilan, nouveaux = 2, modifies = 1, erreurs = 1, total = 3)
        assertEquals(LIGNES_DOMAINE, lignes("FOOD"))
        assertEquals(listOf("existant|PROTEINE|12.0") + VALEURS_NOUVEAU_DOMAINE, lignes("NUTRIENT_VALUES"))
        assertEquals(listOf("existant|CHIEN|350.0", "nouveau|CHIEN|350.0"), lignes("ENERGY_PER_SPECIES"))
        assertEquals(listOf("existant|publication", "nouveau|publication"), lignes("ALIMENT_BIBLIO_REFS"))
        assertEquals(listOf("BENAZEPRIL|Benazepril|mg|BUmg|OTHER"), lignes("CUSTOM_NUTRIENTS"))
    }

    @Test
    fun importDomaine_fusion_conserveLesAutresValeurs() = runTest {
        semerExistant()
        db.biblioRefDao().insertBiblioRef(PUBLICATION.toEntity())

        depot.importFoodsDomain(alimentsDomaine, mergeNutrients = true)

        assertEquals(
            listOf("existant|LIPIDE|5.0", "existant|PROTEINE|12.0") + VALEURS_NOUVEAU_DOMAINE,
            lignes("NUTRIENT_VALUES")
        )
        assertEquals(
            listOf("existant|CHAT|300.0", "existant|CHIEN|350.0", "nouveau|CHIEN|350.0"), lignes("ENERGY_PER_SPECIES")
        )
    }

    @Test
    fun enregistrement_creationPuisModification_lignesEcrites() = runTest {
        db.biblioRefDao().insertBiblioRef(PUBLICATION.toEntity())
        depot.insertFood(alimentsDomaine.first())

        assertEquals(listOf(LIGNE_NOUVEAU_DOMAINE), lignes("FOOD"))
        assertEquals(VALEURS_NOUVEAU_DOMAINE, lignes("NUTRIENT_VALUES"))
        assertEquals(
            listOf("nouveau|CHIEN", "nouveau|Licorne"), lignes("ESPECES_ALIMENTS").map { it.substringAfter("|") }
        )
        assertEquals(listOf("nouveau|publication"), lignes("ALIMENT_BIBLIO_REFS"))
        assertEquals(listOf("nouveau|CHIEN|350.0"), lignes("ENERGY_PER_SPECIES"))
        assertEquals(listOf("BENAZEPRIL|Benazepril|mg|BUmg|OTHER"), lignes("CUSTOM_NUTRIENTS"))

        depot.updateFood(
            AlimentEv(
                uuid = "nouveau", nom = "Modifié", especes = mutableListOf("CHAT"),
                energieParEspece = mapOf("CHAT" to 200.0)
            )
                .apply { setNutrient(NutrientMain.CENDRE, 0.0) }
        )

        assertEquals(listOf(LIGNE_MODIFIEE), lignes("FOOD"))
        assertEquals(listOf("nouveau|CENDRE|0.0"), lignes("NUTRIENT_VALUES"))
        assertEquals(listOf("nouveau|CHAT"), lignes("ESPECES_ALIMENTS").map { it.substringAfter("|") })
        assertEquals(emptyList(), lignes("ALIMENT_BIBLIO_REFS"))
        assertEquals(listOf("nouveau|CHAT|200.0"), lignes("ENERGY_PER_SPECIES"))
    }

    @Test
    fun modification_dUnAlimentAbsent_echoue() = runTest {
        assertFailsWith<Exception> { depot.updateFood(AlimentEv(uuid = "absent", nom = "Absent")) }
        assertEquals(emptyList(), lignes("FOOD"))
    }

    /** Un aliment sur vingt de la base livrée : relu tel qu'il a été importé, par chaque voie de lecture. */
    @Test
    fun baseLivree_relueTelleQuImportee() = runTest {
        val attendus = DonneesInitiales.lire().foods.filterIndexed { i, _ -> i % 20 == 0 }
            .map { it.toDomain() }.associateBy { it.uuid }

        val bilan = depot.importFoodsDomain(attendus.values.toList())

        verifierBilan(bilan, nouveaux = attendus.size, modifies = 0, erreurs = 0, total = attendus.size)
        val relus = depot.getAllFoods()
        assertEquals(attendus.keys, relus.map { it.uuid }.toSet())
        relus.forEach { assertMemeAliment(attendus.getValue(it.uuid), it) }
        assertEquals(relus.associateBy { it.uuid }, depot.getFoodsByUuids(attendus.keys.toList()))
        relus.take(20).forEach {
            assertEquals(it, depot.getFood(it.uuid))
            assertEquals(it, depot.getFoodById(it.uuid))
        }
        assertEquals(
            relus.map {
                listOf(it.uuid, it.nom, it.brand, it.group, it.typeAliment, it.especes, it.indicat, it.deprecated)
            },
            depot.getAllFoodsLight().map {
                listOf(it.uuid, it.nom, it.brand, it.group, it.typeAliment, it.especes, it.indicat, it.deprecated)
            }
        )
    }

    private fun assertMemeAliment(attendu: AlimentEv, relu: AlimentEv) {
        assertEquals(
            attendu.copy(
                valMap = mutableMapOf(), group = attendu.group ?: GroupAlim.entries.first(),
                typeAliment = attendu.typeAliment ?: FoodKind.entries.first(), rationUUID = "",
                biblioRefs = emptyList(),
                nom = attendu.nom.orEmpty(), brand = attendu.brand.orEmpty(), gamme = attendu.gamme.orEmpty(),
                ingredients = attendu.ingredients.orEmpty(), categPrice = attendu.categPrice.orEmpty(),
                price = attendu.price ?: 0.0,
                quantInt = attendu.quantInt ?: 0.0, dataB = attendu.dataB.orEmpty(), cont = attendu.cont ?: ContEnum.NO
            ),
            relu.copy(valMap = mutableMapOf(), biblioRefs = emptyList())
        )
        assertEquals(
            attendu.valMap.filterValues { it.value >= 0.0 }.entries.associate { it.key.label to it.value.value },
            relu.valMap.entries.associate { it.key.label to it.value.value }
        )
        assertTrue(relu.valMap.all { (nutriment, quantite) -> quantite.nut == nutriment.label })
    }

    private companion object {
        val PUBLICATION =
            BiblioRef(uuid = "publication", firstAuthor = "Dupont", year = 2020, completeRef = "Dupont 2020")

        /** L'import JSON remplace la fiche « existant » sauf `name`, sa date et son image. */
        val LIGNES_JSON = listOf(
            """existant|3|1|Blé|3.0|i|||CAN|0|5.0|7|2020|Après|1|1|1|null|null|["CHEVAL"]|[]|""" +
                "Avant|9.0|2024-01-01|avant.png",
            "minimal|0|0||0.0|i|||NO|0|0.0|1|||0|1|6|null|null|[]|[]||0.0||",
            """nouveau|6|1|Maïs|1.2|b|M|G|CAN|0|4.0|1||Croquettes|1|0|VF24|null|null|["CHIEN","CHAT","Licorne"]|""" +
                """["OBES","URO","AUTRE"]|Croquettes|0.0|2026-01-02|n.png"""
        )
        val VALEURS_NOUVEAU_JSON = listOf(
            "nouveau|CAL|1.5",
            "nouveau|CENDRE|-1.0",
            "nouveau|LIPIDE|0.0",
            "nouveau|PROTEINE|25.5",
            "nouveau|VITA|3000.0"
        )

        const val LIGNE_NOUVEAU_DOMAINE =
            "nouveau|6|1|Maïs|1.2|b|M|G|CAN|0|4.0|1||Domaine nouveau|1|0|VF24|null|null|CHIEN,Licorne|OBES,AUTRE|" +
                "Domaine nouveau|4.0|2026-01-02|n.png"
        val LIGNES_DOMAINE = listOf(
            "existant|6|1|Maïs|1.2|b|M|G|CAN|0|4.0|1||Domaine existant|1|1|VF24|null|null|CHIEN,Licorne|OBES,AUTRE|" +
                "Domaine existant|4.0|2026-01-02|n.png",
            "minimal|0|0||0.0||||NO|0|0.0|1|||0|0||null|null|null|null|null|0.0|null|null",
            LIGNE_NOUVEAU_DOMAINE
        )
        val VALEURS_NOUVEAU_DOMAINE = listOf(
            "nouveau|BENAZEPRIL|7.0",
            "nouveau|LIPIDE|0.0",
            "nouveau|O3|1.5",
            "nouveau|PROTEINE|25.5",
            "nouveau|VITA|3000.0"
        )
        const val LIGNE_MODIFIEE =
            "nouveau|0|0||0.0||||NO|0|0.0|1||Modifié|0|0||null|null|CHAT|null|Modifié|0.0|null|null"
    }
}
