package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.DonneesInitiales
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.FoodApi
import fr.vetbrain.vetnutri_mp.Data.ParametresTypeTroupeau
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.SupplementalvariableP
import fr.vetbrain.vetnutri_mp.Data.TypeAnimalTroupeau
import fr.vetbrain.vetnutri_mp.Data.WeightDate
import fr.vetbrain.vetnutri_mp.Data.jsonEchange
import fr.vetbrain.vetnutri_mp.Data.toApi
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository.ExportSelectionOptions
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Sauvegarde complète puis restauration sur une base vide (Room réelle) : le second export doit être identique au
 * premier. Données : le jeu initial livré (aliments, référentiels, équations, bibliographie, recettes, conseils,
 * mots-clés) et deux animaux types (individu avec plan évolutif, troupeau).
 */
class ExportImportRoundTripTest {
    private val bases = mutableListOf<BaseDeTest>()
    private val init by lazy { DonneesInitiales.lire() }

    @AfterTest
    fun fermer() = bases.forEach { it.close() }

    private fun nouvelleBase() = RoomRepositories(BaseDeTest().also { bases += it }.db)

    /** Base avec les données livrées et les deux animaux types. */
    private suspend fun baseRemplie() = nouvelleBase().also {
        it.exportImportRepository.importAll(init).requireComplete()
        ajouterAnimauxTypes(it)
    }

    private fun normaliser(e: JsonElement): JsonElement = when (e) {
        is JsonObject ->
            JsonObject(e.filterKeys { it != "generatedAtEpochMs" }.mapValues { normaliser(it.value) }.toSortedMap())
        is JsonArray -> JsonArray(e.map(::normaliser).sortedBy { it.toString() })
        else -> e
    }

    /** Premières différences, chemin par chemin, pour un message d'échec lisible. */
    private fun differences(
        a: JsonElement, b: JsonElement, chemin: String = "", sortie: MutableList<String> = mutableListOf()
    ): List<String> {
        if (sortie.size >= 15 || a == b) return sortie
        when {
            a is JsonObject && b is JsonObject -> (a.keys + b.keys).forEach { k ->
                val va = a[k]
                val vb = b[k]
                if (va == null || vb == null) sortie += "$chemin.$k : ${va ?: "absent"} → ${vb ?: "absent"}"
                else differences(va, vb, "$chemin.$k", sortie)
            }
            a is JsonArray && b is JsonArray && a.size == b.size ->
                a.indices.forEach { i -> differences(a[i], b[i], "$chemin[$i]", sortie) }
            a is JsonArray && b is JsonArray -> sortie += "$chemin : ${a.size} éléments → ${b.size}"
            else -> sortie += "$chemin : ${a.toString().take(200)} → ${b.toString().take(200)}"
        }
        return sortie
    }

    /**
     * Mêmes données, quels que soient l'ordre de lecture en base et la date d'export. Les aliments se comparent un à un :
     * les arbres JSON des deux bases entières ne tiennent pas dans la mémoire que Gradle donne aux tests.
     */
    private fun verifierIdentiques(avant: ApiEnvelope, apres: ApiEnvelope) {
        fun <T> verifier(serializer: KSerializer<T>, avant: T, apres: T) {
            val a = normaliser(jsonEchange.encodeToJsonElement(serializer, avant))
            val b = normaliser(jsonEchange.encodeToJsonElement(serializer, apres))
            if (a != b) fail("Différences :\n" + differences(a, b).joinToString("\n"))
        }
        verifier(ApiEnvelope.serializer(), avant.copy(foods = emptyList()), apres.copy(foods = emptyList()))
        assertEquals(avant.foods.size, apres.foods.size)
        val paires = avant.foods.sortedBy { it.uuid } zip apres.foods.sortedBy { it.uuid }
        paires.forEach { (a, b) -> verifier(FoodApi.serializer(), a, b) }
    }

    private fun ligne(uuid: String, ration: String, aliment: String, quantite: Double, cible: Int? = null) =
        AlimentRation(
            uuid = uuid, uuidUnif = aliment, quantite = quantite, refAlimUnif = aliment, refRation = ration,
            refTarget = cible
        )

