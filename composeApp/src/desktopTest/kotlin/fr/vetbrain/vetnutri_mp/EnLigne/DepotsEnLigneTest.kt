package fr.vetbrain.vetnutri_mp.EnLigne

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationApi
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.FoodApi
import fr.vetbrain.vetnutri_mp.Data.RationItemApi
import fr.vetbrain.vetnutri_mp.Data.WeightDate
import fr.vetbrain.vetnutri_mp.Data.WeightEntryApi
import fr.vetbrain.vetnutri_mp.Data.estExportDeLApplication
import fr.vetbrain.vetnutri_mp.Data.ficheAnimal
import fr.vetbrain.vetnutri_mp.Data.ficheRation
import fr.vetbrain.vetnutri_mp.Data.fichier
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository.ExportSelectionOptions
import fr.vetbrain.vetnutri_mp.Service.FileService
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import fr.vetbrain.vetnutri_mp.Sync.CleSync
import fr.vetbrain.vetnutri_mp.Sync.FauxServeur
import fr.vetbrain.vetnutri_mp.Sync.FauxServeur.LigneCatalogue
import fr.vetbrain.vetnutri_mp.Sync.InfosServeur
import fr.vetbrain.vetnutri_mp.Sync.SyncException
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.ViewModel.EtatSessionWeb
import fr.vetbrain.vetnutri_mp.ViewModel.ExamGradingViewModel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Dépôts de la version web contre le faux serveur : connexion (double authentification), lecture
 * de l'espace en mémoire, enregistrement immédiat (création, modification sur la bonne version,
 * suppression), conflit, relecture comme après un rechargement de la page, et base partagée lue
 * dans l'instantané.
 */
class DepotsEnLigneTest {

    private val serveur = FauxServeur()

    private val calcium = NutrientResolver.AllNutrientResolver("Calcium")!!

    @BeforeTest
    @AfterTest
    fun nettoyer() = UserErrors.dismiss()

    private suspend fun page() = serveur.page()

    @Test
    fun connexionAvecDoubleAuthentification() = runBlocking {
        val api = serveur.conteneur().api
        val sansCode = assertFailsWith<ApiException> { api.connecter("admin@test.invalid", "secret") }
        assertEquals("totp_required", sansCode.code)
        val profil = api.connecter("admin@test.invalid", "secret", "123456")
        assertEquals(serveur.espace, profil.workspaces.single().id)
        // Session reprise (rechargement de la page) : le profil se relit sans nouvelle connexion.
        assertEquals("csrf-1", api.profil().csrfToken)
    }

    @Test
    fun parcoursDeSession() = runBlocking<Unit> {
        val c = serveur.conteneur()
        val session = c.session()
        session.demarrer()
        session.attendreEtat<EtatSessionWeb.Connexion>()
        session.connecter("admin@test.invalid", "secret", "")
        session.attendreEtat<EtatSessionWeb.Connexion> { it.totpDemande }
        session.connecter("admin@test.invalid", "secret", "000000")
        session.attendreEtat<EtatSessionWeb.Connexion> { it.erreur != null }
        session.connecter("admin@test.invalid", "secret", "123456")
        // Un seul espace : ouvert directement, données lues.
        session.attendreEtat<EtatSessionWeb.EspaceOuvert>()
        assertEquals(serveur.espace, c.magasin.espace)

        // L'espace ouvert sert les dépôts de l'application : un animal, une consultation, une pesée.
        val animal = AnimalEv(nom = "Rex")
        c.animaux.saveAnimal(animal)
        c.consultations.saveConsultation(
            ConsultationEv(idAnim = animal.uuid, objectConsult = "Contrôle", weight = 12.5, BCS = 5)
        )
        assertEquals(12.5, c.consultations.getConsultationsForAnimal(animal.uuid).single().weight)
        val fiche = c.animal(animal.uuid)
        fiche.weightHistory += WeightDate(refAnimal = animal.uuid, date = LocalDate(2026, 12, 13), value = 12.4)
        c.animaux.saveAnimal(fiche)
        assertEquals(1, serveur.vivantes("WEIGHT").size)
        session.deconnecter()
        session.attendreEtat<EtatSessionWeb.Connexion>()
    }

