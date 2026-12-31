package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.CoefP
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.SeuilNonReconnu
import fr.vetbrain.vetnutri_mp.DataBase.BiblioRefDao
import fr.vetbrain.vetnutri_mp.DataBase.EquationDao
import fr.vetbrain.vetnutri_mp.DataBase.EquationEntity
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toDomain
import fr.vetbrain.vetnutri_mp.DataBase.ReferenceEvCoefficientEntity
import fr.vetbrain.vetnutri_mp.DataBase.ReferenceEvDao
import fr.vetbrain.vetnutri_mp.DataBase.ReferenceEvEntity
import fr.vetbrain.vetnutri_mp.DataBase.ReferenceEvEquationEntity
import fr.vetbrain.vetnutri_mp.DataBase.ReferenceEvNutrientEntity
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrientRegistry
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.StadePhysio
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import kotlinx.coroutines.withContext

private const val TAG = "DatabaseReferenceEvRepository"
private const val ILLISIBLES = "Référentiels illisibles"

/** Type du lien vers l'équation d'énergie complémentaire d'une maladie. */
private const val LIEN_ENERCOMP = "ENERCOMP"

/** Nutriment d'un seuil, par étiquette exacte ; une énergie n'est pas un seuil. */
private fun nutrimentDuSeuil(code: String): Nutrient? =
    NutrientResolver.findNutrientByLabel(code)
        ?: NutrientAnalysis.entries.find { it.label == code }
        ?: CustomNutrientRegistry.getByLabel(code)

/** Listes de coefficients du référentiel par nom de groupe, « k1 » à « k5 ». */
internal fun ReferenceEv.coefficientsParGroupe(): Map<String, MutableList<CoefP>> =
    linkedMapOf("k1" to modk1, "k2" to modk2, "k3" to modk3, "k4" to modk4, "k5" to modk5)

