package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.CopieRemisePreparee
import fr.vetbrain.vetnutri_mp.Data.fichesCitees
import fr.vetbrain.vetnutri_mp.Data.lireEnveloppe
import fr.vetbrain.vetnutri_mp.Data.preparerCasRecu
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val ORIGINE = "FichesRecues"

/**
 * Fiches venues d'un autre compte (copies remises, cas reçus pour avis) : importées sans réécrire celles du compte.
 * Une fiche de lecture n'est là que le temps de lire un cas ; elle se retire ensuite avec ses aliments et référentiels.
 */
internal class FichesRecues(
    private val exportImport: ExportImportRepository,
    private val aliments: FoodRepository?,
    private val referentiels: ReferenceEvRepositoryInterface?,
    private val animaux: AnimalRepository?
) {
    private class FicheDeLecture(val animalId: String, val aliments: Set<String>, val referentiels: Set<String>)

    private val deLecture = mutableMapOf<String, FicheDeLecture>()
    private val verrou = Mutex()

    /** Fiches que le compte a déjà, cherchées une seule fois pour toutes les fiches reçues qui les citent. */
    inner class Connues {
        private val alimentsVus = HashMap<String, Boolean>()
        private val referentielsVus = HashMap<String, Boolean>()

        /** Parmi les fiches données avec [recue], celles que le compte a : aliments, puis référentiels. */
        suspend fun parmi(recue: ApiEnvelope?): Pair<Set<String>, Set<String>> {
            val (cites, referentielsCites) = fichesCitees(recue)
            val nouveaux = cites.filter { it !in alimentsVus }
            if (nouveaux.isNotEmpty()) {
                // Une seule lecture pour tous les aliments (en ligne : un appel, pas un par aliment)
                val connus = aliments?.getFoodsByUuids(nouveaux)?.keys.orEmpty()
                nouveaux.forEach { alimentsVus[it] = it in connus }
            }
            for (id in referentielsCites) if (id !in referentielsVus)
                referentielsVus[id] = referentiels?.getReferenceEvById(id) != null
            return cites.filter { alimentsVus[it] == true }.toSet() to
                referentielsCites.filter { referentielsVus[it] == true }.toSet()
        }
    }

    private suspend fun retirerAnimal(id: String): Boolean {
        val animal = animaux?.getAnimalById(id) ?: return false
        animaux.deleteAnimal(animal)
        return true
    }

    /**
     * Importe une fiche préparée ; import partiel (fiche refusée, erreur) : l'animal déjà créé est retiré, pour
     * que l'essai suivant la reprenne au lieu de la croire chargée. Lève l'erreur de l'import.
     */
    suspend fun importer(prete: CopieRemisePreparee) {
        try {
            exportImport.importAll(checkNotNull(prete.enveloppe)).requireComplete()
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            sansEchec("Fiche partielle non retirée") { prete.animalId?.let { retirerAnimal(it) } }
            throw e
        }
    }

    /**
     * Importe plusieurs fiches, d'identifiants tous différents, en un seul enregistrement. Lève une erreur si l'une
     * d'elles échoue, sans laisser d'animal importé.
     */
    suspend fun importerEnsemble(pretes: List<CopieRemisePreparee>) {
        val fiches = pretes.map { checkNotNull(it.enveloppe) }
        val ensemble = fiches.first().copy(
            animals = fiches.flatMap { it.animals },
            foods = fiches.flatMap { it.foods },
            equations = fiches.flatMap { it.equations },
            references = fiches.flatMap { it.references },
            customNutrients = fiches.flatMap { it.customNutrients }.distinct()
        )
        try {
            exportImport.groupe.grouper { exportImport.importAll(ensemble).requireComplete() }
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            sansEchec("Fiches partielles non retirées") { ensemble.animals.forEach { retirerAnimal(it.uuid) } }
            throw e
        }
    }

    /** Pendant [bloc], la liste des aliments proposés n'est pas relue à chaque fiche importée : elle l'est à la fin. */
    suspend fun <T> enSerie(bloc: suspend () -> T): T {
        aliments?.beginBatch()
        try {
            return bloc()
        } finally {
            aliments?.endBatch()
        }
    }

    private suspend fun sansEchec(echec: String, bloc: suspend () -> Unit) {
        try {
            bloc()
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.w(ORIGINE, "$echec : ${e.message}")
        }
    }

    /**
     * Importe le cas [casId] ([preparerCasRecu]) et rend son animal, créé ou déjà là. En [lecture], la nouvelle fiche
     * remplace celle d'une ouverture précédente (un cas vivant a pu changer). [deplacement] : un duplicata déjà là
     * est une erreur (rien à retirer au départ).
     */
    suspend fun importerCas(
        casId: String,
        contenu: String,
        lecture: Boolean,
        titre: String?,
        lecteur: String?,
        deplacement: Boolean
    ): String? = verrou.withLock {
        val (alimentsConnus, referentielsConnus) = Connues().parmi(lireEnveloppe(contenu, ORIGINE))
        val prete = preparerCasRecu(casId, contenu, alimentsConnus, referentielsConnus, lecture, titre, lecteur)
        prete.erreur?.let { error(it) }
        val animalId = prete.animalId
        if (lecture) {
            // Ancienne fiche retirée et nouvelle importée en un seul enregistrement
            exportImport.groupe.grouper {
                retirerFicheDeLecture(casId, animalId)
                importer(prete)
            }
            val (importes, referentielsImportes) = fichesCitees(prete.enveloppe)
            deLecture[casId] = FicheDeLecture(animalId.orEmpty(), importes, referentielsImportes)
        } else if (animalId?.let { animaux?.getAnimalById(it) } == null) {
            exportImport.groupe.grouper { importer(prete) }
        } else if (deplacement) {
            error(translate("cas.deplacer.dejaLa"))
        }
        animalId
    }

    /** Retire l'animal de la fiche de lecture (à défaut [animalId]), puis les fiches importées avec lui. */
    private suspend fun retirerFicheDeLecture(casId: String, animalId: String?) {
        val fiche = deLecture.remove(casId)
        (fiche?.animalId ?: animalId)?.let { retirerAnimal(it) }
        // Fiches propres au cas (identifiants préfixés) : aucune autre fiche du compte ne les cite
        fiche?.aliments?.forEach { sansEchec("Aliment d'une fiche de lecture non retiré") { aliments?.deleteFood(it) } }
        fiche?.referentiels?.forEach {
            sansEchec("Référentiel d'une fiche de lecture non retiré") { referentiels?.deleteReferenceEv(it) }
        }
    }

    /** Retire toutes les fiches de lecture. */
    suspend fun retirerFichesDeLecture() = verrou.withLock {
        if (deLecture.isNotEmpty()) exportImport.groupe.grouper {
            deLecture.keys.toList().forEach { retirerFicheDeLecture(it, null) }
        }
    }

    /** Retire les animaux [ids], sauf ceux d'un cas ouvert en ce moment ; vrai si l'un d'eux l'a été. */
    suspend fun retirerAnimaux(ids: List<String>): Boolean = verrou.withLock {
        val ouverts = deLecture.values.map { it.animalId }.toSet()
        val aRetirer = ids.filter { it !in ouverts }
        var retire = false
        if (aRetirer.isNotEmpty()) exportImport.groupe.grouper {
            aRetirer.forEach { if (retirerAnimal(it)) retire = true }
        }
        retire
    }
}
