package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.AlertDialog
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.SupplementalvariableP
import fr.vetbrain.vetnutri_mp.Data.ajouterOuCumulerAliment
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Animal
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Evolutive
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Ration as RationKeys
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.VariablesEnergie
import fr.vetbrain.vetnutri_mp.Utils.orUserError
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.View.AnalNut.MultiNutrientAdjustmentView
import fr.vetbrain.vetnutri_mp.View.AnalNut.NutrientDetailDialog
import fr.vetbrain.vetnutri_mp.View.Components.RecipeDialog
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Fenêtre ouverte par-dessus l'onglet ; [scope] : celui de l'onglet, pour ce qui se termine après sa fermeture. */
@Composable
internal fun FenetreOuverte(
    fenetre: FenetreRations,
    etat: EtatRations,
    navigation: NavigationRations,
    viewModel: AnimalDetailViewModel,
    scope: CoroutineScope,
    showSnackbar: (String) -> Unit
) {
    val fermer = navigation::fermer
    when (fenetre) {
        FenetreRations.ValeursMetaboliques -> MetabolicValuesDialog(etat.analysee, etat.besoins, etat.bilan, fermer)

        FenetreRations.Coefficients -> CoefficientsDialog(etat.analysee, viewModel, fermer)

        FenetreRations.CopieDeRation -> CopyRationDialog(
            consultations = etat.animal?.consultations.orEmpty()
                .filter { it.uuid != etat.consultation?.uuid && it.idAnim == etat.animal?.uuid },
            onDismiss = fermer,
            onCopy = { consultation, ration ->
                val copiee = viewModel.copyRationFromConsultation(consultation.uuid, ration.uuid)
                if (copiee) fermer()
                showSnackbar(translate(if (copiee) "copieRation.reprise" else "copieRation.impossible"))
            }
        )

        FenetreRations.Recettes -> RecipeDialog(
            library = viewModel.recipeLibrary,
            onApply = {
                viewModel.applyRecipeToRation(it)
                fermer()
            },
            onClose = fermer
        )

        is FenetreRations.NouvelleRecette -> etat.ration?.let { ration ->
            NouvelleRecette(fenetre.nom, ration, fermer) { nom ->
                scope.launch {
                    showSnackbar(enregistrerRecette(ration, nom, viewModel))
                    if (navigation.fenetre == fenetre) fermer()
                }
            }
        }

        FenetreRations.Ajustement -> etat.ration?.let { ration ->
            MultiNutrientAdjustmentView(
                ration = ration,
                besoins = etat.besoins,
                equations = viewModel.equations,
                onConfirm = { resultat ->
                    // Un message de la fiche propose d'annuler
                    if (resultat.success) resultat.adjustedAliments?.let { viewModel.updateRationAliments(ration, it) }
                    else showSnackbar("${translate(General.ERROR)}${deuxPoints()} ${resultat.message}")
                    fermer()
                },
                onDismiss = fermer
            )
        }

        is FenetreRations.Edition -> RationEditDialog(
            ration = fenetre.ration,
            onDismiss = fermer,
            onSave = { ration ->
                if (fenetre.ration != null) {
                    viewModel.updateRation(ration)
                    showSnackbar(translate(RationKeys.UPDATED, ration.name))
                } else etat.consultation?.let { consultation ->
                    val creee = ration.copy(idConsult = consultation.uuid)
                    viewModel.updateConsultation(
                        consultation.copy(rations = (consultation.rations + creee).toMutableList())
                    )
                    viewModel.selectRation(creee)
                    showSnackbar(translate(RationKeys.CREATED, creee.name))
                }
                fermer()
            }
        )

        is FenetreRations.Suppression -> ConfirmerSuppression(fenetre.ration, fermer) {
            viewModel.removeRationFromConsultation(fenetre.ration)
            showSnackbar(translate(RationKeys.DELETED, fenetre.ration.name))
            fermer()
        }

        is FenetreRations.NouvelleEtape -> EditionEtape(
            translate(Evolutive.NEW_STEP_TITLE_FORMAT, fenetre.parent.name), null, etat, fermer
        ) { poids, variables, libelle -> viewModel.ajouterEtape(fenetre.parent, poids, variables, libelle) }

        is FenetreRations.EditionEtape -> EditionEtape(
            translate(Evolutive.EDIT_STEP_TITLE), fenetre.etape, etat, fermer
        ) { poids, variables, libelle ->
            viewModel.mettreAJourEtape(fenetre.etape, poids, variables, libelle = libelle)
        }

        is FenetreRations.Synthese ->
            etat.consultation?.let { Synthese(it, fenetre.parent, viewModel, showSnackbar, fermer) }

        is FenetreRations.DetailNutriment -> NutrientDetailDialog(
            valeur = fenetre.valeur,
            ration = fenetre.ration,
            besoins = etat.besoins,
            equations = viewModel.equations,
            onDismiss = fermer
        )

        // Prend la place de l'onglet : voir RationsView
        is FenetreRations.AjoutAliment -> Unit
    }
}

