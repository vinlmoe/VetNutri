package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.Card
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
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
import fr.vetbrain.vetnutri_mp.Cas.CasEnvoye
import fr.vetbrain.vetnutri_mp.Cas.OptionsEnvoiCas
import fr.vetbrain.vetnutri_mp.Cas.UrgenceCas
import fr.vetbrain.vetnutri_mp.Cas.adresseValide
import fr.vetbrain.vetnutri_mp.Cas.casRecuDOrigine
import fr.vetbrain.vetnutri_mp.Cas.nomOuInconnu
import fr.vetbrain.vetnutri_mp.Cas.typeProposeParDefaut
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.LigneRadio
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.effacerNoms
import fr.vetbrain.vetnutri_mp.Data.especesTroupeau
import fr.vetbrain.vetnutri_mp.Data.nomSansProprietaire
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.ouNullSiVide
import fr.vetbrain.vetnutri_mp.ViewModel.CasViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.EcranCas

private const val JOURS_DE_VALIDITE = 30
private const val TITRE_MAX = 200
private const val MOTIF_MAX = 60
private const val CONTACTS_PROPOSES = 8

/** Saisie du dialogue d'envoi d'un cas. */
@Stable
private class SaisieEnvoi {
    /** Null : titre proposé ([titreProposeDuCas]). */
    var titre by mutableStateOf<String?>(null)
    var message by mutableStateOf("")
    /** Null : selon le destinataire (un retour de référé n'est pas anonymisé d'office). */
    var anonymiser by mutableStateOf<Boolean?>(null)
    var garderNom by mutableStateOf(true)
    var vivant by mutableStateOf(false)
    var limite by mutableStateOf(false)
    var lectureSeule by mutableStateOf(false)
    var urgence by mutableStateOf(UrgenceCas.ROUTINE)
    /** Jamais prérempli : un cas adressé partirait aussi dans la boîte (repris d'un clic). */
    var depot by mutableStateOf("")
    var courriel by mutableStateOf("")
    var courriels by mutableStateOf(listOf<String>())

    /** Adresse tapée, valide et pas encore dans la liste ; null sinon. */
    val courrielNouveau: String?
        get() = courriel.trim().takeIf { c -> adresseValide(c) && courriels.none { it.equals(c, ignoreCase = true) } }

    fun options(destinataires: List<String>, reponseA: String?) = OptionsEnvoiCas(
        joursValidite = if (limite) JOURS_DE_VALIDITE else null,
        vivant = vivant,
        depot = depot,
        destinataires = destinataires,
        urgence = urgence,
        courriels = courriels + listOfNotNull(courrielNouveau),
        reponseA = reponseA,
        lectureSeule = lectureSeule,
        garderNomAnimal = garderNom
    )
}

/**
 * « Envoyer pour avis ou correction » (fiche animal) : envoie la fiche entière de l'animal, figée
 * ou vivante, puis montre le lien à transmettre ; avec le lien de dépôt d'un enseignant, le cas
 * lui parvient directement. Zone centrale qui défile et boutons toujours visibles ; plein écran
 * sous 600 dp. Le choix dans l'annuaire se fait dans le dialogue même (pas de second dialogue).
 */
