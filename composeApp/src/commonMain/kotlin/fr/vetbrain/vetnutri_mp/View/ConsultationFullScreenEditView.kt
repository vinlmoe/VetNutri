package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.AlertDialog
import androidx.compose.material.FloatingActionButton
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Scaffold
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AppDatePicker
import fr.vetbrain.vetnutri_mp.Components.AppTextField
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Components.RetourSysteme
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationKeyword
import fr.vetbrain.vetnutri_mp.Data.ManquesConsultation
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.TypeAnimalTroupeau
import fr.vetbrain.vetnutri_mp.Data.avecParametresType
import fr.vetbrain.vetnutri_mp.Data.manques
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Consultation
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.ConsultationEdit
import fr.vetbrain.vetnutri_mp.Localization.nombreLisible
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.VariablesEnergie
import fr.vetbrain.vetnutri_mp.Utils.enTexte
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate

private const val TAG = "ConsultationFullScreenEditView"

/** Liste de choix ouverte par-dessus l'éditeur. */
private enum class ListeOuverte { REFERENCE_GENERALE, MALADIES, MOTS_CLES }

/** Saisie en cours de [ouverte] et ce qui est affiché par-dessus l'éditeur. */
@Stable
private class EtatEditeur(private val ouverte: ConsultationEv) {
    // Toute saisie remplace la consultation par une copie : celle de l'ouverture reste intacte
    var saisie by mutableStateOf(ouverte)
        private set
    var listeOuverte by mutableStateOf<ListeOuverte?>(null)

    val modifiee: Boolean get() = saisie != ouverte
    val changer = { modification: (ConsultationEv) -> ConsultationEv -> saisie = modification(saisie) }

    val focusPoids = FocusRequester()
    val focusVariable = FocusRequester()
    val vueReferences = BringIntoViewRequester()

    /** Ouvre ou active le premier champ manquant, une fois l'alerte refermée. */
    suspend fun allerAu(manques: ManquesConsultation) {
        delay(150)
        try {
            when {
                manques.poids -> focusPoids.requestFocus()
                manques.referentiel -> {
                    vueReferences.bringIntoView()
                    listeOuverte = ListeOuverte.REFERENCE_GENERALE
                }
                manques.variables.isNotEmpty() -> focusVariable.requestFocus()
            }
        } catch (e: IllegalStateException) {
            // Champ pas encore à l'écran : l'utilisateur garde la main
            e.rethrowIfCancellation()
            AppLog.d(TAG, "Champ non atteint : ${e.message}")
        }
    }
}

/**
 * Éditeur d'une consultation, en plein écran. Quelle que soit la façon de le quitter, ce qui a été saisi est rendu à
 * [onBackPressed], complet ou non ; rien de saisi ou saisie abandonnée : [onCancel].
 */
