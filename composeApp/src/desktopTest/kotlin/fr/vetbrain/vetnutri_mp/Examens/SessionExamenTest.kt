package fr.vetbrain.vetnutri_mp.Examens

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import fr.vetbrain.vetnutri_mp.Data.lireFichier
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Modules.BaseDocuments
import fr.vetbrain.vetnutri_mp.Repository.PreferencesRepository
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Theme.VetNutriTheme
import fr.vetbrain.vetnutri_mp.Utils.attendre
import fr.vetbrain.vetnutri_mp.Utils.createPreferencesStorage
import fr.vetbrain.vetnutri_mp.Utils.lireJson
import fr.vetbrain.vetnutri_mp.View.EcranAProjeter
import fr.vetbrain.vetnutri_mp.View.PanneauSession
import fr.vetbrain.vetnutri_mp.ViewModel.CasDeLaBase
import fr.vetbrain.vetnutri_mp.ViewModel.SessionExamenViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing

/** Épreuve sans compte vue de l'enseignant : ce qu'il choisit part au serveur. */
class SessionExamenTest {
    private val depots by lazy { RoomRepositories(BaseDocuments.base) }

    @BeforeTest
    fun francais() = LocalizationManager.initialize("fr")

    private class FauxServeur : AppelApi {
        val envois = mutableListOf<Pair<String, String>>()
        private var cas = ""
        var deuxCas = false
        private var rations = 1
        private var parEtudiant = 1
        private var duree: String = "null"

        override suspend fun appelJson(methode: String, chemin: String, corps: String?): String {
            if (corps != null) envois += "$methode ${chemin.substringAfter("/session")}" to corps
            if (methode == "POST") cas = """{"id":"c1","number":1,"title":"Cas","blank":true,"statement":"x"}"""
            if (methode == "PUT") lireJson(corps!!).let { c ->
                c["proposedRations"]?.let { rations = it.toString().toInt() }
                c["durationMinutes"]?.let { duree = it.toString() }
                c["casesPerStudent"]?.let { parEtudiant = it.toString().toInt() }
            }
            if (deuxCas) cas = cas.substringBefore(",{") + """,{"id":"c2","number":2,"title":"Autre"}"""
            return """{"session":{"code":"ABCDEFGHJK","casesPerStudent":$parEtudiant,"durationMinutes":$duree,
                "candidates":[{"id":"z","identifier":"E-101","name":"Zoé","reviewCode":"ZZZZZYYYYY"}],"proposedRations":$rations,"cases":[$cas]}}"""
        }
    }

