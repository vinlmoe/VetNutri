package fr.vetbrain.vetnutri_mp.View.AnalNut

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.LockPerson
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.CaseACocher
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.MenuListe
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.AlimentAdjustmentData
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.RationAdjustmentResult
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.ajusterEnergieAProportions
import fr.vetbrain.vetnutri_mp.Data.niveauVise
import fr.vetbrain.vetnutri_mp.Data.nutrimentsAjustables
import fr.vetbrain.vetnutri_mp.Data.rolesProposes
import fr.vetbrain.vetnutri_mp.Data.suggestDefaultTargetNutrient
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnalNut
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.TextUtils
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import kotlinx.coroutines.launch

/**
 * Ajustement d'une ration, en plein écran : ce que chaque aliment doit couvrir, puis quatre façons de calculer les
 * quantités. [onConfirm] reçoit le résultat à appliquer. N'affiche rien sans référentiel ni besoins d'énergie.
 */
@Composable
internal fun MultiNutrientAdjustmentView(
    ration: Ration,
    besoins: ContexteBesoins,
    equations: EquationSource?,
    onConfirm: (RationAdjustmentResult) -> Unit,
    onDismiss: () -> Unit
) {
    val reference = besoins.reference ?: return
    val besoin = besoins.besoinCible ?: return
    if (besoins.besoinStandard == null) return
    var roles by remember { mutableStateOf(rolesProposes(ration, reference)) }
    var niveaux by remember { mutableStateOf<Map<String, Reflevel>>(emptyMap()) }
    var partDesComplets by remember { mutableStateOf("") }
    var apercu by remember { mutableStateOf<RationAdjustmentResult?>(null) }
    // Message du calcul en cours ; null hors calcul
    var calcul by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    /** Lance un calcul, qui reçoit la part d'énergie des aliments complets, puis donne son résultat à [suite]. */
    fun calculer(
        cleMessage: String,
        suite: (RationAdjustmentResult) -> Unit,
        ajustement: suspend (partDesComplets: Double?) -> RationAdjustmentResult?
    ) {
        scope.launch {
            calcul = translate(cleMessage)
            // Une saisie illisible est refusée par le calcul, qui l'explique
            val part = partDesComplets.takeIf { it.isNotBlank() }?.let { it.enNombre() ?: Double.NaN }
            val resultat = try {
                ajustement(part)
            } finally {
                calcul = null
            }
            resultat?.let(suite)
        }
    }

    val appliquerSiReussi: (RationAdjustmentResult) -> Unit = {
        apercu = it
        if (it.success) onConfirm(it)
    }

    // Fond opaque : l'écran recouvre l'onglet
    Box(Modifier.fillMaxSize().background(MaterialTheme.colors.surface)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(AppSizes.paddingMedium).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = translate(AnalNut.ADJUSTMENT_TITLE),
                    style = MaterialTheme.typography.h5,
                    fontWeight = FontWeight.Bold
                )
                BoutonIcone(Icons.Default.Close, "general.close", MaterialTheme.colors.onSurface, onDismiss)
            }
            Carte(AnalNut.QUICK_ACTIONS) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BoutonIcone(Icons.Default.LockPerson, AnalNut.LOCK_ALL, VetNutriColors.Primary) {
                        roles = roles.map { it.copy(isLocked = true) }
                    }
                    BoutonIcone(Icons.Default.LockOpen, AnalNut.UNLOCK_ALL, VetNutriColors.Secondary) {
                        roles = roles.map { it.copy(isLocked = false) }
                    }
                    BoutonIcone(Icons.Default.AutoAwesome, AnalNut.AUTO_SELECT, VetNutriColors.Primary) {
                        roles = roles.map {
                            if (it.selectedNutrient != null) it
                            else it.copy(selectedNutrient = suggestDefaultTargetNutrient(it.alimentRation, reference))
                        }
                    }
                    BoutonIcone(Icons.Default.Refresh, "general.reset", VetNutriColors.Error) {
                        roles = rolesProposes(ration, reference)
                        niveaux = emptyMap()
                        apercu = null
                    }
                }
            }
            Carte(AnalNut.FOOD_CONFIG) {
                Column(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
                    roles.forEachIndexed { index, role ->
                        RoleAliment(role, reference) { modifie ->
                            roles = roles.toMutableList().also { it[index] = modifie }
                        }
                    }
                }
            }
            val choisis = remember(roles) { roles.mapNotNull { it.selectedNutrient }.distinct() }
            // Le niveau d'un nutriment qui n'est plus choisi ne compte plus
            val niveauxAffiches = niveaux.filterKeys { it in choisis }
            // L'énergie vise le besoin de l'animal, pas un seuil du référentiel
            val avecSeuils = remember(choisis, reference) {
                choisis.mapNotNull(NutrientResolver::AllNutrientResolver).filter { it != NutrientMain.ENERGIE }
                    .associateWith { nutriment ->
                        Reflevel.entries.filter { reference.obtenirNutriment(nutriment, it) > 0.0 }
                    }
                    .filterValues { it.isNotEmpty() }
            }
            if (avecSeuils.isNotEmpty()) Carte(AnalNut.REF_LEVELS_BY_NUTRIENT) {
                avecSeuils.forEach { (nutriment, proposes) ->
                    ChoixNiveau(nutriment, proposes, niveaux[nutriment.label] ?: reference.niveauVise(nutriment)) {
                        niveaux = niveaux + (nutriment.label to it)
                    }
                }
            }
            Carte {
                ChampTexte(
                    singleLine = true,
                    value = partDesComplets,
                    onValueChange = { partDesComplets = it },
                    label = { Text(translate(AnalNut.ENERGY_SHARE_COMPLETE_FOOD_LABEL)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Aide(AnalNut.ENERGY_SHARE_COMPLETE_FOOD_HINT)
            }
            Carte(AnalNut.ACTIONS) {
                val libre = calcul == null
                val avecCible = libre && choisis.isNotEmpty()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    OutlinedButton(
                        onClick = {
                            calculer(AnalNut.CALCULATING, suite = { apercu = it }) { part ->
                                besoins.ajuster(ration, roles, equations, part, niveauxAffiches)
                            }
                        },
                        enabled = avecCible,
                        modifier = Modifier.weight(1f)
                    ) { Text(translate(AnalNut.PREVIEW)) }
                    BoutonPrincipal(translate(AnalNut.ADJUST), Modifier.weight(1f), enabled = avecCible) {
                        calculer(AnalNut.ADJUSTING_MSG, suite = onConfirm) { part ->
                            besoins.ajuster(ration, roles, equations, part, niveauxAffiches)
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            calculer(AnalNut.ADJUSTING_ENERGY_MSG, appliquerSiReussi) {
                                ajusterEnergieAProportions(ration, reference, besoin, equations)
                            }
                        },
                        enabled = libre && partDesComplets.isBlank(),
                        modifier = Modifier.weight(1f)
                    ) { Text(translate(AnalNut.ADJUST_ENERGY_EQUAL)) }
                    BoutonPrincipal(translate(AnalNut.ADJUST_CONSTRAINTS), Modifier.weight(1f), enabled = libre) {
                        calculer(AnalNut.CALCULATING_CONSTRAINTS, appliquerSiReussi) { part ->
                            besoins.ajusterSousContraintes(ration, roles, equations, part, niveauxAffiches)
                        }
                    }
                }
                Aide(AnalNut.ADJUST_CONSTRAINTS_HINT)
                calcul?.let { message ->
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = AppSizes.paddingSmall))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.body2,
                        color = couleurDiscrete(),
                        modifier = Modifier.padding(top = AppSizes.paddingSmall)
                    )
                }
            }
            apercu?.let { Apercu(it) }
        }
    }
}

