package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.QuestionAnswer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.AccesPublics.codeLisible
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.EcouterRetourSysteme
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.LocalPileRetour
import fr.vetbrain.vetnutri_mp.Components.PileRetour
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Components.UserErrorDialog
import fr.vetbrain.vetnutri_mp.Examens.CasDEpreuve
import fr.vetbrain.vetnutri_mp.Examens.CopieCorrigee
import fr.vetbrain.vetnutri_mp.Examens.Epreuve
import fr.vetbrain.vetnutri_mp.Examens.IdentiteAConfirmer
import fr.vetbrain.vetnutri_mp.Examens.codeDExamen
import fr.vetbrain.vetnutri_mp.LocalModeEnLigne
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Theme.VetNutriTheme
import fr.vetbrain.vetnutri_mp.Utils.AvertissementFermeture
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.Utils.ouNullSiVide
import fr.vetbrain.vetnutri_mp.ViewModel.EcranEpreuve
import fr.vetbrain.vetnutri_mp.ViewModel.Enregistrement
import fr.vetbrain.vetnutri_mp.ViewModel.EpreuveViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.ModelesDeFiche
import fr.vetbrain.vetnutri_mp.ViewModel.PhaseEpreuve
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** En dessous, le temps restant se voit en rouge, seconde par seconde. */
private val FIN_PROCHE = 5.minutes

/** Serveur : `ExamSessions::NOM_MAX`. */
private const val NOM_ETUDIANT_MAX = 200

private val LARGEUR_ENONCE_MIN = 340.dp
private val LARGEUR_ENONCE_MAX = 480.dp

/**
 * Racine de la page d'un étudiant en épreuve, sans compte, montée À LA PLACE de l'application : ni session, ni
 * espace, ni autre fiche que sa copie.
 */
@Composable
fun AppEpreuve(creer: () -> EpreuveViewModel, codeInitial: String?, onQuitter: () -> Unit) {
    val pile = remember { PileRetour() }
    EcouterRetourSysteme(pile.taille) { pile.revenir() }
    CompositionLocalProvider(LocalPileRetour provides pile, LocalModeEnLigne provides true) {
        VetNutriTheme {
            val viewModel = rememberViewModel { creer() }
            val ecran by viewModel.ecran.collectAsState()
            LaunchedEffect(viewModel) { viewModel.reprendre() }
            val compose = ecran.phase == PhaseEpreuve.COMPOSITION || ecran.phase == PhaseEpreuve.REMISE
            DisposableEffect(compose) {
                AvertissementFermeture.actif = compose
                onDispose { AvertissementFermeture.actif = false }
            }
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colors.background) {
                val fiche = ecran.fiche
                val epreuve = ecran.epreuve
                val cas = ecran.cas
                when {
                    ecran.phase == PhaseEpreuve.ENTREE && ecran.aConfirmer != null && !ecran.aReprendre ->
                        ConfirmationDuNom(viewModel, ecran, ecran.aConfirmer!!)
                    ecran.phase == PhaseEpreuve.ENTREE -> EntreeEpreuve(viewModel, ecran, codeInitial, onQuitter)
                    ecran.phase == PhaseEpreuve.COMPOSITION && fiche != null && epreuve != null && cas != null ->
                        Composition(viewModel, ecran, epreuve, cas, fiche)
                    ecran.corrigee != null && fiche != null ->
                        Relecture(ecran.corrigee!!, ecran.courant, viewModel::choisirLeCas, fiche, onQuitter)
                    ecran.phase == PhaseEpreuve.REMISE -> Remise(viewModel, ecran)
                    else -> EpreuveFinie(ecran, onQuitter)
                }
            }
            UserErrorDialog()
        }
    }
}

