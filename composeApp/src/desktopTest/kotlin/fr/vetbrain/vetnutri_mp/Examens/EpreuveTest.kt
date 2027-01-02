package fr.vetbrain.vetnutri_mp.Examens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ChoixFichePublique
import fr.vetbrain.vetnutri_mp.Data.NOM_ANIMAL_ANONYME
import fr.vetbrain.vetnutri_mp.Data.corrigerLesReponses
import fr.vetbrain.vetnutri_mp.Data.enonceDesValeurs
import fr.vetbrain.vetnutri_mp.Data.estUnCasDe
import fr.vetbrain.vetnutri_mp.Data.exerciceDuCas
import fr.vetbrain.vetnutri_mp.Data.identifiantEtudiant
import fr.vetbrain.vetnutri_mp.Data.jsonEchange
import fr.vetbrain.vetnutri_mp.Data.lireFichier
import fr.vetbrain.vetnutri_mp.Data.preparerFichePublique
import fr.vetbrain.vetnutri_mp.Data.sansValeurs
import fr.vetbrain.vetnutri_mp.EnLigne.InstantaneTexte
import fr.vetbrain.vetnutri_mp.Enumer.Sex
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Modules.BaseDocuments
import fr.vetbrain.vetnutri_mp.Repository.PreferencesRepository
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.configurerClientSync
import fr.vetbrain.vetnutri_mp.Utils.attendre
import fr.vetbrain.vetnutri_mp.Utils.createPreferencesStorage
import fr.vetbrain.vetnutri_mp.Utils.lireJson
import fr.vetbrain.vetnutri_mp.View.AnimalEditView
import fr.vetbrain.vetnutri_mp.View.AppEpreuve
import fr.vetbrain.vetnutri_mp.View.dureeLisible
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailSection
import fr.vetbrain.vetnutri_mp.ViewModel.Enregistrement
import fr.vetbrain.vetnutri_mp.ViewModel.EpreuveViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.PhaseEpreuve
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import java.io.IOException
import java.util.Collections
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Épreuve sans compte, vue du poste de l'étudiant : entrée, enregistrement, remise, pannes et fin. */
class EpreuveTest {
    private val depots by lazy { RoomRepositories(BaseDocuments.base) }

    @BeforeTest
    fun francais() = LocalizationManager.initialize("fr")

    private fun essai(faire: suspend () -> Unit) = runBlocking(Dispatchers.Default) { withTimeout(60_000) { faire() } }

    private suspend fun cas(): String {
        val reglages = with(depots) {
            SettingsViewModel(
                animalRepository = animalRepository, foodRepository = foodRepository,
                recipeRepository = recipeRepository, referenceEvRepository = referenceRepository,
                equationRepository = equationRepository, biblioRefRepository = biblioRefRepository,
                consultationRepository = consultationRepository, conseilRepository = conseilRepository,
                preferencesRepository = PreferencesRepository(createPreferencesStorage())
            )
        }
        val rex = assertNotNull(depots.animalRepository.getAnimalById("ex-rex"))
        val choix = ChoixFichePublique(avecCorrige = false, avecRationActuelle = true)
        return preparerFichePublique(reglages.exportAnimalJson(rex), choix)
    }

    private companion object {
        const val CORRIGE = """{"questions":[{"id":"q","type":"single","text":"Excès principal ?","points":2,"choices":[
            {"text":"Phosphore","correct":true},{"text":"Fer","correct":false}]}],"answers":{"q":{"choices":[1]}}}"""
        const val NOTE = """{"score":12,"maxScore":20,"comment":"Bon travail","detail":[
            {"label":"Ration équilibrée","points":3,"maxPoints":4},
            {"label":"Excès principal ?","points":0,"maxPoints":2}]}"""
    }

    private class Memoire(override var jeton: String? = null) : MemoireDuPoste

