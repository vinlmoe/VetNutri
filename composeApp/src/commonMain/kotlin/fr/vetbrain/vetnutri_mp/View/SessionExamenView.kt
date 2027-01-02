package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Divider
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.AccesPublics.codeLisible
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.CarteMessage
import fr.vetbrain.vetnutri_mp.Components.ChampChoix
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.CodeQrView
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Examens.EtatPoste
import fr.vetbrain.vetnutri_mp.Examens.EtudiantAutorise
import fr.vetbrain.vetnutri_mp.Examens.ExamenEnLigne
import fr.vetbrain.vetnutri_mp.Examens.DUREES_PROPOSEES
import fr.vetbrain.vetnutri_mp.Examens.MAX_RATIONS_A_PROPOSER
import fr.vetbrain.vetnutri_mp.Examens.MINUTES_A_AJOUTER
import fr.vetbrain.vetnutri_mp.Examens.SessionExamen
import fr.vetbrain.vetnutri_mp.Examens.codesDeRelecture
import fr.vetbrain.vetnutri_mp.Examens.lireListeEtudiants
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.Utils.rememberCopierTexte
import fr.vetbrain.vetnutri_mp.ViewModel.EcranSession
import fr.vetbrain.vetnutri_mp.ViewModel.SessionExamenViewModel
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlin.time.Instant

private val PERIODE_SUIVI = 20.seconds

/** Épreuve sans compte de l'[examen] : les cas, les questions, le code à projeter, les étudiants autorisés et leurs postes. */
@Composable
internal fun PanneauSession(viewModel: SessionExamenViewModel, examen: ExamenEnLigne) {
    val ecran by viewModel.ecran.collectAsState()
    LaunchedEffect(viewModel) {
        viewModel.charger().join()
        while (true) {
            delay(PERIODE_SUIVI)
            viewModel.suivre()
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Divider()
        Text(translate("epreuve.session"), fontWeight = FontWeight.Bold, color = VetNutriColors.PrimaryVariant)
        TexteDiscret(translate("epreuve.session.aide"))
        CarteMessage(ecran.message, ecran.erreur, viewModel::effacerMessage)
        if (ecran.chargement) LinearProgressIndicator(Modifier.fillMaxWidth(), color = VetNutriColors.Primary)
        if (!ecran.lue) return@Column

        val session = ecran.session
        LesCas(viewModel, ecran, session)
        if (session == null) return@Column
        if (session.cases.isNotEmpty()) {
            LesRations(viewModel, session, ecran.chargement)
            LesQuestions(viewModel, session, ecran.chargement)
            LeDepart(viewModel, session, examen, ecran.chargement)
            // Chacun à son heure : il n'y a pas de code commun à montrer
            if (!session.departIndividuel) LeCode(viewModel, session, examen)
        }
        LesEtudiants(viewModel, session)
        val aRamasser = session.candidates.count { it.savedAt != null && it.submittedAt == null }
        if (!examen.open && aRamasser > 0) BoutonPrincipal(
            translate("epreuve.ramasser", aRamasser.toString()), enabled = !ecran.chargement
        ) { viewModel.ramasser() }
    }
}

@Composable
private fun LesCas(viewModel: SessionExamenViewModel, ecran: EcranSession, session: SessionExamen?) {
    val commence = session?.commencee == true
    val cas = session?.cases.orEmpty()
    val parEtudiant = session?.casParEtudiant ?: 1
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            when {
                cas.isEmpty() -> translate("epreuve.cas.aucun")
                cas.size == 1 -> translate("epreuve.cas.unique")
                parEtudiant == cas.size -> translate("epreuve.cas.tous", cas.size.toString())
                parEtudiant == 1 -> translate("epreuve.cas.auSort", cas.size.toString())
                else -> translate("epreuve.cas.plusieursAuSort", cas.size.toString(), parEtudiant.toString())
            },
            Modifier.weight(1f), fontWeight = if (cas.isEmpty()) null else FontWeight.Medium
        )
        // Une fois l'épreuve ouverte par un étudiant, les énoncés ne changent plus
        if (!commence) OutlinedButton(onClick = { viewModel.proposerAnimaux() }, enabled = !ecran.chargement) {
            Text(translate(if (cas.isEmpty()) "epreuve.cas.choisir" else "epreuve.cas.ajouter"))
        }
    }
    cas.forEach { c ->
        key(c.id) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (cas.size == 1) c.title
                        else "${translate("epreuve.cas.numero", c.number.toString())} : ${c.title}",
                        style = MaterialTheme.typography.body2
                    )
                    if (c.blank) TexteDiscret(translate("epreuve.cas.aRemplir"))
                }
                if (!commence) TextButton(onClick = { viewModel.retirerUnCas(c.id) }, enabled = !ecran.chargement) {
                    Text(translate("epreuve.etudiant.retirer"))
                }
            }
        }
    }
    if (cas.size > 1) {
        if (!commence) ChampChoix(
            valeur = parEtudiant.takeIf { it < cas.size } ?: 0,
            options = (1 until cas.size) + 0,
            texte = {
                when (it) {
                    0 -> translate("epreuve.cas.parEtudiant.tous", cas.size.toString())
                    1 -> translate("epreuve.cas.parEtudiant.un")
                    else -> translate("epreuve.cas.parEtudiant.plusieurs", it.toString())
                }
            },
            libelle = translate("epreuve.cas.parEtudiant"),
            onChoix = { if (!ecran.chargement) viewModel.donnerDesCas(it) },
            modifier = Modifier.fillMaxWidth()
        )
        if (parEtudiant > 1) TexteDiscret(translate("epreuve.cas.parEtudiant.aide"))
    }
    if (ecran.animaux != null) ChoixDuCas(viewModel, ecran, ecran.animaux)
}

