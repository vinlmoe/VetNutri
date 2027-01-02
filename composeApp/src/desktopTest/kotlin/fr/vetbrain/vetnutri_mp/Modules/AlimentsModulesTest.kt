package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Components.AlimentsAffiches
import fr.vetbrain.vetnutri_mp.Components.LocalOutilDocuments
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.PreferencesRepository
import fr.vetbrain.vetnutri_mp.Theme.VetNutriTheme
import fr.vetbrain.vetnutri_mp.Utils.PreferencesStorage
import fr.vetbrain.vetnutri_mp.Utils.attendre
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphiqueAlimentsView
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** Analyse graphique d'aliments, reprise dans un document. */
class AlimentsModulesTest : SocleModules("aliments", filUnique) {
    private val enregistres = Enregistres(CarnetEnMemoire(), CarnetEnMemoire())

    private fun source() = SourceBureau(BaseDocuments.catalogue)

    private fun ids(marque: String, n: Int): List<String> =
        BaseDocuments.aliments(marque, n).also { assertEquals(n, it.size, marque) }

    private suspend fun analyse(aliments: List<String>, groupeB: List<String> = emptyList()): AnalyseAliments {
        val c = source().dossier("ex-rex", "ex-rex-c2").consultation
        return AnalyseAliments(
            "essai", "Aliments de l'essai", aliments, groupeB, reference = c.referenceGeneraleId.orEmpty(),
            consultation = c.uuid
        )
    }

    private suspend fun lire(nom: String, genre: Genre) =
        assertNotNull(source().contenuLibre(nom, genre, enregistres), nom)

    @Test
    fun chaqueElementSeDessineEtSEcrit() = runBlocking {
        val analyse = analyse(ids("Hill", 18) + ids("Purina", 8), ids("Royal Canin", 14))
        enregistres.analyses.enregistrer(analyse.copy(nomA = "Hill's et Purina", nomB = "Royal Canin"))
        val figures = listOf(
            "barres", "barres.CAL.ms", "nuage", "nuage.PHOS+PROTEINE", "boites", "boites.CAP+PROTP+densite.ms",
            "besoins"
        )
        for (langue in listOf("fr", "en")) {
            LocalizationManager.initialize(langue)
            for (nom in figures) {
                val f = assertNotNull(lire("analyse.essai.$nom", Genre.FIGURE).figure(), nom)
                assertTrue(f.description.isNotBlank() && "documents." !in f.description, f.description)
                f.ecrirePng(File(dossier, "$langue-$nom.png"))
                f.ecrirePdf(File(dossier, "$langue-$nom.pdf"))
                assertTrue(f.hauteur < 26, "$nom tient dans une page")
            }
            for (nom in listOf("composition", "composition.ZN+SE.ms", "boites", "besoins")) {
                val t = assertNotNull(lire("analyse.essai.$nom", Genre.TABLEAU).tableau(), nom)
                assertTrue(t.lignes.all { it.cellules.size == t.colonnes.size })
                assertTrue((listOf(t.titre) + t.notes + t.colonnes.map { it.entete }).none { "documents." in it })
                File(dossier, "$langue-$nom.tex").writeText(t.latex())
                File(dossier, "$langue-$nom.html").writeText(t.html())
            }
        }
    }

    @Test
    fun lesNumerosDesignentLeMemeAlimentPartout() = runBlocking {
        val a = analyse(ids("Hill", 12))
        val d = source().donneesAliments(a, false)
        assertEquals((1..12).map { it.toString() }, d.aliments.map { it.repere })
        val densites = d.aliments.map { it.donnees.densiteEnergetique }
        assertEquals(densites.sortedDescending(), densites)
        assertTrue(d.rations.isNotEmpty(), "Les rations de la consultation se placent parmi les aliments")
        val t = assertNotNull(d.tableau(NomAliments("essai", ElementAliments.COMPOSITION)))
        assertEquals(d.aliments.map { it.repere } + d.rations.map { it.repere }, t.lignes.map { it.cellules[0] })
        assertEquals(
            listOf("documents.aliments.lesAliments", "documents.aliments.rations").map { translate(it) },
            t.lignes.map { it.groupe }.distinct()
        )
        // Une ration retirée de l'écran ne revient pas dans le document
        val retirees = d.rations.map { it.donnees.aliment.uuid }
        val sans = source().donneesAliments(a.copy(retirees = retirees), false)
        assertEquals(emptyList(), sans.rations.map { it.nom })
    }

