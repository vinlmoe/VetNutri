package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import fr.vetbrain.vetnutri_mp.Enumer.Sex
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Animal
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum

/** « Non précisé » pour null : ne pas confondre avec un sexe saisi. */
fun libelleSexe(sexe: Sex?): String = sexe?.translateEnum() ?: translate("animal.sexNotSpecified")

/** Sexe d'un animal ; null, « non précisé », reste un choix possible. */
@Composable
fun ChampSexe(sexe: Sex?, onSexe: (Sex?) -> Unit, modifier: Modifier = Modifier) = ChampChoix(
    valeur = sexe,
    options = listOf(null) + Sex.entries,
    texte = ::libelleSexe,
    libelle = translate(Animal.SEX),
    onChoix = onSexe,
    modifier = modifier
)
