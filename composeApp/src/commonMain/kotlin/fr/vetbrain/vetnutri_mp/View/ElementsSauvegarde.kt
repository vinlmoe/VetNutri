package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository.ImportCounts
import fr.vetbrain.vetnutri_mp.Service.BackupService.BackupMetadata
import fr.vetbrain.vetnutri_mp.Utils.dateHeureLisible

// Éléments communs à la gestion des sauvegardes (Paramètres) et à leur restauration au démarrage.

/** Date, fichier, contenu et taille ([taille]) d'une sauvegarde ; [actions] à droite de la date. */
@Composable
internal fun CarteSauvegarde(
    sauvegarde: BackupMetadata,
    taille: String,
    elevation: Dp,
    modifier: Modifier = Modifier,
    longTermeSignale: Boolean = false,
    actions: @Composable RowScope.() -> Unit
) = Card(modifier.fillMaxWidth(), elevation = elevation) {
    val discret = couleurDiscrete()
    Column(Modifier.padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    dateHeureLisible(sauvegarde.createdAt),
                    style = MaterialTheme.typography.subtitle1,
                    fontWeight = FontWeight.Bold
                )
                if (longTermeSignale && sauvegarde.isLongTerm) Text(
                    translate("backup.long_term_label"),
                    style = MaterialTheme.typography.caption,
                    color = MaterialTheme.colors.primary,
                    fontWeight = FontWeight.Bold
                )
                Text(sauvegarde.fileName, style = MaterialTheme.typography.body2, color = discret)
            }
            Row(content = actions)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf(
                "legacy.animaux" to sauvegarde.animalCount,
                "database.stat.foods" to sauvegarde.foodCount,
                "legacy.equations" to sauvegarde.equationCount,
                "database.stat.conseils" to sauvegarde.conseilCount
            ).forEach { (libelle, nombre) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "$nombre",
                        style = MaterialTheme.typography.subtitle1,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colors.primary
                    )
                    Text(translate(libelle), style = MaterialTheme.typography.body2, color = discret)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            translate("auto.view.backuprestoreview.taille_arg", taille),
            style = MaterialTheme.typography.body2,
            color = discret
        )
    }
}

/** Remplace la liste quand il n'y a aucune sauvegarde ; [conseil] dit quoi faire. */
@Composable
internal fun AucuneSauvegarde(conseil: String) =
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val discret = couleurDiscrete()
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(64.dp), tint = discret)
            Spacer(Modifier.height(16.dp))
            Text(
                translate("auto.view.backuprestoreview.aucune_sauvegarde_disponible"),
                style = MaterialTheme.typography.subtitle1,
                color = discret
            )
            Spacer(Modifier.height(8.dp))
            Text(conseil, style = MaterialTheme.typography.body2, color = discret, textAlign = TextAlign.Center)
        }
    }

/** Échec de la dernière opération sur les sauvegardes ; sans [onFermer], il ne se ferme pas. */
@Composable
internal fun CarteErreurSauvegarde(message: String, onFermer: (() -> Unit)? = null) {
    val rouge = MaterialTheme.colors.error
    Card(Modifier.fillMaxWidth(), backgroundColor = rouge.copy(alpha = 0.15f)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Error, contentDescription = null, tint = rouge)
            Spacer(Modifier.width(8.dp))
            Text(message, color = rouge, modifier = Modifier.weight(1f))
            if (onFermer != null) IconButton(onClick = onFermer) {
                Icon(Icons.Default.Close, contentDescription = translate("general.close"), tint = rouge)
            }
        }
    }
    Spacer(Modifier.height(16.dp))
}

/** Clé du libellé et nombre d'éléments restaurés, les plus importants d'abord. */
internal fun ImportCounts.parNature(): List<Pair<String, Int>> = listOf(
    "auto.view.backuprestoreview.animaux" to animals,
    "database.stat.foods" to foods,
    "new_reference.tab.equations" to equations,
    "database.stat.conseils" to conseils,
    "crossConsultation.rationsLabel" to rations,
    "settings.tabRecipes" to recipes,
    "database.stat.references" to references,
    "auto.view.backuprestoreview.biblios" to biblios
)
