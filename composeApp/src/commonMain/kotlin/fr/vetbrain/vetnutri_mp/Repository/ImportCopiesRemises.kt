package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.CopieRemisePreparee
import fr.vetbrain.vetnutri_mp.Data.exerciceDuCas
import fr.vetbrain.vetnutri_mp.Data.lireEnveloppe
import fr.vetbrain.vetnutri_mp.Data.preparerCopieRemise
import fr.vetbrain.vetnutri_mp.Examens.CopieRemise
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.withContext

/** Lignes envoyées ensemble ; le serveur en refuse plus de 500 (`SyncService::MAX_CHANGES`). */
private const val LIGNES_PAR_ENVOI = 400

/** Lignes qu'ajoute à la base l'import de cette fiche. */
internal fun ApiEnvelope.nombreDeLignes(): Int =
    animals.sumOf { a ->
        1 + a.weights.size + a.consultations.sumOf { c ->
            1 + c.supplementalVariables.size + c.rations.sumOf { 1 + it.items.size + it.supplementalVariables.size }
        }
    } + foods.sumOf { 1 + it.nutrients.size + it.energyPerSpecies.size + it.biblioRefIds.size } +
        references.sumOf { 1 + it.nutrients.size + it.coefficients.size + it.equationsNut.size } + equations.size

/**
 * Import des [copies] remises d'un examen, demandées une à une et dans leur ordre. La première qui manque importe avec
 * elle les suivantes, en un seul enregistrement : en ligne, chaque envoi se fait attendre, et fait relire la base.
 * [dejaLa] : celles qui sont dans la base.
 */
internal class ImportCopiesRemises(
    private val fiches: FichesRecues,
    private val copies: List<CopieRemise>,
    private val examId: String,
    private val exercice: String,
    private val dejaLa: (CopieRemise) -> Boolean
) {
    private class Faite(val animalId: String?, val erreur: Exception?)

    private val connues = fiches.Connues()
    private val preparees = HashMap<String, CopieRemisePreparee>()
    private val faites = HashMap<String, Faite>()

    /** Importe [copie], si ce n'est fait, et rend son animal ; lève l'erreur de son import. */
    suspend fun importer(copie: CopieRemise): String? {
        if (copie.id !in faites) importerAvecLesSuivantes(copie)
        val faite = faites.getValue(copie.id)
        faite.erreur?.let { throw it }
        return faite.animalId
    }

    private suspend fun importerAvecLesSuivantes(premiere: CopieRemise) {
        val lot = mutableListOf<Pair<CopieRemise, CopieRemisePreparee>>()
        var lignes = 0
        for (copie in copies.subList(copies.indexOfFirst { it.id == premiere.id }, copies.size)) {
            if (copie.id in faites || dejaLa(copie)) continue
            val prete = preparees.getOrPut(copie.id) { preparer(copie) }
            val enveloppe = prete.enveloppe
            if (enveloppe == null) {
                faites[copie.id] = Faite(null, IllegalStateException(prete.erreur))
                continue
            }
            val siennes = enveloppe.nombreDeLignes()
            if (lot.isNotEmpty() && lignes + siennes > LIGNES_PAR_ENVOI) break
            lot += copie to prete
            lignes += siennes
        }
        if (!(lignes <= LIGNES_PAR_ENVOI && importerEnsemble(lot))) lot.forEach { importerSeule(it) }
        lot.forEach { (copie, _) -> preparees.remove(copie.id) }
    }

    private suspend fun preparer(copie: CopieRemise): CopieRemisePreparee = withContext(AppDispatchers.IO) {
        val lue = copie.copy?.let { lireEnveloppe(it, ORIGINE) }
        val (aliments, referentiels) = connues.parmi(lue)
        preparerCopieRemise(copie, examId, exerciceDuCas(exercice, copie.caseNumber), aliments, referentiels, lue)
    }

    /** Faux si l'une des copies, ou l'envoi, a échoué : elles sont alors à reprendre une par une. */
    private suspend fun importerEnsemble(lot: List<Pair<CopieRemise, CopieRemisePreparee>>): Boolean = try {
        fiches.importerEnsemble(lot.map { it.second })
        lot.forEach { (copie, prete) -> faites[copie.id] = Faite(prete.animalId, null) }
        true
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        AppLog.w(ORIGINE, "Lot de ${lot.size} copies refusé : ${e.message}")
        false
    }

    private suspend fun importerSeule(aFaire: Pair<CopieRemise, CopieRemisePreparee>) {
        val (copie, prete) = aFaire
        val erreur = try {
            fiches.importer(prete)
            null
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            e
        }
        faites[copie.id] = Faite(prete.animalId, erreur)
    }

    private companion object {
        const val ORIGINE = "ImportCopiesRemises"
    }
}