/** Code de la session et identifiant de l'étudiant. */
@Composable
private fun EntreeEpreuve(
    viewModel: EpreuveViewModel, ecran: EcranEpreuve, codeInitial: String?, onQuitter: () -> Unit
) {
    var code by remember { mutableStateOf((viewModel.codeDeSession ?: codeInitial)?.let { c -> codeDExamen(c)?.let(::codeLisible) ?: c }.orEmpty()) }
    var identifiant by remember { mutableStateOf("") }
    // Relire sa copie corrigée : un code personnel, sans identifiant
    var relecture by remember { mutableStateOf(false) }
    val pret = code.isNotBlank() && (relecture || identifiant.isNotBlank()) && !ecran.chargement
    val entrer = { if (pret) { if (relecture) viewModel.relire(code) else viewModel.entrer(code, identifiant) } }
    PageVisiteur(translate(if (relecture) "epreuve.relecture" else "epreuve.titre")) {
        if (ecran.aReprendre) Text(translate("epreuve.interrompue"), style = MaterialTheme.typography.body2)
        else {
            Text(translate(if (relecture) "epreuve.relecture.intro" else "epreuve.intro"), style = MaterialTheme.typography.body2)
            ChampTexte(
                value = code, onValueChange = { code = it.take(200) }, singleLine = true,
                label = { Text(translate(if (relecture) "epreuve.relecture.code" else "epreuve.code")) },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = if (relecture) ImeAction.Go else ImeAction.Next),
                keyboardActions = KeyboardActions(onGo = { entrer() })
            )
            if (!relecture) ChampTexte(
                value = identifiant, onValueChange = { identifiant = it.take(64) }, singleLine = true,
                label = { Text(translate("epreuve.identifiant")) }, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { entrer() })
            )
        }
        ecran.erreur?.let { Text(it, color = VetNutriColors.Error) }
        if (!relecture) ecran.identifiantRefuse?.let {
            Text(translate("epreuve.confirmer.refuse", it), color = VetNutriColors.Avertissement)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            if (ecran.aReprendre)
                BoutonPrincipal(translate("epreuve.reprendre"), enabled = !ecran.chargement) { viewModel.reprendre() }
            else {
                BoutonPrincipal(
                    translate(if (relecture) "epreuve.relecture.ouvrir" else "epreuve.continuer"), enabled = pret
                ) { entrer() }
                TextButton(onClick = onQuitter, enabled = !ecran.chargement) { Text(translate("tp.visite.connexion")) }
            }
            if (ecran.chargement) CircularProgressIndicator(Modifier.size(24.dp), color = VetNutriColors.Primary)
        }
        if (ecran.chargement) {
            if (relecture || ecran.aReprendre) TexteDiscret(translate("epreuve.chargement"))
        } else if (!ecran.aReprendre) TextButton(onClick = {
            relecture = !relecture
            code = ""
            viewModel.effacerErreur()
        }) { Text(translate(if (relecture) "epreuve.titre" else "epreuve.relecture")) }
    }
}

