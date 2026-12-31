package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.Recette
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import fr.vetbrain.vetnutri_mp.Export.SectionCategory
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum

// Choix des éléments à exporter (Paramètres > Import/Export, sélection avancée) : une fenêtre par nature d'élément.

/** Catégories des conseils personnalisés ; les autres sections appartiennent aux comptes rendus. */
private val CATEGORIES_DE_CONSEILS = SectionCategory.entries.filter { it.name.startsWith("CONSEIL") }

@Composable
internal fun SelectionAnimauxExport(selection: SelectionChargee<AnimalEv>) {
    var espece by remember { mutableStateOf<Espece?>(null) }
    FenetreSelectionExport(
        selection = selection,
        titre = translate("auto.view.settingsview.selection_des_animaux"),
        attente = translate("auto.view.settingsview.chargement_des_animaux"),
        vide = translate("auto.view.settingsview.aucun_animal_disponible"),
        element = { SelectionItem(it.uuid, it.nom.ouSansNom(), it.ownerName) },
        accepte = { espece == null || it.getEspece() == espece }
    ) { FiltreEspece(espece) { espece = it } }
}

@Composable
internal fun SelectionEquationsExport(selection: SelectionChargee<Equation>) {
    var espece by remember { mutableStateOf<Espece?>(null) }
    var nature by remember { mutableStateOf<EquationKind?>(null) }
    FenetreSelectionExport(
        selection = selection,
        titre = translate("auto.view.settingsview.selection_des_equations"),
        attente = translate("auto.view.settingsview.chargement_des_equations"),
        vide = translate("auto.view.settingsview.aucune_equation_disponible"),
        element = {
            val detail = "${it.kind.libelle()} - ${(it.specie ?: Espece.CH).translateEnum()}"
            SelectionItem(it.uuid, it.name.ifBlank { it.description }.ouSansNom(), detail)
        },
        accepte = { (espece == null || it.specie == espece) && (nature == null || it.kind == nature) }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FiltreEspece(espece) { espece = it }
            FiltreExport(
                libelle = translate("auto.view.settingsview.type_d_equation"),
                tous = translate("commun.tous"),
                valeurs = EquationKind.entries,
                choisie = nature,
                texte = { it.libelle() },
                onChoix = { nature = it }
            )
        }
    }
}

@Composable
internal fun SelectionReferencesExport(selection: SelectionChargee<ReferenceEv>) {
    var espece by remember { mutableStateOf<Espece?>(null) }
    FenetreSelectionExport(
        selection = selection,
        titre = translate("auto.view.settingsview.selection_des_references"),
        attente = translate("auto.view.settingsview.chargement_des_references"),
        vide = translate("auto.view.settingsview.aucune_reference_disponible"),
        element = { SelectionItem(it.uuid, it.nom.ouSansNom(), it.espece.translateEnum()) },
        accepte = { espece == null || it.espece == espece }
    ) { FiltreEspece(espece) { espece = it } }
}

@Composable
internal fun SelectionConseilsExport(selection: SelectionChargee<HtmlSection>) {
    var categorie by remember { mutableStateOf<SectionCategory?>(null) }
    FenetreSelectionExport(
        selection = selection,
        titre = translate("auto.view.settingsview.selection_des_conseils"),
        attente = translate("auto.view.settingsview.chargement_des_conseils"),
        vide = translate("auto.view.settingsview.aucun_conseil_disponible"),
        element = {
            SelectionItem(it.id, it.title.ouSansNom(), it.tags.joinToString(", ").ifEmpty { it.category.libelle() })
        },
        accepte = { categorie == null || it.category == categorie }
    ) {
        FiltreExport(
            libelle = translate("auto.view.settingsview.categorie"),
            tous = translate("commun.toutes"),
            valeurs = CATEGORIES_DE_CONSEILS,
            choisie = categorie,
            texte = { it.libelle() },
            onChoix = { categorie = it }
        )
    }
}

@Composable
internal fun SelectionRecettesExport(selection: SelectionChargee<Recette>) = FenetreSelectionExport(
    selection = selection,
    titre = translate("auto.view.settingsview.selection_des_recettes"),
    attente = translate("auto.view.settingsview.chargement_des_recettes"),
    vide = translate("auto.view.settingsview.aucune_recette_disponible"),
    element = { SelectionItem(it.uuid, it.name.orEmpty().ouSansNom(), it.description) }
)

private fun String.ouSansNom(): String = ifBlank { translate("commun.sansNom") }

private fun EquationKind.libelle(): String = toEquationType().translateEnum()

@Composable
private fun <T> FenetreSelectionExport(
    selection: SelectionChargee<T>,
    titre: String,
    attente: String,
    vide: String,
    element: (T) -> SelectionItem,
    accepte: (T) -> Boolean = { true },
    filtres: @Composable () -> Unit = {}
) = FenetreSelection(selection, attente, vide) { elements ->
    PanneauSelection(
        titre = titre,
        elements = elements,
        element = element,
        dejaChoisis = selection.choisis,
        accepte = accepte,
        onValider = {
            selection.choisis = it
            selection.fermer()
        },
        onAnnuler = selection::fermer,
        filtres = filtres
    )
}

@Composable
private fun FiltreEspece(choisie: Espece?, onChoix: (Espece?) -> Unit) = FiltreExport(
    libelle = translate("auto.view.settingsview.espece"),
    tous = translate("commun.toutes"),
    valeurs = Espece.connues,
    choisie = choisie,
    texte = { it.translateEnum() },
    onChoix = onChoix
)

/** Liste déroulante d'un critère ; la première option, [tous], ne filtre rien. */
@Composable
private fun <V : Any> FiltreExport(
    libelle: String,
    tous: String,
    valeurs: List<V>,
    choisie: V?,
    texte: (V) -> String,
    onChoix: (V?) -> Unit
) = DropdownField(
    label = libelle,
    selectedValue = choisie?.let(valeurs::indexOf) ?: -1,
    options = (-1..valeurs.lastIndex).toList(),
    onValueChange = { onChoix(valeurs.getOrNull(it)) },
    valueToString = { rang -> valeurs.getOrNull(rang)?.let(texte) ?: tous },
    modifier = Modifier.fillMaxWidth()
)
