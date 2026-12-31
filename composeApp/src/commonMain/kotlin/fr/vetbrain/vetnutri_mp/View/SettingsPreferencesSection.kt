package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Components.LigneRadio
import fr.vetbrain.vetnutri_mp.Data.PreferencesApplication
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin
import fr.vetbrain.vetnutri_mp.LocalModeEnLigne
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.Utils.signalerEchecEnregistrement
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import kotlinx.coroutines.launch

/**
 * Paramètres > Préférences : coordonnées reprises dans les documents, et expression des besoins de chaque espèce.
 * [onSpeciesClick] ouvre toutes les préférences d'une espèce.
 */
@Composable
fun PreferencesSection(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
    onSpeciesClick: (Espece) -> Unit = {}
) {
    val lues by produceState<PreferencesApplication?>(null, viewModel) {
        value = lireOuNull("PreferencesSection", "Préférences illisibles, valeurs par défaut affichées") {
            viewModel.getLoadedPreferences()
        } ?: PreferencesApplication()
    }
    when (val preferences = lues) {
        null -> Box(modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = VetNutriColors.Primary)
                Spacer(Modifier.height(16.dp))
                Text(translate("analnut.msg.loading_preferences"))
            }
        }
        else -> Preferences(viewModel, preferences, modifier, onSpeciesClick)
    }
}

@Composable
private fun Preferences(
    viewModel: SettingsViewModel,
    lues: PreferencesApplication,
    modifier: Modifier,
    onSpeciesClick: (Espece) -> Unit
) {
    var preferences by remember { mutableStateOf(lues) }
    suspend fun enregistrer(nouvelles: PreferencesApplication): Boolean = try {
        viewModel.savePreferences(nouvelles)
        preferences = nouvelles
        true
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        signalerEchecEnregistrement(e)
        false
    }

    Column(
        modifier = modifier.fillMaxWidth().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TitreDePartie("auto.view.settingsview.informations_utilisateur")
        CarteUtilisateur(preferences, ::enregistrer)
        TitreDePartie("auto.view.settingsview.expression_des_besoins_par_espece")
        Text(
            translate("auto.view.settingsview.definissez_pour_chaque_espece_comment_exprimer_l"),
            style = MaterialTheme.typography.body2,
            color = Color.Gray
        )
        LazyColumn(Modifier.height(300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Espece.valuesExcept(), key = { it.name }) { espece ->
                CarteEspece(espece, preferences, ::enregistrer, onClick = { onSpeciesClick(espece) })
            }
        }
        CartePersistance()
    }
}

@Composable
private fun TitreDePartie(cle: String) =
    Text(translate(cle), style = MaterialTheme.typography.h6, color = VetNutriColors.Primary)

@Composable
private fun CarteUtilisateur(
    preferences: PreferencesApplication,
    enregistrer: suspend (PreferencesApplication) -> Boolean
) {
    val scope = rememberCoroutineScope()
    var saisie by remember { mutableStateOf(preferences) }
    var enCours by remember { mutableStateOf(false) }
    // « Informations enregistrées » : seulement après l'enregistrement, et tant que rien ne change
    var enregistree by remember { mutableStateOf<PreferencesApplication?>(null) }

    Card(Modifier.fillMaxWidth(), backgroundColor = Color.White, elevation = 2.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChampUtilisateur("nom_de_l_utilisateur", saisie.nomUtilisateur) {
                saisie = saisie.copy(nomUtilisateur = it)
            }
            ChampUtilisateur("numero_d_ordre", saisie.numeroOrdre) { saisie = saisie.copy(numeroOrdre = it) }
            ChampUtilisateur("adresse_postale", saisie.adressePostale, uneLigne = false) {
                saisie = saisie.copy(adressePostale = it)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChampUtilisateur("code_postal", saisie.codePostal, Modifier.weight(1f)) {
                    saisie = saisie.copy(codePostal = it)
                }
                ChampUtilisateur("ville", saisie.ville, Modifier.weight(2f)) { saisie = saisie.copy(ville = it) }
            }
            ChampUtilisateur("telephone", saisie.telephone) { saisie = saisie.copy(telephone = it) }
            ChampUtilisateur("email", saisie.email) { saisie = saisie.copy(email = it) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                BoutonPrincipal(translate("auto.view.settingsview.enregistrer"), enabled = !enCours) {
                    // Les préférences des espèces ont pu changer depuis le début de la saisie
                    val nouvelles = saisie.copy(preferencesParEspece = preferences.preferencesParEspece)
                    scope.launch {
                        enCours = true
                        if (enregistrer(nouvelles)) enregistree = saisie
                        enCours = false
                    }
                }
                if (enCours) {
                    Spacer(Modifier.width(8.dp))
                    CircularProgressIndicator(Modifier.size(18.dp), color = VetNutriColors.Primary, strokeWidth = 2.dp)
                } else if (enregistree == saisie) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        translate("preferences.informationsEnregistrees"),
                        style = MaterialTheme.typography.body2,
                        color = VetNutriColors.Primary
                    )
                }
            }
        }
    }
}

