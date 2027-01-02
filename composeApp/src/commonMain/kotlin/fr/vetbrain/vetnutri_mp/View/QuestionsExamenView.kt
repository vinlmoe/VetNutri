package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.CaseACocher
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.LigneRadio
import fr.vetbrain.vetnutri_mp.Components.PuceFiltre
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Data.corrigerLesReponses
import fr.vetbrain.vetnutri_mp.Examens.CasDonne
import fr.vetbrain.vetnutri_mp.Examens.ChoixPropose
import fr.vetbrain.vetnutri_mp.Examens.CasCorrige
import fr.vetbrain.vetnutri_mp.Examens.CasDEpreuve
import fr.vetbrain.vetnutri_mp.Examens.DetailNotePubliee
import fr.vetbrain.vetnutri_mp.Examens.MomentQuestion
import fr.vetbrain.vetnutri_mp.Examens.QuestionExamen
import fr.vetbrain.vetnutri_mp.Examens.QuestionPosee
import fr.vetbrain.vetnutri_mp.Examens.ReponseQuestion
import fr.vetbrain.vetnutri_mp.Examens.SessionExamen
import fr.vetbrain.vetnutri_mp.Examens.TypeQuestion
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.ViewModel.SessionExamenViewModel

private const val REPONSE_MAX = 5000

/** Au-delà, les lignes deviennent trop longues à lire. */
private val LARGEUR_LECTURE = 800.dp

// ---- Enseignant

/** Questions de l'épreuve, et leur saisie tant qu'aucun étudiant n'est entré. */
@Composable
internal fun LesQuestions(viewModel: SessionExamenViewModel, session: SessionExamen, occupe: Boolean) {
    var ouverte by remember { mutableStateOf<QuestionExamen?>(null) }
    var aRetirer by remember { mutableStateOf<QuestionExamen?>(null) }
    val questions = session.questions
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (questions.isEmpty()) translate("epreuve.questions.aucune")
            else translate("epreuve.questions.bilan", questions.size.toString(), pts(questions.sumOf { it.points })),
            Modifier.weight(1f), fontWeight = FontWeight.Medium
        )
        if (!session.commencee) OutlinedButton(onClick = { ouverte = QuestionExamen(genUUID()) }, enabled = !occupe) {
            Text(translate("epreuve.questions.ajouter"))
        }
    }
    questions.forEachIndexed { i, q ->
        key(q.id) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${i + 1}. ${q.text}", style = MaterialTheme.typography.body2, maxLines = 2)
                    val cas = session.cases.firstOrNull { it.id == q.caseId }
                    TexteDiscret(
                        listOfNotNull(
                            translate("epreuve.questions.type.${q.type}"),
                            translate("epreuve.questions.moment.${q.placement}"),
                            translate("epreuve.questions.points", pts(q.points)),
                            cas?.let { translate("epreuve.cas.numero", it.number.toString()) }
                        ).joinToString(" · ")
                    )
                }
                if (!session.commencee) {
                    if (i > 0) IconButton(onClick = { viewModel.monter(q.id) }, enabled = !occupe) {
                        Icon(Icons.Default.ArrowUpward, translate("epreuve.questions.monter"))
                    }
                    TextButton(onClick = { ouverte = q }, enabled = !occupe) { Text(translate("general.edit")) }
                    TextButton(onClick = { aRetirer = q }, enabled = !occupe) {
                        Text(translate("epreuve.etudiant.retirer"))
                    }
                }
            }
        }
    }
    ouverte?.let { q ->
        SaisieQuestion(q, session.cases, onFermer = { ouverte = null }) {
            ouverte = null
            viewModel.enregistrer(it)
        }
    }
    aRetirer?.let { q ->
        ConfirmDialog(
            title = translate("epreuve.questions.retirer"),
            message = q.text,
            onConfirm = {
                aRetirer = null
                viewModel.retirerLaQuestion(q.id)
            },
            onDismiss = { aRetirer = null }
        )
    }
}

