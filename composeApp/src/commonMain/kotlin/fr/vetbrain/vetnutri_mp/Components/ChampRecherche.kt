package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppIcons

/** Champ de recherche d'une liste, avec une loupe et, dès qu'il est rempli, une croix qui l'efface. */
@Composable
fun ChampRecherche(
    recherche: String,
    onRecherche: (String) -> Unit,
    libelle: String,
    modifier: Modifier = Modifier.fillMaxWidth()
) = ChampTexte(
    value = recherche,
    onValueChange = onRecherche,
    modifier = modifier,
    singleLine = true,
    label = { Text(libelle) },
    leadingIcon = { Icon(AppIcons.Search, contentDescription = translate("general.search")) },
    trailingIcon = {
        if (recherche.isNotEmpty()) IconButton(onClick = { onRecherche("") }) {
            Icon(AppIcons.Close, contentDescription = translate("commun.effacer"))
        }
    }
)
