package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.AlertDialog
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampLigne
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.DialogueFormulaire
import fr.vetbrain.vetnutri_mp.Components.LocalSynchronisation
import fr.vetbrain.vetnutri_mp.Data.ExamSession
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Startup
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Terms
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Testers
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Update
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureLisible

private val TESTEURS =
    listOf("Antoine Rached", "Mathilde Thierry", "Tiphaine Blanchard", "Virginie Durand Lefebvre")

private val POINTS_DES_CONDITIONS = with(Terms) {
    listOf(
        POINT_VETS,
        POINT_INFORMATIVE,
        POINT_NO_MEDICAL,
        POINT_RESPONSIBILITY,
        POINT_FREE,
        POINT_EDUCATIONAL,
        POINT_CONFIDENTIAL,
        POINT_DATA_EXPORT,
        POINT_PRIVACY_POLICY
    )
}

/** Fenêtres que l'état de la base impose : mise à jour des données, sauvegarde à reprendre, base illisible. */
@Composable
internal fun DialoguesDeLaBase(etat: EtatDemarrage) {
    if (etat.propositionVisible) JsonUpdateDialog(
        versionImportee = etat.versionImportee,
        versionIntegree = etat.versionIntegree,
        onConfirm = { etat.confirmerMiseAJour(force = false) },
        onDismiss = etat::refuserProposition
    )
    if (etat.miseAJourAConfirmer) ConfirmDialog(
        title = translate(Update.CONFIRM_TITLE),
        message = translate(Update.DB_CONFIRM_MSG),
        onConfirm = { etat.confirmerMiseAJour(force = true) },
        onDismiss = etat::annulerMiseAJour
    )
    if (etat.baseIllisible) {
        val secours = etat.sauvegardeDeSecours?.let {
            translate("startup.db_unreadable_backup_hint", dateHeureLisible(it.createdAt), "${it.animalCount}")
        } ?: translate("startup.db_unreadable_no_backup_hint")
        val cause = etat.statut?.error ?: translate("general.unknownError")
        ConfirmDialog(
            title = translate("startup.db_unreadable_title"),
            message = translate("startup.db_unreadable_message", cause) + "\n\n" + secours,
            confirmText = translate(General.RESET),
            isDestructive = true,
            onConfirm = etat::reinitialiserLaBase,
            onDismiss = etat::garderBaseIllisible
        )
    }
    etat.sauvegardeProposee?.takeUnless { etat.restauration }?.let { sauvegarde ->
        ConfirmDialog(
            title = translate("startup.empty_db_restore_title"),
            message = translate(
                "startup.empty_db_restore_message",
                dateHeureLisible(sauvegarde.createdAt),
                "${sauvegarde.animalCount}",
                "${sauvegarde.rationCount}",
                "${sauvegarde.foodCount}"
            ),
            confirmText = translate("commun.restaurer"),
            dismissText = translate("commun.plusTard"),
            onConfirm = { etat.restaurerSauvegarde(sauvegarde) },
            onDismiss = etat::fermerProposition
        )
    }
    etat.messageRestauration?.let {
        Information("startup.empty_db_restore_title", it, etat::fermerMessageRestauration)
    }
    if (etat.reinitialisationPrevue) Information(
        "startup.db_unreadable_title",
        translate("startup.reinitialisationAuRedemarrage"),
        etat::fermerReinitialisation
    )
}

@Composable
private fun Information(cleTitre: String, message: String, onFermer: () -> Unit) = AlertDialog(
    onDismissRequest = onFermer,
    title = { Text(translate(cleTitre)) },
    text = { Text(message) },
    confirmButton = { TextButton(onClick = onFermer) { Text(translate(General.OK)) } }
)