    private suspend fun ajouterAnimauxTypes(depots: RoomRepositories) {
        val aliments = init.foods.take(3).map { it.uuid }
        val referentiel = init.references.first { !it.maladie }.uuid
        depots.animalRepository.saveAnimal(
            AnimalEv(
                uuid = "chien-rex", nom = "Rex", ownerName = "M. Martin", race = "Labrador",
                birthdate = LocalDate(2019, 4, 2), summary = "Surpoids",
                weightHistory = mutableListOf(
                    WeightDate(uuid = "p1", refAnimal = "chien-rex", date = LocalDate(2026, 1, 10), value = 34.5),
                    WeightDate(uuid = "p2", refAnimal = "chien-rex", date = LocalDate(2026, 3, 10), value = 32.0)
                )
            )
        )
        val principale = Ration(
            uuid = "r-principale", idConsult = "c-rex", name = "Ration actuelle", actual = true,
            description = "Croquettes et légumes",
            alimentMutableList = mutableListOf(
                ligne("ar1", "r-principale", aliments[0], 320.0), ligne("ar2", "r-principale", aliments[1], 80.0, 2)
            )
        )
        val etape = Ration(
            uuid = "r-etape", idConsult = "c-rex", name = "Étape 30 kg", number = 2, etapeEvolutive = true,
            poids = 30.0, refRationParente = "r-principale", nomLibre = "Amaigrissement",
            suppVarp = mutableListOf(SupplementalvariableP(VariableKind.AdultWeight, 30.0)),
            alimentMutableList = mutableListOf(ligne("ar3", "r-etape", aliments[2], 250.0))
        )
        depots.consultationRepository.saveConsultation(
            ConsultationEv(
                uuid = "c-rex", idAnim = "chien-rex", date = LocalDate(2026, 3, 10), objectConsult = "Obésité",
                observation = "NEC 7/9", cRendu = "Plan d'amaigrissement", weight = 32.0, idealWeight = 27.0,
                BCS = 7, k1Value = 0.8, k2Value = 1.0, coefficientAjustement = 0.9,
                suppVarp = mutableListOf(SupplementalvariableP(VariableKind.AdultWeight, 28.0)),
                referenceGeneraleId = referentiel,
                referencesMaladies = listOfNotNull(init.references.firstOrNull { it.maladie }?.uuid).toMutableList(),
                keywordIds = mutableListOf(init.consultationKeywords.first().uuid),
                prescriptionAnamnese = "Sédentaire",
                prescriptionSelectedConseilIds = mutableListOf(init.conseils.first().id),
                prescriptionSelectedRationIds = mutableListOf("r-principale"),
                rations = mutableListOf(principale, etape)
            )
        )

        depots.animalRepository.saveAnimal(
            AnimalEv(
                uuid = "troupeau-1", nom = "Élevage", ownerName = "GAEC",
                typesTroupeau = mutableListOf(
                    TypeAnimalTroupeau("g-adultes", "Adultes", nombre = 12, poids = 25.0, espece = "CHIEN", sexId = 1),
                    TypeAnimalTroupeau("g-chiots", "Chiots", nombre = 5, poids = 6.0, espece = "CHIEN")
                )
            )
        )
        depots.consultationRepository.saveConsultation(
            ConsultationEv(
                uuid = "c-troupeau", idAnim = "troupeau-1", date = LocalDate(2026, 2, 1),
                parametresTroupeau = mutableListOf(
                    ParametresTypeTroupeau(
                        "g-adultes", nombre = 12, poids = 26.0, referenceId = referentiel, k = 1.1, bcs = 5.0
                    ),
                    ParametresTypeTroupeau("g-chiots", nombre = 5, poids = 6.5, variables = mapOf("AW" to 25.0))
                ),
                rations = mutableListOf(
                    Ration(
                        uuid = "r-troupeau", idConsult = "c-troupeau", name = "Ration du chenil",
                        alimentMutableList = mutableListOf(ligne("ar4", "r-troupeau", aliments[0], 5200.0))
                    )
                )
            )
        )
    }

