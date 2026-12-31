package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.ActiviteUtilisateur
import fr.vetbrain.vetnutri_mp.Components.rememberOuvrirAdresse
import fr.vetbrain.vetnutri_mp.Compte.AnnonceSite
import fr.vetbrain.vetnutri_mp.Compte.NatureAnnonce
import fr.vetbrain.vetnutri_mp.Compte.PagesLegales
import fr.vetbrain.vetnutri_mp.Enumer.TextConstant
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.EtatSynchronisation
import fr.vetbrain.vetnutri_mp.Sync.SynchronisationService
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.ViewModel.AnnoncesViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel
import kotlinx.coroutines.delay

/** Annonce sur une ligne, dans la langue de l'interface (texte brut : aucun lien, aucune mise en forme). */
internal fun texteAnnonce(annonce: AnnonceSite): String {
    val texte = annonce.texte(LocalizationManager.currentLocale)
    if (annonce.kind != NatureAnnonce.MAINTENANCE) return texte
    return "${translate("annonce.nature.maintenance")}${deuxPoints()} $texte"
}

/**
 * En tête de l'application : mise à jour demandée par le site, annonces, puis organisations du compte
 * bientôt effacées. Relu de temps en temps, tant que l'utilisateur est là ([activite]).
 */
@Composable
fun BandeauAnnonces(synchronisation: SynchronisationService, activite: ActiviteUtilisateur) {
    val etat by synchronisation.etat.collectAsState()
    val viewModel = rememberViewModel(synchronisation, etat.sessionOuverte, etat.compte?.id) {
        AnnoncesViewModel({ synchronisation.annonces() }, { synchronisation.membres() })
    }
    LaunchedEffect(viewModel) {
        val attendreGeste = activite.attente()
        while (true) {
            viewModel.charger()
            delay(AnnoncesViewModel.PERIODE_MS)
            attendreGeste()
        }
    }
    val ecran by viewModel.ecran.collectAsState()
    Column(Modifier.fillMaxWidth()) {
        BandeauMiseAJour(etat)
        ecran.annoncesVisibles.forEach { annonce ->
            LigneBandeau(texteAnnonce(annonce), annonce.kind == NatureAnnonce.MAINTENANCE) {
                viewModel.masquer(annonce)
            }
        }
        ecran.fermeturesVisibles.forEach { espace ->
            val date = dateHeureIsoLisible(espace.closingAt)
            LigneBandeau(translate("membres.fermeture.bandeau", espace.name, date), true) { viewModel.masquer(espace) }
        }
    }
}

/**
 * Site plus récent que l'application : synchronisation suspendue, mise à jour proposée. Masqué
 * jusqu'au prochain démarrage.
 */
@Composable
internal fun BandeauMiseAJour(etat: EtatSynchronisation) {
    var masquee by remember { mutableStateOf<String?>(null) }
    val version = etat.versionRequise?.takeIf { it != masquee } ?: return
    LigneBandeau(translate("sync.miseAJour.titre"), true, { PropositionMiseAJour(etat, Color.White) }) {
        masquee = version
    }
}

/** Ce que demande le site et le bouton qui ouvre sa page de téléchargement ; rien quand l'application est à jour. */
@Composable
fun PropositionMiseAJour(etat: EtatSynchronisation, couleur: Color = VetNutriColors.Error) {
    val version = etat.versionRequise ?: return
    val ouvrir = rememberOuvrirAdresse()
    Text(
            translate("sync.miseAJour.texte", version, TextConstant.VERSION.value),
            color = couleur, style = MaterialTheme.typography.body2
    )
    OutlinedButton(
            onClick = { ouvrir(PagesLegales.telechargement(etat.adresseServeur)) },
            border = BorderStroke(1.dp, couleur),
            colors = ButtonDefaults.outlinedButtonColors(backgroundColor = Color.Transparent, contentColor = couleur)
    ) { Text(translate("sync.miseAJour.bouton")) }
}

/** Une ligne du bandeau, rouge si elle est [importante], et sa croix ; [suite] : sous le texte. */
@Composable
private fun LigneBandeau(
        texte: String, importante: Boolean, suite: @Composable () -> Unit = {}, onMasquer: () -> Unit
) {
    val fond = if (importante) VetNutriColors.Error else VetNutriColors.Primary
    Row(
            Modifier.fillMaxWidth().background(fond).padding(start = AppSizes.paddingMedium),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        Column(Modifier.weight(1f).padding(vertical = AppSizes.paddingSmall)) {
            Text(texte, color = Color.White, style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium)
            suite()
        }
        IconButton(onClick = onMasquer) {
            Icon(Icons.Filled.Close, contentDescription = translate("commun.masquer"), tint = Color.White)
        }
    }
}
