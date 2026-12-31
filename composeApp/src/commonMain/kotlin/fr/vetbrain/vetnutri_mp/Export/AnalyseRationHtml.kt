package fr.vetbrain.vetnutri_mp.Export

import fr.vetbrain.vetnutri_mp.Data.BaseQuantite
import fr.vetbrain.vetnutri_mp.Data.BulletGraphData
import fr.vetbrain.vetnutri_mp.Data.ContributionIngredient
import fr.vetbrain.vetnutri_mp.Data.EcartCible
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.NiveauZone
import fr.vetbrain.vetnutri_mp.Data.PartNutriment
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.ValeurNutritionnelle
import fr.vetbrain.vetnutri_mp.Data.aMontrer
import fr.vetbrain.vetnutri_mp.Data.analyserValeursNutritionnellesRation
import fr.vetbrain.vetnutri_mp.Data.analyserValeursNutritionnellesRationAvecEquations
import fr.vetbrain.vetnutri_mp.Data.calculerAffichageNutriment
import fr.vetbrain.vetnutri_mp.Data.calculerBulletGraphData
import fr.vetbrain.vetnutri_mp.Data.calculerComposition
import fr.vetbrain.vetnutri_mp.Data.calculerContributionsIngredients
import fr.vetbrain.vetnutri_mp.Data.calculerOrigineEnergetique
import fr.vetbrain.vetnutri_mp.Data.estNutrimentAnalysisRatio
import fr.vetbrain.vetnutri_mp.Data.facteur
import fr.vetbrain.vetnutri_mp.Data.grouperNutrimentsParCategorie
import fr.vetbrain.vetnutri_mp.Data.matiereSecheKg
import fr.vetbrain.vetnutri_mp.Data.obtenirTitreCategorie
import fr.vetbrain.vetnutri_mp.Data.texteBesoinsNonCalcules
import fr.vetbrain.vetnutri_mp.Data.texteMatiereSecheInconnue
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientEnergy
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin
import fr.vetbrain.vetnutri_mp.Export.BlocsHtml.chiffres
import fr.vetbrain.vetnutri_mp.Export.BlocsHtml.texte
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.symbole
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.TextUtils
import fr.vetbrain.vetnutri_mp.Utils.echapperHtml
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation

/**
 * Compte rendu de l'analyse d'une ration : mêmes chiffres, mêmes seuils et mêmes couleurs que l'écran des rations.
 * Tous les nutriments y sont, quel que soit le filtre choisi à l'écran.
 */
internal object AnalyseRationHtml {
    private const val ROUGE = "#B00020"
    private const val BLEU = "#2196F3"
    private const val VERT = "#4CAF50"

    /** Corps du compte rendu : référentiel, bilan énergétique, aliments et nutriments de [ExportData.ration]. */
    suspend fun corps(donnees: ExportData): String {
        val ration = donnees.ration
        return referentiel(donnees.reference) + bilanEnergetique(donnees) +
            if (ration == null) "" else BlocsHtml.ration(ration) + nutriments(ration, donnees)
    }

    private fun referentiel(reference: ReferenceEv?): String {
        if (reference == null) return ""
        val identifiant = reference.uuid.echapperHtml()
        return """
            <div class='section'>
                <h2>${texte("doc.referentiel")}</h2>
                <div><b>${BlocsHtml.etiquette("doc.nom")}</b> ${reference.nom.echapperHtml()}</div>
                <div class='small muted'><b>${BlocsHtml.etiquette("doc.identifiant")}</b> $identifiant</div>
            </div>
        """.trimIndent()
    }

