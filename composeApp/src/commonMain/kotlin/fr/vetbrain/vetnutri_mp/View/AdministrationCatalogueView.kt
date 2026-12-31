package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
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
import fr.vetbrain.vetnutri_mp.Administration.ChangementEnAttente
import fr.vetbrain.vetnutri_mp.Administration.ComparaisonProposition
import fr.vetbrain.vetnutri_mp.Administration.LigneComparee
import fr.vetbrain.vetnutri_mp.Administration.PropositionAdmin
import fr.vetbrain.vetnutri_mp.Administration.StatutProposition
import fr.vetbrain.vetnutri_mp.Components.BoutonContour
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.CarteTitree
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.View.SettingsSections.libelleTable
import fr.vetbrain.vetnutri_mp.ViewModel.AdministrationSiteViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.EcranAdministration
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** Base partagée : changements à publier, propositions des utilisateurs, fiches en ligne. */
@Composable
internal fun OngletCatalogue(viewModel: AdministrationSiteViewModel, ecran: EcranAdministration, recherche: String) {
    val libre = !ecran.chargement
    CarteTitree(translate("admin.publication.titre"), translate("admin.publication.aide")) {
        if (ecran.changements.isEmpty()) {
            TexteDiscret(translate("admin.publication.aucun"), MaterialTheme.typography.body2)
        }
        lignesTrouvees(ecran.changements, recherche) { listOf(it.label, it.targetId, it.newId) }.forEach { changement ->
            LigneChangement(changement, libre) { viewModel.annulerChangement(changement) }
        }
        if (ecran.changements.isNotEmpty()) FormulairePublication(ecran.changements.size, libre, viewModel)
    }

    CarteTitree(translate("admin.propositions.titre"), translate("admin.propositions.aide")) {
        FiltreStatut(StatutProposition.FILTRES, ecran.statutPropositions, "admin.propositions.statut") {
            viewModel.choisirStatutPropositions(it)
        }
        if (ecran.propositions.isEmpty() && libre) {
            TexteDiscret(translate("admin.propositions.aucune"), MaterialTheme.typography.body2)
        }
        val propositions = lignesTrouvees(ecran.propositions, recherche) {
            listOf(it.label, it.justification, it.source, it.targetTable, libelleTable(it.targetTable), it.targetId)
        }
        CompteRecherche(propositions.size, ecran.propositions.size)
        propositions.forEach { proposition ->
            Divider()
            LigneProposition(proposition, libre) { viewModel.ouvrirProposition(proposition) }
        }
        val autres = ecran.totalPropositions - ecran.propositions.size
        if (autres > 0) TexteDiscret(translate("admin.propositions.autres", autres.toString()))
    }

    ecran.fichesPartagees?.let { CarteFichesPartagees(it, ecran, viewModel) }
}

/** Notes de la publication, obligatoires, puis publication confirmée des [nombre] changements. */
@Composable
private fun FormulairePublication(nombre: Int, libre: Boolean, viewModel: AdministrationSiteViewModel) {
    var aPublier by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }
    ChampTexte(
            value = notes, onValueChange = { notes = it.take(2000) }, minLines = 2,
            label = { Text(translate("admin.publication.notes")) }, modifier = Modifier.fillMaxWidth()
    )
    BoutonPrincipal(translate("commun.publier"), enabled = notes.isNotBlank() && libre) { aPublier = true }
    if (aPublier) {
        ConfirmDialog(
                title = translate("commun.publier"),
                message = translate("admin.publication.confirmer", nombre.toString()),
                onConfirm = {
                    viewModel.publier(notes)
                    notes = ""
                    aPublier = false
                },
                onDismiss = { aPublier = false },
                confirmText = translate("commun.publier")
        )
    }
}

@Composable
private fun LigneChangement(changement: ChangementEnAttente, libre: Boolean, onAnnuler: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                    changement.label ?: changement.targetId ?: changement.newId ?: "",
                    style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium
            )
            TexteDiscret(listOfNotNull(
                    libelle("admin.publication.action", changement.action),
                    libelleTable(changement.table),
                    changement.reason?.takeIf { it.isNotBlank() },
                    dateHeureIsoLisible(changement.createdAt)
            ).joinToString(" · "))
        }
        BoutonTexte(translate("general.cancel"), libre, onClick = onAnnuler)
    }
}

