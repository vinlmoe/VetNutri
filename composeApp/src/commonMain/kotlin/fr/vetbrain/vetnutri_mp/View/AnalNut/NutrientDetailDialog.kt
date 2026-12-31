package fr.vetbrain.vetnutri_mp.View.AnalNut

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.TexteOuvrantReference
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.ValeurNutritionnelle
import fr.vetbrain.vetnutri_mp.Data.equationDuSeuil
import fr.vetbrain.vetnutri_mp.Data.estNutrimentAnalysisRatio
import fr.vetbrain.vetnutri_mp.Data.franchi
import fr.vetbrain.vetnutri_mp.Data.hasDefaultEnergyReferenceLevels
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Data.partDuBesoinEnergetique
import fr.vetbrain.vetnutri_mp.Data.teneurPour100g
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnalNut
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.symbole
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.TextUtils
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull

private const val TAG = "NutrientDetailDialog"

/** Longueur affichée d'une référence bibliographique. */
private const val LONGUEUR_BIBLIO = 30

/** Niveaux de seuil, du minimum au maximum, et la clé de leur nom. */
private val NIVEAUX = listOf(
    Reflevel.MIN to "analnut.level.minimum",
    Reflevel.OPTIMIN to "analnut.level.optimal_minimum",
    Reflevel.OPTIMAX to "analnut.level.optimal_maximum",
    Reflevel.MAX to "analnut.level.maximum"
)

/** Détail d'un nutriment : son apport, les seuils de chaque référentiel et la part de chaque ingrédient. */
@Composable
internal fun NutrientDetailDialog(
    valeur: ValeurNutritionnelle,
    ration: Ration,
    besoins: ContexteBesoins,
    equations: EquationSource? = null,
    onDismiss: () -> Unit
) {
    val nutriment = valeur.nutriment
    val reference = besoins.reference
    val contexte = remember(besoins, ration) { besoins.pour(ration) }
    fun aUnSeuil(reference: ReferenceEv) = Reflevel.entries.any { reference.contientNutriment(nutriment, it) }

    AppAlertDialog(
        modifier = Modifier.fillMaxWidth().fillMaxHeight(0.9f),
        onDismissRequest = onDismiss,
        title = { TitreDuDetail(translate(AnalNut.DETAILS_TITLE, nomTraduitNutriment(nutriment)), onDismiss) },
        text = {
            Column(Modifier.fillMaxWidth().fillMaxHeight()) {
                CarteRecapitulative(valeur, contexte)
                TitreDeSection(translate(AnalNut.NUTRITIONAL_REFERENCES))
                Divider()
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f).heightIn(max = 500.dp),
                    verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
                ) {
                    val bandeEnergie = hasDefaultEnergyReferenceLevels(nutriment, besoins.besoinStandard)
                    if (reference != null && (aUnSeuil(reference) || bandeEnergie)) item {
                        CarteReference(
                            AnalNut.NUTRITIONAL_REFERENCES, reference, valeur, contexte, ration, equations
                        )
                    }
                    items(besoins.maladies.filter { aUnSeuil(it) }) { maladie ->
                        CarteReference(
                            AnalNut.DISEASE_REFERENCES, maladie, valeur,
                            contexte.copy(reference = maladie, maladies = emptyList()), ration, equations
                        )
                    }
                    item { Contributions(ration, valeur, reference, equations) }
                }
            }
        }
    )
}

@Composable
private fun TitreDuDetail(titre: String, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = titre,
            style = MaterialTheme.typography.h6,
            fontWeight = FontWeight.Bold,
            color = VetNutriColors.Primary,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = translate("general.close"),
                tint = VetNutriColors.Primary,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun TitreDeSection(titre: String, couleur: Color = VetNutriColors.Primary) =
    Text(titre, style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.Bold, color = couleur)

/** Texte « par jour » d'une quantité du nutriment. */
private fun parJour(valeur: ValeurNutritionnelle, quantite: Double): String =
    translate("analnut.recap.per_day", TextUtils.formatDecimal(quantite, 2), valeur.unite.symbole)

/** Apport de la ration, et si toutes les teneurs sont connues. */
@Composable
private fun CarteRecapitulative(valeur: ValeurNutritionnelle, contexte: ContexteBesoins) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = AppSizes.elevationSmall,
        backgroundColor = VetNutriColors.Primary.copy(alpha = 0.1f)
    ) {
        Column(
            modifier = Modifier.padding(AppSizes.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            val (nombre, unite) = contexte.affichage(valeur)
            Text(
                text = translate("analnut.recap.intake", nombre, unite),
                style = MaterialTheme.typography.body1,
                fontWeight = FontWeight.Bold,
                color = VetNutriColors.Primary
            )
            if (!estNutrimentAnalysisRatio(valeur.nutriment)) Text(
                text = parJour(valeur, valeur.valeur),
                style = MaterialTheme.typography.body2,
                fontWeight = FontWeight.Medium,
                color = VetNutriColors.Primary.copy(alpha = 0.8f)
            )
            val etat = translate(
                if (valeur.complete) "analnut.status.complete_data" else "analnut.status.incomplete_data"
            )
            val couleur = if (valeur.complete) Color.Green else VetNutriColors.Error
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (valeur.complete) Icons.Filled.Check else Icons.Filled.Warning,
                    contentDescription = etat,
                    tint = couleur,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(etat, style = MaterialTheme.typography.body2, color = couleur)
            }
        }
    }
}