    /** Besoins, énergie apportée et K, colorés comme dans `MetabolicSummarySection`. */
    private fun bilanEnergetique(d: ExportData): String {
        val connus = listOfNotNull(d.besoinEnergetiqueStandard, d.besoinEnergetiqueTotal, d.energieApportee)
        if (connus.isEmpty()) return ""
        fun kcal(v: Double?) = if (v == null) "—" else "${chiffres(v, 0)} ${translate("unite.kcalParJour")}"
        fun ligne(cle: String, valeur: String) = "<tr><td>${texte(cle)}</td><td class='right'>$valeur</td></tr>"
        val total = kcal(d.besoinEnergetiqueTotal)
        val couverture = d.pourcentageCouverture?.let { pourcent(chiffres(it, 0)) } ?: "—"
        val couleurCouverture = couleurEcart(d.pourcentageCouverture, 100.0)
        val couleurK = couleurEcart(d.kObserve, d.kCalcule?.takeIf { it > 0.0 })
        return """
            <div class='section'>
                <h2>${texte("doc.bilanEnergetique")}</h2>
                <table>
                    <tbody>
                        ${ligne("doc.poidsMetabolique", "${chiffres(d.poidsMetabolique, 3)} kg<sup>p</sup>")}
                        ${ligne("doc.bee", kcal(d.besoinEnergetiqueStandard))}
                        ${ligne("doc.energieAdditionnelle", kcal(d.energieAdditionnelle))}
                        <tr><td><b>${texte("doc.besoinTotal")}</b></td><td class='right'><b>$total</b></td></tr>
                        ${ligne("doc.energieApportee", kcal(d.energieApportee))}
                        ${ligne("doc.couverture", "<span style='color:$couleurCouverture'>$couverture</span>")}
                        ${ligne("doc.kCalcule", chiffres(d.kCalcule, 2))}
                        ${ligne("doc.kObserve", "<span style='color:$couleurK'>${chiffres(d.kObserve, 2)}</span>")}
                    </tbody>
                </table>
            </div>
        """.trimIndent()
    }

    /** Vert, orange ou rouge selon l'éloignement de la cible ; encre du texte quand l'une est inconnue. */
    private fun couleurEcart(valeur: Double?, cible: Double?): String =
        if (valeur == null || cible == null) "#222" else when (EcartCible.de(valeur, cible)) {
            EcartCible.PROCHE -> VERT
            EcartCible.ACCEPTABLE -> "#FF9800"
            EcartCible.ELOIGNE -> "#F44336"
        }

    private suspend fun nutriments(ration: Ration, d: ExportData): String {
        val analyse = analyser(ration, d.reference, d.equations)
        if (analyse.isEmpty()) return ""
        val valeurs = analyse.filterValues { it.aMontrer() }
        val tableaux = grouperNutrimentsParCategorie(valeurs)
            .map { (categorie, nutriments) -> tableauCategorie(categorie, nutriments, ration, d) }.joinToString("\n")
        // Un besoin que son équation n'a pas donné n'a pas de repère : le lecteur doit savoir pourquoi
        val besoinsIgnores = (listOfNotNull(d.reference) + d.referencesMaladies).distinctBy { it.uuid }
            .let { listOfNotNull(it.texteBesoinsNonCalcules(), it.texteMatiereSecheInconnue(ration)) }
            .joinToString("") { "<p>${it.echapperHtml()}</p>" }
        return """
            <div class='section'>
                <h2>${texte("doc.analyseNutritionnelle")}</h2>
                $besoinsIgnores
                $tableaux
                ${compositionEtEnergie(valeurs)}
                ${parQuantite(ration, valeurs)}
            </div>
        """.trimIndent()
    }

    /** Apports de la ration, avec les équations du référentiel quand elles sont disponibles. */
    private suspend fun analyser(
        ration: Ration,
        reference: ReferenceEv?,
        equations: EquationSource?
    ): Map<String, ValeurNutritionnelle> {
        if (reference == null || equations == null) return analyserValeursNutritionnellesRation(ration)
        return try {
            analyserValeursNutritionnellesRationAvecEquations(
                ration = ration, equations = equations, referenceEv = reference
            )
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.e("AnalyseRationHtml", "Équations du référentiel inapplicables", e)
            analyserValeursNutritionnellesRation(ration)
        }
    }

