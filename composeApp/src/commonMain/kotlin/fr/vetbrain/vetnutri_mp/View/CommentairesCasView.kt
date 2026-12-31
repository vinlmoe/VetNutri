package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Cas.AncreCas
import fr.vetbrain.vetnutri_mp.Cas.CasEnvoye
import fr.vetbrain.vetnutri_mp.Cas.CommentaireCas
import fr.vetbrain.vetnutri_mp.Cas.NatureCommentaire
import fr.vetbrain.vetnutri_mp.Cas.nomOuInconnu
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.DialogueFormulaire
import fr.vetbrain.vetnutri_mp.Components.LigneRadio
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.ElementCas
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.elementsDuCas
import fr.vetbrain.vetnutri_mp.Data.identifiantDansLeCas
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.Utils.enTexte
import fr.vetbrain.vetnutri_mp.ViewModel.CasViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.EcranCas

/** Point d'accroche du commentaire en cours de saisie. */
private data class SaisieCommentaire(
    val ancre: String,
    val ancreId: String?,
    val libelle: String,
    val parentId: String? = null
)

/**
 * Bandeau de la fiche animal qui montre un cas : titre, auteur, nature (figé ou vivant) et accès
 * aux commentaires. [onActualiser] (auteur) : renvoie la fiche maintenant (cas vivant), ou envoie
 * la fiche du moment dans le même fil (cas figé, « Mettre à jour le cas »).
 */
@Composable
fun BandeauCas(
    ecran: EcranCas,
    cas: CasEnvoye,
    panneauOuvert: Boolean,
    onPanneau: () -> Unit,
    onActualiser: (() -> Unit)?
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
            .background(VetNutriColors.Primary.copy(alpha = 0.08f))
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Icon(
            Icons.Default.RateReview, contentDescription = null, tint = VetNutriColors.Primary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                cas.title, style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                listOfNotNull(
                    if (cas.mine) translate("cas.envoyeParMoi") else auteurDuCas(cas),
                    natureDuCas(cas),
                    translate("cas.anonymise").takeIf { cas.anonymized && !cas.mine }
                ).joinToString(" · "),
                style = MaterialTheme.typography.caption, color = Color.Gray,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        onActualiser?.let {
            TextButton(onClick = it, enabled = !ecran.chargement) {
                Text(translate(if (cas.live) "cas.vivant.actualiser" else "cas.miseAJour"))
            }
        }
        TextButton(onClick = onPanneau) {
            val aTraiter = ecran.commentaires.count { it.parentId == null && !it.resolved }
            Text(
                translate(
                    if (panneauOuvert) "cas.panneau.masquer" else "cas.panneau.montrer",
                    ecran.commentaires.size.toString(), aTraiter.toString()
                )
            )
        }
    }
}

@Composable
private fun TitreDuPanneau(texte: String) =
    Text(texte, style = MaterialTheme.typography.subtitle2, fontWeight = FontWeight.Bold)

/**
 * Commentaires d'un cas, à côté de la fiche animal : sur l'ensemble du cas, sur la consultation
 * et la ration affichées (et chacun de ses aliments), puis ceux des autres éléments de la fiche,
 * qu'[onAfficher] montre. Les accroches sont les identifiants de la fiche de l'auteur
 * ([identifiantDansLeCas]) : les mêmes pour l'auteur et pour chaque lecteur.
 */
