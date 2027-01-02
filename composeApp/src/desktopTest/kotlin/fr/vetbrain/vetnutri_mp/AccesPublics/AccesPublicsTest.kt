package fr.vetbrain.vetnutri_mp.AccesPublics

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import fr.vetbrain.vetnutri_mp.Data.AnimalApi
import fr.vetbrain.vetnutri_mp.Data.ChoixFichePublique
import fr.vetbrain.vetnutri_mp.Utils.enTexte
import fr.vetbrain.vetnutri_mp.Localization.nombreLisible
import fr.vetbrain.vetnutri_mp.Data.ConsultationApi
import fr.vetbrain.vetnutri_mp.Data.NOM_ANIMAL_ANONYME
import fr.vetbrain.vetnutri_mp.Data.ParametresTypeTroupeau
import fr.vetbrain.vetnutri_mp.Data.ficheDeTdCopiee
import fr.vetbrain.vetnutri_mp.Data.jsonEchange
import fr.vetbrain.vetnutri_mp.Data.lireFichier
import fr.vetbrain.vetnutri_mp.Data.prefixeCopieRemise
import fr.vetbrain.vetnutri_mp.Data.preparerCasRecu
import fr.vetbrain.vetnutri_mp.Data.enonceDesValeurs
import fr.vetbrain.vetnutri_mp.Data.preparerFichePublique
import fr.vetbrain.vetnutri_mp.Data.separerCorrige
import fr.vetbrain.vetnutri_mp.DepotsDonnees
import fr.vetbrain.vetnutri_mp.EnLigne.DonneesVisiteur
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Modules.BaseDocuments
import fr.vetbrain.vetnutri_mp.Modules.analyserRation
import fr.vetbrain.vetnutri_mp.Repository.ConsultationRepository
import fr.vetbrain.vetnutri_mp.Repository.EquationRepository
import fr.vetbrain.vetnutri_mp.Repository.FoodRepository
import fr.vetbrain.vetnutri_mp.Repository.PreferencesRepository
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Sync.SyncException
import fr.vetbrain.vetnutri_mp.Sync.configurerClientSync
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Theme.VetNutriTheme
import fr.vetbrain.vetnutri_mp.Utils.CodeQr
import fr.vetbrain.vetnutri_mp.Utils.attendre
import fr.vetbrain.vetnutri_mp.Utils.createPreferencesStorage
import fr.vetbrain.vetnutri_mp.Utils.lireJson
import fr.vetbrain.vetnutri_mp.Utils.routeInconnue
import fr.vetbrain.vetnutri_mp.View.AnimalDetailView
import fr.vetbrain.vetnutri_mp.View.AppVisiteur
import fr.vetbrain.vetnutri_mp.View.CopieDeTdView
import fr.vetbrain.vetnutri_mp.View.titreProposePourEtudiants
import fr.vetbrain.vetnutri_mp.ViewModel.AccesPublicsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.AccesVisiteurViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailSection
import fr.vetbrain.vetnutri_mp.ViewModel.DemandeAccesPublic
import fr.vetbrain.vetnutri_mp.ViewModel.MesTdViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.ModelesDeFiche
import fr.vetbrain.vetnutri_mp.ViewModel.ReponseMontree
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.util.Collections
import java.util.zip.ZipInputStream
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Accès publics (fiches lues sans compte : travaux pratiques et dirigés, livre) : ce qui sort de la fiche,
 * ce qu'un visiteur peut atteindre, et le parcours de l'enseignant.
 */
class AccesPublicsTest {
    private val depots by lazy { RoomRepositories(BaseDocuments.base) }

    @BeforeTest
    fun francais() = LocalizationManager.initialize("fr")

    private fun essai(faire: suspend () -> Unit) = runBlocking(Dispatchers.Default) { withTimeout(120_000) { faire() } }

    /** Export d'une fiche, par le même chemin que le bouton de la fiche animal. */
    private suspend fun exporter(animalId: String, d: DepotsDonnees = depots): String {
        val reglages = SettingsViewModel(
            animalRepository = d.animalRepository, foodRepository = d.foodRepository,
            recipeRepository = d.recipeRepository, referenceEvRepository = d.referenceRepository,
            equationRepository = d.equationRepository, biblioRefRepository = d.biblioRefRepository,
            consultationRepository = d.consultationRepository, conseilRepository = d.conseilRepository,
            preferencesRepository = PreferencesRepository(createPreferencesStorage())
        )
        val animal = assertNotNull(d.animalRepository.getAnimalById(animalId))
        return reglages.exportAnimalJson(animal)
    }

    @Test
    fun laFichePubliqueNIdentifieNiLeProprietaireNiLaFicheDOrigine() = essai {
        val origine = exporter("ex-rex")
        val public = lireFichier(preparerFichePublique(origine))
        val publie = public.animals.single()
        assertEquals(NOM_ANIMAL_ANONYME, publie.name)
        val animal = lireFichier(origine).animals.single()
        // Le propriétaire et le nom de l'animal, mot par mot, dans toute la fiche publiée
        val fiche = jsonEchange.encodeToString(AnimalApi.serializer(), publie)
        val interdits = listOf(animal.name, "ex-rex", "EX-001") + animal.ownerName.split(' ').filter { it.length > 2 }
        for (mot in interdits) {
            val present = Regex("\\b${Regex.escape(mot)}\\b").containsMatchIn(fiche)
            assertFalse(present, "« $mot » ne doit pas être dans la fiche publique")
        }
        // Le serveur exige la même chose avant d'accepter la fiche (PublicAccesses::anonyme)
        assertEquals("anonyme", publie.ownerName)
        // Seulement ce que la fiche cite
        val horsFiche = with(public) { listOf(conseils, recipes, biblioRefs, consultationKeywords, rations) }
        assertTrue(horsFiche.all { it.isEmpty() })
        val rations = publie.consultations.flatMap { it.rations }
        val cites = rations.flatMap { ration -> ration.items.map { it.foodId } }.toSet()
        assertEquals(cites, public.foods.map { it.uuid }.toSet())
        val equations = public.equations.size
        assertTrue(equations < 60, "les équations des référentiels cités, pas tout le catalogue : $equations")
    }

