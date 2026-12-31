package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.Bandeau
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.BufferedNumberTextField
import fr.vetbrain.vetnutri_mp.Components.CarteTitree
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.Interrupteur
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.PuceFiltre
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.ExamGradingRuleSet
import fr.vetbrain.vetnutri_mp.Data.FlexibleCriterionRule
import fr.vetbrain.vetnutri_mp.Data.FlexibleMetricKind
import fr.vetbrain.vetnutri_mp.Data.IngredientRule
import fr.vetbrain.vetnutri_mp.Data.MinMaxPointsRule
import fr.vetbrain.vetnutri_mp.Data.NOTE_MAX_PAR_DEFAUT
import fr.vetbrain.vetnutri_mp.Data.NutrientRule
import fr.vetbrain.vetnutri_mp.Data.RationScope
import fr.vetbrain.vetnutri_mp.Data.pointsBareme
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.dateHeureLisible
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import fr.vetbrain.vetnutri_mp.Utils.orUserError
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.ConsultationItem
import fr.vetbrain.vetnutri_mp.ViewModel.ExamGradingViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.derniereParAnimal
import kotlin.math.abs

private const val INGREDIENTS_MONTRES = 15

private val LARGEUR_POINTS = 80.dp

/** Étape « Barème » : règles et critères, ingrédients relevés dans les copies, versions enregistrées. */
@Composable
internal fun EtapeBareme(gradingViewModel: ExamGradingViewModel, copies: List<ConsultationItem>) {
    val rule by gradingViewModel.rule.collectAsState()
    val pointsDisponibles by gradingViewModel.pointsDisponibles.collectAsState()
    val historique by gradingViewModel.ruleSnapshotHistory.collectAsState()
    val regle = rule ?: return
    val nutriments = remember(copies) { nutrimentsDesCopies(copies) }

    BilanBareme(regle, pointsDisponibles)
    EditeurBareme(regle, nutriments, gradingViewModel::updateRule)
    CompositionCopies(gradingViewModel, regle, copies)
    BoutonPrincipal(onClick = { gradingViewModel.saveRule() }) {
        IconeEtTexte(
            Icons.Default.Save, translate("auto.view.crossconsultationgradingview.sauver_regles"),
            tailleIcone = 18.dp, ecart = 6.dp
        )
    }
    if (historique.isNotEmpty()) {
        CarteTitree(
            translate("auto.view.crossconsultationgradingview.grilles_precedentes"),
            aide = translate("notation.grillesAide")
        ) {
            historique.take(HISTORIQUE_MONTRE).forEach { version ->
                val nom = version.rule.label.ifBlank { version.rule.exerciseId }
                val points = pts(pointsBareme(version.rule))
                LigneHistorique("${dateHeureLisible(version.savedAtEpochMs)} • $nom • $points pts") {
                    gradingViewModel.selectRuleSnapshot(version.snapshotId)
                }
            }
        }
    }
}

/** Cohérence du total des points avec la note maximale (rappelé à l'étape Notes). */
@Composable
internal fun BilanBareme(regle: ExamGradingRuleSet, pointsDisponibles: Double) {
    val ecart = pointsDisponibles - regle.autoScoreMax
    val (cle, couleur) = when {
        pointsDisponibles <= 0.0 -> "notation.baremeVide" to VetNutriColors.HorsLimites
        regle.notationProportionnelle -> "notation.baremeProportionnel" to VetNutriColors.Conforme
        abs(ecart) < 1e-9 -> "notation.baremeOk" to VetNutriColors.Conforme
        ecart > 0 -> "notation.baremeTrop" to VetNutriColors.Avertissement
        else -> "notation.baremeManque" to VetNutriColors.Avertissement
    }
    Bandeau(
        translate(cle, pts(pointsDisponibles), pts(regle.autoScoreMax)), couleur,
        if (couleur == VetNutriColors.Conforme) Icons.Default.CheckCircle else Icons.Default.Warning
    )
}

