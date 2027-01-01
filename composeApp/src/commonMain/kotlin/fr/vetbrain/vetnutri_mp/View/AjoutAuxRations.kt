package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.FloatingActionButton
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ajouterOuCumulerAliment
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.orUserError
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.lancerEcriture

/** Quantité (g) d'un aliment qu'on vient d'ajouter à une ration. */
private const val QUANTITE_AJOUTEE = 100.0

/** Boutons flottants qui ajoutent l'[aliment] choisi à la ration choisie (« + »), ou à une nouvelle (« +R »). */
@Composable
internal fun AjoutAuxRations(viewModel: AnimalDetailViewModel, aliment: AlimentEv?, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    fun ajouter(nouvelleRation: Boolean) {
        val choisi = aliment.orUserError(translate("erreur.raison.aucunAliment")) ?: return
        scope.lancerEcriture { viewModel.ajouterAUneRation(choisi, nouvelleRation) }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(24.dp)) {
        FloatingActionButton(
            onClick = { ajouter(nouvelleRation = false) },
            backgroundColor = VetNutriColors.Primary,
            contentColor = Color.White
        ) {
            Icon(
                Icons.Default.Add,
                contentDescription = translate("auto.view.analysegraphiquealimentsview.ajouter_a_la_ration")
            )
        }
        FloatingActionButton(
            onClick = { ajouter(nouvelleRation = true) },
            backgroundColor = VetNutriColors.Secondary,
            contentColor = Color.White
        ) { Text("+R", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
    }
}

/** Ajoute l'aliment à la ration choisie, ou à une nouvelle qui porte sa marque, puis montre cette ration. */
private suspend fun AnimalDetailViewModel.ajouterAUneRation(aliment: AlimentEv, nouvelleRation: Boolean) {
    val complet = getAlimentComplet(aliment.uuid)
        .orUserError(translate("erreur.raison.alimentIntrouvable", aliment.nom ?: aliment.uuid)) ?: return
    // Ration et consultation lues après le chargement : leur choix a pu changer
    val depart = if (nouvelleRation) {
        Ration(name = complet.brand ?: complet.nom ?: translate("graphAliments.newRation"), actual = false)
    } else selectedRation.value.orUserError(translate("erreur.raison.aucuneRation")) ?: return
    val consultation = selectedConsultation.value
        .orUserError(translate("erreur.raison.aucuneConsultation")) ?: return

    val ligne = AlimentRation(
        refAlimUnif = complet.uuid, quantite = QUANTITE_AJOUTEE, aliment = complet, refRation = depart.uuid
    )
    val ration = depart.copy(
        alimentMutableList = ajouterOuCumulerAliment(depart.alimentMutableList, ligne).toMutableList()
    )
    if (nouvelleRation) addRationToConsultation(ration)
    else {
        val rations = consultation.rations.toMutableList()
        val rang = rations.indexOfFirst { it.uuid == ration.uuid }
        if (rang < 0) return UserErrors.report(translate("erreur.rationHorsConsultation", ration.name))
        rations[rang] = ration
        updateConsultation(consultation.copy(rations = rations))
    }
    selectRation(ration)
}