    /** Valeur et repère de chaque nutriment d'une catégorie. */
    private suspend fun tableauCategorie(
        categorie: String,
        nutriments: List<Pair<String, ValeurNutritionnelle>>,
        ration: Ration,
        d: ExportData
    ): String {
        val expression = d.typeExpressionBesoin ?: TypeExpressionBesoin.DEFAULT
        val matiereSeche = ration.matiereSecheKg()
        // Un seuil par 1000 kcal se convertit avec le besoin d'entretien brut : restreindre l'énergie (K1 à K5) ne
        // réduit pas le besoin en nutriments. Seule la ligne de l'énergie se compare au besoin réel.
        val entretien = d.besoinEnergetiqueStandard
        val lignes = nutriments.map { (nom, valeur) ->
            val (apport, unite) = calculerAffichageNutriment(
                valeurNutritionnelle = valeur, typeExpressionBesoin = expression, poidsMetabolique = d.poidsMetabolique,
                poidsAnimal = d.poidsAnimal, besoinEnergetiqueEntretien = entretien, matiereSecheKg = matiereSeche,
                referenceUtilisee = d.reference
            )
            val repere = calculerBulletGraphData(
                valeur, d.reference, expression, d.poidsAnimal, d.poidsMetabolique, entretien, d.besoinEnergetiqueTotal,
                matiereSeche
            )?.let {
                repereGraphique(
                    it, calculerContributionsIngredients(ration, valeur.nutriment, d.reference, d.equations)
                )
            } ?: "—"
            val apportEtUnite = if (unite.isNotBlank()) "$apport $unite" else apport
            "<tr><td>${nomDuNutriment(nom, valeur.nutriment)}</td>" +
                "<td class='right'>${apportEtUnite.echapperHtml()}</td><td>$repere</td></tr>"
        }.joinToString("\n")
        return """
                <h3>${obtenirTitreCategorie(categorie)}</h3>
                <table class='nutrient-table'>
                    <colgroup>
                        <col class='col-nom'/><col class='col-valeur'/><col class='col-repere'/>
                    </colgroup>
                    ${BlocsHtml.titresDeColonnes("doc.nutriment", "doc.valeur", "doc.repere")}
                    <tbody>
                        $lignes
                    </tbody>
                </table>
            """.trimIndent()
    }

    /** Nom traduit ; un nutriment personnel et un indicateur d'énergie gardent leur clé [nom]. */
    private fun nomDuNutriment(nom: String, nutriment: Nutrient): String {
        val gardeSaCle = nutriment is CustomNutrient || nutriment is NutrientEnergy
        return (if (gardeSaCle) nom else nutriment.translateEnum()).echapperHtml()
    }

    /**
     * Zones du référentiel (rouge hors minimum et maximum, bleu entre minimum et optimum, vert à l'optimum) et,
     * dessous, l'apport découpé par ingrédient. En tableaux HTML : l'export PDF d'iOS n'affiche pas le SVG, et
     * d'autres moteurs passent des blocs en ligne à la ligne suivante au moindre arrondi.
     */
    private fun repereGraphique(data: BulletGraphData, contributions: List<ContributionIngredient>): String {
        val axe = data.maxAxis
        fun part(v: Double) = (v / axe).coerceIn(0.0, 1.0) * 100.0
        val zones = data.zones().map { part(it.fin) - part(it.debut) to couleur(it.niveau) }
        val apport = part(data.apport)
        val total = contributions.sumOf { it.contribution }
        // Sans détail par ingrédient (un rapport, par exemple), une seule barre sombre
        val segments = if (total <= 0.0) listOf(apport to "#222222")
        else contributions.map { it.contribution / total * apport to BlocsHtml.couleurAliment(it.index) }
        val reste = cellule(100.0 - apport, "transparent")
        return """
            <table class='bullet-graph'>
                <tbody>
                    <tr class='bullet-graph-zone'>${cellules(zones, 100.0)}</tr>
                </tbody>
            </table>
            <table class='bullet-graph' style='margin-top:1px;'>
                <tbody>
                    <tr class='bullet-graph-apport'>${cellules(segments, apport)}$reste</tr>
                </tbody>
            </table>
        """.trimIndent()
    }

