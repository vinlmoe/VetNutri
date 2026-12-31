package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fr.vetbrain.vetnutri_mp.Components.Bandeau
import fr.vetbrain.vetnutri_mp.Components.ChampListe
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.TexteReference
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Components.lien
import fr.vetbrain.vetnutri_mp.Components.rememberOuvrirAdresse
import fr.vetbrain.vetnutri_mp.Data.AppuiPublication
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.CinetiqueNutriment
import fr.vetbrain.vetnutri_mp.Data.LectureSource
import fr.vetbrain.vetnutri_mp.Data.ParametreCinetique
import fr.vetbrain.vetnutri_mp.Data.ParametresFabrication
import fr.vetbrain.vetnutri_mp.Data.PublicationThermique
import fr.vetbrain.vetnutri_mp.Data.SourcesThermiques
import fr.vetbrain.vetnutri_mp.Data.TraceConstante
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.FabricationAlimentViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.dans
import fr.vetbrain.vetnutri_mp.ViewModel.nomNutriment
import fr.vetbrain.vetnutri_mp.ViewModel.traces

/** « z 26 °C » ; sans valeur, pertes saisies étape par étape ou nutriment stable à la chaleur. */
private fun valeurConstante(t: TraceConstante): String = when {
    t.valeur == null && t.parametre == ParametreCinetique.PERTE -> translate("fabrication.parametre.PERTE.etapes")
    t.valeur == null && t.parametre == ParametreCinetique.D -> translate("fabrication.parametre.D.stable")
    else -> translate("fabrication.parametre.${t.parametre.name}.valeur", t.valeur?.let { nombreCourt(it, 1) } ?: "")
}

/** « Vitamine B1 · z 26 °C ». */
private fun nomConstante(t: TraceConstante): String = nomNutriment(t.nutriment) + " · " + valeurConstante(t)

/** Valeur que l'application proposait, quand l'utilisateur l'a changée. */
private fun ancienneValeur(t: TraceConstante): String =
    t.proposee?.takeIf { t.modifiee }
        ?.let { " " + translate("fabrication.publications.proposee", nombreCourt(it, 1)) }.orEmpty()

/** Ce que dit une publication, et comment elle a été lue (texte entier, résumé, citation). */
@Composable
private fun Constat(a: AppuiPublication) {
    Text(translate("fabrication.source.${a.cle}"), fontSize = 12.sp)
    Text(
        translate("fabrication.lecture.${a.lecture.name}"),
        fontSize = 11.sp,
        color = if (a.lecture == LectureSource.CITATION) VetNutriColors.Avertissement else couleurDiscrete()
    )
}

/** Onglet « Publications » : de chaque publication, ce qui en a été tiré ; et les constantes sans source. */
@Composable
internal fun OngletPublications(viewModel: FabricationAlimentViewModel, p: ParametresFabrication) {
    val bibliographie by viewModel.bibliographie.collectAsState()
    val traces = remember(p.cinetiques, bibliographie) { p.traces(bibliographie) }
    val parPublication = remember(traces) { SourcesThermiques.parPublication(traces) }

    Bandeau(translate("fabrication.publications.portee"), VetNutriColors.Avertissement, Icons.Default.Info)
    BilanSources(traces, parPublication.size)
    if (parPublication.isNotEmpty()) {
        val absentes = remember(parPublication, bibliographie) {
            parPublication.keys.count { it.dans(bibliographie) == null }
        }
        if (absentes == 0)
            LigneEtat(
                Icons.Default.CheckCircle, translate("fabrication.publications.dejaCopiees"), VetNutriColors.Conforme
            )
        else OutlinedButton(onClick = { viewModel.copierPublications() }) {
            Text(translate("fabrication.publications.copier", absentes.toString()), fontSize = 12.sp)
        }
    }
    ConstantesHorsPublication(traces)
    parPublication.forEach { (publication, appuis) ->
        CartePublication(publication) {
            appuis.groupBy({ it.second }, { it.first }).forEach { (appui, constantes) ->
                Text(
                    constantes.joinToString(" ; ", transform = ::nomConstante),
                    fontSize = 13.sp, fontWeight = FontWeight.Bold
                )
                Constat(appui)
            }
        }
    }
    val sanitaires = SourcesThermiques.reperes(p.procede, p.conservation)
    val comparaisons = SourcesThermiques.APPUIS.filter { a ->
        a.parametres.isEmpty() && p.cinetiques.any { it.active && it.nutriment in a.nutriments }
    }
    (sanitaires + comparaisons).forEach { a -> CartePublication(a.publication) { Constat(a) } }
}

