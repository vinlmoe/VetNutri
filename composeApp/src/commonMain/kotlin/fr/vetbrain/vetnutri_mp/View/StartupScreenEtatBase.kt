package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Database
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Startup
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/**
 * Contenu de la base, versions des données, et boutons de mise à jour, de restauration et d'examen. Continuer et
 * l'acceptation des conditions sont dans la barre fixe du bas de l'écran.
 */
@Composable
internal fun EtatBaseDemarrage(
    etat: EtatDemarrage,
    statut: DatabaseStatus,
    onRestaurer: () -> Unit,
    onExamen: () -> Unit
) {
    CarteContenu(statut)
    if (etat.versionImportee != null || etat.versionIntegree != null) {
        Spacer(Modifier.height(16.dp))
        CarteVersionsDonnees(etat)
    }
    Spacer(Modifier.height(32.dp))
    when {
        etat.ecritureEnCours -> MiseAJourEnCours()
        // Appareil associé : la base partagée se met à jour par la synchronisation
        etat.catalogueDuServeur -> Text(
            translate("startup.catalogueServeur"),
            style = MaterialTheme.typography.caption,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        statut.needsUpdate || etat.donneesPlusRecentes -> {
            val libelle = when {
                statut.foodCount == 0 -> "startup.installDb"
                etat.donneesPlusRecentes -> Startup.UPDATE_DATA
                else -> Startup.UPDATE_DB
            }
            BoutonPrincipal(onClick = etat::demanderMiseAJour, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(translate(libelle), fontSize = 16.sp)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (!etat.conditionsAcceptees) {
        Spacer(Modifier.height(16.dp))
        return
    }
    if (!etat.ecritureEnCours) {
        val couleurs = ButtonDefaults.outlinedButtonColors(contentColor = VetNutriColors.Secondary)
        val taille = Modifier.fillMaxWidth().height(48.dp)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onRestaurer, modifier = taille, colors = couleurs) {
            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(translate(Startup.RESTORE_BACKUP))
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onExamen, modifier = taille, colors = couleurs) { Text(translate(Startup.EXAM_MODE)) }
    }
    Spacer(Modifier.height(16.dp))
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = 2.dp,
        backgroundColor = MaterialTheme.colors.primary.copy(alpha = 0.1f)
    ) {
        InformationAvecIcone(
            translate("terms.accepted"),
            MaterialTheme.colors.primary,
            tailleIcone = 20,
            Modifier.padding(16.dp)
        )
    }
}

@Composable
private fun CarteContenu(statut: DatabaseStatus) {
    val erreur = MaterialTheme.colors.error
    val incomplete = statut.needsUpdate
    val couleur = if (incomplete) erreur else VetNutriColors.Primary
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = 4.dp,
        backgroundColor = if (incomplete) erreur.copy(alpha = 0.1f) else MaterialTheme.colors.surface
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (incomplete) Icons.Default.Warning else Icons.Default.Info,
                    contentDescription = null,
                    tint = couleur
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    translate(if (incomplete) Database.INCOMPLETE_TITLE else Database.COMPLETE_TITLE),
                    style = MaterialTheme.typography.h6,
                    fontWeight = FontWeight.Bold,
                    color = couleur
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Compteur(Database.STAT_FOODS, statut.foodCount, indispensable = true)
                Compteur(Database.STAT_REFERENCES, statut.referenceCount, indispensable = true)
                Compteur(Database.STAT_CONSEILS, statut.conseilsCount, indispensable = false)
            }
            statut.error?.let {
                Text(
                    "⚠️ $it",
                    style = MaterialTheme.typography.body2,
                    color = erreur,
                    textAlign = TextAlign.Center
                )
            }
            if (incomplete) Text(
                translate(Database.RECOMMENDED_UPDATE),
                style = MaterialTheme.typography.body2,
                color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                textAlign = TextAlign.Center
            )
        }
    }
}

/** Nombre d'éléments d'une nature, en rouge s'il est nul alors qu'elle est [indispensable]. */
@Composable
private fun Compteur(cle: String, nombre: Int, indispensable: Boolean) =
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "$nombre",
            style = MaterialTheme.typography.h4,
            fontWeight = FontWeight.Bold,
            color = if (indispensable && nombre == 0) MaterialTheme.colors.error else VetNutriColors.Primary
        )
        Text(
            translate(cle),
            style = MaterialTheme.typography.caption,
            color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f)
        )
    }

/** Version des données importées et version livrée avec l'application. */
@Composable
private fun CarteVersionsDonnees(etat: EtatDemarrage) = Card(Modifier.fillMaxWidth(), elevation = 2.dp) {
    Column(Modifier.padding(16.dp)) {
        Text(
            translate(Startup.DATA_VERSIONS),
            style = MaterialTheme.typography.subtitle1,
            fontWeight = FontWeight.Bold,
            color = VetNutriColors.Primary
        )
        Spacer(Modifier.height(8.dp))
        val importee = etat.versionImportee
        Text(
            if (importee == null) translate(Startup.VERSION_NONE) else translate(Startup.VERSION_CURRENT, "v$importee"),
            style = MaterialTheme.typography.body2,
            color = if (importee == null) couleurDiscrete() else Color.Unspecified
        )
        etat.versionIntegree?.let {
            Text(translate(Startup.VERSION_EMBEDDED, "v$it"), style = MaterialTheme.typography.body2)
        }
        if (etat.donneesPlusRecentes) {
            Spacer(Modifier.height(8.dp))
            InformationAvecIcone(
                translate(Startup.NEW_VERSION_AVAILABLE),
                MaterialTheme.colors.secondary,
                tailleIcone = 16
            )
        }
    }
}

@Composable
private fun InformationAvecIcone(texte: String, couleur: Color, tailleIcone: Int, modifier: Modifier = Modifier) =
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Default.Info,
            contentDescription = null,
            tint = couleur,
            modifier = Modifier.size(tailleIcone.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(texte, style = MaterialTheme.typography.body2, color = couleur, fontWeight = FontWeight.Medium)
    }

@Composable
private fun MiseAJourEnCours() = Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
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
