package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChoixDeLangue
import fr.vetbrain.vetnutri_mp.Data.ExamSession
import fr.vetbrain.vetnutri_mp.Enumer.TextConstant
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Database
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Startup
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Terms
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository.ImportCounts
import fr.vetbrain.vetnutri_mp.Service.BackupService.BackupMetadata
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.AppLogo
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.StartupViewModel
import kotlinx.coroutines.launch

/** À partir de cette largeur, la présentation passe à gauche et la carte d'action à droite. */
private val DEUX_COLONNES = 840.dp
private val LARGEUR_CARTE = 440.dp

/**
 * Accueil de l'application : contrôle la base, propose de la mettre à jour ou de reprendre une sauvegarde, et fait
 * accepter les conditions générales avant [onDatabaseReady].
 */
@Composable
fun StartupScreen(
    startupViewModel: StartupViewModel,
    settingsViewModel: SettingsViewModel,
    rechercheVersion: RechercheVersion,
    onDatabaseReady: () -> Unit,
    onShowBackupDialog: () -> Unit,
    onStartExam: (ExamSession) -> Unit,
    findRecoveryBackup: suspend () -> BackupMetadata?,
    restoreRecoveryBackup: suspend (BackupMetadata) -> Result<ImportCounts>
) {
    val scope = rememberCoroutineScope()
    val etat = remember {
        EtatDemarrage(startupViewModel, settingsViewModel, scope, findRecoveryBackup, restoreRecoveryBackup)
    }
    var conditionsOuvertes by remember { mutableStateOf(false) }
    var testeursOuverts by remember { mutableStateOf(false) }
    var examenOuvert by remember { mutableStateOf(false) }
    var saisieExamen by remember { mutableStateOf(ExamSession(studentNumber = "", studentId = "")) }

    LaunchedEffect(etat) { etat.verifier() }
    LaunchedEffect(etat) { etat.suivreLaBase() }

    val statut = etat.statut.takeUnless { etat.verification }
    val presentation = @Composable { large: Boolean ->
        Presentation(large, rechercheVersion.echouee)
    }
    val carte = @Composable { avecContinuer: Boolean ->
        CarteDemarrage {
            if (statut == null) VerificationEnCours() else EtatBaseDemarrage(
                etat, statut, onRestaurer = onShowBackupDialog, onExamen = { examenOuvert = true }
            ) {
                if (avecContinuer)
                    BoutonContinuer(etat, statut, { conditionsOuvertes = true }, onContinuer = onDatabaseReady)
            }
        }
    }
    val pied = @Composable {
        PiedDemarrage(onConditions = { conditionsOuvertes = true }, onTesteurs = { testeursOuverts = true })
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colors.background) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val hauteur = maxHeight
            if (maxWidth >= DEUX_COLONNES) Row(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = hauteur)
                    .padding(32.dp).wrapContentWidth().widthIn(max = 1000.dp),
                horizontalArrangement = Arrangement.spacedBy(64.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    presentation(true)
                    pied()
                }
                Box(Modifier.width(LARGEUR_CARTE)) { carte(true) }
            } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
                        .widthIn(max = LARGEUR_CARTE + 32.dp).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    presentation(false)
                    carte(false)
                    pied()
                }
                // Toujours visible en bas de l'écran
                if (statut != null) Surface(elevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
                    Box(
                        Modifier.padding(horizontal = 16.dp, vertical = 12.dp).wrapContentWidth()
                            .widthIn(max = LARGEUR_CARTE)
                    ) {
                        BoutonContinuer(etat, statut, { conditionsOuvertes = true }, onContinuer = onDatabaseReady)
                    }
                }
            }
        }
    }

    DialoguesDeLaBase(etat)
    if (conditionsOuvertes) TermsAndConditionsDialog(
        onAccept = {
            scope.launch {
                etat.accepterConditions()
                conditionsOuvertes = false
            }
        },
        onDismiss = { conditionsOuvertes = false }
    )
    if (examenOuvert) DialogueExamen(
        saisie = saisieExamen,
        onSaisie = { saisieExamen = it },
        onCommencer = {
            onStartExam(it)
            onDatabaseReady()
        },
        onDismiss = { examenOuvert = false }
    )
    if (testeursOuverts) TestersDialog(onDismiss = { testeursOuverts = false })
}