/** Repère et seuils d'un référentiel, celui du [contexte]. */
@Composable
private fun CarteReference(
    cleTitre: String,
    reference: ReferenceEv,
    valeur: ValeurNutritionnelle,
    contexte: ContexteBesoins,
    ration: Ration,
    equations: EquationSource?
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = AppSizes.elevationSmall,
        backgroundColor = VetNutriColors.Secondary.copy(alpha = 0.1f)
    ) {
        Column(
            modifier = Modifier.padding(AppSizes.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            TitreDeSection("${translate(cleTitre)} - ${reference.nom}", VetNutriColors.Secondary)
            Spacer(Modifier.height(AppSizes.paddingSmall))
            ReferenceBulletGraph(valeur, contexte, ration, equations)
            NIVEAUX.forEach { (niveau, cleNom) -> LigneSeuil(reference, niveau, translate(cleNom), valeur, contexte) }
        }
    }
}

/**
 * Un seuil du référentiel et la part qu'en couvre l'apport ; pour l'énergie, à défaut de seuil, la bande autour du
 * besoin. Rien si le référentiel ne dit rien de ce niveau.
 */
@Composable
private fun LigneSeuil(
    reference: ReferenceEv,
    niveau: Reflevel,
    nomDuNiveau: String,
    valeur: ValeurNutritionnelle,
    contexte: ContexteBesoins
) {
    val nutriment = valeur.nutriment
    val seuil = reference.obtenirNutrimentRef(nutriment, niveau)
    val texte: String
    val besoin: Double?
    if (seuil == null) {
        val part = partDuBesoinEnergetique(nutriment, niveau, contexte.besoinCible) ?: return
        texte = pourcent(TextUtils.formatDecimal(part * 100.0, 0))
        besoin = contexte.besoinCible?.times(part)
    } else {
        val rapport = estNutrimentAnalysisRatio(nutriment)
        texte = TextUtils.formatDecimal(seuil.quantite, 2) + if (rapport) "" else " ${seuil.uniteReq.translateEnum()}"
        besoin = if (rapport) null else contexte.parJour(seuil.quantite, seuil.uniteReq)
    }
    val couleur =
        if (besoin != null && niveau.franchi(valeur.valeur, besoin)) VetNutriColors.Error else VetNutriColors.Secondary
    val petit = MaterialTheme.typography.caption

    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Column(horizontalAlignment = Alignment.Start) {
            Text(
                text = translate("analnut.reference.level_label", nomDuNiveau),
                style = MaterialTheme.typography.body2,
                fontWeight = FontWeight.Medium
            )
            besoin?.takeIf { it > 0.0 }?.let {
                val couverture = TextUtils.formatDecimal(valeur.valeur / it * 100.0, 0)
                Text(translate("analyse.pourcentCouverts", couverture), style = petit, color = couleur)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(texte, style = MaterialTheme.typography.body2, color = couleur)
            if (besoin != null) {
                if (seuil != null && seuil.uniteReq != contexte.expression.unitReqEnum) {
                    val (nombre, unite) = contexte.affichage(valeur.copy(valeur = besoin))
                    Text(
                        text = translate("analnut.recap.converted_ref", nombre, unite),
                        style = petit,
                        fontWeight = FontWeight.Bold,
                        color = couleur
                    )
                }
                Text(parJour(valeur, besoin), style = petit, fontWeight = FontWeight.Bold, color = couleur)
            }
            reference.equationDuSeuil(nutriment, niveau)?.let {
                Text(translate("besoins.calculePar", it.name), style = petit)
            }
            seuil?.biblio?.takeIf { it.firstAuthor.isNotEmpty() || it.completeRef.isNotEmpty() }?.let { biblio ->
                val citation = translate("analnut.reference.biblio_ref", biblio.firstAuthor, biblio.completeRef)
                val coupe = biblio.firstAuthor.length + biblio.completeRef.length > LONGUEUR_BIBLIO
                TexteOuvrantReference(
                    texte = citation.take(LONGUEUR_BIBLIO) + if (coupe) "..." else "",
                    reference = biblio,
                    style = petit,
                    color = couleur.copy(alpha = 0.7f)
                )
            }
        }
    }
}

/**
 * Apport d'un ingrédient, par son [index] dans la ration (qui donne sa couleur). [teneur] : pour 100 g, null si elle
 * est inconnue ; [calculee] : par une équation, faute de valeur sur la fiche. [part] : dans l'apport total, en %.
 */
private data class ApportIngredient(
    val index: Int,
    val ligne: AlimentRation,
    val teneur: Double?,
    val calculee: Boolean,
    val apport: Double,
    val part: Double
)