/** Le nom trouvé pour l'identifiant : l'étudiant le confirme et s'engage à ne pas tricher, d'un même geste. */
@Composable
private fun ConfirmationDuNom(viewModel: EpreuveViewModel, ecran: EcranEpreuve, identite: IdentiteAConfirmer) =
    PageVisiteur(identite.title) {
        var engage by remember { mutableStateOf(false) }
        // Nom réécrit ; null : celui de la liste convient
        var corrige by remember { mutableStateOf<String?>(null) }
        val qui = (corrige ?: identite.name)?.trim()?.ouNullSiVide() ?: identite.identifier
        val pret = engage && corrige?.isBlank() != true && !ecran.chargement
        Text(translate("epreuve.confirmer.intro"), style = MaterialTheme.typography.body2)
        Column {
            Text(
                qui, style = MaterialTheme.typography.h4, fontWeight = FontWeight.Bold,
                color = VetNutriColors.PrimaryVariant
            )
            TexteDiscret("${translate("epreuve.identifiant")}${deuxPoints()} ${identite.identifier}")
            if (identite.name == null) TexteDiscret(translate("epreuve.confirmer.sansNom"))
        }
        identite.remainingSeconds?.let {
            Text(
                translate(
                    if (identite.started) "epreuve.confirmer.tempsCourt" else "epreuve.confirmer.temps",
                    dureeLisible(it.seconds)
                ),
                style = MaterialTheme.typography.body1, fontWeight = FontWeight.Medium
            )
        }
        corrige?.let { nom ->
            ChampTexte(
                value = nom, singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !ecran.chargement,
                // L'engagement porte sur le nom : il se reprend s'il change
                onValueChange = {
                    corrige = it.take(NOM_ETUDIANT_MAX)
                    engage = false
                },
                label = { Text(translate("epreuve.confirmer.nom")) }
            )
            TexteDiscret(translate("epreuve.confirmer.corriger.aide"))
        }
        LigneACocher(
            translate("epreuve.confirmer.engagement", qui), engage, { engage = it }, Modifier.fillMaxWidth(),
            enabled = !ecran.chargement
        )
        ecran.erreur?.let { Text(it, color = VetNutriColors.Error) }
        FlowRow(mainAxisSpacing = AppSizes.paddingSmall, crossAxisSpacing = 4.dp) {
            BoutonPrincipal(
                translate(if (identite.started) "epreuve.reprendre" else "epreuve.commencer"), enabled = pret
            ) { viewModel.confirmer(corrige) }
            if (corrige == null) TextButton(onClick = {
                corrige = identite.name.orEmpty()
                engage = false
            }, enabled = !ecran.chargement) { Text(translate("epreuve.confirmer.corriger")) }
            TextButton(onClick = viewModel::refuserIdentite, enabled = !ecran.chargement) {
                Text(translate("epreuve.confirmer.pasMoi"))
            }
            if (ecran.chargement) CircularProgressIndicator(Modifier.size(24.dp), color = VetNutriColors.Primary)
        }
        if (ecran.chargement) TexteDiscret(translate("epreuve.chargement"))
    }

/** La copie : la fiche animal de l'application, avec les questions dans son menu, sous le bandeau de l'épreuve. */
@Composable
private fun Composition(
    viewModel: EpreuveViewModel, ecran: EcranEpreuve, epreuve: Epreuve, cas: CasDEpreuve, fiche: ModelesDeFiche
) {
    // Ce qui manque à la copie ; null : rien à confirmer
    var manques by remember { mutableStateOf<List<String>?>(null) }
    val scope = rememberCoroutineScope()
    val confirmer: () -> Unit = { scope.launch { manques = viewModel.manques() } }
    val valider = cas.aValider
    val faites = cas.questions.count { ecran.reponses[it.id]?.vide == false }
    val questions = if (cas.questions.isEmpty()) null else OngletQuestions(
        translate("epreuve.questions.avancement", faites.toString(), cas.questions.size.toString()),
        Icons.Default.QuestionAnswer
    ) { PanneauQuestions(cas, ecran.reponses, viewModel::repondre, it) }
    val textes = textesDeLEpreuve(epreuve, cas)
    // Ouverts d'office : c'est la première chose à lire
    var ouverts by remember { mutableStateOf(true) }
    val defilement = key(ecran.courant) { rememberScrollState() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // À côté seulement si la fiche garde son menu : elle ne change pas de forme quand on les masque
        val place = maxWidth - AppSizes.breakpointWideScreen - 1.dp
        val aCote = place >= LARGEUR_ENONCE_MIN
        val hauteurAuDessus = maxHeight * 0.4f
        val montres = ouverts && textes.isNotEmpty()
        Column(Modifier.fillMaxSize()) {
            BandeauEpreuve(
                viewModel, ecran, epreuve, cas, ouverts.takeIf { textes.isNotEmpty() }, { ouverts = !ouverts }, confirmer
            )
            if (epreuve.cases.size > 1) ChoixDuCas(
                epreuve.cases.mapIndexed { i, c ->
                    val nom = translate("epreuve.cas.numero", (i + 1).toString())
                    if (c.valide) "$nom · ${translate("epreuve.cas.valide.court")}" else nom
                },
                ecran.courant, viewModel::choisirLeCas
            )
            if (montres && !aCote) TextesDeLEpreuve(
                textes, defilement,
                Modifier.fillMaxWidth().background(VetNutriColors.Primary.copy(alpha = 0.10f))
                    .heightIn(max = hauteurAuDessus)
            )
            Row(Modifier.weight(1f)) {
                // Chaque cas a sa fiche : rien de l'écran de l'un ne passe à l'autre
                key(ecran.courant) {
                    FicheEpreuve(
                        fiche, questions, confirmer, Modifier.weight(1f).fillMaxHeight(),
                        identiteASaisir = cas.blank
                    )
                }
                if (montres && aCote) Surface(
                    Modifier.width(place.coerceAtMost(LARGEUR_ENONCE_MAX)).fillMaxHeight(), elevation = 2.dp
                ) { TextesDeLEpreuve(textes, defilement, Modifier.fillMaxSize()) }
            }
        }
    }
    val action = translate(if (valider) "epreuve.cas.valider" else "examens.rendreCopie")
    manques?.let { absents -> ConfirmDialog(
        title = if (absents.isEmpty()) action else translate(if (valider) "epreuve.manque.cas" else "epreuve.manque.copie"),
        message = listOfNotNull(
            absents.takeIf { it.isNotEmpty() }?.joinToString("\n") { "• $it" },
            translate(if (valider) "epreuve.cas.valider.confirmer" else "epreuve.rendre.confirmer")
        ).joinToString("\n\n"),
        confirmText = action,
        onConfirm = {
            manques = null
            if (valider) viewModel.valider() else viewModel.rendre()
        },
        onDismiss = { manques = null }
    ) }
}