    @Test
    fun sauvegardePuisRestaurationSurBaseVide_aucuneDonneePerdue() = runTest {
        val sauvegarde = baseRemplie().exportImportRepository.exportAllEnvelope()
        assertEquals(init.foods.size, sauvegarde.foods.size)
        assertEquals(init.references.size, sauvegarde.references.size)
        assertEquals(2, sauvegarde.animals.size)
        assertTrue(sauvegarde.rations.size >= 3)
        // Chaque équation garde sa publication, y compris l'absence de publication
        assertTrue(init.equations.count { it.biblioRefId != null } > 5)
        fun publications(e: ApiEnvelope) = e.equations.associate { it.uuid to it.biblioRefId }
        assertEquals(publications(init), publications(sauvegarde))

        val restauree = nouvelleBase()
        val compte = restauree.exportImportRepository
            .importAll(jsonEchange.encodeToString(ApiEnvelope.serializer(), sauvegarde)).requireComplete()
        assertEquals(2, compte.animals)
        assertEquals(3, compte.rations)
        verifierIdentiques(sauvegarde, restauree.exportImportRepository.exportAllEnvelope())

        // Tout supprimer rend le nombre de fiches, compté par la base
        assertEquals(init.references.size, restauree.referenceRepository.clearAllReferences())
        assertEquals(0, restauree.referenceRepository.getReferencesCount())
        assertEquals(init.equations.size, restauree.equationRepository.clearAllEquations())
        assertEquals(2, restauree.animalRepository.clearAllAnimals())
        // Un aliment d'une recette reste ; les rations sont parties avec les animaux
        val utilises = init.recipes.flatMap { recette -> recette.aliments.map { it.foodId } }.toSet()
        assertEquals(init.foods.size - utilises.size, restauree.foodRepository.clearAllFoods())
        assertEquals(utilises, restauree.foodRepository.getAllFoodIds())
    }

    @Test
    fun equation_montreSaPublicationEtNeGardeJamaisUnLienMort() = runTest {
        val sansAliments = init.copy(foods = emptyList(), recipes = emptyList())
        val base = nouvelleBase()
        base.exportImportRepository.importAll(sansAliments).requireComplete()

        // La publication se lit aussi depuis un référentiel : c'est elle qu'un besoin calculé cite
        val cheval = base.referenceRepository.getAllReferenceEv().first { it.nom == "Horse Moderate maintenance" }
        assertEquals("Zeyner", cheval.equationDEcom?.bib?.firstAuthor)

        // Publication absente du fichier et de la base : l'équation arrive sans publication
        val equation = init.equations.first { it.biblioRefId != null }
        val seule = nouvelleBase()
        seule.exportImportRepository.importAll(
            sansAliments.copy(
                references = emptyList(), equations = listOf(equation.copy(biblioRefId = "publication-inconnue")),
                biblioRefs = init.biblioRefs.filter { it.uuid == "default-biblio" }
            )
        ).requireComplete()
        // Équation dont la publication a été supprimée de la base
        seule.equationRepository.saveEquation(
            Equation(
                uuid = "sans-publication", name = "Sans publication", equationScript = "BW", bib = BiblioRef(uuid = "")
            )
        )
        assertEquals(
            listOf(null, null), seule.exportImportRepository.exportAllEnvelope().equations.map { it.biblioRefId }
        )
    }

    @Test
    fun restaurationSurBaseDejaRemplie_neDoublePasLesDonnees() = runTest {
        val depot = baseRemplie().exportImportRepository
        val sauvegarde = depot.exportAllEnvelope()
        // Restauration au-dessus de la même base (cas courant : retour à une sauvegarde récente)
        depot.importAll(sauvegarde).requireComplete()
        verifierIdentiques(sauvegarde, depot.exportAllEnvelope())
    }

