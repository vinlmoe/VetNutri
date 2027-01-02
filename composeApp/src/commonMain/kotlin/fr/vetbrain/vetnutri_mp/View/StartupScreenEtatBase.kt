package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Database
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Startup
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/**
 * État de la base et version des données, mise à jour s'il en faut une, [continuer], puis les actions plus rares :
 * restaurer une sauvegarde et passer un examen.
 */
@Composable
internal fun ColumnScope.EtatBaseDemarrage(
    etat: EtatDemarrage,
    statut: DatabaseStatus,
    onRestaurer: () -> Unit,
    onExamen: () -> Unit,
    continuer: @Composable () -> Unit
) {
    Contenu(etat, statut)
    when {
        etat.ecritureEnCours -> MiseAJourEnCours()
        // Appareil associé : la base partagée se met à jour par la synchronisation
        etat.catalogueDuServeur -> Text(
            translate("startup.catalogueServeur"),
            style = MaterialTheme.typography.body2,
            color = couleurDiscrete()
        )
        etat.miseAJourUtile -> {
            val libelle = when {
                statut.foodCount == 0 -> "startup.installDb"
                etat.donneesPlusRecentes -> Startup.UPDATE_DATA
                else -> Startup.UPDATE_DB
            }
            BoutonPrincipal(etat::demanderMiseAJour, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(translate(libelle))
            }
        }
    }
    continuer()
    if (!etat.conditionsAcceptees || etat.ecritureEnCours) return
    Divider()
    Column {
        ActionSecondaire(translate(Startup.RESTORE_BACKUP), Icons.Default.Restore, onRestaurer)
        ActionSecondaire(translate(Startup.EXAM_MODE), Icons.Default.School, onExamen)
    }
}

@Composable
private fun ActionSecondaire(texte: String, icone: ImageVector, onClick: () -> Unit) = TextButton(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    colors = ButtonDefaults.textButtonColors(contentColor = VetNutriColors.PrimaryVariant)
) {
    Icon(icone, contentDescription = null, modifier = Modifier.size(20.dp))
    Spacer(Modifier.width(12.dp))
    Text(texte, Modifier.weight(1f))
}

@Composable
private fun Contenu(etat: EtatDemarrage, statut: DatabaseStatus) {
    val erreur = MaterialTheme.colors.error
    val incomplete = statut.needsUpdate
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (incomplete) Icons.Default.Warning else Icons.Default.CheckCircle,
            contentDescription = null,
            tint = if (incomplete) erreur else VetNutriColors.Conforme
        )
        Spacer(Modifier.width(12.dp))
        Text(
            translate(if (incomplete) Database.INCOMPLETE_TITLE else Database.COMPLETE_TITLE),
            style = MaterialTheme.typography.h6,
            color = if (incomplete) erreur else Color.Unspecified
        )
    }
    Row(Modifier.fillMaxWidth()) {
        Compteur(Database.STAT_FOODS, statut.foodCount, indispensable = true)
        Compteur(Database.STAT_REFERENCES, statut.referenceCount, indispensable = true)
        Compteur(Database.STAT_CONSEILS, statut.conseilsCount, indispensable = false)
    }
    statut.error?.let { Text(it, style = MaterialTheme.typography.body2, color = erreur) }
    if (incomplete) Text(translate(Database.RECOMMENDED_UPDATE), style = MaterialTheme.typography.body2)
    VersionsDonnees(etat)
}

/** Nombre d'éléments d'une nature, en rouge s'il est nul alors qu'elle est [indispensable]. */
@Composable
private fun RowScope.Compteur(cle: String, nombre: Int, indispensable: Boolean) = Column(Modifier.weight(1f)) {
    Text(
        "$nombre",
        style = MaterialTheme.typography.h6,
        color = if (indispensable && nombre == 0) MaterialTheme.colors.error else VetNutriColors.PrimaryVariant
    )
    Text(translate(cle), style = MaterialTheme.typography.body2, color = couleurDiscrete())
}

/** Version des données importées ; celle livrée avec l'application n'est dite que si elle est plus récente. */
@Composable
private fun VersionsDonnees(etat: EtatDemarrage) {
    val importee = etat.versionImportee
    val integree = etat.versionIntegree
    if (importee == null && integree == null) return
    Column {
        Text(
            translate(Startup.DATA_VERSIONS) + deuxPoints() + " " + (importee ?: translate(Startup.VERSION_NONE)),
            style = MaterialTheme.typography.body2,
            color = couleurDiscrete()
        )
        if (etat.donneesPlusRecentes && integree != null) Text(
            translate(Startup.NEW_VERSION_AVAILABLE) + deuxPoints() + " " + integree,
            style = MaterialTheme.typography.body2,
            color = VetNutriColors.PrimaryVariant,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun MiseAJourEnCours() = Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.Center
) {
    CircularProgressIndicator(Modifier.size(24.dp), color = VetNutriColors.Primary, strokeWidth = 2.dp)
    Spacer(Modifier.width(16.dp))
    Text(
        translate(Startup.UPDATING_IN_PROGRESS),
        style = MaterialTheme.typography.body1,
        color = VetNutriColors.Primary,
        fontWeight = FontWeight.Medium
    )
}
