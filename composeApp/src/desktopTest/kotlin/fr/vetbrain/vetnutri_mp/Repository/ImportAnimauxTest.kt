package fr.vetbrain.vetnutri_mp.Repository

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentEvJson
import fr.vetbrain.vetnutri_mp.Data.AlimentRationJson
import fr.vetbrain.vetnutri_mp.Data.AnimalEvJson
import fr.vetbrain.vetnutri_mp.Data.ConsultationEvJson
import fr.vetbrain.vetnutri_mp.Data.ListConsultEvJson
import fr.vetbrain.vetnutri_mp.Data.ParametresTypeTroupeau
import fr.vetbrain.vetnutri_mp.Data.RationJson
import fr.vetbrain.vetnutri_mp.Data.SupplementalvariablePJson
import fr.vetbrain.vetnutri_mp.Data.TypeAnimalTroupeau
import fr.vetbrain.vetnutri_mp.Data.WeightDateJson
import fr.vetbrain.vetnutri_mp.DataBase.AppDatabase
import fr.vetbrain.vetnutri_mp.DataBase.LecteurLignesRoom
import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import fr.vetbrain.vetnutri_mp.Export.RichTextContent
import fr.vetbrain.vetnutri_mp.Export.TextBlock
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

/** Import d'animaux de l'ancien format JSON : lignes écrites pour un nouvel animal, puis lors d'un second import. */
class ImportAnimauxTest {

    private val db = Room.inMemoryDatabaseBuilder<AppDatabase>().setDriver(BundledSQLiteDriver()).build()
    private val animaux = DatabaseAnimalRepository(db.animalDao(), db.foodDao(), db.nutrientValueDao())

    @AfterTest
    fun fermer() = db.close()

    private suspend fun lignes(table: String): List<String> =
        LecteurLignesRoom(db).readRows(table).map { it.values.joinToString("|") }

    private fun ligneRation(uuid: String, aliment: String) = AlimentRationJson(
        UUID = uuid, UUIDunif = aliment, quantite = 120.0, prop = 1.0,
        alime = AlimentEvJson(
            UUID = aliment, nom = "Aliment $aliment", group = "AutreCereal", foodKind = "COMPLET", espece = 0,
            marque = "M"
        )
    )

    private fun consultation(uuid: String) = ConsultationEvJson(
        UUID = uuid, date = LocalDate(2026, 3, 10), objet = "Obésité", observation = "Obs", CRendu = "CR", Poids = 32.0,
        PoidsIdeal = 27.0, Boisson = 1.0, bcs = "7", k1value = 0.8,
        svp = listOf(SupplementalvariablePJson("AdultWeight", 30.0), SupplementalvariablePJson("Inconnue", 1.0)),
        rationList = mapOf(
            "x" to RationJson(
                "ration-$uuid", "Ration", listOf(ligneRation("a1-$uuid", "connu"), ligneRation("a2-$uuid", "absent")),
                true
            )
        )
    )

    private val chien = AnimalEvJson(
        UUID = "chien", nom = "Rex", id = "12", sex = 1, espece = "0", nomProprio = "M. Martin",
        dateNaiss = LocalDate(2019, 4, 2),
        race = "Labrador", resume = "Surpoids", listWeight = listOf(WeightDateJson("p1", LocalDate(2026, 1, 10), 34.5)),
        consultations = listOf(consultation("c1"))
    )
    private val licorne = AnimalEvJson(
        UUID = "licorne", nom = "Lico", espece = " Licorne ", list = ListConsultEvJson(listOf(consultation("c2")))
    )

    @Test
    fun import_puisReimport_remplaceLesRelations() = runTest {
        DatabaseFoodRepository(db.foodDao(), db.nutrientValueDao()).insertFood(AlimentEv(uuid = "connu", nom = "Connu"))

        assertEquals(AnimalImportResult(2, 0, 0, 2, 1), animaux.importAnimals(listOf(chien, licorne)))

        assertEquals(ANIMAUX, lignes("ANIMALS"))
        assertEquals(listOf("p1|chien|2026-01-10|34.5"), lignes("WEIGHT"))
        assertEquals(CONSULTATIONS, lignes("CONSULTATIONS"))
        assertEquals(listOf("c1|0|30.0", "c2|0|30.0"), lignes("SUPPLEMENTAL_VARIABLES"))
        assertEquals(RATIONS, lignes("RATIONS"))
        assertEquals(ALIMENTS, lignes("ALIMENTS"))
        assertEquals(FICHES, lignes("FOOD"))

        val sansRation = consultation("c3").copy(rationList = emptyMap())
        val modifie = chien.copy(nom = "Rexy", listWeight = emptyList(), consultations = listOf(sansRation))
        assertEquals(AnimalImportResult(1, 0, 0, 2, 0), animaux.importAnimals(listOf(modifie)))
        assertEquals("Rexy", animaux.getAnimalById("chien")?.nom)
        assertEquals(emptyList(), lignes("WEIGHT"))
        assertEquals(
            listOf("c2|licorne", "c3|chien"),
            lignes("CONSULTATIONS").map { it.split("|").take(2).joinToString("|") }
        )
        assertEquals(listOf("ration-c2"), lignes("RATIONS").map { it.substringBefore("|") })
    }