/** Passage d'un cas à l'autre, sous le bandeau. */
@Composable
private fun ChoixDuCas(noms: List<String>, courant: Int, onChoix: (Int) -> Unit) = Box(
    Modifier.fillMaxWidth().background(VetNutriColors.Primary.copy(alpha = 0.10f))
        .padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
) { Puces(noms.indices.toList(), courant, { noms[it] }, onChoix) }

/** La copie corrigée : la fiche telle que rendue, en lecture seule, avec sa correction dans le menu. */
@Composable
private fun Relecture(
    corrigee: CopieCorrigee, courant: Int, onChoix: (Int) -> Unit, fiche: ModelesDeFiche, onQuitter: () -> Unit
) {
    val cas = corrigee.copies[courant]
    val plusieurs = corrigee.copies.size > 1
    Column(Modifier.fillMaxSize()) {
        FlowRow(
            Modifier.fillMaxWidth().background(VetNutriColors.Primary.copy(alpha = 0.10f))
                .padding(horizontal = 16.dp, vertical = 4.dp),
            mainAxisSpacing = 16.dp, crossAxisSpacing = 2.dp
        ) {
            Text(corrigee.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.body2)
            Text(
                listOfNotNull(corrigee.identifier, corrigee.name).joinToString(" · "),
                style = MaterialTheme.typography.body2
            )
            TexteDiscret(translate("epreuve.etudiant.rendue", dateHeureIsoLisible(cas.submittedAt)))
            if (plusieurs) corrigee.total?.let { (obtenus, possibles) ->
                Text(
                    translate("epreuve.relecture.total", pts(obtenus), pts(possibles)), fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.body2
                )
            }
            TextButton(onClick = onQuitter) { Text(translate("epreuve.quitter")) }
        }
        if (plusieurs) ChoixDuCas(
            corrigee.copies.mapIndexed { i, c ->
                listOfNotNull(
                    translate("epreuve.cas.numero", (i + 1).toString()),
                    c.result?.let { "${pts(it.score)} / ${pts(it.maxScore)}" }
                ).joinToString(" · ")
            },
            courant, onChoix
        )
        key(courant) {
            FicheEpreuve(
                fiche,
                OngletQuestions(translate("epreuve.relecture.correction"), Icons.AutoMirrored.Filled.FactCheck) {
                    PanneauCorrection(cas, it)
                },
                onQuitter,
                Modifier.weight(1f).fillMaxWidth()
            )
        }
    }
}