@Composable
fun ConsultationFullScreenEditView(
    consultation: ConsultationEv,
    animalName: String = "",
    animalEspece: Espece? = null,
    availableReferences: List<ReferenceEv> = emptyList(),
    availableKeywords: List<ConsultationKeyword> = emptyList(),
    onBackPressed: (ConsultationEv) -> Unit,
    onCancel: () -> Unit,
    onLoadReferences: () -> Unit = {},
    onLoadKeywords: () -> Unit = {},
    onCreateKeyword: (ConsultationKeyword) -> Unit = {},
    /** Groupes d'un troupeau (null = individu) : l'état de chacun remplace les champs de l'individu. */
    typesTroupeau: List<TypeAnimalTroupeau>? = null,
    /** Consultation jamais enregistrée : quittée sans rien saisir, elle n'est pas créée. */
    nouvelle: Boolean = false,
    /** Consultation de suivi : créée à la demande de l'utilisateur, donc gardée même sans saisie. */
    suivi: Boolean = false,
    /** Dernier poids mesuré et sa date, rappelés sous le champ du poids. */
    poidsPrecedent: Pair<Double, LocalDate>? = null
) {
    val etat = remember(consultation) { EtatEditeur(consultation) }
    val saisie = etat.saisie
    val aEnregistrer = suivi || etat.modifiee
    // Lu une fois : la liste des consultations change pendant l'enregistrement
    val estNouvelle = remember(consultation.uuid) { nouvelle }

    var abandonDemande by remember { mutableStateOf(false) }
    // Ce qui manque, annoncé à la validation, puis le champ où l'alerte doit conduire
    var manquesAnnonces by remember { mutableStateOf<ManquesConsultation?>(null) }
    var champDemande by remember { mutableStateOf<ManquesConsultation?>(null) }

    val maladiesRetenues = remember(saisie.referencesMaladies, availableReferences) {
        availableReferences.filter { it.uuid in saisie.referencesMaladies }
    }
    val referenceGenerale = remember(saisie.referenceGeneraleId, availableReferences) {
        availableReferences.find { it.uuid == saisie.referenceGeneraleId }
    }

    LaunchedEffect(Unit) {
        onLoadReferences()
        onLoadKeywords()
    }

    // Faux une fois la saisie rendue ou abandonnée ; sinon, elle l'est quand l'écran disparaît
    var enregistrementAuto by remember { mutableStateOf(true) }
    val enregistrerEtQuitter = {
        enregistrementAuto = false
        if (aEnregistrer) onBackPressed(saisie) else onCancel()
    }
    val quitterEnEnregistrant by rememberUpdatedState(enregistrerEtQuitter)
    RetourSysteme(enregistrerEtQuitter)
    DisposableEffect(Unit) {
        onDispose { if (enregistrementAuto) quitterEnEnregistrant() }
    }

    LaunchedEffect(champDemande) {
        champDemande?.let { etat.allerAu(it) }
        champDemande = null
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            BarreEditeur(
                titre = when {
                    suivi -> translate("consultation.edit.followUpTitle")
                    estNouvelle -> translate(ConsultationEdit.NEW_TITLE)
                    else -> translate(ConsultationEdit.EDIT_TITLE)
                },
                sousTitre = animalName,
                onRetour = enregistrerEtQuitter,
                onAbandon = if (aEnregistrer) ({ abandonDemande = true }) else null
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    val groupesIncomplets = typesTroupeau?.let { types ->
                        groupesIncompletsTroupeau(types, saisie, availableReferences.takeIf { it.isNotEmpty() })
                    }
                    val manques = saisie.manques(availableReferences, groupesIncomplets)
                    if (manques.complete) enregistrerEtQuitter() else manquesAnnonces = manques
                },
                backgroundColor = VetNutriColors.Primary
            ) {
                Icon(
                    imageVector = AppIcons.Check,
                    contentDescription = translate(ConsultationEdit.CONFIRM_VALIDE),
                    tint = VetNutriColors.OnPrimary
                )
            }
        }
    ) { marges ->
        Column(
            modifier = Modifier.fillMaxSize()
                .padding(marges)
                .verticalScroll(rememberScrollState())
                .padding(AppSizes.paddingLarge),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
        ) {
            AppDatePicker(
                selectedDate = saisie.date,
                onDateSelected = { date -> etat.changer { it.copy(date = date) } },
                label = translate(Consultation.DATE),
                modifier = Modifier.fillMaxWidth()
            )
            if (typesTroupeau != null)
                ChampsDuTroupeau(etat, typesTroupeau, animalEspece, availableReferences, maladiesRetenues)
            else ChampsDeLIndividu(
                etat, animalEspece, availableReferences, referenceGenerale, maladiesRetenues, poidsPrecedent
            )

            AppTextField(
                value = saisie.objectConsult,
                onValueChange = { texte -> etat.changer { it.copy(objectConsult = texte) } },
                label = translate(Consultation.OBJECTIVE),
                leadingIcon = AppIcons.Info,
                modifier = Modifier.fillMaxWidth()
            )
            CarteMotsClesConsultation(
                consultation = saisie,
                motsCles = availableKeywords,
                onAjouter = { etat.listeOuverte = ListeOuverte.MOTS_CLES },
                changer = etat.changer
            )
            AppTextField(
                value = saisie.observation,
                onValueChange = { texte -> etat.changer { it.copy(observation = texte) } },
                label = translate(Consultation.OBSERVATION),
                leadingIcon = AppIcons.Info,
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                maxLines = 6,
                singleLine = false
            )
            // Troupeau : les coefficients sont définis par groupe
            if (typesTroupeau == null && availableReferences.isNotEmpty())
                CarteCoefficientsConsultation(saisie, referenceGenerale, etat.changer)
            Spacer(Modifier.height(AppSizes.paddingLarge))
        }
    }

    ListesDeChoix(etat, animalEspece, availableReferences, availableKeywords, onCreateKeyword)

    manquesAnnonces?.let { manques ->
        DialogueManques(
            manques = manques,
            onFermer = { manquesAnnonces = null },
            onCompleter = { champDemande = manques },
            onPlusTard = enregistrerEtQuitter
        )
    }

    if (abandonDemande) ConfirmDialog(
        title = translate(ConsultationEdit.CANCEL_DIALOG_TITLE),
        message = translate("consultation.edit.abandonDesc"),
        onConfirm = {
            enregistrementAuto = false
            abandonDemande = false
            onCancel()
        },
        onDismiss = { abandonDemande = false },
        confirmText = translate(ConsultationEdit.CANCEL_DIALOG_CONFIRM),
        dismissText = translate(ConsultationEdit.CANCEL_DIALOG_CONTINUE)
    )
}

