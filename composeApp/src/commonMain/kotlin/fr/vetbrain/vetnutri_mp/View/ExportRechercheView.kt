package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.Button
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Administration.ESPECES_RECHERCHE
import fr.vetbrain.vetnutri_mp.Administration.ExtractionRecherche
import fr.vetbrain.vetnutri_mp.Administration.FormulaireExtraction
import fr.vetbrain.vetnutri_mp.Administration.ResultatExtraction
import fr.vetbrain.vetnutri_mp.Components.BoutonContour
import fr.vetbrain.vetnutri_mp.Components.CarteTitree
import fr.vetbrain.vetnutri_mp.Components.ChampLigne
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.DialogueFormulaire
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.LigneValeur
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Components.TexteErreur
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.ViewModel.AdministrationSiteViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.EcranAdministration
import fr.vetbrain.vetnutri_mp.exportJsonToFile

/** Espèces d'une extraction, libellées. */
internal fun especesLisibles(especes: List<String>): String =
        especes.joinToString(", ") { libelle("admin.extraction.espece", it) }

/** Critères d'une extraction en une ligne : espèces, années, nombre minimal de consultations. */
internal fun criteresLisibles(extraction: ExtractionRecherche): String {
    val c = extraction.criteria
    return listOfNotNull(
            especesLisibles(c.species).takeIf { it.isNotEmpty() },
            if (c.yearFrom != null || c.yearTo != null) {
                translate("admin.extraction.criteres.annees", "${c.yearFrom ?: "…"}", "${c.yearTo ?: "…"}")
            } else null,
            c.minConsultations.takeIf { it > 1 }?.let { translate("admin.extraction.criteres.min", it.toString()) }
    ).joinToString(" · ")
}

/**
 * Onglet « Recherche » de l'administration du site : extraction d'un jeu de données anonymisé,
 * journal des extractions, téléchargement d'un jeu et note de sa transmission à un chercheur.
 * Chaque action demande un code de double authentification frais, saisi dans un dialogue et
 * jamais gardé. Serveur réglé sur la ligne de commande seule : le journal reste lisible.
 */
@Composable
internal fun OngletRecherche(viewModel: AdministrationSiteViewModel, ecran: EcranAdministration, recherche: String) {
    val journal = ecran.journalRecherche
    if (journal == null) {
        if (ecran.rechercheIndisponible) {
            TexteDiscret(translate("admin.extraction.indisponible"), MaterialTheme.typography.body2)
        }
        return
    }

    // Jeu téléchargé : proposé une fois à l'enregistrement, puis oublié.
    ecran.jeuAEnregistrer?.let { jeu ->
        LaunchedEffect(jeu) {
            val enregistre = try {
                exportJsonToFile(jeu.contenu, jeu.nom)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.w("Recherche", "Enregistrement du jeu impossible : ${e.message}")
                false
            }
            viewModel.jeuEnregistre(enregistre, jeu.nom)
        }
    }

    var formulaire by remember { mutableStateOf(FormulaireExtraction()) }
    var codePourExtraction by remember { mutableStateOf(false) }
    var aTelecharger by remember { mutableStateOf<ExtractionRecherche?>(null) }
    var aTransmettre by remember { mutableStateOf<ExtractionRecherche?>(null) }
    val libre = !ecran.chargement && journal.webExport

    CarteTitree(translate("admin.extraction.titre"), translate("admin.extraction.aide")) {
        if (!journal.webExport) {
            TexteErreur(translate("admin.extraction.ligneDeCommande"))
        } else {
            FormulaireExtractionView(formulaire) { formulaire = it }
            val erreur = formulaire.erreur()
            Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
            ) {
                Button(onClick = { codePourExtraction = true }, enabled = libre && erreur == null) {
                    Text(translate("admin.extraction.extraire"))
                }
                if (erreur != null) TexteDiscret(translate(erreur))
            }
        }
    }

    ecran.derniereExtraction?.let { RapportExtractionView(it) }

    CarteTitree(translate("admin.extraction.journal"), translate("admin.extraction.journal.aide")) {
        if (journal.exports.isEmpty()) {
            TexteDiscret(translate("admin.extraction.aucune"), MaterialTheme.typography.body2)
        }
        val extractions = lignesTrouvees(journal.exports, recherche) { e ->
            listOf(
                    e.purpose, e.id, e.sha256, dateHeureIsoLisible(e.createdAt), criteresLisibles(e),
                    e.transmissions.joinToString(" ") { it.commitmentRef }
            )
        }
        CompteRecherche(extractions.size, journal.exports.size)
        extractions.forEachIndexed { i, extraction ->
            if (i > 0) Divider()
            LigneExtraction(
                    extraction, libre && extraction.file != null,
                    onTelecharger = { aTelecharger = extraction }, onTransmettre = { aTransmettre = extraction }
            )
        }
    }

    if (codePourExtraction) {
        DialogueCodeRecherche(
                titre = translate("admin.extraction.extraire"),
                texte = translate(
                        "admin.extraction.confirmer.extraction",
                        especesLisibles(ESPECES_RECHERCHE.filter { it in formulaire.especes })
                ),
                confirmer = translate("admin.extraction.extraire"),
                onFermer = { codePourExtraction = false }
        ) { code ->
            viewModel.lancerExtraction(formulaire, code)
            codePourExtraction = false
        }
    }
    aTelecharger?.let { extraction ->
        DialogueCodeRecherche(
                titre = translate("admin.extraction.telecharger"),
                texte = translate("admin.extraction.telecharger.aide"),
                confirmer = translate("admin.extraction.telecharger"),
                onFermer = { aTelecharger = null }
        ) { code ->
            viewModel.telechargerJeu(extraction, code)
            aTelecharger = null
        }
    }
    aTransmettre?.let { extraction ->
        DialogueTransmission(viewModel, extraction) { aTransmettre = null }
    }
}