    /** Faux serveur : une session, un étudiant « E-101 ». [avance] : son horloge sur celle du poste. */
    private class FauxServeur(
        cas: String, private val avance: Duration = Duration.ZERO, autresCas: List<String> = emptyList()
    ) {
        /** Ce que le serveur garde d'un cas. */
        inner class Cas(val id: String, val contenu: String) {
            var brouillon: String? = null
            var rendue: String? = null
            var reponses = buildJsonObject { }
            var valide = false
        }

        val lesCas = (listOf(cas) + autresCas).mapIndexed { i, c -> Cas("c${i + 1}", c) }
        private val premier = lesCas.first()
        val brouillon get() = premier.brouillon
        val rendue get() = premier.rendue
        val reponses get() = premier.reponses
        val requetes: MutableList<HttpRequestData> = Collections.synchronizedList(mutableListOf())
        var fin = Clock.System.now() + 1.hours
        var jeton: String? = null
        var panne = false
        var questions = emptyList<String>()
        var notesPubliees = false
        var rations = 1

        /** Départ individuel : ce que l'identité à confirmer dit du temps. */
        var temps = ""

        /** Énoncé d'une fiche à remplir ; null : la fiche a ses valeurs. */
        var enonce: String? = null

        /** Questions d'après le cas : données une fois qu'il est validé. */
        private fun visibles(c: Cas) = questions.filter { c.valide || !it.startsWith("apres") }

        /** La remise arrive, mais pas sa réponse. */
        var reponsePerdue = false

        private fun epreuve(avecJeton: Boolean = false) = buildJsonObject {
            if (avecJeton) put("token", jeton)
            put("title", "Nutrition clinique")
            put("instructions", "Calculez la ration.")
            put("proposedRations", rations)
            put("closesAt", (fin + avance).toString())
            put("serverTime", (Clock.System.now() + avance).toString())
            put("identifier", "E-101")
            put("name", "Zoé Martin")
            putJsonArray("cases") { lesCas.forEach { add(leCas(it)) } }
        }.toString()

        private fun leCas(c: Cas) = buildJsonObject {
            put("id", c.id)
            put("blank", enonce != null)
            put("statement", enonce)
            put("questionsAfter", questions.any { it.startsWith("apres") })
            put("validatedAt", if (c.valide) "2026-12-13T12:00:00Z" else null)
            put("answers", c.reponses)
            putJsonArray("questions") {
                visibles(c).forEach { q ->
                    addJsonObject {
                        put("id", q)
                        put("placement", if (q.startsWith("apres")) "after" else "during")
                        put("type", if (q.endsWith("qcm")) "single" else "short")
                        put("text", "Énoncé $q")
                        put("points", 2)
                        putJsonArray("choices") { if (q.endsWith("qcm")) listOf("Oui", "Non").forEach { add(it) } }
                    }
                }
            }
            put("savedAt", if (c.brouillon == null) null else Clock.System.now().toString())
        }

        private fun corps(r: HttpRequestData) = jsonEchange.parseToJsonElement((r.body as TextContent).text).jsonObject
        private fun JsonObject.cas() = lesCas.single { it.id == getValue("case").jsonPrimitive.content }
        private fun JsonObject.copie() = getValue("copy").jsonPrimitive.content
        private fun JsonObject.reponses() = getValue("answers").jsonObject

        private fun refus(statut: HttpStatusCode, code: String) =
            statut to """{"error":"$code","message":"Refus $code."}"""

        private fun traiter(r: HttpRequestData): Pair<HttpStatusCode, String> {
            val suite = "${r.method.value} ${r.url.encodedPath.removePrefix("/api/v1/exam-session")}"
            if (suite == "POST /login") return when {
                Clock.System.now() >= fin -> refus(HttpStatusCode.Conflict, "exam_closed")
                jeton != null -> refus(HttpStatusCode.Conflict, "exam_candidate_connected")
                lireJson((r.body as TextContent).text)["confirmed"].toString() != "true" ->
                    HttpStatusCode.OK to """{"title":"Nutrition clinique","identifier":"E-101","name":"Zoé Martin"$temps}"""
                else -> {
                    jeton = "a".repeat(64)
                    HttpStatusCode.OK to epreuve(avecJeton = true)
                }
            }
            if (suite == "POST /review") return if (!notesPubliees) refus(HttpStatusCode.Conflict, "exam_grades_not_published")
            else HttpStatusCode.OK to buildJsonObject {
                put("title", "Nutrition clinique")
                put("identifier", "E-101")
                putJsonArray("copies") {
                    lesCas.forEach { c ->
                        addJsonObject {
                            put("submittedAt", "2026-12-13T12:00:00Z")
                            put("copy", c.rendue ?: c.contenu)
                            put("answers", jsonEchange.parseToJsonElement(CORRIGE))
                            put("result", jsonEchange.parseToJsonElement(NOTE))
                        }
                    }
                }
            }.toString()
            if (jeton == null || r.headers["X-Exam-Token"] != jeton)
                return refus(HttpStatusCode.Unauthorized, "exam_candidate_disconnected")
            return when (suite) {
                "GET " -> HttpStatusCode.OK to epreuve()
                "GET /copy" -> HttpStatusCode.OK to buildJsonObject { 
                    val c = lesCas.single { it.id == r.url.parameters["case"] }
                    put("copy", c.brouillon ?: c.contenu)
                }.toString()
                "PUT /answers" -> {
                    corps(r).run { cas().reponses = reponses() }
                    HttpStatusCode.OK to epreuve()
                }
                "POST /validate" -> {
                    corps(r).run {
                        if (!cas().valide) cas().brouillon = copie()
                        cas().valide = true
                        cas().reponses = reponses()
                    }
                    if (reponsePerdue) throw IOException("coupure")
                    HttpStatusCode.OK to epreuve()
                }
                "PUT /copy" -> corps(r).run {
                    if (cas().valide) refus(HttpStatusCode.Conflict, "exam_case_validated") else {
                        cas().brouillon = copie()
                        HttpStatusCode.OK to epreuve()
                    }
                }
                "POST /submit" -> {
                    corps(r).getValue("copies").jsonArray.map { it.jsonObject }.forEach {
                        it.cas().rendue = it.copie()
                        it.cas().reponses = it.reponses()
                    }
                    jeton = null
                    if (reponsePerdue) throw IOException("coupure")
                    HttpStatusCode.OK to """{"submittedAt":"2026-12-13T12:00:00Z","reviewCode":"RELRELRELR"}"""
                }
                else -> refus(HttpStatusCode.NotFound, "not_found")
            }
        }

        private val http = HttpClient(MockEngine { r ->
            requetes += r
            if (panne) throw IOException("réseau coupé")
            val (statut, corps) = traiter(r)
            respond(corps, statut, headersOf("Content-Type", "application/json"))
        }) { configurerClientSync() }
        val poste = PosteExamen(http, "https://exemple.test")
    }

    private fun page(
        serveur: FauxServeur, memoire: Memoire = Memoire(), periode: Duration = 1.hours, etalement: Duration = Duration.ZERO
    ) = EpreuveViewModel(
        serveur.poste, memoire, { InstantaneTexte("") }, Dispatchers.Default, periode, etalement
    )

