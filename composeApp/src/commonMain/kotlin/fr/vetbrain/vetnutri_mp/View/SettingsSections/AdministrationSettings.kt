package fr.vetbrain.vetnutri_mp.View.SettingsSections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.ButtonColors
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Snackbar
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.CarteMessage
import fr.vetbrain.vetnutri_mp.LocalModeEnLigne
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.View.SettingsComponents.DatabaseClearConfirmationDialog
import fr.vetbrain.vetnutri_mp.View.SettingsComponents.FullScreenProgressIndicator
import fr.vetbrain.vetnutri_mp.View.SettingsComponents.SettingsSection
import fr.vetbrain.vetnutri_mp.View.SettingsComponents.WarningSection
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import kotlinx.coroutines.launch

/**
 * Suppression en masse proposée : bouton, nom de ce qui disparaît dans la confirmation, et
 * [executer], qui rend le message de réussite. [duCatalogue] : interdite quand la base partagée vient
 * du serveur.
 */
private class SuppressionEnMasse(
        val cleBouton: String,
        val cleEntite: String,
        val duCatalogue: Boolean = true,
        val avertissement: () -> String? = { null },
        val executer: suspend () -> String
)

/** Résultat de l'import automatique ; la couleur dépend de [reussi]. */
private class ResultatImport(val texte: String, val reussi: Boolean)

/**
 * Paramètres > Administration : mise à jour de la base partagée, sauvegardes et suppressions en
 * masse.
 */
@Composable
fun AdministrationSettings(
        viewModel: SettingsViewModel,
        onAnimalListRefresh: () -> Unit,
        onBackupClick: () -> Unit = {},
        onBulkBiblioClick: () -> Unit = {},
        modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var suppressionDemandee by remember { mutableStateOf<SuppressionEnMasse?>(null) }
    var suppressionEnCours by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var resultatImport by remember { mutableStateOf<ResultatImport?>(null) }

    // Appareil associé à un espace : la base partagée vient du serveur (mise à jour et
    // suppressions en masse désactivées, suppression des animaux propagée à l'espace)
    val catalogueDuServeur by produceState(false, viewModel) { value = viewModel.catalogueGereParLeServeur() }

    Column(
            modifier = modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (catalogueDuServeur) {
            WarningSection(title = translate("settings.tabSync"), message = translate("admin.catalogueServeur"))
        }
        resultatImport?.let { r ->
            CarteMessage(r.texte.takeIf { r.reussi }, r.texte.takeIf { !r.reussi }) { resultatImport = null }
        }
        SettingsSection(title = translate("admin.donneesPartagees"), icon = Icons.Default.AdminPanelSettings) {
            BoutonImportAutomatique(viewModel, !catalogueDuServeur, { resultatImport = it }, onAnimalListRefresh)
            BoutonIcone(Icons.Default.LibraryAdd, translate("admin.bibliographieEnMasse"), onClick = onBulkBiblioClick)
        }
        SettingsSection(title = translate("admin.sauvegardes"), icon = Icons.Default.Backup) {
            BoutonSauvegardes(onBackupClick)
        }
        SettingsSection(
                title = translate(LocalizationKeys.Administration.IRREVERSIBLE_TITLE),
                subtitle = translate(LocalizationKeys.Administration.IRREVERSIBLE_MSG),
                icon = Icons.Default.Warning,
                couleur = VetNutriColors.Error
        ) {
            suppressions(viewModel, onAnimalListRefresh).forEach { suppression ->
                BoutonIcone(
                        Icons.Default.Delete, translate(suppression.cleBouton),
                        actif = !suppression.duCatalogue || !catalogueDuServeur,
                        couleurs = ButtonDefaults.outlinedButtonColors(contentColor = VetNutriColors.Error)
                ) { suppressionDemandee = suppression }
            }
        }
    }
    suppressionDemandee?.let { suppression ->
        DatabaseClearConfirmationDialog(
                entityName = translate(suppression.cleEntite),
                avertissement = suppression.avertissement(),
                onConfirm = {
                    suppressionDemandee = null
                    suppressionEnCours = true
                    scope.launch {
                        message = try {
                            suppression.executer()
                        } catch (e: Exception) {
                            e.rethrowIfCancellation()
                            translate(LocalizationKeys.Administration.DELETE_ERROR, e.messageLisible())
                        } finally {
                            suppressionEnCours = false
                        }
                    }
                },
                onDismiss = { suppressionDemandee = null }
        )
    }

    FullScreenProgressIndicator(isVisible = suppressionEnCours)

    if (message.isNotEmpty()) {
        Snackbar(
                modifier = Modifier.padding(16.dp),
                action = { TextButton(onClick = { message = "" }) { Text(translate(LocalizationKeys.General.OK)) } }
        ) { Text(message) }
    }
}