/** Nombre de rations à proposer, fixé tant qu'aucun étudiant n'est entré. */
@Composable
private fun LesRations(viewModel: SessionExamenViewModel, session: SessionExamen, occupe: Boolean) {
    if (session.commencee) {
        Text(translate("epreuve.rations", session.proposedRations.toString()), fontWeight = FontWeight.Medium)
        return
    }
    ChampChoix(
        valeur = session.proposedRations,
        options = (0..MAX_RATIONS_A_PROPOSER).toList(),
        texte = { if (it == 0) translate("epreuve.rations.aucune") else it.toString() },
        libelle = translate("epreuve.rations.libelle"),
        onChoix = { if (!occupe && it != session.proposedRations) viewModel.demanderLesRations(it) },
        modifier = Modifier.fillMaxWidth()
    )
}

/** Tous ensemble, ou chacun quand il veut pour un temps donné ; fixé tant qu'aucun étudiant n'est entré. */
@Composable
private fun LeDepart(viewModel: SessionExamenViewModel, session: SessionExamen, examen: ExamenEnLigne, occupe: Boolean) {
    val duree = session.durationMinutes ?: 0
    val texte = { minutes: Int ->
        if (minutes == 0) translate("epreuve.depart.ensemble")
        else translate("epreuve.depart.individuel", dureeLisible(minutes.minutes))
    }
    if (session.commencee) Text(
        "${translate("epreuve.depart")}${deuxPoints()} ${texte(duree)}", fontWeight = FontWeight.Medium
    )
    else ChampChoix(
        valeur = duree,
        options = (listOf(0) + DUREES_PROPOSEES + duree).distinct().sorted(),
        texte = texte,
        libelle = translate("epreuve.depart"),
        onChoix = { if (!occupe && it != duree) viewModel.fixerLaDuree(it) },
        modifier = Modifier.fillMaxWidth()
    )
    if (duree > 0) TexteDiscret(
        translate("epreuve.depart.aide", dateHeureIsoLisible(examen.opensAt), dateHeureIsoLisible(examen.closesAt))
    )
}