    private fun couleur(niveau: NiveauZone): String = when (niveau) {
        NiveauZone.HORS_LIMITES -> ROUGE
        NiveauZone.HORS_OPTIMUM -> BLEU
        NiveauZone.OPTIMUM -> VERT
    }

    /** Segments (largeur en %, couleur) ; le dernier prend ce qui reste de [total], quel que soit l'arrondi. */
    private fun cellules(segments: List<Pair<Double, String>>, total: Double): String {
        var cumul = 0.0
        return segments.mapIndexed { i, (largeur, couleur) ->
            val prise = if (i == segments.lastIndex) total - cumul else largeur
            cumul += prise
            cellule(prise, couleur)
        }.joinToString("")
    }

    private fun cellule(largeur: Double, couleur: String): String =
        if (largeur <= 0.0) ""
        else "<td style='width:${TextUtils.formatDecimal(largeur, 2)}%;background:$couleur;'></td>"

    /** Composition de la matière sèche et origine de l'énergie, en %. */
    private fun compositionEtEnergie(valeurs: Map<String, ValeurNutritionnelle>): String {
        val composition = calculerComposition(valeurs)
        val energie = calculerOrigineEnergetique(valeurs)
        if (composition.isEmpty() && energie.isEmpty()) return ""
        fun tableau(cleTitre: String, parts: List<PartNutriment>): String {
            if (parts.isEmpty()) return ""
            val lignes = parts.joinToString("\n") { (nutriment, _, part) ->
                "<tr><td>${nutriment.translateEnum().echapperHtml()}</td>" +
                    "<td class='right'>${pourcent(chiffres(part, 1))}</td></tr>"
            }
            return """
                <h3>${texte(cleTitre)}</h3>
                <table><tbody>$lignes</tbody></table>
            """.trimIndent()
        }
        return """
            ${tableau("doc.composition", composition)}
            ${tableau("doc.origineEnergie", energie)}
        """.trimIndent()
    }

    /** Apports pour 100 g de ration, 100 g de matière sèche et 1000 kcal ; un rapport garde sa valeur. */
    private fun parQuantite(ration: Ration, valeurs: Map<String, ValeurNutritionnelle>): String {
        fun total(nutriment: Nutrient) = valeurs[nutriment.label]?.valeur ?: 0.0
        val quantite = ration.getQuantiteTotale()
        val matiereSeche = quantite - total(NutrientMain.HUMIDITE)
        val energie = total(NutrientMain.ENERGIE)
        val tableaux = listOf(
            "doc.par100gRation" to BaseQuantite.CENT_G_RATION,
            "doc.par100gMatiereSeche" to BaseQuantite.CENT_G_MATIERE_SECHE,
            "doc.par1000kcal" to BaseQuantite.MILLE_KCAL
        ).mapNotNull { (cleTitre, base) ->
            val facteur = base.facteur(quantite, matiereSeche, energie) ?: return@mapNotNull null
            val lignes = valeurs.entries.joinToString("\n") { (nom, v) ->
                val valeur = if (estNutrimentAnalysisRatio(v.nutriment)) v.valeur else v.valeur * facteur
                "<tr><td>${nomDuNutriment(nom, v.nutriment)}</td>" +
                    "<td class='right'>${chiffres(valeur, 2)} ${v.unite.symbole.echapperHtml()}</td></tr>"
            }
            """
                <h3>${texte(cleTitre)}</h3>
                <table><tbody>$lignes</tbody></table>
            """.trimIndent()
        }.joinToString("\n")
        if (tableaux.isBlank()) return ""
        return """
            <h2>${texte("doc.sectionQuantitative")}</h2>
            $tableaux
        """.trimIndent()
    }
}