/** État de chaque groupe d'un troupeau. */
@Composable
private fun ChampsDuTroupeau(
    etat: EtatEditeur,
    types: List<TypeAnimalTroupeau>,
    especeAnimal: Espece?,
    references: List<ReferenceEv>,
    maladies: List<ReferenceEv>
) {
    // Triés une fois pour tous les groupes
    val generales = remember(references) { references.filter { !it.maladie }.sortedBy { it.nom } }
    EditeurEtatTroupeau(
        types = types,
        consultation = etat.saisie,
        referencesDuGroupe = { type ->
            val espece = type.especeEnum() ?: especeAnimal
            // Espèce inconnue : proposer tous les référentiels la ferait passer pour une autre
            generales.filter { it.espece.memeEspece(espece) }
                .ifEmpty { if (espece == Espece.INCONNUE) emptyList() else generales }
        },
        onChange = { parametres -> etat.changer { it.avecParametresType(parametres) } },
        modifier = Modifier.fillMaxWidth(),
        maladies = maladies
    )
}

/** Poids, référentiels, variables et état corporel d'un animal seul. */
@Composable
private fun ChampsDeLIndividu(
    etat: EtatEditeur,
    especeAnimal: Espece?,
    references: List<ReferenceEv>,
    referenceGenerale: ReferenceEv?,
    maladies: List<ReferenceEv>,
    poidsPrecedent: Pair<Double, LocalDate>?
) {
    val saisie = etat.saisie
    ChampNombrePositif(
        valeur = saisie.weight,
        onValeur = { poids -> etat.changer { it.copy(weight = poids) } },
        libelle = translate("consultation.edit.weightLabel"),
        icone = AppIcons.Weight,
        modifier = Modifier.fillMaxWidth(),
        messageErreur = translate(ConsultationEdit.FORMAT_WEIGHT_ERROR),
        focus = etat.focusPoids
    ) { poidsPrecedent?.let { (poids, date) -> RappelDuPoids(poids, date) } }
    CarteReferencesConsultation(
        consultation = saisie,
        references = references,
        referenceGenerale = referenceGenerale,
        onChoisirGenerale = { etat.listeOuverte = ListeOuverte.REFERENCE_GENERALE },
        onAjouterMaladie = { etat.listeOuverte = ListeOuverte.MALADIES },
        changer = etat.changer,
        modifier = Modifier.bringIntoViewRequester(etat.vueReferences)
    )
    VariablesSupplementairesConsultation(
        consultation = saisie,
        variables = remember(referenceGenerale, maladies) {
            VariablesEnergie.variablesRequises(referenceGenerale, maladies)
        },
        focusPremiere = etat.focusVariable,
        changer = etat.changer
    )
    CarteConsultation(translate(ConsultationEdit.BCS_SECTION_TITLE)) {
        SelecteurNec(saisie.BCS) { nec -> etat.changer { it.copy(BCS = nec) } }
    }
    LignePoidsIdealConsultation(saisie, especeAnimal, etat.changer)
}

