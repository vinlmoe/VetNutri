package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.PoidsChien.ReglagesPrevisionPoids

/** Calcul de prévision du poids enregistré (traçabilité locale) ; [createdAt] en millisecondes depuis 1970. */
data class CalculPrevisionJournalise(
    val uuid: String,
    val animalUuid: String,
    val createdAt: Long,
    val modelVersion: String,
    val moduleState: String,
    val inputsJson: String,
    val resultsJson: String
)

/** Réglages du module de prévision du poids et journal local de ses calculs. */
interface PrevisionPoidsRepository {
    /** Réglages enregistrés ; ceux par défaut (module désactivé) s'il n'y en a pas ou s'ils sont illisibles. */
    suspend fun lireReglages(): ReglagesPrevisionPoids

    suspend fun enregistrerReglages(reglages: ReglagesPrevisionPoids)

    /** Ajoute un calcul au journal. */
    suspend fun journaliser(calcul: CalculPrevisionJournalise)

    suspend fun dernierCalcul(animalUuid: String): CalculPrevisionJournalise?
}