    @Test
    fun sansLeCorrigeRienNeTrahitLaReponse() = essai {
        val public = preparerFichePublique(exporter("ex-rex"), ChoixFichePublique(avecCorrige = false))
        val export = lireFichier(public)
        val consultations = export.animals.single().consultations
        assertEquals(3, consultations.size)
        for (c in consultations) {
            assertTrue(c.rations.isEmpty())
            val textes = listOf(
                c.report, c.prescriptionAnamnese, c.prescriptionExamenClinique, c.prescriptionFacteurNutritionnelClef,
                c.prescriptionAdditionalText
            )
            assertEquals("", textes.joinToString(""))
            assertTrue(c.prescriptionLocalHtmlSections.isEmpty() && c.prescriptionSelectedRationIds.isEmpty())
        }
        // La liste des aliments donnerait la composition de la ration retirée
        assertTrue(export.foods.isEmpty())
        for (texte in listOf("Ration ménagère", "Croquettes actuelles", "Phosphore et protéines")) {
            assertFalse(texte in public, texte)
        }
        // L'énoncé reste : objectif, référentiel
        assertTrue(consultations.any { it.objective.startsWith("Surpoids") })
        assertTrue(export.references.isNotEmpty() && export.equations.isNotEmpty())
    }

    @Test
    fun seulesLesConsultationsChoisiesSontPubliees() = essai {
        val origine = exporter("ex-rex")
        fun publier(vararg consultations: String) =
            lireFichier(preparerFichePublique(origine, ChoixFichePublique(consultations.toSet()))).animals.single()
        val toutes = lireFichier(origine).animals.single()
        val premiere = toutes.consultations.minBy { it.date!! }
        val public = publier(premiere.uuid)
        assertEquals(listOf(premiere.date), public.consultations.map { it.date })
        assertTrue(public.weights.all { it.date <= premiere.date!! }, "les pesées suivantes diraient la suite du cas")
        assertTrue(toutes.weights.any { it.date > premiere.date!! }, "l'exemple a des pesées ultérieures")
        // Dernière consultation : tout le passé de poids reste
        val derniere = toutes.consultations.maxBy { it.date!! }
        assertEquals(toutes.weights.size, publier(derniere.uuid).weights.size)
        assertFailsWith<IllegalArgumentException> { publier("absente") }
        assertFailsWith<IllegalArgumentException> { publier() }
    }

    @Test
    fun leTitreProposeNeDitQueLesConsultationsMontrees() = essai {
        val animal = assertNotNull(depots.animalRepository.getAnimalById("ex-rex"))
        val parDate = animal.consultations.sortedBy { it.date }
        val complet = titreProposePourEtudiants(animal, parDate)
        assertTrue(parDate.last().objectConsult in complet, complet)
        val debut = titreProposePourEtudiants(animal, listOf(parDate.first()))
        assertTrue(parDate.first().objectConsult in debut, debut)
        assertFalse(parDate.last().objectConsult in debut, "le motif d'une consultation cachée dirait la suite")
        assertFalse(animal.nom in complet || animal.ownerName in complet)
    }

    @Test
    fun lesRationsRestentReliees() = essai {
        val public = lireFichier(preparerFichePublique(exporter("ex-rex"))).animals.single()
        val rations = public.consultations.flatMap { it.rations }
        val connus = rations.map { it.uuid }.toSet()
        assertEquals(rations.size, connus.size, "identifiants distincts")
        for (c in public.consultations) assertTrue(c.rations.all { it.consultationId == c.uuid }, c.uuid)
        assertFalse("ex-rex" in jsonEchange.encodeToString(AnimalApi.serializer(), public))
        val prescrites = public.consultations.flatMap { it.prescriptionSelectedRationIds }
        assertTrue(prescrites.isNotEmpty() && connus.containsAll(prescrites))
    }

    /** Analyse de chaque ration : ce que l'écran calcule, à partir de dépôts quelconques. */
    private suspend fun analyses(
        animalId: String,
        consultations: ConsultationRepository,
        aliments: FoodRepository,
        referentiels: ReferenceEvRepositoryInterface,
        equations: EquationRepository
    ): List<String> {
        val parDate = consultations.getConsultationsForAnimal(animalId).sortedBy { it.date?.toEpochDays() }
        return parDate.flatMap { resume ->
            val c = assertNotNull(consultations.getConsultationById(resume.uuid))
            val maladies = c.referencesMaladies.mapNotNull { referentiels.getReferenceEvById(it) }
            val reference = c.referenceGeneraleId?.let { referentiels.getReferenceEvById(it) }
                ?: maladies.firstOrNull() ?: return@flatMap emptyList()
            c.rations.sortedBy { it.number }.map { ration ->
                val lignes = ration.alimentMutableList.sortedBy { it.refAlimUnif }
                    .map { it.copy(aliment = it.aliment ?: aliments.getFood(it.refAlimUnif!!)) }
                val complete = ration.copy(alimentMutableList = lignes.toMutableList())
                val analyse = analyserRation(c, complete, reference, maladies, equations)
                "${ration.name.takeIf { "Rex" !in it }} ${analyse.bilan} ${analyse.lignes}"
            }
        }
    }

