package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.Card
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Cas.CourrielsCas
import fr.vetbrain.vetnutri_mp.Cas.DomainesAnnuaire
import fr.vetbrain.vetnutri_mp.Cas.FicheAnnuaire
import fr.vetbrain.vetnutri_mp.Cas.MonAnnuaire
import fr.vetbrain.vetnutri_mp.Cas.TypeAnnuaire
import fr.vetbrain.vetnutri_mp.Cas.typeProposeParDefaut
import fr.vetbrain.vetnutri_mp.Components.BoutonDeChoix
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.LigneRadio
import fr.vetbrain.vetnutri_mp.Components.LocalSynchronisation
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.EspaceApi
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.ViewModel.CasViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.EcranCas
import kotlinx.coroutines.delay

/** Pause de la saisie avant de chercher dans l'annuaire, en millisecondes. */
private const val PAUSE_RECHERCHE_MS = 400L

@Composable
private fun TitreDePartie(cle: String) =
    Text(
        translate(cle), style = MaterialTheme.typography.h6,
        modifier = Modifier.padding(top = AppSizes.paddingMedium)
    )

/**
 * Onglet « Annuaire » de l'écran des cas : recherche des référents et des enseignants inscrits
 * (volontairement), inscription du compte, courriels de suivi des cas.
 */
@Composable
fun OngletAnnuaire(ecran: EcranCas, viewModel: CasViewModel) {
    LaunchedEffect(viewModel) { viewModel.chargerAnnuaire() }
    if (!ecran.annuaireDisponible) {
        TexteDiscret(translate("annuaire.indisponible"), MaterialTheme.typography.body2)
        return
    }
    Text(translate("annuaire.titre"), style = MaterialTheme.typography.h6)
    Text(translate("annuaire.aide"), style = MaterialTheme.typography.body2)
    RechercheAnnuaire(
        ecran, viewModel, ecran.monAnnuaire.typeProposeParDefaut(), choisis = emptySet(), onChoisir = null
    )

    ecran.monAnnuaire?.let { mon ->
        TitreDePartie("annuaire.inscription.titre")
        if (mon.allowed) FormulaireAnnuaire(mon, ecran.chargement, viewModel)
        else TexteDiscret(translate("annuaire.inscription.reservee"), MaterialTheme.typography.body2)
    }

    EspaceDesCasRecus(ecran, viewModel)

    ecran.courriels?.let { choix ->
        TitreDePartie("annuaire.courriels.titre")
        Text(translate("annuaire.courriels.aide"), style = MaterialTheme.typography.body2)
        listOf(CourrielsCas.CHAQUE, CourrielsCas.AUCUN).forEach { valeur ->
            LigneReglage(translate("annuaire.courriels.$valeur"), choix == valeur, !ecran.chargement) {
                viewModel.choisirCourriels(valeur)
            }
        }
    }
}

/** Choix d'un réglage enregistré aussitôt : rechoisir la valeur en place n'envoie rien. */
@Composable
private fun LigneReglage(texte: String, choisi: Boolean, enabled: Boolean, onChoisir: () -> Unit) =
    LigneRadio(texte, choisi, { if (!choisi) onChoisir() }, Modifier.fillMaxWidth(), enabled)

/**
 * Recherche dans l'annuaire : texte, type (vétérinaires, enseignants) et domaine. [onChoisir]
 * (choix d'un destinataire) ajoute un bouton « Adresser » aux comptes qui acceptent des cas.
 */
