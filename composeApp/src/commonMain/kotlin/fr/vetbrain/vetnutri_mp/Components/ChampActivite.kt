package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Data.libelleActivite
import fr.vetbrain.vetnutri_mp.Enumer.ActivitePhysique
import fr.vetbrain.vetnutri_mp.Localization.translate

/** Choix de l'activité (variable `ACT`) ; [vide] : ce que veut dire l'absence de choix. */
@Composable
fun ChampActivite(
    libelle: String,
    valeur: Double?,
    onChange: (Double?) -> Unit,
    modifier: Modifier = Modifier,
    vide: String = translate("variable.activite.aucune")
) {
    // Rang dans la liste ; SANS_CHOIX d'abord, pour pouvoir revenir en arrière
    DropdownField(
        label = libelle,
        selectedValue = ActivitePhysique.deValeur(valeur)?.ordinal ?: SANS_CHOIX,
        options = listOf(SANS_CHOIX) + ActivitePhysique.entries.map { it.ordinal },
        onValueChange = { rang -> onChange(ActivitePhysique.entries.getOrNull(rang)?.valeur) },
        valueToString = { rang -> ActivitePhysique.entries.getOrNull(rang)?.let(::libelleActivite) ?: vide },
        modifier = modifier,
        height = 48.dp
    )
}

private const val SANS_CHOIX = -1
