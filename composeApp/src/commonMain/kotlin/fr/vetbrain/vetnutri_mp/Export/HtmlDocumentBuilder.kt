package fr.vetbrain.vetnutri_mp.Export

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.PlanEvolutif
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.VariablesEtape
import fr.vetbrain.vetnutri_mp.Data.nomComplet
import fr.vetbrain.vetnutri_mp.Data.quantiteEnUnites
import fr.vetbrain.vetnutri_mp.Export.BlocsHtml.texte
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Evolutive
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.LiensReference
import fr.vetbrain.vetnutri_mp.Utils.TextUtils
import fr.vetbrain.vetnutri_mp.Utils.echapperHtml
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt

/** Documents HTML de l'application, aperçus à l'écran, imprimés ou convertis en PDF. */
object HtmlDocumentBuilder {
    /** Lignes et longueur de texte au-delà desquelles une section de fiche peut continuer page suivante. */
    private const val LIGNES_ENTIERES_MAX = 15
    private const val TEXTE_ENTIER_MAX = 1500

    /** Étapes d'un plan au-delà desquelles l'ordonnance passe en paysage. */
    private const val ETAPES_EN_PORTRAIT_MAX = 5

    /** Marque, gamme et nom d'un aliment ; « ? » quand il est absent ou sans nom. */
    internal fun formatAlimentDisplayName(aliment: AlimentEv?): String = aliment?.nomComplet() ?: "?"

    /**
     * Quantité en unités du conditionnement (« 2,5 sachet(s) de 60 g »), ou null. [ecrire] : nombre, avec tant de
     * décimales au plus.
     */
    internal fun calculerQuantiteEnUnites(
        alimentRation: AlimentRation,
        ecrire: (Double, Int) -> String = { x, n -> if (n == 1) nombreCourt(x, 1) else x.toString() }
    ): String? = alimentRation.quantiteEnUnites()?.let {
        translate("doc.unite.${it.unite.name}", ecrire(it.nombre, 1), ecrire(it.masse, 3))
    }

    /** Document complet. Sans [ExportData.clinique], l'en-tête est celui de l'espace ouvert ([IdentiteDocuments]). */
    suspend fun buildHtml(documentType: DocumentType, donnees: ExportData): String {
        val data = if (donnees.clinique != null) donnees else donnees.copy(clinique = IdentiteDocuments.courante)
        return when (documentType) {
            DocumentType.RATION_ANALYSIS -> compteRendu(data)
            DocumentType.PRESCRIPTION -> ordonnance(data)
            DocumentType.FICHE_ALIMENT -> ficheAliment(data)
        }
    }

    private suspend fun compteRendu(data: ExportData): String =
        BlocsHtml.enTete(data.title.ifBlank { translate("cr.analyseRation") }, data.isLandscape) +
            BlocsHtml.enTeteClinique(data.clinique) +
            BlocsHtml.animal(data.animal) +
            AnalyseRationHtml.corps(data) +
            BlocsHtml.notes(data.additionalText) +
            BlocsHtml.conseilsChoisis(data.htmlSections) +
            BlocsHtml.pied()

    /** Fiche d'un aliment fabriqué : textes et tableaux, une ligne n'est jamais coupée entre deux pages. */
    private fun ficheAliment(data: ExportData): String = buildString {
        append(BlocsHtml.enTete(data.title, data.isLandscape))
        append(BlocsHtml.enTeteClinique(data.clinique))
        data.fiche?.let { fiche ->
            append("<p class='muted'>${fiche.sousTitre.echapperHtml()}</p>")
            fiche.sections.forEach { append(sectionFiche(it)) }
        }
        append(BlocsHtml.pied())
    }

    /** Une section courte reste avec son titre ; une longue peut continuer page suivante. */
    private fun sectionFiche(s: SectionFiche): String = buildString {
        fun ligne(cellules: List<String>, balise: String) = cellules.mapIndexed { i, c ->
            "<$balise${if (i > 0) " class='right'" else ""}>${c.echapperHtml()}</$balise>"
        }.joinToString("", "<tr style='page-break-inside: avoid;'>", "</tr>")

        val entiere = s.lignes.size <= LIGNES_ENTIERES_MAX && s.texte.length < TEXTE_ENTIER_MAX
        append("<div class='section'${if (entiere) " style='page-break-inside: avoid;'" else ""}>")
        append("<h2>${s.titre.echapperHtml()}</h2>")
        if (s.texte.isNotBlank()) {
            append("<p style='word-wrap: break-word; overflow-wrap: anywhere;'>")
            append(texteAvecLiens(s.texte).replace("\n", "<br/>")).append("</p>")
        }
        if (s.lignes.isNotEmpty()) {
            append("<table class='small'>")
            if (s.entetes.isNotEmpty()) append("<thead>${ligne(s.entetes, "th")}</thead>")
            append("<tbody>${s.lignes.joinToString("") { ligne(it, "td") }}</tbody></table>")
        }
        if (s.remarque.isNotBlank()) append("<p class='muted small'>${s.remarque.echapperHtml()}</p>")
        append("</div>")
    }