/** Poids, variables et nom d'une étape de plan évolutif ; [etape] null : à créer. */
@Composable
private fun EditionEtape(
    titre: String,
    etape: Ration?,
    etat: EtatRations,
    onFermer: () -> Unit,
    onEnregistrer: (poids: Double?, variables: List<SupplementalvariableP>, libelle: String?) -> Unit
) {
    val reference = etat.besoins.reference
    val maladies = etat.besoins.maladies
    EtapeEditDialog(
        titre = titre,
        consultation = etat.consultation ?: return,
        etape = etape,
        variablesRequises = remember(reference, maladies) {
            VariablesEnergie.variablesEnergieRequises(reference, maladies)
        },
        onDismiss = onFermer,
        onSave = { poids, variables, libelle ->
            onFermer()
            onEnregistrer(poids, variables, libelle)
        }
    )
}

/** Ingrédients du plan de [ration], étape par étape. */
@Composable
private fun Synthese(
    consultation: ConsultationEv,
    ration: Ration,
    viewModel: AnimalDetailViewModel,
    showSnackbar: (String) -> Unit,
    onFermer: () -> Unit
) {
    val bilans by viewModel.bilansEtapes.collectAsState()
    // La ration a pu être modifiée depuis l'ouverture
    val parent = consultation.rations.firstOrNull { it.uuid == ration.uuid } ?: ration
    SynthesePlanDialog(
        consultation = consultation,
        parent = parent,
        bilans = bilans,
        onQuantite = viewModel::mettreAJourQuantiteEtape,
        onPropager = {
            showSnackbar(translate(Evolutive.PROPAGATE_DONE, viewModel.propagerAlimentsEtape(parent).toString()))
        },
        onDismiss = onFermer
    )
}

@Composable
private fun ConfirmerSuppression(ration: Ration, onFermer: () -> Unit, onSupprimer: () -> Unit) {
    AlertDialog(
        onDismissRequest = onFermer,
        title = {
            Text(
                translate("commun.confirmerSuppression"),
                style = MaterialTheme.typography.h6,
                color = VetNutriColors.Error
            )
        },
        text = {
            Text(translate(RationKeys.DELETE_CONFIRM_MESSAGE, ration.name), style = MaterialTheme.typography.body1)
        },
        confirmButton = { BoutonPrincipal(translate(General.DELETE), destructif = true, onClick = onSupprimer) },
        dismissButton = { TextButton(onClick = onFermer) { Text(translate(General.CANCEL)) } }
    )
}