/** Choix d'une fiche de la base, puis de ses consultations. */
@Composable
private fun ChoixDuCas(viewModel: SessionExamenViewModel, ecran: EcranSession, animaux: List<AnimalEv>) {
    val animal = ecran.animal
    val consultations = animal?.consultations.orEmpty().sortedByDescending { it.date }
    var choisies by remember(animal?.uuid) { mutableStateOf(consultations.take(1).map { it.uuid }.toSet()) }
    val aRemplir = rememberFicheARemplir(animal?.uuid)
    var recherche by remember { mutableStateOf("") }
    DialogueAdaptatif(
        titre = translate("epreuve.cas.choisir"),
        onDismiss = { if (!ecran.chargement) viewModel.fermerChoix() },
        boutons = {
            TextButton(onClick = viewModel::fermerChoix, enabled = !ecran.chargement) {
                Text(translate("general.cancel"))
            }
            if (animal != null) BoutonPrincipal(
                translate("epreuve.cas.donner"), enabled = choisies.isNotEmpty() && aRemplir.pret && !ecran.chargement,
                onClick = {
                    val montrees = consultations.filter { it.uuid in choisies }
                    val titre = "${animal.nom} · ${titreProposePourEtudiants(animal, montrees)}"
                    viewModel.ajouterUnCas(animal, titre, choisies, aRemplir.enonce)
                }
            )
        }
    ) {
        Text(translate("epreuve.cas.aide"), style = MaterialTheme.typography.body2)
        ecran.erreur?.let { Text(it, color = VetNutriColors.Error) }
        if (animal != null) {
            Text(animal.nom, fontWeight = FontWeight.Bold)
            if (consultations.isEmpty()) Text(translate("epreuve.cas.sansConsultation"), color = VetNutriColors.Error)
            consultations.forEach { c ->
                LigneACocher(
                    libelleConsultation(c), c.uuid in choisies,
                    { choisies = if (it) choisies + c.uuid else choisies - c.uuid }, Modifier.fillMaxWidth()
                )
            }
            // Un troupeau ne se donne pas vide : ses groupes portent l'espèce et l'effectif
            if (!animal.estTroupeau && consultations.isNotEmpty())
                ChoixFicheARemplir(aRemplir, choisies) { viewModel.proposerEnonce(animal, it) }
            return@DialogueAdaptatif
        }
        ChampTexte(
            value = recherche, onValueChange = { recherche = it }, singleLine = true,
            label = { Text(translate("epreuve.cas.rechercher")) }, modifier = Modifier.fillMaxWidth()
        )
        val trouves = animaux.filter { recherche.isBlank() || it.nom.contains(recherche.trim(), ignoreCase = true) }
        if (trouves.isEmpty()) TexteDiscret(translate("epreuve.cas.vide"))
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
            items(trouves, key = { it.uuid }) { a ->
                TextButton(onClick = { viewModel.choisirAnimal(a.uuid) }, modifier = Modifier.fillMaxWidth()) {
                    Text("${a.nom} · ${a.getEspece().translateEnum()}", Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** Code, lien et QR code à montrer dans la salle. */
@Composable
private fun LeCode(viewModel: SessionExamenViewModel, session: SessionExamen, examen: ExamenEnLigne) {
    var projete by remember { mutableStateOf(false) }
    var qr by remember { mutableStateOf(false) }
    var aRenouveler by remember { mutableStateOf(false) }
    val lien = viewModel.lien(session)
    SelectionContainer {
        Column {
            Text(translate("epreuve.code"), style = MaterialTheme.typography.body2)
            Text(
                codeLisible(session.code), style = MaterialTheme.typography.h4, fontWeight = FontWeight.Bold,
                color = VetNutriColors.PrimaryVariant
            )
            TexteDiscret(lien)
        }
    }
    FlowRow(mainAxisSpacing = 8.dp) {
        BoutonPrincipal(translate("epreuve.projeter")) { projete = true }
        TextButton(onClick = { qr = !qr }) {
            Text(translate(if (qr) "tp.livre.qr.masquer" else "tp.livre.qr.montrer"))
        }
        TextButton(onClick = { aRenouveler = true }) { Text(translate("epreuve.code.nouveau")) }
    }
    if (qr) CodeQrView(lien, translate("tp.qr.description"), Modifier.size(220.dp))
    if (projete) EcranAProjeter(examen, session.code, lien) { projete = false }
    if (aRenouveler) ConfirmDialog(
        title = translate("epreuve.code.nouveau"),
        message = translate("epreuve.code.nouveau.confirmer"),
        onConfirm = {
            aRenouveler = false
            viewModel.nouveauCode()
        },
        onDismiss = { aRenouveler = false }
    )
}

/** Plein écran pour la salle : le code, l'adresse et l'heure, sans rien des questions ni des étudiants. */
@Composable
internal fun EcranAProjeter(examen: ExamenEnLigne, code: String, lien: String, onFermer: () -> Unit) {
    val maintenant by produceState(Clock.System.now()) {
        while (true) {
            delay(1.seconds)
            value = Clock.System.now()
        }
    }
    val ouverture = Instant.parse(examen.opensAt)
    val restant = Instant.parse(examen.closesAt) - maintenant
    Dialog(onFermer, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colors.surface) {
            BoxWithConstraints {
                val large = maxWidth > maxHeight
                // Lisible du fond de la salle : 11 caractères sur presque toute la largeur laissée par le QR code
                val tailleDuCode = with(LocalDensity.current) { (maxWidth * if (large) 0.085f else 0.12f).toSp() }
                val coteDuQr = minOf(maxWidth * if (large) 0.3f else 0.6f, maxHeight * if (large) 0.6f else 0.35f)
                val texte = @Composable {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(
                            translate("epreuve.projeter.aide", lien.substringBefore("/#")),
                            style = MaterialTheme.typography.h5
                        )
                        Text(
                            codeLisible(code), fontSize = tailleDuCode, fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace, color = VetNutriColors.PrimaryVariant, maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            when {
                                maintenant < ouverture ->
                                    translate("epreuve.projeter.ouverture", dateHeureIsoLisible(examen.opensAt))
                                restant <= Duration.ZERO -> translate("epreuve.terminee")
                                else -> translate("epreuve.restant", dureeLisible(restant))
                            },
                            style = MaterialTheme.typography.h4, fontWeight = FontWeight.Medium
                        )
                        if (maintenant >= ouverture && restant > Duration.ZERO) Text(
                            translate("epreuve.projeter.fin", dateHeureIsoLisible(examen.closesAt)),
                            style = MaterialTheme.typography.h6, color = couleurDiscrete()
                        )
                    }
                }
                val qr = @Composable { CodeQrView(lien, translate("tp.qr.description"), Modifier.size(coteDuQr)) }
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(examen.title, Modifier.weight(1f), style = MaterialTheme.typography.h4)
                        TextButton(onClick = onFermer) { Text(translate("general.close")) }
                    }
                    if (large) Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        Box(Modifier.weight(1f)) { texte() }
                        qr()
                    } else {
                        texte()
                        qr()
                    }
                }
            }
        }
    }
}

