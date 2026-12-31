package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.CibleExploration
import fr.vetbrain.vetnutri_mp.Data.FoodSearchFilters
import fr.vetbrain.vetnutri_mp.Data.ParametresExploration
import fr.vetbrain.vetnutri_mp.Data.RoleExploration
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.View.Components.FoodSearchComponent
import fr.vetbrain.vetnutri_mp.View.Components.FoodSearchConfig
import fr.vetbrain.vetnutri_mp.View.Components.FoodSearchLayout
import fr.vetbrain.vetnutri_mp.ViewModel.MultiRationViewModel

private val NIVEAUX_CIBLES = listOf(Reflevel.OPTIMIN, Reflevel.MIN, Reflevel.OPTIMAX, Reflevel.MAX)

/** Listes d'aliments de l'exploration, une carte par rôle, une seule dépliée à la fois. */
@Composable
internal fun OngletIngredients(viewModel: MultiRationViewModel, p: ParametresExploration) {
    var roleAjout by remember { mutableStateOf<RoleExploration?>(null) }
    var deplie by remember { mutableStateOf<RoleExploration?>(RoleExploration.PROTEINES) }

    Aide(translate("multiration.combinaisonAide"))
    RoleExploration.ordonner(p.listes).forEachIndexed { i, role ->
        CarteRole(viewModel, p, role, i + 1, ouvert = deplie == role, onAjouter = { roleAjout = role }) {
            deplie = if (deplie == role) null else role
        }
    }
    OutlinedButton(onClick = { deplie = viewModel.ajouterListe() }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(translate("multiration.ajouterListe"), fontSize = 12.sp)
    }

    roleAjout?.let { role ->
        val aliments by viewModel.aliments.collectAsState(initial = emptyList())
        DialogueChoixAliments(
            titre = translate("multiration.ajouterAlimentsRole", role.libelle),
            aliments = aliments,
            espece = p.espece,
            choisis = p.listes[role].orEmpty(),
            onAjouter = { viewModel.ajouterAliment(role, it) },
            onRetirer = { viewModel.retirerAliment(role, it.uuid) },
            onDismiss = { roleAjout = null }
        )
    }
}

/** Un rôle : ses aliments en bref, puis, dépliés, aliments, cible et arrondi ; cadre rouge si la liste manque. */
@Composable
private fun CarteRole(
    viewModel: MultiRationViewModel,
    p: ParametresExploration,
    role: RoleExploration,
    numero: Int,
    ouvert: Boolean,
    onAjouter: () -> Unit,
    onBasculer: () -> Unit
) {
    val liste = p.listes[role].orEmpty()
    val cible = p.cibles[role] ?: CibleExploration(role.nutrimentParDefaut)
    val ignore = !role.estEnergie && cible.nutriment.label in p.besoinsIgnores
    val vide = liste.isEmpty() && !ignore

    CarteFilet(valable = !vide) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onBasculer).padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NumeroEtape(numero, if (ignore) GrisNonEvaluable else VetNutriColors.Primary)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(
                        if (role.supplementaire) nomTraduitNutriment(cible.nutriment) else role.libelle,
                        fontWeight = FontWeight.Bold, fontSize = 14.sp
                    )
                    Text(
                        when {
                            ignore -> translate("multiration.besoinIgnore")
                            liste.isEmpty() -> translate("commun.vide")
                            else -> liste.joinToString(", ") { it.nom ?: it.uuid }
                        },
                        fontSize = 11.sp,
                        color = if (vide) MaterialTheme.colors.error else couleurDiscrete(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (liste.isNotEmpty()) Text(
                    liste.size.toString(),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = VetNutriColors.PrimaryVariant,
                    modifier = Modifier
                        .background(VetNutriColors.Primary.copy(alpha = 0.1f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
                IconeDepli(ouvert)
            }
            if (ouvert) {
                Divider()
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AlimentsDuRole(viewModel, role, liste, onAjouter)
                    CibleDuRole(viewModel, role, cible)
                    if (p.arrondir) ArrondiDuRole(viewModel, p, role)
                    if (role.supplementaire) PetitBouton(
                        translate("multiration.supprimerListe"), couleur = MaterialTheme.colors.error
                    ) { viewModel.retirerListe(role) }
                }
            }
        }
    }
}

@Composable
private fun AlimentsDuRole(
    viewModel: MultiRationViewModel,
    role: RoleExploration,
    liste: List<AlimentEv>,
    onAjouter: () -> Unit
) {
    if (liste.isNotEmpty()) PucesAliments(liste) { viewModel.retirerAliment(role, it.uuid) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = onAjouter, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(translate("multiration.ajouterAliments"), fontSize = 12.sp)
        }
        Spacer(Modifier.weight(1f))
        if (liste.isNotEmpty())
            PetitBouton(translate("multiration.viderListe"), couleur = couleurDiscrete()) { viewModel.viderListe(role) }
    }
}