    /** Code demandé pour le mauvais compte : retour à l'adresse et au mot de passe, sans recharger la page. */
    @Test
    fun codeDemande_changerDeCompte() = runBlocking<Unit> {
        val session = serveur.conteneur().session()
        session.demarrer()
        session.attendreEtat<EtatSessionWeb.Connexion>()
        session.connecter("", "", "")
        session.attendreEtat<EtatSessionWeb.Connexion> { it.erreur != null }
        session.connecter("admin@test.invalid", "secret", "")
        session.attendreEtat<EtatSessionWeb.Connexion> { it.totpDemande }
        session.changerDeCompte()
        assertEquals(EtatSessionWeb.Connexion(), session.etat.value)
    }

    @Test
    fun animalCreeEstReluParUneNouvellePage() = runBlocking {
        val c = page()
        val animal = AnimalEv(
            nom = "Rex", specieId = "CHIEN", race = "Labrador", ownerName = "M. Martin",
            birthdate = LocalDate(2020, 5, 1)
        )
        animal.weightHistory += WeightDate(refAnimal = animal.uuid, date = LocalDate(2026, 12, 1), value = 31.5)
        c.animaux.saveAnimal(animal)

        assertEquals("Rex", serveur.texte("ANIMALS", animal.uuid, "nom"))
        assertEquals(1, serveur.vivantes("WEIGHT").size)

        val autre = page()
        val relu = autre.animal(animal.uuid)
        assertEquals("Rex", relu.nom)
        assertEquals("Labrador", relu.race)
        assertEquals(LocalDate(2020, 5, 1), relu.birthdate)
        assertEquals(31.5, relu.weightHistory.single().value)
        assertEquals(listOf("Labrador"), autre.animaux.getRacesBySpecies("CHIEN"))

        // Modification : envoyée sur la version connue, sans conflit ; rien d'autre ne part.
        val avant = serveur.nombreEnvois()
        autre.animaux.saveAnimal(relu.copy(nom = "Rex II"))
        assertEquals(avant + 1, serveur.nombreEnvois())
        assertEquals(2L, serveur.ligne("ANIMALS", CleSync.simple(animal.uuid))!!.rowVersion)
        assertEquals(1L, serveur.ligne("WEIGHT", CleSync.simple(animal.weightHistory.single().uuid))!!.rowVersion)

        // Enregistrer sans rien changer n'envoie rien.
        autre.animaux.saveAnimal(autre.animal(animal.uuid))
        assertEquals(avant + 1, serveur.nombreEnvois())
    }

