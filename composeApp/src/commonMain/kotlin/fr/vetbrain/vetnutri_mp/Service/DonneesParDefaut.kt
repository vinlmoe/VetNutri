package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.Data.BIBLIO_PAR_DEFAUT
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.ConsultationKeyword
import fr.vetbrain.vetnutri_mp.Repository.BiblioRefRepository
import fr.vetbrain.vetnutri_mp.Repository.ConsultationRepository
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull

private const val TAG = "DonneesParDefaut"

private val MOTS_CLES = listOf(
    "MRC", "IPE", "Entéropathie chronique", "Urolithiases", "Insuffisance hépatique", "Shunt portosystémique",
    "Cardiomyopathie dilatée", "Maladie valvulaire dégénérative", "Cardiomyopathie hypertrophique", "Hypothyroïdie",
    "Hyperthyroïdie", "Diabète sucré", "Diabète insipide", "Obésité", "Cachexie", "Travaux dirigés", "Animal théorique"
)

/** Ajoute les mots-clés de consultation proposés d'office qui manquent, sans distinguer la casse. */
internal suspend fun ajouterMotsClesParDefaut(consultations: ConsultationRepository) {
    val presents = lireOuNull(TAG, "Mots-clés illisibles") {
        consultations.getAllKeywords().mapTo(mutableSetOf()) { it.label.lowercase() }
    } ?: return
    MOTS_CLES.filter { it.lowercase() !in presents }.forEach { libelle ->
        lireOuNull(TAG, "Mot-clé « $libelle » non ajouté") {
            consultations.saveKeyword(ConsultationKeyword(label = libelle))
        }
    }
}

/** Ajoute la publication à laquelle se rattachent les données qui n'en citent aucune (clé étrangère). */
internal suspend fun ajouterReferenceParDefaut(publications: BiblioRefRepository) {
    lireOuNull(TAG, "Référence bibliographique par défaut non ajoutée") {
        if (publications.getBiblioRefById(BIBLIO_PAR_DEFAUT) == null) publications.insertBiblioRef(
            BiblioRef(
                uuid = BIBLIO_PAR_DEFAUT,
                firstAuthor = "Système VetNutri",
                year = 2024,
                completeRef = "Référence par défaut générée automatiquement",
                comments = "Créée automatiquement pour éviter les erreurs de clé étrangère",
                consistent = 1
            )
        )
    }
}