    @Test
    fun lesValeursSontCellesDeLEcran() = runBlocking {
        val a = analyse(ids("Hill", 5))
        for (seche in listOf(false, true)) {
            val d = source().donneesAliments(a, seche)
            val mesures = MesureAliment.toutes().associateBy { it.cle }
            for (p in d.aliments) {
                suspend fun lire(cle: String) =
                    assertNotNull(mesures.getValue(cle).lire(d.lecture, p.donnees), "${p.nom} : $cle")
                assertEquals(p.donnees.proteinePer1000Kcal, lire("PROTEINE"), 1e-6, p.nom)
                assertEquals(p.donnees.densiteEnergetique, lire("densite"), 1e-9, p.nom)
                assertEquals(lire("CAL") / lire("PHOS"), lire("CAP"), 1e-9, p.nom)
            }
        }
    }

    @Test
    fun unNomFauxEstExplique() = runBlocking {
        enregistres.analyses.enregistrer(analyse(ids("Hill", 3)))
        assertNull(source().contenuLibre("poids", Genre.FIGURE, enregistres))
        for ((nom, genre) in listOf(
            "analyse.autre.barres" to Genre.FIGURE, "analyse.essai" to Genre.FIGURE,
            "analyse.essai.composition" to Genre.FIGURE, "analyse.essai.barres" to Genre.TABLEAU
        )) assertFailsWith<ErreurModule>(nom) { source().contenuLibre(nom, genre, enregistres) }
        for (nom in listOf("barres.PROTEINES", "nuage.PROTEINE", "nuage.CAL+PHOS+ZN")) {
            assertFailsWith<ErreurModule>(nom) { lire("analyse.essai.$nom", Genre.FIGURE).figure() }
        }
        val vide = enregistres.analyses.trouver("essai").copy(cle = "vide", aliments = listOf("disparu"))
        enregistres.analyses.enregistrer(vide)
        assertFailsWith<ErreurModule> { source().contenuLibre("analyse.vide.barres", Genre.FIGURE, enregistres) }
        // Le nom écrit par la fenêtre se relit tel quel
        for (n in listOf(
            NomAliments("essai", ElementAliments.NUAGE, listOf("PHOS", "PROTEINE"), true),
            NomAliments("essai", ElementAliments.BESOINS_TABLEAU)
        )) assertEquals(n, NomAliments.lire(n.toString(), n.element.genre))
    }

    private suspend fun affiches(
        aliments: List<String>, onglet: String = "phosphore_protein", nutriments: List<String> = emptyList()
    ): AlimentsAffiches {
        val c = source().dossier("ex-rex", "ex-rex-c2").consultation
        return AlimentsAffiches(
            aliments, emptyList(), "", "", c.referenceGeneraleId, "ex-rex", c.uuid, emptyList(), false, 1.0, true,
            onglet, nutriments
        )
    }

    private fun demande(a: AlimentsAffiches?, mode: ModeChoix = ModeChoix.LIBRE) =
        DemandeChoix(mode, "ex-rex", onglet = OngletChoix.ALIMENTS, aliments = a)

    private fun fenetre(demande: DemandeChoix) = ChoixModulesViewModel(demande, ::source, enregistres, travail)

    /** Fenêtre ouverte depuis l'écran des aliments, prête à insérer ce qu'il montre. */
    private suspend fun fenetrePrete(a: AlimentsAffiches, mode: ModeChoix = ModeChoix.LIBRE): ChoixModulesViewModel =
        fenetre(demande(a, mode)).also { f -> f.attendre { it.choix != null } }

    @Test
    fun lEcranDesAlimentsOuvreLaFenetreSurCeQuIlMontre() = runBlocking(filUnique) {
        val choisis = ids("Hill", 6)
        suspend fun analyseDe(f: ChoixModulesViewModel) = assertNotNull(f.attendre { it.choix != null }.analyse).cle
        val f = fenetrePrete(affiches(choisis))
        val etat = f.etat.value
        assertEquals("nuage", etat.element.cle)
        assertTrue(etat.nomAliments.toString().endsWith(".nuage.PHOS+PROTEINE.ms"), etat.nomAliments.toString())
        assertEquals(choisis, enregistres.analyses.lire().single().aliments)
        val cle = analyseDe(f)
        // Rouverte sur les mêmes aliments : la même analyse ; d'autres aliments : une autre
        assertEquals(cle, analyseDe(fenetrePrete(affiches(choisis, "heatmap"))))
        val autres = affiches(choisis.take(5), "nutriments_perso", listOf("proteine"))
        assertNotEquals(cle, analyseDe(fenetrePrete(autres)))
        assertEquals(2, enregistres.analyses.lire().size)
        f.nommerAnalyse("Croquettes de Rex")
        attendre { enregistres.analyses.trouver(cle).nom == "Croquettes de Rex" }
        // Word la retrouve, et l'insère par son nom
        val d = demande(null, ModeChoix.WORD)
        val word = fenetre(d)
        word.attendre { it.choix != null }
        word.choisirAnalyse(cle)
        word.choisirElement(ElementAliments.COMPOSITION)
        word.attendre { it.analyse?.cle == cle && it.apercu is Apercu.Tableau && it.choix != null }
        word.valider()
        val choix = assertIs<Choix.Libre>(d.reponse.await())
        assertEquals(Genre.TABLEAU, choix.genre)
        assertNotNull(lire(choix.nom, choix.genre).tableau())
        word.oublierAnalyse()
        attendre { enregistres.analyses.lire().size == 1 }
    }