    @Test
    fun import_reprendExamenTroupeauMotsClesEtOrdonnance() = runTest {
        val types = listOf(TypeAnimalTroupeau(id = "t1", nom = "Laitières", nombre = 40, poids = 650.0))
        val parametres = listOf(ParametresTypeTroupeau(typeId = "t1", nombre = 38, k = 1.1))
        val section = HtmlSection("s1", "Eau", RichTextContent(listOf(TextBlock.RawHtml("b1", "<p>À volonté</p>"))))
        val source = consultation("c1").copy(
            rationList = emptyMap(), keywords = listOf("m1", "m2"), prescriptionAnamnese = "A",
            prescriptionExamenClinique = "E", prescriptionFacteurNutritionnelClef = "F",
            prescriptionAdditionalText = "T",
            prescriptionSelectedConseilIds = listOf("cs"), prescriptionLocalHtmlSections = listOf(section),
            prescriptionSelectedRationIds = listOf("r"), herdParameters = parametres
        )
        val fichier = chien.copy(
            jsonbinId = "bin", exam = true, examStudentId = "etudiant", examStudentNumber = "42",
            examExerciseId = "exo",
            consultations = listOf(source), herdTypes = types
        )
        animaux.importAnimals(listOf(fichier))
        val enMemoire = InMemoryAnimalRepository().apply { importAnimals(listOf(fichier)) }

        listOf(animaux, enMemoire).forEach { depot ->
            val animal = assertNotNull(depot.getAnimalById("chien"))
            assertEquals("bin", animal.jsonbinId)
            assertTrue(animal.exam)
            assertEquals(
                listOf("etudiant", "42", "exo"),
                listOf(animal.examStudentId, animal.examStudentNumber, animal.examExerciseId)
            )
            assertEquals(types, animal.typesTroupeau?.toList())
        }

        val relue = DatabaseConsultationRepository(db.consultationDao(), animaux.getFoodRepository())
            .getConsultationsForAnimal("chien").single()
        assertEquals(source.keywords, relue.keywordIds.toList())
        assertEquals(
            listOf("A", "E", "F", "T"),
            with(relue) {
                listOf(
                    prescriptionAnamnese, prescriptionExamenClinique, prescriptionFacteurNutritionnelClef,
                    prescriptionAdditionalText
                )
            }
        )
        assertEquals(listOf("cs"), relue.prescriptionSelectedConseilIds.toList())
        assertEquals(listOf(section), relue.prescriptionLocalHtmlSections.toList())
        assertEquals(listOf("r"), relue.prescriptionSelectedRationIds.toList())
        assertEquals(parametres, relue.parametresTroupeau.toList())
    }

    private companion object {
        val ANIMAUX = listOf(
            "chien|Rex|0|12|1|DOG|M. Martin|2019-04-02|Labrador|Surpoids|null|0|null|null|null|null",
            "licorne|Lico|0||0|Licorne||2023-01-01|||null|0|null|null|null|null"
        )
        val CONSULTATIONS = listOf(
            "c1|chien|2026-03-10|Obésité|Obs|CR|32.0|27.0|1.0|20.0||7||0.8||1.0||1.0||1.0||1.0|" +
                "0|0.0|0|0|3|null|||1.0|||||[]|[]|[]|STANDARD|null|null|null",
            "c2|licorne|2026-03-10|Obésité|Obs|CR|32.0|27.0|1.0|20.0||7||0.8||1.0||1.0||1.0||1.0|" +
                "0|0.0|0|0|3|null|||1.0|||||[]|[]|[]|STANDARD|null|null|null"
        )
        val RATIONS = listOf(
            "ration-c1|c1|Ration|1.0|1|1||0||0|null|null|null",
            "ration-c2|c2|Ration|1.0|1|1||0||0|null|null|null"
        )
        val ALIMENTS = listOf(
            "a1-c1|connu|ration-c1|120.0|0",
            "a1-c2|connu|ration-c2|120.0|0",
            "a2-c1|absent|ration-c1|120.0|0",
            "a2-c2|absent|ration-c2|120.0|0"
        )
        // Un aliment que la base n'a pas reçoit une fiche minimale, sans quoi sa ligne de ration serait perdue
        val FICHES = listOf(
            "absent|0|0||0.0|i|M||NO|0|0.0|1||Aliment absent|1|0|6|null||[]|[]|Aliment absent|0.0||",
            "connu|0|0||0.0||||NO|0|0.0|1||Connu|0|0||null|null|null|null|Connu|0.0|null|null"
        )
    }
}