@Composable
private fun LesEtudiants(viewModel: SessionExamenViewModel, session: SessionExamen) {
    var liste by remember { mutableStateOf("") }
    val etudiants = session.candidates
    Text(
        translate(
            "epreuve.liste.bilan", etudiants.size.toString(),
            etudiants.count { it.state == EtatPoste.CONNECTE }.toString(),
            etudiants.count { it.state == EtatPoste.RENDU }.toString()
        ),
        fontWeight = FontWeight.Medium
    )
    ChampTexte(
        value = liste, onValueChange = { liste = it },
        label = { Text(translate("epreuve.liste.coller")) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp, max = 220.dp)
    )
    val lus = remember(liste) { lireListeEtudiants(liste) }
    if (lus.isNotEmpty()) BoutonPrincipal(translate("epreuve.liste.ajouter", lus.size.toString()), onClick = {
        viewModel.ajouter(liste)
        liste = ""
    })
    // À la demande seulement : cet écran peut se voir de la salle
    val personnels = session.departIndividuel
    val codes = remember(etudiants, personnels) {
        if (personnels) viewModel.codesPersonnels(session) else codesDeRelecture(etudiants)
    }
    val titreDesCodes = translate(if (personnels) "epreuve.codes" else "epreuve.relecture.codes")
    var codesMontres by remember { mutableStateOf(false) }
    if (codes.isNotEmpty()) {
        if (personnels) BoutonPrincipal(titreDesCodes) { codesMontres = true }
        else TextButton(onClick = { codesMontres = true }) { Text(titreDesCodes) }
    }
    if (codesMontres) {
        val copier = rememberCopierTexte()
        DialogueAdaptatif(
            titre = titreDesCodes,
            onDismiss = { codesMontres = false },
            boutons = {
                TextButton(onClick = { codesMontres = false }) { Text(translate("general.close")) }
                BoutonPrincipal(translate("epreuve.relecture.codes.copier")) { copier(codes) }
            }
        ) {
            Text(translate(if (personnels) "epreuve.codes.aide" else "epreuve.relecture.codes.aide"), style = MaterialTheme.typography.body2)
            SelectionContainer(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                Text(codes.replace("\t", " · ").replace(" ·  · ", " · "), style = MaterialTheme.typography.body2)
            }
        }
    }
    etudiants.forEach {
        key(it.id) {
            LigneEtudiant(viewModel, it, montrerLeCas = session.casParEtudiant < session.cases.size, sonHeure = personnels)
        }
    }
}

