package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Components.LocalOutilDocuments
import fr.vetbrain.vetnutri_mp.Components.PoidsAffiche
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.PreferencesRepository
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Theme.VetNutriTheme
import fr.vetbrain.vetnutri_mp.Utils.PreferencesStorage
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphiqueView
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.cle
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate

/** Courbe de poids d'un document, avec un cône de perte ou de prise de poids et des courbes de croissance. */
class CourbePoidsTest : SocleModules("poids", filUnique) {
    private val source = SourceBureau(BaseDocuments.base)

    private suspend fun DossierConsultation.figure(nom: String) = figure(nom) { emptyList() }

    @Test
    fun leNomSeRelitTelQuEcrit() {
        val reglages = listOf(
            "" to ReglagePoids(),
            "croissance" to ReglagePoids(croissance = true),
            "croissance,male-0-6.5" to ReglagePoids(croissance = true, courbe = "male-0-6.5"),
            "cone" to ReglagePoids(cone = true),
            "cone,2025-03-10,1-1.5,30.5kg" to
                ReglagePoids(cone = true, depart = LocalDate(2025, 3, 10), min = 1.0, max = 1.5, objectif = 30.5),
            "croissance+cone,sansobjectif" to ReglagePoids(croissance = true, cone = true, sansObjectif = true)
        )
        for ((nom, reglage) in reglages) {
            assertEquals(nom, reglage.nom)
            assertEquals(reglage, ReglagePoids.lire(nom.ifEmpty { null }))
            // Le nom devient celui d'un fichier et passe par les macros
            assertTrue(nom.none { it in ":;!?/\\|\"*<> _" }, nom)
            if (nom.isNotEmpty()) assertEquals(nom, NomElement.lire("poids.$nom")?.choix)
        }
        // Dans n'importe quel ordre
        assertEquals(
            ReglagePoids(cone = true, depart = LocalDate(2025, 3, 10), min = 1.0, max = 1.0, objectif = 30.0),
            ReglagePoids.lire("Cone, 30kg, 1-1, 2025-03-10")
        )
        assertEquals(1.0 to 3.0, ReglagePoids.lire("cone,3-1").let { it.min to it.max })
        for (faux in listOf(
            "cones", "cone,2025-13-10", "cone,vite", "croissance,male,femelle", "CAL+PHOS", "cone,0,5-2",
            "cone,0.5-2,32,5kg", "cone,1", "cone,1-2,3-4", "cone,30kg,31kg"
        )) assertFailsWith<ErreurModule>(faux) { ReglagePoids.lire(faux) }
    }

    @Test
    fun leConePartDeLaConsultationEtVaAuPoidsIdeal() = runBlocking {
        val rex = source.dossier("ex-rex", "ex-rex-c1")
        assertEquals(Pesee(LocalDate(2025, 3, 10), 38.6), rex.departDuCone(null))
        // Une date sans pesée : la dernière avant elle ; avant toutes : la première
        assertEquals(LocalDate(2025, 3, 10), rex.departDuCone(LocalDate(2025, 3, 12))?.date)
        assertEquals(rex.pesees.first(), rex.departDuCone(LocalDate(2001, 1, 1)))
        val t = assertNotNull(rex.donneesPoids(ReglagePoids(cone = true)))
        val bords = t.lignes.filter { it.cellules[0] != translate("documents.figure.poids.pesees") }
        assertEquals(listOf("38,60", "32,00", "38,60", "32,00"), bords.map { it.cellules[3] })
        // (1 - 32 / 38,6) / 2 % : huit semaines et demie, soit 60 jours
        assertEquals("09/05/2025", bords.last().cellules[1])
        assertEquals("10/03/2025", bords[2].cellules[1])
        val prise = rex.donneesPoids(ReglagePoids(cone = true, min = 1.0, max = 1.0, objectif = 42.46))
        assertEquals("42,46", assertNotNull(prise).lignes.last().cellules[3])
    }

    @Test
    fun lesCourbesDeCroissanceSontPourUnAnimalQuiGrandit() = runBlocking {
        val pixel = source.dossier("ex-pixel", "")
        assertEquals("male-15-30", assertNotNull(pixel.courbeAutomatique).cle.replace("femelle", "male"))
        val t = assertNotNull(pixel.donneesPoids(ReglagePoids(croissance = true)))
        // Neuf centiles : à 6 semaines, puis chaque mois de 2 à 12
        assertEquals(pixel.pesees.size + 9 * 12, t.lignes.size)
        for (adulte in listOf("ex-rex", "ex-mina")) {
            val d = source.dossier(adulte, "")
            assertTrue(d.courbesPossibles.isEmpty(), adulte)
            assertFailsWith<ErreurModule> { d.figure("poids.croissance") }
        }
        assertFailsWith<ErreurModule> { pixel.figure("poids.croissance,male") }
        Unit
    }

