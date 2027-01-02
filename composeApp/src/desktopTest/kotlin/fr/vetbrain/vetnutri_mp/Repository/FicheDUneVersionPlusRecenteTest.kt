package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AnimalApi
import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.EquationApi
import fr.vetbrain.vetnutri_mp.Data.FoodApi
import fr.vetbrain.vetnutri_mp.Data.ReferenceEvApi
import fr.vetbrain.vetnutri_mp.Data.ReferenceNutrientApi
import fr.vetbrain.vetnutri_mp.Data.TypeAnimalTroupeau
import fr.vetbrain.vetnutri_mp.Data.jsonEchange
import fr.vetbrain.vetnutri_mp.Data.texteBesoinsNonCalcules
import fr.vetbrain.vetnutri_mp.Data.toApi
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrientRegistry
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Utils.avecDepots
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Fiches écrites par une version plus récente : espèce, unité de seuil, niveau ou nutriment inconnus. Rien n'est lu
 * comme autre chose (un chien, un seuil par kg de poids), et rien n'est perdu à l'enregistrement ni à l'export.
 */
class FicheDUneVersionPlusRecenteTest {
    private val perso = "ESSAILIGNINE"

    @AfterTest
    fun oublier() {
        CustomNutrientRegistry.removeByLabel(perso)
    }

    private val seuils = listOf(
        ReferenceNutrientApi("PROTEINE", "OPTIMIN", 40.0, UnitReqEnum.PERKCAL.id),
        ReferenceNutrientApi("CAL", "OPTIMIN", 5.7, 98), // unité inconnue
        ReferenceNutrientApi("PHOS", "RECOMMANDE", 3.0, UnitReqEnum.PERKCAL.id), // niveau inconnu
        ReferenceNutrientApi("NUTRIMENTFUTUR", "MIN", 62.5, UnitReqEnum.PERKCAL.id),
        ReferenceNutrientApi(perso, "MIN", 1.5, UnitReqEnum.PERKCAL.id)
    )
    private val animal = AnimalApi(
        "a", "Serge", false, sexId = 0, specieId = "LAMA", ownerName = "", breed = "", summary = ""
    )
    private val fichier = ApiEnvelope(
        version = "2.0.0", generatedAtEpochMs = 0,
        animals = listOf(
            animal,
            animal.copy(
                uuid = "t", name = "Troupeau",
                herdTypes = listOf(TypeAnimalTroupeau("g", "Adultes", nombre = 4, poids = 90.0, espece = "LAMA"))
            )
        ),
        foods = listOf(
            FoodApi(
                uuid = "f", name = "Foin", species = listOf("CHIEN", "LAMA"),
                nutrients = mapOf("PROTEINE" to 9.0, "NUTRIMENTFUTUR" to 5.0)
            )
        ),
        equations = listOf(
            EquationApi("e", "BEE lama", "LAMA", "BEE", null, "84*BW^0.75", emptyList(), false),
            EquationApi("n", "Besoin futur", "LAMA", "NEED", "NUTRIMENTFUTUR", "2*BW", emptyList(), false)
        ),
        biblioRefs = listOf(BiblioRef(uuid = "default-biblio").toApi()),
        references = listOf(
            ReferenceEvApi(
                "r", "Lama adulte", espece = "LAMA", stadePhysio = "ADULTE", equationBEE = "e",
                equationsNut = listOf("n"), nutrients = seuils
            )
        )
    )

    private fun declarerPerso() = CustomNutrientRegistry.register(CustomNutrient("Essai", perso, "g", UnitEnum.BUg))

    /** Importe le fichier ; le journal d'une erreur éventuelle figure dans le message d'échec. */
    private suspend fun importer(d: RoomRepositories) {
        val journal = mutableListOf<String>()
        val suivi = ExportImportRepository.ImportProgressListener({}, { journal += it })
        val bilan = d.exportImportRepository.importAll(fichier, suivi)
        assertEquals(0, bilan.errorCount, journal.joinToString("\n"))
    }

    private suspend fun exporter(d: RoomRepositories) =
        jsonEchange.decodeFromString(ApiEnvelope.serializer(), d.exportImportRepository.exportAll())

