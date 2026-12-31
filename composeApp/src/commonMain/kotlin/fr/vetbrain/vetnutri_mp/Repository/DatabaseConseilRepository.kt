package fr.vetbrain.vetnutri_mp.Repository

import kotlin.time.Clock
import fr.vetbrain.vetnutri_mp.DataBase.HtmlSectionDao
import fr.vetbrain.vetnutri_mp.DataBase.HtmlSectionEntity
import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import fr.vetbrain.vetnutri_mp.Export.SectionCategory
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.Utils.isDebugBuild
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlin.time.Instant
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Début du nom des catégories de section réservées aux conseils. */
private const val PREFIXE_CONSEIL = "CONSEIL"

/** Implémentation Room de [ConseilRepository] (conseils stockés comme sections HTML). */
class DatabaseConseilRepository(private val dao: HtmlSectionDao) : ConseilRepository {

    private val json = Json { prettyPrint = isDebugBuild() }

    override suspend fun getConseils(): Result<List<HtmlSection>> = resultat { conseils(dao.getAllSections()) }

    override suspend fun getConseilsCount(): Result<Int> = resultat { dao.getConseilsCount() }

    override suspend fun getTemplatesConseils(): Result<List<HtmlSection>> =
        resultat { conseils(dao.getTemplateSections()) }

    override suspend fun creerConseilDepuisTemplate(templateId: String, titre: String): Result<HtmlSection> = resultat {
        val maintenant = Clock.System.now()
        val conseil = section(templateId).toDomain().copy(
            id = "conseil_${genUUID()}",
            title = titre,
            isTemplate = false,
            createdAt = maintenant,
            updatedAt = maintenant,
            usageCount = 0,
            lastUsed = null
        )
        dao.insertSection(conseil.toEntity())
        conseil
    }

    override suspend fun saveConseil(conseil: HtmlSection): Result<Unit> =
        resultat { dao.insertSection(conseil.toEntity()) }

    override suspend fun supprimerConseil(conseilId: String): Result<Unit> =
        resultat { dao.deleteSection(section(conseilId)) }

    /** Résultat d'une opération sur la base ; son échec est rendu à l'appelant, une annulation est propagée. */
    private suspend fun <T> resultat(operation: suspend () -> T): Result<T> = withContext(AppDispatchers.IO) {
        try {
            Result.success(operation())
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            Result.failure(e)
        }
    }

    private suspend fun section(id: String): HtmlSectionEntity =
        dao.getSectionById(id) ?: throw NoSuchElementException(translate("conseils.introuvable"))

    private fun conseils(sections: List<HtmlSectionEntity>): List<HtmlSection> =
        sections.filter { it.category.startsWith(PREFIXE_CONSEIL) }.map { it.toDomain() }

    private fun HtmlSection.toEntity() = HtmlSectionEntity(
        id = id,
        title = title,
        contentJson = json.encodeToString(content),
        category = category.name,
        tagsJson = json.encodeToString(tags),
        createdAt = createdAt.toEpochMilliseconds(),
        updatedAt = updatedAt.toEpochMilliseconds(),
        isTemplate = isTemplate,
        priority = priority,
        isActive = isActive,
        targetSpeciesJson = json.encodeToString(targetSpecies),
        targetAgeGroupsJson = json.encodeToString(targetAgeGroups),
        usageCount = usageCount,
        lastUsed = lastUsed?.toEpochMilliseconds()
    )

    private fun HtmlSectionEntity.toDomain() = HtmlSection(
        id = id,
        title = title,
        content = json.decodeFromString(contentJson),
        category = SectionCategory.valueOf(category),
        tags = json.decodeFromString(tagsJson),
        createdAt = Instant.fromEpochMilliseconds(createdAt),
        updatedAt = Instant.fromEpochMilliseconds(updatedAt),
        isTemplate = isTemplate,
        priority = priority,
        isActive = isActive,
        targetSpecies = json.decodeFromString(targetSpeciesJson),
        targetAgeGroups = json.decodeFromString(targetAgeGroupsJson),
        usageCount = usageCount,
        lastUsed = lastUsed?.let(Instant::fromEpochMilliseconds)
    )
}