/**
 * Exige ([exiger]) ou interdit l'[ingredient], ou lève cette condition si elle est déjà posée. Il n'est
 * jamais à la fois exigé et interdit.
 */
private fun IngredientRule.basculer(ingredient: String, exiger: Boolean): IngredientRule {
    val nom = Recherche.normaliser(ingredient)
    fun List<String>.sans() = filterNot { Recherche.normaliser(it) == nom }
    fun List<String>.bascule() = sans().let { if (it.size < size) it else this + ingredient }
    return if (exiger) copy(required = required.bascule(), forbidden = forbidden.sans())
    else copy(required = required.sans(), forbidden = forbidden.bascule())
}

/** Nombre de copies où figure chaque ingrédient de la première ration proposée, à défaut de la première. */
private fun presenceDesIngredients(copies: List<ConsultationItem>): List<Pair<String, Int>> =
    copies
        .flatMap { copie ->
            val ration = copie.rations.firstOrNull { !it.actual } ?: copie.rations.firstOrNull()
            ration?.ingredients.orEmpty().map { it.name.trim() }.filter { it.isNotEmpty() }.distinct()
        }
        .groupingBy { it }.eachCount().toList()
        .sortedByDescending { (_, nombre) -> nombre }

/** Ingrédients présents dans les copies : un clic les exige ou les interdit dans le barème. */
@Composable
private fun CompositionCopies(
    gradingViewModel: ExamGradingViewModel,
    regle: ExamGradingRuleSet,
    copies: List<ConsultationItem>
) {
    val parAnimal = remember(copies) { copies.derniereParAnimal() }
    val presence = remember(parAnimal) { presenceDesIngredients(parAnimal) }
    val exiges = remember(regle.ingredientRule) { regle.ingredientRule.required.map(Recherche::normaliser).toSet() }
    val interdits = remember(regle.ingredientRule) {
        regle.ingredientRule.forbidden.map(Recherche::normaliser).toSet()
    }
    var tout by remember { mutableStateOf(false) }

    fun basculer(ingredient: String, exiger: Boolean) {
        val r = gradingViewModel.rule.value.orUserError(translate("notation.aucunBareme")) ?: return
        gradingViewModel.updateRule(r.copy(ingredientRule = r.ingredientRule.basculer(ingredient, exiger)))
    }

    CarteTitree(
        translate("auto.view.crossconsultationgradingview.analyse_composition_des_rations"),
        aide = translate(
            "auto.view.crossconsultationgradingview.presence_dans_les_rations_proposees_ou_premiere"
        )
    ) {
        if (presence.isEmpty()) {
            Text(
                translate("auto.view.crossconsultationgradingview.aucun_ingredient_detecte_pour_ce_lot"),
                fontSize = 13.sp, color = couleurDiscrete()
            )
            return@CarteTitree
        }
        (if (tout) presence else presence.take(INGREDIENTS_MONTRES)).forEach { (ingredient, nombre) ->
            val nom = remember(ingredient) { Recherche.normaliser(ingredient) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(ingredient, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BarrePresence(nombre.toFloat() / parAnimal.size)
                }
                Text(
                    translate("notation.copiesSur", nombre.toString(), parAnimal.size.toString()),
                    fontSize = 11.sp, color = couleurDiscrete(), textAlign = TextAlign.End,
                    modifier = Modifier.width(76.dp)
                )
                Spacer(Modifier.width(6.dp))
                PuceFiltre(
                    translate("notation.exiger"), selectionnee = nom in exiges,
                    onClick = { basculer(ingredient, exiger = true) }
                )
                Spacer(Modifier.width(4.dp))
                PuceFiltre(
                    translate("auto.view.crossconsultationgradingview.interdire"), selectionnee = nom in interdits,
                    onClick = { basculer(ingredient, exiger = false) }
                )
            }
        }
        if (presence.size > INGREDIENTS_MONTRES) TextButton(onClick = { tout = !tout }) {
            Text(
                if (tout) translate("notation.reduire")
                else translate("notation.toutAfficher", presence.size.toString()),
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun BarrePresence(part: Float) {
    val forme = RoundedCornerShape(2.dp)
    Box(Modifier.fillMaxWidth(0.9f).height(4.dp).background(VetNutriColors.Primary.copy(alpha = 0.1f), forme)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(part).background(VetNutriColors.Primary, forme))
    }
}

/** Règles du barème, section par section ; [nutriments] : label interne → nom affiché. */
@Composable
private fun EditeurBareme(
    regle: ExamGradingRuleSet,
    nutriments: Map<String, String>,
    onChange: (ExamGradingRuleSet) -> Unit
) {
    CarteTitree(translate("auto.view.crossconsultationgradingview.regles")) {
        SectionGenerale(regle, onChange)
        Divider()
        val ingredients = regle.ingredientRule
        SectionMots(
            translate("food_edit.field.ingredients"),
            ingredients.enabled, { onChange(regle.copy(ingredientRule = ingredients.copy(enabled = it))) },
            ingredients.points, { onChange(regle.copy(ingredientRule = ingredients.copy(points = it))) },
            translate("auto.view.crossconsultationgradingview.presents_separes_par"),
            ingredients.required, { onChange(regle.copy(ingredientRule = ingredients.copy(required = it))) },
            translate("auto.view.crossconsultationgradingview.absents_separes_par"),
            ingredients.forbidden, { onChange(regle.copy(ingredientRule = ingredients.copy(forbidden = it))) }
        )
        Divider()
        SectionBornes(
            translate("auto.view.crossconsultationgradingview.ration_quantite_totale") + " (g)",
            regle.rationQuantityRule
        ) { onChange(regle.copy(rationQuantityRule = it)) }
        Divider()
        SectionBornes(translate("chart.energyDensityLabel") + " (kcal/g)", regle.energyDensityRule) {
            onChange(regle.copy(energyDensityRule = it))
        }
        Divider()
        SectionNutriments(regle.nutrientRules, nutriments) { onChange(regle.copy(nutrientRules = it)) }
        Divider()
        val reference = regle.referenceRule
        EnteteSection(
            translate("auto.view.crossconsultationgradingview.reference_nutritionnelle"),
            reference.enabled, { onChange(regle.copy(referenceRule = reference.copy(enabled = it))) },
            reference.points, { onChange(regle.copy(referenceRule = reference.copy(points = it))) },
            configure = reference.allowedReferenceIds.isNotEmpty()
        )
        if (reference.enabled) ChampMots(
            translate("auto.view.crossconsultationgradingview.id_references_separes_par"),
            reference.allowedReferenceIds, Modifier.fillMaxWidth()
        ) { onChange(regle.copy(referenceRule = reference.copy(allowedReferenceIds = it))) }
        Divider()
        val conseils = regle.adviceRule
        SectionMots(
            translate("auto.view.crossconsultationgradingview.conseils_ordonnance"),
            conseils.enabled, { onChange(regle.copy(adviceRule = conseils.copy(enabled = it))) },
            conseils.points, { onChange(regle.copy(adviceRule = conseils.copy(points = it))) },
            translate("auto.view.crossconsultationgradingview.mots_presents"),
            conseils.requiredWords, { onChange(regle.copy(adviceRule = conseils.copy(requiredWords = it))) },
            translate("auto.view.crossconsultationgradingview.mots_absents"),
            conseils.forbiddenWords, { onChange(regle.copy(adviceRule = conseils.copy(forbiddenWords = it))) }
        )
        Divider()
        SectionCriteres(regle.customCriteria, nutriments) { onChange(regle.copy(customCriteria = it)) }
    }
}

/** Libellé de l'exercice, note maximale et mode de calcul de la note. */
@Composable
private fun SectionGenerale(regle: ExamGradingRuleSet, onChange: (ExamGradingRuleSet) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        ChampTexte(
            value = regle.label,
            onValueChange = { onChange(regle.copy(label = it)) },
            label = { Text(translate("auto.view.crossconsultationgradingview.libelle_exercice")) },
            modifier = Modifier.weight(1f),
            singleLine = true
        )
        ChampNumerique(
            translate("auto.view.crossconsultationgradingview.note_max_auto"), pts(regle.autoScoreMax), 140.dp
        ) { onChange(regle.copy(autoScoreMax = it.enNombre() ?: NOTE_MAX_PAR_DEFAUT)) }
    }
    fun choisir(proportionnelle: Boolean) = onChange(regle.copy(notationProportionnelle = proportionnelle))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { choisir(!regle.notationProportionnelle) }
    ) {
        Column(Modifier.weight(1f)) {
            Text(translate("notation.proportionnelle"), fontSize = 13.sp)
            Text(
                translate("notation.proportionnelleAide", pts(regle.autoScoreMax)), fontSize = 11.sp,
                color = couleurDiscrete()
            )
        }
        Interrupteur(regle.notationProportionnelle, ::choisir)
    }
}

/** En-tête d'une section du barème : interrupteur actif / inactif, titre et points. */
@Composable
private fun EnteteSection(
    titre: String,
    actif: Boolean,
    onActif: (Boolean) -> Unit,
    points: Int,
    onPoints: (Int) -> Unit,
    configure: Boolean
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Interrupteur(actif, onActif)
        Column(Modifier.weight(1f)) {
            Text(
                titre, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                color = if (actif) MaterialTheme.colors.onSurface else couleurDiscrete()
            )
            // Actif sans condition : la section ne rapporte aucun point, il faut le dire
            if (actif && !configure) {
                Text(translate("notation.sansCondition"), fontSize = 11.sp, color = VetNutriColors.Avertissement)
            }
            if (!actif) Text(translate("notation.inactif"), fontSize = 11.sp, color = couleurDiscrete())
        }
        ChampPoints(points, onPoints)
    }
}

