package fr.vetbrain.vetnutri_mp.View

import fr.vetbrain.vetnutri_mp.Export.DocumentAliments
import fr.vetbrain.vetnutri_mp.Export.DocumentComparaisonGroupes
import fr.vetbrain.vetnutri_mp.Export.DocumentGraphiquesAliments
import fr.vetbrain.vetnutri_mp.Export.ElementGraphiqueExporte
import fr.vetbrain.vetnutri_mp.Export.GraphiqueExporte
import fr.vetbrain.vetnutri_mp.Export.LibellesExportAliments
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.FormatExport

/** Onglets de l'analyse des aliments ; les documents reconnaissent un onglet à sa [cle] (`AlimentsModules.kt`). */
internal enum class OngletAliments(val cle: String, val libelle: String) {
    DENSITE("densite_energetique", "chart.energyDensityLabel"),
    PROTEINES_LIPIDES("protein_lipid", "auto.view.analysegraphiquealimentsview.proteines_lipides"),
    PHOSPHORE_PROTEINES("phosphore_protein", "auto.view.analysegraphiquealimentsview.phosphore_proteines"),
    CALCIUM_PHOSPHORE("calcium_phosphore", "auto.view.analysegraphiquealimentsview.calcium_phosphore"),
    NUTRIMENTS("nutriments_perso", "auto.view.analysegraphiquealimentsview.nutriments_personnalisas"),
    ANALYSE_DETAILLEE("analyse_detaillee", "auto.view.analysegraphiquealimentsview.analyse_dataillae"),
    HEATMAP("heatmap", "auto.view.analysegraphiquealimentsview.heatmap"),
    COMPARAISON("comparaison", "graph.comparaison.tab");

    /** Tableau, exporté comme tel : il défile et ne tient pas dans une image. */
    val enTableau: Boolean get() = this == HEATMAP || this == ANALYSE_DETAILLEE
}

/** Onglets exportables, dans l'ordre du document : graphiques en image, puis tableaux. */
internal fun ongletsExportables(avecComparaison: Boolean): List<OngletAliments> = listOfNotNull(
    OngletAliments.DENSITE,
    OngletAliments.PROTEINES_LIPIDES,
    OngletAliments.PHOSPHORE_PROTEINES,
    OngletAliments.CALCIUM_PHOSPHORE,
    OngletAliments.NUTRIMENTS,
    OngletAliments.COMPARAISON.takeIf { avecComparaison },
    OngletAliments.HEATMAP,
    OngletAliments.ANALYSE_DETAILLEE
)

/** Titre de l'[onglet] dans le dialogue d'export et le document ; [nutriments] : ceux de l'onglet personnalisé. */
internal fun titreExport(onglet: OngletAliments, nutriments: List<NutrimentOption>): String = when (onglet) {
    OngletAliments.NUTRIMENTS -> translate(
        "graphAliments.export.custom",
        nutriments.filter { it.nutriment != null }.joinToString(" / ") { it.displayName }
    )
    OngletAliments.COMPARAISON -> translate("graph.comparaison.title")
    OngletAliments.HEATMAP ->
        translate("graphAliments.export.asTable", translate("graphAliments.export.heatmapTitle"))
    OngletAliments.ANALYSE_DETAILLEE -> translate("graphAliments.export.asTable", translate(onglet.libelle))
    else -> translate(onglet.libelle)
}

/** Aliments, rations et sommes représentés sur les graphiques, avec leur repère. */
private fun elementsPourExport(donnees: List<AlimentAnalyseData>): List<ElementGraphiqueExporte> =
    donnees.map {
        ElementGraphiqueExporte(
            repere = it.graphLabel,
            nom = it.nomSansRepere,
            detail = when {
                it.isRationSum -> translate("graphAliments.export.sum")
                it.rationActual == true -> translate("graph.export.doc.current")
                it.rationActual == false -> translate("graph.export.doc.proposed")
                else -> it.aliment.brand.orEmpty()
            }
        )
    }

/** Document des [onglets] choisis : les [graphiques] capturés, puis les tableaux et la comparaison de l'écran. */
internal suspend fun documentDesAliments(
    onglets: List<OngletAliments>,
    graphiques: List<GraphiqueExporte>,
    donnees: DonneesAliments,
    sources: SourcesAliments,
    reglages: ReglagesAliments
): DocumentAliments {
    val seche = reglages.enMatiereSeche
    val nombre = { valeur: Double -> DocumentComparaisonGroupes.nombre(valeur, libellesStatistiques()) }
    return DocumentAliments(
        titre = translate("graphAliments.export.docTitle"),
        sousTitre = listOfNotNull(sources.reference?.nom?.takeIf { it.isNotBlank() }, baseAliments(seche))
            .joinToString(" · "),
        graphiques = graphiques,
        elements = elementsPourExport(donnees.representes),
        tableaux = listOfNotNull(
            if (OngletAliments.HEATMAP !in onglets) null
            else tableauHeatMap(
                donnees.visibles, sources.reference, sources.equations, sources.entretien,
                reglages.auMinimum, reglages.coefficient, nombre
            ),
            if (OngletAliments.ANALYSE_DETAILLEE !in onglets) null
            else tableauAnalyseDetaillee(donnees.visibles, sources.reference, sources.equations, seche, nombre)
        ),
        comparaison = if (OngletAliments.COMPARAISON !in onglets) null
        else comparaisonPourExport(donnees.boites, donnees.visibles, donnees.groupeB, donnees.noms)
    )
}

/** Texte du [document] dans le [format] choisi et dans la langue de l'interface. */
internal fun texteDuDocument(document: DocumentAliments, format: FormatExport): String {
    val libelles = LibellesExportAliments(
        graphiques = translate("graph.export.doc.charts"),
        elements = translate("graphAliments.export.elements"),
        numero = translate("graphAliments.export.number"),
        detail = translate("graphAliments.export.detail"),
        statistiques = libellesStatistiques()
    )
    return when (format) {
        FormatExport.MARKDOWN -> DocumentGraphiquesAliments.markdown(document, libelles)
        FormatExport.LATEX -> DocumentGraphiquesAliments.latex(document, libelles)
    }
}