@Composable
private fun SaisieQuestion(
    initiale: QuestionExamen, cas: List<CasDonne>, onFermer: () -> Unit, onValider: (QuestionExamen) -> Unit
) {
    var q by remember { mutableStateOf(initiale) }
    var points by remember { mutableStateOf(pts(initiale.points)) }
    val saisie = q.copy(points = points.enNombre() ?: 0.0)
    DialogueAdaptatif(
        titre = translate("epreuve.questions.titre"),
        onDismiss = onFermer,
        boutons = {
            TextButton(onClick = onFermer) { Text(translate("general.cancel")) }
            BoutonPrincipal(translate("general.save"), enabled = saisie.complete, onClick = { onValider(saisie) })
        }
    ) {
        Puces(TypeQuestion.TOUS, q.type, { translate("epreuve.questions.type.$it") }) { type ->
            // Un nouveau choix part de deux réponses à remplir ; un choix unique n'a qu'une bonne réponse
            val choix = q.choices.ifEmpty { listOf(ChoixPropose(), ChoixPropose()) }
            val bonne = choix.indexOfFirst { it.correct }
            q = q.copy(
                type = type,
                choices = when (type) {
                    TypeQuestion.COURTE -> q.choices
                    TypeQuestion.UN_CHOIX -> choix.mapIndexed { i, c -> c.copy(correct = i == bonne) }
                    else -> choix
                }
            )
        }
        Puces(MomentQuestion.TOUS, q.placement, { translate("epreuve.questions.moment.$it") }) { q = q.copy(placement = it) }
        TexteDiscret(translate("epreuve.questions.moment.aide.${q.placement}"))
        if (cas.size > 1) {
            Puces(
                listOf(null) + cas, cas.firstOrNull { it.id == q.caseId },
                { it?.let { c -> translate("epreuve.cas.numero", c.number.toString()) } ?: translate("epreuve.questions.tousLesCas") }
            ) { q = q.copy(caseId = it?.id) }
        }
        ChampTexte(
            value = q.text, onValueChange = { q = q.copy(text = it.take(2000)) },
            label = { Text(translate("epreuve.questions.enonce")) }, minLines = 2, modifier = Modifier.fillMaxWidth()
        )
        ChampTexte(
            value = points, onValueChange = { points = it.take(6) }, singleLine = true,
            label = { Text(translate("epreuve.questions.surPoints")) }, modifier = Modifier.width(160.dp),
            isError = (points.enNombre() ?: 0.0).let { it <= 0.0 || it > QuestionExamen.POINTS_MAX },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        )
        if (q.type == TypeQuestion.COURTE) {
            ChampTexte(
                value = q.expected, onValueChange = { q = q.copy(expected = it.take(2000)) }, minLines = 2,
                label = { Text(translate("epreuve.questions.attendue")) }, modifier = Modifier.fillMaxWidth()
            )
            TexteDiscret(translate("epreuve.questions.attendue.aide"))
        } else SaisieDesChoix(q) { q = it }
    }
}

@Composable
private fun SaisieDesChoix(q: QuestionExamen, onChange: (QuestionExamen) -> Unit) {
    val unique = q.type == TypeQuestion.UN_CHOIX
    fun changer(rang: Int, c: ChoixPropose) = onChange(
        q.copy(choices = q.choices.mapIndexed { i, autre ->
            if (i == rang) c else if (unique && c.correct) autre.copy(correct = false) else autre
        })
    )
    TexteDiscret(translate(if (unique) "epreuve.questions.cocherLaBonne" else "epreuve.questions.cocherLesBonnes"))
    q.choices.forEachIndexed { i, c ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CaseACocher(c.correct, { changer(i, c.copy(correct = it)) })
            ChampTexte(
                value = c.text, onValueChange = { changer(i, c.copy(text = it.take(500))) }, singleLine = true,
                label = { Text(translate("epreuve.questions.choix", (i + 1).toString())) },
                modifier = Modifier.weight(1f)
            )
            if (q.choices.size > 2) IconButton(
                onClick = { onChange(q.copy(choices = q.choices.filterIndexed { j, _ -> j != i })) }
            ) { Icon(Icons.Default.Close, translate("epreuve.etudiant.retirer")) }
        }
    }
    if (q.choices.size < QuestionExamen.CHOIX_MAX)
        TextButton(onClick = { onChange(q.copy(choices = q.choices + ChoixPropose())) }) {
            Text(translate("epreuve.questions.choix.ajouter"))
        }
    if (!unique) LigneACocher(translate("epreuve.questions.partiel"), q.partial, { onChange(q.copy(partial = it)) })
}

@Composable
internal fun <T> Puces(valeurs: List<T>, choisie: T, libelle: @Composable (T) -> String, onChoix: (T) -> Unit) =
    FlowRow(mainAxisSpacing = 8.dp, crossAxisSpacing = 8.dp) {
        valeurs.forEach { PuceFiltre(libelle(it), it == choisie, { onChoix(it) }) }
    }

// ---- Étudiant

/** Questions de l'épreuve, dans le menu de la fiche. */
@Composable
internal fun PanneauQuestions(
    cas: CasDEpreuve,
    reponses: Map<String, ReponseQuestion>,
    onRepondre: (String, ReponseQuestion) -> Unit,
    modifier: Modifier = Modifier
) = Column(
    modifier.verticalScroll(rememberScrollState()).padding(16.dp).widthIn(max = LARGEUR_LECTURE), verticalArrangement = Arrangement.spacedBy(16.dp)
) {
    Text(translate("epreuve.questions"), style = MaterialTheme.typography.h6, color = VetNutriColors.PrimaryVariant)
    if (cas.aValider) TexteDiscret(translate("epreuve.questions.suite"), MaterialTheme.typography.body2)
    if (cas.valide) TexteDiscret(translate("epreuve.cas.valide"), MaterialTheme.typography.body2)
    // Celles d'après le cas d'abord, une fois données : les autres ne changent plus
    val (ouvertes, fermees) = cas.questions.partition(cas::ouverte)
    (ouvertes + fermees).forEach { q ->
        key(q.id) {
            UneQuestion(
                q, cas.questions.indexOf(q) + 1, reponses[q.id] ?: ReponseQuestion(), cas.ouverte(q)
            ) { onRepondre(q.id, it) }
        }
    }
}