@Composable
fun DialogueEnvoyerCas(
    viewModel: CasViewModel,
    animal: AnimalEv,
    exporterAnimal: suspend () -> String,
    onDismiss: () -> Unit
) {
    val ecran by viewModel.ecran.collectAsState()
    val saisie = remember { SaisieEnvoi() }
    LaunchedEffect(viewModel) {
        viewModel.chargerContacts()
        if (ecran.recus.isEmpty()) viewModel.chargerEnSilence()
    }
    // Fiche dupliquée d'un cas reçu : retour de référé proposé à son auteur, déjà choisi
    val duplicataDe = casRecuDOrigine(animal.uuid, ecran.recus)
    var retourChoisi by remember(duplicataDe?.id) { mutableStateOf(duplicataDe?.id) }
    val origine = ecran.recus.firstOrNull { it.id == retourChoisi && !it.mine }
    // Un retour revient à l'auteur, qui connaît l'animal : pas d'anonymisation proposée d'office
    val anonymiser = saisie.anonymiser ?: (origine == null)
    val titre = saisie.titre ?: titreProposeDuCas(animal, anonymiser, saisie.garderNom, origine?.title)
    val adresseAuxAutres = ecran.destinatairesChoisis.isNotEmpty() || saisie.courriels.isNotEmpty()
    val adresse = adresseAuxAutres || origine != null
    val lien = ecran.lienCree
    val fermer = {
        viewModel.oublierLien()
        viewModel.effacerMessage()
        onDismiss()
    }
    DialogueAdaptatif(
        titre = translate("cas.envoyer"),
        onDismiss = fermer,
        boutons = {
            TextButton(onClick = fermer) {
                Text(translate(if (lien == null) "general.cancel" else "general.close"))
            }
            if (lien == null) BoutonPrincipal(
                translate(
                    when {
                        origine != null && !adresseAuxAutres -> "cas.envoi.retour.bouton"
                        adresse -> "cas.envoi.adresser.bouton"
                        saisie.depot.isBlank() -> "commun.envoyer"
                        else -> "cas.envoi.deposer"
                    }
                ),
                onClick = {
                    viewModel.envoyer(
                        titre, saisie.message, animal.uuid, anonymiser,
                        saisie.options(ecran.destinatairesChoisis.map { it.userId }, origine?.id), exporterAnimal
                    )
                },
                enabled = titre.isNotBlank() && !ecran.chargement && ecran.disponible
            )
        }
    ) {
        if (ecran.chargement) LinearProgressIndicator(Modifier.fillMaxWidth(), color = VetNutriColors.Primary)
        if (!ecran.disponible) Text(translate("cas.sansCompte"))
        if (lien != null) CasEnvoyeAvecLien(ecran, lien)
        else {
            Text(translate("cas.envoi.aide"), style = MaterialTheme.typography.body2)
            // Dernière boîte de dépôt utilisée : proposée d'abord (un étudiant renvoie souvent au même enseignant)
            if (saisie.depot.isBlank() && ecran.dernierDepot.isNotBlank() && !adresse) {
                OutlinedButton(
                    onClick = {
                        saisie.depot = ecran.dernierDepot
                        viewModel.verifierDepot(ecran.dernierDepot)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(translate("cas.envoi.depot.reprendre")) }
            }
            ChoixDuRetour(ecran, origine, propose = duplicataDe != null) { retourChoisi = it }
            Destinataires(saisie, ecran, viewModel, retour = origine != null)
            UrgenceDuCas(saisie, adresse)
            ChampTexte(
                value = titre, onValueChange = { saisie.titre = it.take(TITRE_MAX) }, singleLine = true,
                label = { Text(translate("cas.envoi.titre")) }, modifier = Modifier.fillMaxWidth()
            )
            ChampTexte(
                value = saisie.message, onValueChange = { saisie.message = it.take(2000) }, minLines = 2,
                label = { Text(translate("cas.envoi.message")) }, modifier = Modifier.fillMaxWidth()
            )
            if (anonymiser) TexteDiscret(translate("cas.envoi.message.aide"))
            NatureEtAnonymat(saisie, anonymiser, retour = origine != null)
            DepotDuCas(saisie, ecran, viewModel)
        }
        ecran.erreur?.let { Text(it, color = VetNutriColors.Error, style = MaterialTheme.typography.body2) }
    }
}

/** Cas parti : à qui, et le lien à transmettre. */
@Composable
private fun CasEnvoyeAvecLien(ecran: EcranCas, lien: String) {
    val parvenu = ecran.depotFait != null || ecran.adresseA.isNotEmpty()
    ecran.depotFait?.let { boite ->
        Text(
            translate("cas.depot.fait", boite.title, nomOuInconnu(boite.owner?.displayName)),
            style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium
        )
    }
    if (ecran.adresseA.isNotEmpty()) {
        Text(
            translate(
                if (ecran.adresseParCourriel) "cas.adresse.fait" else "cas.adresse.fait.comptes",
                ecran.adresseA.joinToString(", ")
            ),
            style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium
        )
    }
    // Cas adressé ou déposé : le destinataire l'a déjà ; le lien ne sert qu'à le transmettre à un tiers
    var montrerLien by remember(lien) { mutableStateOf(!parvenu) }
    if (!montrerLien) {
        TextButton(onClick = { montrerLien = true }) {
            Text(translate("cas.lien.montrer"), style = MaterialTheme.typography.caption)
        }
        return
    }
    Text(
        translate(if (parvenu) "cas.envoi.fait.depot" else "cas.envoi.fait"),
        style = MaterialTheme.typography.body2
    )
    SelectionContainer { Text(lien, style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium) }
    BoutonCopierLien(lien)
    Text(translate("cas.envoi.unique"), style = MaterialTheme.typography.caption)
}

/**
 * Retour de référé, à l'auteur d'un cas reçu ([origine]). [propose] : la fiche est le duplicata d'un cas reçu ;
 * ailleurs, le choix reste replié derrière « C'est un retour de référé ».
 */
@Composable
private fun ChoixDuRetour(ecran: EcranCas, origine: CasEnvoye?, propose: Boolean, onChoisir: (String?) -> Unit) {
    var montrer by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val possibles = ecran.recus.filter { !it.mine && it.open }
    if (possibles.isEmpty()) return
    if (!propose && !montrer && origine == null) {
        TextButton(onClick = { montrer = true }) {
            Text(translate("cas.envoi.retour.montrer"), style = MaterialTheme.typography.caption)
        }
        return
    }
    fun libelle(cas: CasEnvoye) = translate("cas.envoi.retour", nomOuInconnu(cas.sender?.displayName), cas.title)
    Box {
        OutlinedButton(onClick = { menu = true }) {
            Text(
                origine?.let { libelle(it) } ?: translate("cas.envoi.retour.choisir"),
                fontWeight = if (origine != null) FontWeight.Medium else FontWeight.Normal
            )
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                onClick = {
                    onChoisir(null)
                    montrer = false
                    menu = false
                }
            ) { Text(translate("cas.envoi.retour.aucun")) }
            possibles.forEach { cas ->
                DropdownMenuItem(
                    onClick = {
                        onChoisir(cas.id)
                        menu = false
                    }
                ) { Text(libelle(cas)) }
            }
        }
    }
}