    private suspend fun EpreuveViewModel.composer(): EpreuveViewModel {
        assertNotNull(entrer("https://vetnutri.fr/#examen=ABCDE-FGHJK", " E-101 ")).join()
        assertNull(ecran.value.erreur)
        assertEquals("Zoé Martin", ecran.value.aConfirmer?.name)
        assertEquals(PhaseEpreuve.ENTREE, ecran.value.phase, "rien ne s'ouvre avant la confirmation")
        assertNotNull(confirmer()).join()
        assertNull(ecran.value.erreur)
        assertEquals(PhaseEpreuve.COMPOSITION, ecran.value.phase)
        return this
    }

    private suspend fun EpreuveViewModel.renommer(nom: String) {
        val d = assertNotNull(ecran.value.fiche).donnees
        d.animaux.saveAnimal(assertNotNull(d.animaux.getAnimalById(d.animalId)).copy(nom = nom))
    }

    private fun nomDansLaCopie(copie: String?) = lireFichier(assertNotNull(copie)).animals.single().name

    @Test
    fun leCasGardeLaRationActuelleSansLeCorrige() = essai {
        val donnees = lireFichier(cas())
        val rations = donnees.animals.single().consultations.flatMap { it.rations }
        assertTrue(rations.isNotEmpty(), "la ration actuelle est la situation initiale")
        assertTrue(rations.all { it.isCurrent })
        assertEquals(rations.flatMap { r -> r.items.map { it.foodId } }.toSet(), donnees.foods.map { it.uuid }.toSet())
        assertTrue(donnees.animals.single().consultations.all { it.report.isEmpty() })
    }

    @Test
    fun entrerComposerRendre() = essai {
        val serveur = FauxServeur(cas())
        val memoire = Memoire()
        val page = page(serveur, memoire)
        assertNull(page.entrer("ABC", "E-101"), "un code trop court ne part pas au serveur")
        page.composer()
        assertEquals("Zoé Martin", page.ecran.value.epreuve?.name)
        assertNotNull(memoire.jeton)

        assertFalse(page.relever(demander = false), "rien n'a changé : rien ne part")
        assertNull(serveur.brouillon)
        page.renommer("Modifié")
        assertTrue(page.relever(demander = false))
        assertEquals("Modifié", nomDansLaCopie(serveur.brouillon))
        assertNull(serveur.rendue)

        page.renommer("Rendu")
        page.rendre().join()
        assertEquals("Rendu", nomDansLaCopie(serveur.rendue))
        val fin = page.ecran.value
        assertEquals(PhaseEpreuve.FINIE, fin.phase)
        assertTrue(fin.rendue)
        // Rien ne reste sur un poste que le suivant utilisera
        assertNull(memoire.jeton)
        assertNull(fin.fiche)
        for (r in serveur.requetes)
            for (secret in listOf("Cookie", "X-CSRF-Token", "Authorization")) assertNull(r.headers[secret], secret)
    }

    @Test
    fun laPageRechargeeReprendLaCopieEnregistree() = essai {
        val serveur = FauxServeur(cas())
        val memoire = Memoire()
        page(serveur, memoire).composer().apply {
            renommer("Avant")
            relever(demander = false)
        }
        val apres = page(serveur, memoire)
        assertNotNull(apres.reprendre()).join()
        val d = assertNotNull(apres.ecran.value.fiche).donnees
        assertEquals("Avant", d.animaux.getAnimalById(d.animalId)?.nom)
    }

    @Test
    fun laRationProposeeNeManquePlus() = essai {
        val page = page(FauxServeur(cas())).composer()
        assertEquals(listOf(translate("epreuve.manque.ration")), page.manques(), "la ration actuelle ne compte pas")
        val donnees = assertNotNull(page.ecran.value.fiche).donnees
        val consultation = donnees.consultations.getConsultationsForAnimal(donnees.animalId).first { it.rations.isNotEmpty() }
        val proposee = consultation.rations.first().copyToConsultation(consultation.uuid, 2)
        donnees.consultations.saveConsultation(
            consultation.copy(rations = (consultation.rations + proposee).toMutableList())
        )
        assertTrue(page.manques().isEmpty())
    }

    /** L'enseignant fixe le nombre de rations : trop ou trop peu se dit, et zéro ne demande rien. */
    @Test
    fun leNombreDeRationsDemandeSeVerifie() = essai {
        val serveur = FauxServeur(cas()).apply { rations = 2 }
        val page = page(serveur).composer()
        fun ecart(proposees: Int) = listOf(translate("epreuve.manque.rations", "$proposees", "2"))
        assertEquals(ecart(0), page.manques())
        val donnees = assertNotNull(page.ecran.value.fiche).donnees
        suspend fun proposer(parent: String? = null): String {
            val c = donnees.consultations.getConsultationsForAnimal(donnees.animalId).first { it.rations.isNotEmpty() }
            val r = c.rations.first { it.actual }.copyToConsultation(c.uuid, 2).copy(refRationParente = parent)
            donnees.consultations.saveConsultation(c.copy(rations = (c.rations + r).toMutableList()))
            return r.uuid
        }
        val premiere = proposer()
        assertEquals(ecart(1), page.manques())
        proposer(premiere)
        assertEquals(ecart(1), page.manques(), "une étape de plan va avec sa ration")
        proposer()
        assertTrue(page.manques().isEmpty())
        proposer()
        assertEquals(ecart(3), page.manques())

        assertTrue(page(FauxServeur(cas()).apply { rations = 0 }).composer().manques().isEmpty())
    }