@Composable
fun RechercheAnnuaire(
    ecran: EcranCas,
    viewModel: CasViewModel,
    typeInitial: String?,
    choisis: Set<String>,
    onChoisir: ((FicheAnnuaire) -> Unit)?
) {
    var requete by remember { mutableStateOf("") }
    var type by remember(typeInitial) { mutableStateOf(typeInitial) }
    var domaine by remember { mutableStateOf<String?>(null) }
    var menuDomaine by remember { mutableStateOf(false) }
    fun chercher() = viewModel.chercherAnnuaire(requete, type, domaine)
    // Recherche pendant la saisie (après une courte pause) et à la touche Entrée
    var cherchee by remember { mutableStateOf("") }
    LaunchedEffect(requete) {
        if (requete.trim() == cherchee) return@LaunchedEffect
        delay(PAUSE_RECHERCHE_MS)
        cherchee = requete.trim()
        chercher()
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        ChampTexte(
            value = requete, onValueChange = { requete = it.take(200) }, singleLine = true,
            label = { Text(translate("annuaire.rechercher")) }, modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    cherchee = requete.trim()
                    chercher()
                }
            )
        )
        BoutonPrincipal(translate("commun.chercher"), onClick = { chercher() }, enabled = !ecran.chargement)
    }
    FlowRow(mainAxisSpacing = AppSizes.paddingSmall, crossAxisSpacing = AppSizes.paddingSmall) {
        (listOf<String?>(null) + TypeAnnuaire.TOUS).forEach { valeur ->
            BoutonDeChoix(translate("annuaire.type.${valeur ?: "tous"}"), type == valeur) {
                type = valeur
                chercher()
            }
        }
        Box {
            fun libelle(code: String?) = translate(code?.let { DomainesAnnuaire.cle(it) } ?: "annuaire.domaine.tous")
            BoutonDeChoix(libelle(domaine), domaine != null) { menuDomaine = true }
            DropdownMenu(expanded = menuDomaine, onDismissRequest = { menuDomaine = false }) {
                (listOf<String?>(null) + DomainesAnnuaire.TOUS).forEach { valeur ->
                    DropdownMenuItem(
                        onClick = {
                            menuDomaine = false
                            domaine = valeur
                            chercher()
                        }
                    ) { Text(libelle(valeur)) }
                }
            }
        }
    }
    if (ecran.annuaire.isEmpty()) TexteDiscret(translate("annuaire.aucun"), MaterialTheme.typography.body2)
    ecran.annuaire.forEach { fiche ->
        CarteAnnuaire(fiche) {
            if (onChoisir != null) when {
                fiche.mine -> TexteDiscret(translate("annuaire.vous"))
                !fiche.acceptsCases -> TexteDiscret(translate("annuaire.pasDeCas"))
                fiche.userId in choisis -> Text(
                    translate("annuaire.choisi"), style = MaterialTheme.typography.caption,
                    color = VetNutriColors.Primary
                )
                else -> TextButton(onClick = { onChoisir(fiche) }) { Text(translate("annuaire.adresser")) }
            }
        }
    }
}

/** Une inscription de l'annuaire : nom, type, structure, localité, domaines, présentation. */
@Composable
fun CarteAnnuaire(fiche: FicheAnnuaire, actions: @Composable () -> Unit = {}) {
    Card(modifier = Modifier.fillMaxWidth(), elevation = 1.dp) {
        Column(Modifier.padding(AppSizes.paddingMedium), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    fiche.displayName, style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                actions()
            }
            TexteDiscret(
                listOfNotNull(translate("annuaire.type.${fiche.kind}.un"), fiche.structure, fiche.city)
                    .joinToString(" · ")
            )
            if (fiche.specialties.isNotEmpty()) {
                Text(
                    fiche.specialties.joinToString(", ") { translate(DomainesAnnuaire.cle(it)) },
                    style = MaterialTheme.typography.body2, color = VetNutriColors.Primary
                )
            }
            fiche.presentation?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.body2) }
            if (!fiche.acceptsCases && !fiche.mine) TexteDiscret(translate("annuaire.pasDeCas"))
        }
    }
}

