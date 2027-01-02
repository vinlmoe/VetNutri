package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.LocalTextStyle
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.BandeauxStatutEspeces
import fr.vetbrain.vetnutri_mp.Components.CaseACocher
import fr.vetbrain.vetnutri_mp.Components.ChampActivite
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Data.ParametresExploration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.formaterQuantite
import fr.vetbrain.vetnutri_mp.Data.grilleExploration
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Data.nutrimentsAvecSeuil
import fr.vetbrain.vetnutri_mp.Data.texteBesoinsSansAnimal
import fr.vetbrain.vetnutri_mp.Data.texteVariablesManquantes
import fr.vetbrain.vetnutri_mp.Data.variablesDemandees
import fr.vetbrain.vetnutri_mp.Data.variablesSupplementaires
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.nomAvecStatut
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.Recherche

/** Espèce, référentiels et grille poids × K : commun à l'exploration des rations et à la fabrication. */
@Composable
internal fun EditeurAnimaux(
    p: ParametresExploration,
    toutes: List<ReferenceEv>,
    onEspece: (Espece) -> Unit,
    onModifier: ((ParametresExploration) -> ParametresExploration) -> Unit
) {
    val especes = remember(toutes) {
        toutes.map { it.espece }.distinct().filter { it != Espece.INCONNUE }
            .sortedWith(compareBy({ it.statut }, { it.categorie }))
    }
    val references = remember(toutes, p.espece) { toutes.filter { it.espece.memeEspece(p.espece) } }

    TitreSection(translate("animal.species"))
    DropdownField(
        label = translate("animal.species"),
        selectedValue = p.espece,
        options = especes.ifEmpty { listOf(p.espece) },
        onValueChange = onEspece,
        valueToString = { it.nomAvecStatut() },
        modifier = Modifier.fillMaxWidth()
    )
    BandeauxStatutEspeces(listOf(p.espece))

    TitreSection(
        translate("multiration.referentielsGeneraux", p.espece.translateEnum()),
        aide = translate("multiration.referentielsAide")
    ) { TexteGris(translate("multiration.nbSelectionnes", "${p.referenceIds.size}", "${references.size}")) }
    ChoixReferentiels(references, p.referenceIds, enChargement = toutes.isEmpty()) { choisis ->
        onModifier { it.copy(referenceIds = choisis(it.referenceIds)) }
    }

    val (poids, k) = remember(p) { grilleExploration(p) }
    TitreSection(translate("multiration.grilleTitre"), aide = translate("multiration.besoinTotalAide"))
    LigneGrille(
        translate("multiration.poidsKg"), p.poidsDe, p.poidsA, p.poidsPas, poids, " kg",
        { v -> onModifier { it.copy(poidsDe = v) } },
        { v -> onModifier { it.copy(poidsA = v) } },
        { v -> onModifier { it.copy(poidsPas = v) } },
        translate("multiration.probleme.poids")
    )
    LigneGrille(
        translate("multiration.coefficientK"), p.kDe, p.kA, p.kPas, k, "",
        { v -> onModifier { it.copy(kDe = v) } },
        { v -> onModifier { it.copy(kA = v) } },
        { v -> onModifier { it.copy(kPas = v) } },
        translate("multiration.probleme.k")
    )

    val demandees = remember(references, p.referenceIds) { p.variablesDemandees(references) }
    if (demandees.isEmpty()) return
    TitreSection(translate("multiration.variables"), aide = translate("multiration.variablesAide"))
    demandees.forEach { v ->
        val changer = { valeur: Double? ->
            onModifier {
                it.copy(variables = if (valeur == null) it.variables - v.label else it.variables + (v.label to valeur))
            }
        }
        if (v == VariableKind.Activity)
            ChampActivite(nomVariable(v), p.variables[v.label], changer, Modifier.fillMaxWidth())
        else ChampVariable(nomVariable(v), p.variables[v.label], changer)
    }
    remember(p, references) { p.texteVariablesManquantes(references) }?.let {
        Text(it, fontSize = 11.sp, color = MaterialTheme.colors.error)
    }
}

