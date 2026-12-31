package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.Button
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.ChampActivite
import fr.vetbrain.vetnutri_mp.Components.PuceFiltre
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.AdulteDeReference
import fr.vetbrain.vetnutri_mp.Data.ApercuConversion
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.SaisieConversion
import fr.vetbrain.vetnutri_mp.Data.SeuilConverti
import fr.vetbrain.vetnutri_mp.Data.UNITES_DE_CONVERSION
import fr.vetbrain.vetnutri_mp.Data.apercuConversion
import fr.vetbrain.vetnutri_mp.Data.formaterQuantite
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Data.seuilsConvertibles
import fr.vetbrain.vetnutri_mp.Data.texteEntier
import fr.vetbrain.vetnutri_mp.Data.texteSeuil
import fr.vetbrain.vetnutri_mp.Data.variablesDeConversion
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.nombreLisible
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.symbole
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Utils.parsePositiveDecimal

/**
 * Réécrit les seuils d'un référentiel dans une autre unité, pour un adulte à l'entretien qui mange exactement son
 * besoin d'énergie : l'animal et l'aliment supposés, puis chaque valeur avant et après. Rien ne change avant la
 * validation.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DialogueConversionSeuils(reference: ReferenceEv, onConvertir: (SaisieConversion) -> Unit, onDismiss: () -> Unit) {
    // L'unité la plus fréquente d'abord : les quelques seuils exprimés autrement l'ont souvent été exprès
    val parUnite = remember(reference) {
        reference.seuilsConvertibles().groupingBy { it.uniteReq }.eachCount().entries.sortedByDescending { it.value }
    }
    val adulte = remember(reference) { AdulteDeReference.de(reference.espece) }
    var sources by remember { mutableStateOf(parUnite.take(1).map { it.key }.toSet()) }
    var vers by remember {
        mutableStateOf(if (UnitReqEnum.PERKGDM in sources) UnitReqEnum.PERKCAL else UnitReqEnum.PERKGDM)
    }
    var poids by remember { mutableStateOf(adulte?.let { formaterQuantite(it.poids) }.orEmpty()) }
    var densite by remember { mutableStateOf(adulte?.let { formaterQuantite(it.kcalParKgMs) }.orEmpty()) }
    var variables by remember { mutableStateOf(emptyMap<String, Double>()) }
    val demandees = remember(reference) { reference.variablesDeConversion() }

    val saisie =
        SaisieConversion(vers, sources, parsePositiveDecimal(poids), parsePositiveDecimal(densite), variables)
    val apercu = remember(reference, saisie) { reference.apercuConversion(saisie) }

    DialogueAdaptatif(
            titre = translate("conversion.titre"),
            onDismiss = onDismiss,
            boutons = {
                TextButton(onClick = onDismiss) { Text(translate("general.cancel")) }
                Button(
                    onClick = { onConvertir(saisie) },
                    enabled = apercu.probleme == null && apercu.lignes.isNotEmpty()
                ) { Text(translate("conversion.convertir")) }
            }
    ) {
        Text(translate("conversion.aide"), style = MaterialTheme.typography.body2)

        Titre(translate("conversion.sources"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            parUnite.forEach { (unite, nombre) ->
                PuceFiltre(
                    "${unite.translateEnum()} ($nombre)", unite in sources,
                    { sources = if (unite in sources) sources - unite else sources + unite }
                )
            }
        }
        Titre(translate("conversion.vers"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            UNITES_DE_CONVERSION.forEach { unite -> PuceFiltre(unite.translateEnum(), unite == vers, { vers = unite }) }
        }

        Titre(translate("conversion.adulte"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            val champ = Modifier.widthIn(min = 160.dp).weight(1f)
            ChampNombre(translate("conversion.poids"), poids, { poids = it }, champ)
            ChampNombre(translate("conversion.densite"), densite, { densite = it }, champ)
        }
        demandees.forEach { v ->
            val changer = { valeur: Double? ->
                variables = if (valeur == null) variables - v.label else variables + (v.label to valeur)
            }
            if (v == VariableKind.Activity)
                ChampActivite(nomVariable(v), variables[v.label], changer, Modifier.fillMaxWidth())
            else ChampVariable(nomVariable(v), variables[v.label], changer)
        }
        TexteIngere(saisie, apercu)

        if (apercu.probleme != null)
            Text(apercu.probleme, color = MaterialTheme.colors.error, style = MaterialTheme.typography.body2)
        else if (apercu.lignes.isEmpty()) Text(translate("conversion.rien"), style = MaterialTheme.typography.body2)
        else {
            if (apercu.dependDuPoids) Text(
                    translate("conversion.dependDuPoids", nombreLisible(saisie.poids ?: 0.0)),
                    color = MaterialTheme.colors.error, style = MaterialTheme.typography.body2
            )
            apercu.lignes.groupBy { it.avant.uniteReq }.forEach { (unite, lignes) ->
                Titre("${unite.translateEnum()} → ${vers.translateEnum()}")
                lignes.forEach { LigneConvertie(it) }
            }
        }
    }
}

/** Ce que mange cet adulte, pour juger d'un coup d'œil si les hypothèses sont plausibles. */
@Composable
private fun TexteIngere(saisie: SaisieConversion, apercu: ApercuConversion) {
    val besoin = apercu.besoin ?: return
    val sec = apercu.matiereSecheKg
    val poids = saisie.poids
    Text(
            if (sec == null || poids == null) translate("conversion.besoin", texteEntier(besoin))
            else translate(
                "conversion.ingere", texteEntier(besoin), texteEntier(sec * 1000),
                pourcent(nombreLisible(sec / poids * 100))
            ),
            style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium
    )
}

@Composable
private fun Titre(texte: String) =
    Text(texte, style = MaterialTheme.typography.subtitle2, modifier = Modifier.padding(top = 4.dp))

/** Nutriment et niveau, puis sa valeur avant et après. */
@Composable
private fun LigneConvertie(ligne: SeuilConverti) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(nomTraduitNutriment(ligne.nutriment), style = MaterialTheme.typography.body2)
            Text(
                ligne.niveau.translateEnum(),
                style = MaterialTheme.typography.caption, color = couleurDiscrete()
            )
        }
        Text(
                "${texteSeuil(ligne.avant.quantite)} → ${texteSeuil(ligne.valeur)} ${ligne.avant.unite.symbole}",
                style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium, textAlign = TextAlign.End
        )
    }
}
