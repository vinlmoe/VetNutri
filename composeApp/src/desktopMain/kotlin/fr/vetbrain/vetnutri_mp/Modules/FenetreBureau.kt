package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.ExcelPlatform.runSwingDialog
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriTheme
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.FileUtils
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel
import java.awt.Component
import java.awt.Toolkit
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Fenêtre de choix, montrée tant qu'une demande attend : un document, ou le bouton de Paramètres. */
@Composable
internal fun FenetreModules(lien: LienDocuments) {
    val demande by lien.fenetre.collectAsState()
    demande?.let { d -> key(d) { FenetreDeChoix(d, lien) } }
}

@Composable
private fun FenetreDeChoix(demande: DemandeChoix, lien: LienDocuments) {
    // Word et PowerPoint cherchent ce titre pour montrer la fenêtre
    val titre = translate("documents.fenetre.titre")
    // Jamais plus grande que l'écran
    val taille = remember {
        val ecran = Toolkit.getDefaultToolkit().screenSize
        val largeur = if (demande.mode == ModeChoix.ANIMAL) 460 else 1180
        DpSize(minOf(largeur, ecran.width - 40).dp, minOf(800, ecran.height - 80).dp)
    }
    Window(
        onCloseRequest = { demande.reponse.complete(null) },
        title = titre,
        icon = painterResource("icon.png"),
        state = rememberWindowState(size = taille, position = WindowPosition(Alignment.Center)),
        // Demandée depuis un document : elle passe devant lui
        alwaysOnTop = demande.mode != ModeChoix.LIBRE,
        onKeyEvent = { e ->
            (e.key == Key.Escape && e.type == KeyEventType.KeyDown).also { if (it) demande.reponse.complete(null) }
        }
    ) {
        LaunchedEffect(Unit) {
            window.toFront()
            window.requestFocus()
        }
        val viewModel =
            rememberViewModel(demande) { ChoixModulesViewModel(demande, lien::nouvelleSource, lien.enregistres) }
        // La fiche ouverte à côté a pu changer
        val devant = LocalWindowInfo.current.isWindowFocused
        LaunchedEffect(devant) { if (devant) viewModel.relire() }
        val scope = rememberCoroutineScope()
        VetNutriTheme {
            ContenuBureau(viewModel) { pdf -> scope.launch { viewModel.enregistrerFigure(pdf, window) } }
        }
    }
}

/** Fenêtre de l'application de bureau. [enregistrer] : demande où écrire le graphique, en PDF ou en PNG. */
@Composable
internal fun ContenuBureau(viewModel: ChoixModulesViewModel, enregistrer: (pdf: Boolean) -> Unit) =
    ContenuFenetre(viewModel) { etat -> BarreActions(etat, viewModel, enregistrer) }

@Composable
private fun BarreActions(etat: EtatChoix, viewModel: ChoixModulesViewModel, enregistrer: (pdf: Boolean) -> Unit) {
    val choix = etat.choix
    var refuse by remember(choix) { mutableStateOf<Boolean?>(null) }
    Row(
        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (etat.mode == ModeChoix.LIBRE) {
            // LaTeX : la commande, pour un document relié
            fun copie(d: Destination) =
                if (d == Destination.LATEX) etat.codeLatex()?.let { Copie.Texte(it) } else etat.copie(d)
            BoutonsCopie(etat, ::copie) { refuse = !it }
            if (etat.apercu is Apercu.Image && (choix != null || !etat.aJour)) {
                TextButton(enabled = etat.aJour, onClick = { enregistrer(false) }) { Text("PNG") }
                TextButton(enabled = etat.aJour, onClick = { enregistrer(true) }) { Text("PDF") }
            }
            ResultatCopie(refuse, translate("documents.fenetre.pressePapiersOccupe"))
        }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = viewModel::fermer) {
            Text(translate(if (etat.mode == ModeChoix.LIBRE) "general.close" else "general.cancel"))
        }
        if (etat.mode != ModeChoix.LIBRE) {
            val remplacer = etat.mode == ModeChoix.ANIMAL
            BoutonPrincipal(
                translate(if (remplacer) "documents.fenetre.remplacer.action" else "documents.macro.inserer"),
                enabled = choix != null, onClick = viewModel::valider
            )
        }
    }
}

