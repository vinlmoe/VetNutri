package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.ActionMenu
import fr.vetbrain.vetnutri_mp.Components.Bandeau
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampLigne
import fr.vetbrain.vetnutri_mp.Components.DialogueFormulaire
import fr.vetbrain.vetnutri_mp.Components.MenuActions
import fr.vetbrain.vetnutri_mp.Components.RetourSysteme
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.ParametresExploration
import fr.vetbrain.vetnutri_mp.Data.ParametresFabrication
import fr.vetbrain.vetnutri_mp.Data.ResultatFabrication
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.EtapeAtelier
import fr.vetbrain.vetnutri_mp.ViewModel.FabricationAlimentViewModel

/**
 * Fabrication d'un aliment complet : un accueil (type d'aliment à fabriquer, fabrications
 * enregistrées), puis un atelier en quatre étapes, animaux, matières premières, procédé et résultat.
 *
 * [exploration] : saisie de l'exploration multiration, dont les animaux et les aliments peuvent être
 * repris ; [onVersExploration] y ajoute l'aliment enregistré.
 */
@Composable
internal fun FabricationAlimentView(
    viewModel: FabricationAlimentViewModel,
    exploration: ParametresExploration?,
    onVersExploration: (AlimentEv) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) { viewModel.ouvrir() }
    val etape by viewModel.etape.collectAsState()
    when (val e = etape) {
        null -> AccueilFabrication(viewModel, onNavigateBack, modifier)
        else -> AtelierFabrication(viewModel, e, exploration, onVersExploration, modifier)
    }
}

/** L'atelier : en-tête, étapes, contenu de l'[etape] ouverte et barre pour avancer. */
@Composable
private fun AtelierFabrication(
    viewModel: FabricationAlimentViewModel,
    etape: EtapeAtelier,
    exploration: ParametresExploration?,
    onVersExploration: (AlimentEv) -> Unit,
    modifier: Modifier
) {
    val p by viewModel.parametres.collectAsState()
    val problemes = viewModel.problemesParEtape(p)
    RetourSysteme { viewModel.retourAccueil() }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val largeur = maxWidth
        val compact = largeur < AppSizes.breakpointCompact
        Column(Modifier.fillMaxSize()) {
            EnTeteAtelier(viewModel, p, compact)
            ParcoursAtelier(viewModel, p, etape, problemes, compact)
            MessagesFabrication(viewModel)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                key(etape) {
                    when (etape) {
                        EtapeAtelier.ANIMAUX -> EtapeAnimaux(viewModel, p, largeur)
                        EtapeAtelier.MATIERES -> EtapeMatieres(viewModel, p, exploration, largeur)
                        EtapeAtelier.PROCEDE -> EtapeProcede(viewModel, p, largeur)
                        EtapeAtelier.RESULTAT ->
                            ResultatsFabrication(viewModel, p, problemes, onVersExploration, largeur)
                    }
                }
            }
            if (etape != EtapeAtelier.RESULTAT) BarreAtelier(viewModel, etape, problemes[etape].orEmpty(), compact)
        }
    }
}

/** Erreur et confirmation, sous l'en-tête : visibles à chaque étape. */
@Composable
internal fun MessagesFabrication(viewModel: FabricationAlimentViewModel) {
    val erreur by viewModel.erreur.collectAsState()
    val message by viewModel.message.collectAsState()
    if (erreur == null && message == null) return
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        erreur?.let { Bandeau(it, MaterialTheme.colors.error, Icons.Default.Warning) { viewModel.effacerErreur() } }
        message?.let { Bandeau(it, VetNutriColors.Conforme, Icons.Default.CheckCircle) { viewModel.effacerMessage() } }
    }
}

/** Nom proposé à l'enregistrement : le type d'aliment et l'espèce. */
private fun nomPropose(viewModel: FabricationAlimentViewModel, p: ParametresFabrication): String = listOfNotNull(
    viewModel.procedeIntact(p.procede)?.let { translate("fabrication.procede.${it.name}") },
    p.animaux.espece.translateEnum()
).joinToString(", ")