/** Nutriment visé par la liste, niveau du référentiel à atteindre et facteur ; l'énergie complète la ration. */
@Composable
private fun CibleDuRole(viewModel: MultiRationViewModel, role: RoleExploration, cible: CibleExploration) {
    if (role.estEnergie) Aide(translate("multiration.energieAide"))
    else {
        Text(translate("multiration.cibleTitre"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        if (role == RoleExploration.FIBRES || role.supplementaire) {
            val nutriments = remember(role) {
                if (role == RoleExploration.FIBRES) RoleExploration.nutrimentsFibres
                else NutrientResolver.getAllNutrientLabels().mapNotNull(NutrientResolver::AllNutrientResolver)
                    .filter { it != NutrientMain.ENERGIE }.sortedBy { nomTraduitNutriment(it) }
            }
            DropdownField(
                label = translate("multiration.nutrimentCible"),
                selectedValue = cible.nutriment,
                options = nutriments,
                onValueChange = { viewModel.modifierNutrimentCible(role, it) },
                valueToString = { nomTraduitNutriment(it) },
                modifier = Modifier.fillMaxWidth()
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            DropdownField(
                label = translate("multiration.cibleNiveau"),
                selectedValue = cible.niveau,
                options = NIVEAUX_CIBLES,
                onValueChange = { viewModel.modifierNiveauCible(role, it) },
                valueToString = { translate("multiration.niveau.${it.name}") },
                height = 56.dp,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f)
            )
            ChampDecimal(
                translate("multiration.facteur"), cible.facteur, cle = cible.nutriment.label,
                onValide = { viewModel.modifierFacteurCible(role, it) }, modifier = Modifier.width(96.dp)
            )
        }
        if (role == RoleExploration.FIBRES) Aide(translate("multiration.celluloseAide"))
    }
    if (role.aPetitesDoses) Aide(translate("multiration.selAide"))
}

/** Pas d'arrondi et dose minimale propres à la liste. */
@Composable
private fun ArrondiDuRole(viewModel: MultiRationViewModel, p: ParametresExploration, role: RoleExploration) {
    Text(translate("multiration.arrondiTitre"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ChampDecimal(
            translate("multiration.pasManuel"), p.pasArrondiManuel[role] ?: 0.0, cle = role,
            onValide = { viewModel.modifierPasArrondi(role, it) }, modifier = Modifier.weight(1f)
        )
        ChampDecimal(
            translate("multiration.doseMinimale"), p.doseMinimale[role] ?: role.doseParDefaut, cle = role,
            onValide = { viewModel.modifierDoseMinimale(role, it) }, modifier = Modifier.weight(1f)
        )
    }
    Aide(translate("multiration.pasManuelAide"))
}

/** Aliments choisis, chacun avec une croix pour le retirer. */
@Composable
private fun PucesAliments(aliments: List<AlimentEv>, onRetirer: (AlimentEv) -> Unit) =
    FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
        aliments.forEach { aliment ->
            Row(
                Modifier.background(VetNutriColors.Primary.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                    .padding(start = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    aliment.nom ?: aliment.uuid, Modifier.widthIn(max = 240.dp), fontSize = 12.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(onClick = { onRetirer(aliment) }, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Default.Close, translate("commun.retirer"), Modifier.size(14.dp))
                }
            }
        }
    }

/** Recherche d'aliments : chaque clic ajoute, les aliments choisis restent visibles en tête. */
@Composable
internal fun DialogueChoixAliments(
    titre: String,
    aliments: List<AlimentEv>,
    espece: Espece?,
    choisis: List<AlimentEv>,
    onAjouter: (AlimentEv) -> Unit,
    onRetirer: (AlimentEv) -> Unit,
    onDismiss: () -> Unit
) {
    // Aliments de l'espèce explorée par défaut (modifiable dans les filtres du composant)
    var filtres by remember { mutableStateOf(FoodSearchFilters(selectedEspece = espece)) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(Modifier.fillMaxWidth(0.9f).fillMaxHeight(0.88f), elevation = 8.dp) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(titre, Modifier.weight(1f), style = MaterialTheme.typography.h6)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = translate("general.close"))
                    }
                }
                Aide(translate("multiration.cliquerAjoute", choisis.size.toString()))
                if (choisis.isNotEmpty()) Box(
                    Modifier.heightIn(max = 96.dp).verticalScroll(rememberScrollState()).padding(vertical = 6.dp)
                ) { PucesAliments(choisis, onRetirer) }
                Spacer(Modifier.height(8.dp))
                FoodSearchComponent(
                    foods = aliments,
                    filters = filtres,
                    onFiltersChange = { filtres = it },
                    config = FoodSearchConfig(
                        layout = FoodSearchLayout.VERTICAL,
                        onFoodSelected = onAjouter,
                        isLoading = aliments.isEmpty()
                    ),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    BoutonPrincipal(translate("multiration.terminer"), onClick = onDismiss)
                }
            }
        }
    }
}
