package fr.vetbrain.vetnutri_mp.Export

import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin
import kotlin.concurrent.Volatile

/** Documents HTML que sait écrire [HtmlDocumentBuilder]. */
enum class DocumentType {
    /** Compte rendu de l'analyse d'une ration. */
    RATION_ANALYSIS,
    /** Ordonnance : rations, conseils et notes. */
    PRESCRIPTION,
    /** Fiche d'un aliment fabriqué ([ExportData.fiche]). */
    FICHE_ALIMENT
}

/** Partie d'une fiche : un texte, puis un tableau dont la première colonne est un libellé et les autres des valeurs. */
data class SectionFiche(
    val titre: String,
    val texte: String = "",
    val entetes: List<String> = emptyList(),
    val lignes: List<List<String>> = emptyList(),
    val remarque: String = ""
)

/** Contenu de la fiche d'un aliment fabriqué. */
data class FicheAliment(val sousTitre: String, val sections: List<SectionFiche>)

/** Praticien des préférences, en tête de l'ordonnance. */
data class PractitionerInfo(
    val nom: String,
    val numeroOrdre: String,
    val adressePostale: String,
    val codePostal: String,
    val ville: String,
    val telephone: String,
    val email: String
)

/**
 * Espace ouvert (clinique, école…) en tête des documents : son logo (adresse `data:` d'une image PNG
 * ou JPEG) et ses coordonnées, qui remplacent celles des préférences quand il en a.
 */
data class CliniqueInfo(
    val nom: String,
    val adressePostale: String,
    val codePostal: String,
    val ville: String,
    val telephone: String,
    val email: String,
    val logoDataUri: String? = null
)

/**
 * Logo et coordonnées de l'espace ouvert, lus au choix de l'espace (`AppPrincipale`) : tous les
 * documents ([HtmlDocumentBuilder.buildHtml]) les prennent sans que chaque écran d'export les passe.
 * null : pas d'espace, rien de renseigné, ou serveur injoignable (en-tête des préférences seul).
 */
object IdentiteDocuments {
    @Volatile
    var courante: CliniqueInfo? = null
}

/** Contenu d'un document ; chaque [DocumentType] n'en lit que sa part. */
data class ExportData(
    val animal: AnimalEv?,
    /** Ration analysée. */
    val ration: Ration?,
    val reference: ReferenceEv?,
    val conseils: List<String> = emptyList(),
    /** Vide : titre par défaut du document. */
    val title: String = "",
    val additionalText: String = "",
    val htmlSections: List<HtmlSection> = emptyList(),
    /** Rations de l'ordonnance. */
    val rations: List<Ration> = emptyList(),
    val practitioner: PractitionerInfo? = null,
    val clinique: CliniqueInfo? = null,
    /** Unités d'affichage des apports ; n'intervient dans aucun calcul. */
    val typeExpressionBesoin: TypeExpressionBesoin? = null,
    val poidsAnimal: Double? = null,
    val poidsMetabolique: Double? = null,
    val isLandscape: Boolean = false,
    // Bilan énergétique de la ration analysée (kcal/j, K sans unité, couverture en %), tel que l'écran l'affiche
    val besoinEnergetiqueTotal: Double? = null,
    val besoinEnergetiqueStandard: Double? = null,
    val energieApportee: Double? = null,
    val energieAdditionnelle: Double? = null,
    val kCalcule: Double? = null,
    val kObserve: Double? = null,
    val pourcentageCouverture: Double? = null,
    val equations: EquationSource? = null,
    val referencesMaladies: List<ReferenceEv> = emptyList(),
    /** Consultation de l'ordonnance : un plan évolutif y est écrit en tableau ingrédients × étapes. */
    val consultation: ConsultationEv? = null,
    val fiche: FicheAliment? = null
)