@Composable
private fun FicheEpreuve(
    fiche: ModelesDeFiche, questions: OngletQuestions?, onRetour: () -> Unit, modifier: Modifier,
    identiteASaisir: Boolean = false
) =
    AnimalDetailView(
        viewModel = fiche.detail,
        settingsViewModel = fiche.reglages,
        onNavigateBack = onRetour,
        modifier = modifier,
        isExamMode = true,
        previsionPoidsViewModel = fiche.prevision,
        visiteur = true,
        epreuve = true,
        identiteASaisir = identiteASaisir,
        questions = questions
    )

/** Consigne de l'épreuve, puis énoncé du cas s'il y en a un : titre et texte de chacun. */
@Composable
private fun textesDeLEpreuve(epreuve: Epreuve, cas: CasDEpreuve): List<Pair<String, String>> {
    val consigne = listOfNotNull(
        epreuve.instructions?.trim()?.ouNullSiVide(),
        translate("epreuve.aRemplir").takeIf { cas.blank && !cas.valide }
    ).joinToString("\n\n").ouNullSiVide()
    return listOfNotNull(
        consigne?.let { translate("tp.consigne") to it },
        cas.statement?.trim()?.ouNullSiVide()?.let { translate("epreuve.enonce") to it }
    )
}

@Composable
private fun TextesDeLEpreuve(textes: List<Pair<String, String>>, defilement: ScrollState, modifier: Modifier) =
    SelectionContainer(modifier) {
        Column(
            Modifier.verticalScroll(defilement).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            textes.forEach { (titre, texte) ->
                Text(titre, fontWeight = FontWeight.Bold, color = VetNutriColors.PrimaryVariant)
                Text(texte, style = MaterialTheme.typography.body2)
            }
        }
    }

/**
 * Épreuve, identité, temps restant et état de l'enregistrement ; [enonceMontre] : consigne et énoncé sont affichés,
 * null s'il n'y en a pas.
 */
@Composable
private fun BandeauEpreuve(
    viewModel: EpreuveViewModel, ecran: EcranEpreuve, epreuve: Epreuve, cas: CasDEpreuve, enonceMontre: Boolean?,
    onEnonce: () -> Unit, onRendre: () -> Unit
) {
    val etat: @Composable (Modifier) -> Unit = { modifier ->
        FlowRow(modifier, mainAxisSpacing = 16.dp, crossAxisSpacing = 2.dp) {
            Text(epreuve.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.body2)
            Text(
                listOfNotNull(epreuve.identifier, epreuve.name).joinToString(" · "),
                style = MaterialTheme.typography.body2
            )
            if (epreuve.proposedRations > 0 && !cas.valide) Text(
                translate("epreuve.rations", epreuve.proposedRations.toString()),
                style = MaterialTheme.typography.body2
            )
            TempsRestant(viewModel, epreuve)
            EtatDeLEnregistrement(ecran.enregistrement, epreuve.savedAt)
        }
    }
    val boutons: @Composable () -> Unit = {
        if (enonceMontre != null) TextButton(onClick = onEnonce) {
            Text(translate(if (enonceMontre) "epreuve.enonce.masquer" else "epreuve.enonce.montrer"))
        }
        BoutonPrincipal(
            translate(if (cas.aValider) "epreuve.cas.valider" else "examens.rendreCopie"), onClick = onRendre
        )
    }
    Column(Modifier.fillMaxWidth().background(VetNutriColors.Primary.copy(alpha = 0.10f))) {
        BoxWithConstraints(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            val etroit = maxWidth < 700.dp
            if (etroit) Column {
                etat(Modifier.fillMaxWidth())
                // À la ligne au besoin : trois boutons ne tiennent pas sur un téléphone
                FlowRow(mainAxisSpacing = 8.dp) { boutons() }
            } else Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                etat(Modifier.weight(1f))
                boutons()
            }
        }
    }
}

