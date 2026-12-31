package fr.vetbrain.vetnutri_mp.Export

import androidx.compose.ui.graphics.toArgb
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.TextUtils
import fr.vetbrain.vetnutri_mp.Utils.echapperHtml
import fr.vetbrain.vetnutri_mp.Utils.enHtml

/**
 * Parties communes aux documents HTML : feuille de style, en-têtes, animal, ration, notes et conseils choisis.
 * Les retraits des gabarits font partie du document produit : `DocumentsFigesTest` les compare octet par octet.
 */
internal object BlocsHtml {
    private val logoSur = Regex("^data:image/(png|jpeg);base64,[A-Za-z0-9+/=]+$")

    /** Texte traduit, échappé pour le document. */
    fun texte(cle: String, vararg args: String): String = translate(cle, *args).echapperHtml()

    /** « Nom : » en français, « Name: » ailleurs. */
    fun etiquette(cle: String): String = texte(cle) + deuxPoints()

    /** Nombre arrondi, ou un tiret quand il est inconnu. */
    fun chiffres(valeur: Double?, decimales: Int): String =
        valeur?.let { TextUtils.formatDecimal(it, decimales) } ?: "—"

    /** Couleur d'un aliment, la même dans la liste de la ration et dans les repères de ses nutriments. */
    fun couleurAliment(index: Int): String {
        val rvb = VetNutriColors.getFeedColor(index).toArgb() and 0xFFFFFF
        return "#" + rvb.toString(16).uppercase().padStart(6, '0')
    }

    /** Début du document, jusqu'au titre compris ; [pied] le referme. */
    fun enTete(titre: String, paysage: Boolean): String = """
        <!DOCTYPE html>
        <html>
        <head>
            <meta charset='UTF-8'/>
            <style>
                body { font-family: -apple-system, Segoe UI, Roboto, Helvetica, Arial, sans-serif; font-size: 12pt; color: #222; }
                h1 { font-size: 20pt; margin: 0 0 8px 0; }
                h2 { font-size: 14pt; margin: 16px 0 8px 0; }
                .section { margin-bottom: 16px; }
                table { width: 100%; border-collapse: collapse; }
                th, td { border: 1px solid #ccc; padding: 6px 8px; }
                th { background: #f5f5f5; text-align: left; }
                .muted { color: #666; }
                .small { font-size: 10pt; }
                .header-card { border: 2px solid #222; padding: 10px; margin-bottom: 12px; }
                .header-card .logo { margin-bottom: 6px; }
                .header-card .logo img { max-height: 70px; max-width: 220px; }
                .two-col { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; }
                .right { text-align: right; }

                /* Table nutriments : layout fixe requis pour que le bullet graph SVG (width:100%)
                   ait une largeur de colonne déjà connue, sinon le moteur PDF plante en essayant
                   de résoudre le pourcentage avant que la largeur de colonne soit calculée. */
                .nutrient-table { table-layout: fixed; }
                .nutrient-table col.col-nom { width: 28%; }
                .nutrient-table col.col-valeur { width: 27%; }
                .nutrient-table col.col-repere { width: 45%; }
                .nutrient-table tr { break-inside: avoid; page-break-inside: avoid; }
                .bullet-graph { width: 100%; border-collapse: collapse; table-layout: fixed; page-break-inside: avoid; break-inside: avoid; }
                .bullet-graph td { border: 0; padding: 0; line-height: 0; font-size: 0; }
                .bullet-graph-zone td { height: 8px; }
                .bullet-graph-apport td { height: 4px; }
                
                /* Styles pour les bullet graphs */
                .bullet-graphs-container { margin-top: 12px; }
                .bullet-graph-item { margin-bottom: 20px; padding: 12px; border: 1px solid #ddd; border-radius: 6px; background: #fafafa; }
                .bullet-graph-item h3 { margin: 0 0 8px 0; font-size: 12pt; color: #333; }
                .bullet-graph-image { max-width: 100%; height: auto; border: 1px solid #ccc; border-radius: 4px; }
                ${if (paysage) "@page { size: A4 landscape; margin: 1cm; }" else ""}
            </style>
            <title>${titre.echapperHtml()}</title>
        </head>
        <body>
            <h1>${titre.echapperHtml()}</h1>
    """.trimIndent()

    fun pied(): String = """
        </body>
        </html>
    """.trimIndent()