@Composable
fun PanneauCommentairesCas(
    ecran: EcranCas,
    cas: CasEnvoye,
    viewModel: CasViewModel,
    animal: AnimalEv,
    consultation: ConsultationEv?,
    ration: Ration?,
    onAfficher: (ConsultationEv, rationId: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var saisie by remember { mutableStateOf<SaisieCommentaire?>(null) }

    @Composable
    fun Bloc(ancre: String, ancreId: String?, libelle: String, discret: Boolean = false) =
        BlocCommentaires(ecran, ancre, ancreId, libelle, viewModel, discret) { saisie = it }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(AppSizes.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        EnTeteDuPanneau(ecran, cas)
        TitreDuPanneau(translate("cas.panneau.ensemble"))
        Bloc(AncreCas.CAS, null, translate("cas.general"))

        val affiches = mutableSetOf<Pair<String, String?>>(AncreCas.CAS to null)
        consultation?.let { c ->
            val id = identifiantDansLeCas(c.uuid)
            affiches += AncreCas.CONSULTATION to id
            Divider()
            TitreDuPanneau(translate("cas.panneau.consultation", libelleConsultation(c)))
            Bloc(AncreCas.CONSULTATION, id, translate("cas.consultation"))
        }
        ration?.let { r ->
            val id = identifiantDansLeCas(r.uuid)
            affiches += AncreCas.RATION to id
            Divider()
            TitreDuPanneau(translate("cas.panneau.ration", libelleRation(r)))
            Bloc(AncreCas.RATION, id, libelleRation(r))
            r.alimentMutableList.forEach { ligne ->
                val idLigne = identifiantDansLeCas(ligne.uuid)
                affiches += AncreCas.LIGNE to idLigne
                val nom = ligne.aliment?.nom?.takeIf { it.isNotBlank() } ?: translate("cas.aliment")
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(nom, style = MaterialTheme.typography.body2, modifier = Modifier.weight(1f))
                    Text(
                        translate("cas.quantite", ligne.quantite.toString()),
                        style = MaterialTheme.typography.caption
                    )
                }
                Bloc(AncreCas.LIGNE, idLigne, nom, discret = true)
            }
        }

        // Commentaires des éléments qui ne sont pas à l'écran : nommés, et affichables d'un clic
        val ailleurs = ecran.commentaires.filter { it.parentId == null }.map { it.anchorType to it.anchorId }
            .distinct().filter { it !in affiches }
        if (ailleurs.isNotEmpty()) {
            // Éléments lus dans le contenu du cas : la fiche ne charge les rations que de la consultation affichée
            val elements = remember(cas.id, cas.content) { elementsDuCas(cas.content) }
            Divider()
            TitreDuPanneau(translate("cas.panneau.ailleurs"))
            ailleurs.forEach { (type, id) ->
                val element = id?.let { elements[type to it] }
                val libelle = element?.let { libelleElement(it) } ?: translate("cas.panneau.elementAbsent")
                LigneElement(libelle, element, animal, onAfficher)
                Bloc(type, id, libelle, discret = true)
            }
        }
    }

    saisie?.let { cible ->
        DialogueCommentaire(
            cible,
            onEnvoyer = { nature, texte ->
                viewModel.commenter(cible.ancre, cible.ancreId, nature, texte, cible.parentId)
                saisie = null
            },
            onFermer = { saisie = null }
        )
    }
}

/** Titre, erreur, message de l'auteur et ce que voit chaque lecteur. */
@Composable
private fun EnTeteDuPanneau(ecran: EcranCas, cas: CasEnvoye) {
    Text(translate("cas.panneau.titre"), style = MaterialTheme.typography.h6)
    ecran.erreur?.let { Text(it, color = VetNutriColors.Error, style = MaterialTheme.typography.body2) }
    cas.message?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.body2) }
    TexteDiscret(translate(if (cas.live) "cas.vivant.aide" else "cas.fige"))
    // Les destinataires d'un même cas lisent les commentaires les uns des autres
    listOfNotNull(
        translate("cas.coauteur.aide").takeIf { cas.coauthor },
        cas.otherRecipients?.takeIf { it > 0 && !cas.mine }
            ?.let { translate("cas.panneau.autresLecteurs", it.toString()) }
    ).forEach { Text(it, style = MaterialTheme.typography.caption, color = VetNutriColors.Primary) }
}

/** Nom d'un élément absent de l'écran ; « Afficher » si la fiche a la consultation qui le porte. */
@Composable
private fun LigneElement(
    libelle: String,
    element: ElementCas?,
    animal: AnimalEv,
    onAfficher: (ConsultationEv, rationId: String?) -> Unit
) {
    // Identifiants préfixés dans une fiche de lecture
    val cible = element?.let { e ->
        animal.consultations.firstOrNull { identifiantDansLeCas(it.uuid) == e.consultationId }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            libelle, style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        if (element != null && cible != null) {
            val prefixe = cible.uuid.removeSuffix(element.consultationId)
            TextButton(onClick = { onAfficher(cible, element.rationId?.let { prefixe + it }) }) {
                Text(translate("cas.panneau.afficher"), style = MaterialTheme.typography.caption)
            }
        }
    }
}

internal fun libelleConsultation(c: ConsultationEv): String =
    listOfNotNull(c.date?.enTexte(), c.objectConsult.takeIf { it.isNotBlank() }).joinToString(" · ")
        .ifBlank { translate("cas.consultation") }

private fun libelleRation(r: Ration): String = r.name.ifBlank { translate("cas.ration") }

private fun libelleElement(e: ElementCas): String = listOfNotNull(
    e.date?.enTexte(),
    e.objet.takeIf { it.isNotBlank() && e.rationId == null },
    e.rationId?.let { e.ration?.takeIf { nom -> nom.isNotBlank() } ?: translate("cas.ration") },
    e.aliment?.let { it.ifBlank { translate("cas.aliment") } }
).joinToString(" · ").ifBlank { translate("cas.consultation") }