@Composable
private fun BoutonIcone(icone: ImageVector, cleLibelle: String, couleur: Color, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(48.dp)) { Icon(icone, translate(cleLibelle), tint = couleur) }
}

@Composable
private fun Carte(
    cleTitre: String? = null,
    fond: Color = MaterialTheme.colors.surface,
    contenu: @Composable ColumnScope.() -> Unit
) {
    Card(Modifier.fillMaxWidth(), backgroundColor = fond, elevation = 4.dp) {
        Column(Modifier.padding(AppSizes.paddingMedium)) {
            if (cleTitre != null) Text(
                text = translate(cleTitre),
                style = MaterialTheme.typography.subtitle1,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = AppSizes.paddingSmall)
            )
            contenu()
        }
    }
}

@Composable
private fun Aide(cle: String) {
    Text(
        text = translate(cle),
        style = MaterialTheme.typography.caption,
        color = couleurDiscrete(),
        modifier = Modifier.padding(top = AppSizes.paddingSmall)
    )
}

/** Issue d'un calcul : réussie ou non, et ce qu'il en dit. */
@Composable
private fun Apercu(resultat: RationAdjustmentResult) {
    Carte(fond = if (resultat.success) VetNutriColors.FondConforme else VetNutriColors.FondHorsLimites) {
        Text(
            text = translate(if (resultat.success) AnalNut.ADJUST_SUCCESS else AnalNut.ADJUST_FAIL),
            fontWeight = FontWeight.Bold,
            color = if (resultat.success) VetNutriColors.Conforme else VetNutriColors.HorsLimites
        )
        Text(resultat.message, Modifier.padding(top = AppSizes.paddingSmall))
    }
}