/** Constantes sourcées, publications utilisées, et constantes connues par une citation seulement. */
@Composable
private fun BilanSources(traces: List<TraceConstante>, publications: Int) {
    val sourcees = traces.count { !it.sansSource }
    val aVerifier = traces.count { t ->
        t.citation == null && t.appuis.isNotEmpty() && t.appuis.all { it.lecture == LectureSource.CITATION }
    }
    FlowRow(mainAxisSpacing = 8.dp, crossAxisSpacing = 8.dp) {
        Indicateur(translate("fabrication.publications.sourcees"), "$sourcees / ${traces.size}", null)
        Indicateur(translate("fabrication.publications.utilisees"), publications.toString(), null)
        if (aVerifier > 0) Indicateur(
            translate("fabrication.publications.aVerifier"), aVerifier.toString(), null,
            couleur = VetNutriColors.Avertissement
        )
    }
}

/** Constantes sans source, puis celles que l'utilisateur tire d'une référence à lui. */
@Composable
private fun ConstantesHorsPublication(traces: List<TraceConstante>) {
    val sansSource = traces.filter { it.sansSource }
    if (sansSource.isNotEmpty()) CarteResultat(
        translate("fabrication.publications.sansSourceTitre", sansSource.size.toString()),
        translate("fabrication.publications.sansSourceAide")
    ) {
        sansSource.forEach {
            LigneEtat(Icons.Default.Warning, nomConstante(it) + ancienneValeur(it), VetNutriColors.Avertissement)
        }
    }
    val citees = traces.filter { it.citation != null }
    if (citees.isNotEmpty()) CarteResultat(translate("fabrication.publications.citees")) {
        citees.groupBy { it.citation }.forEach { (reference, constantes) ->
            reference?.let {
                TexteCitation(it, LocalTextStyle.current.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold))
            }
            constantes.forEach {
                Text(nomConstante(it) + if (it.note.isBlank()) "" else " — ${it.note}", fontSize = 12.sp)
            }
        }
    }
}

/** Une publication, son lien, et ce qui en a été tiré. */
@Composable
private fun CartePublication(p: PublicationThermique, contenu: @Composable ColumnScope.() -> Unit) {
    val ouvrir = rememberOuvrirAdresse()
    CarteResultat(p.citationCourte) {
        Text(
            listOf(p.titre, p.revue).filter { it.isNotBlank() && it != p.citationCourte }.joinToString(". "),
            fontSize = 12.sp, color = couleurDiscrete()
        )
        contenu()
        TextButton(onClick = { ouvrir(p.adresse) }, contentPadding = PaddingValues(horizontal = 4.dp)) {
            Text(translate("biblioRef.ouvrir"), fontSize = 12.sp)
        }
    }
}

private fun libelleReference(r: BiblioRef): String = r.completeRef.ifBlank { r.toString() }

/** Référence de la bibliographie, ses adresses cliquables, précédée du texte [avant]. */
@Composable
private fun TexteCitation(r: BiblioRef, style: TextStyle, avant: String = "") =
    TexteReference(r.copy(completeRef = avant + libelleReference(r)), style = style)

/** D'où vient chaque valeur d'un nutriment, et la référence que l'utilisateur cite pour les siennes. */
@Composable
internal fun OrigineConstantes(
    c: CinetiqueNutriment,
    bibliographie: List<BiblioRef>,
    cle: String,
    onModifier: ((CinetiqueNutriment) -> CinetiqueNutriment) -> Unit
) {
    val traces = remember(c, bibliographie) {
        SourcesThermiques.traces(c, bibliographie.associateBy { it.uuid })
    }
    if (traces.isNotEmpty()) TitreSection(translate("fabrication.publications.origine"))
    traces.forEach { OrigineConstante(it) }
    // Proposé dès qu'une valeur n'est plus celle d'une publication
    if (traces.any { it.appuis.isEmpty() } || c.biblioRefId != null || c.note.isNotEmpty())
        ReferenceCitee(c, bibliographie, cle, onModifier)
}

