package fr.vetbrain.vetnutri_mp.Export

/** Mise en PDF d'un document HTML : fichier, partage ou impression selon la plateforme. */
expect object PdfExporter {
    /** Vrai si le document est enregistré, ou remis au système pour l'être. */
    suspend fun exportHtmlDocument(html: String, defaultFileName: String = "document.pdf"): Boolean
}