    @Test
    fun resumesDesConsultationsEtEnfantsParFiche() = runBlocking {
        val c = page()
        val animaux = (1..5).map { AnimalEv(nom = "Animal $it") }
        animaux.forEach { c.animaux.saveAnimal(it) }
        suspend fun consulter(page: ConteneurWeb, animal: Int, date: LocalDate, vararg motsCles: String) =
            page.consultations.saveConsultation(
                ConsultationEv(idAnim = animaux[animal].uuid, date = date, keywordIds = motsCles.toMutableList())
            )
        // Deux consultations pour le premier, une pour le deuxième, aucune pour les autres.
        consulter(c, 0, LocalDate(2026, 3, 1), "mc-1")
        consulter(c, 0, LocalDate(2026, 11, 2), "mc-2", "mc-1")
        consulter(c, 1, LocalDate(2026, 5, 4))
        val fiche = c.animal(animaux[1].uuid)
        fiche.weightHistory += WeightDate(refAnimal = fiche.uuid, date = LocalDate(2026, 5, 4), value = 8.0)
        c.animaux.saveAnimal(fiche)

        // Page neuve (liste des animaux) : une lecture, sans rations ni aliments.
        val p = page()
        val resumes = p.consultations.getConsultationSummaries()
        assertEquals(setOf(animaux[0].uuid, animaux[1].uuid), resumes.keys)
        assertEquals(setOf("mc-1", "mc-2"), resumes.getValue(animaux[0].uuid).keywordIds)
        assertEquals(LocalDate(2026, 11, 2), resumes.getValue(animaux[0].uuid).derniereDate)
        assertEquals(LocalDate(2026, 5, 4), resumes.getValue(animaux[1].uuid).derniereDate)
        // Enfants par fiche (index par parent) : chacun les siens, à jour après une écriture.
        val liste = p.animaux.getAllAnimals().associateBy { it.uuid }
        assertEquals(listOf(8.0), liste.getValue(animaux[1].uuid).weightHistory.map { it.value })
        assertTrue(liste.getValue(animaux[0].uuid).weightHistory.isEmpty())
        suspend fun nombres() = animaux.take(3).map { p.consultations.getConsultationsForAnimal(it.uuid).size }
        assertEquals(listOf(2, 1, 0), nombres())
        consulter(p, 2, LocalDate(2026, 12, 1))
        assertEquals(listOf(2, 1, 1), nombres())
        val resume = p.consultations.getConsultationSummaries().getValue(animaux[2].uuid)
        assertEquals(LocalDate(2026, 12, 1), resume.derniereDate)
    }

    @Test
    fun consultationSimpleCreeeModifieeSupprimee() = runBlocking {
        val c = page()
        val animal = AnimalEv(nom = "Mina", specieId = "CHAT")
        c.animaux.saveAnimal(animal)
        c.consultations.saveConsultation(
            ConsultationEv(idAnim = animal.uuid, objectConsult = "Bilan", weight = 4.2, BCS = 6)
        )
        assertEquals("Bilan", serveur.vivantes("CONSULTATIONS").single().texte("objectConsult"))

        val relue = page().consultations.getConsultationsForAnimal(animal.uuid).single()
        assertEquals(4.2, relue.weight)
        assertEquals(6, relue.BCS)
        c.consultations.saveConsultation(relue.copy(observation = "Poil terne"))
        assertEquals("Poil terne", serveur.vivantes("CONSULTATIONS").single().texte("observation"))

        // Modifiée ensuite sur un autre poste : la suppression sur la version lue ici ne l'efface pas
        // (la modification faite par ce poste ne suffit pas à la rendre à jour), puis passe sur la
        // version relue.
        serveur.modifierAilleurs("CONSULTATIONS", relue.uuid, "cRendu" to "Ailleurs")
        c.magasin.rafraichir()
        c.consultations.deleteConsultation(relue)
        assertEquals("Ailleurs", c.consultation(relue.uuid).cRendu)
        c.consultations.deleteConsultation(c.consultation(relue.uuid))
        assertTrue(serveur.vivantes("CONSULTATIONS").isEmpty())
        assertTrue(c.consultations.getConsultationsForAnimal(animal.uuid).isEmpty())

        // Suppression de l'animal : le serveur supprime en cascade, la page relit l'état.
        c.animaux.deleteAnimal(animal)
        assertNull(c.animaux.getAnimalById(animal.uuid))
        assertTrue(serveur.vivantes("ANIMALS").isEmpty())
    }

    @Test
    fun tousLesAnimauxSupprimesAuServeur() = runBlocking {
        val c = page()
        repeat(3) { c.animaux.saveAnimal(AnimalEv(nom = "Rex $it", specieId = "CHIEN")) }
        assertEquals(3, c.animaux.clearAllAnimals())
        assertTrue(serveur.vivantes("ANIMALS").isEmpty())
        assertTrue(c.animaux.getAllAnimals().isEmpty())
    }

