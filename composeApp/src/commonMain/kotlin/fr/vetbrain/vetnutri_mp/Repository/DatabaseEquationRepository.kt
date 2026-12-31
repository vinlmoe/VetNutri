package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.DataBase.BiblioRefDao
import fr.vetbrain.vetnutri_mp.DataBase.EquationDao
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toDomain
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toEntity
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import kotlinx.coroutines.withContext

/** Implémentation Room de [EquationRepository]. Une erreur de la base remonte à l'appelant. */
class DatabaseEquationRepository(
    private val equationDao: EquationDao,
    private val biblioRefDao: BiblioRefDao
) : EquationRepository {

    override suspend fun getAllEquations(): List<Equation> = withContext(AppDispatchers.IO) {
        val publications = biblioRefDao.getAllBiblioRefs().associateBy { it.uuid }
        equationDao.getAllEquations().map { it.toDomain(publications[it.bibRef]?.toDomain()) }
    }

    override suspend fun getEquationById(uuid: String): Equation? = withContext(AppDispatchers.IO) {
        val entite = equationDao.getEquationById(uuid) ?: return@withContext null
        entite.toDomain(entite.bibRef?.let { biblioRefDao.getBiblioRefById(it) }?.toDomain())
    }

    override suspend fun saveEquation(equation: Equation) = withContext(AppDispatchers.IO) {
        val entite = (if (equation.uuid.isEmpty()) equation.copy(uuid = genUUID()) else equation).toEntity()
        // Pas de REPLACE sur une ligne existante : il supprimerait en cascade ses liens avec les référentiels
        if (equationDao.getEquationById(entite.uuid) == null) {
            equationDao.insertEquation(entite)
        } else {
            equationDao.updateEquation(entite)
        }
    }

    override suspend fun updateEquation(equation: Equation) =
        withContext(AppDispatchers.IO) { equationDao.updateEquation(equation.toEntity()) }

    override suspend fun deleteEquation(uuid: String) =
        withContext(AppDispatchers.IO) { equationDao.deleteEquation(uuid) }

    override suspend fun clearAllEquations(): Int = withContext(AppDispatchers.IO) { equationDao.deleteAllEquations() }
}
