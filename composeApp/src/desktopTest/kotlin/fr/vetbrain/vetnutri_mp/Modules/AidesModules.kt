package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import fr.vetbrain.vetnutri_mp.Components.AlimentsAffiches
import fr.vetbrain.vetnutri_mp.Components.OutilDocuments
import fr.vetbrain.vetnutri_mp.Components.PoidsAffiche
import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.DonneesInitiales
import fr.vetbrain.vetnutri_mp.Data.FoodApi
import fr.vetbrain.vetnutri_mp.Data.get
import fr.vetbrain.vetnutri_mp.DataBase.AppDatabase
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Outils.ExportPaquetR
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Theme.VetNutriTheme
import fr.vetbrain.vetnutri_mp.Utils.attendre
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** Base fictive du paquet R, partagée par les tests des modules : la remplir prend quelques secondes. */
internal object BaseDocuments {
    val base: AppDatabase by lazy { runBlocking { nouvelle() } }

    /** La même base, avec de quoi remplir un graphique d'aliments. */
    val catalogue: AppDatabase by lazy {
        val aliments = ApiEnvelope(
            version = "essai", generatedAtEpochMs = 0, animals = emptyList(), foods = alimentsParMarque.values.flatten()
        )
        runBlocking {
            nouvelle().also { RoomRepositories(it).exportImportRepository.importAll(aliments).requireComplete() }
        }
    }

    /** Une base d'exemple à soi, qu'un test peut remplir. */
    suspend fun nouvelle(): AppDatabase {
        LocalizationManager.initialize("fr")
        return ExportPaquetR.baseExemple(DonneesInitiales.fichier)
    }

    /** Vingt aliments complets pour chien par marque, répartis dans le catalogue livré. */
    private val alimentsParMarque: Map<String, List<FoodApi>> by lazy {
        val complets = DonneesInitiales.lire().foods
            .filter { it.kind == "COMPLET" && "CHIEN" in it.species && (it["PROTEINE"] ?: 0.0) > 0 }
        listOf("Hill", "Purina", "Royal Canin").associateWith { marque ->
            val aliments = complets.filter { marque in it.brand.orEmpty() }
            aliments.filterIndexed { i, _ -> i % (aliments.size / 20) == 0 }.take(20)
        }
    }

    fun aliments(marque: String, n: Int): List<String> = alimentsParMarque.getValue(marque).take(n).map { it.uuid }
}

/** Un fil pour la fenêtre et le test, comme dans l'application : à deux, un ancien aperçu finit parfois en dernier. */
internal val filUnique = Dispatchers.Default.limitedParallelism(1)

private val SORTIE: File? = System.getenv("VETNUTRI_MODULES_SORTIE")?.let(::File)

/**
 * Socle des tests des modules : interface en français, tâches de fond arrêtées à la fin, [dossier] jetable. Le dossier
 * nommé par VETNUTRI_MODULES_SORTIE garde sous [nom] tout ce qu'un test y écrit, pour regarder les figures ou compiler
 * le LaTeX.
 */
abstract class SocleModules(private val nom: String, fil: CoroutineDispatcher = Dispatchers.Default) {
    protected val dossier: File = Files.createTempDirectory("vetnutri-$nom").toFile()
    protected val travail = CoroutineScope(SupervisorJob() + fil)

    /** Ce que le test écrit sera gardé : écrire aussi ce qui ne sert qu'à être regardé. */
    protected val garde: Boolean = SORTIE != null

    @BeforeTest
    fun francais() = LocalizationManager.initialize("fr")

    @AfterTest
    fun nettoyer() {
        travail.cancel()
        LocalizationManager.initialize("fr")
        SORTIE?.let { dossier.copyRecursively(File(it, nom), overwrite = true) }
        dossier.deleteRecursively()
    }

