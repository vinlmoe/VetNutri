package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BandeauEspeceInconnue
import fr.vetbrain.vetnutri_mp.Components.BandeauxStatutEspeces
import fr.vetbrain.vetnutri_mp.Components.libelleSexe
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.TypeAnimalTroupeau
import fr.vetbrain.vetnutri_mp.Data.especeDuGroupe
import fr.vetbrain.vetnutri_mp.Data.especesTroupeau
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Animal
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.nombreLisible
import fr.vetbrain.vetnutri_mp.Localization.traduireRace
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.aujourdhui
import fr.vetbrain.vetnutri_mp.Utils.enTexte
import kotlinx.datetime.yearsUntil

/** Identité de l'animal, ou du troupeau et de ses groupes ; en [lectureSeule], ni modification ni suppression ; [onDelete] null : pas de suppression. */
@Composable
fun AnimalIdentificationView(
    animal: AnimalEv,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
    lectureSeule: Boolean = false
) {
    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(translate(Animal.IDENTIFICATION_TITLE), style = MaterialTheme.typography.h6)
            if (!lectureSeule) Row {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, translate(General.EDIT), tint = VetNutriColors.Primary)
                }
                if (onDelete != null) IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, translate(General.DELETE), tint = VetNutriColors.Error)
                }
            }
        }
        Divider()

        val types = animal.typesTroupeau
        if (types == null && animal.getEspece() == Espece.INCONNUE) BandeauEspeceInconnue(animal.specieId)
        BandeauxStatutEspeces(if (types != null) animal.especesTroupeau() else listOf(animal.getEspece()))

        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            InfoRow(translate(Animal.NAME), animal.nom)
            // Un troupeau n'a ni race ni sexe : ce sont ceux de chaque groupe d'individus
            if (types != null) GroupesDuTroupeau(animal, types)
            else {
                InfoRow(translate(Animal.BREED), traduireRace(animal.race, animal.getEspece()))
                InfoRow(translate(Animal.SEX), libelleSexe(animal.sexe()))
            }
            animal.birthdate?.let { naissance ->
                InfoRow(translate(Animal.BIRTH_DATE), naissance.enTexte())
                val age = naissance.yearsUntil(aujourdhui())
                InfoRow(translate(Animal.AGE), translate(Animal.AGE_YEARS_VALUE, age.toString()))
            }
            if (animal.ownerName.isNotEmpty()) InfoRow(translate(Animal.OWNER), animal.ownerName)
            InfoRow(
                label = translate(Animal.STATUS),
                value = translate(if (animal.dead) Animal.STATUS_DEAD else Animal.STATUS_ALIVE)
            )
            // Opposition du client à la recherche (compte associé à un espace)
            CaseExclusionRecherche(animal, lectureSeule)
            if (animal.summary.isNotEmpty()) {
                Text(translate(Animal.SUMMARY), style = MaterialTheme.typography.subtitle1)
                Text(animal.summary, style = MaterialTheme.typography.body1)
            }
            animal.weightHistory.maxByOrNull { it.date }?.let { poids ->
                InfoRow(
                    label = translate(Animal.WEIGHT),
                    value = translate(
                        Animal.WEIGHT_VALUE_WITH_DATE, nombreLisible(poids.value), poids.date.enTexte()
                    )
                )
            }
        }
    }
}

/** Effectif du troupeau et une ligne par groupe d'individus. */
@Composable
private fun GroupesDuTroupeau(animal: AnimalEv, types: List<TypeAnimalTroupeau>) {
    InfoRow(
        label = translate("troupeau.colTroupeau"),
        value = texteNbAnimaux(animal.effectifTroupeau)
    )
    types.forEach { type ->
        val details = type.details(animal.especeDuGroupe(type))
        InfoRow("  ${type.nomAffiche()}", "${type.nombre} × ${formaterNombreTroupeau(type.poids.takeIf { it > 0.0 })} kg — $details")
    }
}
