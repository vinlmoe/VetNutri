package fr.vetbrain.vetnutri_mp.AccesPublics

import fr.vetbrain.vetnutri_mp.Export.ArchiveZip
import fr.vetbrain.vetnutri_mp.Utils.CodeQr

/**
 * Ce que l'auteur donne à l'imprimeur ou à son traitement de texte : un QR code par corrigé
 * (`corrige-3.svg`), celui du livre entier (`livre.svg`), la liste des liens (`liens.txt`) et les mêmes
 * en LaTeX (`corriges.tex`). Tout se calcule sur le poste.
 */
object QrCodesDuLivre {
    fun archive(livre: AccesPublic, site: String): ByteArray {
        val corriges = livre.files.filter { it.number > 0 }
        val codes = listOf("livre" to lienDAccesPublic(site, livre.code)) +
            corriges.map { "corrige-${it.number}" to lienDAccesPublic(site, livre.code, it.number) }
        val images = codes.mapNotNull { (nom, lien) -> CodeQr.svg(lien)?.let { "$nom.svg" to it } }
        val textes = listOf("liens.txt" to liens(livre, corriges, site), "corriges.tex" to latex(livre, corriges, site))
        return ArchiveZip.creer((textes + images).map { (nom, texte) -> nom to texte.encodeToByteArray() })
    }

    private fun liens(livre: AccesPublic, corriges: List<FicheDAcces>, site: String): String = buildString {
        append("${surUneLigne(livre.title)}\t${codeLisible(livre.code)}\t${lienDAccesPublic(site, livre.code)}\n")
        for (c in corriges) {
            val saisi = CodeSaisi(livre.code, c.number)
            val lien = lienDAccesPublic(site, livre.code, c.number)
            append("${c.number}. ${surUneLigne(c.title)}\t${saisi.lisible}\t$lien\n")
        }
    }

    /** Une commande par corrigé : `\corrigeEnLigne{3}` pose le QR code et le lien, cliquable dans un PDF. */
    private fun latex(livre: AccesPublic, corriges: List<FicheDAcces>, site: String): String = buildString {
        val adresse = lienDAccesPublic(site, livre.code).replace("#", "\\#")
        append("% ${surUneLigne(livre.title)}\n")
        append("% Préambule : \\usepackage{qrcode} \\usepackage[hidelinks]{hyperref} \\input{corriges}\n")
        append("\\newcommand{\\corrigeEnLigne}[1]{%\n")
        // En tableau : l'adresse reste centrée sous son QR code, même au milieu d'une phrase ; 10 pt : la marge
        // blanche dont un QR code a besoin pour être lu
        append("  \\begin{tabular}{@{}c@{}}\n")
        append("    \\qrcode[height=2.5cm]{$adresse-#1}\\\\[10pt]\n")
        append("    \\href{$adresse-#1}{${site.substringAfter("://").trimEnd('/')}, ")
        append("code \\texttt{${codeLisible(livre.code)}-#1}}\n")
        append("  \\end{tabular}}\n%\n")
        append("% Dans le texte :\n")
        for (c in corriges) append("% \\corrigeEnLigne{${c.number}}  ${surUneLigne(c.title)}\n")
    }

    private fun surUneLigne(texte: String): String = texte.split(Regex("\\s+")).joinToString(" ").trim()
}