    /**
     * Dessine [contenu] jusqu'à ce que plus rien ne change, puis donne ses éléments à [verifier]. Sur le fil de Swing,
     * comme l'application : Compose y range ses rectangles peu après chaque image.
     */
    internal suspend fun dessiner(
        nom: String, largeur: Int, hauteur: Int, contenu: @Composable () -> Unit,
        verifier: (List<SemanticsNode>) -> Unit
    ) = withContext(Dispatchers.Swing) {
        val scene = ImageComposeScene(largeur, hauteur, Density(1f), Dispatchers.Swing) { VetNutriTheme { contenu() } }
        scene.use {
            var images = 0
            var calmes = 0
            // Une animation sans fin n'empêche pas de regarder l'écran
            while (calmes < 3 && images < 100) {
                scene.render(images++ * 100_000_000L)
                delay(10)
                calmes = if (scene.hasInvalidations()) 0 else calmes + 1
            }
            if (garde) {
                val png = assertNotNull(scene.render(images * 100_000_000L).encodeToData())
                File(dossier, "$nom.png").writeBytes(png.bytes)
            }
            verifier(scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) })
        }
    }

    /** La fenêtre de choix, son aperçu prêt : elle se dessine, et son bouton de fermeture reste dans l'écran. */
    internal suspend fun montrer(
        nom: String, f: ChoixModulesViewModel, largeur: Int, hauteur: Int = 790,
        verifier: (List<SemanticsNode>) -> Unit = {}
    ) {
        val mode = f.attendre {
            if (it.mode == ModeChoix.ANIMAL) it.contenu != null else it.aJour && it.apercu !is Apercu.Attente
        }.mode
        val contenu = @Composable { if (mode == ModeChoix.COPIE) ContenuEnLigne(f) {} else ContenuBureau(f) {} }
        dessiner(nom, largeur, hauteur, contenu) { noeuds ->
            val insere = mode != ModeChoix.LIBRE && mode != ModeChoix.COPIE
            val fermer = noeuds.quiMontre(translate(if (insere) "general.cancel" else "general.close"))
            assertNotNull(fermer, "$nom : pas de bouton pour fermer")
            assertTrue(fermer.positionInRoot.y + fermer.size.height <= hauteur, "$nom : bouton hors de l'écran")
            verifier(noeuds)
        }
    }
}

/** Élément dont le texte est exactement [texte]. */
internal fun List<SemanticsNode>.quiMontre(texte: String): SemanticsNode? =
    firstOrNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == texte } == true }

/** État de la fenêtre dès que [condition] est vraie ; une erreur montrée arrête l'attente et le test. */
internal suspend fun ChoixModulesViewModel.attendre(condition: (EtatChoix) -> Boolean): EtatChoix =
    withTimeout(30_000) { etat.first { it.erreur != null || condition(it) } }.also { assertNull(it.erreur) }

/** Outil des documents sans effet : un test redéfinit ce qu'il observe. */
internal open class OutilMuet : OutilDocuments {
    @Composable
    override fun Reglages() = Unit
    override fun montrerAnimal(animal: String, consultation: String?, ration: String?, enTableau: Boolean) = Unit
    override fun montrerPoids(animal: String, consultation: String?, poids: PoidsAffiche) = Unit
    override fun montrerAliments(aliments: AlimentsAffiches) = Unit
}

/** Ce que fait la macro d'un document : déposer sa demande dans le dossier d'[echange], puis lire la réponse. */
internal class Macro(private val echange: File) {
    suspend fun attendreOuvert() = attendre { File(echange, ProtocoleOffice.OUVERT).exists() }

    /** La demande apparaît entière, sous son nom définitif. */
    fun deposer(numero: String, octets: ByteArray) {
        val provisoire = File(echange, "$numero.nouveau").apply { writeBytes(octets) }
        assertTrue(provisoire.renameTo(File(echange, "$numero${ProtocoleOffice.DEMANDE}")))
    }

    fun deposer(numero: String, vararg lignes: String) =
        deposer(numero, ProtocoleOffice.coder(lignes.joinToString("\r\n")).toByteArray())