@Composable
private fun LigneEtudiant(
    viewModel: SessionExamenViewModel, etudiant: EtudiantAutorise, montrerLeCas: Boolean, sonHeure: Boolean
) {
    var tempsADonner by remember { mutableStateOf(false) }
    var aAutoriser by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(listOfNotNull(etudiant.identifier, etudiant.nom).joinToString(" · "))
            val details = listOfNotNull(
                etudiant.pledgedAt?.let { translate("epreuve.etudiant.engage", dateHeureIsoLisible(it)) },
                etudiant.endsAt?.takeIf { etudiant.submittedAt == null }
                    ?.let { translate("epreuve.etudiant.fin", dateHeureIsoLisible(it)) },
                etudiant.extraMinutes.takeIf { it > 0 && etudiant.pledgedAt == null }
                    ?.let { translate("epreuve.etudiant.tempsEnPlus", dureeLisible(it.minutes)) },
                etudiant.caseNumbers.takeIf { montrerLeCas && it.isNotEmpty() }
                    ?.let { translate("epreuve.cas.numero", it.joinToString(", ")) },
                etudiant.validatedCases.takeIf { it > 0 && etudiant.submittedAt == null }?.let {
                    if (etudiant.caseNumbers.size == 1) translate("epreuve.etudiant.casValide")
                    else translate("epreuve.etudiant.casValides", it.toString(), etudiant.caseNumbers.size.toString())
                },
                etudiant.firstSubmittedAt?.takeIf { it != etudiant.submittedAt && !etudiant.collected }
                    ?.let { translate("epreuve.etudiant.premiereRemise", dateHeureIsoLisible(it)) },
                etudiant.savedAt?.takeIf { etudiant.submittedAt == null || etudiant.collected }
                    ?.let { translate("epreuve.enregistree", dateHeureIsoLisible(it)) },
                etudiant.submittedAt?.let {
                    val comment = if (etudiant.collected) "epreuve.etudiant.ramassee" else "epreuve.etudiant.rendue"
                    translate(comment, dateHeureIsoLisible(it))
                },
                etudiant.connections.takeIf { it > 1 }
                    ?.let { translate("epreuve.etudiant.connexions", it.toString()) }
            )
            // À l'enseignant de voir si c'est une faute corrigée, ou quelqu'un d'autre
            if (etudiant.correctedName != null) Text(
                etudiant.name?.let { translate("epreuve.etudiant.nomCorrige", it) }
                    ?: translate("epreuve.etudiant.nomSaisi"),
                color = VetNutriColors.Avertissement, style = MaterialTheme.typography.caption
            )
            if (details.isNotEmpty()) TexteDiscret(details.joinToString(" · "))
        }
        Text(
            translate("epreuve.etat.${etudiant.state}"), color = couleurDeLEtat(etudiant.state),
            fontWeight = FontWeight.Medium, style = MaterialTheme.typography.body2
        )
        // Avec son code personnel, il revient sans accord : il ne peut lui manquer que du temps
        if (sonHeure) TextButton(onClick = { tempsADonner = true }) { Text(translate("epreuve.etudiant.temps")) }
        when {
            etudiant.state == EtatPoste.ATTENDU -> TextButton(onClick = { viewModel.retirer(etudiant.id) }) {
                Text(translate("epreuve.etudiant.retirer"))
            }
            etudiant.state == EtatPoste.AUTORISE || sonHeure -> Unit
            else -> TextButton(onClick = { aAutoriser = true }) { Text(translate("epreuve.etudiant.autoriser")) }
        }
    }
    if (aAutoriser) ConfirmDialog(
        title = translate("epreuve.etudiant.autoriser"),
        message = translate("epreuve.etudiant.autoriser.confirmer", etudiant.identifier),
        onConfirm = {
            aAutoriser = false
            viewModel.autoriser(etudiant.id)
        },
        onDismiss = { aAutoriser = false }
    )
    if (tempsADonner) TempsADonner(etudiant, { tempsADonner = false }) { viewModel.donnerDuTemps(etudiant.id, it) }
}

