package fr.vetbrain.vetnutri_mp.Localization

import fr.vetbrain.vetnutri_mp.Data.Labelable
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.EquationType
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMin
import fr.vetbrain.vetnutri_mp.Enumer.NutrientOther
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Enumer.ProfilEvolutif
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.StadePhysio
import fr.vetbrain.vetnutri_mp.Enumer.TypeConsultation
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Sync.messageDuServeur
import fr.vetbrain.vetnutri_mp.Utils.exigerLeServeur
import fr.vetbrain.vetnutri_mp.Utils.racineDepot
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

private val dossierSources = File(racineDepot, "composeApp/src")

/** Textes de l'interface dans [langue] : clé → texte. */
internal fun textes(langue: String): Map<String, String> {
    val fichier = File(dossierSources, "commonMain/resources/strings_$langue.json")
    return Json.decodeFromString<LocalizedStrings>(fichier.readText()).translations
}

/** Chacune des [cles] a un texte dans les trois langues. */
internal fun verifierTextes(cles: Collection<String>) {
    for (langue in listOf("fr", "en", "zh")) assertEquals(emptySet(), cles.toSet() - textes(langue).keys, langue)
}

/** Textes de l'interface : clés présentes dans chaque langue, valeurs insérées, unités, refus du serveur. */
class TraductionsTest {

    private fun cles(langue: String): Set<String> = textes(langue).keys

    /** Fichiers Kotlin de l'application, toutes plateformes. */
    private val sources: List<File> by lazy {
        dossierSources.listFiles().orEmpty().filter { it.name.endsWith("Main") }
            .flatMap { dossier -> dossier.walkTopDown().filter { it.extension == "kt" } }
    }

    @AfterTest
    fun francais() = LocalizationManager.initialize("fr")

    @Test
    fun cleAbsenteDUneLangue_afficheLAnglaisPuisLeFrancaisPasLaCle() {
        // Le titre des fenêtres de Visual Basic, qui n'écrit pas le chinois, n'y est pas traduit
        LocalizationManager.initialize("zh")
        val titre = "documents.fenetre.titre"
        assertEquals(textes("en").getValue(titre), LocalizationManager.translate(titre))
        assertEquals("整个畜群", LocalizationManager.translate("troupeau.troupeauEntier"))
        LocalizationManager.initialize("en")
        assertEquals("Whole herd", LocalizationManager.translate("troupeau.troupeauEntier"))
        assertEquals("cle.inexistante", LocalizationManager.translate("cle.inexistante"))
        LocalizationManager.initialize("fr")
        assertEquals("Troupeau entier", LocalizationManager.translate("troupeau.troupeauEntier"))
    }

    /** Version web : la langue du navigateur vaut choix, tant que rien d'autre n'est enregistré. */
    @Test
    fun langueDuDemarrageGardeeSansChoixEnregistre() = runBlocking {
        val maison = System.getProperty("user.home")
        val dossier = Files.createTempDirectory("vetnutri-langue").toFile()
        System.setProperty("user.home", dossier.path)
        try {
            LocalizationManager.initialize("en")
            LocalizationManager.loadLocale()
            assertEquals("Whole herd", LocalizationManager.translate("troupeau.troupeauEntier"))
            // Langue sans traduction : le français
            LocalizationManager.initialize("de")
            LocalizationManager.loadLocale()
            assertEquals("fr", LocalizationManager.currentLocale)
        } finally {
            System.setProperty("user.home", maison)
            dossier.deleteRecursively()
        }
    }

    /** Version web : les textes se téléchargent avant l'affichage ; sans eux, la langue en cours reste. */
    @Test
    fun langueChoisie_prepareeAvantAffichage_sinonInchangee() = runBlocking {
        val maison = System.getProperty("user.home")
        val dossier = Files.createTempDirectory("vetnutri-langue").toFile()
        System.setProperty("user.home", dossier.path)
        val preparees = mutableListOf<String>()
        try {
            LocalizationManager.initialize("fr")
            LocalizationManager.preparerLangue = {
                assertEquals("fr", LocalizationManager.currentLocale)
                preparees += it
            }
            LocalizationManager.choisir("langue-absente")
            assertEquals("fr", LocalizationManager.currentLocale)
            LocalizationManager.choisir("en")
            assertEquals("Whole herd", LocalizationManager.translate("troupeau.troupeauEntier"))
            assertEquals(listOf("langue-absente", "en"), preparees)
        } finally {
            LocalizationManager.preparerLangue = {}
            LocalizationManager.initialize("fr")
            System.setProperty("user.home", maison)
            dossier.deleteRecursively()
        }
    }

