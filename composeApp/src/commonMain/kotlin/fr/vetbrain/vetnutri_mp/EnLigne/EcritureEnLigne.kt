package fr.vetbrain.vetnutri_mp.EnLigne

import fr.vetbrain.vetnutri_mp.Sync.CleLigne
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/** Nature d'une modification calculée à la fin d'une écriture en ligne. */
enum class NatureModification { CREATION, MODIFICATION, SUPPRESSION }

/**
 * Écriture en cours (élément du contexte de coroutine) : les DAO en ligne lisent et écrivent dans
 * [ecarts] au-dessus des données de l'espace ; [BaseEnLigne] calcule à la fin ce qui a changé et
 * l'envoie en un seul `POST …/sync`.
 */
class EcritureEnLigne(
        /**
         * Versions de base imposées par la saisie (table → clé → version lue à l'ouverture). Une
         * table présente ici est **couverte** : une de ses lignes absente de la carte (ajoutée
         * ailleurs après l'ouverture) n'est jamais supprimée par cette écriture.
         */
        val versionsImposees: Map<String, Map<String, Long?>>,
        /** Modifications que cette écriture a le droit d'envoyer (les autres sont ignorées). */
        val filtre: (table: String, nature: NatureModification) -> Boolean
) : AbstractCoroutineContextElement(Cle) {
    companion object Cle : CoroutineContext.Key<EcritureEnLigne>

    /** Table → clé → ligne écrite, ou null si elle est supprimée. */
    val ecarts = LinkedHashMap<String, LinkedHashMap<String, Any?>>()

    /** Écarts de [table], à compléter. */
    fun ecart(table: String): LinkedHashMap<String, Any?> = ecarts.getOrPut(table) { LinkedHashMap() }

    /** Lignes écrites par un import ([ImportEnCours]) : recréées même si elles avaient été supprimées. */
    internal val importees = mutableSetOf<CleLigne>()

    /** Lignes supprimées ailleurs mais modifiées par cette saisie : remises. */
    internal val remises = mutableSetOf<CleLigne>()
}

/**
 * Import en cours (élément du contexte de coroutine) : importer un fichier, un cas ou une copie est
 * un geste voulu, qui recrée aussi les lignes supprimées avant l'ouverture de la page. Sans lui, une
 * ligne supprimée ailleurs n'est jamais recréée par une fiche ouverte avant.
 */
object ImportEnCours : AbstractCoroutineContextElement(ImportEnCours.Cle) {
    object Cle : CoroutineContext.Key<ImportEnCours>
}

/**
 * Import de fichier en cours (élément du contexte de coroutine) : un identifiant déjà pris par un
 * autre espace est noté ici au lieu d'être montré, l'import recommence sous de nouveaux
 * identifiants (`ExportImportRepository.importerFichier`).
 */
class SuiviImport : AbstractCoroutineContextElement(Cle) {
    companion object Cle : CoroutineContext.Key<SuiviImport>

    /** Espace où un identifiant du fichier a été refusé ; null : aucun refus de ce genre. */
    var espaceDuRefus: String? = null
        internal set
}
