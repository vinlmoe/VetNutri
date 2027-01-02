package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Data.AnimalApi
import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.EquationApi
import fr.vetbrain.vetnutri_mp.Data.FichierJson
import fr.vetbrain.vetnutri_mp.Data.jsonEchange
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Service.FileService
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import fr.vetbrain.vetnutri_mp.Utils.DossierPersonnelDeTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * Import d'un lot de copies JSON à la création d'une notation, de bout en bout : préparation, import dans une vraie
 * base Room (en mémoire), rattachement à l'examen et session d'import.
 */
class ImportLotJsonNotationTest {
    /** Le cache des sessions d'import est écrit sous le dossier personnel. */
    private val maison = DossierPersonnelDeTest()
    private val base = BaseDeTest()
    private val depots = RoomRepositories(base.db)
    private val vm = base.suivre(
        ExamGradingViewModel(depots.examGradingRepository, depots.exportImportRepository, FileService())
    )

    @AfterTest
    fun fermer() {
        base.close()
        maison.close()
    }

    private fun animal(uuid: String, examen: String? = null, exercice: String? = null, etudiant: String? = null) =
        AnimalApi(
            uuid = uuid, name = "Copie $uuid", isDead = false, sexId = 0, specieId = "CHIEN", ownerName = "",
            breed = "", summary = "", exam = examen != null, examStudentNumber = examen, examExerciseId = exercice,
            examStudentId = etudiant
        )

    private fun copie(animal: AnimalApi, vararg equations: EquationApi): String = jsonEchange.encodeToString(
        ApiEnvelope.serializer(),
        ApiEnvelope(
            version = "3", generatedAtEpochMs = 0, animals = listOf(animal), equations = equations.toList()
        )
    )

    /** Importe le lot dans l'exercice EX de l'examen NUT, et attend la fin de l'import. */
    private suspend fun importer(vararg fichiers: FichierJson) {
        val fini = CompletableDeferred<Unit>()
        vm.importerLotJson(fichiers.toList(), examId = "NUT", exerciseId = "EX", rattacher = true) {
            fini.complete(Unit)
        }
        withTimeout(30_000) { fini.await() }
    }

    @Test
    fun lotJson_importeRattacheEtJournalise() = runBlocking {
        val dejaRattachee = copie(animal("c2", "NUT", "EX", "22001"))
        importer(
            FichierJson("22042.json", copie(animal("c1"))), // sans examen : rattachée
            FichierJson("deja.json", "{\"record\": $dejaRattachee}"), // enveloppe de jsonbin
            FichierJson("autre.json", copie(animal("c3", "AUTRE", "EX9", "7"))), // autre examen : laissée
            FichierJson("faux.json", "pas du json")
        )

        val animaux = depots.animalRepository
        val c1 = assertNotNull(animaux.getAnimalById("c1"))
        assertEquals(listOf("NUT", "EX", "22042"), listOf(c1.examStudentNumber, c1.examExerciseId, c1.examStudentId))
        assertEquals("22001", animaux.getAnimalById("c2")?.examStudentId)
        assertEquals("AUTRE", animaux.getAnimalById("c3")?.examStudentNumber)

        val session = assertNotNull(vm.lastImportSession.value)
        assertEquals(3, session.successCount)
        assertEquals(1, session.errorCount)
        assertEquals("faux.json", session.entries.single { !it.success }.binId)
        // La session est aussi conservée dans l'historique de l'examen
        assertEquals(1, vm.importSessionHistory.value.size)
    }

    @Test
    fun lotJson_neReecritPasUneEquationDeLEnseignant() = runBlocking {
        val equations = depots.equationRepository
        suspend fun calcul(uuid: String) = equations.getEquationById(uuid)?.equationScript
        fun equation(uuid: String, script: String) = EquationApi(
            uuid = uuid, name = uuid, specie = "CHIEN", kind = "ENERGYNEED", nutrient = null, script = script,
            variables = emptyList(), ratio = false
        )
        // Référence bibliographique par défaut du catalogue (citée par les équations importées)
        val parDefaut = BiblioRef(uuid = "default-biblio")
        depots.biblioRefRepository.insertBiblioRef(parDefaut)
        equations.saveEquation(
            Equation(uuid = "eq-bee", name = "BEE", equationScript = "130*BW^0.75", bib = parDefaut)
        )
        assertEquals("130*BW^0.75", calcul("eq-bee"))

        // Une copie reprend son identifiant avec un autre calcul, et apporte une équation inconnue
        val pirate = copie(animal("c9"), equation("eq-bee", "1"), equation("eq-neuve", "2*BW"))
        importer(FichierJson("pirate.json", pirate))

        assertNotNull(depots.animalRepository.getAnimalById("c9"))
        assertEquals("130*BW^0.75", calcul("eq-bee"), "équation connue : citée, jamais réécrite")
        assertEquals("2*BW", calcul("eq-neuve"))
    }
}