/** Section qui cherche des mots présents ([requis]) et absents ([interdits]). */
@Composable
private fun SectionMots(
    titre: String,
    actif: Boolean,
    onActif: (Boolean) -> Unit,
    points: Int,
    onPoints: (Int) -> Unit,
    libelleRequis: String,
    requis: List<String>,
    onRequis: (List<String>) -> Unit,
    libelleInterdits: String,
    interdits: List<String>,
    onInterdits: (List<String>) -> Unit
) {
    EnteteSection(
        titre, actif, onActif, points, onPoints, configure = requis.isNotEmpty() || interdits.isNotEmpty()
    )
    if (actif) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChampMots(libelleRequis, requis, Modifier.weight(1f), onRequis)
        ChampMots(libelleInterdits, interdits, Modifier.weight(1f), onInterdits)
    }
}

/** Section qui compare une mesure à des bornes. */
@Composable
private fun SectionBornes(titre: String, regle: MinMaxPointsRule, onChange: (MinMaxPointsRule) -> Unit) {
    EnteteSection(
        titre, regle.enabled, { onChange(regle.copy(enabled = it)) },
        regle.points, { onChange(regle.copy(points = it)) },
        configure = regle.min != null || regle.max != null
    )
    if (regle.enabled) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChampsMinMax(regle.min, regle.max, 110.dp, { onChange(regle.copy(min = it)) }) {
            onChange(regle.copy(max = it))
        }
    }
}