/** Seuil du référentiel visé pour un nutriment, parmi ceux qu'il fixe ; null s'il n'en vise aucun d'office. */
@Composable
private fun ChoixNiveau(
    nutriment: Nutrient,
    proposes: List<Reflevel>,
    niveau: Reflevel?,
    onChoix: (Reflevel) -> Unit
) {
    var ouvert by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(nutriment.translateEnum(), Modifier.weight(1f), style = MaterialTheme.typography.body2)
        Box {
            OutlinedButton(onClick = { ouvert = true }) {
                Text(niveau?.translateEnum() ?: translate(General.NOT_SPECIFIED))
            }
            MenuListe(ouvert, onFermer = { ouvert = false }) {
                proposes.forEach { propose ->
                    DropdownMenuItem(
                        onClick = {
                            onChoix(propose)
                            ouvert = false
                        }
                    ) { Text(propose.translateEnum()) }
                }
            }
        }
    }
}

/** Un aliment : le nutriment qu'il doit couvrir, s'il peut compléter l'énergie, et son verrou. */
@Composable
private fun RoleAliment(
    role: AlimentAdjustmentData,
    reference: ReferenceEv,
    onChange: (AlimentAdjustmentData) -> Unit
) {
    val aliment = role.alimentRation.aliment ?: return
    val proposes = remember(aliment, reference) { nutrimentsAjustables(aliment, reference).map { it.label } }
    val surface = MaterialTheme.colors.surface
    val texte = MaterialTheme.colors.onSurface
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = AppSizes.elevationSmall,
        backgroundColor = if (role.isLocked) surface.copy(alpha = 0.5f) else surface
    ) {
        Column(
            modifier = Modifier.padding(AppSizes.paddingSmall),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = aliment.nom ?: translate("commun.alimentInconnu"),
                    style = MaterialTheme.typography.subtitle2,
                    fontWeight = FontWeight.Bold,
                    color = if (role.isLocked) texte.copy(alpha = 0.5f) else texte
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = NutrientMain.ENERGIE.translateEnum(),
                            style = MaterialTheme.typography.caption,
                            color = texte.copy(alpha = 0.7f)
                        )
                        CaseACocher(
                            role.isEnergyAdjustable, { onChange(role.copy(isEnergyAdjustable = it)) },
                            Modifier.size(20.dp), enabled = !role.isLocked
                        )
                    }
                    IconButton(onClick = { onChange(role.copy(isLocked = !role.isLocked)) }, Modifier.size(24.dp)) {
                        Icon(
                            imageVector = if (role.isLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                            contentDescription = translate(if (role.isLocked) AnalNut.UNLOCK else AnalNut.LOCK),
                            tint = if (role.isLocked) Color.Gray else VetNutriColors.Primary
                        )
                    }
                }
            }
            Text(
                text = translate(AnalNut.CURRENT_QUANTITY, TextUtils.formatDecimal(role.alimentRation.quantite, 1)),
                style = MaterialTheme.typography.caption,
                color = texte.copy(alpha = 0.7f)
            )
            if (role.isLocked) Text(
                text = translate(AnalNut.LOCKED_NO_ADJUSTMENT),
                style = MaterialTheme.typography.caption,
                color = Color.Gray,
                modifier = Modifier.padding(vertical = 8.dp)
            ) else DropdownField(
                label = translate(AnalNut.TARGET_NUTRIENT),
                selectedValue = role.selectedNutrient,
                onValueChange = { onChange(role.copy(selectedNutrient = it)) },
                options = proposes,
                valueToString = ::libelleNutriment,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Nom traduit d'un nutriment désigné par son étiquette (« ENERGIE » → « Énergie »). */
private fun libelleNutriment(label: String): String =
    NutrientResolver.AllNutrientResolver(label)?.translateEnum() ?: label
