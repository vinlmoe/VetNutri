package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BoutonContour
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.ChampLigne
import fr.vetbrain.vetnutri_mp.Components.LocalSynchronisation
import fr.vetbrain.vetnutri_mp.Components.MessagesEcran
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Utils.imageDepuisBase64
import fr.vetbrain.vetnutri_mp.ViewModel.IdentiteEspaceViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel
import fr.vetbrain.vetnutri_mp.openImageFileBase64

/**
 * Coordonnées et logo d'un espace, en tête de ses comptes rendus et ordonnances (responsable) :
 * section de la gestion d'un espace (« Mon compte », Organisation).
 */
@Composable
fun IdentiteEspaceEditeur(espaceId: String) {
    val synchronisation = LocalSynchronisation.current ?: return
    val espaceOuvert = synchronisation.etat.collectAsState().value.espace?.id == espaceId
    val viewModel = rememberViewModel(espaceId, synchronisation) {
        IdentiteEspaceViewModel(espaceId, { synchronisation.identiteEspaces() }, espaceOuvert)
    }
    val ecran by viewModel.ecran.collectAsState()
    LaunchedEffect(viewModel) { viewModel.charger() }
    val identite = ecran.identite ?: return
    var saisie by remember(identite.coordonnees) { mutableStateOf(identite.coordonnees) }

    Column(
            Modifier.fillMaxWidth().padding(top = AppSizes.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        Text(translate("espace.identite.titre"), style = MaterialTheme.typography.subtitle1)
        Text(translate("espace.identite.aide"), style = MaterialTheme.typography.caption)
        MessagesEcran(ecran.message, ecran.erreur)

        val image = remember(identite.logo?.data) { identite.logo?.data?.let(::imageDepuisBase64) }
        if (image != null) {
            Image(
                    image, contentDescription = translate("espace.identite.logo"),
                    modifier = Modifier.heightIn(max = 60.dp).widthIn(max = 180.dp)
            )
        } else {
            Text(translate("espace.identite.sansLogo"), style = MaterialTheme.typography.body2, color = Color.Gray)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
            val cleChoix = if (identite.logo == null) "espace.identite.choisirLogo" else "espace.identite.changerLogo"
            BoutonContour(translate(cleChoix), !ecran.chargement) {
                viewModel.choisirLogo { openImageFileBase64() }
            }
            if (identite.logo != null) {
                var aRetirer by remember { mutableStateOf(false) }
                BoutonTexte(translate("espace.identite.retirerLogo"), !ecran.chargement) { aRetirer = true }
                if (aRetirer) {
                    Confirmation(
                            "espace.identite.retirerLogo", translate("espace.identite.retirerLogo.confirmer"),
                            { aRetirer = false }, viewModel::retirerLogo
                    )
                }
            }
        }
        Text(translate("espace.identite.logoAide"), style = MaterialTheme.typography.caption, color = Color.Gray)

        ChampLigne("espace.identite.adresse", saisie.adresse, LONGUEUR_COORDONNEE) {
            saisie = saisie.copy(adresse = it)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
            ChampLigne("espace.identite.codePostal", saisie.codePostal, LONGUEUR_COORDONNEE, Modifier.weight(1f)) {
                saisie = saisie.copy(codePostal = it)
            }
            ChampLigne("espace.identite.ville", saisie.ville, LONGUEUR_COORDONNEE, Modifier.weight(2f)) {
                saisie = saisie.copy(ville = it)
            }
        }
        ChampLigne("espace.identite.telephone", saisie.telephone, LONGUEUR_COORDONNEE) {
            saisie = saisie.copy(telephone = it)
        }
        ChampLigne("espace.identite.email", saisie.email, LONGUEUR_COORDONNEE) { saisie = saisie.copy(email = it) }
        BoutonContour(translate("espace.identite.enregistrer"), !ecran.chargement && saisie != identite.coordonnees) {
            viewModel.enregistrer(saisie)
        }
    }
}

private const val LONGUEUR_COORDONNEE = 200