/** Nom de la fabrication, état d'enregistrement et actions. */
@Composable
private fun EnTeteAtelier(viewModel: FabricationAlimentViewModel, p: ParametresFabrication, compact: Boolean) {
    val courante by viewModel.fabricationCourante.collectAsState()
    val modifiee by viewModel.modifiee.collectAsState()
    // null : fermé ; vrai : enregistrer sous un autre nom
    var nommer by remember { mutableStateOf<Boolean?>(null) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 2.dp)
    ) {
        IconButton(onClick = { viewModel.retourAccueil() }) {
            Icon(Icons.AutoMirrored.Default.ArrowBack, contentDescription = translate("commun.retour"))
        }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(
                courante?.nom ?: translate("fabrication.accueil.sansNom"),
                fontSize = if (compact) 18.sp else 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                translate(
                    when {
                        modifiee -> "fabrication.atelier.nonEnregistree"
                        courante == null -> "fabrication.atelier.jamaisEnregistree"
                        else -> "fabrication.atelier.enregistree"
                    }
                ),
                fontSize = 12.sp, color = if (modifiee) VetNutriColors.Avertissement else couleurDiscrete()
            )
        }
        BoutonEnregistrer(actif = modifiee || courante == null, compact) {
            courante?.let { viewModel.enregistrerFabrication(it.nom) } ?: run { nommer = false }
        }
        MenuActions(
            listOf(
                ActionMenu(
                    translate("fabrication.atelier.enregistrerSous"), Icons.Default.ContentCopy, { nommer = true },
                    active = courante != null
                ),
                ActionMenu(
                    translate("fabrication.atelier.autre"), Icons.Default.FolderOpen, { viewModel.retourAccueil() }
                )
            )
        )
    }
    nommer?.let { nouvelle ->
        DialogueNom(if (nouvelle) "" else nomPropose(viewModel, p), onDismiss = { nommer = null }) {
            viewModel.enregistrerFabrication(it, commeNouvelle = nouvelle)
            nommer = null
        }
    }
}

/** Enregistrer : une icône seule sur un petit écran. */
@Composable
private fun BoutonEnregistrer(actif: Boolean, compact: Boolean, onClick: () -> Unit) {
    if (compact) IconButton(onClick = onClick, enabled = actif) {
        Icon(
            Icons.Default.Save,
            contentDescription = translate("general.save"),
            tint = if (actif) VetNutriColors.Primary else couleurDiscrete()
        )
    }
    else OutlinedButton(onClick = onClick, enabled = actif) {
        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(translate("general.save"))
    }
}

/** Nom à donner à la fabrication, [propose] pour commencer. */
@Composable
private fun DialogueNom(propose: String, onDismiss: () -> Unit, onNom: (String) -> Unit) {
    var nom by remember { mutableStateOf(propose) }
    DialogueFormulaire(
        titre = translate("fabrication.enregistrerTitre"), confirmer = translate("general.save"),
        actif = nom.isNotBlank(), onFermer = onDismiss, onConfirmer = { onNom(nom) }
    ) {
        Text(translate("fabrication.enregistrerAide"), fontSize = 13.sp)
        ChampLigne("multiration.nom", nom) { nom = it }
    }
}

/** Les quatre étapes, toujours accessibles, avec ce qu'elles contiennent déjà ou ce qui leur manque. */
@Composable
private fun ParcoursAtelier(
    viewModel: FabricationAlimentViewModel,
    p: ParametresFabrication,
    etape: EtapeAtelier,
    problemes: Map<EtapeAtelier, List<String>>,
    compact: Boolean
) {
    val resultat by viewModel.resultat.collectAsState()
    val parametresDuResultat by viewModel.parametresDuResultat.collectAsState()
    val temperatures = remember(p.procede) { viewModel.temperaturesEtapes(p.procede) }
    val aJour = resultat?.takeIf { parametresDuResultat == p }

    Row(Modifier.fillMaxWidth().padding(horizontal = if (compact) 0.dp else 16.dp).padding(bottom = 10.dp)) {
        EtapeAtelier.entries.forEach { e ->
            val manque = problemes[e].orEmpty().isNotEmpty()
            OngletEtape(
                e,
                courante = e == etape,
                prete = !manque && (e != EtapeAtelier.RESULTAT || aJour != null),
                manque = manque,
                resume = if (compact) null else resumeEtape(e, p, temperatures, aJour),
                Modifier.weight(1f).selectable(selected = e == etape, role = Role.Tab) { viewModel.allerA(e) }
            )
        }
    }
}