private fun <T> List<T>.avec(rang: Int, element: T): List<T> = mapIndexed { i, e -> if (i == rang) element else e }

private fun <T> List<T>.sansRang(rang: Int): List<T> = filterIndexed { i, _ -> i != rang }

@Composable
private fun SectionNutriments(
    regles: List<NutrientRule>,
    nutriments: Map<String, String>,
    onChange: (List<NutrientRule>) -> Unit
) {
    Text(translate("new_reference.tab.nutrients"), fontWeight = FontWeight.Bold, fontSize = 14.sp)
    Text(translate("notation.nutrimentsAide"), fontSize = 12.sp, color = couleurDiscrete())
    regles.forEachIndexed { i, regle ->
        fun maj(r: NutrientRule) = onChange(regles.avec(i, r))
        FlowRow(mainAxisSpacing = 8.dp, crossAxisSpacing = 4.dp) {
            Interrupteur(regle.enabled, { maj(regle.copy(enabled = it)) })
            ChampNutriment(regle.nutrientLabel, nutriments, hauteur = 56.dp) { maj(regle.copy(nutrientLabel = it)) }
            ChampsMinMax(regle.min, regle.max, 100.dp, { maj(regle.copy(min = it)) }) { maj(regle.copy(max = it)) }
            ChampPoints(regle.points) { maj(regle.copy(points = it)) }
            BoutonSupprimer { onChange(regles.sansRang(i)) }
        }
    }
    BoutonAjouter(translate("auto.view.crossconsultationgradingview.ajouter_nutriment")) {
        onChange(regles + NutrientRule(nutrientLabel = ""))
    }
}