/** Référentiels à cocher, à filtrer par leur nom ; [onChoisir] reçoit comment passer des choix actuels aux nouveaux. */
@Composable
private fun ChoixReferentiels(
    references: List<ReferenceEv>,
    choisis: Set<String>,
    enChargement: Boolean,
    onChoisir: ((Set<String>) -> Set<String>) -> Unit
) {
    var filtre by remember { mutableStateOf("") }
    val visibles = remember(references, choisis, filtre) {
        references.filter { filtre.isBlank() || it.uuid in choisis || Recherche.correspond(filtre, it.nom) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        ChampTexte(
            value = filtre,
            onValueChange = { filtre = it },
            placeholder = { Text(translate("multiration.filtrer"), fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            singleLine = true,
            textStyle = LocalTextStyle.current.copy(fontSize = 13.sp),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
        )
        PetitBouton(translate("multiration.tout"), actif = references.isNotEmpty()) {
            onChoisir { references.map { it.uuid }.toSet() }
        }
        PetitBouton(translate("commun.aucun"), actif = choisis.isNotEmpty()) { onChoisir { emptySet() } }
    }
    Column(
        Modifier.fillMaxWidth()
            .heightIn(max = 280.dp)
            .border(1.dp, VetNutriColors.Filet, RoundedCornerShape(6.dp))
            .verticalScroll(rememberScrollState())
            .padding(vertical = 2.dp)
    ) {
        visibles.forEach { ref ->
            val coche = ref.uuid in choisis
            val basculer = { onChoisir { if (ref.uuid in it) it - ref.uuid else it + ref.uuid } }
            Row(
                Modifier.fillMaxWidth()
                    .background(if (coche) VetNutriColors.Primary.copy(alpha = 0.07f) else Color.Transparent)
                    .clickable(onClick = basculer)
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CaseACocher(coche, { basculer() })
                Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                    Text(ref.nom, fontSize = 13.sp)
                    TexteGris(ref.stadePhysio.translateEnum(), taille = 11.sp)
                }
            }
        }
        val message = when {
            enChargement -> "multiration.chargementReferentiels"
            references.isEmpty() -> "multiration.aucunReferentiel"
            visibles.isEmpty() -> "multiration.aucunResultatFiltre"
            else -> null
        }
        if (message != null) TexteGris(translate(message), Modifier.padding(12.dp))
    }
}

/** Une dimension de la grille (de, à, pas) et l'aperçu des [valeurs] obtenues, ou l'[erreur] si elle est illisible. */
@Composable
private fun LigneGrille(
    titre: String,
    de: String,
    a: String,
    pas: String,
    valeurs: List<Double>?,
    unite: String,
    onDe: (String) -> Unit,
    onA: (String) -> Unit,
    onPas: (String) -> Unit,
    erreur: String
) {
    Column(Modifier.fillMaxWidth()) {
        Text(titre, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ChampNombre(translate("multiration.de"), de, onDe, Modifier.weight(1f))
            ChampNombre(translate("multiration.a"), a, onA, Modifier.weight(1f))
            ChampNombre(translate("multiration.pas"), pas, onPas, Modifier.weight(1f))
        }
        Spacer(Modifier.height(4.dp))
        if (valeurs == null) Text(erreur, fontSize = 11.sp, color = MaterialTheme.colors.error)
        else FlowRow(mainAxisSpacing = 4.dp, crossAxisSpacing = 4.dp) {
            // Grille longue : ses extrémités suffisent
            val abregee = valeurs.size > 10
            (if (abregee) valeurs.take(5) else valeurs).forEach { Facteur(formaterQuantite(it) + unite) }
            if (abregee) {
                Signe("… (${valeurs.size})")
                valeurs.takeLast(3).forEach { Facteur(formaterQuantite(it) + unite) }
            }
        }
    }
}

/** Besoins pris en compte, parmi les nutriments des référentiels cochés (et [autres]). */
@Composable
internal fun EditeurBesoins(
    p: ParametresExploration,
    references: List<ReferenceEv>,
    autres: List<Nutrient> = emptyList(),
    onModifier: ((ParametresExploration) -> ParametresExploration) -> Unit
) {
    val cochees = remember(references, p.referenceIds) { references.filter { it.uuid in p.referenceIds } }
    val besoins = remember(cochees, autres, p.besoinsIgnores) {
        (cochees.flatMap(::nutrimentsAvecSeuil) + autres +
            p.besoinsIgnores.mapNotNull(NutrientResolver::AllNutrientResolver))
            .filter { it != NutrientMain.ENERGIE }
            .distinctBy { it.label }
            .sortedBy { nomTraduitNutriment(it) }
    }
    val sansAnimal = remember(cochees, p.variables) {
        texteBesoinsSansAnimal(cochees, variablesSupplementaires(p.variables))
    }

    TitreSection(translate("multiration.besoins"), aide = translate("multiration.besoinsAide")) {
        val retenus = besoins.count { it.label !in p.besoinsIgnores }
        if (besoins.isNotEmpty())
            TexteGris(translate("multiration.nbSelectionnes", "$retenus", "${besoins.size}"))
    }
    if (sansAnimal != null) LigneEtat(
        Icons.Default.Warning, "$sansAnimal ${translate("besoins.nonCalcules.seuilFixe")}", MaterialTheme.colors.error
    )
    if (besoins.isEmpty()) TexteGris(translate("multiration.besoinsSansReferentiel"))
    else FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
        besoins.forEach { n ->
            val actif = n.label !in p.besoinsIgnores
            PuceBascule(nomTraduitNutriment(n), actif) {
                onModifier {
                    it.copy(besoinsIgnores = if (actif) it.besoinsIgnores + n.label else it.besoinsIgnores - n.label)
                }
            }
        }
    }
}