/** Publications d'une constante, référence citée par l'utilisateur, ou alerte faute de source. */
@Composable
private fun OrigineConstante(t: TraceConstante) {
    val ouvrir = rememberOuvrirAdresse()
    val valeur = valeurConstante(t) + deuxPoints() + " "
    when {
        t.appuis.isNotEmpty() -> Text(
            buildAnnotatedString {
                append(valeur)
                t.appuis.forEachIndexed { i, a ->
                    if (i > 0) append(" ; ")
                    lien(a.publication.citationCourte, a.publication.adresse, ouvrir)
                }
            },
            fontSize = 12.sp
        )
        t.citation != null -> TexteCitation(t.citation, LocalTextStyle.current.copy(fontSize = 12.sp), valeur)
        else -> LigneEtat(
            Icons.Default.Warning,
            valeur + translate("fabrication.publications.sansSource") + ancienneValeur(t),
            VetNutriColors.Avertissement
        )
    }
}

/** Référence et note de l'utilisateur pour les valeurs qu'il a saisies. */
@Composable
private fun ReferenceCitee(
    c: CinetiqueNutriment,
    bibliographie: List<BiblioRef>,
    cle: String,
    onModifier: ((CinetiqueNutriment) -> CinetiqueNutriment) -> Unit
) {
    var choix by remember { mutableStateOf(false) }
    ChampListe(
        valeur = c.biblioRefId?.let { id ->
            bibliographie.firstOrNull { it.uuid == id }?.let(::libelleReference)
                ?: translate("fabrication.publications.introuvable")
        } ?: "",
        libelle = translate("fabrication.publications.reference"),
        action = translate("fabrication.publications.choisir"),
        onOuvrir = { choix = true },
        modifier = Modifier.fillMaxWidth(),
        onEffacer = if (c.biblioRefId == null) null else ({ onModifier { it.copy(biblioRefId = null) } }),
        actionEffacer = translate("fabrication.publications.retirer")
    )
    var note by remember(cle) { mutableStateOf(c.note) }
    ChampTexte(
        value = note,
        onValueChange = { v ->
            note = v
            onModifier { it.copy(note = v) }
        },
        label = { Text(translate("fabrication.publications.note"), fontSize = 11.sp) },
        modifier = Modifier.fillMaxWidth()
    )
    if (choix) DialogueChoixReference(bibliographie, onDismiss = { choix = false }) { r ->
        onModifier { it.copy(biblioRefId = r.uuid) }
        choix = false
    }
}

/** Choix d'une référence de la bibliographie, avec recherche. */
@Composable
private fun DialogueChoixReference(
    bibliographie: List<BiblioRef>,
    onDismiss: () -> Unit,
    onChoix: (BiblioRef) -> Unit
) {
    var recherche by remember { mutableStateOf("") }
    val trouvees = remember(bibliographie, recherche) {
        bibliographie.filter { Recherche.correspond(recherche, it.firstAuthor, it.completeRef, it.year.toString()) }
            .sortedBy { it.firstAuthor.lowercase() }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(Modifier.fillMaxWidth(0.9f).widthIn(max = 720.dp).fillMaxHeight(0.85f), elevation = 8.dp) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        translate("fabrication.publications.choisir"),
                        style = MaterialTheme.typography.h6, modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = translate("general.close"))
                    }
                }
                ChampTexte(
                    value = recherche,
                    onValueChange = { recherche = it },
                    singleLine = true,
                    label = { Text(translate("fabrication.publications.rechercher")) },
                    modifier = Modifier.fillMaxWidth()
                )
                if (trouvees.isEmpty()) Aide(translate("fabrication.publications.aucuneReference"))
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(trouvees, key = { it.uuid }) { r -> LigneReference(r) { onChoix(r) } }
                }
            }
        }
    }
}

/** Une référence à choisir : auteur et année, puis référence complète. */
@Composable
private fun LigneReference(r: BiblioRef, onChoix: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onChoix).heightIn(min = 48.dp).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(r.toString(), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        if (r.completeRef.isNotBlank()) Text(
            r.completeRef,
            fontSize = 12.sp, color = couleurDiscrete(), maxLines = 2, overflow = TextOverflow.Ellipsis
        )
    }
    Divider()
}