    @Test
    fun laFicheSansValeursEtLeNombreDeRations() = runBlocking(Dispatchers.Swing) {
        val fiches = with(depots) {
            SettingsViewModel(
                animalRepository = animalRepository, foodRepository = foodRepository,
                recipeRepository = recipeRepository, referenceEvRepository = referenceRepository,
                equationRepository = equationRepository, biblioRefRepository = biblioRefRepository,
                consultationRepository = consultationRepository, conseilRepository = conseilRepository,
                preferencesRepository = PreferencesRepository(createPreferencesStorage())
            )
        }
        val serveur = FauxServeur()
        val rex = assertNotNull(depots.animalRepository.getAnimalById("ex-rex"))
        val vm = SessionExamenViewModel(
            { ClientExamens(serveur) }, "ecole", "examen",
            CasDeLaBase({ listOf(rex) }, { rex }, fiches::exportAnimalJson), { "https://vetnutri.fr" },
            dispatcher = Dispatchers.Swing
        )
        val examen = ExamenEnLigne(
            "examen", examCode = "N1", exerciseCode = "EX1", title = "Nutrition", opensAt = "2027-01-01T08:00:00Z",
            closesAt = "2027-01-01T10:00:00Z", status = EtatExamen.PUBLIE
        )
        val scene = ImageComposeScene(1000, 900, Density(1f), Dispatchers.Swing) {
            VetNutriTheme { PanneauSession(vm, examen) }
        }
        fun noeuds(): List<SemanticsNode> {
            scene.render(System.nanoTime())
            return scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
        }
        fun SemanticsNode.dit(texte: String) = config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == texte }
        suspend fun cliquer(texte: String) {
            var cible: SemanticsNode? = null
            attendre("« $texte » absent ou inactif") {
                cible = noeuds().lastOrNull {
                    it.dit(texte) && SemanticsActions.OnClick in it.config && SemanticsProperties.Disabled !in it.config
                }
                cible != null
            }
            assertNotNull(cible!!.config[SemanticsActions.OnClick].action).invoke()
        }
        try {
            cliquer(translate("epreuve.cas.choisir"))
            attendre { vm.ecran.value.animaux != null }
            vm.choisirAnimal("ex-rex").join()
            cliquer(translate("ficheARemplir.choix"))
            // Le bouton attend l'énoncé, prérempli
            attendre("énoncé absent") {
                noeuds().any { "kg" in it.config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty() }
            }
            cliquer(translate("epreuve.cas.donner"))
            attendre("cas non montré") { noeuds().any { it.dit(translate("epreuve.cas.aRemplir")) } }
            val (route, corps) = serveur.envois.single()
            assertEquals("POST /cases", route)
            val envoi = lireJson(corps)
            assertEquals("true", envoi["blank"].toString())
            assertTrue("kg" in envoi.texte("statement").orEmpty())
            val consultation = lireFichier(envoi.texte("content")).animals.single().consultations.single()
            assertTrue(consultation.weightKg == null && consultation.observation.isEmpty())

            vm.demanderLesRations(3).join()
            assertEquals("PUT " to """{"proposedRations":3}""", serveur.envois.last())
            attendre("nombre non montré") {
                noeuds().any { it.config.getOrNull(SemanticsProperties.EditableText)?.text == "3" || it.dit("3") }
            }

            // Deux cas : un au sort d'office, ou les deux
            serveur.deuxCas = true
            vm.charger().join()
            attendre("tirage non dit") { noeuds().any { it.dit(translate("epreuve.cas.auSort", "2")) } }
            vm.donnerDesCas(0).join()
            assertEquals("PUT " to """{"casesPerStudent":0}""", serveur.envois.last())
            attendre("tous les cas, non dit") { noeuds().any { it.dit(translate("epreuve.cas.tous", "2")) } }

            // Chacun à son heure : plus de code commun, mais un code par étudiant, et du temps à donner
            assertTrue(noeuds().any { it.dit(translate("epreuve.projeter")) })
            vm.fixerLaDuree(60).join()
            assertEquals("PUT " to """{"durationMinutes":60}""", serveur.envois.last())
            attendre("code commun encore là") { noeuds().none { it.dit(translate("epreuve.projeter")) } }
            assertEquals(
                "E-101\tZoé\tZZZZZ-YYYYY\thttps://vetnutri.fr/#examen=ZZZZZYYYYY",
                vm.codesPersonnels(assertNotNull(vm.ecran.value.session))
            )
            cliquer(translate("epreuve.etudiant.temps"))
            cliquer(translate("epreuve.etudiant.temps.donner"))
            attendre("temps non donné") { serveur.envois.last() == "POST /candidates/z/time" to """{"minutes":15}""" }
        } finally {
            scene.close()
        }
    }

    /** L'écran projeté dans la salle : le code en entier et le temps restant, sur un écran large comme étroit. */
    @Test
    fun lEcranAProjeter() = runBlocking(Dispatchers.Swing) {
        val maintenant = Clock.System.now()
        for ((largeur, hauteur) in listOf(1280 to 720, 400 to 800)) for (ouvert in listOf(true, false)) {
            val debut = if (ouvert) maintenant - 1.hours else maintenant + 1.hours
            val examen = ExamenEnLigne(
                id = "e", examCode = "NUT1", exerciseCode = "EX1", title = "Nutrition clinique",
                instructions = "Consigne réservée", opensAt = debut.toString(),
                closesAt = (maintenant + 2.hours + 30.seconds).toString(), status = "publie"
            )
            val scene = ImageComposeScene(largeur, hauteur, Density(1f), Dispatchers.Swing) {
                VetNutriTheme { EcranAProjeter(examen, "ABCDEFGHJK", lienDExamen("https://vetnutri.fr", "ABCDEFGHJK")) {} }
            }
            try {
                fun textes() = scene.semanticsOwners
                    .flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                    .filter { it.config.getOrNull(SemanticsProperties.Text) != null }
                    .associateBy { n -> n.config[SemanticsProperties.Text].joinToString("") { it.text } }
                attendre("code absent") {
                    scene.render(System.nanoTime())
                    "ABCDE-FGHJK" in textes()
                }
                val lus = textes()
                val code = lus.getValue("ABCDE-FGHJK")
                assertTrue(code.positionInRoot.x + code.size.width <= largeur, "code coupé, $largeur")
                assertTrue(translate("epreuve.projeter.aide", "https://vetnutri.fr") in lus)
                assertEquals(ouvert, translate("epreuve.restant", "2 h 00") in lus)
                assertTrue(lus.keys.none { "Consigne" in it })
            } finally {
                scene.close()
            }
        }
    }
}
