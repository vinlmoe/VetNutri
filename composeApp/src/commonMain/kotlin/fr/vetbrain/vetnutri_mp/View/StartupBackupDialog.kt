package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.AlertDialog
import androidx.compose.material.Button
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Restore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository.ImportCounts
import fr.vetbrain.vetnutri_mp.Service.BackupService.BackupMetadata
import fr.vetbrain.vetnutri_mp.ViewModel.BackupRestoreViewModel
import kotlinx.coroutines.delay

/** Temps laissé au bilan d'une restauration avant que la fenêtre se ferme seule. */
private const val DUREE_BILAN_MS = 2000L

/** Au démarrage : liste des sauvegardes, dont un clic restaure l'une. Se ferme seule après la restauration. */
@Composable
fun StartupBackupDialog(
    viewModel: BackupRestoreViewModel,
    onDismiss: () -> Unit,
    onRestore: (BackupMetadata) -> Unit
) {
    val sauvegardes by viewModel.backups.collectAsState()
    val lectureEnCours by viewModel.isLoading.collectAsState()
    val restauration by viewModel.isRestoring.collectAsState()
    val avancement by viewModel.restoreProgress.collectAsState()
    val erreur by viewModel.error.collectAsState()
    val bilan by viewModel.showRestoreResultDialog.collectAsState()
    val terminer = {
        viewModel.dismissRestoreResultDialog()
        onDismiss()
    }
    LaunchedEffect(bilan) {
        if (bilan != null) {
            delay(DUREE_BILAN_MS)
            terminer()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.8f),
            shape = RoundedCornerShape(16.dp),
            elevation = 8.dp
        ) {
            Column(Modifier.fillMaxSize().padding(24.dp)) {
                EnTete(onDismiss)
                Spacer(Modifier.height(16.dp))
                erreur?.let { CarteErreurSauvegarde(it) }
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) {
                    when {
                        lectureEnCours -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        restauration -> RestaurationEnCours(avancement, Modifier.align(Alignment.Center))
                        sauvegardes.isEmpty() -> AucuneSauvegarde(
                            translate("auto.view.startupbackupdialog.continuez_sans_restaurer_de_sauvegarde")
                        )
                        else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(sauvegardes, key = { it.filePath }) { sauvegarde ->
                                CarteSauvegarde(
                                    sauvegarde,
                                    viewModel.formatFileSize(sauvegarde.fileSize),
                                    elevation = 2.dp,
                                    modifier = Modifier.clickable { onRestore(sauvegarde) }
                                ) {
                                    IconButton(onClick = { onRestore(sauvegarde) }) {
                                        Icon(
                                            Icons.Default.Restore,
                                            contentDescription = translate("commun.restaurer"),
                                            tint = MaterialTheme.colors.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                TextButton(onClick = onDismiss, enabled = !restauration, modifier = Modifier.align(Alignment.End)) {
                    Text(translate("auto.view.startupbackupdialog.continuer_sans_restaurer"))
                }
            }
        }
        bilan?.let { BilanRestauration(it, onFermer = terminer) }
    }
}

@Composable
private fun EnTete(onDismiss: () -> Unit) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                translate("auto.view.startupbackupdialog.sauvegardes_disponibles"),
                style = MaterialTheme.typography.h5,
                fontWeight = FontWeight.Bold
            )
            Text(
                translate("auto.view.startupbackupdialog.selectionnez_une_sauvegarde_a_restaurer_ou_conti"),
                style = MaterialTheme.typography.body2,
                color = couleurDiscrete()
            )
        }
        IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = translate("general.close")) }
    }

@Composable
private fun RestaurationEnCours(avancement: Double, modifier: Modifier) = Column(
    modifier = modifier,
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp)
) {
    CircularProgressIndicator(Modifier.padding(bottom = 8.dp))
    Text(
        translate("auto.view.startupbackupdialog.restauration_en_cours"),
        style = MaterialTheme.typography.h6
    )
    LinearProgressIndicator(progress = avancement.toFloat(), modifier = Modifier.fillMaxWidth(0.6f))
    Text(
        pourcent((avancement * 100).toInt()),
        style = MaterialTheme.typography.body2,
        color = couleurDiscrete()
    )
}

/** Résumé d'une restauration : les quatre natures principales. */
@Composable
private fun BilanRestauration(bilan: ImportCounts, onFermer: () -> Unit) = AlertDialog(
    onDismissRequest = onFermer,
    title = {
        Text(
            translate("auto.view.backuprestoreview.restauration_terminee"),
            style = MaterialTheme.typography.h6,
            fontWeight = FontWeight.Bold
        )
    },
    text = {
        Card(Modifier.fillMaxWidth(), elevation = 2.dp) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    translate("auto.view.startupbackupdialog.donnees_restaurees_avec_succes"),
                    style = MaterialTheme.typography.subtitle1,
                    fontWeight = FontWeight.Medium
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    bilan.parNature().take(4).forEach { (libelle, nombre) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                "$nombre",
                                style = MaterialTheme.typography.h6,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colors.primary
                            )
                            Text(translate(libelle), style = MaterialTheme.typography.caption)
                        }
                    }
                }
            }
        }
    },
    confirmButton = { Button(onClick = onFermer) { Text(translate(General.OK)) } }
)