/** Enregistre [ration] comme recette ; rend ce qu'il faut en dire. */
private suspend fun enregistrerRecette(ration: Ration, nom: String, viewModel: AnimalDetailViewModel): String = try {
    viewModel.saveRationAsRecipe(ration, nom)
    "${translate(RationKeys.RECIPE_CREATED)} $nom"
} catch (e: Exception) {
    e.rethrowIfCancellation()
    val raison = e.message ?: translate(RationKeys.RECIPE_CREATE_ERROR_FALLBACK)
    "${translate(General.ERROR)}${deuxPoints()} $raison"
}

/** Nom de la recette à tirer de [ration], d'abord [nomPropose]. */
@Composable
private fun NouvelleRecette(nomPropose: String, ration: Ration, onFermer: () -> Unit, onCreer: (String) -> Unit) {
    var nom by remember { mutableStateOf(nomPropose) }
    AlertDialog(
        onDismissRequest = onFermer,
        title = { Text(translate(RationKeys.CREATE_RECIPE)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChampTexte(
                    singleLine = true,
                    value = nom,
                    onValueChange = { nom = it },
                    label = { Text(translate(RationKeys.RECIPE_NAME)) },
                    modifier = Modifier.fillMaxWidth()
                )
                val espece = ration.espece?.let { Espece.getFromString(it)?.translateEnum() ?: it }
                if (!espece.isNullOrEmpty()) Text(
                    "${translate(Animal.SPECIES)}${deuxPoints()} $espece", style = MaterialTheme.typography.body2
                )
            }
        },
        confirmButton = {
            BoutonPrincipal(translate(General.CREATE), enabled = nom.isNotBlank()) { onCreer(nom) }
        },
        dismissButton = { OutlinedButton(onClick = onFermer) { Text(translate(General.CANCEL)) } }
    )
}

/**
 * Écran d'ajout d'aliments à [ration], ouvert jusqu'à ce qu'on en sorte : plusieurs aliments peuvent se suivre.
 * [scope] : celui de l'onglet, pour qu'un ajout en cours à la sortie soit signalé et non oublié.
 */
@Composable
internal fun AjoutAlimentALaRation(
    ration: Ration,
    etat: EtatRations,
    navigation: NavigationRations,
    viewModel: AnimalDetailViewModel,
    scope: CoroutineScope,
    showSnackbar: (String) -> Unit,
    modifier: Modifier
) {
    /** Ajoute la version complète de l'aliment à la ration, telle qu'elle est une fois l'aliment lu. */
    suspend fun ajouter(aliment: AlimentEv, quantite: Double) {
        val complet = viewModel.getAlimentComplet(aliment.uuid)
            ?: return showSnackbar(translate(RationKeys.FOOD_NOT_FOUND_ERROR))
        val consultation = viewModel.selectedConsultation.value
            .orUserError(translate("erreur.raison.aucuneConsultation")) ?: return
        val courante = (navigation.fenetre as? FenetreRations.AjoutAliment)?.ration
            .orUserError(translate("erreur.raison.rationIndisponible")) ?: return
        val index = consultation.rations.indexOfFirst { it.uuid == courante.uuid }
        if (index < 0) return UserErrors.report(translate("erreur.rationHorsConsultation", courante.name))
        val ajout = AlimentRation(
            refAlimUnif = complet.uuid, quantite = quantite, aliment = complet, refRation = courante.uuid
        )
        val modifiee = courante.copy(
            alimentMutableList = ajouterOuCumulerAliment(courante.alimentMutableList, ajout).toMutableList()
        )
        val rations = consultation.rations.toMutableList().also { it[index] = modifiee }
        viewModel.updateConsultation(consultation.copy(rations = rations))
        viewModel.selectRation(modifiee)
        // L'ajout suivant part de cette ration
        navigation.fenetre = FenetreRations.AjoutAliment(modifiee)
    }

    AddAlimentView(
        viewModel = viewModel,
        ration = ration,
        onNavigateBack = navigation::fermer,
        onAddAliment = { aliment, quantite -> scope.launch { ajouter(aliment, quantite) } },
        besoinEnergetiqueTotal = etat.bilan.besoinTotal,
        modifier = modifier
    )
}