    @Test
    fun conflitRelitLaVersionDuServeur() = runBlocking {
        val c = page()
        val animal = AnimalEv(nom = "Rex", specieId = "CHIEN")
        c.animaux.saveAnimal(animal)
        // Modifié ailleurs (autre poste) pendant que la page affichait l'ancienne version.
        serveur.modifierAilleurs("ANIMALS", animal.uuid, "nom" to "Rex (cabinet)")

        // Même champ modifié des deux côtés : celui du serveur reste, l'utilisateur choisira.
        assertTrue(c.animaux.enregistrerAnimal(animal.copy(nom = "Rex (web)")))
        assertEquals("Rex (cabinet)", c.animal(animal.uuid).nom)
        assertEquals(listOf("nom"), c.base.conflits.value.getValue(serveur.espace).single().champs)

        // Refaite sur la version relue, la modification passe.
        c.animaux.saveAnimal(c.animal(animal.uuid).copy(nom = "Rex (web)"))
        assertEquals("Rex (web)", serveur.vivantes("ANIMALS").single().texte("nom"))
    }

    @Test
    fun refusDuServeurEstSignale() = runBlocking {
        val c = page()
        serveur.tablesInterdites += "ANIMALS"
        assertFailsWith<SyncException> { c.animaux.saveAnimal(AnimalEv(nom = "Interdit")) }
        assertTrue(c.animaux.getAllAnimals().isEmpty())
    }

    @Test
    fun alimentsLusDansLInstantane() = runBlocking {
        serveur.publierAlimentStandard(calcium = 1.5, version = 3)
        val c = page()
        val aliments = c.aliments.getAllFoodsLight()
        assertEquals(listOf("Aliment standard"), aliments.map { it.nom })
        val complet = c.aliment("std-1")
        assertEquals(1.5, complet.valMap[calcium]?.value)
        // Lu une seule fois par page.
        c.aliments.getAllFoods()
        assertEquals(1, serveur.telechargementsInstantane)
        // Base partagée : lecture seule, rien ne part.
        val avant = serveur.nombreEnvois()
        assertFailsWith<SyncException> { c.aliments.deleteFood("std-1") }
        // Le refus nomme la fiche (utile dans le journal d'un import de plusieurs aliments).
        val refus = assertFailsWith<SyncException> { c.aliments.updateFood(complet.copy(nom = "Modifié")) }
        assertTrue("Aliment standard" in refus.message.orEmpty(), refus.message)
        assertEquals(avant, serveur.nombreEnvois())
        assertEquals("Aliment standard", c.aliment("std-1").nom)
        UserErrors.dismiss()
        // Valeurs nutritionnelles partagées réécrites à l'identique (import d'une copie qui cite
        // l'aliment) : rien ne part ; une valeur différente reste refusée sur le poste.
        val dao = c.daos.nutrientValueDao()
        val valeurs = dao.getNutrientValues("std-1")
        assertTrue(valeurs.isNotEmpty())
        dao.insertNutrientValues(valeurs)
        assertEquals(avant, serveur.nombreEnvois())
        assertFailsWith<SyncException> { dao.insertNutrientValues(listOf(valeurs.first().copy(value = 99.0))) }
        assertEquals(avant, serveur.nombreEnvois())
        UserErrors.dismiss()
    }

    /** Base partagée de [n] aliments `std-1`… (calcium = numéro de l'aliment). */
    private suspend fun cataloguePartage(n: Int) {
        BaseDeTest().use { source ->
            serveur.catalogue = (1..n).flatMap { i ->
                val id = "std-$i"
                source.aliment(id, "Aliment $i", calcium = i.toDouble())
                val aliment = source.store.lireLigne("FOOD", CleSync.simple(id))!!
                // Libellé enregistré par l'application (celui de l'énumération), comme dans la base réelle.
                val valeurs = source.store.lireEnfants("NUTRIENT_VALUES", "refAliment", id).map { ligne ->
                    val libelle = ligne.texte("nutrientLabel")!!
                    val enregistre = NutrientResolver.AllNutrientResolver(libelle)?.label ?: libelle
                    JsonObject(ligne + ("nutrientLabel" to JsonPrimitive(enregistre)))
                }
                listOf(LigneCatalogue("FOOD", aliment, InfosServeur(1, false, null))) +
                    valeurs.map { LigneCatalogue("NUTRIENT_VALUES", it) }
            }
        }
    }