/** Note de la transmission d'un jeu : destinataire, référence et date (AAAA-MM-JJ) de son engagement signé. */
@Composable
private fun DialogueTransmission(
        viewModel: AdministrationSiteViewModel, extraction: ExtractionRecherche, onFermer: () -> Unit
) {
    var destinataire by remember(extraction.id) { mutableStateOf("") }
    var engagement by remember(extraction.id) { mutableStateOf("") }
    var signeLe by remember(extraction.id) { mutableStateOf("") }
    DialogueCodeRecherche(
            titre = translate("admin.extraction.transmettre"),
            texte = translate("admin.extraction.transmettre.aide"),
            confirmer = translate("admin.extraction.transmettre"),
            complet = destinataire.trim().length >= 3 && engagement.isNotBlank() && signeLe.isNotBlank(),
            onFermer = onFermer,
            champs = {
                ChampTexte(
                        value = destinataire, onValueChange = { destinataire = it.take(500) },
                        label = { Text(translate("admin.extraction.destinataire")) }, modifier = Modifier.fillMaxWidth()
                )
                ChampLigne("admin.extraction.engagement", engagement, 255) { engagement = it }
                ChampLigne("admin.extraction.dateEngagement", signeLe, 10) { signeLe = it }
            }
    ) { code ->
        viewModel.noterTransmission(extraction, destinataire, engagement, signeLe, code)
        onFermer()
    }
}

/** Critères d'une extraction : finalité, espèces, années, seuils. */
@Composable
private fun FormulaireExtractionView(formulaire: FormulaireExtraction, onChange: (FormulaireExtraction) -> Unit) {
    ChampTexte(
            value = formulaire.finalite, onValueChange = { onChange(formulaire.copy(finalite = it.take(2000))) },
            label = { Text(translate("admin.extraction.finalite")) }, minLines = 2, modifier = Modifier.fillMaxWidth()
    )
    TexteDiscret(translate("admin.extraction.finalite.aide", formulaire.finalite.trim().length.toString()))
    Text(translate("admin.extraction.especes"), style = MaterialTheme.typography.body2, fontWeight = FontWeight.Bold)
    FlowRow(mainAxisSpacing = AppSizes.paddingSmall) {
        ESPECES_RECHERCHE.forEach { espece ->
            val cochee = espece in formulaire.especes
            LigneACocher(
                    libelle("admin.extraction.espece", espece), cochee,
                    {
                        val especes = if (cochee) formulaire.especes - espece else formulaire.especes + espece
                        onChange(formulaire.copy(especes = especes))
                    },
                    Modifier.padding(end = 8.dp)
            )
        }
    }
    FlowRow(mainAxisSpacing = AppSizes.paddingSmall, crossAxisSpacing = AppSizes.paddingSmall) {
        ChampNombre("admin.extraction.anneeDebut", formulaire.anneeDebut) { onChange(formulaire.copy(anneeDebut = it)) }
        ChampNombre("admin.extraction.anneeFin", formulaire.anneeFin) { onChange(formulaire.copy(anneeFin = it)) }
        ChampNombre("admin.extraction.consultationsMin", formulaire.consultationsMin) {
            onChange(formulaire.copy(consultationsMin = it))
        }
        ChampNombre("admin.extraction.k", formulaire.k) { onChange(formulaire.copy(k = it)) }
    }
}

