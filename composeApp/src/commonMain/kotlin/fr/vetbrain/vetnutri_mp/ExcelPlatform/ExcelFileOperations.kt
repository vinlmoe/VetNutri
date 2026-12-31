package fr.vetbrain.vetnutri_mp.ExcelPlatform

/** Contenu du fichier CSV choisi ; null si l'utilisateur annule ou si le fichier est illisible (échec affiché). */
expect suspend fun openCsvFileForImport(): String?

/** Enregistre un CSV où l'utilisateur le demande ; faux s'il annule ou si l'écriture échoue (échec affiché). */
expect suspend fun saveCsvFileForExport(csvContent: String, defaultFileName: String): Boolean