    /** Lignes et colonnes de la réponse, attendue sans limite : c'est au test d'en poser une. */
    suspend fun reponse(numero: String): List<List<String>> {
        val reponse = File(echange, "$numero${ProtocoleOffice.REPONSE}")
        while (!reponse.exists()) delay(10)
        val texte = reponse.readText()
        assertTrue(texte.all { it.code in 32..126 }, "Une seule ligne d'ASCII")
        return ProtocoleOffice.decoder(texte).split("\n").map { it.split("\t") }
    }

    suspend fun demander(numero: String, vararg lignes: String): List<List<String>> {
        deposer(numero, *lignes)
        return reponse(numero)
    }

    /** Mise à jour d'un document : ses [lignes] « dossier=… » et « element=… ». */
    suspend fun actualiser(numero: String, vararg lignes: String): List<List<String>> =
        demander(numero, "module=word", "action=actualiser", *lignes)

    /** Fait tourner un logiciel par lien, tous sur le même dossier, le temps de [faire]. */
    fun logicielOuvert(vararg liens: LienDocuments, faire: suspend CoroutineScope.() -> Unit) =
        runBlocking(Dispatchers.Default) {
            val surveillances = liens.map { launch { it.surveiller() } }
            try {
                attendreOuvert()
                withTimeout(60_000) { faire() }
            } finally {
                surveillances.forEach { it.cancelAndJoin() }
            }
        }
}

/**
 * Demande écrite par vetnutri.sty pendant la compilation de [tex], puis attente de sa réponse. [objet] : « figure=… »
 * ou « tableau=… » ; [sortie] : dossier de sortie de la compilation.
 */
internal suspend fun demanderLatex(
    tex: File, numero: Int, animal: String, objet: String = "", sortie: File = tex.parentFile
) {
    File(sortie, "vetnutri-demande.txt")
        .writeText("demande=$numero\nanimal=$animal\nconsultation=\n$objet\nfin=\n")
    val reponse = File(tex.parentFile, "vetnutri/reponse.txt")
    attendre { reponse.readText().trim() == "$numero" }
}

private val COULEUR_DEFINIE = Regex("""\\definecolor\{(\w+)}""")
private val COULEUR_CITEE = Regex("vetnutri[a-z]{2}")

/** Rien de ce qui est collé ne demande le module LaTeX : couleurs définies, accolades fermées. */
internal fun verifierLatex(code: String) {
    assertFalse("\\vn" in code, code)
    assertTrue(accoladesFermees(code), code)
    assertEquals(
        COULEUR_DEFINIE.findAll(code).mapTo(HashSet()) { it.groupValues[1] },
        COULEUR_CITEE.findAll(code).mapTo(HashSet()) { it.value }
    )
}

/** Autant d'accolades ouvertes que fermées, sans compter celles qui s'impriment. */
internal fun accoladesFermees(code: String): Boolean =
    code.replace("\\{", "").count { it == '{' } == code.replace("\\}", "").count { it == '}' }

/** Le tableau en R, suivi d'une ligne qui arrête R s'il n'y lit pas toutes les lignes. */
internal fun TableauModule.codeRVerifie() = "${codeR()}stopifnot(nrow(vetnutri) == ${lignes.size})\n"

/** Document LaTeX complet autour de [corps], à compiler à la main pour le regarder. */
internal fun documentLatex(
    corps: CharSequence, marge: String = "2cm",
    polices: String = "\\usepackage[utf8]{inputenc}\n\\usepackage[T1]{fontenc}"
): String = listOf(
    "\\documentclass{article}", "\\usepackage[a4paper,margin=$marge]{geometry}", polices,
    "\\usepackage[french]{babel}", "\\usepackage{tikz}", "\\usepackage{array,booktabs,longtable,tabularx}",
    "\\begin{document}", "$corps\\end{document}\n"
).joinToString("\n")