/** Logo, nom, description et version de l'application. */
@Composable
private fun Presentation(large: Boolean, rechercheEchouee: Boolean) = Column {
    Row(
        horizontalArrangement = Arrangement.spacedBy(if (large) 20.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppLogo(Modifier, size = if (large) 88.dp else 56.dp, tint = VetNutriColors.Primary, contentDescription = null)
        Column {
            Text(
                translate(General.APP_NAME),
                style = if (large) MaterialTheme.typography.h4 else MaterialTheme.typography.h5,
                fontWeight = FontWeight.Bold,
                color = VetNutriColors.PrimaryVariant
            )
            Text(
                translate(Startup.VERSION, TextConstant.VERSION.value),
                style = MaterialTheme.typography.body2,
                color = VetNutriColors.Secondary
            )
        }
    }
    Spacer(Modifier.height(if (large) 20.dp else 12.dp))
    Text(
        translate("web.connexion.gratuit"),
        style = if (large) MaterialTheme.typography.h6 else MaterialTheme.typography.body1,
        fontWeight = FontWeight.Normal
    )
    if (rechercheEchouee) Text(
        translate("startup.updateCheckFailed"),
        style = MaterialTheme.typography.caption,
        color = VetNutriColors.Secondary,
        modifier = Modifier.padding(top = 8.dp)
    )
}

/** Langue, conditions générales, puis l'auteur et les remerciements, repliés. */
@Composable
private fun PiedDemarrage(onConditions: () -> Unit, onTesteurs: () -> Unit) = Column {
    var depliee by remember { mutableStateOf(false) }
    val marge = PaddingValues(horizontal = 0.dp)
    ChoixDeLangue()
    TextButton(onClick = onConditions, contentPadding = marge) {
        Text(translate(Terms.FULL_TITLE), style = MaterialTheme.typography.body2, color = VetNutriColors.Secondary)
    }
    TextButton(onClick = { depliee = !depliee }, contentPadding = marge) {
        Text(
            translate("startup.about", translate(Startup.AUTHOR_NAME)),
            style = MaterialTheme.typography.body2,
            color = VetNutriColors.Secondary,
            modifier = Modifier.weight(1f, fill = false)
        )
        Icon(
            if (depliee) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            contentDescription = null,
            tint = VetNutriColors.Secondary
        )
    }
    if (depliee) Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CarteAuteur()
        CarteRemerciements(onTesteurs)
    }
}

/** Carte blanche de l'état de la base et des actions. */
@Composable
private fun CarteDemarrage(contenu: @Composable ColumnScope.() -> Unit) = Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(10.dp),
    elevation = 3.dp,
    backgroundColor = Color.White
) {
    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = contenu)
}

@Composable
private fun CarteAuteur() = Card(
    modifier = Modifier.fillMaxWidth(),
    elevation = 2.dp,
    backgroundColor = VetNutriColors.Primary.copy(alpha = 0.1f)
) {
    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            translate(Startup.DEVELOPED_BY),
            style = MaterialTheme.typography.caption,
            color = VetNutriColors.Secondary
        )
        Text(
            translate(Startup.AUTHOR_NAME),
            style = MaterialTheme.typography.h6,
            fontWeight = FontWeight.Bold,
            color = VetNutriColors.Primary
        )
        listOf(Startup.AUTHOR_DETAILS, Startup.AUTHOR_POSITION).forEach {
            Text(
                translate(it),
                style = MaterialTheme.typography.body2,
                color = VetNutriColors.Secondary,
                textAlign = TextAlign.Center
            )
        }
        Text(
            translate(Startup.AUTHOR_INSTITUTE),
            style = MaterialTheme.typography.body2,
            fontWeight = FontWeight.Medium,
            color = VetNutriColors.Primary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun CarteRemerciements(onTesteurs: () -> Unit) = Card(
    modifier = Modifier.fillMaxWidth().clickable(onClick = onTesteurs),
    elevation = 2.dp,
    backgroundColor = VetNutriColors.Secondary.copy(alpha = 0.1f)
) {
    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            translate(Startup.THANKS_TITLE),
            style = MaterialTheme.typography.caption,
            color = VetNutriColors.Secondary
        )
        Text(
            translate(Startup.THANKS_TEXT),
            style = MaterialTheme.typography.body1,
            fontWeight = FontWeight.Bold,
            color = VetNutriColors.Secondary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            translate(Startup.THANKS_CLICK_LIST),
            style = MaterialTheme.typography.caption,
            color = VetNutriColors.Secondary.copy(alpha = 0.7f),
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun VerificationEnCours() = Row(
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    CircularProgressIndicator(Modifier.size(28.dp), color = VetNutriColors.Primary, strokeWidth = 3.dp)
    Text(translate(Database.CHECKING_DB), style = MaterialTheme.typography.body1)
}

/** Accepter les conditions, puis continuer. */
@Composable
private fun BoutonContinuer(
    etat: EtatDemarrage,
    statut: DatabaseStatus,
    onLireConditions: () -> Unit,
    onContinuer: () -> Unit
) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val taille = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    val actif = !etat.ecritureEnCours
    when {
        !etat.conditionsAcceptees -> {
            Text(translate("terms.required_message"), style = MaterialTheme.typography.body2)
            // Un seul bouton plein à la fois : l'installation de la base passe d'abord
            if (etat.miseAJourUtile) OutlinedButton(onClick = onLireConditions, modifier = taille) {
                Text(translate("terms.read_accept"))
            } else BoutonPrincipal(translate("terms.read_accept"), taille, onClick = onLireConditions)
        }
        etat.miseAJourUtile ->
            OutlinedButton(onClick = onContinuer, enabled = actif, modifier = taille) {
                val libelle = if (statut.foodCount == 0) "startup.continueWithoutDb" else Startup.CONTINUE_NO_UPDATE
                Text(translate(libelle))
            }
        else -> BoutonPrincipal(translate("commun.continuer"), taille, actif, onClick = onContinuer)
    }
}