    @Test
    fun exportDUnAnimal_seRestaureSeulAvecCeQuIlUtilise() = runTest {
        val rex = ExportSelectionOptions(includeRations = true, animalIds = setOf("chien-rex"))
        val export = baseRemplie().exportImportRepository.exportWithSelectionEnvelope(rex)
        assertEquals(listOf("chien-rex"), export.animals.map { it.uuid })
        assertEquals(3, export.foods.size) // seulement les aliments de ses rations
        assertTrue(export.references.isNotEmpty())

        val cible = nouvelleBase()
        cible.exportImportRepository.importAll(export).requireComplete()
        val rations = assertNotNull(cible.consultationRepository.getConsultationById("c-rex")).rations
        assertEquals(
            mapOf("r-principale" to null, "r-etape" to "r-principale"),
            rations.associate { it.uuid to it.refRationParente }
        )
        assertEquals(3, cible.foodRepository.getAllFoods().size)
        verifierIdentiques(export, cible.exportImportRepository.exportWithSelectionEnvelope(rex))
    }

    @Test
    fun exportSelectif_lectureDesConsultationsEnEchec_echoueAuLieuDExporterSansElles() = runTest {
        val depots = nouvelleBase()
        depots.animalRepository.saveAnimal(AnimalEv(uuid = "a1", nom = "Rex"))
        val enPanne = object : ConsultationRepository by depots.consultationRepository {
            override suspend fun getConsultationsForAnimals(
                animalIds: Collection<String>
            ): Map<String, List<ConsultationEv>> = error("lecture impossible")
        }
        val export = ExportImportRepository(depots.animalRepository, consultationRepository = enPanne)
        assertFailsWith<IllegalStateException> {
            export.exportWithSelectionEnvelope(ExportSelectionOptions(animalIds = setOf("a1")))
        }
    }

    /**
     * Chien adulte > 25 kg, 200 g de Baby dog milk (fibre totale 0,5 %, cellulose absente) : cellulose approchée par
     * la fibre totale dans DEcom → 541,66 kcal/100 g, soit 1083,3 kcal. Les équations complémentaires relues en base
     * doivent garder leur nutriment.
     */
    @Test
    fun donneesInitiales_energieDUneRationAvecCelluloseApprochee() = runTest {
        val base = nouvelleBase()
        base.exportImportRepository.importAll(init).requireComplete()

        val reference =
            assertNotNull(base.referenceRepository.getReferenceEvById("105a39b1-c797-4b72-a4db-79035df1c19d"))
        assertEquals("Adulte >25kg", reference.nom)
        assertTrue(
            reference.equationsNut.any { it.nutrient?.label == "CELLULOSE" && it.equationScript == "FIBRETOT" }
        )
        val lait = assertNotNull(base.foodRepository.getFoodById("RC-23-002"))
        val energie = AlimentRation(aliment = lait, quantite = 200.0).getEnergie(reference, base.equationRepository)
        assertEquals(1083.31, energie, 0.01)
    }

    /** Un fichier écrit avant que les équations n'aient une publication n'efface pas celle déjà connue. */
    @Test
    fun ancienFichierSansPublication_garderCelleDeLaBase() = runTest {
        val depots = nouvelleBase()
        val equations = depots.equationRepository
        val nrc = BiblioRef(
            uuid = "nrc", firstAuthor = "National Research Council", year = 2006, completeRef = "Nutrient requirements"
        )
        val fichier = ApiEnvelope(
            version = "1", generatedAtEpochMs = 0, animals = emptyList(),
            biblioRefs = listOf(nrc.toApi(), BiblioRef(uuid = "default-biblio").toApi()),
            equations = listOf(Equation(uuid = "eq", name = "BEE", equationScript = "130*BW^0.75", bib = nrc).toApi())
        )
        depots.exportImportRepository.importAll(fichier).requireComplete()
        assertEquals("nrc", equations.getEquationById("eq")?.bib?.uuid)

        val ancien = fichier.copy(
            biblioRefs = emptyList(),
            equations = fichier.equations.map { it.copy(biblioRefId = null, script = "110*BW^0.75") }
        )
        depots.exportImportRepository.importAll(ancien).requireComplete()
        assertEquals(
            "nrc" to "110*BW^0.75", equations.getEquationById("eq")?.let { it.bib.uuid to it.equationScript }
        )
        // Une équation inconnue ici reste sans source
        depots.exportImportRepository
            .importAll(ancien.copy(equations = ancien.equations.map { it.copy(uuid = "eq2") })).requireComplete()
        assertNull(assertNotNull(equations.getEquationById("eq2")).toApi().biblioRefId)
    }
}