@Composable
private fun SectionCriteres(
    criteres: List<FlexibleCriterionRule>,
    nutriments: Map<String, String>,
    onChange: (List<FlexibleCriterionRule>) -> Unit
) {
    Text(
        translate("auto.view.crossconsultationgradingview.criteres_personnalises"), fontWeight = FontWeight.Bold,
        fontSize = 14.sp
    )
    criteres.forEachIndexed { i, critere ->
        EditeurCritere(
            critere, nutriments,
            onChange = { onChange(criteres.avec(i, it)) },
            onSupprimer = { onChange(criteres.sansRang(i)) }
        )
    }
    BoutonAjouter(translate("auto.view.crossconsultationgradingview.ajouter_un_critere")) {
        val rang = (criteres.size + 1).toString()
        onChange(
            criteres + FlexibleCriterionRule(
                id = "c$rang", label = translate("auto.view.crossconsultationgradingview.criterion_label", rang),
                metric = FlexibleMetricKind.TOTAL_RATION_QUANTITY, rationScope = RationScope.ALL, points = 1.0
            )
        )
    }
}

/** Critère personnalisé : une mesure, les rations où la relever, puis des bornes ou des mots. */
@Composable
private fun EditeurCritere(
    critere: FlexibleCriterionRule,
    nutriments: Map<String, String>,
    onChange: (FlexibleCriterionRule) -> Unit,
    onSupprimer: () -> Unit
) {
    Card(Modifier.fillMaxWidth(), elevation = 0.dp, border = BorderStroke(1.dp, VetNutriColors.Filet)) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Interrupteur(critere.enabled, { onChange(critere.copy(enabled = it)) })
                ChampTexte(
                    value = critere.label,
                    onValueChange = { onChange(critere.copy(label = it)) },
                    label = { Text(translate("auto.view.crossconsultationgradingview.nom_du_critere")) },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                Spacer(Modifier.width(8.dp))
                ChampNumerique(
                    translate("auto.view.crossconsultationgradingview.pts"), pts(critere.points), LARGEUR_POINTS
                ) { onChange(critere.copy(points = it.enNombre() ?: 0.0)) }
                BoutonSupprimer(onSupprimer)
            }
            FlowRow(mainAxisSpacing = 8.dp, crossAxisSpacing = 6.dp) {
                DropdownField(
                    label = translate("notation.mesure"),
                    selectedValue = critere.metric,
                    options = FlexibleMetricKind.entries,
                    onValueChange = { onChange(critere.copy(metric = it)) },
                    valueToString = { translate("notation.metrique.${it.name}") },
                    modifier = Modifier.width(250.dp)
                )
                DropdownField(
                    label = translate("notation.rations"),
                    selectedValue = critere.rationScope,
                    options = RationScope.entries,
                    onValueChange = { onChange(critere.copy(rationScope = it)) },
                    valueToString = { translate("notation.portee.${it.name}") },
                    modifier = Modifier.width(220.dp)
                )
                if (critere.metric == FlexibleMetricKind.NUTRIENT_TOTAL) {
                    ChampNutriment(critere.nutrientLabel, nutriments) { onChange(critere.copy(nutrientLabel = it)) }
                }
            }
            if (critere.metric.textuelle) MotsDuCritere(critere, onChange)
            else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChampsMinMax(critere.min, critere.max, 110.dp, { onChange(critere.copy(min = it)) }) {
                    onChange(critere.copy(max = it))
                }
            }
        }
    }
}