/** Destinataires : annuaire et contacts (reçus sans lien), puis adresses électroniques. */
@Composable
private fun Destinataires(saisie: SaisieEnvoi, ecran: EcranCas, viewModel: CasViewModel, retour: Boolean) {
    var annuaireOuvert by remember { mutableStateOf(false) }
    val choisis = ecran.destinatairesChoisis
    val nombre = choisis.size + saisie.courriels.size + (if (retour) 1 else 0)
    val resteDeLaPlace = nombre < CasViewModel.DESTINATAIRES_MAX

    Text(translate("cas.envoi.adresser"), style = MaterialTheme.typography.subtitle2)
    choisis.forEach { d ->
        LigneDestinataire(listOfNotNull(d.displayName, d.structure).joinToString(" · ")) {
            viewModel.retirerDestinataire(d.userId)
        }
    }
    // Correspondants récents et collègues : un clic, sans passer par l'annuaire
    val suggestions = ecran.contacts.suggestions().filter { c -> choisis.none { it.userId == c.userId } }
    if (suggestions.isNotEmpty() && resteDeLaPlace) {
        TexteDiscret(translate("cas.envoi.contacts"))
        FlowRow(mainAxisSpacing = AppSizes.paddingSmall) {
            suggestions.take(CONTACTS_PROPOSES).forEach { c ->
                OutlinedButton(onClick = { viewModel.ajouterContact(c) }, enabled = ecran.disponible) {
                    Text(
                        listOfNotNull(c.displayName, c.workspace).joinToString(" · "),
                        style = MaterialTheme.typography.body2, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
    if (annuaireOuvert) ChoixDestinatairesIntegre(ecran, viewModel) { annuaireOuvert = false }
    else OutlinedButton(onClick = { annuaireOuvert = true }, enabled = ecran.disponible && resteDeLaPlace) {
        Text(translate(if (choisis.isEmpty()) "cas.envoi.adresser.choisir" else "cas.envoi.adresser.autre"))
    }
    // Par adresse électronique : compte existant → reçu dans l'application ; sinon invitation à s'inscrire
    saisie.courriels.forEach { c -> LigneDestinataire(c) { saisie.courriels -= c } }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        ChampTexte(
            value = saisie.courriel, onValueChange = { saisie.courriel = it.take(254) }, singleLine = true,
            label = { Text(translate("cas.envoi.courriel")) }, modifier = Modifier.weight(1f),
            isError = saisie.courriel.isNotBlank() && !adresseValide(saisie.courriel)
        )
        TextButton(
            onClick = {
                saisie.courrielNouveau?.let {
                    saisie.courriels += it
                    saisie.courriel = ""
                }
            },
            enabled = adresseValide(saisie.courriel) && resteDeLaPlace
        ) { Text(translate("cas.envoi.courriel.ajouter")) }
    }
    TexteDiscret(translate("cas.envoi.courriel.aide"))
    if (nombre >= 2) {
        Text(
            translate("cas.envoi.plusieurs"), style = MaterialTheme.typography.caption,
            color = VetNutriColors.Primary
        )
    }
}

@Composable
private fun LigneDestinataire(nom: String, onRetirer: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            nom, style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onRetirer) { Text(translate("cas.envoi.adresser.retirer")) }
    }
}

/** Urgence, toujours visible ; elle ne compte que pour un cas adressé ([adresse]), et le dit sinon. */
@Composable
private fun UrgenceDuCas(saisie: SaisieEnvoi, adresse: Boolean) {
    Text(translate("cas.envoi.urgence"), style = MaterialTheme.typography.subtitle2)
    // Sur un téléphone, les choix passent à la ligne au lieu d'être coupés
    FlowRow {
        UrgenceCas.TOUTES.forEach { valeur ->
            LigneRadio(choisi = saisie.urgence == valeur, onChoisir = { saisie.urgence = valeur }) {
                Text(
                    translate(UrgenceCas.cle(valeur)), style = MaterialTheme.typography.body2,
                    modifier = Modifier.padding(end = AppSizes.paddingSmall)
                )
            }
        }
    }
    if (!adresse && saisie.urgence != UrgenceCas.ROUTINE) {
        TexteDiscret(translate("cas.envoi.urgence.sansDestinataire"))
    }
}

/** Fiche figée ou vivante, anonymat, durée limitée et lecture seule. */
@Composable
private fun NatureEtAnonymat(saisie: SaisieEnvoi, anonymiser: Boolean, retour: Boolean) {
    listOf(false to "cas.envoi.fige", true to "cas.envoi.vivant").forEach { (valeur, cle) ->
        LigneRadio(translate(cle), saisie.vivant == valeur, { saisie.vivant = valeur }, Modifier.fillMaxWidth())
    }
    LigneACocher(translate("cas.envoi.anonymiser"), anonymiser, { saisie.anonymiser = it })
    if (anonymiser) LigneACocher(translate("cas.envoi.garderNom"), saisie.garderNom, { saisie.garderNom = it })
    Text(
        translate(
            when {
                anonymiser && saisie.garderNom -> "cas.envoi.garderNom.aide"
                anonymiser -> "cas.envoi.anonymiser.aide"
                retour -> "cas.envoi.anonymiser.retour"
                else -> "cas.envoi.anonymiser.non"
            }
        ),
        style = MaterialTheme.typography.caption,
        color = if (anonymiser || retour) Color.Gray else VetNutriColors.Error
    )
    LigneACocher(translate("cas.envoi.limite"), saisie.limite, { saisie.limite = it })
    LigneACocher(translate("cas.envoi.lectureSeule"), saisie.lectureSeule, { saisie.lectureSeule = it })
}

/** Lien de la boîte de dépôt d'un enseignant ; le vérifier montre à qui elle est. */
@Composable
private fun DepotDuCas(saisie: SaisieEnvoi, ecran: EcranCas, viewModel: CasViewModel) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        ChampTexte(
            value = saisie.depot,
            onValueChange = {
                saisie.depot = it.take(500)
                if (ecran.boiteVerifiee != null) viewModel.oublierBoiteVerifiee()
            },
            singleLine = true, label = { Text(translate("cas.envoi.depot")) }, modifier = Modifier.weight(1f)
        )
        TextButton(
            onClick = { viewModel.verifierDepot(saisie.depot) },
            enabled = saisie.depot.isNotBlank() && !ecran.chargement
        ) { Text(translate("cas.envoi.depot.verifier")) }
    }
    val boite = ecran.boiteVerifiee?.takeIf { saisie.depot.isNotBlank() }
    Text(
        if (boite == null) translate("cas.envoi.depot.aide")
        else translate("cas.depot.reconnu", boite.title, nomOuInconnu(boite.owner?.displayName)),
        style = MaterialTheme.typography.caption,
        color = if (boite != null) VetNutriColors.Primary else Color.Gray
    )
}

