package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.FileUtils
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel
import java.io.File
import javax.swing.JFileChooser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [message] : résultat du dernier geste, sous la carte qui le concerne ([surLatex]). */
internal data class EtatDocuments(
    val installes: Set<ModuleOffice> = emptySet(), val occupe: Boolean = false,
    val message: String? = null, val erreur: Boolean = false, val surLatex: Boolean = false
)

/** Paramètres > Documents : modules de Word et de PowerPoint, documents LaTeX reliés. */
internal class DocumentsViewModel(
    private val lien: LienDocuments, private val installation: InstallationModules, travail: CoroutineScope? = null
) : ViewModel() {
    private val travail = travail ?: viewModelScope
    private val _etat = MutableStateFlow(EtatDocuments())
    val etat: StateFlow<EtatDocuments> = _etat.asStateFlow()

    /** Chemins des documents LaTeX reliés. */
    val latex: StateFlow<List<String>> = lien.latex.documents.liste
    val officeDisponible: Boolean get() = installation.disponible

    init {
        faire(false) { null }
    }

    /** Fait [geste] hors de l'écran, puis relit ce qui est installé ; [geste] rend ce qu'il faut dire, null : rien. */
    private fun faire(surLatex: Boolean, geste: suspend () -> String?) {
        _etat.update { it.copy(occupe = true, message = null, erreur = false, surLatex = surLatex) }
        travail.launch {
            val (message, erreur) = try {
                withContext(AppDispatchers.IO) { geste() } to false
            } catch (e: ErreurModule) {
                e.message to true
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.w("Modules", "Paramètres > Documents : ${e.message}", e)
                e.messageLisible() to true
            }
            val installes = withContext(AppDispatchers.IO) {
                ModuleOffice.entries.filterTo(HashSet()) { installation.installe(it) }
            }
            _etat.update { it.copy(installes = installes, occupe = false, message = message, erreur = erreur) }
        }
    }

    fun installer(module: ModuleOffice) = faire(false) {
        installation.installer(module)
        val mac = if (installation.poste == Poste.MAC) ".mac" else ""
        translate("documents.reglages.${module.source}.installe$mac")
    }

    fun retirer(module: ModuleOffice) = faire(false) {
        installation.retirer(module)
        translate("documents.reglages.retire", module.nom)
    }

    /** Toujours dans un sous-dossier neuf ou à nous : rien de l'utilisateur n'est remplacé. */
    fun enregistrerFichiers(parent: File) = faire(false) {
        val dossier = File(parent, translate("documents.reglages.nomDossier"))
        InstallationModules.enregistrerDans(dossier)
        translate("documents.reglages.fichiersEnregistres", dossier.path)
    }

    fun relier(tex: File) = faire(true) {
        val problemes = lien.latex.relier(tex, ressourceModule(InstallationModules.STYLE))
        (listOf(translate("documents.reglages.latex.relie", tex.name)) + problemes).joinToString("\n")
    }

    fun oublierLatex(tex: String) = faire(true) {
        lien.latex.documents.retirer(tex)
        translate("documents.reglages.latex.oublie", File(tex).name)
    }

    /** Sans document : graphiques et valeurs à copier ou à enregistrer. Une fenêtre déjà ouverte reste. */
    fun ouvrirFenetre() {
        if (lien.fenetre.value != null) return
        travail.launch { lien.choisir(DemandeChoix(ModeChoix.LIBRE)) }
    }
}

/** Onglet Documents des Paramètres. */
@Composable
internal fun OngletDocuments(lien: LienDocuments, installation: InstallationModules) {
    val viewModel = rememberViewModel(lien) { DocumentsViewModel(lien, installation) }
    ContenuDocuments(
        viewModel,
        choisirDossier = {
            FileUtils.choisir {
                JFileChooser().apply {
                    dialogTitle = translate("documents.reglages.choisirDossier")
                    fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                }
            }?.let(viewModel::enregistrerFichiers)
        },
        choisirTex = {
            FileUtils.choisir(translate("documents.reglages.latex.choisir"), "LaTeX (.tex)", "tex")
                ?.let(viewModel::relier)
        }
    )
}