/** Les cinq suppressions en masse, dans l'ordre des boutons. */
private fun suppressions(
        viewModel: SettingsViewModel, onAnimalListRefresh: () -> Unit
): List<SuppressionEnMasse> = with(LocalizationKeys.Administration) {
    listOf(
            SuppressionEnMasse(CLEAR_FOODS, ENTITY_FOODS, avertissement = { translate("admin.alimentsUtilises") }) {
                val (supprimes, gardes) = viewModel.clearAllFoods()
                translate(DELETE_FOODS_SUCCESS, "$supprimes", "$gardes")
            },
            SuppressionEnMasse(
                    CLEAR_ANIMALS, ENTITY_ANIMALS, duCatalogue = false,
                    avertissement = { viewModel.espaceAssocie?.let { translate("admin.animauxEspace", it) } }
            ) {
                val nombre = viewModel.clearAllAnimals()
                onAnimalListRefresh()
                translate(DELETE_ANIMALS_SUCCESS, nombre.toString())
            },
            // Les références emportent les équations et la bibliographie
            SuppressionEnMasse(CLEAR_REFS, ENTITY_REFERENCES_ALL) {
                val references = viewModel.clearAllReferences()
                val equations = viewModel.clearAllEquations()
                val bibliographie = viewModel.clearAllBiblioRefs()
                translate(
                        DELETE_REFERENCES_SUCCESS, references.toString(), equations.toString(), bibliographie.toString()
                )
            },
            SuppressionEnMasse(CLEAR_EQUATIONS, ENTITY_EQUATIONS) {
                translate(DELETE_EQUATIONS_SUCCESS, viewModel.clearAllEquations().toString())
            },
            SuppressionEnMasse(CLEAR_BIBLIO, ENTITY_BIBLIO) {
                translate(DELETE_BIBLIO_SUCCESS, viewModel.clearAllBiblioRefs().toString())
            }
    )
}

/** Mise à jour de la base partagée depuis les fichiers livrés ; [onResultat] reçoit null au départ. */
@Composable
private fun BoutonImportAutomatique(
        viewModel: SettingsViewModel, actif: Boolean, onResultat: (ResultatImport?) -> Unit, onImporte: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var enCours by remember { mutableStateOf(false) }

    BoutonIcone(
            Icons.Default.Refresh,
            translate(
                    if (enCours) LocalizationKeys.Administration.AUTO_IMPORT_RUNNING
                    else LocalizationKeys.Administration.AUTO_IMPORT_ACTION
            ),
            actif = actif && !enCours, attente = enCours
    ) {
        enCours = true
        onResultat(null)
        scope.launch {
            val resultat = try {
                when (val import = viewModel.relaunchAutomaticImport(forceImport = true)) {
                    is SettingsViewModel.ImportResult.Success -> {
                        onImporte()
                        ResultatImport(
                                translate(LocalizationKeys.Administration.AUTO_IMPORT_SUCCESS, import.count.toString()),
                                reussi = true
                        )
                    }
                    is SettingsViewModel.ImportResult.Error -> ResultatImport(
                            translate(LocalizationKeys.Administration.AUTO_IMPORT_ERROR, import.message), reussi = false
                    )
                }
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                ResultatImport(
                        translate(LocalizationKeys.Administration.UNEXPECTED_ERROR, e.messageLisible()), reussi = false
                )
            } finally {
                enCours = false
            }
            onResultat(resultat)
        }
    }
}

/** Accès aux sauvegardes de la base. */
@Composable
private fun BoutonSauvegardes(onBackupClick: () -> Unit) {
    // Fichiers du poste : sans objet dans la version web, dont les données sont sur le serveur
    if (LocalModeEnLigne.current) {
        Text(translate("web.admin.sansFichiers"), style = MaterialTheme.typography.body2)
    } else {
        BoutonIcone(
                Icons.Default.Backup, translate(LocalizationKeys.Administration.MANAGE_BACKUPS), onClick = onBackupClick
        )
    }
}

/** Bouton à contour sur toute la largeur, icône puis texte ; [attente] : roue à la place de l'icône. */
@Composable
private fun BoutonIcone(
        icone: ImageVector,
        texte: String,
        actif: Boolean = true,
        attente: Boolean = false,
        couleurs: ButtonColors = ButtonDefaults.outlinedButtonColors(contentColor = VetNutriColors.PrimaryVariant),
        onClick: () -> Unit
) = OutlinedButton(
        onClick, Modifier.fillMaxWidth().padding(vertical = 4.dp).heightIn(min = 48.dp), enabled = actif, colors = couleurs
) {
    if (attente) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
    else Icon(icone, contentDescription = null, modifier = Modifier.size(20.dp))
    Spacer(Modifier.width(12.dp))
    Text(texte, Modifier.weight(1f))
}