/** Données intégrées plus récentes que la base. Sans [versionImportee], c'est une première installation. */
@Composable
private fun JsonUpdateDialog(
    versionImportee: String?,
    versionIntegree: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val installation = versionImportee == null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colors.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    translate(if (installation) "startup.installDb" else Update.DATA_CONFIRM_TITLE),
                    style = MaterialTheme.typography.h6
                )
            }
        },
        text = {
            Column {
                Text(
                    translate(if (installation) "startup.installDesc" else Update.DETECTION_MSG),
                    style = MaterialTheme.typography.body1,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                if (!installation) {
                    Card(Modifier.fillMaxWidth(), elevation = 2.dp) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                translate(Update.VERSIONS),
                                style = MaterialTheme.typography.subtitle2,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            LigneVersion(Update.ACTUAL, versionImportee)
                            LigneVersion(Update.NEW, versionIntegree, MaterialTheme.colors.primary)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(translate(Update.INCLUDES_MSG), style = MaterialTheme.typography.body2)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        translate(Update.WANT_TO_INSTALL),
                        style = MaterialTheme.typography.body2,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        confirmButton = {
            BoutonPrincipal(onClick = onConfirm) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(translate(if (installation) "startup.install" else Update.UPDATE_BUTTON))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(translate(if (installation) "startup.continueWithoutDb" else "commun.plusTard"))
            }
        }
    )
}

@Composable
private fun LigneVersion(cle: String, version: String?, couleur: Color = Color.Unspecified) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(translate(cle), style = MaterialTheme.typography.body2, color = couleur)
        Text(
            version ?: translate(General.NONE),
            style = MaterialTheme.typography.body2,
            fontWeight = FontWeight.Medium,
            color = couleur
        )
    }

/** Conditions générales d'utilisation, à accepter avant d'ouvrir l'application. */
@Composable
internal fun TermsAndConditionsDialog(onAccept: () -> Unit, onDismiss: () -> Unit) = AppAlertDialog(
    onDismissRequest = onDismiss,
    title = {
        Text(translate(Terms.FULL_TITLE), style = MaterialTheme.typography.h6, fontWeight = FontWeight.Bold)
    },
    text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            Text(
                translate(Terms.SUBTITLE),
                style = MaterialTheme.typography.subtitle1,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            Text(
                translate(Terms.WARNING),
                style = MaterialTheme.typography.body2,
                color = MaterialTheme.colors.error,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 16.dp)
            )
            Text(
                translate(Terms.ACCEPT_HEADER),
                style = MaterialTheme.typography.body1,
                modifier = Modifier.padding(bottom = 16.dp)
            )
            Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                POINTS_DES_CONDITIONS.forEach { Text(translate(it), style = MaterialTheme.typography.body2) }
            }
            // Service en ligne (compte, synchronisation, version web) : pages publiées
            LiensLegaux(
                site = LocalSynchronisation.current?.etat?.value?.adresseServeur,
                avecIntro = true,
                modifier = Modifier.padding(bottom = 16.dp)
            )
            Text(
                translate(Terms.AUTHOR_FOOTER),
                style = MaterialTheme.typography.caption,
                color = VetNutriColors.Secondary,
                textAlign = TextAlign.Center
            )
        }
    },
    confirmButton = { BoutonPrincipal(translate(Terms.ACCEPT_BUTTON), onClick = onAccept) },
    dismissButton = { OutlinedButton(onClick = onDismiss) { Text(translate(General.CLOSE)) } }
)

/** Remerciement nominatif aux testeurs. */
@Composable
internal fun TestersDialog(onDismiss: () -> Unit) = AppAlertDialog(
    onDismissRequest = onDismiss,
    title = {
        Text(translate(Testers.TITLE), style = MaterialTheme.typography.h6, fontWeight = FontWeight.Bold)
    },
    text = {
        Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
            Text(
                translate(Testers.THANKS_MESSAGE),
                style = MaterialTheme.typography.body2,
                modifier = Modifier.padding(bottom = 16.dp)
            )
            TESTEURS.forEach {
                Text("• $it", style = MaterialTheme.typography.body2, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    },
    confirmButton = { BoutonPrincipal(translate(General.CLOSE), onClick = onDismiss) }
)

/** Entrée en mode examen : l'étudiant s'identifie. [saisie] est gardée par l'appelant quand la fenêtre se ferme. */
@Composable
internal fun DialogueExamen(
    saisie: ExamSession,
    onSaisie: (ExamSession) -> Unit,
    onCommencer: (ExamSession) -> Unit,
    onDismiss: () -> Unit
) = DialogueFormulaire(
    titre = translate(Startup.EXAM_MODE_TITLE),
    confirmer = translate(Startup.EXAM_START),
    actif = saisie.studentNumber.isNotBlank() && saisie.studentId.isNotBlank(),
    onFermer = onDismiss,
    onConfirmer = { onCommencer(ExamSession(saisie.studentNumber.trim(), saisie.studentId.trim())) }
) {
    Text(translate(Startup.EXAM_INSTRUCTIONS))
    ChampLigne(Startup.EXAM_STUDENT_NUMBER, saisie.studentNumber) { onSaisie(saisie.copy(studentNumber = it)) }
    ChampLigne(Startup.EXAM_STUDENT_ID, saisie.studentId) { onSaisie(saisie.copy(studentId = it)) }
}
