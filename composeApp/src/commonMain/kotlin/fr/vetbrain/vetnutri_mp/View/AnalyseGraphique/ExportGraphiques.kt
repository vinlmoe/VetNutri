package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.PlanEvolutif
import fr.vetbrain.vetnutri_mp.Export.AlimentExporte
import fr.vetbrain.vetnutri_mp.Export.LibellesExport
import fr.vetbrain.vetnutri_mp.Export.RationExportee
import fr.vetbrain.vetnutri_mp.Localization.enFrancais
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.enTexte

/** Format du document exporté avec les images des graphiques. */
enum class FormatExport(val extension: String, val libelle: String) {
    MARKDOWN("md", "Markdown"),
    LATEX("tex", "LaTeX")
}

/**
 * Rations des consultations affichées, numérotées comme sur les graphiques ([numeroRationGraphique]) ; les sommes
 * « Σ » sont calculées, pas saisies : elles n'ont pas de tableau d'aliments.
 */
internal fun rationsPourExport(consultations: List<ConsultationEv>): List<RationExportee> =
    consultations.flatMapIndexed { rang, consultation ->
        consultation.rations.filterNot { estSommeGraphique(it.uuid) }.map { ration ->
            RationExportee(
                repere = numeroRationGraphique(rang, consultation.rations, ration).toString(),
                nom = ration.name,
                consultation = consultation.date?.enTexte().orEmpty(),
                actuelle = PlanEvolutif.estActuelle(consultation, ration),
                aliments = ration.alimentMutableList.map {
                    AlimentExporte(it.aliment?.nom.orEmpty(), it.aliment?.brand.orEmpty(), it.quantite)
                }
            )
        }
    }

/** Langue du document pour l'extension babel de LaTeX. */
internal val langueLatex: String get() = if (enFrancais()) "french" else "english"

/** Libellés du document dans la langue de l'interface. */
internal fun libellesExport(): LibellesExport = LibellesExport(
    graphiques = translate("graph.export.doc.charts"),
    rations = translate("graph.export.doc.rations"),
    aliment = translate("graph.export.doc.food"),
    marque = translate("graph.export.doc.brand"),
    quantite = translate("graph.export.doc.quantity"),
    part = translate("graph.export.doc.share"),
    total = translate("graph.export.doc.total"),
    rationActuelle = translate("graph.export.doc.current"),
    rationProposee = translate("graph.export.doc.proposed"),
    consultation = translate("graph.export.doc.consultation"),
    virguleDecimale = enFrancais(),
    langueLatex = langueLatex
)

/** Nom de fichier sans accent, espace ni caractère réservé. */
internal fun nomFichierSur(texte: String): String =
    Recherche.sansAccents(texte).map { if (it.code < 128 && (it.isLetterOrDigit() || it == '-')) it else '_' }
        .joinToString("").replace(Regex("_+"), "_").trim('_').ifEmpty { "animal" }