/** Référentiels de l'espèce et mots-clés à choisir, dans la liste ouverte. */
@Composable
private fun ListesDeChoix(
    etat: EtatEditeur,
    especeAnimal: Espece?,
    references: List<ReferenceEv>,
    motsCles: List<ConsultationKeyword>,
    onCreateKeyword: (ConsultationKeyword) -> Unit
) {
    val saisie = etat.saisie
    val (maladiesProposees, generalesProposees) = remember(references, especeAnimal) {
        references.filter { especeAnimal == null || it.espece.memeEspece(especeAnimal) }.partition { it.maladie }
    }
    val fermerListe = { etat.listeOuverte = null }
    when (etat.listeOuverte) {
        ListeOuverte.REFERENCE_GENERALE -> ReferenceGeneraleDialog(
            choisi = saisie.referenceGeneraleId.orEmpty(),
            references = generalesProposees,
            onChoix = { id ->
                etat.changer { it.copy(referenceGeneraleId = id) }
                fermerListe()
            },
            onFermer = fermerListe
        )
        ListeOuverte.MALADIES -> ReferenceMaladieDialog(
            choisies = saisie.referencesMaladies,
            references = maladiesProposees,
            onChoix = { ids -> etat.changer { it.copy(referencesMaladies = ids.toMutableList()) } },
            onFermer = fermerListe
        )
        ListeOuverte.MOTS_CLES -> ConsultationKeywordDialog(
            choisis = saisie.keywordIds,
            motsCles = motsCles,
            onChoix = { ids -> etat.changer { it.copy(keywordIds = ids.toMutableList()) } },
            onCreation = { motCle ->
                onCreateKeyword(motCle)
                etat.changer { it.copy(keywordIds = (it.keywordIds + motCle.uuid).distinct().toMutableList()) }
            },
            onFermer = fermerListe
        )
        null -> Unit
    }
}

/** Barre de titre claire de l'éditeur ; [onAbandon], seule façon de perdre la saisie, n'est montré que s'il y en a. */
@Composable
private fun BarreEditeur(titre: String, sousTitre: String, onRetour: () -> Unit, onAbandon: (() -> Unit)?) =
    TopAppBar(
        title = {
            Column {
                Text(
                    text = titre,
                    style = MaterialTheme.typography.h6,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colors.onSurface
                )
                if (sousTitre.isNotEmpty()) Text(
                    text = sousTitre,
                    style = MaterialTheme.typography.subtitle2,
                    color = couleurDiscrete()
                )
            }
        },
        navigationIcon = {
            val retour = translate("commun.retour")
            IconButtonWithTooltip(
                imageVector = AppIcons.ArrowBack,
                contentDescription = retour,
                tooltip = retour,
                onClick = onRetour,
                tint = MaterialTheme.colors.onSurface
            )
        },
        actions = {
            if (onAbandon != null) TextButton(onClick = onAbandon) { Text(translate("consultation.edit.abandon")) }
        },
        backgroundColor = MaterialTheme.colors.surface,
        contentColor = MaterialTheme.colors.onSurface,
        elevation = 0.dp
    )

/** « Poids précédent : … », sous le champ du poids. */
@Composable
private fun RappelDuPoids(poids: Double, date: LocalDate) = Text(
    text = translate("consultation.edit.previousWeight", nombreLisible(poids), date.enTexte()),
    style = MaterialTheme.typography.caption,
    color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
    modifier = Modifier.padding(start = 4.dp, top = 2.dp)
)

/** Il manque de quoi calculer les besoins : y aller, ou enregistrer et compléter plus tard. */
@Composable
private fun DialogueManques(
    manques: ManquesConsultation,
    onFermer: () -> Unit,
    onCompleter: () -> Unit,
    onPlusTard: () -> Unit
) {
    @Composable
    fun bouton(cle: String, action: () -> Unit) = TextButton(
        onClick = {
            onFermer()
            action()
        }
    ) { Text(translate(cle)) }

    AlertDialog(
        onDismissRequest = onFermer,
        title = { Text(translate("consultation.edit.incompleteTitle")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)) {
                Text(translate("consultation.edit.incompleteDesc"))
                manques.enTexte().forEach {
                    Text("• $it", fontWeight = FontWeight.Medium, color = VetNutriColors.Primary)
                }
            }
        },
        confirmButton = { bouton("consultation.edit.completeNow", onCompleter) },
        dismissButton = { bouton("consultation.edit.completeLater", onPlusTard) }
    )
}