    /**
     * En-tête de l'ordonnance : praticien (nom, numéro d'ordre), et le logo et les coordonnées de l'espace ouvert à la
     * place de celles des préférences quand il en a.
     */
    fun enTetePraticien(info: PractitionerInfo?, clinique: CliniqueInfo?): String {
        if (info == null) return enTeteClinique(clinique)
        // Rue, code postal et ville viennent du même des deux
        val lieu = clinique?.takeIf { it.adressePostale.isNotBlank() }
        val commune = "${lieu?.codePostal ?: info.codePostal} ${lieu?.ville ?: info.ville}".trim()
        val adresse = lignes(clinique?.nom.orEmpty(), lieu?.adressePostale ?: info.adressePostale, commune)
        val telephone = clinique?.telephone?.takeIf { it.isNotBlank() } ?: info.telephone
        val courriel = clinique?.email?.takeIf { it.isNotBlank() } ?: info.email
        return """
            <div class='header-card'>
                ${logo(clinique)}
                <div class='two-col'>
                    <div>
                        <div><b>${info.nom.echapperHtml()}</b></div>
                        <div>${texte("doc.numeroOrdre", info.numeroOrdre)}</div>
                        <div>$adresse</div>
                    </div>
                    <div class='right'>
                        <div>${texte("cr.telephone", telephone)}</div>
                        <div>${texte("doc.courriel", courriel)}</div>
                    </div>
                </div>
            </div>
        """.trimIndent()
    }

    /** En-tête d'un document sans praticien : logo et coordonnées de l'espace ouvert, s'il en a. */
    fun enTeteClinique(clinique: CliniqueInfo?): String {
        if (clinique == null) return ""
        val gauche = lignes(clinique.nom, clinique.adressePostale, "${clinique.codePostal} ${clinique.ville}".trim())
        val droite = listOf("cr.telephone" to clinique.telephone, "doc.courriel" to clinique.email)
            .filter { (_, valeur) -> valeur.isNotBlank() }
            .joinToString("<br/>") { (cle, valeur) -> texte(cle, valeur) }
        return """
            <div class='header-card'>
                ${logo(clinique)}
                <div class='two-col'>
                    <div>$gauche</div>
                    <div class='right'>$droite</div>
                </div>
            </div>
        """.trimIndent()
    }

    private fun lignes(vararg textes: String): String =
        textes.filter { it.isNotBlank() }.joinToString("<br/>") { it.echapperHtml() }

    /** Logo : seulement une image PNG ou JPEG embarquée (jamais une adresse externe). */
    private fun logo(clinique: CliniqueInfo?): String {
        val uri = clinique?.logoDataUri?.takeIf { logoSur.matches(it) } ?: return ""
        return "<div class='logo'><img src='$uri' alt='Logo'/></div>"
    }

    fun animal(animal: AnimalEv?): String {
        if (animal == null) return ""
        return """
            <div class='section'>
                <h2>${texte("doc.animal")}</h2>
                <div><b>${etiquette("doc.identification")}</b> ${animal.id.orEmpty().echapperHtml()}</div>
                <div><b>${etiquette("doc.nom")}</b> ${animal.nom.echapperHtml()}</div>
                <div><b>${etiquette("animal.species")}</b> ${animal.getEspece().translateEnum().echapperHtml()}</div>
                <div class='small muted'><b>${etiquette("doc.identifiant")}</b> ${animal.uuid.echapperHtml()}</div>
            </div>
        """.trimIndent()
    }

    /** Aliments d'une ration : couleur, nom, et masse avec son équivalent en sachets, cuillères… */
    fun ration(ration: Ration): String {
        val lignes = ration.alimentMutableList.mapIndexed { index, a ->
            val nom = HtmlDocumentBuilder.formatAlimentDisplayName(a.aliment).echapperHtml()
            val pastille = "width:14px;height:14px;border-radius:2px;background:${couleurAliment(index)};"
            val masse = TextUtils.formatDecimal(a.quantite, 1)
            val unites = enUnites(HtmlDocumentBuilder.calculerQuantiteEnUnites(a))
            "<tr><td><div style='$pastille'></div></td><td>$nom</td>" +
                "<td style='text-align:right'>$masse g$unites</td></tr>"
        }.joinToString("\n")
        return """
            <div class='section'>
                <h2>${texte("doc.compositionRation")}</h2>
                <table>
                    ${titresDeColonnes("doc.couleur", "doc.aliment", "doc.quantite")}
                    <tbody>
                        $lignes
                    </tbody>
                </table>
            </div>
        """.trimIndent()
    }

    /** Première ligne d'un tableau, un titre par clé de traduction. */
    fun titresDeColonnes(vararg cles: String): String =
        cles.joinToString("", "<thead><tr>", "</tr></thead>") { "<th>${texte(it)}</th>" }

    /** Équivalent en unités, en petit sous une masse. */
    fun enUnites(unites: String?): String =
        unites?.let { "<br/><small style='color: #666;'>${it.echapperHtml()}</small>" }.orEmpty()

    /** Notes libres saisies par le praticien. */
    fun notes(saisie: String): String {
        if (saisie.isBlank()) return ""
        return """
            <div class='section'>
                <h2>${texte("doc.notes")}</h2>
                <div class='small'>${saisie.enHtml()}</div>
            </div>
        """.trimIndent()
    }

    /** Conseils mis en forme choisis dans la bibliothèque. */
    fun conseilsChoisis(sections: List<HtmlSection>): String {
        if (sections.isEmpty()) return ""
        val contenu = sections.joinToString("\n") { HtmlSectionParser.parseSectionToHtmlForExport(it) }
        return """
            <div class='custom-sections'>
                $contenu
            </div>
        """.trimIndent()
    }
}
