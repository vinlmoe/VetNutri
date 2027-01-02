package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import fr.vetbrain.vetnutri_mp.Components.BandeauEspeceInconnue
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampRace
import fr.vetbrain.vetnutri_mp.Components.ChampSexe
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.DialogueDate
import fr.vetbrain.vetnutri_mp.Components.ErreurDeChamp
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.TypeAnimalTroupeau
import fr.vetbrain.vetnutri_mp.Data.avecEspeceDuTroupeau
import fr.vetbrain.vetnutri_mp.Data.manques
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Sex
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Animal
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.traduireRace
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.enTexte
import fr.vetbrain.vetnutri_mp.Utils.lireDate
import kotlinx.datetime.LocalDate

/**
 * Modification de l'identité d'un animal ou d'un troupeau ; rien n'est changé avant [onSave]. Avec [onQuitter], une
 * saisie valable qui quitte l'écran sans avoir été enregistrée ni annulée (autre onglet, fin de l'épreuve) est gardée.
 */
@Composable
fun AnimalEditView(
    animal: AnimalEv,
    onSave: (AnimalEv) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    onQuitter: ((AnimalEv) -> Unit)? = null
) {
    var saisie by remember { mutableStateOf(animal) }
    var texteDate by remember { mutableStateOf(animal.birthdate?.enTexte().orEmpty()) }
    val dateValide = texteDate.isBlank() || lireDate(texteDate) != null
    val types = saisie.typesTroupeau
    // Groupes d'un ancien dossier, dont l'espèce est celle de la fiche
    val sansEspece = remember { animal.typesTroupeau.orEmpty().filter { it.especeEnum() == null }.map { it.id } }
    fun manques(type: TypeAnimalTroupeau) = type.manques(especeExigee = type.id !in sansEspece)
    val valable = saisie.nom.isNotEmpty() && dateValide && types.orEmpty().all { manques(it).isEmpty() }
    fun fiche() = animal.avecIdentite(saisie, lireDate(texteDate)).avecEspeceDuTroupeau()

    // Vrai une fois la saisie enregistrée ou annulée
    var close by remember { mutableStateOf(false) }
    val quitter by rememberUpdatedState {
        val modifiee = saisie != animal || texteDate != animal.birthdate?.enTexte().orEmpty()
        if (!close && valable && modifiee) onQuitter?.invoke(fiche())
    }
    DisposableEffect(Unit) { onDispose { quitter() } }

    Card(
        modifier = modifier.fillMaxSize(),
        elevation = AppSizes.elevationMedium,
        backgroundColor = MaterialTheme.colors.surface
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(AppSizes.paddingLarge).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
        ) {
            Text(
                text = translate(Animal.EDIT_ANIMAL),
                style = MaterialTheme.typography.h5,
                color = VetNutriColors.Primary
            )
            Divider(color = Color.LightGray, thickness = AppSizes.dividerHeight)
            Spacer(Modifier.height(AppSizes.paddingSmall))

            SelecteurIndividuTroupeau(
                estTroupeau = types != null,
                onChange = { troupeau ->
                    saisie = saisie.copy(
                        typesTroupeau = if (troupeau) types ?: typesTroupeauParDefaut(saisie.getEspece()) else null
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
            if (types != null) EditeurTypesTroupeau(
                types = types,
                onChange = { saisie = saisie.copy(typesTroupeau = it.toMutableList()) },
                modifier = Modifier.fillMaxWidth(),
                manques = ::manques
            )
            ChampAIcone(Animal.NAME, saisie.nom, { saisie = saisie.copy(nom = it) }, Icons.Default.Favorite)
            // Dans la langue de l'interface ; le texte enregistré ne change que si elle est modifiée
            val raceAffichee = remember { traduireRace(animal.race, animal.getEspece()) }
            var race by remember { mutableStateOf(raceAffichee) }
            if (types == null) ChampRace(
                value = race,
                onValueChange = {
                    race = it
                    saisie = saisie.copy(race = if (it == raceAffichee) animal.race else it)
                },
                espece = saisie.getEspece(),
                label = translate(Animal.BREED),
                modifier = Modifier.fillMaxWidth()
            )
            ChampAIcone(
                Animal.OWNER, saisie.ownerName, { saisie = saisie.copy(ownerName = it) }, Icons.Default.Person
            )
            if (types == null) {
                ChampDateDeNaissance(texteDate, dateValide) { texteDate = it }
                ChampSexe(
                    sexe = saisie.sexe(),
                    onSexe = { saisie = saisie.copy(sexId = it?.id ?: Sex.ID_NON_PRECISE) },
                    modifier = Modifier.fillMaxWidth()
                )
                // Le code d'origine reste tant qu'une autre espèce n'est pas choisie
                if (saisie.getEspece() == Espece.INCONNUE) BandeauEspeceInconnue(animal.specieId)
                ChampEspece(saisie.getEspece()) { saisie = saisie.copy(specieId = it.label) }
            }
            LigneACocher(
                texte = translate(Animal.DEAD),
                coche = saisie.dead,
                onCoche = { saisie = saisie.copy(dead = it) },
                modifier = Modifier.fillMaxWidth().padding(AppSizes.paddingSmall)
            )
            ChampTexte(
                value = saisie.summary,
                onValueChange = { saisie = saisie.copy(summary = it) },
                label = { Text(translate(Animal.SUMMARY)) },
                modifier = Modifier.fillMaxWidth().height(AppSizes.inputMultilineHeight),
                maxLines = 5
            )
            Spacer(Modifier.height(AppSizes.paddingMedium))
            Divider(color = Color.LightGray, thickness = AppSizes.dividerHeight)

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = AppSizes.paddingMedium),
                horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        close = true
                        onCancel()
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = VetNutriColors.Secondary),
                    border = ButtonDefaults.outlinedBorder.copy(brush = SolidColor(VetNutriColors.Secondary))
                ) { Text(translate(General.CANCEL)) }
                BoutonPrincipal(translate(General.SAVE), enabled = valable) {
                    close = true
                    onSave(fiche())
                }
            }
        }
    }
}