    /** La fiche donnée sans valeurs s'ouvre, se remplit (identité comprise) et se rend comme une autre. */
    @Test
    fun uneFicheSansValeursSeRemplit() = essai {
        val pleine = cas()
        val serveur = FauxServeur(sansValeurs(pleine)).apply {
            enonce = enonceDesValeurs(pleine)
            rations = 0
        }
        val page = page(serveur).composer()
        assertEquals(
            listOf("poids", "actuelle", "reference").map { translate("epreuve.manque.$it") }, page.manques()
        )
        val fiche = assertNotNull(page.ecran.value.fiche)
        val d = fiche.donnees
        val vide = assertNotNull(d.animaux.getAnimalById(d.animalId))
        assertNull(vide.sexe())
        fiche.detail.updateAnimal(vide.copy(race = "Beagle", sexId = Sex.FEMELLE_STERILISEE.id))
        withTimeout(5_000) { while (d.animaux.getAnimalById(d.animalId)?.race != "Beagle") delay(20) }
        val c = d.consultations.getConsultationsForAnimal(d.animalId).first { it.rations.isNotEmpty() }
        assertTrue(c.rations.single().actual && c.rations.single().alimentMutableList.isEmpty())
        val ration = c.rations.single()
        attendre("aliments donnés absents") { fiche.detail.availableFoods.value.isNotEmpty() }
        val aliment = fiche.detail.availableFoods.value.first()
        val repas = AlimentRation(quantite = 100.0, aliment = aliment, refAlimUnif = aliment.uuid)
        d.consultations.saveConsultation(
            c.copy(
                weight = 12.5, referenceGeneraleId = "ref",
                rations = mutableListOf(ration.copy(alimentMutableList = mutableListOf(repas)))
            )
        )
        assertEquals(emptyList(), page.manques())
        page.rendre().join()
        val rendu = lireFichier(assertNotNull(serveur.rendue)).animals.single()
        assertEquals("Beagle", rendu.breed)
        assertEquals(12.5, rendu.consultations.first { it.rations.isNotEmpty() }.weightKg)
    }

    /** Un aliment propre à l'enseignant, cité dans l'énoncé, se trouve à l'ajout, même copie rouverte. */
    @Test
    fun lesAlimentsDeLEnonceSeTrouvent() = essai {
        val serveur = FauxServeur(sansValeurs(cas()))
        val donnes = lireFichier(sansValeurs(cas())).foods.map { it.uuid }.toSet()
        assertTrue(donnes.isNotEmpty())
        val memoire = Memoire()
        suspend fun verifier(page: EpreuveViewModel) {
            val detail = assertNotNull(page.ecran.value.fiche).detail
            attendre("aliments donnés absents de la liste") {
                detail.availableFoods.value.map { it.uuid }.containsAll(donnes)
            }
        }
        val page = page(serveur, memoire).composer()
        verifier(page)
        page.renommer("Rex")
        assertTrue(page.relever(demander = false))
        val reprise = page(serveur, memoire)
        assertNotNull(reprise.reprendre()).join()
        assertEquals("Rex", nomDansLaCopie(serveur.brouillon))
        verifier(reprise)
    }