/** Apports des ingrédients de la ration, du plus grand au plus petit. */
private suspend fun apportsDesIngredients(
    ration: Ration,
    valeur: ValeurNutritionnelle,
    reference: ReferenceEv?,
    equations: EquationSource?
): List<ApportIngredient> = ration.alimentMutableList.mapIndexed { index, ligne ->
    val nutriment = valeur.nutriment
    val energie = nutriment == NutrientMain.ENERGIE
    val fiche = if (energie) ligne.aliment?.energieDeLaFiche(reference?.espece)
    else ligne.aliment?.getNutrient(nutriment)?.let { teneurPour100g(ligne.aliment, nutriment, it) }
    val retenue = if (energie) ligne.energiePour100g(reference, equations)
    else ligne.getNutrientWithComplementary(nutriment, equations, reference)
        ?.let { teneurPour100g(ligne.aliment, nutriment, it) }
    val rapport = estNutrimentAnalysisRatio(nutriment)
    val apport = (retenue ?: 0.0).let { if (rapport) it else it * ligne.quantite / 100.0 }
    val surLaFiche = fiche != null && fiche > 0.0
    ApportIngredient(
        index = index,
        ligne = ligne,
        teneur = if (surLaFiche && !rapport) fiche else retenue ?: fiche,
        calculee = !surLaFiche && retenue != null && retenue != fiche,
        apport = apport,
        part = if (rapport || valeur.valeur <= 0.0) 0.0 else apport / valeur.valeur * 100.0
    )
}.sortedByDescending { it.apport }

@Composable
private fun Contributions(
    ration: Ration,
    valeur: ValeurNutritionnelle,
    reference: ReferenceEv?,
    equations: EquationSource?
) {
    val apports by produceState<List<ApportIngredient>?>(null, ration, valeur, reference, equations) {
        value = null
        value = lireOuNull(TAG, "Part des ingrédients incalculable") {
            apportsDesIngredients(ration, valeur, reference, equations)
        }.orEmpty()
    }
    TitreDeSection(translate("analnut.contribution.title"))
    val calcules = apports
    if (calcules == null) {
        Box(Modifier.fillMaxWidth().padding(AppSizes.paddingSmall), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(24.dp))
        }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
            calcules.forEach { CarteApportIngredient(it, valeur) }
        }
    }
}

@Composable
private fun CarteApportIngredient(ingredient: ApportIngredient, valeur: ValeurNutritionnelle) {
    val unite = valeur.unite.symbole
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = AppSizes.elevationSmall,
        backgroundColor = MaterialTheme.colors.surface
    ) {
        Column(Modifier.padding(AppSizes.paddingMedium)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(12.dp)
                        .background(VetNutriColors.getFeedColor(ingredient.index), MaterialTheme.shapes.small)
                )
                Text(
                    text = ingredient.ligne.aliment?.nom ?: translate("commun.alimentInconnu"),
                    style = MaterialTheme.typography.subtitle2,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (ingredient.calculee) Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = translate("analnut.contribution.calculated_value"),
                    tint = VetNutriColors.RationActuelle,
                    modifier = Modifier.size(16.dp)
                ) else if (ingredient.teneur == null) Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = translate("analnut.contribution.missing_info"),
                    tint = VetNutriColors.Error,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(Modifier.height(AppSizes.paddingSmall))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)) {
                Column(Modifier.weight(1f)) {
                    val quantite = TextUtils.formatDecimal(ingredient.ligne.quantite, 1)
                    LigneApport(translate("analnut.contribution.quantity", quantite), VetNutriColors.Primary)
                    LigneApport(texteTeneur(ingredient.teneur, valeur), VetNutriColors.Primary)
                }
                Column(Modifier.weight(1f)) {
                    val apport = TextUtils.formatDecimal(ingredient.apport, 2)
                    LigneApport(translate("analnut.contribution.amount", apport, unite), VetNutriColors.Secondary)
                    Text(
                        translate("analnut.contribution.share", TextUtils.formatDecimal(ingredient.part, 1)),
                        style = MaterialTheme.typography.body2,
                        color = VetNutriColors.Secondary
                    )
                }
            }
        }
    }
}

/** Teneur d'un ingrédient, pour 100 g ou telle quelle pour un rapport. */
private fun texteTeneur(teneur: Double?, valeur: ValeurNutritionnelle): String {
    val nombre = teneur?.let { TextUtils.formatDecimal(it, 2) }
    return if (estNutrimentAnalysisRatio(valeur.nutriment)) {
        nombre?.let { translate("analnut.contribution.value_ratio", it) } ?: translate("analnut.contribution.value_na")
    } else {
        nombre?.let { translate("analnut.contribution.value_100g", it, valeur.unite.symbole) }
            ?: translate("analnut.contribution.value_100g_na")
    }
}

@Composable
private fun LigneApport(texte: String, couleur: Color) =
    Text(texte, style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium, color = couleur)
