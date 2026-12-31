package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import fr.vetbrain.vetnutri_mp.Administration.EntreeJournal
import fr.vetbrain.vetnutri_mp.Components.BoutonContour
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampRecherche
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.DialogueFormulaire
import fr.vetbrain.vetnutri_mp.Components.RangeeDefilante
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Compte.RoleEspace
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Libellé traduit `prefixe.valeur`, ou la valeur brute si le serveur en envoie une inconnue. */
internal fun libelle(prefixe: String, valeur: String): String =
        translate("$prefixe.$valeur").let { if (it == "$prefixe.$valeur") valeur else it }

/** Valeur d'une colonne de fiche, lisible (texte sans guillemets, « — » pour une valeur absente). */
internal fun valeurLisible(valeur: JsonElement?): String = when (valeur) {
    null, is JsonNull -> "—"
    is JsonPrimitive -> valeur.content
    else -> valeur.toString()
}

/** Date lisible, ou « jamais ». */
@Composable
internal fun dateOuJamais(iso: String?): String =
        iso?.let { dateHeureIsoLisible(it) } ?: translate("admin.comptes.jamais")

/** Rôle dans un espace de type [typeEspace], en tête de phrase (« Vétérinaire », « Lecture seule »). */
internal fun roleLisible(role: String, typeEspace: String): String =
        translate(RoleEspace.cleLibelle(role, typeEspace)).replaceFirstChar { it.titlecase() }

/** Recherche dans la liste de l'onglet : chaque mot doit figurer dans un champ (voir [lignesTrouvees]). */
@Composable
internal fun ChampRechercheAdmin(valeur: String, onChange: (String) -> Unit) =
        ChampRecherche(valeur, { onChange(it.take(200)) }, translate("admin.recherche"))

/** Lignes de [liste] dont les [champs], dans la langue affichée, contiennent tous les mots de [recherche]. */
@Composable
internal fun <T> lignesTrouvees(liste: List<T>, recherche: String, champs: (T) -> List<String?>): List<T> =
        remember(liste, recherche, LocalizationManager.currentLocale) {
            liste.filter { Recherche.correspond(recherche, *champs(it).toTypedArray()) }
        }

/** Résultat de la recherche : « n sur total », seulement quand la recherche retire des lignes. */
@Composable
internal fun CompteRecherche(trouves: Int, total: Int) {
    if (trouves < total) TexteDiscret(translate("admin.recherche.resultat", trouves.toString(), total.toString()))
}

/** Filtre par statut : une rangée de boutons défilante, le statut courant en plein. */
@Composable
internal fun FiltreStatut(statuts: List<String>, courant: String, prefixe: String, onChoisir: (String) -> Unit) =
        ChoixEnBoutons(statuts, courant, { libelle(prefixe, it) }, onChoisir)

/** Choix unique en rangée de boutons défilante : le choix [courant] en plein, sans effet. */
@Composable
internal fun <T> ChoixEnBoutons(choix: List<T>, courant: T, texte: (T) -> String, onChoisir: (T) -> Unit) =
        RangeeDefilante {
            choix.forEach { valeur ->
                if (valeur == courant) BoutonPrincipal(texte(valeur)) {}
                else BoutonContour(texte(valeur)) { onChoisir(valeur) }
            }
        }

/** Refus d'une inscription ou d'une demande ; le motif, obligatoire, est transmis à [onRefuser]. */
@Composable
internal fun DialogueRefus(titre: String, onFermer: () -> Unit, onRefuser: (motif: String) -> Unit) {
    var motif by remember(titre) { mutableStateOf("") }
    DialogueFormulaire(
            titre, translate("admin.comptes.refuser"), motif.isNotBlank(), onFermer, destructif = true,
            onConfirmer = { onRefuser(motif); onFermer() }
    ) {
        Text(translate("admin.comptes.refus.aide"), style = MaterialTheme.typography.body2)
        ChampTexte(
                value = motif, onValueChange = { motif = it.take(2000) }, minLines = 3,
                label = { Text(translate("admin.comptes.refus.motif")) }, modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Une ligne du journal d'administration : date et action, puis auteur, cible, espace et détails. */
@Composable
internal fun LigneJournal(entree: EntreeJournal) {
    Column(Modifier.fillMaxWidth()) {
        Text(
                "${dateHeureIsoLisible(entree.createdAt)} · ${libelle("admin.journal.action", entree.action)}",
                style = MaterialTheme.typography.body2
        )
        // L'espace est déjà nommé : son identifiant n'est pas répété
        val details = (entree.details as? JsonObject)?.entries
                ?.filterNot { it.key == "workspaceId" && entree.workspaceName != null }
                ?.joinToString(", ") { (colonne, valeur) -> "$colonne = ${valeurLisible(valeur)}" }
        TexteDiscret(listOfNotNull(
                entree.adminName?.let { translate("admin.journal.par", it) } ?: entree.adminId
                        ?: translate("admin.journal.systeme"),
                entree.targetName ?: entree.targetId?.let { "${entree.targetType.orEmpty()} $it".trim() },
                entree.workspaceName,
                details?.takeIf { it.isNotEmpty() }
        ).joinToString(" · "))
    }
}