    /** Texte échappé dont les DOI et les adresses web sont des liens (cliquables dans le PDF). */
    private fun texteAvecLiens(texte: String): String = buildString {
        var suite = 0
        LiensReference.liens(texte).forEach { l ->
            append(texte.substring(suite, l.debut).echapperHtml())
            append("<a href='${l.adresse.echapperHtml()}'>${texte.substring(l.debut, l.fin).echapperHtml()}</a>")
            suite = l.fin
        }
        append(texte.substring(suite).echapperHtml())
    }

    private suspend fun ordonnance(data: ExportData): String {
        val consultation = data.consultation
        val rations = data.rations
        // Seules les rations principales sélectionnées sont exportées ; celle qui porte un plan
        // évolutif l'est sous forme de tableau ingrédients × étapes (elle-même et ses étapes).
        val principales = rations.filter { !VariablesEtape.estEtape(it) }
        var paysage = data.isLandscape
        // buildString est inline : l'appel suspendu y est autorisé
        val blocsRations = buildString {
            for (ration in principales) {
                if (consultation != null && PlanEvolutif.aUnPlan(consultation, ration)) {
                    val etapes = PlanEvolutif.planTrie(consultation, ration)
                    if (etapes.size > ETAPES_EN_PORTRAIT_MAX) paysage = true
                    append(planEvolutif(consultation, ration, etapes, data))
                } else append(rationNommee(ration))
            }
        }
        return BlocsHtml.enTete(data.title.ifBlank { translate("doc.ordonnance") }, paysage) +
            BlocsHtml.enTetePraticien(data.practitioner, data.clinique) +
            BlocsHtml.animal(data.animal) +
            blocsRations +
            conseils(data.conseils) +
            BlocsHtml.notes(data.additionalText) +
            BlocsHtml.conseilsChoisis(data.htmlSections) +
            BlocsHtml.pied()
    }

    private fun rationNommee(ration: Ration): String {
        val titre = if (ration.name.isBlank()) "" else "<h2>${texte("doc.rationNommee", ration.name)}</h2>"
        return "<div class='section'>$titre${BlocsHtml.ration(ration)}</div>"
    }

    private fun conseils(conseils: List<String>): String {
        if (conseils.isEmpty()) return ""
        val puces = conseils.joinToString("\n") { "<li>${it.echapperHtml()}</li>" }
        return """
            <div class='section'>
                <h2>${texte("doc.conseils")}</h2>
                <ul>$puces</ul>
            </div>
        """.trimIndent()
    }

    /**
     * Plan évolutif : une ligne par ingrédient, une colonne par étape (triées), masses en g/j avec
     * l'équivalent en unités (sachet, cuillère...) quand l'aliment en définit. Pas d'interpolation.
     */
    private suspend fun planEvolutif(
        consultation: ConsultationEv,
        parent: Ration,
        etapes: List<Ration>,
        data: ExportData
    ): String {
        val distinctives = PlanEvolutif.variablesDistinctives(consultation, parent)
        val entetes = etapes.joinToString("") { etape ->
            val libelle = PlanEvolutif.libelleEtape(consultation, etape, distinctives)
            val entete =
                if (PlanEvolutif.estRationParente(etape)) translate(Evolutive.STEP_LABEL_REAL, libelle) else libelle
            "<th class='right'>${entete.echapperHtml()}</th>"
        }
        val lignes = PlanEvolutif.matriceSynthese(consultation, parent).joinToString("\n") { ligne ->
            val nom = ligne.aliment?.let { formatAlimentDisplayName(it) } ?: ligne.nom
            val cellules = ligne.quantites.joinToString("") { quantite ->
                if (quantite == null) "<td class='right muted'>—</td>"
                else {
                    val unites = calculerQuantiteEnUnites(AlimentRation(aliment = ligne.aliment, quantite = quantite))
                    "<td class='right'>${TextUtils.formatDecimal(quantite, 1)} g${BlocsHtml.enUnites(unites)}</td>"
                }
            }
            "<tr><td>${nom.echapperHtml()}</td>$cellules</tr>"
        }
        val totaux = etapes.joinToString("") {
            "<td class='right'><b>${TextUtils.formatDecimal(it.getQuantiteTotale(), 1)} g</b></td>"
        }
        // buildString est inline : l'appel suspendu y est autorisé (pas joinToString)
        val energies = buildString {
            for (etape in etapes) {
                val energie = etape.getDensiteEnergetiqueMoyenne(
                    referenceEv = data.reference, equations = data.equations
                ) * etape.getQuantiteTotale()
                append("<td class='right'>${TextUtils.formatDecimal(energie, 0)} kcal</td>")
            }
        }
        val nomRation = if (parent.name.isBlank()) "" else " — " + parent.name.echapperHtml()
        return """
            <div class='section'>
                <h2>${texte(Evolutive.PRESCRIPTION_TITLE)}$nomRation</h2>
                <div class='small muted'>${texte(Evolutive.PRESCRIPTION_HINT)}</div>
                <table>
                    <thead><tr><th>${texte(Evolutive.INGREDIENT)}</th>$entetes</tr></thead>
                    <tbody>
                        $lignes
                        <tr><td><b>${texte(Evolutive.TOTAL_ROW)}</b></td>$totaux</tr>
                        <tr><td>${texte(Evolutive.ENERGY_ROW)}</td>$energies</tr>
                    </tbody>
                </table>
            </div>
        """.trimIndent()
    }
}
