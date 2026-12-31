package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.AlertDialog
import androidx.compose.material.Card
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BoutonListe
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.NewReference
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.RefLevels
import fr.vetbrain.vetnutri_mp.Localization.symbole
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import fr.vetbrain.vetnutri_mp.ViewModel.NewReferenceEvViewModel

/** Niveaux du dialogue, dans l'ordre affiché, et leur étiquette. */
private val NIVEAUX_DE_SAISIE = listOf(
    Reflevel.MIN to "new_reference.level.min",
    Reflevel.MAX to "new_reference.level.max",
    Reflevel.OPTIMIN to "auto.view.newreferenceeveditview.opt_min",
    Reflevel.OPTIMAX to RefLevels.OPTIMAX
)

/** Saisie d'un niveau, à partir de son [seuil] s'il est défini. [valeur] vide : le seuil est retiré. */
private class SaisieSeuil(
    val niveau: Reflevel,
    val cle: String,
    seuil: ReferenceEv.Nut4Ref?,
    nutriment: Nutrient,
    publicationParDefaut: BiblioRef
) {
    var valeur by mutableStateOf(seuil?.quantite?.toString().orEmpty())
    var unite by mutableStateOf(seuil?.unite ?: nutriment.ue)
    var expression by mutableStateOf(seuil?.uniteReq ?: UnitReqEnum.PERKG)
    var publication by mutableStateOf(seuil?.biblio ?: publicationParDefaut)

    val nombre: Double? get() = valeur.enNombre()?.takeIf { it >= 0 }
    val valide: Boolean get() = valeur.isBlank() || nombre != null
}

/** Édite les quatre seuils de [nutrient] : valeur, unité, expression et publication. */
@Composable
internal fun NutrientEditDialog(
    nutrient: Nutrient,
    reference: ReferenceEv,
    publications: List<BiblioRef>,
    viewModel: NewReferenceEvViewModel,
    onDismiss: () -> Unit
) {
    val saisies = remember {
        val parDefaut = publications.firstOrNull() ?: BiblioRef()
        NIVEAUX_DE_SAISIE.map { (niveau, cle) ->
            SaisieSeuil(niveau, cle, reference.obtenirNutrimentRef(nutrient, niveau), nutrient, parDefaut)
        }
    }
    val famille = nutrient.ue.getIDFamily()
    val unites = remember { UnitEnum.entries.filter { it.getIDFamily() == famille } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(translate("reference.editionNutriment", nomTraduitNutriment(nutrient))) },
        text = {
            Column(Modifier.width(800.dp).height(400.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    translate("new_reference.unitesDisponibles", "$famille"),
                    modifier = Modifier.padding(bottom = 4.dp),
                    style = MaterialTheme.typography.caption,
                    color = MaterialTheme.colors.primary
                )
                saisies.forEach { LigneSaisie(it, unites, nutrient.sExprimeParBesoin, publications) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = saisies.all { it.valide },
                onClick = {
                    saisies.forEach { saisie ->
                        val nombre = saisie.nombre
                        if (nombre == null) viewModel.removeNutrientValue(nutrient, saisie.niveau)
                        else viewModel.updateNutrientValue(
                            nutrient, nombre, saisie.niveau, saisie.expression, saisie.publication, saisie.unite
                        )
                    }
                    onDismiss()
                }
            ) { Text(translate(General.SAVE)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(translate(General.CANCEL)) } }
    )
}

/** Ligne d'un niveau. [avecExpression] : faux pour un rapport, qui n'est exprimé ni par kg ni par 1 000 kcal. */
@Composable
private fun LigneSaisie(
    saisie: SaisieSeuil,
    unites: List<UnitEnum>,
    avecExpression: Boolean,
    publications: List<BiblioRef>
) {
    Card(Modifier.fillMaxWidth(), elevation = 1.dp) {
        Row(
            modifier = Modifier.padding(AppSizes.paddingSmall),
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                translate(saisie.cle),
                style = MaterialTheme.typography.body2, fontWeight = FontWeight.Bold,
                modifier = Modifier.width(60.dp)
            )
            ChampTexte(
                value = saisie.valeur,
                onValueChange = { saisie.valeur = it },
                modifier = Modifier.width(80.dp),
                isError = !saisie.valide,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true
            )
            BoutonListe(
                libelle = saisie.unite.symbole,
                options = unites,
                texte = { it.symbole },
                onChoix = { saisie.unite = it },
                modifier = Modifier.width(80.dp),
                compact = true
            )
            if (avecExpression) BoutonListe(
                libelle = saisie.expression.translateEnum(),
                options = UnitReqEnum.entries,
                texte = { it.translateEnum() },
                onChoix = { saisie.expression = it },
                modifier = Modifier.width(80.dp),
                compact = true
            )
            BoutonListe(
                libelle = if (saisie.publication.estVide()) translate(NewReference.BIBLIO_PLACEHOLDER)
                else saisie.publication.auteurEtAnnee(),
                options = publications,
                texte = { it.auteurEtAnnee() },
                onChoix = { saisie.publication = it },
                modifier = Modifier.weight(1f),
                compact = true
            )
        }
    }
}

private fun BiblioRef.auteurEtAnnee(): String = "$firstAuthor ($year)"