    @Test
    fun leVisiteurVoitLaMemeAnalyseQueLEnseignant() = essai {
        for (animal in listOf("ex-rex", "ex-mina")) {
            val attendu = with(depots) {
                analyses(animal, consultationRepository, foodRepository, referenceRepository, equationRepository)
            }
            val d = DonneesVisiteur.ouvrir(preparerFichePublique(exporter(animal)))
            val lu = analyses(d.animalId, d.consultations, d.aliments, d.referentiels, d.equations)
            assertTrue(attendu.isNotEmpty())
            assertEquals(attendu, lu, animal)
        }
    }

    @Test
    fun leTroupeauPartAvecLesReferentielsDeSesGroupes() = essai {
        val base = BaseDocuments.nouvelle()
        try {
            val d = RoomRepositories(base)
            val meute = assertNotNull(d.animalRepository.getAnimalById("ex-meute"))
            val visite = assertNotNull(d.consultationRepository.getConsultationById("ex-meute-c1"))
            val reference = d.referenceRepository.getAllReferenceEv().first().uuid
            val groupes = meute.typesTroupeau!!.map {
                ParametresTypeTroupeau(typeId = it.id, nombre = it.nombre, referenceId = reference)
            }
            d.consultationRepository.saveConsultation(visite.copy(parametresTroupeau = groupes.toMutableList()))
            val public = lireFichier(preparerFichePublique(exporter("ex-meute", d)))
            assertEquals(listOf(reference), public.references.map { it.uuid })
            assertTrue(public.equations.isNotEmpty())
        } finally {
            base.fermer()
        }
    }

    @Test
    fun deuxFichesOuvertesNeSeMelangentPas() = essai {
        val rex = DonneesVisiteur.ouvrir(preparerFichePublique(exporter("ex-rex")))
        val mina = DonneesVisiteur.ouvrir(preparerFichePublique(exporter("ex-mina")))
        assertEquals(1, rex.animaux.getAllAnimals().size)
        assertEquals(1, mina.animaux.getAllAnimals().size)
        // Un changement (que l'écran refuse déjà) resterait dans cette page, sur cette fiche
        rex.animaux.saveAnimal(assertNotNull(rex.animaux.getAnimalById(rex.animalId)).copy(nom = "Modifié"))
        assertEquals("Modifié", rex.animaux.getAnimalById(rex.animalId)?.nom)
        assertEquals(NOM_ANIMAL_ANONYME, mina.animaux.getAnimalById(mina.animalId)?.nom)
        // Ni la base de l'application, ni la base partagée
        assertEquals("Rex", depots.animalRepository.getAnimalById("ex-rex")?.nom)
        assertTrue(rex.aliments.getAllFoods().size < 10)
    }

    @Test
    fun unContenuAbimeEstRefuse() = essai {
        val sansAnimal = """{"version":"1","generatedAtEpochMs":0,"animals":[]}"""
        for (contenu in listOf("pas du JSON", sansAnimal)) {
            assertFailsWith<SyncException>(contenu) { DonneesVisiteur.ouvrir(contenu) }
        }
    }

    /** Faux serveur d'un accès public « TD 3 », ou d'un livre, qui montre une fiche de contenu [contenu]. */
    private class FauxPublic(contenu: String, livre: Boolean = false) {
        val requetes: MutableList<HttpRequestData> = Collections.synchronizedList(mutableListOf())

        /** Statut et code du refus de la prochaine requête. */
        var refus: Pair<HttpStatusCode, String>? = null
        private val entetes = headersOf("Content-Type" to listOf("application/json"), "Retry-After" to listOf("1"))
        private val acces = if (livre) """{"title":"Mon livre","instructions":null,"expiresAt":null,"book":true,
            "files":[{"id":"f0","number":1,"title":"Chat"},{"id":"f1","number":3,"title":"$FICHE"}]}"""
        else """{"title":"TD 3","instructions":"Calculez la couverture.",
            "expiresAt":"2027-01-31T12:00:00Z","files":[{"id":"f1","title":"$FICHE"}]}"""
        private val fiche = buildJsonObject {
            put("id", "f1")
            put("title", FICHE)
            put("content", contenu)
        }.toString()
        private val http = HttpClient(MockEngine { r ->
            requetes += r
            val (statut, corps) = refus?.let { (statut, code) -> statut to """{"error":"$code","message":"Refus."}""" }
                ?: when (r.url.encodedPath) {
                    "/api/v1/public/access" -> HttpStatusCode.OK to acces
                    "/api/v1/public/access/files/f1" -> HttpStatusCode.OK to fiche
                    else -> HttpStatusCode.NotFound to """{"error":"not_found","message":"?"}"""
                }
            refus = null
            respond(corps, statut, entetes)
        }) { configurerClientSync() }
        val lecteur = LecteurAccesPublic(http, "https://exemple.test")
    }

