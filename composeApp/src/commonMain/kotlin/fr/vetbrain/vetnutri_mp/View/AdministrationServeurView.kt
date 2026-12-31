package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Administration.AlerteServeur
import fr.vetbrain.vetnutri_mp.Administration.EssaiRestauration
import fr.vetbrain.vetnutri_mp.Administration.EtatServeur
import fr.vetbrain.vetnutri_mp.Administration.MigrationsServeur
import fr.vetbrain.vetnutri_mp.Administration.PurgeServeur
import fr.vetbrain.vetnutri_mp.Administration.tailleArrondie
import fr.vetbrain.vetnutri_mp.Components.BoutonContour
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.CarteTitree
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Compte.AnnonceSite
import fr.vetbrain.vetnutri_mp.Compte.NatureAnnonce
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.ViewModel.AdministrationSiteViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.EcranAdministration
import kotlin.time.Clock

/**
 * Alertes du serveur (migrations en attente, tâche planifiée arrêtée, organisation sans
 * responsable…), en tête du pilotage ([onOuvrir] mène à l'onglet utile) et de l'onglet Serveur.
 * Rien quand tout va bien.
 */
@Composable
internal fun CarteAlertes(alertes: List<AlerteServeur>, onOuvrir: ((AlerteServeur) -> Unit)? = null) {
    if (alertes.isEmpty()) return
    val couleur = if (alertes.any { it.urgente }) VetNutriColors.Error else VetNutriColors.Primary
    Card(Modifier.fillMaxWidth(), elevation = 0.dp, border = BorderStroke(1.dp, couleur)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                    translate("admin.serveur.alertes"), fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.subtitle1, color = couleur
            )
            alertes.sortedByDescending { it.urgente }.forEach { alerte ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val cle = "admin.serveur.alerte.${alerte.code}"
                    val texte = translate(cle, alerte.count?.toString().orEmpty())
                    Text(
                            if (texte == cle) alerte.code else texte, style = MaterialTheme.typography.body2,
                            color = if (alerte.urgente) VetNutriColors.Error else MaterialTheme.colors.onSurface,
                            modifier = Modifier.weight(1f)
                    )
                    if (onOuvrir != null) BoutonTexte(translate("commun.ouvrir")) { onOuvrir(alerte) }
                }
            }
        }
    }
}

@Composable
private fun LigneEtat(cle: String, valeur: String) {
    val body2 = MaterialTheme.typography.body2
    // Deux moitiés : une valeur longue (adresse, version) passe à la ligne sans écraser son libellé
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
        Text(translate(cle), style = body2, modifier = Modifier.weight(1f))
        Text(valeur, style = body2, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    }
}

private fun tailleLisible(octets: Long): String {
    val (enGo, nombre) = tailleArrondie(octets, translate("admin.serveur.virgule"))
    return translate(if (enGo) "admin.serveur.taille.go" else "admin.serveur.taille.mo", nombre)
}

/** État technique du serveur et maintenance : migrations, purge, essai de courriel. */
@Composable
internal fun OngletServeur(viewModel: AdministrationSiteViewModel, ecran: EcranAdministration) {
    if (ecran.serveurIndisponible) {
        Text(translate("admin.serveur.indisponible"), color = couleurDiscrete())
        return
    }
    val etat = ecran.serveur ?: return
    val libre = !ecran.chargement

    TexteDiscret(translate("admin.pilotage.releveDu", dateHeureIsoLisible(etat.generatedAt)))
    CarteAlertes(etat.alerts)
    if (etat.alerts.isEmpty()) Text(translate("admin.serveur.toutVaBien"), style = MaterialTheme.typography.body2)
    CarteMigrations(etat.migrations, viewModel, libre)
    CartePurge(etat.purge, viewModel, libre)
    CarteCourriel(etat, viewModel, libre)
    etat.restoreTest?.let { CarteRestauration(it, viewModel, libre) }
    ecran.annonces?.let { CarteAnnonces(it, viewModel, libre) }
    CarteTechnique(etat)
}

