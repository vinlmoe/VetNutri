package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.LigneRadio
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.ResultatFabrication
import fr.vetbrain.vetnutri_mp.ExcelPlatform.saveCsvFileForExport
import fr.vetbrain.vetnutri_mp.Export.DocumentType
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.ViewModel.ExportAlimentFini
import fr.vetbrain.vetnutri_mp.ViewModel.FabricationAlimentViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.FormatAlimentFini
import fr.vetbrain.vetnutri_mp.ViewModel.nomNutriment
import fr.vetbrain.vetnutri_mp.ViewModel.nombreSignificatif
import fr.vetbrain.vetnutri_mp.exportApiEnvelopeToFile
import fr.vetbrain.vetnutri_mp.exportPdfDocument
import kotlinx.coroutines.launch

/** Ce que la fiche du produit fini garde, choisi à l'enregistrement comme à l'export. */
internal class OptionsFiche(nom: String) {
    var nom by mutableStateOf(nom)
    var avecPartielles by mutableStateOf(true)
    var citer by mutableStateOf(true)
}

/** Citer les publications, garder les teneurs connues en partie seulement (listées, les plus incertaines d'abord). */
@Composable
internal fun ChampsFiche(o: OptionsFiche, r: ResultatFabrication, avecPublications: Boolean = true) {
    val partielles = r.teneurs.filter { it.partielle }.sortedByDescending { it.partInconnue }
    if (avecPublications)
        LigneACocher(
            translate("fabrication.publications.citerFiche"), o.citer,
            { o.citer = it }, Modifier.fillMaxWidth(), taille = 12.sp
        )
    if (partielles.isEmpty()) return
    LigneACocher(
        translate("fabrication.garderPartielles", partielles.size.toString()), o.avecPartielles,
        { o.avecPartielles = it }, Modifier.fillMaxWidth(), taille = 12.sp
    )
    Text(
        partielles.joinToString {
            "${nomNutriment(it.nutriment.label)} (${pourcent(nombreSignificatif(it.partInconnue))})"
        },
        fontSize = 11.sp, color = couleurDiscrete()
    )
}

@Composable
internal fun ChampNomAliment(o: OptionsFiche) = ChampTexte(
    value = o.nom,
    onValueChange = { o.nom = it },
    singleLine = true,
    label = { Text(translate("fabrication.nomAliment"), fontSize = 11.sp) },
    modifier = Modifier.fillMaxWidth()
)

/** Écrit le fichier d'un [export] ; faux si l'utilisateur a renoncé dans la boîte d'enregistrement. */
private suspend fun ecrire(export: ExportAlimentFini): Boolean = when (export) {
    is ExportAlimentFini.Json -> exportApiEnvelopeToFile(export.enveloppe, export.nomFichier)
    is ExportAlimentFini.Csv -> saveCsvFileForExport(export.texte, export.nomFichier)
    is ExportAlimentFini.Pdf -> exportPdfDocument(DocumentType.FICHE_ALIMENT, export.donnees, export.nomFichier)
}

/** Export du produit fini, enregistré dans la base ou non. */
@Composable
internal fun DialogueExporterAliment(
    viewModel: FabricationAlimentViewModel,
    r: ResultatFabrication,
    options: OptionsFiche,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var format by remember { mutableStateOf(FormatAlimentFini.entries.first()) }
    var enCours by remember { mutableStateOf(false) }

    fun exporter() {
        enCours = true
        scope.launch {
            try {
                val export = viewModel.preparerExport(options.nom, format, options.avecPartielles, options.citer)
                val ecrit = export != null && ecrire(export)
                if (ecrit) viewModel.signalerExport(options.nom)
                // Fichier non écrit parce que l'utilisateur a renoncé : le dialogue reste ouvert
                if (ecrit || export == null) onDismiss()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                viewModel.signalerEchecExport(e)
                onDismiss()
            } finally {
                enCours = false
            }
        }
    }

    DialogueAdaptatif(
        titre = translate("fabrication.exporterAlimentTitre"),
        onDismiss = onDismiss,
        boutons = {
            BoutonsDialogue(
                translate("fabrication.exporterBouton"), !enCours && options.nom.isNotBlank(), onDismiss, ::exporter
            )
        }
    ) {
        ChampNomAliment(options)
        FormatAlimentFini.entries.forEach { f -> ChoixFormat(f, format == f) { format = f } }
        // Le format d'import CSV n'a pas de colonne pour la bibliographie
        ChampsFiche(options, r, avecPublications = format != FormatAlimentFini.TABLEUR)
    }
}

/** Un format d'export, et à quoi il sert. */
@Composable
private fun ChoixFormat(format: FormatAlimentFini, choisi: Boolean, onChoix: () -> Unit) {
    LigneRadio(choisi, onChoix, Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 4.dp)) {
            Text(translate("fabrication.format.${format.name}"), fontSize = 13.sp)
            Text(translate("fabrication.format.${format.name}.aide"), fontSize = 11.sp, color = couleurDiscrete())
        }
    }
}