@Composable
private fun LigneProposition(proposition: PropositionAdmin, libre: Boolean, onOuvrir: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                    proposition.label ?: proposition.targetId ?: proposition.id,
                    style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium
            )
            DetailsProposition(proposition)
        }
        BoutonContour(translate("commun.ouvrir"), libre, onClick = onOuvrir)
    }
}

/** Nature, table, statut, auteur et date d'une proposition, en une ligne. */
@Composable
internal fun DetailsProposition(proposition: PropositionAdmin) {
    val auteur = proposition.author?.displayName?.takeIf { it.isNotBlank() }
    TexteDiscret(listOfNotNull(
            libelle("admin.propositions.type", proposition.kind),
            libelleTable(proposition.targetTable),
            libelle("admin.propositions.statut", proposition.status),
            auteur?.let { translate("admin.propositions.auteur", it) },
            dateHeureIsoLisible(proposition.createdAt)
    ).joinToString(" · "))
}

/** Texte saisi par l'auteur d'une proposition, sous son intitulé ; rien s'il est vide. */
@Composable
internal fun ChampLu(cle: String, valeur: String?) {
    if (valeur.isNullOrBlank()) return
    TexteDiscret(translate(cle))
    Text(valeur, style = MaterialTheme.typography.body2)
}

/** Lignes montrées par table dans une comparaison (une fiche d'aliment en a des centaines). */
private const val LIGNES_COMPAREES_MAX = 60

/** Comparaison faite par le serveur, table par table : résumé, puis écarts en liste. */
@Composable
internal fun ComparaisonSeule(comparaison: ComparaisonProposition) {
    val body2 = MaterialTheme.typography.body2
    Column(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
        val r = comparaison.summary
        Text(
                if (comparaison.base == null) translate("admin.propositions.nouvelle", r.added.toString())
                else translate(
                        "admin.propositions.resume",
                        r.added.toString(), r.changed.toString(), r.removed.toString(), r.unchanged.toString()
                ),
                fontWeight = FontWeight.Bold, style = body2
        )
        comparaison.tables.forEach { table ->
            Text(libelleTable(table.table), fontWeight = FontWeight.Medium, style = body2)
            table.rows.take(LIGNES_COMPAREES_MAX).forEach { LigneComparaison(it) }
            val masquees = table.rows.size - LIGNES_COMPAREES_MAX
            if (masquees > 0) TexteDiscret(translate("admin.propositions.lignesMasquees", masquees.toString()))
        }
    }
}

/** Clé d'une ligne comparée : « colonne = valeur » pour chaque colonne de la clé. */
internal fun cleLisible(cle: JsonElement?): String = when (cle) {
    is JsonObject -> cle.entries.joinToString(", ") { (colonne, valeur) -> "$colonne = ${valeurLisible(valeur)}" }
    else -> valeurLisible(cle)
}

/** Une ligne de la comparaison : un écart par colonne modifiée, ou le contenu ajouté ou retiré. */
@Composable
private fun LigneComparaison(ligne: LigneComparee) {
    val caption = MaterialTheme.typography.caption
    val couleur = when (ligne.status) {
        "added" -> VetNutriColors.Primary
        "removed" -> VetNutriColors.Error
        else -> MaterialTheme.colors.onSurface
    }
    val cle = cleLisible(ligne.key)
    if (ligne.status == "changed") {
        ligne.columns.forEach { colonne ->
            val ecart = colonne.deltaPercent?.let { " (${if (it > 0) "+" else ""}$it %)" }.orEmpty()
            val nom = listOf(cle, colonne.column).filter { it.isNotBlank() && it != "—" }.joinToString(" · ")
            Text(
                    "$nom : ${valeurLisible(colonne.before)} → ${valeurLisible(colonne.after)}$ecart",
                    style = caption, color = couleur
            )
        }
    } else {
        val contenu = ligne.row?.entries?.filter { (_, valeur) -> valeur !is JsonNull }
                ?.joinToString(", ") { (colonne, valeur) -> "$colonne = ${valeurLisible(valeur)}" }.orEmpty()
        val nature = libelle("admin.propositions.ligne", ligne.status) + deuxPoints()
        Text("$nature ${contenu.ifEmpty { cle }.take(400)}", style = caption, color = couleur)
    }
}