    @Test
    fun valeursNutritionnellesLuesALaDemande() = runBlocking {
        cataloguePartage(60)
        val c = page()
        // Ouverture et liste : instantané allégé, aucune valeur nutritionnelle lue.
        assertEquals(60, c.aliments.getAllFoodsLight().size)
        assertEquals(1, serveur.telechargementsInstantaneAllege)
        assertEquals(1, serveur.telechargementsInstantane)
        assertEquals(0, serveur.appelsValeursNutritives)
        assertTrue(c.daos.nutrientValueDao().getDistinctNutrientLabels().contains(calcium.label))
        assertEquals(0, serveur.appelsValeursNutritives)
        // Fiche d'un aliment : ses valeurs seulement, gardées pour la page.
        assertEquals(7.0, c.aliment("std-7").valMap[calcium]?.value)
        assertEquals(listOf("std-7"), serveur.alimentsDemandes)
        c.aliments.getFoodById("std-7")
        assertEquals(1, serveur.appelsValeursNutritives)
        // Aliments d'une ration : un seul appel pour ceux qui manquent.
        val cites = listOf("std-7", "std-8", "std-9")
        val ration = c.aliments.getFoodsByUuids(cites)
        assertEquals(listOf(7.0, 8.0, 9.0), cites.map { ration.getValue(it).valMap[calcium]?.value })
        assertEquals(2, serveur.appelsValeursNutritives)
        assertEquals(cites, serveur.alimentsDemandes)
        // Tri ou filtre d'une longue liste par un nutriment : la colonne, en un appel, relue du cache ensuite.
        val tous = (1..60).map { "std-$it" }
        val colonne = c.aliments.loadNutrientsForFoods(tous, listOf(calcium))
        assertEquals(60, colonne.size)
        assertEquals(42.0, colonne.getValue("std-42")[calcium])
        c.aliments.loadNutrientsForFoods(tous, listOf(calcium))
        assertEquals(1, serveur.appelsColonneNutritive)
        assertEquals(2, serveur.appelsValeursNutritives)
        // Courte liste : les valeurs des aliments (déjà connues pour trois d'entre eux).
        val courte = c.aliments.loadNutrientsForFoods(cites.take(2), listOf(calcium))
        assertEquals(8.0, courte.getValue("std-8")[calcium])
        assertEquals(1, serveur.appelsColonneNutritive)
        assertEquals(2, serveur.appelsValeursNutritives)
        // Un aliment personnel n'interroge jamais la base partagée.
        c.aliments.insertFood(AlimentEv(uuid = "perso-1", nom = "Pâtée maison"))
        val avant = serveur.appelsValeursNutritives
        assertNotNull(c.aliments.getFoodById("perso-1"))
        assertEquals(avant, serveur.appelsValeursNutritives)
    }

    @Test
    fun serveurSansInstantaneAllegeLitLInstantaneComplet() = runBlocking {
        cataloguePartage(3)
        serveur.instantaneAllegeDisponible = false
        val c = page()
        assertEquals(2.0, c.aliment("std-2").valMap[calcium]?.value)
        assertEquals(1, serveur.telechargementsInstantane)
        assertEquals(0, serveur.telechargementsInstantaneAllege)
        assertEquals(0, serveur.appelsValeursNutritives)
    }