@Composable
private fun TempsRestant(viewModel: EpreuveViewModel, epreuve: Epreuve) {
    var restant by remember { mutableStateOf(viewModel.restant() ?: Duration.ZERO) }
    LaunchedEffect(epreuve.closesAt) {
        while (true) {
            restant = (viewModel.restant() ?: Duration.ZERO).coerceAtLeast(Duration.ZERO)
            delay(1.seconds)
        }
    }
    val proche = restant < FIN_PROCHE
    Text(
        translate("epreuve.restant", dureeLisible(restant)),
        color = if (proche) VetNutriColors.Error else MaterialTheme.colors.onSurface,
        fontWeight = if (proche) FontWeight.Bold else null,
        style = MaterialTheme.typography.body2
    )
}

/** « 1 h 05 », « 42 min », puis « 4:07 » dans les dernières minutes. */
internal fun dureeLisible(duree: Duration): String = duree.toComponents { heures, minutes, secondes, _ ->
    when {
        duree < FIN_PROCHE -> "$minutes:${secondes.toString().padStart(2, '0')}"
        heures > 0 -> "$heures h ${minutes.toString().padStart(2, '0')}"
        else -> "$minutes min"
    }
}

@Composable
private fun EtatDeLEnregistrement(etat: Enregistrement, enregistreLe: String?) {
    val texte = when (etat) {
        Enregistrement.ECHEC -> translate("epreuve.enregistrement.echec")
        Enregistrement.EN_COURS -> translate("epreuve.enregistrement.enCours")
        Enregistrement.A_JOUR ->
            enregistreLe?.let { translate("epreuve.copieEnregistree", dateHeureIsoLisible(it)) } ?: return
    }
    Text(
        texte, style = MaterialTheme.typography.body2,
        color = if (etat == Enregistrement.ECHEC) VetNutriColors.Error else VetNutriColors.Conforme
    )
}

/** Envoi de la copie ; en cas de panne, réessayer, ou revenir à la copie s'il reste du temps. */
@Composable
private fun Remise(viewModel: EpreuveViewModel, ecran: EcranEpreuve) = PageVisiteur(
    translate(if (ecran.validation) "epreuve.cas.valider" else "examens.rendreCopie")
) {
    val erreur = ecran.erreur
    if (erreur == null) {
        Text(translate("epreuve.envoi"), style = MaterialTheme.typography.body1)
        CircularProgressIndicator(color = VetNutriColors.Primary)
        return@PageVisiteur
    }
    Text(erreur, color = VetNutriColors.Error)
    Text(translate("epreuve.envoi.echec"), style = MaterialTheme.typography.body2)
    Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
        BoutonPrincipal(translate("epreuve.reessayer"), onClick = {
            if (ecran.validation) viewModel.valider() else viewModel.rendre()
        })
        if ((viewModel.restant() ?: Duration.ZERO) > Duration.ZERO)
            TextButton(onClick = viewModel::revenir) { Text(translate("epreuve.revenir")) }
    }
}

@Composable
private fun EpreuveFinie(ecran: EcranEpreuve, onQuitter: () -> Unit) = PageVisiteur(translate("epreuve.titre")) {
    Box(Modifier.padding(top = AppSizes.paddingMedium)) {
        Text(
            ecran.message.orEmpty(), style = MaterialTheme.typography.h6,
            color = if (ecran.rendue) VetNutriColors.Conforme else VetNutriColors.Error
        )
    }
    if (ecran.rendue) Text(translate("epreuve.rendue.aide"), style = MaterialTheme.typography.body1)
    ecran.codeDeRelecture?.let { code ->
        Text(translate("epreuve.relecture.noter"), style = MaterialTheme.typography.body1)
        SelectionContainer {
            Text(
                codeLisible(code), style = MaterialTheme.typography.h5, fontWeight = FontWeight.Bold,
                color = VetNutriColors.PrimaryVariant
            )
        }
    }
    TextButton(onClick = onQuitter) { Text(translate("epreuve.quitter")) }
}