/** Temps en plus pour un étudiant : un aménagement avant qu'il commence, une panne ensuite. */
@Composable
private fun TempsADonner(etudiant: EtudiantAutorise, onFermer: () -> Unit, onDonner: (Int) -> Unit) {
    var minutes by remember { mutableStateOf(MINUTES_A_AJOUTER[2]) }
    DialogueAdaptatif(
        titre = translate("epreuve.etudiant.temps"),
        onDismiss = onFermer,
        boutons = {
            TextButton(onClick = onFermer) { Text(translate("general.cancel")) }
            BoutonPrincipal(translate("epreuve.etudiant.temps.donner")) {
                onFermer()
                onDonner(minutes)
            }
        }
    ) {
        Text(listOfNotNull(etudiant.identifier, etudiant.nom).joinToString(" · "), fontWeight = FontWeight.Bold)
        ChampChoix(
            valeur = minutes, options = MINUTES_A_AJOUTER, texte = { dureeLisible(it.minutes) },
            libelle = translate("epreuve.etudiant.temps"), onChoix = { minutes = it }, modifier = Modifier.fillMaxWidth()
        )
        Text(
            translate(
                when {
                    etudiant.submittedAt != null -> "epreuve.etudiant.temps.rendue"
                    etudiant.pledgedAt != null -> "epreuve.etudiant.temps.commence"
                    else -> "epreuve.etudiant.temps.avant"
                }
            ),
            style = MaterialTheme.typography.body2
        )
    }
}

@Composable
private fun couleurDeLEtat(etat: String): Color = when (etat) {
    EtatPoste.CONNECTE, EtatPoste.RENDU -> VetNutriColors.Conforme
    EtatPoste.SILENCIEUX -> VetNutriColors.HorsLimites
    EtatPoste.AUTORISE -> VetNutriColors.Avertissement
    else -> couleurDiscrete()
}