    @Test
    fun clesUtiliseesDansLeCode_existentEnFrancaisEtEnAnglais() {
        val fr = cles("fr")
        val en = cles("en")
        val formes = listOf(
            Regex("translate\\(\\s*\"([A-Za-z0-9_.+-]+)\""), Regex("\"([A-Za-z0-9_.+-]+)\"\\.translate\\(\\)")
        )
        val utilisees = sources.flatMap { source ->
            val texte = source.readText()
            formes.flatMap { forme -> forme.findAll(texte).map { it.groupValues[1] to source.name } }
        }.filterNot { (cle, _) -> cle.endsWith(".") } // préfixes complétés à l'exécution
        val manquantes = utilisees.filter { (cle, _) -> cle !in fr || cle !in en }.distinct()
        assertTrue(manquantes.isEmpty(), "Clés absentes de strings_fr/en.json : $manquantes")
    }

    /** Une clé absente s'afficherait telle quelle à l'écran. */
    @Test
    fun constantesDeCles_ontUnTexte() {
        val fr = cles("fr")
        val source = sources.single { it.name == "LocalizationKeys.kt" }.readText()
        val constantes = Regex("""val \w+\s*=\s*"([^"]+)"""").findAll(source).map { it.groupValues[1] }.toList()
        assertTrue(constantes.size > 500)
        assertEquals(emptyList(), constantes.filter { it !in fr }, "Constantes sans texte")
        assertEquals(cles("en"), fr, "Le français et l'anglais ont les mêmes clés")
    }

    /** Le chinois est complet, sauf ce que Visual Basic (windows-1252) et pdfLaTeX n'écrivent pas. */
    @Test
    fun chinois_completSaufLesTextesDesModules() {
        val prefixesDesModules = listOf("documents.macro.", "documents.latex.sty.")
        val sansChinois = cles("fr").filter { cle ->
            cle == "documents.fenetre.titre" || prefixesDesModules.any { cle.startsWith(it) }
        }.toSet()
        // L'onglet des modules est un fichier XML : il reste en chinois
        assertEquals(emptyList(), (cles("fr") - cles("zh") - sansChinois).sorted(), "Textes sans chinois")
        assertEquals(emptyList(), (cles("zh") - cles("fr")).sorted(), "Textes chinois sans français")
    }

    /** « UI » s'écrit « IU » hors du français, à l'écran seulement : les fichiers gardent « UI ». */
    @Test
    fun unitesInternationales_dansLaLangueDeLInterface() {
        for ((langue, attendue) in listOf("fr" to "UI", "en" to "IU", "zh" to "IU")) {
            LocalizationManager.initialize(langue)
            for (n in listOf(NutrientVitam.VITA, NutrientVitam.VITD, NutrientVitam.VITE)) {
                assertEquals(attendue, n.ue.symbole, langue)
                assertEquals(attendue, uniteLisible(n.unite), langue)
                assertEquals("UI", n.ue.displayName, "le code du fichier ne change pas")
            }
            assertEquals("mg", uniteLisible("mg"), langue)
        }
        // Une vue ne montre pas le code de l'unité : elle passe par « symbole » ou « uniteLisible »
        // (documents : FichesLimitesTest)
        val code = Regex("""\.(ue|unite)\.displayName|\$\{(n|nutrient|nutriment|it)\.unite\}""")
        val dossiers = listOf("View", "Components", "Export").map { "/vetnutri_mp/$it/" }
        val fautives = sources.filter { source -> dossiers.any { it in source.invariantSeparatorsPath } }
            .flatMap { source ->
                source.readLines().filter { code.containsMatchIn(it) && "uniteLisible" !in it }
                    .map { "${source.name} : ${it.trim()}" }
            }
        assertEquals(emptyList(), fautives)
    }

    /** Un texte affiché ne montre ni « \\n » ni « \\" », et l'anglais n'est pas du français oublié. */
    @Test
    fun textes_sansEchappementNiFrancaisOublie() {
        for (langue in listOf("fr", "en", "zh")) {
            val echappes = textes(langue).filterValues { "\\n" in it || "\\\"" in it }.keys
            assertEquals(emptySet(), echappes, "Échappement visible ($langue)")
        }
        val mots = "le|la|les|des|du|une|est|et|dans|pour|avec|sans|aux|Ajouter|Supprimer|Modifier|Aucune?|Erreur|" +
            "Chargement"
        val francais = Regex("""\b($mots)\b|\b[ldnsc]'[a-z]{3}""", RegexOption.IGNORE_CASE)
        val francaisOublie = textes("en").filter { (cle, texte) ->
            cle != "settings.language.fr" && francais.containsMatchIn(texte)
        }
        assertEquals(emptyMap(), francaisOublie, "Textes anglais restés en français")
    }

    /** Les valeurs insérées (%1$s…) d'un texte sont les mêmes dans toutes les langues proposées. */
    @Test
    fun valeursInserees_identiquesDansChaqueLangue() {
        val repere = Regex("""%\d\$[sd]""")
        val fr = textes("fr")
        for (langue in listOf("en", "zh")) {
            val ecarts = textes(langue).filter { (cle, texte) ->
                val attendus = repere.findAll(fr.getValue(cle)).map { it.value }.toSet()
                val presents = repere.findAll(texte).map { it.value }.toSet()
                // Le chinois n'a pas de pluriel : la marque du pluriel des unités y manque à dessein
                val sansPluriel = langue == "zh" && cle.startsWith("alimentItem.unit.")
                if (sansPluriel) !attendus.containsAll(presents) else attendus != presents
            }.keys
            assertEquals(emptySet(), ecarts, "Valeurs insérées différentes du français ($langue)")
        }
    }

    /** Le serveur ne répond qu'en français : chacun de ses refus a un texte pour les autres langues. */
    @Test
    fun refusDuServeur_ontUnTexte() {
        exigerLeServeur()
        val raccourcis = "badRequest|unauthorized|forbidden|notFound|conflict|gone"
        val motif = Regex("""ApiException(?:::(?:$raccourcis))?\(\s*(?:\d+\s*,\s*)?'([a-z][a-z_0-9]+)'""")
        val codes = File(racineDepot, "server/src").walkTopDown().filter { it.extension == "php" }
            .flatMap { fichier -> motif.findAll(fichier.readText()).map { it.groupValues[1] } }.toSet()
        assertTrue(codes.size > 100, "codes lus : ${codes.size}")
        val connues = cles("fr")
        assertEquals(emptyList(), codes.filter { "serveur.$it" !in connues }.sorted())
        val identifiants = "Adresse ou mot de passe incorrect."
        val propre = "Message propre au serveur."
        LocalizationManager.initialize("en")
        assertEquals("Wrong email address or password.", messageDuServeur("invalid_credentials", identifiants, 401))
        assertEquals(propre, messageDuServeur("code_inconnu", propre, 422))
        LocalizationManager.initialize("fr")
        assertEquals(identifiants, messageDuServeur("invalid_credentials", identifiants, 401))
        assertEquals("Ressource introuvable.", messageDuServeur("", "", 404))
    }

    /** Un nutriment, une unité ou un stade s'affiche par son nom traduit, jamais par son code ni en français. */
    @Test
    fun libellesDesEnumerations_sontTraduits() {
        val nutriments: List<Nutrient> = NutrientMain.entries + NutrientMacro.entries + NutrientMin.entries +
            NutrientVitam.entries + NutrientLipid.entries + AAEnum.entries + NutrientOther.entries +
            NutrientAnalysis.entries
        val autres: List<Labelable> = StadePhysio.entries + Reflevel.entries + UnitReqEnum.entries +
            TypeExpressionBesoin.entries + Espece.entries + FoodKind.entries + EquationType.entries +
            TypeConsultation.entries + ProfilEvolutif.entries
        fun estUnCode(nom: String) = nom.length > 4 && nom == nom.uppercase() && nom.all(Char::isLetter)
        for (langue in listOf("fr", "en")) {
            LocalizationManager.initialize(langue)
            val codes = nutriments.map { nomTraduitNutriment(it) }.filter(::estUnCode)
            assertEquals(emptyList(), codes, "Codes affichés ($langue)")
        }
        val accentues = Regex("[àâçéèêëîïôùûœ]", RegexOption.IGNORE_CASE)
        val noms = nutriments.map { nomTraduitNutriment(it) } + autres.map { it.translateEnum() }
        assertEquals(emptyList(), noms.filter(accentues::containsMatchIn))
        assertEquals("Growth", StadePhysio.CROISSANCE.translateEnum())
        assertEquals("per kg body weight", TypeExpressionBesoin.PAR_KG.translateEnum())
        assertEquals("Ash", nomTraduitNutriment(NutrientMain.CENDRE))
    }
}
