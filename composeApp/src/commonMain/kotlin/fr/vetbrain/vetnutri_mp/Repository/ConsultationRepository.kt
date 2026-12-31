package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationKeyword
import kotlinx.datetime.LocalDate

/** Mots-clés et date de la dernière consultation d'un animal. */
data class ResumeConsultations(val keywordIds: Set<String>, val derniereDate: LocalDate?)

/** Consultations et leurs mots-clés. Implémentation Room : [DatabaseConsultationRepository]. */
interface ConsultationRepository {
    /** Crée la consultation, ou remplace la fiche, les rations et les variables de celle qui existe déjà. */
    suspend fun saveConsultation(consultation: ConsultationEv)

    /**
     * Enregistre une consultation ouverte à l'écran. Vrai si des modifications faites ailleurs
     * depuis son ouverture y ont été réunies : la consultation affichée est à relire.
     */
    suspend fun enregistrerConsultation(consultation: ConsultationEv): Boolean {
        saveConsultation(consultation)
        return false
    }

    /** Consultations de l'animal avec leurs rations et les fiches complètes de leurs aliments. */
    suspend fun getConsultationsForAnimal(animalId: String): List<ConsultationEv>

    /**
     * Consultations complètes de plusieurs animaux, par animal, lues en une fois (export, analyse croisée). Pour lire
     * seulement : une fiche à modifier s'ouvre par [getConsultationById].
     */
    suspend fun getConsultationsForAnimals(animalIds: Collection<String>): Map<String, List<ConsultationEv>>

    /** Consultation avec ses rations et les fiches complètes de leurs aliments ; null si introuvable. */
    suspend fun getConsultationById(id: String): ConsultationEv?

    suspend fun deleteConsultation(consultation: ConsultationEv)

    suspend fun getAllKeywords(): List<ConsultationKeyword>

    /**
     * Mots-clés et date de la dernière consultation de chaque animal qui en a, en une lecture
     * (liste des animaux) : ne charge ni rations ni aliments.
     */
    suspend fun getConsultationSummaries(): Map<String, ResumeConsultations>

    suspend fun saveKeyword(keyword: ConsultationKeyword)

    /** Fusionne les mots-clés livrés en double ; renvoie le nombre de consultations modifiées. */
    suspend fun mergeDuplicateKeywords(): Int
}