/**
 * Titre proposé d'un cas : « Retour : <titre d'origine> » pour un retour de référé, sinon l'espèce
 * et le motif de la dernière consultation, précédés du nom de l'animal (ou de « Cas pour avis »
 * s'il est anonymisé sans [garderNom]) ; anonymisé, le titre perd les noms que perd la fiche.
 */
internal fun titreProposeDuCas(
    animal: AnimalEv,
    anonymiser: Boolean,
    garderNom: Boolean,
    retourDe: String?
): String {
    if (retourDe != null) return translate("cas.envoi.titre.retour", retourDe).take(TITRE_MAX)
    val personnels = listOf(animal.ownerName, animal.id.orEmpty())
    val nom = when {
        !anonymiser -> animal.nom.ouNullSiVide()
        garderNom -> nomSansProprietaire(animal.nom, personnels)
        else -> null
    } ?: translate("cas.envoi.titre.anonyme")
    val effaces = if (!anonymiser) emptyList() else if (garderNom) personnels else personnels + animal.nom
    return (listOf(nom) + especeEtMotif(animal, animal.consultations, effaces)).joinToString(" · ").take(TITRE_MAX)
}

/** Titre proposé à des étudiants : espèce et motif de la dernière des consultations [montrees], sans aucun nom. */
internal fun titreProposePourEtudiants(animal: AnimalEv, montrees: List<ConsultationEv>): String =
    especeEtMotif(animal, montrees, listOf(animal.nom, animal.ownerName)).joinToString(" · ").take(TITRE_MAX)