/** Fiche à l'identité de [saisie] ; le reste (poids…) garde ce qu'une synchronisation a pu y changer entre-temps. */
private fun AnimalEv.avecIdentite(saisie: AnimalEv, naissance: LocalDate?): AnimalEv = copy(
    nom = saisie.nom,
    race = saisie.race,
    ownerName = saisie.ownerName,
    summary = saisie.summary,
    sexId = saisie.sexId,
    birthdate = naissance,
    dead = saisie.dead,
    // Le code d'une espèce inconnue de cette version reste tel quel
    specieId = saisie.getEspece().takeIf { it != Espece.INCONNUE }?.label ?: saisie.specieId,
    typesTroupeau = saisie.typesTroupeau
)

/** Champ d'une ligne, son icône en tête ; [cle] nomme le champ et l'icône. */
@Composable
private fun ChampAIcone(
    cle: String,
    valeur: String,
    onValeur: (String) -> Unit,
    icone: ImageVector,
    enErreur: Boolean = false,
    action: @Composable (() -> Unit)? = null
) = ChampTexte(
    value = valeur,
    onValueChange = onValeur,
    label = { Text(translate(cle)) },
    modifier = Modifier.fillMaxWidth(),
    singleLine = true,
    isError = enErreur,
    leadingIcon = { Icon(icone, contentDescription = translate(cle), tint = VetNutriColors.Primary) },
    trailingIcon = action
)

/** Date de naissance, écrite ou choisie dans le calendrier. */
@Composable
private fun ChampDateDeNaissance(texte: String, valide: Boolean, onTexte: (String) -> Unit) {
    var calendrierOuvert by remember { mutableStateOf(false) }
    ChampAIcone(Animal.BIRTH_DATE, texte, onTexte, Icons.Default.DateRange, enErreur = !valide) {
        IconButton(onClick = { calendrierOuvert = true }) {
            Icon(Icons.Default.DateRange, translate(General.DATE_PICKER), tint = VetNutriColors.Primary)
        }
    }
    if (!valide) ErreurDeChamp(translate(Animal.INVALID_DATE_FORMAT))
    if (calendrierOuvert) DialogueDate(initiale = null, onFermer = { calendrierOuvert = false }) {
        onTexte(it.enTexte())
    }
}
