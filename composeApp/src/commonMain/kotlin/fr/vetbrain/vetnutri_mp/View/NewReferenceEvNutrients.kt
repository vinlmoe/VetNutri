package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Data.seuilsConvertibles
import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMin
import fr.vetbrain.vetnutri_mp.Enumer.NutrientOther
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.NewReference
import fr.vetbrain.vetnutri_mp.Localization.symbole
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.ViewModel.NewReferenceEvViewModel

/** Catégories de nutriments, dans l'ordre des onglets. */
private val CATEGORIES: List<Pair<String, List<Nutrient>>> = listOf(
    NewReference.NUTRIENT_CATEGORY_MACRO to NutrientMain.entries,
    NewReference.NUTRIENT_CATEGORY_MINERALS to NutrientMacro.entries,
    NewReference.NUTRIENT_CATEGORY_OLIGO to NutrientMin.entries,
    NewReference.NUTRIENT_CATEGORY_VITAMINS to NutrientVitam.entries,
    NewReference.NUTRIENT_CATEGORY_LIPIDS to NutrientLipid.entries,
    NewReference.NUTRIENT_CATEGORY_AA to AAEnum.entries,
    NewReference.NUTRIENT_CATEGORY_OTHERS to NutrientOther.entries,
    NewReference.NUTRIENT_CATEGORY_ANALYSIS to NutrientAnalysis.entries
)

/** Niveaux d'une carte, du plus bas au plus haut, et leur étiquette courte. */
private val NIVEAUX_DE_CARTE = listOf(
    Reflevel.MIN to "new_reference.level.min",
    Reflevel.OPTIMIN to "new_reference.level.opt_min_compact",
    Reflevel.OPTIMAX to "new_reference.level.opt_max_compact",
    Reflevel.MAX to "new_reference.level.max"
)

/** Un rapport entre nutriments (famille 5) n'est exprimé ni par kg ni par 1 000 kcal. */
internal val Nutrient.sExprimeParBesoin: Boolean get() = ue.getIDFamily() != 5

/** Seuils du référentiel, par catégorie de nutriments ; un nutriment s'édite dans un dialogue. */
@Composable
internal fun ReferenceEvNutrientsTab(
    viewModel: NewReferenceEvViewModel,
    reference: ReferenceEv,
    lectureSeule: Boolean
) {
    val publications by viewModel.availableBiblioRefs.collectAsState()
    // Les seuils changent sur place dans le même référentiel : [revision] l'annonce
    val revision by viewModel.forceUpdate.collectAsState()
    var categorie by remember { mutableStateOf(0) }
    var enEdition by remember { mutableStateOf<Nutrient?>(null) }
    var conversionOuverte by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.loadBiblioRefs() }

    Column(
        modifier = Modifier.fillMaxSize().padding(AppSizes.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
    ) {
        CarteOnglets(CATEGORIES.map { (cle, _) -> translate(cle) }, categorie, { categorie = it })

        // Mêmes seuils dans une autre unité ; rien à convertir dans un référentiel vide
        val convertible = remember(reference, revision) { reference.seuilsConvertibles().isNotEmpty() }
        if (!lectureSeule && convertible)
            OutlinedButton(onClick = { conversionOuverte = true }, modifier = Modifier.align(Alignment.End)) {
                Text(translate("conversion.bouton"))
            }

        // Chaque catégorie s'ouvre au début de sa liste
        key(categorie) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 280.dp),
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
                horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
                contentPadding = PaddingValues(4.dp)
            ) {
                items(CATEGORIES[categorie].second, key = { it.label }) { nutriment ->
                    CarteNutriment(nutriment, reference, revision, onEdit = { enEdition = nutriment })
                }
            }
        }
    }

    if (lectureSeule) return
    if (conversionOuverte) DialogueConversionSeuils(
        reference = reference,
        onConvertir = { if (viewModel.convertirSeuils(it)) conversionOuverte = false },
        onDismiss = { conversionOuverte = false }
    )
    enEdition?.let { NutrientEditDialog(it, reference, publications, viewModel, onDismiss = { enEdition = null }) }
}

/** Seuils définis de [nutriment], relus à chaque [revision] du référentiel. */
@Composable
private fun CarteNutriment(nutriment: Nutrient, reference: ReferenceEv, revision: Long, onEdit: () -> Unit) {
    val seuils = remember(nutriment, reference, revision) {
        NIVEAUX_DE_CARTE.mapNotNull { (niveau, cle) ->
            reference.obtenirNutrimentRef(nutriment, niveau)?.let { cle to it }
        }
    }
    Card(Modifier.fillMaxWidth(), elevation = AppSizes.cardElevationNormal, shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = AppSizes.paddingSmall),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    nomTraduitNutriment(nutriment),
                    style = MaterialTheme.typography.subtitle2,
                    fontWeight = FontWeight.Bold,
                    color = VetNutriColors.Primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(
                        AppIcons.Edit, contentDescription = translate(General.EDIT), tint = VetNutriColors.Primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (seuils.isEmpty()) Text(
                translate("new_reference.not_defined"),
                style = MaterialTheme.typography.caption,
                color = MaterialTheme.colors.onSurface.copy(alpha = 0.5f),
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = AppSizes.paddingSmall)
            )
            seuils.forEach { (cle, seuil) -> LigneSeuil(cle, seuil) }
        }
    }
}

/** Niveau (de clé [cleNiveau]), valeur et unités d'un seuil, puis la publication qui le donne. */
@Composable
private fun LigneSeuil(cleNiveau: String, seuil: ReferenceEv.Nut4Ref) {
    val caption = MaterialTheme.typography.caption
    val couleur = when (seuil.niveauRelatif) {
        Reflevel.MIN -> MaterialTheme.colors.primary
        Reflevel.MAX -> MaterialTheme.colors.secondary
        else -> VetNutriColors.Conforme
    }
    val expression = if (seuil.nutrient.sExprimeParBesoin) " ${seuil.uniteReq.translateEnum()}" else ""
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                translate(cleNiveau), style = caption, fontWeight = FontWeight.Bold, color = couleur,
                modifier = Modifier.width(35.dp)
            )
            Text(
                "${seuil.quantite} ${seuil.unite.symbole}$expression",
                style = caption,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        if (!seuil.biblio.estVide()) Text(
            translate("reference.ref", seuil.biblio.toString()),
            style = caption.copy(fontSize = caption.fontSize * 0.85f),
            color = couleurDiscrete(),
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(top = 1.dp)
        )
    }
}