/** Inscription du compte : domaines, structure, localité, présentation ; retrait de l'annuaire. */
@Composable
private fun FormulaireAnnuaire(mon: MonAnnuaire, occupe: Boolean, viewModel: CasViewModel) {
    val fiche = mon.entry
    var domaines by remember(fiche) { mutableStateOf(fiche?.specialties.orEmpty().toSet()) }
    var structure by remember(fiche) { mutableStateOf(fiche?.structure ?: mon.school.orEmpty()) }
    var localite by remember(fiche) { mutableStateOf(fiche?.city.orEmpty()) }
    var presentation by remember(fiche) { mutableStateOf(fiche?.presentation.orEmpty()) }
    var accepte by remember(fiche) { mutableStateOf(fiche?.acceptsCases ?: true) }
    var retrait by remember { mutableStateOf(false) }
    Text(
        translate(
            if (fiche == null) "annuaire.inscription.absent" else "annuaire.inscription.present",
            translate("annuaire.type.${mon.kind ?: TypeAnnuaire.VETERINAIRE}.un")
        ),
        style = MaterialTheme.typography.body2
    )
    Text(
        translate("annuaire.domaines", DomainesAnnuaire.MAX.toString()),
        style = MaterialTheme.typography.subtitle2
    )
    FlowRow(mainAxisSpacing = AppSizes.paddingSmall) {
        DomainesAnnuaire.TOUS.forEach { code ->
            val coche = code in domaines
            LigneACocher(
                translate(DomainesAnnuaire.cle(code)), coche,
                onCoche = { domaines = if (it) domaines + code else domaines - code },
                enabled = coche || domaines.size < DomainesAnnuaire.MAX
            )
        }
    }
    ChampTexte(
        value = structure, onValueChange = { structure = it.take(200) }, singleLine = true,
        label = { Text(translate("annuaire.structure")) }, modifier = Modifier.fillMaxWidth()
    )
    ChampTexte(
        value = localite, onValueChange = { localite = it.take(100) }, singleLine = true,
        label = { Text(translate("annuaire.localite")) }, modifier = Modifier.fillMaxWidth()
    )
    ChampTexte(
        value = presentation, onValueChange = { presentation = it.take(1000) }, minLines = 2,
        label = { Text(translate("annuaire.presentation")) }, modifier = Modifier.fillMaxWidth()
    )
    LigneACocher(translate("annuaire.accepteCas"), accepte, { accepte = it })
    TexteDiscret(translate("annuaire.visibilite"))
    Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
        BoutonPrincipal(
            translate(if (fiche == null) "annuaire.inscrire" else "general.save"),
            onClick = {
                viewModel.enregistrerAnnuaire(
                    DomainesAnnuaire.TOUS.filter { it in domaines }, structure, localite, presentation, accepte
                )
            },
            enabled = !occupe
        )
        if (fiche != null) {
            TextButton(onClick = { retrait = true }, enabled = !occupe) {
                Text(translate("annuaire.retirer"), color = VetNutriColors.Error)
            }
        }
    }
    if (retrait) {
        ConfirmDialog(
            title = translate("annuaire.retirer"),
            message = translate("annuaire.retirer.confirmer"),
            onConfirm = {
                viewModel.retirerAnnuaire()
                retrait = false
            },
            onDismiss = { retrait = false },
            confirmText = translate("annuaire.retirer")
        )
    }
}

/**
 * Espace où s'ouvrent et se dupliquent les cas reçus, choisi par le destinataire (sa clinique : ses
 * collègues les voient). Les espaces en lecture seule n'y figurent pas. Masqué sur un serveur sans ce réglage.
 */
@Composable
private fun EspaceDesCasRecus(ecran: EcranCas, viewModel: CasViewModel) {
    LaunchedEffect(viewModel) { viewModel.chargerReglage() }
    val etat = LocalSynchronisation.current?.etat?.collectAsState()?.value
    val espaces = etat?.espacesDisponibles.orEmpty().filter { it.role != "lecture" }
    if (!ecran.reglageDisponible || espaces.size < 2) return
    TitreDePartie("cas.espace.titre")
    Text(translate("cas.espace.aide"), style = MaterialTheme.typography.body2)
    (listOf<EspaceApi?>(null) + espaces).forEach { espace ->
        LigneReglage(
            espace?.name ?: translate("cas.espace.ouvert"), ecran.espaceDesCas == espace?.id, !ecran.chargement
        ) { viewModel.choisirEspaceDesCas(espace?.id) }
    }
}