    /** L'identité tapée mais pas encore enregistrée part avec la copie ; annulée, non. */
    @Test
    fun lIdentiteEnCoursDeSaisieNEstPasPerdue() = runBlocking(Dispatchers.Swing) {
        for (annuler in listOf(false, true)) {
            val animal = AnimalEv(nom = "Rex")
            val gardes = mutableListOf<AnimalEv>()
            var visible by mutableStateOf(true)
            val scene = ImageComposeScene(900, 1400, Density(1f), Dispatchers.Swing) {
                if (visible) AnimalEditView(animal, {}, { visible = false }, onQuitter = { gardes += it })
            }
            fun noeuds(): List<SemanticsNode> {
                scene.render(System.nanoTime())
                return scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
            }
            try {
                val champ = noeuds().first { it.config.getOrNull(SemanticsProperties.EditableText)?.text == "Rex" }
                champ.config[SemanticsActions.SetText].action?.invoke(AnnotatedString("Filou"))
                attendre("saisie absente") {
                    noeuds().any { it.config.getOrNull(SemanticsProperties.EditableText)?.text == "Filou" }
                }
                if (annuler) noeuds().first { n ->
                    n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == translate("general.cancel") }
                }.config[SemanticsActions.OnClick].action?.invoke() else visible = false
                attendre("formulaire encore là") { noeuds().none { it.config.contains(SemanticsProperties.EditableText) } }
                assertEquals(if (annuler) emptyList() else listOf("Filou"), gardes.map { it.nom })
            } finally {
                scene.close()
            }
        }
    }

    @Test
    fun lesQuestionsPendantPuisApresLeCas() = essai {
        val serveur = FauxServeur(cas()).apply { questions = listOf("pendant-qcm", "apres-courte") }
        val memoire = Memoire()
        val page = page(serveur, memoire).composer()
        assertEquals(listOf("pendant-qcm"), page.ecran.value.cas?.questions?.map { it.id })
        assertTrue(assertNotNull(page.ecran.value.cas).aValider)
        assertEquals(
            listOf(translate("epreuve.manque.ration"), translate("epreuve.manque.questions", "1")), page.manques()
        )
        page.repondre("pendant-qcm", ReponseQuestion(choices = listOf(1)))
        assertEquals(listOf(translate("epreuve.manque.ration")), page.manques())
        assertTrue(page.relever(demander = false))
        assertNull(serveur.brouillon, "seules les réponses partent")
        assertTrue("pendant-qcm" in serveur.reponses)
        assertFalse(page.relever(demander = false))

        page.renommer("Validé")
        page.valider().join()
        val apres = page.ecran.value
        assertEquals(PhaseEpreuve.COMPOSITION, apres.phase)
        assertEquals("Validé", nomDansLaCopie(serveur.brouillon))
        assertEquals(listOf("pendant-qcm", "apres-courte"), apres.cas?.questions?.map { it.id })
        val fiche = assertNotNull(apres.fiche)
        assertTrue(fiche.detail.lectureSeule.value, "le cas reste lisible, sans changer")
        assertEquals(AnimalDetailSection.QUESTIONS, fiche.detail.currentSection.value, "les questions s'ouvrent d'elles-mêmes")
        assertEquals(listOf(translate("epreuve.manque.questions", "1")), page.manques())

        // Rechargée, la page montre toujours le cas en lecture seule, et les réponses
        page.repondre("apres-courte", ReponseQuestion(text = "Trop de phosphore"))
        page.relever(demander = false)
        val relue = page(serveur, memoire)
        assertNotNull(relue.reprendre()).join()
        assertTrue(assertNotNull(relue.ecran.value.fiche).detail.lectureSeule.value)
        assertEquals("Trop de phosphore", relue.ecran.value.reponses["apres-courte"]?.text)
        assertTrue(relue.manques().isEmpty())
        relue.rendre().join()
        assertTrue(relue.ecran.value.rendue)
        assertEquals(setOf("pendant-qcm", "apres-courte"), serveur.reponses.keys)
    }

    /** Trois cas : chacun garde sa copie, ses réponses et sa validation ; ils se rendent ensemble. */
    @Test
    fun plusieursCasSeTraitentSansSeMelanger() = essai {
        val serveur = FauxServeur(cas(), autresCas = listOf(cas(), cas())).apply {
            questions = listOf("pendant-courte", "apres-courte")
        }
        val memoire = Memoire()
        val page = page(serveur, memoire).composer()
        assertEquals(3, page.ecran.value.ouverts.size)
        page.renommer("Un")
        page.repondre("pendant-courte", ReponseQuestion(text = "A"))
        page.choisirLeCas(1)
        assertNull(page.ecran.value.reponses["pendant-courte"], "la même question se pose pour chaque cas")
        page.renommer("Deux")
        page.repondre("pendant-courte", ReponseQuestion(text = "B"))
        page.choisirLeCas(7)
        assertEquals(1, page.ecran.value.courant)

        // Les deux cas modifiés s'enregistrent, même celui qui n'est plus affiché ; le troisième n'envoie rien
        assertTrue(page.relever(demander = false))
        assertEquals(listOf("Un", "Deux"), serveur.lesCas.take(2).map { nomDansLaCopie(it.brouillon) })
        assertNull(serveur.lesCas[2].brouillon)
        assertFalse(page.relever(demander = false))

        // Un cas validé ailleurs est refusé, sans retenir les autres
        serveur.lesCas[0].valide = true
        page.choisirLeCas(0)
        page.renommer("Trop tard")
        page.choisirLeCas(1)
        page.renommer("Deux bis")
        assertFalse(page.relever(demander = false))
        assertEquals(listOf("Un", "Deux bis"), serveur.lesCas.take(2).map { nomDansLaCopie(it.brouillon) })

        // Valider le cas affiché ne change que lui
        assertTrue(page.manques().none { it.startsWith("Cas") }, "seul le cas à valider se regarde")
        page.valider().join()
        val lectures = page.ecran.value.ouverts.map { it.fiche.detail.lectureSeule.value }
        assertEquals(listOf(true, true, false), lectures)
        assertEquals(1, page.ecran.value.courant)

        // À la remise, ce qui manque se dit cas par cas
        val manques = page.manques()
        assertTrue("Cas 3 : ${translate("epreuve.manque.validation")}" in manques, manques.toString())
        assertTrue("Cas 1 : ${translate("epreuve.manque.questions", "1")}" in manques, manques.toString())

        val reprise = page(serveur, memoire)
        assertNotNull(reprise.reprendre()).join()
        assertEquals(listOf("A", "B", null), reprise.ecran.value.ouverts.map { it.reponses["pendant-courte"]?.text })
        reprise.choisirLeCas(2)
        reprise.renommer("Trois")
        reprise.rendre().join()
        assertTrue(reprise.ecran.value.rendue)
        assertEquals("Trois", nomDansLaCopie(serveur.lesCas[2].rendue))
        assertTrue(serveur.lesCas.all { it.rendue != null })

        serveur.notesPubliees = true
        val relecture = page(serveur)
        assertNotNull(relecture.relire("RELRE-LRELR")).join()
        assertEquals(36.0 to 60.0, relecture.ecran.value.corrigee?.total)
        relecture.choisirLeCas(2)
        val d = assertNotNull(relecture.ecran.value.fiche).donnees
        assertEquals("Trois", d.animaux.getAnimalById(d.animalId)?.nom)
    }

    /** La validation arrive, pas sa réponse ; l'étudiant revient à sa copie : elle se montre validée. */
    @Test
    fun uneValidationSansReponseSeRetrouve() = essai {
        val serveur = FauxServeur(cas()).apply {
            questions = listOf("apres-courte")
            reponsePerdue = true
        }
        val page = page(serveur).composer()
        page.valider().join()
        assertEquals(PhaseEpreuve.REMISE, page.ecran.value.phase)
        assertTrue(page.ecran.value.validation)
        page.revenir()
        page.renommer("Trop tard")
        page.relever(demander = true)
        page.relever(demander = true)
        assertNotNull(page.ecran.value.cas?.validatedAt)
        assertEquals(Enregistrement.A_JOUR, page.ecran.value.enregistrement)
        assertTrue(assertNotNull(page.ecran.value.fiche).detail.lectureSeule.value)
    }

    @Test
    fun uneCoupureNePerdRien() = essai {
        val serveur = FauxServeur(cas())
        val page = page(serveur).composer()
        page.renommer("Coupure")
        serveur.panne = true
        assertFalse(page.relever(demander = false))
        assertEquals(Enregistrement.ECHEC, page.ecran.value.enregistrement)
        page.rendre().join()
        assertEquals(PhaseEpreuve.REMISE, page.ecran.value.phase)
        assertNotNull(page.ecran.value.erreur)
        page.revenir()
        assertEquals(PhaseEpreuve.COMPOSITION, page.ecran.value.phase)
        serveur.panne = false
        assertTrue(page.relever(demander = false))
        assertEquals("Coupure", nomDansLaCopie(serveur.brouillon))
        assertEquals(Enregistrement.A_JOUR, page.ecran.value.enregistrement)
    }

    @Test
    fun uneRemiseArriveeSansReponseSeDit() = essai {
        val serveur = FauxServeur(cas()).apply { reponsePerdue = true }
        val page = page(serveur).composer()
        page.rendre().join()
        assertEquals(PhaseEpreuve.REMISE, page.ecran.value.phase)
        page.rendre().join()
        assertEquals(translate("epreuve.remiseAVerifier"), page.ecran.value.message)
        assertNotNull(serveur.rendue)
    }

    @Test
    fun lePosteCoupeParLEnseignantSArrete() = essai {
        val serveur = FauxServeur(cas())
        val memoire = Memoire()
        val page = page(serveur, memoire).composer()
        serveur.jeton = null
        page.relever(demander = true)
        assertEquals(PhaseEpreuve.FINIE, page.ecran.value.phase)
        assertFalse(page.ecran.value.rendue)
        assertNull(memoire.jeton)
    }

    /** L'horloge du poste retarde de trois heures sur le serveur ; l'enseignant prolonge, puis l'heure passe. */
    @Test
    fun laCopiePartDElleMemeALaFin() = essai {
        val serveur = FauxServeur(cas(), avance = 3.hours)
        val page = page(serveur, periode = 200.milliseconds, etalement = 50.milliseconds)
        serveur.fin = Clock.System.now() + 30.minutes
        page.composer()
        assertTrue(assertNotNull(page.restant()) in 29.minutes..30.minutes)
        page.renommer("Fin")
        attendre("copie non enregistrée") { serveur.brouillon != null }
        serveur.fin = Clock.System.now() + 1.seconds
        attendre("copie non rendue") { page.ecran.value.phase == PhaseEpreuve.FINIE }
        assertTrue(page.ecran.value.rendue)
        assertEquals("Fin", nomDansLaCopie(serveur.rendue))
    }

    @Test
    fun uneEpreuveCloseSeDitACoteDuCode() = essai {
        val serveur = FauxServeur(cas()).apply { fin = Clock.System.now() - 1.minutes }
        val page = page(serveur)
        assertNotNull(page.entrer("ABCDEFGHJK", "E-101")).join()
        assertEquals(PhaseEpreuve.ENTREE, page.ecran.value.phase)
        assertEquals("Refus exam_closed.", page.ecran.value.erreur)
    }

    /** Identifiant d'un autre : l'étudiant le retape, sans avoir rien réservé. */
    @Test
    fun leNomSeConfirmeEnSEngageant() = runBlocking(Dispatchers.Swing) {
        val serveur = FauxServeur(cas())
        val page = EpreuveViewModel(serveur.poste, Memoire(), { InstantaneTexte("") }, Dispatchers.Swing)
        val scene = ImageComposeScene(800, 700, Density(1f), Dispatchers.Swing) { AppEpreuve({ page }, null, {}) }
        fun noeuds(): List<SemanticsNode> {
            scene.render(System.nanoTime())
            return scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
        }
        fun noeud(texte: String) = noeuds().single { n ->
            n.config.getOrNull(SemanticsActions.OnClick) != null &&
                n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == texte }
        }
        fun bloque() = noeud(translate("epreuve.commencer")).config.getOrNull(SemanticsProperties.Disabled) != null
        fun textes() = noeuds().flatMap { n ->
            n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                listOfNotNull(n.config.getOrNull(SemanticsProperties.EditableText)?.text)
        }
        fun toucher(texte: String) = noeud(texte).config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        try {
            // Départ individuel : le temps s'annonce avant de commencer, puis ce qu'il en reste
            for ((commence, cle) in listOf(false to "temps", true to "tempsCourt")) {
                serveur.temps = ""","remainingSeconds":3600,"started":$commence"""
                assertNotNull(page.entrer("ABCDEFGHJK", "E-101")).join()
                assertTrue(translate("epreuve.confirmer.$cle", "1 h 00") in textes(), cle)
                noeud(translate(if (commence) "epreuve.reprendre" else "epreuve.commencer"))
                page.refuserIdentite()
            }
            serveur.temps = ""
            assertNotNull(page.entrer("ABCDEFGHJK", "E-101")).join()
            toucher(translate("epreuve.confirmer.pasMoi"))
            assertNull(page.ecran.value.aConfirmer)
            assertNull(serveur.jeton)
            val lus = textes()
            assertTrue(translate("epreuve.confirmer.refuse", "E-101") in lus)
            assertTrue("ABCDE-FGHJK" in lus, "le code ne se retape pas")
            assertNotNull(page.entrer("ABCDEFGHJK", "E-101")).join()
            assertTrue(bloque(), "pas d'entrée sans engagement")
            assertTrue(textes().none { "1 h 00" in it }, "tous ensemble : pas de temps à annoncer")
            toucher(translate("epreuve.confirmer.engagement", "Zoé Martin"))
            assertFalse(bloque())
            toucher(translate("epreuve.confirmer.corriger"))
            assertTrue(bloque(), "l'engagement se reprend au nom corrigé")
            noeuds().single { it.config.getOrNull(SemanticsActions.SetText) != null }
                .config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString("Zoé Martins "))
            toucher(translate("epreuve.confirmer.engagement", "Zoé Martins"))
            assertFalse(bloque())
            toucher(translate("epreuve.commencer"))
            attendre("épreuve fermée") { page.ecran.value.phase == PhaseEpreuve.COMPOSITION }
            val entree = serveur.requetes.last { it.url.encodedPath.endsWith("/login") }
            assertEquals("Zoé Martins", lireJson((entree.body as TextContent).text)["name"]?.jsonPrimitive?.content)
        } finally {
            scene.close()
        }
    }

    /** L'épreuve se dessine, sur ordinateur et sur téléphone, sans export ni Paramètres. */
    @Test
    fun laPageSeDessine() = runBlocking(Dispatchers.Swing) {
        val cas = cas()
        for ((largeur, hauteur) in listOf(1280 to 900, 390 to 844)) {
            val serveur = FauxServeur(cas, autresCas = listOf(cas)).apply { enonce = "Chienne de 12 kg." }
            serveur.lesCas[1].valide = true
            val page = EpreuveViewModel(serveur.poste, Memoire(), { InstantaneTexte("") }, Dispatchers.Swing)
            val scene = ImageComposeScene(largeur, hauteur, Density(1f), Dispatchers.Swing) {
                AppEpreuve({ page }, "ABCDEFGHJK", {})
            }
            fun textes(): List<String> {
                scene.render(System.nanoTime())
                return scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                    .flatMap { n: SemanticsNode -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
            }
            try {
                attendre("entrée absente, $largeur") { translate("epreuve.intro") in textes() }
                assertNotNull(page.entrer("ABCDEFGHJK", "E-101")).join()
                page.confirmer()
                attendre("épreuve absente, $largeur") { "Nutrition clinique" in textes() && NOM_ANIMAL_ANONYME in textes() }
                val lus = textes()
                assertTrue("E-101 · Zoé Martin" in lus)
                assertTrue(translate("examens.rendreCopie") in lus)
                assertTrue(translate("epreuve.rations", "1") in lus)
                assertTrue(lus.any { "Calculez la ration." in it } && "Chienne de 12 kg." in lus, "consigne et énoncé")
                fun noeud(texte: String) = scene.semanticsOwners
                    .flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                    .first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == texte } }
                    .boundsInRoot
                val fiche = noeud(translate("animalDetail.identification"))
                if (largeur == 1280) assertTrue(noeud("Chienne de 12 kg.").left > fiche.right, "énoncé à côté de la fiche")
                // D'un cas à l'autre : le second, validé, ne se modifie plus
                assertTrue("Cas 1" in lus)
                fun modifiable() = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                    .any { translate("general.edit") in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
                fun choisir(nom: String) = scene.semanticsOwners
                    .flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
                    .first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == nom } }
                    .config[SemanticsActions.OnClick].action?.invoke()
                choisir("Cas 2 · ${translate("epreuve.cas.valide.court")}")
                attendre("second cas modifiable, $largeur") { textes().isNotEmpty() && !modifiable() }
                choisir("Cas 1")
                attendre("premier cas non revenu, $largeur") { textes().isNotEmpty() && modifiable() }
                val icones = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                    .flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
                assertTrue(translate("general.edit") in icones, "l'identité d'une fiche vide se saisit")
                assertFalse(translate("general.delete") in icones, "l'animal de l'épreuve ne se supprime pas")
                for (absent in listOf("settings.title", "animalDetail.exportAnimal", "commun.retour"))
                    assertFalse(translate(absent) in lus, absent)
            } finally {
                scene.close()
            }
        }
    }

    /** La copie corrigée se relit, avec la note et le corrigé, sans pouvoir changer. */
    @Test
    fun relireSaCopieCorrigee() = runBlocking<Unit>(Dispatchers.Swing) {
        val serveur = FauxServeur(cas())
        val page = EpreuveViewModel(serveur.poste, Memoire(), { InstantaneTexte("") }, Dispatchers.Swing, 1.hours, Duration.ZERO)
        page.composer()
        page.rendre().join()
        assertEquals("RELRELRELR", page.ecran.value.codeDeRelecture)

        val relecture = EpreuveViewModel(serveur.poste, Memoire(), { InstantaneTexte("") }, Dispatchers.Swing)
        assertNotNull(relecture.relire("RELRE-LRELR")).join()
        assertEquals("Refus exam_grades_not_published.", relecture.ecran.value.erreur)
        serveur.notesPubliees = true
        assertNotNull(relecture.relire("RELRE-LRELR")).join()
        assertEquals(PhaseEpreuve.RELECTURE, relecture.ecran.value.phase)
        assertTrue(assertNotNull(relecture.ecran.value.fiche).detail.lectureSeule.value)
        val corrigee = assertNotNull(relecture.ecran.value.corrigee).copies.single()
        assertEquals(listOf("Ration équilibrée"), corrigee.criteres.map { it.label })
        assertEquals(listOf(0.0), corrigee.notesDesQuestions.map { it.points })

        val scene = ImageComposeScene(1280, 900, Density(1f), Dispatchers.Swing) { AppEpreuve({ relecture }, null, {}) }
        try {
            attendre("correction absente") {
                scene.render(System.nanoTime())
                val textes = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                    .flatMap { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
                listOf(
                    "Bon travail", "0 / 2", "3 / 4", translate("examens.note", "12", "20"),
                    translate("epreuve.relecture.reponse", "Fer"), translate("notation.questions.attendue", "Phosphore"),
                    NOM_ANIMAL_ANONYME
                ).all { it in textes }
            }
        } finally {
            scene.close()
        }
    }

    /** QCM corrigé seul, réponse courte à noter, et points gardés tant que la réponse ne change pas. */
    @Test
    fun correctionDesReponses() {
        fun choix(vararg bons: Boolean) = bons.mapIndexed { i, b -> ChoixPropose("R$i", b) }
        val unique = QuestionExamen("u", type = TypeQuestion.UN_CHOIX, text = "?", points = 2.0, choices = choix(true, false))
        val multiple = QuestionExamen(
            "m", type = TypeQuestion.PLUSIEURS_CHOIX, text = "?", points = 3.0, choices = choix(true, true, true, false)
        )
        val courte = QuestionExamen("c", text = "?", points = 4.0, expected = "Phosphore")
        fun points(q: QuestionExamen, vararg coches: Int) =
            corrigerLesReponses(ReponsesRendues(listOf(q), mapOf(q.id to ReponseQuestion(choices = coches.toList()))))
                .single().autoPoints
        assertEquals(listOf(2.0, 0.0, 0.0), listOf(points(unique, 0), points(unique, 1), points(unique)))
        assertEquals(listOf(3.0, 0.0), listOf(points(multiple, 0, 1, 2), points(multiple, 0, 1)))
        val partielle = multiple.copy(partial = true)
        assertEquals(
            listOf(2.0, 1.0, 0.0), listOf(points(partielle, 0, 1), points(partielle, 0, 1, 3), points(partielle, 3))
        )

        fun rendue(texte: String?) = ReponsesRendues(listOf(courte), mapOf("c" to ReponseQuestion(text = texte)))
        val aNoter = corrigerLesReponses(rendue("Le phosphore")).single()
        assertTrue(aNoter.aNoter)
        val notee = aNoter.copy(manualPoints = 3.5)
        assertEquals(3.5, corrigerLesReponses(rendue("Le phosphore"), listOf(notee)).single().points)
        assertTrue(corrigerLesReponses(rendue("Le sodium"), listOf(notee)).single().aNoter, "réponse changée : à revoir")
        assertEquals(0.0, corrigerLesReponses(rendue(null)).single().autoPoints, "sans réponse : zéro d'office")

        assertTrue(unique.complete && multiple.complete && courte.complete)
        assertFalse(unique.copy(choices = choix(true, true)).complete)
        assertFalse(courte.copy(points = 0.0).complete)
        assertEquals("EX", exerciceDuCas("EX", null))
        assertTrue(estUnCasDe(exerciceDuCas("EX", 12), "ex"))
        assertFalse(estUnCasDe("EX", "EX") || estUnCasDe("EX-", "EX") || estUnCasDe("EX-b", "EX"))
    }

    @Test
    fun listeColleeCodesEtIdentite() {
        val liste = "E-101\tMartin\tZoé\n\n \"E-20\" ; Ali Bensaïd ;\nE-3\ne-3, doublon\n"
        val attendus = listOf("E-101" to "Martin Zoé", "E-20" to "Ali Bensaïd", "E-3" to null)
        assertEquals(attendus, lireListeEtudiants(liste).map { it.identifier to it.name })
        val lien = lienDExamen("https://vetnutri.fr/", "ABCDEFGHJK")
        assertEquals("https://vetnutri.fr/#examen=ABCDEFGHJK", lien)
        assertEquals("ABCDEFGHJK", codeDExamen(lien))
        assertEquals("ABCDEFGHJK", codeDExamen("abcde-fghjk"))
        assertNull(codeDExamen("abc"))

        val copie = CopieRemise("r1", "", withoutAccount = true, displayName = "Zoé Martin", studentNumber = "E-101")
        assertEquals("E-101 (Zoé Martin)", identifiantEtudiant(copie))
        assertEquals("E-101", identifiantEtudiant(copie.copy(displayName = null)))
        assertEquals("Zoé Martin", identifiantEtudiant(copie.copy(withoutAccount = false)), "numéro déclaré : pas sûr")

        assertEquals(listOf("1 h 05", "42 min", "4:07"), listOf(65.minutes, 42.5.minutes, 247.seconds).map(::dureeLisible))
    }
}