/** Espèce de [animal] et motif de la dernière des [consultations], sans les noms [effaces]. */
private fun especeEtMotif(
    animal: AnimalEv,
    consultations: List<ConsultationEv>,
    effaces: List<String>
): List<String> {
    val espece = (if (animal.estTroupeau) animal.especesTroupeau() else listOf(animal.getEspece()))
        .joinToString(", ") { it.translateEnum() }
    val motif = consultations.filter { it.objectConsult.isNotBlank() }
        .maxByOrNull { it.date?.toEpochDays() ?: Long.MIN_VALUE }
        ?.objectConsult?.trim()?.lineSequence()?.firstOrNull()
        ?.let { effacerNoms(it, effaces) }
        ?.let { if (it.length > MOTIF_MAX) it.take(MOTIF_MAX - 1).trimEnd() + "…" else it }
    return listOfNotNull(espece, motif).filter { it.isNotBlank() }
}

/** Choix des destinataires dans l'annuaire, dans le dialogue d'envoi même. */
@Composable
private fun ChoixDestinatairesIntegre(ecran: EcranCas, viewModel: CasViewModel, onFini: () -> Unit) {
    LaunchedEffect(viewModel) { viewModel.chargerAnnuaire() }
    Card(
        modifier = Modifier.fillMaxWidth(), elevation = 0.dp,
        backgroundColor = VetNutriColors.Primary.copy(alpha = 0.05f)
    ) {
        Column(
            Modifier.padding(AppSizes.paddingSmall),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            if (!ecran.annuaireDisponible) {
                TexteDiscret(translate("annuaire.indisponible"), MaterialTheme.typography.body2)
            } else {
                Text(
                    translate("annuaire.choix.aide", CasViewModel.DESTINATAIRES_MAX.toString()),
                    style = MaterialTheme.typography.body2
                )
                // Inscription lue : le type proposé d'abord en dépend
                if (ecran.monAnnuaire != null) {
                    RechercheAnnuaire(
                        ecran, viewModel, ecran.monAnnuaire.typeProposeParDefaut(),
                        choisis = ecran.destinatairesChoisis.map { it.userId }.toSet(),
                        onChoisir = { viewModel.ajouterDestinataire(it) }
                    )
                }
            }
            TextButton(onClick = onFini) {
                Text(translate("annuaire.choix.fini", ecran.destinatairesChoisis.size.toString()))
            }
        }
    }
}
