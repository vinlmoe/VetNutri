package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationKeyword
import fr.vetbrain.vetnutri_mp.Data.FusionMotsClesConsultation
import fr.vetbrain.vetnutri_mp.DataBase.ConsultationDao
import fr.vetbrain.vetnutri_mp.DataBase.ConsultationEntity
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toData
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toEntity
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toSupplementalVariableEntities
import fr.vetbrain.vetnutri_mp.DataBase.lireDate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import kotlinx.coroutines.withContext

/** Implémentation Room de [ConsultationRepository]. */
class DatabaseConsultationRepository(
    private val consultationDao: ConsultationDao,
    private val foodRepository: FoodRepository
) : ConsultationRepository {

    override suspend fun saveConsultation(consultation: ConsultationEv) = withContext(AppDispatchers.IO) {
        val entite = consultation.toEntity()
        // Pas de REPLACE sur une ligne existante : il supprimerait en cascade tout ce qui lui est rattaché
        if (consultationDao.getConsultationById(entite.uuid) == null) {
            consultationDao.insert(entite)
        } else {
            consultationDao.update(entite)
        }
        val lignes = consultation.rations.flatMap { ration ->
            ration.alimentMutableList.filter { it.refAlimUnif != null }
                .map { it.refRation = ration.uuid; it.toEntity() }
        }
        consultationDao.replaceConsultationRelations(
            consultation.uuid,
            rations = consultation.rations.map { it.toEntity().apply { idConsult = consultation.uuid } },
            aliments = lignes,
            suppVars = consultation.toSupplementalVariableEntities(),
            rationSuppVars = consultation.rations.flatMap { it.toSupplementalVariableEntities() }
        )
    }

    override suspend fun getConsultationsForAnimal(animalId: String): List<ConsultationEv> =
        getConsultationsForAnimals(listOf(animalId))[animalId].orEmpty()

    override suspend fun getConsultationsForAnimals(
        animalIds: Collection<String>
    ): Map<String, List<ConsultationEv>> = withContext(AppDispatchers.IO) {
        completer(parLots(animalIds, consultationDao::getConsultationsForAnimals)).groupBy { it.idAnim }
    }

    override suspend fun getConsultationById(id: String): ConsultationEv? = withContext(AppDispatchers.IO) {
        completer(listOfNotNull(consultationDao.getConsultationById(id))).firstOrNull()
    }

    /** Consultations complètes ; rations, lignes, variables et aliments sont lus en une fois pour toutes. */
    private suspend fun completer(consultations: List<ConsultationEntity>): List<ConsultationEv> {
        val ids = consultations.map { it.uuid }
        val variables = parLots(ids, consultationDao::getSupplementalVariablesForConsultations).groupBy { it.idConsult }
        val entitesRations = parLots(ids, consultationDao::getRationsForConsultations)
        val idsRations = entitesRations.map { it.uuid }
        val lignes = parLots(idsRations, consultationDao::getAlimentsForRations)
        val variablesEtapes =
            parLots(idsRations, consultationDao::getSupplementalVariablesForRations).groupBy { it.idRation }
        val aliments = foodRepository.getFoodsByUuids(lignes.map { it.refAlimUnif }.distinct())

        val lignesParRation = lignes.groupBy { it.refRation }
        val rationsParConsultation = entitesRations.groupBy { it.idConsult }
        return consultations.map { entite ->
            entite.toData(suppVars = variables[entite.uuid].orEmpty()).apply {
                rationsParConsultation[uuid].orEmpty().mapTo(rations) { ration ->
                    val lignesRation = lignesParRation[ration.uuid].orEmpty()
                    ration.toData(lignesRation, variablesEtapes[ration.uuid].orEmpty()).apply {
                        alimentMutableList.forEach { it.aliment = aliments[it.refAlimUnif] }
                    }
                }
            }
        }
    }

    override suspend fun deleteConsultation(consultation: ConsultationEv) =
        withContext(AppDispatchers.IO) { consultationDao.delete(consultation.toEntity()) }

    override suspend fun getAllKeywords(): List<ConsultationKeyword> =
        withContext(AppDispatchers.IO) { consultationDao.getAllConsultationKeywords().map { it.toData() } }

    override suspend fun getConsultationSummaries(): Map<String, ResumeConsultations> =
        withContext(AppDispatchers.IO) {
            consultationDao.getConsultationSummaries().groupBy { it.idAnim }.mapValues { (_, lignes) ->
                ResumeConsultations(
                    keywordIds = lignes.flatMap { it.keywordsJson.orEmpty().split(",") }
                        .filterTo(mutableSetOf()) { it.isNotBlank() },
                    derniereDate = lignes.mapNotNull { it.date.lireDate() }.maxOrNull()
                )
            }
        }

    override suspend fun saveKeyword(keyword: ConsultationKeyword) =
        withContext(AppDispatchers.IO) { consultationDao.insertConsultationKeyword(keyword.toEntity()) }

    override suspend fun mergeDuplicateKeywords(): Int = withContext(AppDispatchers.IO) {
        consultationDao.mergeConsultationKeywords(
            remplacements = FusionMotsClesConsultation.remplacements.mapValues { it.value.toEntity() },
            libellesCorriges = FusionMotsClesConsultation.libellesCorriges
        )
    }
}