/** Migrations de la base : celles qui attendent s'appliquent avec un code de double authentification. */
@Composable
private fun CarteMigrations(migrations: MigrationsServeur, viewModel: AdministrationSiteViewModel, libre: Boolean) {
    var codeDemande by remember { mutableStateOf(false) }
    CarteTitree(translate("admin.serveur.migrations"), translate("admin.serveur.migrations.aide")) {
        val body2 = MaterialTheme.typography.body2
        LigneEtat("admin.serveur.migrations.appliquees", migrations.applied.toString())
        migrations.last?.let { LigneEtat("admin.serveur.migrations.derniere", it) }
        if (migrations.pending.isEmpty()) {
            TexteDiscret(translate("admin.serveur.migrations.aJour"), body2)
        } else {
            Text(translate("admin.serveur.migrations.enAttente"), style = body2, fontWeight = FontWeight.Medium)
            migrations.pending.forEach { Text(it, style = body2) }
            BoutonPrincipal(translate("admin.serveur.migrations.appliquer"), enabled = libre) { codeDemande = true }
        }
    }
    if (codeDemande) {
        DialogueCodeRecherche(
                titre = translate("admin.serveur.migrations.appliquer"),
                texte = translate("admin.serveur.migrations.confirmer", migrations.pending.size.toString()),
                confirmer = translate("admin.serveur.migrations.appliquer"),
                onFermer = { codeDemande = false }
        ) { code ->
            viewModel.appliquerMigrations(code)
            codeDemande = false
        }
    }
}

/** Dernier passage de la tâche planifiée et ce que la dernière purge a effacé. */
@Composable
private fun CartePurge(purge: PurgeServeur?, viewModel: AdministrationSiteViewModel, libre: Boolean) =
        CarteTitree(translate("admin.serveur.purge"), translate("admin.serveur.purge.aide")) {
            LigneEtat("admin.serveur.purge.cron", dateOuJamais(purge?.lastCronAt))
            if (purge != null) {
                val origine = libelle("admin.serveur.purge.origine", purge.origin)
                LigneEtat("admin.serveur.purge.derniere", "${dateOuJamais(purge.at)} · $origine")
                val effacees = purge.result.filterValues { it > 0 }.entries.joinToString(" · ") { (nature, n) ->
                    "${libelle("admin.serveur.purge.nature", nature)}${deuxPoints()} $n"
                }
                TexteDiscret(effacees.ifEmpty { translate("admin.serveur.purge.rien") })
            }
            BoutonContour(translate("admin.serveur.purge.lancer"), libre) { viewModel.purger() }
        }

/** Envoi des courriels : réglage du serveur, essai, résumé envoyé aux administrateurs. */
@Composable
private fun CarteCourriel(etat: EtatServeur, viewModel: AdministrationSiteViewModel, libre: Boolean) =
        CarteTitree(translate("admin.serveur.courriel"), translate("admin.serveur.courriel.aide")) {
            LigneEtat("admin.serveur.courriel.expediteur", etat.mail.from)
            LigneEtat(
                    "admin.serveur.courriel.envoi", libelle("admin.serveur.courriel.transport", etat.mail.transport)
            )
            BoutonContour(translate("admin.serveur.courriel.essayer"), libre) { viewModel.essayerCourriel() }
            val resume = etat.digest ?: return@CarteTitree
            LigneACocher(
                    translate("admin.serveur.resume"), resume.actif, viewModel::reglerResume,
                    Modifier.fillMaxWidth(), enabled = libre
            )
            TexteDiscret(translate("admin.serveur.resume.aide"))
            if (resume.actif) LigneEtat("admin.serveur.resume.dernier", dateOuJamais(resume.lastSentAt))
        }

/** Essai de restauration d'une sauvegarde, fait hors de l'application et noté ici. */
@Composable
private fun CarteRestauration(essai: EssaiRestauration, viewModel: AdministrationSiteViewModel, libre: Boolean) {
    var essaiFait by remember { mutableStateOf(false) }
    val aide = translate("admin.serveur.restauration.aide", essai.everyDays.toString())
    CarteTitree(translate("admin.serveur.restauration"), aide) {
        LigneEtat("admin.serveur.restauration.dernier", dateOuJamais(essai.lastAt))
        BoutonContour(translate("admin.serveur.restauration.noter"), libre) { essaiFait = true }
    }
    if (essaiFait) {
        ConfirmDialog(
                title = translate("admin.serveur.restauration.noter"),
                message = translate("admin.serveur.restauration.confirmer"),
                onConfirm = { viewModel.noterEssaiRestauration(); essaiFait = false },
                onDismiss = { essaiFait = false },
                confirmText = translate("admin.serveur.restauration.noter")
        )
    }
}

@Composable
private fun CarteTechnique(etat: EtatServeur) = CarteTitree(translate("admin.serveur.technique")) {
    fun validation(active: Boolean) =
            translate(if (active) "admin.serveur.validation.oui" else "admin.serveur.validation.non")
    LigneEtat("admin.serveur.environnement", etat.environment)
    LigneEtat("admin.serveur.php", etat.phpVersion)
    LigneEtat("admin.serveur.base", etat.databaseVersion)
    LigneEtat("admin.serveur.base.taille", tailleLisible(etat.databaseBytes))
    etat.diskFreeBytes?.let { LigneEtat("admin.serveur.disque", tailleLisible(it)) }
    LigneEtat("admin.serveur.validation.comptes", validation(etat.accountValidation))
    LigneEtat("admin.serveur.validation.organisations", validation(etat.workspaceValidation))
}