/** Demande où écrire le graphique montré, puis l'écrit ; un échec se dit dans la fenêtre. */
private suspend fun ChoixModulesViewModel.enregistrerFigure(pdf: Boolean, fenetre: Component) {
    val e = etat.value
    val figure = (e.apercu as? Apercu.Image)?.figure?.takeIf { e.aJour } ?: return
    val nom = nomDeFichier()
    val extension = if (pdf) "pdf" else "png"
    val type = translate(if (pdf) "fichier.typePdf" else "fichier.typePng")
    val fichier = runSwingDialog {
        FileUtils.choisirDestination(translate("documents.fenetre.enregistrer"), nom, extension, type, fenetre)
    } ?: return
    ecrireFigure(figure, fichier)
}

/** En PDF ou en PNG selon l'extension de [fichier]. */
internal suspend fun ChoixModulesViewModel.ecrireFigure(figure: FigureModule, fichier: File) {
    try {
        withContext(AppDispatchers.IO) {
            if (fichier.extension.equals("pdf", ignoreCase = true)) figure.ecrirePdf(fichier)
            else figure.ecrirePng(fichier)
            FileUtils.rememberDirectory(fichier)
        }
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        signaler(e)
    }
}

/** Commande à écrire dans un document LaTeX. */
internal fun EtatChoix.codeLatex(): String? {
    fun commande(genre: Genre, nom: String) = when (genre) {
        Genre.VALEUR -> "\\vnvaleur{$nom}"
        Genre.TABLEAU -> "\\vntableau{$nom}"
        Genre.FIGURE -> "\\vnfigure[width=${nombreBrut(largeur)}cm]{$nom}"
    }
    return when (val c = choix) {
        is Choix.Element -> {
            // Supprimé à l'instant dans l'autre fenêtre : rien à écrire
            val tous = animaux.orEmpty()
            val animal = designerAnimal(tous, tous.firstOrNull { it.id == c.animal } ?: return null)
            val consultation = designerConsultation(consultations, c.consultation)
            val option = if (consultation.isEmpty()) "" else "[$consultation]"
            val suite = if (c.genre == Genre.VALEUR) " " else "\n"
            "\\vnanimal$option{$animal}$suite" + commande(c.genre, c.nom)
        }
        is Choix.Libre -> commande(c.genre, c.nom)
        is Choix.Animal, null -> null
    }
}

/** Façon la plus lisible de désigner un animal sans ambiguïté : nom, numéro de dossier, sinon identifiant. */
internal fun designerAnimal(animaux: List<AnimalResume>, animal: AnimalResume): String {
    fun lisible(x: String) = x.isNotBlank() && x.none { it in "[]{}%#\\$&_^~" }
    fun porteurs(x: String, champ: (AnimalResume) -> String): Int =
        Recherche.normaliser(x).let { n -> animaux.count { Recherche.normaliser(champ(it)) == n } }

    val nomSeul = lisible(animal.nom) && porteurs(animal.nom) { it.nom } == 1
    return when {
        // Un numéro de dossier est cherché avant un nom
        nomSeul && porteurs(animal.nom) { it.dossier } == 0 -> animal.nom
        lisible(animal.dossier) && porteurs(animal.dossier) { it.dossier } == 1 -> animal.dossier
        else -> animal.id
    }
}

/** Sa date, ou son identifiant si deux consultations la partagent ; vide pour la dernière. */
internal fun designerConsultation(consultations: List<ConsultationResume>, id: String): String {
    if (id.isEmpty()) return ""
    val date = consultations.firstOrNull { it.id == id }?.date
    return if (date == null || consultations.count { it.date == date } > 1) id else date.toString()
}