    @Test
    fun chaqueCourbeSeDessine() = runBlocking {
        val courbes = mapOf(
            ("ex-rex" to "ex-rex-c1") to listOf(
                "poids", "poids.cone", "poids.cone,1-1", "poids.cone,sansobjectif", "poids.cone,0-2,34kg",
                "poids.cone,2025-09-22,0.5-2,36kg"
            ),
            ("ex-pixel" to "ex-pixel-c1") to listOf(
                "poids", "poids.croissance", "poids.croissance,femelle-0-6.5", "poids.croissance+cone,25kg",
                "poids.cone,2-4,14kg"
            ),
            ("ex-mina" to "ex-mina-c2") to listOf("poids.cone,2024-11-20,0.5-1,4kg")
        )
        val latex = StringBuilder()
        for (langue in listOf("fr", "en")) {
            LocalizationManager.initialize(langue)
            for ((fiche, noms) in courbes) for (nom in noms) {
                val (animal, consultation) = fiche
                val d = source.dossier(animal, consultation)
                val f = assertNotNull(d.figure(nom), nom)
                f.ecrirePng(File(dossier, "$langue-$animal-$nom.png"))
                f.ecrirePdf(File(dossier, "$langue-$animal-$nom.pdf"))
                latex.append(f.tikz(14.0)).append("\n\n")
                val reglage = ReglagePoids.lire(assertNotNull(NomElement.lire(nom)).choix)
                val donnees = assertNotNull(d.donneesPoids(reglage))
                val textes = donnees.lignes.flatMap { it.cellules } + donnees.colonnes.map { it.entete }
                assertTrue(textes.none { "documents." in it || "graph." in it }, nom)
                assertTrue("data.frame(" in donnees.codeR())
            }
        }
        assertFalse("documents." in latex || "graph." in latex)
        File(dossier, "courbes.tex").writeText(documentLatex(latex))
    }

    private fun fenetre(demande: DemandeChoix) = ChoixModulesViewModel(
        demande, { SourceBureau(BaseDocuments.base) }, Enregistres(CarnetEnMemoire(), CarnetEnMemoire()), travail
    )

    @Test
    fun laFenetreAjouteLeConeEtLesCourbes() = runBlocking(filUnique) {
        val d = DemandeChoix(ModeChoix.WORD, "ex-pixel", "ex-pixel-c1")
        val f = fenetre(d)
        f.attendre { it.apercu is Apercu.Image }
        f.reglerPoids(f.etat.value.poids.copy(croissance = true, cone = true, objectif = 12.0, min = 2.0, max = 4.0))
        val etat = f.attendre {
            it.choix != null && it.nomFigure == "poids.croissance+cone,2-4,12kg" &&
                (it.apercu as? Apercu.Image)?.donnees?.lignes.orEmpty().size > 20
        }
        assertTrue("Centile 50" in assertIs<Copie.Texte>(etat.copie(Destination.R)).texte)
        for (largeur in listOf(1180, 420)) montrer("fenetre-pixel-$largeur", f, largeur)
        // Un autre animal : son objectif à lui, et pas de courbes de croissance pour un adulte
        f.choisirAnimal("ex-rex")
        f.attendre { it.animal == "ex-rex" && it.apercu is Apercu.Image && it.nomFigure == "poids.cone,2-4" }
        montrer("fenetre-rex", f, largeur = 1180)
        // La case cochée resservira
        f.choisirAnimal("ex-pixel")
        f.attendre {
            it.choix != null && it.animal == "ex-pixel" && it.apercu is Apercu.Image &&
                it.nomFigure == "poids.croissance+cone,2-4"
        }
        f.valider()
        assertEquals("poids.croissance+cone,2-4", assertIs<Choix.Element>(d.reponse.await()).nom)
    }

    @Test
    fun laFenetreRepriseDuGraphiqueDeLaFiche() = runBlocking(filUnique) {
        val affiche = PoidsAffiche(
            croissance = true, courbe = null, depart = LocalDate(2025, 3, 10), min = 0.5, max = 1.0, objectif = null
        )
        val f = fenetre(DemandeChoix(ModeChoix.LIBRE, "ex-rex", "ex-rex-c2", poids = ReglagePoids.de(affiche)))
        f.attendre { it.apercu is Apercu.Image && it.nomFigure == "poids.cone,2025-03-10,0.5-1,sansobjectif" }
        assertEquals(ReglagePoids(), ReglagePoids.de(PoidsAffiche(false, null, null, 0.5, 2.0, null)))
    }

    /** Le bouton est près du graphique, sur ordinateur comme sur téléphone. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun leGraphiqueDeLaFicheOuvreLaFenetre() {
        val depots = RoomRepositories(BaseDocuments.base)
        val animal = runBlocking { assertNotNull(depots.animalRepository.getAnimalById("ex-pixel")) }
        val recus = mutableListOf<PoidsAffiche>()
        val outil = object : OutilMuet() {
            override fun montrerPoids(animal: String, consultation: String?, poids: PoidsAffiche) {
                assertEquals("ex-pixel", animal)
                recus += poids
            }
        }
        for (largeur in listOf(1100, 390)) runDesktopComposeUiTest(largeur, 900) {
            recus.clear()
            val vm = AnimalDetailViewModel(
                depots.consultationRepository, depots.animalRepository, depots.referenceRepository,
                PreferencesRepository(PreferencesStorage()), depots.foodRepository, depots.equationRepository
            )
            vm.setAnimal(animal)
            setContent {
                VetNutriTheme {
                    CompositionLocalProvider(LocalOutilDocuments provides outil) {
                        AnalyseGraphiqueView(vm)
                    }
                }
            }
            val bouton = onNodeWithText(translate("documents.outil.ouvrir"))
            waitUntil(timeoutMillis = 20_000) { runCatching { bouton.assertIsDisplayed() }.isSuccess }
            bouton.performClick()
            waitForIdle()
            assertTrue(recus.single().croissance)
            assertNull(recus.single().depart)
        }
    }
}