    private fun verifier(export: ApiEnvelope, quand: String) {
        assertEquals(listOf("LAMA", "LAMA"), export.animals.map { it.specieId }, quand)
        assertEquals("LAMA", export.animals.first { it.uuid == "t" }.herdTypes?.single()?.espece, quand)
        assertEquals(listOf("CHIEN", "LAMA"), export.foods.single().species.sorted(), quand)
        assertEquals(setOf("e" to "LAMA", "n" to "LAMA"), export.equations.map { it.uuid to it.specie }.toSet(), quand)
        assertEquals("NUTRIMENTFUTUR", export.equations.first { it.uuid == "n" }.nutrient, quand)
        val r = export.references.single()
        assertEquals("LAMA", r.espece, quand)
        fun valeurs(l: List<ReferenceNutrientApi>) =
            l.map { listOf(it.nutrientLabel, it.reflevel, it.quantity, it.uniteReqId) }.toSet()
        assertEquals(valeurs(seuils), valeurs(r.nutrients), quand)
    }

    @Test
    fun importeeEnregistreeEtExporteeSansRienPerdreNiChanger() = avecDepots { d, _ ->
        declarerPerso()
        importer(d)
        verifier(exporter(d), "après l'import")

        // Chaque fiche rouverte puis enregistrée par cette version
        listOf("a", "t").forEach {
            val fiche = assertNotNull(d.animalRepository.getAnimalById(it))
            d.animalRepository.updateAnimal(fiche.copy(summary = "vu"))
        }
        d.equationRepository.getAllEquations().forEach { d.equationRepository.saveEquation(it) }
        val referentiel = assertNotNull(d.referenceRepository.getReferenceEvById("r"))
        d.referenceRepository.updateReferenceEv(referentiel.deepCopy().apply { description = "vu" })
        d.foodRepository.updateFood(assertNotNull(d.foodRepository.getFoodById("f")).copy(brand = "vu"))
        val apres = exporter(d)
        assertEquals("vu", apres.references.single().description)
        assertTrue(apres.animals.all { it.summary == "vu" })
        verifier(apres, "après l'enregistrement")
    }

    @Test
    fun jamaisUnChienNiUnSeuilParKgDePoids() = avecDepots { d, _ ->
        declarerPerso()
        importer(d)
        assertEquals(Espece.INCONNUE, d.animalRepository.getAnimalById("a")?.getEspece())
        assertEquals(Espece.INCONNUE, d.equationRepository.getEquationById("e")?.specie)
        val r = assertNotNull(d.referenceRepository.getReferenceEvById("r"))
        assertEquals(Espece.INCONNUE, r.espece)
        assertNull(r.obtenirNutrimentRef(NutrientMacro.CAL, Reflevel.OPTIMIN), "unité inconnue : pas de seuil")
        assertEquals(40.0, r.obtenirNutrimentRef(NutrientMain.PROTEINE, Reflevel.OPTIMIN)?.quantite)
        val nutrimentPerso = assertNotNull(CustomNutrientRegistry.getByLabel(perso))
        assertEquals(1.5, r.obtenirNutrimentRef(nutrimentPerso, Reflevel.MIN)?.quantite)
        assertEquals(setOf("CAL", "PHOS", "NUTRIMENTFUTUR"), r.seuilsNonReconnus.map { it.nutrientCode }.toSet())
        // L'analyse le dit, avec le nom du nutriment inconnu
        assertTrue("NUTRIMENTFUTUR" in assertNotNull(listOf(r).texteBesoinsNonCalcules()))
        // Un nutriment inconnu d'un aliment n'est attribué à aucun autre
        val aliment = assertNotNull(d.foodRepository.getFoodById("f"))
        assertEquals(setOf("PROTEINE"), aliment.valMap.keys.map { it.label }.toSet())
    }

    /** Un seuil saisi pour le même nutriment et le même niveau remplace celui qui n'était pas lu. */
    @Test
    fun unSeuilSaisiRemplaceCeluiQuiNEtaitPasReconnu() = avecDepots { d, _ ->
        importer(d)
        val r = assertNotNull(d.referenceRepository.getReferenceEvById("r")).deepCopy()
        r.definirNutriment(1.2, NutrientMacro.CAL, Reflevel.OPTIMIN, UnitReqEnum.PERKCAL, BiblioRef())
        d.referenceRepository.updateReferenceEv(r)
        val lu = exporter(d).references.single().nutrients.filter { it.nutrientLabel == "CAL" }
        assertEquals(listOf(1.2 to UnitReqEnum.PERKCAL.id), lu.map { it.quantity to it.uniteReqId })
    }
}