/** Commentaires accrochés à un élément, avec leurs réponses, et le bouton pour en ajouter un. */
@Composable
private fun BlocCommentaires(
    ecran: EcranCas,
    ancre: String,
    ancreId: String?,
    libelle: String,
    viewModel: CasViewModel,
    discret: Boolean,
    onSaisir: (SaisieCommentaire) -> Unit
) {
    val fils = ecran.commentaires.filter { it.anchorType == ancre && it.anchorId == ancreId }.groupBy { it.parentId }
    fils[null].orEmpty().forEach { commentaire ->
        Column(Modifier.fillMaxWidth().padding(start = AppSizes.paddingMedium)) {
            LigneCommentaire(commentaire, viewModel, ecran.chargement) {
                onSaisir(SaisieCommentaire(ancre, ancreId, libelle, parentId = commentaire.id))
            }
            fils[commentaire.id].orEmpty().forEach { reponse ->
                Column(Modifier.padding(start = AppSizes.paddingMedium)) {
                    LigneCommentaire(reponse, viewModel, ecran.chargement, null)
                }
            }
        }
    }
    TextButton(onClick = { onSaisir(SaisieCommentaire(ancre, ancreId, libelle)) }, enabled = !ecran.chargement) {
        Text(
            translate(if (discret) "cas.commenter.court" else "cas.commenter"),
            style = MaterialTheme.typography.caption
        )
    }
}

@Composable
private fun LigneCommentaire(
    commentaire: CommentaireCas,
    viewModel: CasViewModel,
    occupe: Boolean,
    onRepondre: (() -> Unit)?
) {
    val racine = commentaire.parentId == null
    var aSupprimer by remember(commentaire.id) { mutableStateOf(false) }
    if (aSupprimer) ConfirmDialog(
        title = translate("cas.commentaire.supprimer.titre"),
        // Le serveur efface aussi les réponses des autres comptes
        message = translate(
            if (racine) "cas.commentaire.supprimer.confirmer" else "cas.commentaire.supprimer.reponse"
        ),
        confirmText = translate("cas.commentaire.supprimer"),
        onConfirm = {
            aSupprimer = false
            viewModel.supprimerCommentaire(commentaire)
        },
        onDismiss = { aSupprimer = false },
        isDestructive = true
    )
    val couleur = when {
        commentaire.resolved -> Color.Gray
        commentaire.kind == NatureCommentaire.ERREUR -> VetNutriColors.Error
        commentaire.kind == NatureCommentaire.VALIDE -> VetNutriColors.Primary
        else -> MaterialTheme.colors.onSurface
    }
    Text(
        listOfNotNull(
            translate("cas.nature.${commentaire.kind}").takeIf { racine },
            nomOuInconnu(commentaire.author?.displayName),
            dateHeureIsoLisible(commentaire.createdAt),
            translate("cas.traite").takeIf { commentaire.resolved }
        ).joinToString(" · "),
        style = MaterialTheme.typography.caption, color = couleur, fontWeight = FontWeight.Medium
    )
    SelectionContainer { Text(commentaire.body, style = MaterialTheme.typography.body2) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        onRepondre?.let {
            TextButton(onClick = it, enabled = !occupe) {
                Text(translate("cas.repondre"), style = MaterialTheme.typography.caption)
            }
        }
        if (racine) {
            TextButton(onClick = { viewModel.traiter(commentaire, !commentaire.resolved) }, enabled = !occupe) {
                Text(
                    translate(if (commentaire.resolved) "cas.rouvrir" else "cas.marquerTraite"),
                    style = MaterialTheme.typography.caption
                )
            }
        }
        if (commentaire.mine) {
            IconButton(onClick = { aSupprimer = true }, enabled = !occupe, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Default.Delete, contentDescription = translate("cas.commentaire.supprimer"),
                    tint = VetNutriColors.Error, modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/** Saisie d'un commentaire (nature et texte) ou d'une réponse (texte seul). */
@Composable
private fun DialogueCommentaire(cible: SaisieCommentaire, onEnvoyer: (String, String) -> Unit, onFermer: () -> Unit) {
    var nature by remember { mutableStateOf(NatureCommentaire.REMARQUE) }
    var texte by remember { mutableStateOf("") }
    val racine = cible.parentId == null
    DialogueFormulaire(
        titre = translate(if (racine) "cas.commenter.titre" else "cas.repondre.titre", cible.libelle),
        confirmer = translate("cas.commentaire.envoyer"), actif = texte.isNotBlank(),
        onFermer = onFermer, onConfirmer = { onEnvoyer(nature, texte) }
    ) {
        if (racine) NatureCommentaire.TOUTES.forEach { valeur ->
            LigneRadio(translate("cas.nature.$valeur"), nature == valeur, { nature = valeur })
        }
        ChampTexte(
            value = texte, onValueChange = { texte = it.take(4000) }, minLines = 3,
            label = { Text(translate("cas.commentaire")) }, modifier = Modifier.fillMaxWidth()
        )
    }
}