    @Test
    fun decoupageDeLInstantane() = runBlocking {
        val texte = """
            {"format": "vetnutri-catalog-snapshot", "tables": {
            "RECETTES": [],
            "FOOD": [
            {"uuid":"a","nameDef":"A","_server":{"version":1}},
            {"uuid":"b","nameDef":"B"}
            ],
            "NUTRIENT_VALUES": [
            {"refAliment":"a","nutrientLabel":"Ca","value":1.0}
            ]
            }}
        """.trimIndent() + "\n"
        val source = InstantaneTexte(texte)
        suspend fun lignes(table: String): List<String> = buildList { source.parcourir(table) { add(it) } }
        assertEquals(2, lignes("FOOD").size)
        assertTrue(lignes("FOOD").first().contains(""""uuid":"a""""))
        assertTrue(lignes("RECETTES").isEmpty())
        assertTrue(lignes("EQUATIONS").isEmpty())
        assertTrue(lignes("NUTRIENT_VALUES").single().contains(""""nutrientLabel":"Ca""""))

        // Catalogue décodé : clés, valeurs nutritives compactes, colonnes serveur gardées à part.
        val contenu = CatalogueEnLigne { InstantaneTexte(texte) }.contenu()
        assertEquals(setOf("a", "b"), contenu.table(CodecsEnLigne.FOOD)!!.parCle.values.map { it.uuid }.toSet())
        assertEquals(1.0, contenu.valeurs.pour("a").single().value)
        assertEquals(1, contenu.serveur["FOOD"]?.get("a")?.version)
    }

    @Test
    fun nouvelleVersionPublieeRelueSansRechargerLaPage() = runBlocking {
        fun instantane(vararg noms: String) = noms.withIndex().joinToString(
            ",\n", "{\"format\": \"vetnutri-catalog-snapshot\", \"tables\": {\n\"FOOD\": [\n", "\n]\n}}\n"
        ) { (i, nom) -> """{"uuid":"f$i","nameDef":"$nom"}""" }
        var version: Int? = 1
        var texte = instantane("k/d v1")
        var lectures = 0
        val catalogue = CatalogueEnLigne(versionPubliee = { version }) { lectures++; InstantaneTexte(texte) }
        fun noms(c: CatalogueEnLigne.Contenu) = c.table(CodecsEnLigne.FOOD)!!.parCle.values.map { it.nameDef }

        // Avant le premier chargement, puis sans nouvelle version : rien à relire.
        assertFalse(catalogue.actualiser())
        assertEquals(listOf("k/d v1"), noms(catalogue.contenu()))
        assertFalse(catalogue.actualiser())
        assertEquals(1, lectures)

        // Une révision est publiée : la page la voit à l'actualisation suivante.
        version = 2
        texte = instantane("k/d v1", "k/d v2")
        assertTrue(catalogue.actualiser())
        assertEquals(listOf("k/d v1", "k/d v2"), noms(catalogue.contenu()))
        assertFalse(catalogue.actualiser())
        assertEquals(2, lectures)

        // Version illisible (réseau) : le contenu connu reste.
        version = null
        assertFalse(catalogue.actualiser())
        assertEquals(listOf("k/d v1", "k/d v2"), noms(catalogue.contenu()))
    }

    /** Fichier exporté d'un autre compte du site : ses identifiants y sont pris, l'import les renouvelle. */
    @Test
    fun ficheDUnAutreCompteImporteeSousDeNouveauxIdentifiants() = runBlocking<Unit> {
        val animal = "11111111-aaaa-4aaa-8aaa-000000000001"
        val consultation = "22222222-aaaa-4aaa-8aaa-000000000002"
        val ration = "33333333-aaaa-4aaa-8aaa-000000000003"
        val aliment = "44444444-aaaa-4aaa-8aaa-000000000004"
        val pesee = "55555555-aaaa-4aaa-8aaa-000000000005"
        val alimentAMoi = "66666666-aaaa-4aaa-8aaa-000000000006"
        serveur.identifiantsPris += listOf(animal, consultation, ration, aliment, pesee)
        val c = page()
        c.aliments.insertFood(AlimentEv(uuid = alimentAMoi, nom = "À moi"))
        val lignes = listOf(
            RationItemApi("77777777-aaaa-4aaa-8aaa-000000000007", aliment, 50.0, 1.0),
            RationItemApi("88888888-aaaa-4aaa-8aaa-000000000008", alimentAMoi, 20.0, 1.0)
        )
        val export = fichier(
            ficheAnimal(
                animal,
                consultations = listOf(
                    ConsultationApi(
                        uuid = consultation, date = LocalDate(2026, 12, 1),
                        prescriptionSelectedRationIds = listOf(ration),
                        rations = listOf(ficheRation(ration, consultation, "Ration", lignes))
                    )
                ),
                pesees = listOf(WeightEntryApi(pesee, LocalDate(2026, 12, 1), 12.5))
            ),
            aliments = listOf(FoodApi(aliment, "Aliment du confrère"), FoodApi(alimentAMoi, "Autre nom"))
        )
        // Deux imports du même fichier : une seule fiche, aucun message d'échec
        UserErrors.dismiss()
        repeat(2) {
            val nombres = c.exportImport.importerFichier(export, sansReecrire = true)
            assertEquals(0, nombres.errorCount)
            assertEquals(1, nombres.animals)
        }
        assertNull(UserErrors.current.value)
        val prefixe = "import-${serveur.espace}-"
        assertEquals(listOf(prefixe + animal), page().animaux.getAllAnimals().map { it.uuid })
        assertEquals(12.5, page().animal(prefixe + animal).weightHistory.single().value)
        val importee = page().consultation(prefixe + consultation)
        assertEquals(listOf(prefixe + ration), importee.prescriptionSelectedRationIds.toList())
        val cites = importee.rations.single().alimentMutableList.mapNotNull { it.aliment?.uuid }
        assertEquals(setOf(prefixe + aliment, alimentAMoi), cites.toSet())
        assertEquals("À moi", page().aliment(alimentAMoi).nom, "aliment déjà connu : cité, pas réécrit")

        // « Importer des animaux » reconnaît cet export, comme l'ancien fichier d'animaux
        assertTrue(estExportDeLApplication(export))
        for (autre in listOf("""[{"nom":"Rex"}]""", "pas du JSON")) assertFalse(estExportDeLApplication(autre), autre)
    }

    @Test
    fun actualiserLEspaceRelitLaBasePartageePubliee() = runBlocking {
        cataloguePartage(2)
        val c = page()
        assertNotNull(c.aliments.getFoodById("std-1"))
        val avant = serveur.telechargementsInstantaneAllege
        c.magasin.rafraichir()
        assertEquals(avant, serveur.telechargementsInstantaneAllege, "même version : pas de relecture")
        cataloguePartage(3)
        serveur.versionCatalogue++
        c.magasin.rafraichir()
        assertEquals(avant + 1, serveur.telechargementsInstantaneAllege)
        assertEquals("Aliment 3", c.aliments.getFoodById("std-3")?.nom)
    }

    @Test
    fun ficheDeLectureDUnCasEnUnSeulEnvoi() = runBlocking<Unit> {
        val c = page()
        val export = fichier(
            ficheAnimal(
                "cas-animal",
                consultations = (1..3).map { n ->
                    val lignes = (1..6).map { RationItemApi("cas-ligne-$n-$it", "cas-aliment-$it", 50.0, 1.0) }
                    ConsultationApi(
                        uuid = "cas-consult-$n", date = LocalDate(2026, 12, n),
                        rations = listOf(ficheRation("cas-ration-$n", "cas-consult-$n", "Ration $n", lignes))
                    )
                },
                pesees = listOf(WeightEntryApi("cas-pesee", LocalDate(2026, 12, 1), 12.5))
            ),
            aliments = (1..6).map { FoodApi("cas-aliment-$it", "Aliment du cas $it") }
        )

        /** Fiche entière : ses trois consultations, relues par leur identifiant avec leur ration. */
        suspend fun verifierFiche(page: ConteneurWeb) {
            assertEquals(3, page.animal("cas-animal").consultations.size)
            for (n in 1..3) {
                val ration = page.consultation("cas-consult-$n").rations.single()
                assertEquals("Ration $n", ration.name)
                assertEquals(6, ration.alimentMutableList.size)
            }
            assertEquals("Aliment du cas 6", page.aliment("cas-aliment-6").nom)
        }

        // Un seul envoi pour l'import, un seul pour le retrait (au lieu d'un aller-retour par aliment,
        // par consultation…).
        suspend fun enUnSeulEnvoi(page: ConteneurWeb, action: suspend () -> Unit) {
            val avant = serveur.nombreEnvois()
            page.exportImport.groupe.grouper { action() }
            assertEquals(1, serveur.nombreEnvois() - avant)
        }
        enUnSeulEnvoi(c) { c.exportImport.importAll(export) }
        verifierFiche(c)

        // Ouverture réelle d'un cas reçu par l'application : import par le modèle de notation, puis relecture
        val notation = ExamGradingViewModel(
            c.notation, c.exportImport, FileService(), c.aliments, c.referentiels, c.animaux
        )
        repeat(2) { fois ->
            val fini = CompletableDeferred<Pair<String?, String?>>()
            notation.importerCasRecu("0f8fad5b-d9cb-469f-a165-70867728950e", export, lecture = true) { id, erreur ->
                fini.complete(id to erreur)
            }
            val (idLecture, erreur) = withTimeout(30_000) { fini.await() }
            assertNull(erreur)
            val fiche = c.animal(assertNotNull(idLecture, "ouverture ${fois + 1}"))
            assertEquals(3, fiche.consultations.size)
            // Retour de la fiche : elle est retirée ; l'ouverture suivante la réimporte
            val retiree = CompletableDeferred<Unit>()
            notation.retirerFichesDeLecture { retiree.complete(Unit) }
            withTimeout(30_000) { retiree.await() }
            assertNull(c.animaux.getAnimalById(idLecture), "fiche de lecture retirée au retour")
        }

        // Cas rouvert : l'ancienne fiche de lecture retirée et la nouvelle importée dans le même envoi
        c.exportImport.groupe.grouper {
            c.animaux.deleteAnimal(c.animal("cas-animal"))
            c.exportImport.importAll(export)
        }
        for (page in listOf(c, page())) assertEquals(3, page.animal("cas-animal").consultations.size)

        enUnSeulEnvoi(c) {
            c.animaux.deleteAnimal(c.animal("cas-animal"))
            for (n in 1..6) c.aliments.deleteFood("cas-aliment-$n")
        }
        assertNull(c.animaux.getAnimalById("cas-animal"))
        assertNull(c.aliments.getFoodById("cas-aliment-1"))

        // Une nouvelle page ne retrouve rien ; cas rouvert là, la fiche retirée par la page précédente revient entière
        val nouvellePage = page()
        assertNull(nouvellePage.animaux.getAnimalById("cas-animal"))
        nouvellePage.exportImport.groupe.grouper { nouvellePage.exportImport.importAll(export) }
        verifierFiche(nouvellePage)
        assertNotNull(page().animaux.getAnimalById("cas-animal"), "fiche rouverte au serveur")
    }

    /** « Importer des animaux » rend un animal supprimé lors d'une visite précédente. */
    @Test
    fun animalSupprimePuisReimporteALaVisiteSuivante() = runBlocking<Unit> {
        val premiere = page()
        val animal = AnimalEv(nom = "Rex")
        premiere.animaux.saveAnimal(animal)
        val export = premiere.exportImport.exportWithSelection(ExportSelectionOptions(animalIds = setOf(animal.uuid)))
        premiere.animaux.deleteAnimal(premiere.animal(animal.uuid))

        val suivante = page()
        assertNull(suivante.animaux.getAnimalById(animal.uuid))
        // Un simple enregistrement ne recrée pas une fiche supprimée ailleurs ; un import, si
        suivante.animaux.saveAnimal(animal)
        assertNull(suivante.animaux.getAnimalById(animal.uuid))
        suivante.exportImport.importerFichier(export, sansReecrire = true)
        for (page in listOf(suivante, page())) assertEquals("Rex", page.animal(animal.uuid).nom)
    }
}
