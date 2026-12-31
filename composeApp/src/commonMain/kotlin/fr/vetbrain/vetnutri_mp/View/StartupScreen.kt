package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Data.ExamSession
import fr.vetbrain.vetnutri_mp.Enumer.TextConstant
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Database
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Settings
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Startup
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Terms
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository.ImportCounts
import fr.vetbrain.vetnutri_mp.Service.BackupService.BackupMetadata
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.AppLogo
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.StartupViewModel
import kotlinx.coroutines.launch

/** Langues proposées : code et clé du nom. */
private val LANGUES = listOf("fr" to Settings.FRENCH, "en" to Settings.ENGLISH, "zh" to Settings.CHINESE)

/**
 * Accueil de l'application : contrôle la base, propose de la mettre à jour ou de reprendre une sauvegarde, et fait
 * accepter les conditions générales avant [onDatabaseReady].
 */
@Composable
fun StartupScreen(
    startupViewModel: StartupViewModel,
    settingsViewModel: SettingsViewModel,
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
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colors.background) {
        Column(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                ChoixDeLangue()
                Presentation(onTesteurs = { testeursOuverts = true })
                if (etat.rechercheVersionEchouee) Text(
                    translate("startup.updateCheckFailed"),
                    style = MaterialTheme.typography.caption,
                    color = VetNutriColors.Secondary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(16.dp))
                if (etat.verification) VerificationEnCours(rechercheVersion = etat.rechercheVersion)
                statut?.let {
                    EtatBaseDemarrage(etat, it, onRestaurer = onShowBackupDialog, onExamen = { examenOuvert = true })
                }
                Spacer(Modifier.height(24.dp))
                TextButton(onClick = { conditionsOuvertes = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        translate(Terms.FULL_TITLE),
                        style = MaterialTheme.typography.caption,
                        color = VetNutriColors.Secondary
                    )
                }
            }
            statut?.let {
                BarreContinuer(
                    etat,
                    it,
                    onLireConditions = { conditionsOuvertes = true },
                    onContinuer = onDatabaseReady
                )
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
    etat.nouvelleVersion?.let { UpdateDialog(it, onDismiss = etat::fermerNouvelleVersion) }
    if (testeursOuverts) TestersDialog(onDismiss = { testeursOuverts = false })
}

@Composable
private fun ChoixDeLangue() = Row(
    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
    horizontalArrangement = Arrangement.End,
    verticalAlignment = Alignment.CenterVertically
) {
    Text(
        translate(Settings.LANGUAGE) + deuxPoints() + " ",
        style = MaterialTheme.typography.caption,
        color = VetNutriColors.Secondary
    )
    LANGUES.forEachIndexed { rang, (code, nom) ->
        if (rang > 0) Text(
            "|",
            modifier = Modifier.padding(horizontal = 4.dp),
            color = VetNutriColors.Secondary.copy(alpha = 0.5f)
        )
        TextButton(
            onClick = { LocalizationManager.setLocale(code) },
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
        ) {
            val choisie = LocalizationManager.currentLocale == code
            Text(
                translate(nom),
                color = if (choisie) VetNutriColors.Primary else VetNutriColors.Secondary,
                fontWeight = if (choisie) FontWeight.Bold else FontWeight.Normal
            )
        }
    }
}

/** Logo, nom et version, puis l'auteur et les remerciements, repliés : l'état de la base passe d'abord. */
@Composable
private fun Presentation(onTesteurs: () -> Unit) {
    var depliee by remember { mutableStateOf(false) }
    AppLogo(modifier = Modifier, size = 80.dp, tint = VetNutriColors.Primary, contentDescription = null)
    Spacer(Modifier.height(24.dp))
    Text(
        translate(General.APP_NAME),
        style = MaterialTheme.typography.h4,
        fontWeight = FontWeight.Bold,
        color = VetNutriColors.Primary
    )
    Text(
        translate(Startup.SUBTITLE),
        style = MaterialTheme.typography.subtitle1,
        color = VetNutriColors.Secondary,
        textAlign = TextAlign.Center
    )
    Text(
        translate(Startup.VERSION, TextConstant.VERSION.value),
        style = MaterialTheme.typography.caption,
        color = VetNutriColors.Secondary.copy(alpha = 0.7f),
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 4.dp)
    )
    Spacer(Modifier.height(16.dp))
    TextButton(onClick = { depliee = !depliee }) {
        Text(
            translate("startup.about", translate(Startup.AUTHOR_NAME)),
            style = MaterialTheme.typography.body2,
            color = VetNutriColors.Secondary
        )
        Icon(
            if (depliee) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            contentDescription = null,
            tint = VetNutriColors.Secondary
        )
    }
    if (depliee) {
        CarteAuteur()
        Spacer(Modifier.height(16.dp))
        CarteRemerciements(onTesteurs)
        Spacer(Modifier.height(8.dp))
    }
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
private fun VerificationEnCours(rechercheVersion: Boolean) {
    CircularProgressIndicator(Modifier.size(48.dp), color = VetNutriColors.Primary)
    Spacer(Modifier.height(16.dp))
    Text(translate(Database.CHECKING_DB), style = MaterialTheme.typography.body1, textAlign = TextAlign.Center)
    if (rechercheVersion) {
        Spacer(Modifier.height(16.dp))
        CircularProgressIndicator(Modifier.size(32.dp), color = VetNutriColors.Secondary)
        Spacer(Modifier.height(8.dp))
        Text(
            translate(Startup.CHECKING_UPDATES),
            style = MaterialTheme.typography.body2,
            color = VetNutriColors.Secondary,
            textAlign = TextAlign.Center
        )
    }
}

/** Barre toujours visible en bas de l'écran : accepter les conditions, puis continuer. */
@Composable
private fun BarreContinuer(
    etat: EtatDemarrage,
    statut: DatabaseStatus,
    onLireConditions: () -> Unit,
    onContinuer: () -> Unit
) = Surface(elevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
    Column(
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val taille = Modifier.fillMaxWidth().height(48.dp)
        val actif = !etat.ecritureEnCours
        when {
            !etat.conditionsAcceptees -> {
                Text(
                    translate("terms.required_message"),
                    style = MaterialTheme.typography.caption,
                    textAlign = TextAlign.Center
                )
                Button(onClick = onLireConditions, modifier = taille) { Text(translate("terms.read_accept")) }
            }
            (statut.needsUpdate || etat.donneesPlusRecentes) && !etat.catalogueDuServeur ->
                OutlinedButton(onClick = onContinuer, enabled = actif, modifier = taille) {
                    val libelle =
                        if (statut.foodCount == 0) "startup.continueWithoutDb" else Startup.CONTINUE_NO_UPDATE
                    Text(translate(libelle))
                }
            else -> Button(onClick = onContinuer, enabled = actif, modifier = taille) {
                Text(translate("commun.continuer"))
            }
        }
    }
}