    @Test
    fun leVisiteurNeLitQueDeuxAdressesEtNEnvoieQueLeCode() = essai {
        val faux = FauxPublic(preparerFichePublique(exporter("ex-rex")))
        val codes = mutableListOf<String>()
        val vm = AccesVisiteurViewModel(faux.lecteur, { codes += it }, Dispatchers.Default)
        assertNull(vm.ouvrir("ABC"), "un code trop court ne part pas au serveur")
        assertEquals(translate("tp.code.invalide"), vm.ecran.value.erreur)
        assertNotNull(vm.ouvrir("https://vetnutri.fr/#tp=abcde-fghjk")).join()
        assertEquals("TD 3", vm.ecran.value.acces?.title)
        assertEquals(listOf("ABCDEFGHJK"), codes)
        assertNotNull(vm.ouvrirFiche(vm.ecran.value.acces!!.files.single())).join()
        assertNull(vm.ecran.value.erreur)
        assertNotNull(vm.ecran.value.fiche)
        val adresses = faux.requetes.map { it.url.encodedPath }
        assertEquals(listOf("/api/v1/public/access", "/api/v1/public/access/files/f1"), adresses)
        for (r in faux.requetes) {
            assertEquals(HttpMethod.Get, r.method)
            assertEquals("ABCDEFGHJK", r.headers["X-Public-Code"])
            for (secret in listOf("Cookie", "X-CSRF-Token", "Authorization")) assertNull(r.headers[secret], secret)
            assertFalse("ABCDEFGHJK" in r.url.toString(), "le code ne s'écrit pas dans l'adresse")
        }
        vm.fermerFiche()
        assertNull(vm.ecran.value.fiche)
    }

    @Test
    fun unRefusSeDitEtUneClasseEntierePatiente() = essai {
        val faux = FauxPublic("")
        val vm = AccesVisiteurViewModel(faux.lecteur, dispatcher = Dispatchers.Default)
        faux.refus = HttpStatusCode.NotFound to "public_access_unavailable"
        assertNotNull(vm.ouvrir("ABCDEFGHJK")).join()
        assertEquals("Refus.", vm.ecran.value.erreur)
        assertNull(vm.ecran.value.acces)
        // Trop de requêtes de la même salle : la page réessaie après le délai annoncé
        faux.refus = HttpStatusCode.TooManyRequests to "rate_limited"
        assertNotNull(vm.ouvrir("ABCDEFGHJK")).join()
        assertEquals("TD 3", vm.ecran.value.acces?.title)
        // Une fiche illisible laisse la liste à l'écran
        assertNotNull(vm.ouvrirFiche(vm.ecran.value.acces!!.files.single())).join()
        assertEquals(translate("tp.erreur.illisible"), vm.ecran.value.erreur)
        assertNotNull(vm.ecran.value.acces)
    }