@Composable
private fun MotsDuCritere(critere: FlexibleCriterionRule, onChange: (FlexibleCriterionRule) -> Unit) {
    ChampMots(
        translate("auto.view.crossconsultationgradingview.mots_ids_requis_csv"), critere.includes,
        Modifier.fillMaxWidth()
    ) { onChange(critere.copy(includes = it)) }
    ChampMots(
        translate("auto.view.crossconsultationgradingview.mots_ids_interdits_csv"), critere.excludes,
        Modifier.fillMaxWidth()
    ) { onChange(critere.copy(excludes = it)) }
    LigneACocher(critere.requireAllIncludes, { onChange(critere.copy(requireAllIncludes = it)) }) {
        Text(translate("auto.view.crossconsultationgradingview.tous_les_mots_requis"), fontSize = 13.sp)
    }
}

@Composable
private fun BoutonAjouter(texte: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
        Text(" $texte", fontSize = 12.sp)
    }
}

@Composable
private fun BoutonSupprimer(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            Icons.Default.Close, contentDescription = translate("general.delete"), tint = VetNutriColors.HorsLimites
        )
    }
}

@Composable
private fun ChampNumerique(libelle: String, valeur: String, largeur: Dp, onValeur: (String) -> Unit) =
    BufferedNumberTextField(
        value = valeur, onValueChange = onValeur, label = { Text(libelle) }, modifier = Modifier.width(largeur)
    )

/** Points entiers ; une saisie vide ou illisible vaut zéro. */
@Composable
private fun ChampPoints(points: Int, onPoints: (Int) -> Unit) =
    ChampNumerique(
        translate("auto.view.crossconsultationgradingview.pts"), points.toString(), LARGEUR_POINTS
    ) { onPoints(it.toIntOrNull() ?: 0) }

/** Bornes facultatives, à placer dans une rangée. */
@Composable
private fun ChampsMinMax(
    min: Double?,
    max: Double?,
    largeur: Dp,
    onMin: (Double?) -> Unit,
    onMax: (Double?) -> Unit
) {
    ChampNumerique(translate("notation.min"), min?.let(::pts).orEmpty(), largeur) { onMin(it.enNombre()) }
    ChampNumerique(translate("notation.max"), max?.let(::pts).orEmpty(), largeur) { onMax(it.enNombre()) }
}

/** Nutriment parmi ceux des copies ; celui de la règle reste proposé s'il n'y figure plus. */
@Composable
private fun ChampNutriment(
    label: String,
    nutriments: Map<String, String>,
    hauteur: Dp = 40.dp,
    onLabel: (String) -> Unit
) {
    val choisi = label.takeIf { it.isNotBlank() }
    DropdownField(
        label = translate("nutrientComponents.columnNutrient"),
        selectedValue = choisi,
        options = (nutriments.keys + listOfNotNull(choisi)).toList(),
        onValueChange = onLabel,
        valueToString = { nutriments[it] ?: nomDuNutriment(it) },
        height = hauteur,
        modifier = Modifier.width(240.dp)
    )
}

private fun motsSaisis(texte: String): List<String> = texte.split(",").map { it.trim() }.filter { it.isNotEmpty() }

/** Liste de mots saisie séparée par des virgules ; le texte en cours est conservé pendant la saisie. */
@Composable
private fun ChampMots(label: String, mots: List<String>, modifier: Modifier, onMots: (List<String>) -> Unit) {
    var texte by remember(mots) { mutableStateOf(mots.joinToString(", ")) }
    ChampTexte(
        value = texte,
        onValueChange = {
            texte = it
            onMots(motsSaisis(it))
        },
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier
    )
}