/** Contenu de l'onglet ; [choisirDossier] et [choisirTex] ouvrent les boîtes de choix du système. */
@Composable
internal fun ContenuDocuments(
    viewModel: DocumentsViewModel, choisirDossier: suspend () -> Unit, choisirTex: suspend () -> Unit
) {
    val etat by viewModel.etat.collectAsState()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(end = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TexteCourant("documents.reglages.presentation", Modifier.widthIn(max = 760.dp))
        CarteOffice(etat, viewModel, choisirDossier)
        CarteLatex(etat, viewModel, choisirTex)
        Carte(translate("documents.reglages.libre.titre")) {
            TexteCourant("documents.reglages.libre")
            OutlinedButton(onClick = viewModel::ouvrirFenetre) {
                Text(translate("documents.reglages.libre.ouvrir"))
            }
        }
    }
}

@Composable
private fun CarteOffice(etat: EtatDocuments, viewModel: DocumentsViewModel, choisirDossier: suspend () -> Unit) =
    Carte("Word, PowerPoint") {
        val gestes = rememberCoroutineScope()
        if (viewModel.officeDisponible) {
            TexteCourant("documents.reglages.office")
            ModuleOffice.entries.forEach { LigneModule(it, it in etat.installes, !etat.occupe, viewModel) }
        } else TexteCourant("documents.installation.sansOffice")
        OutlinedButton(onClick = { gestes.launch { choisirDossier() } }, enabled = !etat.occupe) {
            Text(translate("documents.reglages.enregistrerFichiers"))
        }
        if (!etat.surLatex) Message(etat)
    }

/** État d'un module, et le bouton qui l'installe ou le retire. */
@Composable
private fun LigneModule(module: ModuleOffice, installe: Boolean, libre: Boolean, viewModel: DocumentsViewModel) = Row(
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
) {
    Text(module.nom, Modifier.width(100.dp), fontWeight = FontWeight.Medium)
    Text(
        translate(if (installe) "documents.reglages.present" else "documents.reglages.absent"),
        Modifier.width(110.dp), style = MaterialTheme.typography.body2,
        color = if (installe) VetNutriColors.PrimaryVariant else couleurDiscrete()
    )
    if (installe) OutlinedButton(onClick = { viewModel.retirer(module) }, enabled = libre) {
        Text(translate("documents.reglages.retirer"))
    } else BoutonPrincipal(translate("documents.reglages.installer"), enabled = libre) { viewModel.installer(module) }
}

@Composable
private fun CarteLatex(etat: EtatDocuments, viewModel: DocumentsViewModel, choisirTex: suspend () -> Unit) =
    Carte("LaTeX") {
        val gestes = rememberCoroutineScope()
        val documents by viewModel.latex.collectAsState()
        TexteCourant("documents.reglages.latex")
        BoutonPrincipal(translate("documents.reglages.latex.relier"), enabled = !etat.occupe) {
            gestes.launch { choisirTex() }
        }
        if (etat.surLatex) Message(etat)
        documents.forEach { chemin ->
            val fichier = File(chemin)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { viewModel.oublierLatex(chemin) }, enabled = !etat.occupe) {
                    Icon(
                        Icons.Default.Close, translate("documents.reglages.latex.oublier", fichier.name),
                        tint = couleurDiscrete()
                    )
                }
                Text(fichier.name, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.body2)
                Text(
                    fichier.parent.orEmpty(), Modifier.padding(start = 12.dp), color = couleurDiscrete(),
                    style = MaterialTheme.typography.caption, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

@Composable
private fun TexteCourant(cle: String, modifier: Modifier = Modifier) =
    Text(translate(cle), modifier, style = MaterialTheme.typography.body2)

@Composable
private fun Carte(titre: String, contenu: @Composable () -> Unit) =
    Card(Modifier.widthIn(max = 760.dp).fillMaxWidth(), elevation = 1.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(titre, style = MaterialTheme.typography.h6)
            contenu()
        }
    }

@Composable
private fun Message(etat: EtatDocuments) {
    val texte = etat.message ?: return
    SelectionContainer {
        Text(
            texte, color = if (etat.erreur) VetNutriColors.Error else VetNutriColors.PrimaryVariant,
            style = MaterialTheme.typography.body2
        )
    }
}
