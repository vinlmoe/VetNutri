package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Restore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Components.RetourSysteme
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Backup
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository.ImportCounts
import fr.vetbrain.vetnutri_mp.Service.BackupService.BackupMetadata
import fr.vetbrain.vetnutri_mp.Utils.dateHeureLisible
import fr.vetbrain.vetnutri_mp.ViewModel.BackupRestoreViewModel

/** Paramètres > Sauvegardes : en créer une, en supprimer, ou remplacer le contenu de la base par l'une d'elles. */
@Composable
fun BackupRestoreView(viewModel: BackupRestoreViewModel, onBack: () -> Unit) {
    val sauvegardes by viewModel.backups.collectAsState()
    val lectureEnCours by viewModel.isLoading.collectAsState()
    val restauration by viewModel.isRestoring.collectAsState()
    val erreur by viewModel.error.collectAsState()
    val bilan by viewModel.showRestoreResultDialog.collectAsState()
    var aSupprimer by remember { mutableStateOf<BackupMetadata?>(null) }
    var aRestaurer by remember { mutableStateOf<BackupMetadata?>(null) }

    RetourSysteme(onBack)
    LaunchedEffect(Unit) { viewModel.clearError() }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        EnTete(onBack, creationPossible = !lectureEnCours && !restauration, onCreer = viewModel::createManualBackup)
        Spacer(Modifier.height(16.dp))
        erreur?.let { CarteErreurSauvegarde(it, onFermer = viewModel::clearError) }
        if (restauration) {
            AvancementRestauration(viewModel)
            Spacer(Modifier.height(16.dp))
        }
        when {
            lectureEnCours -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            sauvegardes.isEmpty() ->
                AucuneSauvegarde(
                    translate("auto.view.backuprestoreview.creez_votre_premiere_sauvegarde_en_cliquant_sur")
                )
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sauvegardes, key = { it.filePath }) { sauvegarde ->
                    CarteSauvegarde(
                        sauvegarde,
                        viewModel.formatFileSize(sauvegarde.fileSize),
                        elevation = 4.dp,
                        longTermeSignale = true
                    ) {
                        IconButton(onClick = { aRestaurer = sauvegarde }) {
                            Icon(
                                Icons.Default.Restore,
                                contentDescription = translate("commun.restaurer"),
                                tint = MaterialTheme.colors.primary
                            )
                        }
                        IconButton(onClick = { aSupprimer = sauvegarde }) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = translate(General.DELETE),
                                tint = MaterialTheme.colors.error
                            )
                        }
                    }
                }
            }
        }
    }

    aSupprimer?.let { sauvegarde ->
        ConfirmDialog(
            title = translate("auto.view.backuprestoreview.supprimer_la_sauvegarde"),
            message = translate(
                "auto.view.backuprestoreview.etes_vous_sur_de_vouloir_supprimer_la_sauvegarde_d",
                dateHeureLisible(sauvegarde.createdAt)
            ),
            confirmText = translate(General.DELETE),
            isDestructive = true,
            onConfirm = {
                aSupprimer = null
                viewModel.deleteBackup(sauvegarde)
            },
            onDismiss = { aSupprimer = null }
        )
    }
    aRestaurer?.let { sauvegarde ->
        ConfirmDialog(
            title = translate("auto.view.backuprestoreview.restaurer_la_sauvegarde"),
            message = translate(
                "auto.view.backuprestoreview.etes_vous_sur_de_vouloir_restaurer_la_sauvegarde_d",
                dateHeureLisible(sauvegarde.createdAt)
            ) + "\n\n" + translate("auto.view.backuprestoreview.cette_action_remplacera_toutes_les_donnees_actue"),
            confirmText = translate("commun.restaurer"),
            isDestructive = true,
            onConfirm = {
                aRestaurer = null
                viewModel.restoreBackup(sauvegarde)
            },
            onDismiss = { aRestaurer = null }
        )
    }
    bilan?.let { BilanRestauration(it, onFermer = viewModel::dismissRestoreResultDialog) }
}

@Composable
private fun EnTete(onBack: () -> Unit, creationPossible: Boolean, onCreer: () -> Unit) = Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButtonWithTooltip(
            onClick = onBack,
            imageVector = Icons.AutoMirrored.Default.ArrowBack,
            contentDescription = translate("commun.retour"),
            tooltip = translate("commun.retour")
        )
        Text(translate(Backup.TITLE), style = MaterialTheme.typography.h5, fontWeight = FontWeight.Bold)
    }
    Button(onClick = onCreer, enabled = creationPossible) {
        Icon(Icons.Default.Backup, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(translate(Backup.NEW_BACKUP_ACTION))
    }
}

@Composable
private fun AvancementRestauration(viewModel: BackupRestoreViewModel) {
    val avancement by viewModel.restoreProgress.collectAsState()
    val etape by viewModel.restoreLog.collectAsState()
    Card(Modifier.fillMaxWidth(), backgroundColor = MaterialTheme.colors.primary.copy(alpha = 0.12f)) {
        Column(Modifier.padding(16.dp)) {
            Text(
                translate(Backup.RESTORE_IN_PROGRESS),
                style = MaterialTheme.typography.subtitle1,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = avancement.toFloat(), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Text(etape, style = MaterialTheme.typography.body2)
        }
    }
}

/** Nombre d'éléments restaurés de chaque nature, sur trois colonnes. */
@Composable
private fun BilanRestauration(bilan: ImportCounts, onFermer: () -> Unit) = AlertDialog(
    onDismissRequest = onFermer,
    title = {
        Text(
            translate("auto.view.backuprestoreview.restauration_terminee"),
            style = MaterialTheme.typography.h6,
            color = MaterialTheme.colors.primary
        )
    },
    text = {
        Column {
            Text(
                translate("auto.view.backuprestoreview.la_sauvegarde_a_ete_restauree_avec_succes"),
                style = MaterialTheme.typography.body1,
                modifier = Modifier.padding(bottom = 16.dp)
            )
            Card(Modifier.fillMaxWidth(), elevation = 4.dp) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        translate("auto.view.backuprestoreview.bilan_de_l_import"),
                        style = MaterialTheme.typography.subtitle1,
                        fontWeight = FontWeight.Bold
                    )
                    bilan.parNature().chunked(3).forEach { ligne ->
                        Row(Modifier.fillMaxWidth()) {
                            ligne.forEach { (libelle, nombre) ->
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "$nombre",
                                        style = MaterialTheme.typography.h6,
                                        color = MaterialTheme.colors.primary
                                    )
                                    Text(translate(libelle), style = MaterialTheme.typography.body2)
                                }
                            }
                            // Dernière ligne incomplète : garde l'alignement des colonnes
                            if (ligne.size < 3) Spacer(Modifier.weight((3 - ligne.size).toFloat()))
                        }
                    }
                }
            }
        }
    },
    confirmButton = { TextButton(onClick = onFermer) { Text(translate(General.OK)) } }
)