/** Implémentation Room de [ReferenceEvRepositoryInterface]. */
class DatabaseReferenceEvRepository(
    private val referenceEvDao: ReferenceEvDao,
    private val equationDao: EquationDao,
    private val biblioRefDao: BiblioRefDao
) : ReferenceEvRepositoryInterface {

    override suspend fun getAllReferenceEv(): List<ReferenceEv> = lire { referenceEvDao.getAllReferenceEv() }

    override suspend fun getReferencesCount(): Int = withContext(AppDispatchers.IO) {
        lireOuNull(TAG, ILLISIBLES) { referenceEvDao.getReferenceEvCount() } ?: 0
    }

    override suspend fun getReferenceEvById(id: String): ReferenceEv? =
        lire { listOfNotNull(referenceEvDao.getReferenceEvById(id)) }.firstOrNull()

    override suspend fun saveReferenceEv(referenceEv: ReferenceEv): String = withContext(AppDispatchers.IO) {
        referenceEvDao.insertReferenceEv(referenceEv.versEntite())
        ecrireDetail(referenceEv)
        referenceEv.uuid
    }

    override suspend fun updateReferenceEv(referenceEv: ReferenceEv) = withContext(AppDispatchers.IO) {
        referenceEvDao.updateReferenceEv(referenceEv.versEntite())
        referenceEvDao.deleteEquationsForReference(referenceEv.uuid)
        referenceEvDao.deleteCoefficientsForReference(referenceEv.uuid)
        referenceEvDao.deleteNutrientsForReference(referenceEv.uuid)
        ecrireDetail(referenceEv)
    }

    override suspend fun deleteReferenceEv(id: String) =
        withContext(AppDispatchers.IO) { referenceEvDao.deleteReferenceEvById(id) }

    override suspend fun create(reference: ReferenceEv): Boolean = reussit { saveReferenceEv(reference) }

    override suspend fun update(reference: ReferenceEv): Boolean = reussit { updateReferenceEv(reference) }

    override suspend fun delete(id: String): Boolean = reussit { deleteReferenceEv(id) }

    /** Vrai si [ecriture] aboutit ; un refus de la base est journalisé. */
    private suspend fun reussit(ecriture: suspend () -> Unit): Boolean =
        lireOuNull(TAG, "Référentiel non enregistré") { ecriture() } != null

    override suspend fun clearAllReferences(): Int =
        withContext(AppDispatchers.IO) { referenceEvDao.deleteAllReferenceEv() }

    // --- Écriture ------------------------------------------------------------------------------

    private fun ReferenceEv.versEntite() = ReferenceEvEntity(
        uuid = uuid,
        nom = nom,
        description = description,
        maladie = maladie,
        nomMaladie = nomMaladie,
        nomEnergie = nomEnergie,
        consistent = consistent,
        espece = codeEspece(),
        stadePhysio = stadePhysio.name,
        nomk1 = nomk1,
        nomk2 = nomk2,
        nomk3 = nomk3,
        nomk4 = nomk4,
        nomk5 = nomk5
    )

    private suspend fun ecrireDetail(reference: ReferenceEv) {
        referenceEvDao.insertEquationRelations(reference.liensEquations())
        referenceEvDao.insertCoefficients(reference.coefficients())
        referenceEvDao.insertNutrients(reference.seuils())
    }

    /** Une équation nutritionnelle a son propre identifiant pour type : la clé d'un lien est (référentiel, type). */
    private fun ReferenceEv.liensEquations(): List<ReferenceEvEquationEntity> {
        val enercomp = if (maladie) equationsNut.firstOrNull { it.kind == EquationKind.ENERCOMP } else null
        val principales = listOf(
            "BW" to equationBW,
            "BEE" to equationBEE,
            "DEcom" to equationDEcom,
            "DEraw" to equationDEraw,
            "ME" to equationME,
            LIEN_ENERCOMP to enercomp
        )
        return (principales + equationsNut.map { it.uuid to it }).mapNotNull { (type, equation) ->
            equation?.let { ReferenceEvEquationEntity(uuid, it.uuid, type) }
        }
    }

    private fun ReferenceEv.coefficients(): List<ReferenceEvCoefficientEntity> =
        coefficientsParGroupe().entries.flatMapIndexed { rang, (groupe, coefficients) ->
            coefficients.mapIndexed { index, c ->
                ReferenceEvCoefficientEntity(
                    uuid = "${uuid}_${groupe}_$index",
                    referenceEvId = uuid,
                    groupType = groupe,
                    description = c.description ?: "Normal",
                    coef = c.coef ?: 1.0,
                    groupUUID = c.groupUUID ?: rang
                )
            }
        }

    /** Seuils à enregistrer ; sans publication connue, sans elle : un lien mort ferait perdre tous les seuils. */
    private suspend fun ReferenceEv.seuils(): List<ReferenceEvNutrientEntity> {
        fun seuil(code: String, niveau: String, quantite: Double, unite: Int, uniteReq: Int, publication: String?) =
            ReferenceEvNutrientEntity(
                "${uuid}_${code}_$niveau", uuid, code, niveau, quantite, unite, uniteReq, publication
            )

        val connus = listOf(getRefMapMin(), getRefMapMax(), getRefMapOMin(), getRefMapOMax())
            .flatMap { it.values }
            .map {
                val unite = it.unite.getID()
                seuil(it.nutrient.label, it.niveauRelatif.name, it.quantite, unite, it.uniteReq.getID(), it.biblio.uuid)
            }
        // Écrits tels quels : une version plus récente les relira
        val nonReconnus = seuilsNonReconnus.map {
            seuil(it.nutrientCode, it.niveau, it.quantite, it.uniteId, it.uniteReqId, it.biblioRefId)
        }
        val seuils = connus + nonReconnus
        val publications = parLots(seuils.mapNotNull { it.biblioRefId }, biblioRefDao::getBiblioRefsByIds)
            .mapTo(HashSet()) { it.uuid }
        return seuils.map { s -> s.copy(biblioRefId = s.biblioRefId?.takeIf { it in publications }) }
    }

    // --- Lecture -------------------------------------------------------------------------------

    private suspend fun lire(entites: suspend () -> List<ReferenceEvEntity>): List<ReferenceEv> =
        withContext(AppDispatchers.IO) {
            lireOuNull(TAG, ILLISIBLES) { completer(entites()) }.orEmpty()
        }

    /** Référentiels complets ; chaque table n'est lue qu'une fois pour tous. */
    private suspend fun completer(entites: List<ReferenceEvEntity>): List<ReferenceEv> {
        val ids = entites.map { it.uuid }
        val liens = parLots(ids, referenceEvDao::getEquationsForReferences)
        val coefficients = parLots(ids, referenceEvDao::getCoefficientsForReferences).groupBy { it.referenceEvId }
        val seuils = parLots(ids, referenceEvDao::getNutrientsForReferences)
        val equations = parLots(liens.map { it.equationId }, equationDao::getEquationsByIds).associateBy { it.uuid }
        val citees = equations.values.mapNotNull { it.bibRef } + seuils.mapNotNull { it.biblioRefId }
        val publications = parLots(citees, biblioRefDao::getBiblioRefsByIds).associate { it.uuid to it.toDomain() }
        val liensParReference = liens.groupBy { it.referenceEvId }
        val seuilsParReference = seuils.groupBy { it.referenceEvId }
        return entites.map { entite ->
            entite.versReference().apply {
                liensParReference[uuid]?.forEach { lien ->
                    equations[lien.equationId]?.let { lier(lien.equationType, it, publications) }
                }
                lireCoefficients(coefficients[uuid].orEmpty())
                seuilsParReference[uuid]?.forEach { ajouterSeuil(it, publications) }
            }
        }
    }

    private fun ReferenceEvEntity.versReference(): ReferenceEv {
        val especeLue = if (espece.isBlank()) Espece.CH else Espece.depuisCode(espece)
        return ReferenceEv(
            uuid = uuid,
            nom = nom,
            description = description,
            maladie = maladie,
            nomMaladie = nomMaladie,
            nomEnergie = nomEnergie,
            consistent = consistent,
            espece = especeLue,
            stadePhysio = StadePhysio.entries.find { it.name == stadePhysio } ?: StadePhysio.getFromString(stadePhysio)
        ).also {
            it.especeCode = espece.takeIf { especeLue == Espece.INCONNUE }
            it.nomk1 = nomk1
            it.nomk2 = nomk2
            it.nomk3 = nomk3
            it.nomk4 = nomk4
            it.nomk5 = nomk5
        }
    }

    /** Une équation par lien : elle est modifiable, deux référentiels ne doivent pas partager la même. */
    private fun ReferenceEv.lier(type: String, entite: EquationEntity, publications: Map<String, BiblioRef>) {
        val equation = entite.toDomain(publications[entite.bibRef])
        when (type) {
            "BW" -> equationBW = equation
            "BEE" -> equationBEE = equation
            "DEcom" -> equationDEcom = equation
            "DEraw" -> equationDEraw = equation
            "ME" -> equationME = equation
            else -> if (equationsNut.none { it.uuid == equation.uuid }) equationsNut.add(equation)
        }
    }

    /** Un groupe absent de la base garde son coefficient « Normal » par défaut. */
    private fun ReferenceEv.lireCoefficients(entites: List<ReferenceEvCoefficientEntity>) {
        val listes = coefficientsParGroupe()
        entites.groupBy { it.groupType }.forEach { (groupe, coefficients) ->
            listes[groupe]?.apply {
                clear()
                coefficients.mapTo(this) { CoefP(it.uuid, it.description, it.coef, it.groupUUID) }
            }
        }
    }

    /** Un seuil dont le nutriment, le niveau ou l'unité est inconnu est gardé à part, hors des calculs. */
    private fun ReferenceEv.ajouterSeuil(s: ReferenceEvNutrientEntity, publications: Map<String, BiblioRef>) {
        val nutriment = nutrimentDuSeuil(s.nutrientCode)
        val niveau = Reflevel.entries.find { it.name == s.reflevel }
        val unite = UnitReqEnum.getByIdOrNull(s.uniteReqId)
        if (nutriment == null || niveau == null || unite == null) {
            seuilsNonReconnus.add(
                SeuilNonReconnu(s.nutrientCode, s.reflevel, s.quantite, s.uniteId, s.uniteReqId, s.biblioRefId)
            )
        } else {
            definirNutriment(s.quantite, nutriment, niveau, unite, publications[s.biblioRefId] ?: BiblioRef())
        }
    }
}
