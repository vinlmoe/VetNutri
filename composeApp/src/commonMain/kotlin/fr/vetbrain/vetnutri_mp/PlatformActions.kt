package fr.vetbrain.vetnutri_mp

import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.FichierJson
import fr.vetbrain.vetnutri_mp.Export.DocumentType
import fr.vetbrain.vetnutri_mp.Export.ExportData
import fr.vetbrain.vetnutri_mp.Export.HtmlDocumentBuilder
import fr.vetbrain.vetnutri_mp.Export.PdfExporter
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalListViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.ImportViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel

// Fichiers choisis ou enregistrés par l'utilisateur : chaque plateforme fournit ses sélecteurs.

/** Fait choisir un fichier d'animaux et l'importe. */
expect fun importAnimalsFromFile(viewModel: AnimalListViewModel)

/** Fait choisir un fichier d'aliments et l'importe. */
expect fun importFoodsFromFile(viewModel: SettingsViewModel)

/** Fait choisir un fichier de référentiels et l'importe. */
expect fun importNutritionalRequirementsFromFile(viewModel: ImportViewModel)

/** Fait choisir un export de l'application et importe tout son contenu. */
expect fun importApiFromFile(viewModel: SettingsViewModel)

/** Enregistre un JSON où l'utilisateur le demande ; faux s'il annule ou si l'écriture échoue. */
expect suspend fun exportJsonToFile(content: String, defaultFileName: String): Boolean

/** Comme [exportJsonToFile], au fil de l'écriture quand la plateforme le permet : l'export peut être lourd. */
expect suspend fun exportApiEnvelopeToFile(envelope: ApiEnvelope, defaultFileName: String): Boolean

/** Contenu du fichier JSON choisi, ou null si l'utilisateur annule. */
expect suspend fun openJsonFileContent(): String?

/** Choix d'une image PNG ou JPEG (logo d'un espace) : son contenu en base64, ou null si l'utilisateur annule. */
expect suspend fun openImageFileBase64(): String?

/** Choix d'un document PDF (programme de recherche) : son contenu en base64, ou null si l'utilisateur annule. */
expect suspend fun openPdfFileBase64(): String?

/**
 * Choix de plusieurs fichiers JSON (sur desktop, aussi d'un dossier : tous ses .json). null si
 * l'utilisateur annule ; un fichier illisible est rendu avec un contenu vide.
 */
expect suspend fun openJsonFilesContent(): List<FichierJson>?

/** Demande la remise à zéro de la base de l'appareil ; rend le message d'erreur, ou null si c'est fait. */
expect fun performDatabaseFactoryReset(): String?

/** Construit le document [documentType] et l'exporte en PDF ; vrai s'il est enregistré ou remis au système. */
suspend fun exportPdfDocument(documentType: DocumentType, data: ExportData, defaultFileName: String): Boolean =
        PdfExporter.exportHtmlDocument(HtmlDocumentBuilder.buildHtml(documentType, data), defaultFileName)
