package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Export.HtmlSection

/**
 * Conseils personnalisés (sections HTML de catégorie `CONSEIL…`) et leurs modèles. Implémentation Room :
 * [DatabaseConseilRepository].
 */
interface ConseilRepository {
    /** Tous les conseils, désactivés compris. */
    suspend fun getConseils(): Result<List<HtmlSection>>

    /** Conseils à proposer dans une ordonnance. */
    suspend fun getConseilsActifs(): Result<List<HtmlSection>> =
        getConseils().map { conseils -> conseils.filter { it.isActive } }

    /** Nombre de conseils actifs, modèles exclus. */
    suspend fun getConseilsCount(): Result<Int>

    suspend fun getTemplatesConseils(): Result<List<HtmlSection>>

    /** Crée et enregistre un conseil au contenu du modèle ; échoue si le modèle n'existe pas. */
    suspend fun creerConseilDepuisTemplate(templateId: String, titre: String): Result<HtmlSection>

    /** Crée ou remplace un conseil. */
    suspend fun saveConseil(conseil: HtmlSection): Result<Unit>

    /** Supprime un conseil ; échoue s'il n'existe pas. */
    suspend fun supprimerConseil(conseilId: String): Result<Unit>
}
