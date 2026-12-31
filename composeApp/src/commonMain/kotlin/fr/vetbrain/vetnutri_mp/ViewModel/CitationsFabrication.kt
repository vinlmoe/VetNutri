package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.ParametresFabrication
import fr.vetbrain.vetnutri_mp.Data.PublicationThermique
import fr.vetbrain.vetnutri_mp.Data.SourcesThermiques
import fr.vetbrain.vetnutri_mp.Data.TraceConstante
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.BiblioRefRepository
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import kotlinx.coroutines.flow.first

/** Publication ou référence citée de chaque constante utilisée. */
internal fun ParametresFabrication.traces(bibliographie: List<BiblioRef>): List<TraceConstante> =
    SourcesThermiques.traces(cinetiques, bibliographie.associateBy { it.uuid })

/** Référence de la bibliographie qui correspond déjà à cette publication. */
internal fun PublicationThermique.dans(bibliographie: List<BiblioRef>): BiblioRef? =
    bibliographie.firstOrNull { titre.isNotBlank() && it.completeRef.contains(titre, ignoreCase = true) }

/** Références de la bibliographie de l'application que cite une fabrication, créées au besoin. */
internal class CitationsFabrication(private val biblioRefRepository: BiblioRefRepository) {

    /** Identifiants donnés aux publications absentes de la bibliographie : les mêmes d'un export à l'autre. */
    private val identifiants = mutableMapOf<String, String>()

    /**
     * Références sur lesquelles s'appuient les constantes de [p] (celles que l'utilisateur a citées
     * comprises), et le nombre de références créées. Sans [enregistrer], celles qui manquent sont
     * rendues sans être écrites dans la base.
     */
    suspend fun publications(p: ParametresFabrication, enregistrer: Boolean = true): Pair<List<BiblioRef>, Int> {
        val bibliographie = biblioRefRepository.getAllBiblioRefs().first()
        val traces = p.traces(bibliographie)
        val conservation = if (p.conservation.agit) SourcesThermiques.CONSERVATION else emptyList()
        var ajoutees = 0
        val parPublication = (traces.flatMap { it.appuis } + conservation).groupBy { it.publication }
        val publiees = parPublication.map { (publication, appuis) ->
            publication.dans(bibliographie) ?: publication.versBiblioRef(
                uuid = identifiants.getOrPut(publication.id) { genUUID() },
                commentaire = appuis.distinct().joinToString(" ") { translate("fabrication.source.${it.cle}") }
            ).also {
                if (enregistrer) biblioRefRepository.insertBiblioRef(it)
                ajoutees++
            }
        }
        return (publiees + traces.mapNotNull { it.citation }).distinctBy { it.uuid } to ajoutees
    }
}