@Composable
private fun UneQuestion(
    q: QuestionPosee, numero: Int, reponse: ReponseQuestion, ouverte: Boolean, onReponse: (ReponseQuestion) -> Unit
) = Column(Modifier.fillMaxWidth()) {
    Text("$numero. ${q.text}", fontWeight = FontWeight.Medium, style = MaterialTheme.typography.body1)
    TexteDiscret(
        listOfNotNull(
            translate("epreuve.questions.points", pts(q.points)),
            translate("epreuve.questions.plusieurs").takeIf { q.type == TypeQuestion.PLUSIEURS_CHOIX },
            translate("epreuve.questions.fermee").takeIf { !ouverte }
        ).joinToString(" · ")
    )
    if (q.type == TypeQuestion.COURTE) {
        ChampTexte(
            value = reponse.text.orEmpty(), onValueChange = { onReponse(ReponseQuestion(text = it.take(REPONSE_MAX))) },
            enabled = ouverte, label = { Text(translate("epreuve.questions.reponse")) }, minLines = 2,
            modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)
        )
        return@Column
    }
    val coches = reponse.choices.orEmpty()
    q.choices.forEachIndexed { i, texte ->
        if (q.type == TypeQuestion.UN_CHOIX) LigneRadio(
            i in coches, { onReponse(ReponseQuestion(choices = listOf(i))) }, Modifier.fillMaxWidth(), ouverte
        ) { Text(texte, Modifier.weight(1f), style = MaterialTheme.typography.body2) }
        else LigneACocher(
            i in coches, { oui -> onReponse(ReponseQuestion(choices = if (oui) (coches + i).sorted() else coches - i)) },
            Modifier.fillMaxWidth(), ouverte
        ) { Text(texte, Modifier.weight(1f), style = MaterialTheme.typography.body2) }
    }
}

/** Correction d'une copie, montrée à son auteur : note, critères, puis ses réponses et ce qui était attendu. */
@Composable
internal fun PanneauCorrection(corrigee: CasCorrige, modifier: Modifier = Modifier) = Column(
    modifier.verticalScroll(rememberScrollState()).padding(16.dp).widthIn(max = LARGEUR_LECTURE), verticalArrangement = Arrangement.spacedBy(12.dp)
) {
    val note = corrigee.result
    Text(
        if (note == null) translate("epreuve.relecture.sansNote")
        else translate("examens.note", pts(note.score), pts(note.maxScore)),
        style = MaterialTheme.typography.h6, color = VetNutriColors.PrimaryVariant
    )
    if (note?.outdated == true)
        Text(translate("examens.noteAncienneRemise", note.gradedAttempt.toString()), color = VetNutriColors.Avertissement)
    note?.comment?.let { Text(it, style = MaterialTheme.typography.body2) }
    corrigee.criteres.forEach { c -> LigneNotee(c.label, c) }
    val questions = corrigee.answers?.let(::corrigerLesReponses).orEmpty()
    if (questions.isNotEmpty()) Text(
        translate("epreuve.questions"), style = MaterialTheme.typography.h6, color = VetNutriColors.PrimaryVariant
    )
    questions.forEachIndexed { i, q ->
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            LigneNotee("${i + 1}. ${q.text}", corrigee.notesDesQuestions.getOrNull(i))
            Text(
                if (q.answer.isBlank()) translate("notation.questions.sansReponse")
                else translate("epreuve.relecture.reponse", q.answer),
                style = MaterialTheme.typography.body2
            )
            if (q.expected.isNotBlank()) Text(
                translate("notation.questions.attendue", q.expected),
                color = VetNutriColors.Conforme, style = MaterialTheme.typography.body2
            )
        }
    }
}

/** Intitulé, et points obtenus s'il y en a. */
@Composable
private fun LigneNotee(intitule: String, note: DetailNotePubliee?) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(intitule, Modifier.weight(1f), fontWeight = FontWeight.Medium, style = MaterialTheme.typography.body2)
        if (note != null) Text(
            "${pts(note.points)} / ${pts(note.maxPoints)}", style = MaterialTheme.typography.body2,
            color = when {
                note.ok -> VetNutriColors.Conforme
                note.points > 0.0 -> VetNutriColors.Avertissement
                else -> VetNutriColors.Error
            }
        )
    }