    @Test
    fun chaqueLogicielRecoitLAnalyse() = runBlocking(filUnique) {
        val f = fenetrePrete(affiches(ids("Hill", 4)), ModeChoix.COPIE)
        val latex = StringBuilder()
        for (element in ElementAliments.entries) {
            f.choisirElement(element)
            val etat = f.attendre { it.element == element && it.choix != null }
            for (d in Destination.entries) assertTrue(etat.sePrete(d) && etat.copie(d) != null, "$element $d")
            val r = assertIs<Copie.Texte>(etat.copie(Destination.R)).texte
            File(dossier, "copie-$element.R").writeText(r)
            assertTrue("data.frame(" in r)
            latex.append(assertIs<Copie.Texte>(etat.copie(Destination.LATEX)).texte).append(NOUVELLE_PAGE)
        }
        // Composition la plus large, courte puis coupée entre les pages
        val mesures = MesureAliment.toutes().take(ElementAliments.COMPOSITION.mesures.last).map { it.cle }
        for (n in listOf(6, 18)) {
            val d = source().donneesAliments(analyse(ids("Hill", n), ids("Royal Canin", n)), true)
            val tableau = assertNotNull(d.tableau(NomAliments("essai", ElementAliments.COMPOSITION, mesures)))
            latex.append(tableau.latex(seul = true)).append(NOUVELLE_PAGE)
        }
        assertTrue("\\vn" !in latex)
        File(dossier, "copies.tex").writeText(documentLatex(latex))
    }

    @Test
    fun lOngletDesAlimentsSAffiche() = runBlocking(filUnique) {
        val f = fenetrePrete(affiches(ids("Hill", 9)))
        montrer("fenetre", f, largeur = 1180)
        f.choisirElement(ElementAliments.COMPOSITION)
        montrer("fenetre-tableau", f, largeur = 1180)
        val vide = Enregistres(CarnetEnMemoire(), CarnetEnMemoire())
        montrer("fenetre-vide", ChoixModulesViewModel(demande(null), ::source, vide, travail), largeur = 700)
        montrer("web-telephone", fenetrePrete(affiches(ids("Hill", 9), "heatmap"), ModeChoix.COPIE), largeur = 390)
    }

    /** Le bouton de l'écran des graphiques transmet les aliments montrés. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun leBoutonDeLEcranTransmetSesAliments() {
        val s = source()
        val choisis = ids("Hill", 5)
        val aliments = runBlocking { s.depots.aliments.getFoodsByUuids(choisis).values.toList() }
        val reference = runBlocking {
            s.reference(assertNotNull(s.dossier("ex-rex", "ex-rex-c2").consultation.referenceGeneraleId))
        }
        val recus = mutableListOf<AlimentsAffiches>()
        val outil = object : OutilMuet() {
            override fun montrerAliments(aliments: AlimentsAffiches) {
                recus += aliments
            }
        }
        for (largeur in listOf(1100, 390)) runDesktopComposeUiTest(largeur, 800) {
            recus.clear()
            val fiche = AnimalDetailViewModel(
                s.depots.consultations, s.depots.animaux, s.depots.referentiels,
                PreferencesRepository(PreferencesStorage()), s.depots.aliments, s.depots.equations
            )
            setContent {
                VetNutriTheme {
                    CompositionLocalProvider(LocalOutilDocuments provides outil) {
                        AnalyseGraphiqueAlimentsView(aliments, reference, fiche, onClose = {})
                    }
                }
            }
            val bouton = onNodeWithText(translate("documents.outil.ouvrir"))
            waitUntil(timeoutMillis = 20_000) { runCatching { bouton.assertIsEnabled() }.isSuccess }
            if (garde) ImageIO.write(captureToImage().toAwtImage(), "png", File(dossier, "ecran-$largeur.png"))
            bouton.assertIsDisplayed().performClick()
            waitForIdle()
            assertEquals(choisis.toSet(), recus.single().aliments.toSet(), "$largeur")
        }
    }

    private companion object {
        const val NOUVELLE_PAGE = "\n\n\\clearpage\n"
    }
}