@Composable
private fun ChampNombre(cle: String, valeur: String, onChange: (String) -> Unit) =
        ChampLigne(
                cle, valeur, modifier = Modifier.widthIn(min = 150.dp, max = 240.dp), clavier = KeyboardType.Number
        ) { texte -> onChange(texte.filter { it.isDigit() }.take(4)) }

/** Rapport de l'extraction qui vient d'être faite : nombres et exclusions par motif. */
@Composable
private fun RapportExtractionView(resultat: ResultatExtraction) {
    val r = resultat.report
    CarteTitree(translate("admin.extraction.rapport")) {
        listOf(
                "animaux" to r.animals, "consultations" to r.consultations, "espaces" to r.workspacesWithConsent,
                "races" to r.generalizedBreeds, "annees" to r.generalizedYears, "sterilises" to r.generalizedNeutered
        ).forEach { (cle, n) -> LigneValeur(translate("admin.extraction.rapport.$cle"), n.toString()) }
        Text(
                translate("admin.extraction.rapport.exclusions", r.excludedTotal.toString()),
                style = MaterialTheme.typography.body2, fontWeight = FontWeight.Bold
        )
        r.exclusions().filter { it.second > 0 }
                .forEach { (motif, n) -> LigneValeur(libelle("admin.extraction.motif", motif), n.toString()) }
        Empreinte(resultat.sha256)
    }
}

/** Empreinte du fichier, sélectionnable : le chercheur la compare à celle du fichier reçu. */
@Composable
private fun Empreinte(sha256: String?) {
    if (sha256.isNullOrEmpty()) return
    SelectionContainer { TexteDiscret(translate("admin.extraction.empreinte", sha256)) }
}

/** Une extraction du journal : critères, empreinte, transmissions, et ses deux actions. */
@Composable
private fun LigneExtraction(
        extraction: ExtractionRecherche, libre: Boolean, onTelecharger: () -> Unit, onTransmettre: () -> Unit
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
                translate(
                        "admin.extraction.ligne", dateHeureIsoLisible(extraction.createdAt),
                        extraction.animals.toString(), extraction.excluded.toString(), extraction.k.toString()
                ),
                style = MaterialTheme.typography.body2, fontWeight = FontWeight.Bold
        )
        Text(extraction.purpose, style = MaterialTheme.typography.body2)
        TexteDiscret(criteresLisibles(extraction))
        Empreinte(extraction.sha256)
        extraction.transmissions.forEach { t ->
            Text(
                    translate(
                            "admin.extraction.transmission.ligne",
                            dateHeureIsoLisible(t.transmittedAt), t.commitmentRef, t.commitmentSignedOn.orEmpty()
                    ),
                    style = MaterialTheme.typography.caption, color = VetNutriColors.PrimaryVariant
            )
        }
        FlowRow(mainAxisSpacing = AppSizes.paddingSmall) {
            BoutonContour(translate("admin.extraction.telecharger"), libre, onClick = onTelecharger)
            BoutonContour(translate("admin.extraction.transmettre"), libre, onClick = onTransmettre)
        }
    }
}

/**
 * Dialogue d'une action de recherche : explication, champs propres à l'action, puis le code de
 * double authentification. Le code ne vit que le temps du dialogue.
 */
@Composable
internal fun DialogueCodeRecherche(
        titre: String,
        texte: String,
        confirmer: String,
        onFermer: () -> Unit,
        complet: Boolean = true,
        champs: @Composable () -> Unit = {},
        onConfirmer: (String) -> Unit
) {
    var code by remember { mutableStateOf("") }
    DialogueFormulaire(titre, confirmer, complet && code.isNotBlank(), onFermer, { onConfirmer(code) }) {
        Text(texte, style = MaterialTheme.typography.body2)
        champs()
        ChampLigne("admin.extraction.code", code, 64, clavier = KeyboardType.Number) { code = it }
        TexteDiscret(translate("admin.extraction.code.aide"))
    }
}