/** Ce que contient une étape, en quelques mots ; [aJour] : résultat du calcul des paramètres affichés. */
private fun resumeEtape(
    e: EtapeAtelier,
    p: ParametresFabrication,
    temperatures: List<Double>,
    aJour: ResultatFabrication?
): String = when (e) {
    EtapeAtelier.ANIMAUX -> translate(
        if (p.animaux.referenceIds.size == 1) "fabrication.resume.unReferentiel" else "fabrication.resume.referentiels",
        p.animaux.espece.translateEnum(), p.animaux.referenceIds.size.toString()
    )
    EtapeAtelier.MATIERES -> translate(
        if (p.matieres.size == 1) "fabrication.resume.uneMatiere" else "fabrication.resume.matieres",
        p.matieres.size.toString()
    )
    EtapeAtelier.PROCEDE -> translate(
        "fabrication.resume.procede",
        p.procede.etapes.size.toString(), temperatures.maxOrNull()?.let { nombreCourt(it, 0) } ?: "?"
    )
    EtapeAtelier.RESULTAT ->
        if (aJour == null) translate("fabrication.resume.aCalculer")
        else translate(
            "fabrication.resume.seuils",
            aJour.seuils.count { it.respecte }.toString(), aJour.seuils.size.toString()
        )
}

/** Une étape du parcours ; [resume] null (petit écran) : la pastille et un titre court seulement. */
@Composable
private fun OngletEtape(
    e: EtapeAtelier,
    courante: Boolean,
    prete: Boolean,
    manque: Boolean,
    resume: String?,
    modifier: Modifier
) {
    val titre = translate("fabrication.atelier.${e.name}")
    val graisse = if (courante) FontWeight.Bold else FontWeight.Normal
    Column(modifier) {
        if (resume == null) Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
        ) {
            PastilleEtape(e.ordinal + 1, courante, prete, manque)
            Text(
                if (e == EtapeAtelier.MATIERES) translate("fabrication.atelier.MATIERES.court") else titre,
                fontSize = 12.sp, fontWeight = graisse, maxLines = 1, softWrap = false
            )
        }
        else Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(8.dp)) {
            PastilleEtape(e.ordinal + 1, courante, prete, manque)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(titre, fontSize = 15.sp, fontWeight = graisse, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (manque) translate("fabrication.resume.aCompleter") else resume,
                    fontSize = 12.sp, color = if (manque) VetNutriColors.Avertissement else couleurDiscrete(),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        val trait = if (courante) VetNutriColors.Primary else VetNutriColors.Filet
        Box(Modifier.fillMaxWidth().height(3.dp).background(trait))
    }
}

/** Numéro de l'étape, coche quand elle est prête ; le contour ambré dit qu'il manque quelque chose. */
@Composable
private fun PastilleEtape(numero: Int, courante: Boolean, prete: Boolean, manque: Boolean) {
    val couleur = when {
        courante -> VetNutriColors.Primary
        prete -> VetNutriColors.PrimaryVariant
        manque -> VetNutriColors.Avertissement
        else -> couleurDiscrete()
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(26.dp).clip(CircleShape)
            .background(if (courante) couleur else Color.Transparent)
            .border(1.5.dp, couleur, CircleShape)
    ) {
        if (prete && !courante)
            Icon(Icons.Default.Check, contentDescription = null, tint = couleur, modifier = Modifier.size(16.dp))
        else Text(
            numero.toString(),
            color = if (courante) VetNutriColors.OnPrimary else couleur, fontSize = 13.sp, fontWeight = FontWeight.Bold
        )
    }
}

/**
 * Avancer, revenir, et ce qui manque à l'étape affichée. Rien n'est bloqué : on peut remplir dans
 * l'ordre voulu.
 */
@Composable
private fun BarreAtelier(
    viewModel: FabricationAlimentViewModel,
    etape: EtapeAtelier,
    manques: List<String>,
    compact: Boolean
) {
    val suivante = EtapeAtelier.entries[etape.ordinal + 1]
    Surface(elevation = 6.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = if (compact) 8.dp else 16.dp, vertical = 8.dp)) {
            if (compact) manques.firstOrNull()?.let {
                LigneEtat(Icons.Default.Warning, it, VetNutriColors.Avertissement)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (etape.ordinal > 0) TextButton(
                    onClick = { viewModel.allerA(EtapeAtelier.entries[etape.ordinal - 1]) },
                    modifier = Modifier.height(48.dp)
                ) { Text(translate("fabrication.atelier.precedent")) }
                Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    if (!compact) Column {
                        manques.forEach { LigneEtat(Icons.Default.Warning, it, VetNutriColors.Avertissement) }
                    }
                }
                BoutonPrincipal(onClick = { viewModel.allerA(suivante) }, modifier = Modifier.height(48.dp)) {
                    if (suivante == EtapeAtelier.RESULTAT) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(translate("fabrication.calculer"))
                    } else Text(translate("fabrication.atelier.suivant.${suivante.name}"))
                }
            }
        }
    }
}
