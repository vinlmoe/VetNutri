package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.AlertDialog
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Scaffold
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.MultiSelectionCard
import fr.vetbrain.vetnutri_mp.Components.RichTextEditor
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import fr.vetbrain.vetnutri_mp.Export.RichTextContent
import fr.vetbrain.vetnutri_mp.Export.SectionCategory
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.ViewModel.ConseilsViewModel
import kotlin.time.Clock
import kotlinx.coroutines.launch

private val CATEGORIES_DE_CONSEIL = SectionCategory.entries.filter { it.name.startsWith("CONSEIL_") }

/** Champs du formulaire. */
private data class SaisieConseil(
    val titre: String = "",
    val categorie: SectionCategory = SectionCategory.CONSEIL_NUTRITIONNEL,
    val actif: Boolean = true,
    val especes: List<Espece> = emptyList(),
    val contenu: RichTextContent = RichTextContent()
) {
    constructor(lu: HtmlSection) : this(
        lu.title, lu.category, lu.isActive, lu.targetSpecies.mapNotNull { Espece.getFromString(it) }, lu.content
    )

    /** Conseil à enregistrer ; ce que le formulaire ne montre pas (mots-clés, priorité…) vient de [lu]. */
    fun conseil(lu: HtmlSection?): HtmlSection {
        val maintenant = Clock.System.now()
        val base = lu ?: HtmlSection(id = "conseil_${maintenant.toEpochMilliseconds()}", title = "", content = contenu)
        return base.copy(
            title = titre,
            content = contenu,
            category = categorie,
            isActive = actif,
            // Les espèces d'une version plus récente restent
            targetSpecies = especes.map { it.id } + Espece.codesInconnus(base.targetSpecies),
            updatedAt = maintenant
        )
    }
}

/** Création ([conseilId] null) ou modification d'un conseil personnalisé. */
@Composable
fun ConseilEditView(
    viewModel: ConseilsViewModel,
    conseilId: String?,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isLoading by remember { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var erreur by remember { mutableStateOf<String?>(null) }
    var enregistre by remember { mutableStateOf(false) }
    var lu by remember { mutableStateOf<HtmlSection?>(null) }
    var saisie by remember { mutableStateOf(SaisieConseil()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(conseilId) {
        if (conseilId != null) {
            viewModel.conseil(conseilId).onSuccess { conseil ->
                lu = conseil
                if (conseil == null) erreur = translate("conseil.edit.notFoundError")
                else saisie = SaisieConseil(conseil)
            }.onFailure { erreur = translate("conseil.edit.loadError") }
        }
        isLoading = false
    }

    fun enregistrer() = scope.launch {
        isSaving = true
        try {
            if (viewModel.saveAdvice(saisie.conseil(lu)).isSuccess) enregistre = true
            else erreur = translate("commun.erreurEnregistrement")
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            erreur = translate("commun.erreurDetail", e.messageLisible())
        } finally {
            isSaving = false
        }
    }

    val creation = conseilId == null
    Scaffold(
        modifier = modifier,
        topBar = {
            TopBarSimple(
                title = translate(if (creation) "conseil.edit.titleCreate" else "conseil.edit.titleEdit"),
                onNavigateBack = onNavigateBack
            )
        }
    ) { paddingValues ->
        if (isLoading) {
            Box(Modifier.fillMaxSize().padding(paddingValues), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = VetNutriColors.Primary)
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize()
                    .padding(paddingValues)
                    .padding(AppSizes.paddingMedium)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                FormulaireConseil(saisie) { saisie = it(saisie) }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    OutlinedButton(onClick = onNavigateBack, modifier = Modifier.weight(1f)) {
                        Text(translate("general.cancel"))
                    }
                    BoutonPrincipal(
                        onClick = { enregistrer() },
                        // Conseil non lu : l'enregistrer écraserait son contenu par un formulaire vide
                        enabled = !isSaving && saisie.titre.isNotBlank() && (creation || lu != null),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White)
                        } else {
                            Text(translate(if (creation) "general.create" else "general.edit"))
                        }
                    }
                }
            }
        }
    }

    erreur?.let { DialogueResultat(translate("general.error"), it, onFermer = { erreur = null }) }
    if (enregistre) {
        val cle = if (creation) "success_created" else "success_updated"
        DialogueResultat(translate("general.success"), translate("auto.view.conseileditview.$cle")) {
            enregistre = false
            onNavigateBack()
        }
    }
}

/** [onChange] reçoit la modification à appliquer à la saisie du moment. */
@Composable
private fun FormulaireConseil(saisie: SaisieConseil, onChange: ((SaisieConseil) -> SaisieConseil) -> Unit) {
    CarteConseil(translate("conseil.edit.generalInfoTitle")) {
        ChampTexte(
            singleLine = true,
            value = saisie.titre,
            onValueChange = { valeur -> onChange { it.copy(titre = valeur) } },
            label = { Text(translate("conseil.edit.conseilTitleLabel")) },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(16.dp))
        DropdownField(
            selectedValue = saisie.categorie,
            onValueChange = { valeur -> onChange { it.copy(categorie = valeur) } },
            label = translate("conseil.edit.categoryLabel"),
            options = CATEGORIES_DE_CONSEIL,
            valueToString = { it.libelle() },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(16.dp))
        LigneACocher(
            translate("auto.view.conseileditview.actif"), saisie.actif,
            { valeur -> onChange { it.copy(actif = valeur) } }
        )
    }
    MultiSelectionCard(
        titre = translate("conseil.especesCibles"),
        elementsDisponibles = Espece.connues,
        elementsSelectionnes = saisie.especes,
        onSelectionChange = { valeur -> onChange { it.copy(especes = valeur) } },
        getLabel = { it.label },
        getIdentifiant = { it.name },
        couleurArrierePlan = VetNutriColors.Secondary
    )
    CarteConseil(translate("auto.view.conseileditview.contenu_du_conseil")) {
        RichTextEditor(
            content = saisie.contenu,
            onContentChange = { valeur -> onChange { it.copy(contenu = valeur) } },
            modifier = Modifier.fillMaxWidth().heightIn(min = 600.dp)
        )
    }
}

@Composable
private fun CarteConseil(titre: String, contenu: @Composable ColumnScope.() -> Unit) {
    Card(elevation = 4.dp, shape = MaterialTheme.shapes.medium) {
        Column(modifier = Modifier.padding(AppSizes.paddingMedium)) {
            Text(
                text = titre,
                style = MaterialTheme.typography.h6,
                fontWeight = FontWeight.Bold,
                color = VetNutriColors.Primary
            )
            Spacer(modifier = Modifier.height(16.dp))
            contenu()
        }
    }
}

@Composable
private fun DialogueResultat(titre: String, message: String, onFermer: () -> Unit) {
    AlertDialog(
        onDismissRequest = onFermer,
        title = { Text(titre) },
        text = { Text(message) },
        confirmButton = { BoutonTexte(translate("general.ok"), onClick = onFermer) }
    )
}