@Composable
private fun ChampUtilisateur(
    cle: String,
    valeur: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    uneLigne: Boolean = true,
    onValeur: (String) -> Unit
) = ChampTexte(
    value = valeur,
    onValueChange = onValeur,
    label = { Text(translate("auto.view.settingsview.$cle")) },
    singleLine = uneLigne,
    modifier = modifier
)

/** Expression des besoins d'une espèce ; dépliée, la carte permet d'en changer, ce qui l'enregistre aussitôt. */
@Composable
private fun CarteEspece(
    espece: Espece,
    preferences: PreferencesApplication,
    enregistrer: suspend (PreferencesApplication) -> Unit,
    onClick: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var deplie by remember { mutableStateOf(false) }
    var enCours by remember { mutableStateOf(false) }
    val preferencesEspece = preferences.getPreferencesEspece(espece)
    val expression = preferencesEspece.getTypeExpressionBesoinEnum()

    Card(Modifier.fillMaxWidth().clickable(onClick = onClick), backgroundColor = Color.White, elevation = 2.dp) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        espece.translateEnum(),
                        style = MaterialTheme.typography.subtitle1,
                        fontWeight = FontWeight.Bold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            translate("equation.expression", expression.translateEnum()),
                            style = MaterialTheme.typography.body2,
                            color = VetNutriColors.Primary
                        )
                        if (enCours) {
                            Spacer(Modifier.width(8.dp))
                            CircularProgressIndicator(
                                Modifier.size(16.dp),
                                color = VetNutriColors.Primary,
                                strokeWidth = 2.dp
                            )
                        }
                    }
                }
                val action = translate(if (deplie) "commun.reduire" else "commun.developper")
                IconButtonWithTooltip(
                    onClick = { deplie = !deplie },
                    imageVector = if (deplie) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = action,
                    tooltip = action
                )
            }
            if (!deplie) return@Column

            Divider(Modifier.padding(vertical = 12.dp))
            Text(
                translate("auto.view.settingsview.type_d_expression_des_besoins"),
                style = MaterialTheme.typography.subtitle2,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(8.dp))
            TypeExpressionBesoin.entries.forEach { type ->
                val choisir: () -> Unit = {
                    scope.launch {
                        enCours = true
                        val choisies = preferencesEspece.copy(typeExpressionBesoinId = type.id)
                        enregistrer(preferences.updatePreferencesEspece(choisies))
                        enCours = false
                    }
                }
                LigneRadio(type.translateEnum(), expression == type, choisir, Modifier.fillMaxWidth(), !enCours)
            }
        }
    }
}

@Composable
private fun CartePersistance() = Card(
    modifier = Modifier.fillMaxWidth(),
    backgroundColor = VetNutriColors.Primary.copy(alpha = 0.1f),
    elevation = 1.dp
) {
    Column(Modifier.padding(16.dp)) {
        val titre = translate("auto.view.settingsview.persistance_active")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.CheckCircle, contentDescription = titre, tint = VetNutriColors.Primary)
            Spacer(Modifier.width(8.dp))
            Text(
                titre,
                style = MaterialTheme.typography.subtitle2,
                fontWeight = FontWeight.Bold,
                color = VetNutriColors.Primary
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            translate(
                if (LocalModeEnLigne.current) "preferences.enLigne"
                else "auto.view.settingsview.vos_preferences_sont_automatiquement_sauvegardee"
            ),
            style = MaterialTheme.typography.body2,
            color = Color.Gray
        )
    }
}
