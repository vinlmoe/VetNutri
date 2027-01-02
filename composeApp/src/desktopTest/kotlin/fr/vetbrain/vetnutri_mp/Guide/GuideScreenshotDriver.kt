package fr.vetbrain.vetnutri_mp.Guide

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fr.vetbrain.vetnutri_mp.App
import fr.vetbrain.vetnutri_mp.Components.LocalOutilDocuments
import fr.vetbrain.vetnutri_mp.Components.OutilDocuments
import fr.vetbrain.vetnutri_mp.DataBase.getDatabaseBuilder
import fr.vetbrain.vetnutri_mp.DataBase.getDatabasePath
import fr.vetbrain.vetnutri_mp.DataBase.getRoomDatabase
import fr.vetbrain.vetnutri_mp.Modules.ChoixModulesViewModel
import fr.vetbrain.vetnutri_mp.Modules.ContenuBureau
import fr.vetbrain.vetnutri_mp.Modules.InstallationModules
import fr.vetbrain.vetnutri_mp.Modules.LienDocuments
import fr.vetbrain.vetnutri_mp.Modules.OutilBureau
import fr.vetbrain.vetnutri_mp.Modules.Poste
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * Pilote de captures d'écran pour le guide utilisateur (docs/guide_utilisateur), inactif tant que VETNUTRI_GUIDE_SCRIPT
 * ne désigne pas un script de pas.
 *
 * Lancer avec VETNUTRI_TEST_DATABASE_DIR et VETNUTRI_GUIDE_HOME pointant vers des dossiers jetables, pour ne toucher ni
 * à la base, ni aux préférences, ni aux modules Office de l'utilisateur. VETNUTRI_GUIDE_SIZE=<largeur>x<hauteur> change
 * la taille de rendu (1400x900 par défaut), par exemple 400x800 pour un téléphone.
 *
 * Commandes du script (une par ligne, `#` = commentaire ; n et rang comptent à partir de 0) :
 *   wait <texte>             attend qu'un nœud contienne ce texte (120 s max)
 *   click <texte>            clique le premier nœud au texte exact
 *   clickn <n> <texte>       clique le n-ième nœud au texte exact
 *   clicksub <texte>         clique le premier nœud contenant ce texte
 *   clickleft <texte>        clique juste à gauche du premier nœud au texte exact
 *   clickdesc <texte>        clique le premier nœud de cette contentDescription
 *   clickdescn <n> <texte>   clique le n-ième nœud de cette contentDescription
 *   toggle [rang]            clique la case ou l'interrupteur de ce rang
 *   type <champ>|<val>       saisit une valeur dans le champ portant ce libellé (\n : à la ligne)
 *   typen <n> <champ>|<val>  même chose dans le n-ième champ de ce libellé
 *   scrollto <texte>         fait défiler jusqu'au premier nœud contenant ce texte
 *   scrolltodesc <texte>     fait défiler jusqu'au premier nœud de cette contentDescription
 *   scrolldown [rang]        fait défiler vers le bas la zone de ce rang
 *   scrolllast               fait défiler vers le bas la dernière zone (celle du dialogue ouvert, s'il y en a un)
 *   shot <nom>               enregistre une capture <nom>.png
 *   dump <nom>               enregistre les textes visibles dans <nom>.txt
 *   sleep <ms>               laisse tourner l'horloge
 */
@OptIn(ExperimentalTestApi::class)
class GuideScreenshotDriver {

    @Test
    fun captures() {
        val script = System.getenv("VETNUTRI_GUIDE_SCRIPT") ?: return
        val maison = File(System.getenv("VETNUTRI_GUIDE_HOME") ?: "build/guide/home").apply { mkdirs() }
        System.setProperty("user.home", maison.absolutePath)
        val sortie = File(System.getenv("VETNUTRI_GUIDE_OUT") ?: "build/guide").apply { mkdirs() }
        val pas = File(script).readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        val (largeur, hauteur) = (System.getenv("VETNUTRI_GUIDE_SIZE") ?: "1400x900")
            .split('x').map { it.trim().toInt() }

        val db = runBlocking { getRoomDatabase(getDatabaseBuilder(), getDatabasePath()) }
        val travail = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val lien = LienDocuments(File(maison, "modules")) { db }
        // Comme sous Windows, dans le dossier jetable : aucun module n'est posé sur le poste
        val installation = InstallationModules(Poste.WINDOWS, maison, File(maison, "AppData")) { null }
        val outil = OutilDuGuide(lien, OutilBureau(lien, installation) { faire -> travail.launch { faire() } })

        runDesktopComposeUiTest(width = largeur, height = hauteur) {
            setContent {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    CompositionLocalProvider(LocalOutilDocuments provides outil) { App(db) }
                }
            }
            for (ligne in pas) {
                println("GUIDE> $ligne")
                try {
                    executer(ligne.substringBefore(' '), ligne.substringAfter(' ', ""), sortie)
                } catch (e: Throwable) {
                    println("GUIDE! échec sur « $ligne » : ${e.message?.lineSequence()?.firstOrNull()}")
                    File(sortie, "_echec.txt").writeText("$ligne\n${e.message}")
                    capturer(File(sortie, "_echec.png"))
                    ecrireLesTextes(File(sortie, "_echec_textes.txt"))
                    break
                }
            }
        }
        travail.cancel()
    }

    private fun DesktopComposeUiTest.executer(commande: String, argument: String, sortie: File) {
        val rang by lazy { argument.substringBefore(' ').ifEmpty { "0" }.toInt() }
        val suite = argument.substringAfter(' ')
        when (commande) {
            "wait" -> waitUntil(timeoutMillis = 120_000) {
                onAllNodesWithText(argument, substring = true, useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            "click" -> texte(argument).performClick()
            "clickn" -> texte(suite, rang).performClick()
            "clicksub" -> texte(argument, extrait = true).performClick()
            "clickleft" -> texte(argument).performTouchInput { click(Offset(-30f, height / 2f)) }
            "clickdesc" -> description(argument).performClick()
            "clickdescn" -> description(suite, rang).performClick()
            "toggle" -> onAllNodes(isToggleable())[rang].performClick()
            "type" -> saisir(argument, 0)
            "typen" -> saisir(suite, rang)
            "scrollto" -> texte(argument, extrait = true).performScrollTo()
            "scrolltodesc" -> description(argument).performScrollTo()
            "scrolldown" -> onAllNodes(hasScrollAction())[rang].defilerVersLeBas()
            "scrolllast" -> onAllNodes(hasScrollAction()).onLast().defilerVersLeBas()
            "shot" -> {
                mainClock.advanceTimeBy(2_000)
                waitForIdle()
                capturer(File(sortie, "$argument.png"))
            }
            "dump" -> ecrireLesTextes(File(sortie, "$argument.txt"))
            "sleep" -> {
                Thread.sleep(argument.toLong())
                mainClock.advanceTimeBy(argument.toLong())
                waitForIdle()
            }
            else -> error("Commande inconnue : $commande")
        }
    }

    private fun DesktopComposeUiTest.texte(texte: String, rang: Int = 0, extrait: Boolean = false) =
        onAllNodesWithText(texte, substring = extrait, useUnmergedTree = true)[rang]

    private fun DesktopComposeUiTest.description(texte: String, rang: Int = 0) =
        onAllNodesWithContentDescription(texte, useUnmergedTree = true)[rang]

    private fun SemanticsNodeInteraction.defilerVersLeBas() =
        performTouchInput { swipeUp(startY = bottom - 10f, endY = top + 10f) }

    /** [saisie] : « libellé du champ|valeur ». Le champ se retrouve par son numéro : son texte change en route. */
    private fun DesktopComposeUiTest.saisir(saisie: String, rang: Int) {
        val (libelle, valeur) = saisie.split('|', limit = 2)
        val id = onAllNodes(hasSetTextAction() and hasText(libelle, substring = true)).fetchSemanticsNodes()[rang].id
        val champ = onNode(SemanticsMatcher("id=$id") { it.id == id })
        champ.performTextClearance()
        champ.performTextInput(valeur.replace("\\n", "\n"))
    }

    private fun DesktopComposeUiTest.capturer(fichier: File) {
        ImageIO.write(captureToImage().toAwtImage(), "png", fichier)
    }

    private fun DesktopComposeUiTest.ecrireLesTextes(fichier: File) = fichier.writeText(
        onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { it.descendants() }.mapNotNull { it.decrire() }.joinToString("\n")
    )

    /** Outil des documents du bureau ; sa fenêtre de choix, d'ordinaire à côté, prend ici toute la page. */
    private class OutilDuGuide(private val lien: LienDocuments, bureau: OutilBureau) : OutilDocuments by bureau {
        @Composable
        override fun Fenetre() {
            val demande by lien.fenetre.collectAsState()
            demande?.let { d ->
                Dialog({ d.reponse.complete(null) }, DialogProperties(usePlatformDefaultWidth = false)) {
                    ContenuBureau(
                        rememberViewModel(d) { ChoixModulesViewModel(d, lien::nouvelleSource, lien.enregistres) }
                    ) {}
                }
            }
        }
    }

    private fun SemanticsNode.descendants(): List<SemanticsNode> = children.flatMap { listOf(it) + it.descendants() }

    private fun SemanticsNode.decrire(): String? {
        val texte = config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
        val description = config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")
        val saisie = config.getOrNull(SemanticsProperties.EditableText)?.text
        if (texte == null && description == null && saisie == null) return null
        return buildString {
            if (SemanticsActions.OnClick in config) append("[clic] ")
            texte?.let { append("texte=\"$it\" ") }
            description?.let { append("desc=\"$it\" ") }
            saisie?.let { append("saisie=\"$it\" ") }
            append("@${boundsInRoot.left.toInt()},${boundsInRoot.top.toInt()}")
        }
    }
}