    /**
     * Page du visiteur ouverte sur [adresse], en deux largeurs ; [verifier] y cherche des textes. Dessinée sur le fil
     * de Swing, comme l'application : Compose y range ses rectangles peu après chaque image.
     */
    private fun dessinerLaPage(
        livre: Boolean,
        adresse: String,
        verifier: suspend (montrer: suspend (String) -> SemanticsNode) -> Unit
    ) = runBlocking(Dispatchers.Swing) {
        val faux = FauxPublic(preparerFichePublique(exporter("ex-rex")), livre)
        for ((largeur, hauteur) in listOf(1280 to 900, 390 to 844)) {
            val scene = ImageComposeScene(largeur, hauteur, Density(1f), Dispatchers.Swing) {
                AppVisiteur(faux.lecteur, adresse, {}, {})
            }
            try {
                verifier { texte ->
                    var trouve: SemanticsNode? = null
                    attendre("« $texte » absent, $largeur × $hauteur") {
                        scene.render(System.nanoTime())
                        val noeuds = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
                        trouve = noeuds.firstOrNull { noeud ->
                            noeud.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == texte }
                        }
                        trouve != null
                    }
                    assertNotNull(trouve)
                }
            } finally {
                scene.close()
            }
        }
    }

    /** L'accès de l'adresse s'ouvre seul, puis sa fiche au clic, sur ordinateur et sur téléphone. */
    @Test
    fun laPageDuVisiteurSeDessine() = dessinerLaPage(livre = false, "ABCDEFGHJK") { montrer ->
        montrer("TD 3")
        assertTrue(assertNotNull(montrer(FICHE).config[SemanticsActions.OnClick].action).invoke())
        montrer(translate("tp.visite.bandeau", FICHE))
        montrer(NOM_ANIMAL_ANONYME)
    }

    /** Le QR code d'un livre montre la consultation sans aucun clic, même sur un téléphone. */
    @Test
    fun leCorrigeDUnLivreSOuvreSurSaConsultation() = dessinerLaPage(livre = true, "ABCDEFGHJK-3") { montrer ->
        montrer(translate("tp.visite.bandeau", FICHE))
        montrer(translate("consultationDetail.title"))
    }

    /** QR code d'un livre : le corrigé s'ouvre sans passer par la liste ; l'adresse suit ce qui est lu. */
    @Test
    fun leQrCodeDUnLivreOuvreDirectementSonCorrige() = essai {
        val faux = FauxPublic(preparerFichePublique(exporter("ex-rex")), livre = true)
        val adresses = mutableListOf<String>()
        val vm = AccesVisiteurViewModel(faux.lecteur, { adresses += it }, Dispatchers.Default)
        assertNotNull(vm.ouvrir("https://vetnutri.fr/#tp=ABCDEFGHJK-3")).join()
        assertNull(vm.ecran.value.erreur)
        assertEquals(FICHE, vm.ecran.value.fiche?.titre)
        assertTrue(vm.ecran.value.acces?.book == true)
        vm.fermerFiche()
        assertNull(vm.ecran.value.fiche)
        assertNotNull(vm.ouvrirFiche(vm.ecran.value.acces!!.files.last())).join()
        assertEquals(listOf("ABCDEFGHJK-3", "ABCDEFGHJK", "ABCDEFGHJK-3"), adresses)
        assertTrue(faux.requetes.all { it.headers["X-Public-Code"] == "ABCDEFGHJK" })

        // Numéro retiré du livre : les autres corrigés restent à portée, et la raison est dite
        assertNotNull(vm.ouvrir("ABCDE-FGHJK-2")).join()
        assertNull(vm.ecran.value.fiche)
        assertEquals(translate("tp.visite.numero.absent", "2"), vm.ecran.value.erreur)
        assertEquals(2, vm.ecran.value.acces?.files?.size)
        assertEquals("ABCDEFGHJK", adresses.last())
    }

    @Test
    fun codesEtLiens() {
        assertEquals("ABCDE-FGHJK", codeLisible("ABCDEFGHJK"))
        assertEquals(CodeSaisi("ABCDEFGHJK"), codeSaisi(" abcde fghjk "))
        assertEquals(CodeSaisi("ABCDEFGHJK"), codeSaisi("abcde-fghjk"))
        val lien = lienDAccesPublic("https://vetnutri.fr/", "ABCDEFGHJK")
        assertEquals("https://vetnutri.fr/#tp=ABCDEFGHJK", lien)
        assertEquals(CodeSaisi("ABCDEFGHJK"), codeSaisi(lien))
        // Numéro d'un corrigé, collé ou recopié du livre ; un code dont la fin est en chiffres reste un code
        val corrige = lienDAccesPublic("https://vetnutri.fr", "ABCDEFGHJK", 12)
        assertEquals("https://vetnutri.fr/#tp=ABCDEFGHJK-12", corrige)
        for (texte in listOf(corrige, "abcde-fghjk-12", "ABCDE FGHJK - 12", "ABCDEFGHJK-012")) {
            assertEquals(CodeSaisi("ABCDEFGHJK", 12), codeSaisi(texte), texte)
        }
        assertEquals("ABCDE-FGHJK-12", codeSaisi(corrige)?.lisible)
        assertEquals(CodeSaisi("ABCDEFG234"), codeSaisi("ABCDEFG-234"))
        val refuses = listOf(
            "", "ABCDEFGHJ", "ABCDEFGHJKL", "ABCDEFGHJ!", "../../etc", "ABCDEFGHJK-0", "ABCDEFGHJK-", "ABCDEFGHJK-+3",
            "ABCDEFGHJK3", "ABCDEFGHJK-12345", "ABCDEFGHJK-1-2"
        )
        for (faux in refuses - "ABCDEFGHJK-") assertNull(codeSaisi(faux), faux)
        assertEquals(CodeSaisi("ABCDEFGHJK"), codeSaisi("ABCDEFGHJK-"), "tiret de trop")
        assertNotNull(CodeQr.matrice(lien), "le lien tient dans un QR code")
    }

    @Test
    fun lesQrCodesDUnLivreSEnregistrentPourLImprimeur() = essai {
        val titre = "Chien :\n50 % de trop"
        val fiches = listOf(FicheDAcces("f0", 1, "Chat"), FicheDAcces("f1", 3, titre))
        val livre = AccesPublic("a1", "ABCDEFGHJK", "Mon livre", book = true, files = fiches)
        var ecrit: Pair<String, ByteArray>? = null
        val vm = AccesPublicsViewModel(
            { ClientAccesPublics(FauxEnseignant()) }, { "https://vetnutri.fr" }, Dispatchers.Default
        ) { contenu, nom ->
            ecrit = nom to contenu
            true
        }
        assertNotNull(vm.exporterQrCodes(livre)).join()
        assertEquals(translate("tp.livre.qr.exportes"), vm.ecran.value.message)
        val (nom, archive) = assertNotNull(ecrit)
        assertEquals("qr-codes-livre.zip", nom)
        val lus = ZipInputStream(archive.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes().decodeToString() }
        }
        assertEquals(setOf("liens.txt", "corriges.tex", "livre.svg", "corrige-1.svg", "corrige-3.svg"), lus.keys)
        val lignes = lus.getValue("liens.txt").trim().lines()
        assertEquals("Mon livre\tABCDE-FGHJK\thttps://vetnutri.fr/#tp=ABCDEFGHJK", lignes.first())
        val dernier = "3. Chien : 50 % de trop\tABCDE-FGHJK-3\thttps://vetnutri.fr/#tp=ABCDEFGHJK-3"
        assertEquals(dernier, lignes.last())
        assertTrue("{https://vetnutri.fr/\\#tp=ABCDEFGHJK-#1}" in lus.getValue("corriges.tex"))
        // Chaque module noir du dessin, et eux seuls, à quatre modules du bord
        for ((fichier, lien) in listOf("livre" to lignes.first(), "corrige-3" to lignes.last())) {
            val matrice = assertNotNull(CodeQr.matrice(lien.substringAfterLast('\t')))
            val noirs = Regex("M(\\d+) (\\d+)h1v1h-1z").findAll(lus.getValue("$fichier.svg"))
                .map { it.groupValues[2].toInt() - 4 to it.groupValues[1].toInt() - 4 }.toSet()
            val attendus = matrice.flatMapIndexed { y, ligne -> ligne.indices.filter { ligne[it] }.map { y to it } }
            assertEquals(attendus.toSet(), noirs, fichier)
        }
    }

    /** Faux serveur du côté de l'enseignant : un accès (`a1`) et sa fiche. */
    private class FauxEnseignant(
        private val refuserFiche: Boolean = false,
        private val anterieur: Boolean = false,
        private val admin: Boolean = false
    ) : AppelApi {
        val appels = mutableListOf<Pair<String, String?>>()
        private var livre = false

        /** Fiche rendue à son auteur. */
        var fiche = "{}"

        private fun acces(vararg fiches: String, etat: String = "open"): String {
            val liste = fiches.joinToString { """{"id":"f1","title":"$it","animalId":"ex-rex","bytes":10}""" }
            return """{"access":{"id":"a1","code":"ABCDEFGHJK","title":"TD 3","state":"$etat","book":$livre,
                "expiresAt":"2027-01-31T12:00:00Z","opens":2,"files":[$liste]}}"""
        }

        override suspend fun appelJson(methode: String, chemin: String, corps: String?): String {
            val appel = "$methode $chemin"
            appels += appel to corps
            if (appel == "POST /public-accesses") livre = "\"book\":true" in corps.orEmpty()
            return when {
                anterieur -> routeInconnue()
                appel == "GET /public-accesses" -> """{"canCreate":true,"books":$admin,"accesses":[]}"""
                methode == "GET" -> fiche
                chemin.endsWith("/files") && refuserFiche ->
                    throw ApiException(422, "public_access_not_anonymous", REFUS)
                chemin.endsWith("/files") -> acces("Chien")
                appel == "DELETE /public-accesses/a1" -> ""
                methode == "PATCH" -> acces(etat = if ("true" in corps.orEmpty()) "closed" else "open")
                else -> acces()
            }
        }
    }

    private fun enseignant(faux: FauxEnseignant) =
        AccesPublicsViewModel({ ClientAccesPublics(faux) }, { "https://vetnutri.fr" }, Dispatchers.Default)

    /** Publie la fiche de Rex, sans corrigé, dans l'accès [accesId] ou dans un nouvel accès. */
    private suspend fun AccesPublicsViewModel.publierRex(
        accesId: String? = null,
        fin: FinDAcces = FinDAcces(30),
        reponse: ReponseMontree = ReponseMontree.JAMAIS,
        enonce: String? = null
    ) {
        val demande = DemandeAccesPublic(
            accesId, titre = "TD 3", consigne = "", fin = fin, titreFiche = "Chien", animalId = "ex-rex",
            reponse = reponse, enonceARemplir = enonce
        )
        assertNotNull(publier(demande) { exporter("ex-rex") }).join()
    }

    @Test
    fun lEnseignantPublieUneFicheAnonymisee() = essai {
        val faux = FauxEnseignant()
        val vm = enseignant(faux)
        vm.charger().join()
        assertTrue(vm.ecran.value.peutCreer && vm.ecran.value.visible)
        vm.publierRex()
        assertNull(vm.ecran.value.erreur)
        val publie = assertNotNull(vm.ecran.value.publie)
        assertEquals("https://vetnutri.fr/#tp=ABCDEFGHJK", vm.lien(publie))
        val attendus = listOf("GET /public-accesses", "POST /public-accesses", "POST /public-accesses/a1/files")
        assertEquals(attendus, faux.appels.map { it.first })
        assertEquals("30", lireJson(faux.appels[1].second)["expiresInDays"].toString())
        assertFalse(vm.ecran.value.livres, "un livre se publie par un administrateur")
        val envoi = lireJson(faux.appels.last().second)
        assertEquals("ex-rex", envoi.texte("animalId"))
        val contenu = lireFichier(envoi.texte("content"))
        assertEquals(NOM_ANIMAL_ANONYME, contenu.animals.single().name)
        assertTrue(contenu.animals.single().consultations.flatMap { it.rations }.all { it.isCurrent })
        assertEquals("null", envoi["correction"].toString(), "la réponse ne part pas")
        // Fermer, puis rouvrir
        assertNotNull(vm.fermer(vm.ecran.value.acces.single())).join()
        assertFalse(vm.ecran.value.acces.single().ouvert)
        assertNotNull(vm.rouvrir(vm.ecran.value.acces.single())).join()
        assertTrue(vm.ecran.value.acces.single().ouvert)
        assertNotNull(vm.supprimer(vm.ecran.value.acces.single())).join()
        assertTrue(vm.ecran.value.acces.isEmpty())
    }

    @Test
    fun uneFicheRefuseeNeLaissePasDAccesVide() = essai {
        val faux = FauxEnseignant(refuserFiche = true)
        val vm = enseignant(faux)
        vm.publierRex()
        assertEquals(REFUS, vm.ecran.value.erreur)
        assertNull(vm.ecran.value.publie)
        assertTrue(vm.ecran.value.acces.isEmpty())
        assertEquals("DELETE /public-accesses/a1", faux.appels.last().first)
        // Rangée dans un accès existant : lui reste
        vm.publierRex("a1")
        assertEquals("POST /public-accesses/a1/files", faux.appels.last().first)
        assertFalse(vm.ecran.value.enCours)
    }

    @Test
    fun unAdministrateurPublieUnLivreSansDateDeFin() = essai {
        val faux = FauxEnseignant(admin = true)
        val vm = enseignant(faux)
        vm.charger().join()
        assertTrue(vm.ecran.value.livres)
        vm.publierRex(fin = FinDAcces.LIVRE)
        assertNull(vm.ecran.value.erreur)
        val creation = lireJson(faux.appels[1].second)
        assertEquals("true", creation["book"].toString())
        assertEquals("null", creation["expiresInDays"].toString())
        val livre = assertNotNull(vm.ecran.value.publie)
        assertTrue(livre.protege)
        val lien = vm.lien(livre, livre.files.single().copy(number = 4))
        assertEquals("https://vetnutri.fr/#tp=ABCDEFGHJK-4", lien)
        // Changer le titre d'un livre ne lui donne pas de durée
        assertNotNull(vm.modifier(livre, "Tirage 2", "", null)).join()
        assertEquals("null", lireJson(faux.appels.last().second)["book"].toString())

        // Fiche refusée : le livre créé pour elle, protégé, est d'abord fermé
        val refus = FauxEnseignant(refuserFiche = true, admin = true)
        enseignant(refus).publierRex(fin = FinDAcces.LIVRE)
        assertEquals(
            listOf("POST /public-accesses/a1/files", "PATCH /public-accesses/a1", "DELETE /public-accesses/a1"),
            refus.appels.takeLast(3).map { it.first }
        )
    }

    /** L'énoncé part avec son corrigé à part, sur les mêmes identifiants ; le même corrigé sert à un livre et à un TD. */
    @Test
    fun leCorrigeEstGardeAPartPuisReutilise() = essai {
        val faux = FauxEnseignant(admin = true)
        val vm = enseignant(faux)
        vm.publierRex(reponse = ReponseMontree.APRES)
        val envoi = lireJson(faux.appels.last().second)
        val enonce = lireFichier(envoi.texte("content")).animals.single()
        val corrige = lireFichier(envoi.texte("correction")).animals.single()
        assertEquals(enonce.consultations.map { it.uuid }, corrige.consultations.map { it.uuid })
        assertTrue(corrige.consultations.flatMap { it.rations }.any { !it.isCurrent })
        assertFalse("Ration ménagère" in envoi.texte("content").orEmpty(), "l'énoncé ne dit rien de la réponse")

        val acces = vm.ecran.value.acces.single()
        assertNotNull(vm.montrerCorriges(acces, true)).join()
        assertEquals("""{"correctionsShown":true}""", faux.appels.last().second)

        // D'un livre (corrigé visible) vers un TD : séparé de nouveau ; d'un TD vers un livre : le corrigé
        for ((gardee, corrigeGarde) in listOf(
            envoi.texte("correction") to null, envoi.texte("content") to envoi.texte("correction")
        )) {
            faux.fiche = buildJsonObject {
                put("title", "Chien")
                put("animalId", "ex-rex")
                put("content", gardee)
                corrigeGarde?.let { put("correction", it) }
            }.toString()
            val fiche = acces.files.firstOrNull() ?: FicheDAcces("f1", title = "Chien")
            assertNotNull(vm.reutiliser(acces, fiche, acces.copy(id = "a2"))).join()
            assertNull(vm.ecran.value.erreur)
            val versTd = lireJson(faux.appels.last().second)
            assertEquals("POST /public-accesses/a2/files", faux.appels.last().first)
            assertEquals(envoi.texte("content"), versTd.texte("content"))
            assertEquals(envoi.texte("correction"), versTd.texte("correction"))
            assertNotNull(vm.reutiliser(acces, fiche, acces.copy(id = "a3", book = true))).join()
            val versLivre = lireJson(faux.appels.last().second)
            assertEquals(envoi.texte("correction"), versLivre.texte("content"))
            assertEquals("null", versLivre["correction"].toString())
        }
    }

    /** Fiche sans valeurs : tout se saisit, l'énoncé proposé dit ce qui est retiré, et le corrigé garde la fiche entière. */
    @Test
    fun uneFicheSansValeursSeDonneAvecSonEnonce() = essai {
        val complet = preparerFichePublique(exporter("ex-rex"))
        val origine = lireFichier(complet).animals.single()
        val premiere = origine.consultations.minBy { it.date!! }
        val enonce = enonceDesValeurs(complet)
        assertTrue("Poids : ${nombreLisible(premiere.weightKg!!)} kg" in enonce, enonce)
        assertTrue(translate("enonce.naissance", origine.birthdate!!.enTexte()) in enonce)
        assertFalse("Ration ménagère" in enonce, "la ration proposée est la réponse")
        premiere.rations.first { it.isCurrent }.items.forEach { assertTrue("${nombreLisible(it.quantity)} g" in enonce) }

        val faux = FauxEnseignant()
        val vm = enseignant(faux)
        vm.publierRex(reponse = ReponseMontree.APRES, enonce = enonce)
        assertNull(vm.ecran.value.erreur)
        val envoi = lireJson(faux.appels.last().second)
        assertEquals(complet, envoi.texte("correction"))
        val vide = lireFichier(envoi.texte("content"))
        val animal = vide.animals.single()
        assertEquals(origine.specieId, animal.specieId)
        assertEquals(origine.consultations.map { it.uuid to it.date }, animal.consultations.map { it.uuid to it.date })
        assertTrue(animal.birthdate == null && animal.breed.isEmpty() && animal.weights.isEmpty())
        val debut = animal.consultations.minBy { it.date!! }
        assertEquals(enonce, debut.observation)
        assertTrue(debut.rations.single().let { it.isCurrent && it.items.isEmpty() })
        animal.consultations.forEach { c ->
            assertEquals(ConsultationApi(c.uuid, c.date, observation = c.observation, rations = c.rations), c)
        }
        assertTrue(vide.references.isEmpty())

        // Dans un autre TD, la fiche reste à remplir
        faux.fiche = buildJsonObject {
            put("title", "Chien")
            put("content", envoi.texte("content"))
            put("correction", complet)
        }.toString()
        val acces = vm.ecran.value.acces.single()
        assertNotNull(vm.reutiliser(acces, acces.files.single(), acces.copy(id = "a2"))).join()
        val versTd = lireJson(faux.appels.last().second)
        assertEquals(envoi.texte("content"), versTd.texte("content"))
        assertEquals(complet, versTd.texte("correction"))

        // Réponse visible tout de suite : rien à remplir
        vm.publierRex(reponse = ReponseMontree.TOUT_DE_SUITE, enonce = enonce)
        assertEquals(complet, lireJson(faux.appels.last().second).texte("content"))
    }

    /** L'étudiant copie l'énoncé dans sa base, y travaille, puis passe au corrigé et revient à sa copie. */
    @Test
    fun lEtudiantCopieLeTdPuisLeCompareAuCorrige() = runBlocking(Dispatchers.Swing) {
        val complet = preparerFichePublique(exporter("ex-rex"))
        val parties = separerCorrige(complet)
        val fiche = "0b9c1f34-2c5d-4e6f-8a7b-1234567890ab"
        val prete = preparerCasRecu(fiche, parties.enonce, emptySet(), emptySet(), titreDuCas = "Cas 1", lecteur = "moi/e")
        val animalId = assertNotNull(prete.animalId)
        assertEquals(fiche, ficheDeTdCopiee(animalId))
        assertNull(ficheDeTdCopiee("ex-rex"))
        // Duplicata d'un cas reçu : pas un TD
        assertNull(ficheDeTdCopiee(prefixeCopieRemise(fiche, 3) + "ex-rex"))

        var montre = false
        val api = object : AppelApi {
            override suspend fun appelJson(methode: String, chemin: String, corps: String?): String {
                assertEquals("GET /public-accesses/corrections/$fiche", "$methode $chemin")
                return buildJsonObject {
                    put("available", true)
                    if (montre) put("content", complet)
                }.toString()
            }
        }
        val modeles = ModelesDeFiche(DonneesVisiteur.ouvrir(assertNotNull(prete.json)))
        modeles.detail.openAnimalIfPresent(animalId, {}) {}
        modeles.detail.navigateTo(AnimalDetailSection.RATIONS)
        val scene = ImageComposeScene(1280, 900, Density(1f), Dispatchers.Swing) {
            VetNutriTheme {
                CopieDeTdView(fiche, modeles.detail, { ClientAccesPublics(api) }) {
                    AnimalDetailView(modeles.detail, modeles.reglages, {})
                }
            }
        }
        suspend fun montrer(texte: String): SemanticsNode {
            var trouve: SemanticsNode? = null
            attendre("« $texte » absent") {
                scene.render(System.nanoTime())
                trouve = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
                    .firstOrNull { n ->
                        n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == texte }
                    }
                trouve != null
            }
            return trouve!!
        }
        suspend fun cliquer(texte: String) =
            assertTrue(assertNotNull(montrer(texte).config[SemanticsActions.OnClick].action).invoke())
        try {
            cliquer(translate("td.corrige"))
            montrer(translate("td.corriges.attente"))
            montre = true
            cliquer(translate("td.corrige"))
            montrer(translate("td.corrige.lectureSeule"))
            montrer(NOM_ANIMAL_ANONYME)
            cliquer(translate("td.maCopie"))
            montrer("Cas 1")
            assertEquals(AnimalDetailSection.RATIONS, modeles.detail.currentSection.value)
            assertFalse(modeles.detail.lectureSeule.value)
        } finally {
            scene.close()
        }
    }

    @Test
    fun lEtudiantOuvreLeTdParSonCode() = essai {
        val appels = mutableListOf<Pair<String, String?>>()
        val vm = MesTdViewModel({
            ClientAccesPublics(object : AppelApi {
                override suspend fun appelJson(methode: String, chemin: String, corps: String?): String {
                    appels += "$methode $chemin" to corps
                    return if ("fileId" in corps.orEmpty()) """{"id":"f1","title":"Cas 1","content":"{}"}"""
                    else """{"title":"TD 3","corrections":false,"files":[{"id":"f1","number":1,"title":"Cas 1",
                        "correction":true}]}"""
                }
            })
        }, Dispatchers.Default)
        assertNull(vm.ouvrir("abc"))
        assertNotNull(vm.ouvrir("https://vetnutri.fr/#tp=abcdefghjk")).join()
        val td = assertNotNull(vm.ecran.value.td)
        assertTrue(td.files.single().correction && !td.corrections)
        var lue: FicheVisitee? = null
        assertNotNull(vm.copier(td.files.single()) { lue = it }).join()
        assertEquals("Cas 1", lue?.title)
        assertEquals("f1", vm.ecran.value.copie)
        vm.copieFinie(null)
        assertNull(vm.ecran.value.copie)
        assertTrue(appels.all { it.first == "POST /public-accesses/read" && "ABCDEFGHJK" in it.second.orEmpty() })
    }

    @Test
    fun serveurAnterieurFonctionMasquee() = essai {
        val vm = enseignant(FauxEnseignant(anterieur = true))
        vm.charger().join()
        assertFalse(vm.ecran.value.visible)
        val sansCompte = AccesPublicsViewModel({ null }, { "" }, Dispatchers.Default)
        sansCompte.charger().join()
        assertFalse(sansCompte.ecran.value.visible)
    }

    private companion object {
        const val FICHE = "Chien en surpoids"
        const val REFUS = "Une fiche en accès public doit être anonymisée."
    }
}