/** Annonces (bandeaux et actualités de la page de connexion) du serveur, et une nouvelle. */
@Composable
private fun CarteAnnonces(annonces: List<AnnonceSite>, viewModel: AdministrationSiteViewModel, libre: Boolean) {
    var aRetirer by remember { mutableStateOf<AnnonceSite?>(null) }
    CarteTitree(translate("admin.annonce.titre"), translate("admin.annonce.aide")) {
        val maintenant = Clock.System.now().toString()
        annonces.forEach { annonce ->
            LigneAnnonce(annonce, maintenant, libre) { aRetirer = annonce }
            Divider()
        }
        NouvelleAnnonce(annonces.map { it.id }, viewModel, libre)
    }
    aRetirer?.let { annonce ->
        ConfirmDialog(
                title = translate("admin.annonce.retirer.titre"),
                message = translate("admin.annonce.retirer.confirmer"),
                confirmText = translate("admin.annonce.retirer"),
                onConfirm = { aRetirer = null; viewModel.retirerAnnonce(annonce) },
                onDismiss = { aRetirer = null },
                isDestructive = true
        )
    }
}

/** Texte d'une annonce, son état à l'instant [maintenant] (ISO 8601, UTC), sa nature et sa période. */
@Composable
private fun LigneAnnonce(annonce: AnnonceSite, maintenant: String, libre: Boolean, onRetirer: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(annonce.fr, style = MaterialTheme.typography.body2)
            val etat = when {
                annonce.endsAt.orEmpty() <= maintenant -> "admin.annonce.passee"
                annonce.startsAt.orEmpty() > maintenant -> "admin.annonce.aVenir"
                else -> "admin.annonce.enCours"
            }
            val periode = translate(
                    "examens.periode", dateHeureIsoLisible(annonce.startsAt), dateHeureIsoLisible(annonce.endsAt)
            )
            TexteDiscret(listOf(translate(etat), libelle("annonce.nature", annonce.kind), periode).joinToString(" · "))
        }
        BoutonTexte(translate("admin.annonce.retirer"), libre, destructif = true, onClick = onRetirer)
    }
}

/**
 * Formulaire d'une annonce : nature, texte dans les trois langues (français obligatoire), début et fin,
 * facultative pour une actualité. Une annonce publiée change [publiees] et vide le formulaire ; une annonce
 * refusée y laisse la saisie.
 */
@Composable
private fun NouvelleAnnonce(publiees: List<String>, viewModel: AdministrationSiteViewModel, libre: Boolean) {
    var nature by remember { mutableStateOf(NatureAnnonce.INFO) }
    var textes by remember(publiees) { mutableStateOf(emptyMap<String, String>()) }
    var debut by remember(publiees) { mutableStateOf("") }
    var fin by remember(publiees) { mutableStateOf("") }
    fun texte(langue: String) = textes[langue].orEmpty()
    val actualite = nature == NatureAnnonce.ACTUALITE

    FiltreStatut(NatureAnnonce.TOUTES, nature, "annonce.nature") { nature = it }
    listOf("fr", "en", "zh").forEach { langue ->
        ChampTexte(
                value = texte(langue), onValueChange = { textes = textes + (langue to it.take(500)) },
                label = { Text(translate("admin.annonce.$langue")) }, modifier = Modifier.fillMaxWidth()
        )
    }
    FlowRow(
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
            itemVerticalAlignment = Alignment.CenterVertically
    ) {
        ChampInstant("admin.annonce.debut", debut, "2026-12-22 20:00") { debut = it }
        val libelleFin = if (actualite) "admin.annonce.fin.actualite" else "admin.annonce.fin"
        ChampInstant(libelleFin, fin, "2026-12-22 22:00") { fin = it }
        BoutonPrincipal(
                translate("admin.annonce.publier"),
                enabled = libre && texte("fr").isNotBlank() && (actualite || fin.isNotBlank())
        ) {
            viewModel.publierAnnonce(nature, texte("fr"), texte("en"), texte("zh"), debut, fin)
        }
    }
}

/** Date et heure saisies à la main, sous la forme de l'[exemple]. */
@Composable
private fun ChampInstant(cle: String, valeur: String, exemple: String, onChange: (String) -> Unit) = ChampTexte(
        value = valeur, onValueChange = { onChange(it.take(exemple.length)) }, singleLine = true,
        label = { Text(translate(cle)) }, placeholder = { Text(exemple) }
)
