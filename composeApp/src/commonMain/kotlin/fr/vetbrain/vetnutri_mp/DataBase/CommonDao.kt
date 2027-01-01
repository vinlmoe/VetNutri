package fr.vetbrain.vetnutri_mp.DataBase

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update

/**
 * Animaux et pesées. Supprimer un animal ou une consultation supprime aussi ses lignes rattachées
 * (clés étrangères en cascade, reproduites par la version web).
 *
 * Les DAO de ce fichier sont aussi écrits à la main pour la version web (`EnLigne/DaosEnLigne.kt`) :
 * une requête ajoutée ici doit y avoir son équivalent.
 */
@Dao
interface AnimalDao {
    @Insert
    suspend fun insert(animal: AnimalEntity)

    @Update
    suspend fun update(animal: AnimalEntity)

    @Delete
    suspend fun delete(animal: AnimalEntity)

    @Query("SELECT * FROM animals")
    suspend fun getAllAnimals(): List<AnimalEntity>

    @Query("SELECT COUNT(*) FROM animals")
    suspend fun getAnimalsCount(): Int

    /** Supprime tous les animaux ; renvoie leur nombre. */
    @Query("DELETE FROM animals")
    suspend fun deleteAllAnimals(): Int

    @Query("SELECT * FROM animals WHERE uuid = :id")
    suspend fun getAnimalById(id: String): AnimalEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWeight(weight: WeightEntity)

    @Insert
    suspend fun insertConsultation(consultation: ConsultationEntity)

    @Insert
    suspend fun insertRation(ration: RationEntity)

    @Insert
    suspend fun insertAlimentRation(aliment: AlimentRationEntity)

    @Insert
    suspend fun insertSupplementalVariable(supplementalVariable: SupplementalVariableEntity)

    @Query("SELECT * FROM WEIGHT")
    suspend fun getAllWeights(): List<WeightEntity>

    @Query("SELECT * FROM WEIGHT WHERE refAnimal = :animalId")
    suspend fun getWeightsForAnimal(animalId: String): List<WeightEntity>

    @Query("DELETE FROM WEIGHT WHERE refAnimal = :animalId")
    suspend fun deleteWeightsForAnimal(animalId: String)

    @Query("SELECT * FROM CONSULTATIONS WHERE idAnim = :animalId")
    suspend fun getConsultationsForAnimal(animalId: String): List<ConsultationEntity>

    @Delete
    suspend fun deleteConsultation(consultation: ConsultationEntity)

    /** Enregistre un nouvel animal avec ses consultations (sans leurs rations) et ses pesées. */
    @Transaction
    suspend fun saveAnimalWithRelations(
        animal: AnimalEntity,
        consultations: List<ConsultationEntity>,
        weights: List<WeightEntity>
    ) {
        insert(animal)
        consultations.forEach { insertConsultation(it) }
        weights.forEach { insertWeight(it) }
    }

    /** Remplace les pesées d'un animal ; hors transaction, une interruption entre les deux étapes les perdrait. */
    @Transaction
    suspend fun updateWeightsTransactional(animalId: String, weights: List<WeightEntity>) {
        deleteWeightsForAnimal(animalId)
        weights.forEach { insertWeight(it) }
    }

    /** Crée l'animal ou le met à jour, puis remplace ses pesées, ses consultations et leurs lignes rattachées. */
    @Transaction
    suspend fun importAnimalWithRelations(
        animal: AnimalEntity,
        weights: List<WeightEntity>,
        consultations: List<ConsultationEntity>,
        suppVars: List<SupplementalVariableEntity>,
        rations: List<RationEntity>,
        aliments: List<AlimentRationEntity>
    ) {
        if (getAnimalById(animal.uuid) == null) {
            insert(animal)
        } else {
            update(animal)
            deleteWeightsForAnimal(animal.uuid)
            getConsultationsForAnimal(animal.uuid).forEach { deleteConsultation(it) }
        }
        weights.forEach { insertWeight(it) }
        consultations.forEach { insertConsultation(it) }
        suppVars.forEach { insertSupplementalVariable(it) }
        rations.forEach { insertRation(it) }
        aliments.forEach { insertAlimentRation(it) }
    }
}

/** Consultations, avec leurs rations, lignes de ration, variables et mots-clés. */
@Dao
interface ConsultationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(consultation: ConsultationEntity)

    @Update
    suspend fun update(consultation: ConsultationEntity)

    @Delete
    suspend fun delete(consultation: ConsultationEntity)

    @Query("SELECT * FROM CONSULTATIONS WHERE idAnim IN (:animalIds)")
    suspend fun getConsultationsForAnimals(animalIds: List<String>): List<ConsultationEntity>

    @Query("SELECT * FROM CONSULTATIONS WHERE uuid = :id")
    suspend fun getConsultationById(id: String): ConsultationEntity?

    @Query("SELECT * FROM SUPPLEMENTAL_VARIABLES WHERE idConsult IN (:consultationIds)")
    suspend fun getSupplementalVariablesForConsultations(
        consultationIds: List<String>
    ): List<SupplementalVariableEntity>

    @Query("SELECT * FROM RATIONS WHERE idConsult IN (:consultationIds)")
    suspend fun getRationsForConsultations(consultationIds: List<String>): List<RationEntity>

    @Query("SELECT * FROM ALIMENTS WHERE refRation IN (:rationIds)")
    suspend fun getAlimentsForRations(rationIds: List<String>): List<AlimentRationEntity>

    @Query("SELECT * FROM RATION_SUPPLEMENTAL_VARIABLES WHERE idRation IN (:rationIds)")
    suspend fun getSupplementalVariablesForRations(rationIds: List<String>): List<RationSupplementalVariableEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRationSupplementalVariable(supplementalVariable: RationSupplementalVariableEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSupplementalVariable(supplementalVariable: SupplementalVariableEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRation(ration: RationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAlimentRation(aliment: AlimentRationEntity)

    @Query("DELETE FROM RATIONS WHERE idConsult = :consultationId")
    suspend fun deleteRationsForConsultation(consultationId: String)

    @Query("DELETE FROM SUPPLEMENTAL_VARIABLES WHERE idConsult = :consultationId")
    suspend fun deleteSupplementalVariablesForConsultation(consultationId: String)

    @Query("SELECT * FROM CONSULTATION_KEYWORDS ORDER BY label")
    suspend fun getAllConsultationKeywords(): List<ConsultationKeywordEntity>

    @Query("SELECT * FROM CONSULTATION_KEYWORDS WHERE label = :label LIMIT 1")
    suspend fun getConsultationKeywordByLabel(label: String): ConsultationKeywordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConsultationKeyword(keyword: ConsultationKeywordEntity)

    @Query("SELECT uuid, keywordsJson FROM CONSULTATIONS WHERE keywordsJson IS NOT NULL AND keywordsJson != ''")
    suspend fun getConsultationKeywordLinks(): List<ConsultationKeywordLink>

    @Query("SELECT uuid, idAnim, date, keywordsJson FROM CONSULTATIONS")
    suspend fun getConsultationSummaries(): List<ConsultationSummaryRow>

    @Query("UPDATE CONSULTATIONS SET keywordsJson = :keywordsJson WHERE uuid = :consultationId")
    suspend fun updateConsultationKeywords(consultationId: String, keywordsJson: String)

    @Query("DELETE FROM CONSULTATION_KEYWORDS WHERE uuid IN (:uuids)")
    suspend fun deleteConsultationKeywords(uuids: List<String>)

    @Query("UPDATE OR IGNORE CONSULTATION_KEYWORDS SET label = :label WHERE uuid = :uuid")
    suspend fun renameConsultationKeyword(uuid: String, label: String)

    /**
     * Fusionne les mots-clés en double ([remplacements] : doublon → mot-clé conservé) : crée le mot-clé
     * conservé s'il manque, réaffecte les consultations, supprime les doublons, puis corrige les libellés
     * ([libellesCorriges] : identifiant → libellé). Renvoie le nombre de consultations modifiées.
     */
    @Transaction
    suspend fun mergeConsultationKeywords(
        remplacements: Map<String, ConsultationKeywordEntity>,
        libellesCorriges: Map<String, String>
    ): Int {
        val libelles = getAllConsultationKeywords().associate { it.uuid to it.label }
        val doublons = remplacements.keys.filter { it in libelles }
        val cibles = doublons.associateWith { cibleDeFusion(remplacements.getValue(it), libelles.keys) }
        var modifiees = 0
        if (cibles.isNotEmpty()) {
            for (lien in getConsultationKeywordLinks()) {
                val ids = lien.keywordsJson.split(",").filter { it.isNotBlank() }
                val fusion = ids.map { cibles[it] ?: it }.distinct()
                if (fusion != ids) {
                    updateConsultationKeywords(lien.uuid, fusion.joinToString(","))
                    modifiees++
                }
            }
            deleteConsultationKeywords(doublons)
        }
        // Appelée à chaque lancement : un libellé déjà corrigé n'est pas réécrit
        libellesCorriges.forEach { (uuid, label) -> if (libelles[uuid] != label) renameConsultationKeyword(uuid, label) }
        return modifiees
    }

    /**
     * Remplace les rations, les aliments et les variables d'une consultation (celles des étapes partent en
     * cascade avec les rations). Hors transaction, un échec après les suppressions laisserait une
     * consultation vide.
     */
    @Transaction
    suspend fun replaceConsultationRelations(
        consultationId: String,
        rations: List<RationEntity>,
        aliments: List<AlimentRationEntity>,
        suppVars: List<SupplementalVariableEntity>,
        rationSuppVars: List<RationSupplementalVariableEntity> = emptyList()
    ) {
        deleteRationsForConsultation(consultationId)
        deleteSupplementalVariablesForConsultation(consultationId)
        rations.forEach { insertRation(it) }
        aliments.forEach { insertAlimentRation(it) }
        suppVars.forEach { insertSupplementalVariable(it) }
        rationSuppVars.forEach { insertRationSupplementalVariable(it) }
    }
}

/** Barèmes et notes des examens. */
@Dao
interface ExamGradingDao {
    @Query("SELECT * FROM EXAM_GRADING_RULES WHERE examId = :examId AND exerciseId = :exerciseId")
    suspend fun getRule(examId: String, exerciseId: String): ExamGradingRuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRule(rule: ExamGradingRuleEntity)

    @Query("SELECT * FROM EXAM_GRADES WHERE examId = :examId AND exerciseId = :exerciseId")
    suspend fun getGrades(examId: String, exerciseId: String): List<ExamGradeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGrades(grades: List<ExamGradeEntity>)

    @Query("DELETE FROM EXAM_GRADES WHERE examId = :examId AND exerciseId = :exerciseId")
    suspend fun deleteGrades(examId: String, exerciseId: String)
}

/** Recettes et leurs ingrédients. */
@Dao
interface RecipeDao {
    /** Crée la recette ou la met à jour, puis remplace ses ingrédients. */
    @Transaction
    suspend fun importRecipe(recipe: RecetteEntity, aliments: List<AlimentRecetteEntity>) {
        if (getRecipeById(recipe.uuid) == null) insertRecipe(recipe) else updateRecipe(recipe)
        deleteAlimentsForRecipe(recipe.uuid)
        aliments.forEach { insertAlimentRecette(it) }
    }

    @Insert
    suspend fun insertRecipe(recipe: RecetteEntity)

    @Update
    suspend fun updateRecipe(recipe: RecetteEntity)

    @Delete
    suspend fun deleteRecipe(recipe: RecetteEntity)

    @Insert
    suspend fun insertAlimentRecette(aliment: AlimentRecetteEntity)

    @Query("SELECT * FROM RECETTES")
    suspend fun getAllRecipes(): List<RecetteEntity>

    @Query("SELECT * FROM RECETTES WHERE uuid = :id")
    suspend fun getRecipeById(id: String): RecetteEntity?

    @Query("SELECT * FROM ALIMENTS_RECETTES")
    suspend fun getAllAlimentsRecettes(): List<AlimentRecetteEntity>

    @Query("SELECT * FROM ALIMENTS_RECETTES WHERE refRecipe = :recipeId")
    suspend fun getAlimentsForRecipe(recipeId: String): List<AlimentRecetteEntity>

    @Query("DELETE FROM ALIMENTS_RECETTES WHERE refRecipe = :recipeId")
    suspend fun deleteAlimentsForRecipe(recipeId: String)
}

/** Fiches d'aliment et leurs espèces ; supprimer une fiche supprime tout ce qui lui est rattaché (cascade). */
@Dao
interface FoodDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFood(food: FoodEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFoods(foods: List<FoodEntity>)

    @Update
    suspend fun update(food: FoodEntity)

    @Update
    suspend fun updateFoods(foods: List<FoodEntity>)

    @Query("DELETE FROM FOOD WHERE uuid = :uuid")
    suspend fun deleteFood(uuid: String)

    /** Supprime les aliments qu'aucune ration ni recette n'utilise ; renvoie leur nombre. */
    @Query(
        "DELETE FROM FOOD WHERE uuid NOT IN (SELECT refAlimUnif FROM ALIMENTS) " +
            "AND uuid NOT IN (SELECT refAlimUnif FROM ALIMENTS_RECETTES)"
    )
    suspend fun deleteUnusedFoods(): Int

    /** Nombre de rations qui utilisent l'aliment (une ligne au plus par ration). */
    @Query("SELECT COUNT(*) FROM ALIMENTS WHERE refAlimUnif = :uuid")
    suspend fun getRationsCount(uuid: String): Int

    /** Nombre de recettes qui utilisent l'aliment. */
    @Query("SELECT COUNT(*) FROM ALIMENTS_RECETTES WHERE refAlimUnif = :uuid")
    suspend fun getRecipesCount(uuid: String): Int

    @Query("SELECT * FROM FOOD")
    suspend fun getAllFoods(): List<FoodEntity>

    @Query("SELECT uuid FROM FOOD")
    suspend fun getAllFoodIds(): List<String>

    @Query("SELECT COUNT(*) FROM FOOD")
    suspend fun getFoodsCount(): Int

    @Query("SELECT * FROM FOOD WHERE uuid = :id")
    suspend fun getFoodById(id: String): FoodEntity?

    @Query("SELECT * FROM FOOD WHERE uuid IN (:uuids)")
    suspend fun getFoodsByIds(uuids: List<String>): List<FoodEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEspeces(especes: List<EspeceAlimentEntity>)

    @Query("SELECT * FROM ESPECES_ALIMENTS WHERE refAliment = :alimentUuid")
    suspend fun getEspecesForAliment(alimentUuid: String): List<EspeceAlimentEntity>

    @Query("DELETE FROM ESPECES_ALIMENTS WHERE refAliment = :alimentUuid")
    suspend fun deleteEspecesForAliment(alimentUuid: String)
}

/** Valeurs nutritionnelles des aliments, par libellé de nutriment. */
@Dao
interface NutrientValueDao {
    @Query("SELECT * FROM NUTRIENT_VALUES WHERE refAliment = :alimentUuid")
    suspend fun getNutrientValues(alimentUuid: String): List<NutrientValueEntity>

    @Query("SELECT * FROM NUTRIENT_VALUES WHERE refAliment IN (:alimentUuids)")
    suspend fun getNutrientValuesForAliments(alimentUuids: List<String>): List<NutrientValueEntity>

    @Query("SELECT * FROM NUTRIENT_VALUES WHERE refAliment IN (:alimentUuids) AND nutrientLabel = :nutrientLabel")
    suspend fun getNutrientValueForAliments(
        alimentUuids: List<String>,
        nutrientLabel: String
    ): List<NutrientValueEntity>

    @Query("SELECT DISTINCT nutrientLabel FROM NUTRIENT_VALUES")
    suspend fun getDistinctNutrientLabels(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNutrientValues(values: List<NutrientValueEntity>)

    @Query("DELETE FROM NUTRIENT_VALUES WHERE refAliment IN (:alimentUuids)")
    suspend fun deleteAllForAliments(alimentUuids: List<String>)

    /** Remplace les valeurs d'un aliment ; les anciennes restent si l'écriture échoue. */
    @Transaction
    suspend fun replaceNutrientValues(alimentUuid: String, values: List<NutrientValueEntity>) {
        deleteAllForAliments(listOf(alimentUuid))
        if (values.isNotEmpty()) insertNutrientValues(values)
    }
}

/** Énergie métabolisable des aliments par espèce, en kcal pour 100 g. */
@Dao
interface EnergyPerSpeciesDao {
    @Query("SELECT * FROM ENERGY_PER_SPECIES WHERE refAliment = :alimentUuid")
    suspend fun getForAliment(alimentUuid: String): List<EnergyPerSpeciesEntity>

    @Query("SELECT * FROM ENERGY_PER_SPECIES WHERE refAliment IN (:alimentUuids)")
    suspend fun getForAliments(alimentUuids: List<String>): List<EnergyPerSpeciesEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(values: List<EnergyPerSpeciesEntity>)

    @Query("DELETE FROM ENERGY_PER_SPECIES WHERE refAliment IN (:alimentUuids)")
    suspend fun deleteForAliments(alimentUuids: List<String>)

    /** Remplace les énergies d'un aliment ; les anciennes restent si l'écriture échoue. */
    @Transaction
    suspend fun replace(alimentUuid: String, values: List<EnergyPerSpeciesEntity>) {
        deleteForAliments(listOf(alimentUuid))
        if (values.isNotEmpty()) insert(values)
    }
}

/** Références bibliographiques. */
@Dao
interface BiblioRefDao {
    @Query("SELECT * FROM BIBLIO_REFS")
    suspend fun getAllBiblioRefs(): List<BiblioRefEntity>

    @Query("SELECT * FROM BIBLIO_REFS WHERE uuid = :uuid")
    suspend fun getBiblioRefById(uuid: String): BiblioRefEntity?

    @Query("SELECT * FROM BIBLIO_REFS WHERE uuid IN (:uuids)")
    suspend fun getBiblioRefsByIds(uuids: List<String>): List<BiblioRefEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBiblioRef(biblioRef: BiblioRefEntity)

    @Update
    suspend fun updateBiblioRef(biblioRef: BiblioRefEntity)

    @Delete
    suspend fun deleteBiblioRef(biblioRef: BiblioRefEntity)

    @Query("DELETE FROM BIBLIO_REFS")
    suspend fun deleteAllBiblioRefs(): Int
}

/** Équations de besoin, d'énergie et d'indicateurs. */
@Dao
interface EquationDao {
    @Query("SELECT * FROM EQUATIONS")
    suspend fun getAllEquations(): List<EquationEntity>

    @Query("SELECT * FROM EQUATIONS WHERE uuid = :uuid")
    suspend fun getEquationById(uuid: String): EquationEntity?

    @Query("SELECT * FROM EQUATIONS WHERE uuid IN (:uuids)")
    suspend fun getEquationsByIds(uuids: List<String>): List<EquationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEquation(equation: EquationEntity)

    @Update
    suspend fun updateEquation(equation: EquationEntity)

    @Query("DELETE FROM EQUATIONS WHERE uuid = :uuid")
    suspend fun deleteEquation(uuid: String)

    @Query("DELETE FROM EQUATIONS")
    suspend fun deleteAllEquations(): Int
}

/** Nutriments personnels : nom affiché, unité et catégorie. */
@Dao
interface CustomNutrientDao {
    @Query("SELECT * FROM CUSTOM_NUTRIENTS")
    suspend fun getAll(): List<CustomNutrientEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrReplaceAll(entities: List<CustomNutrientEntity>)
}

/** Référentiels nutritionnels et leurs lignes : équations liées, coefficients K, seuils par nutriment. */
@Dao
interface ReferenceEvDao {
    @Query("SELECT * FROM REFERENCE_EV")
    suspend fun getAllReferenceEv(): List<ReferenceEvEntity>

    @Query("SELECT * FROM REFERENCE_EV WHERE uuid = :uuid")
    suspend fun getReferenceEvById(uuid: String): ReferenceEvEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReferenceEv(referenceEv: ReferenceEvEntity)

    @Update
    suspend fun updateReferenceEv(referenceEv: ReferenceEvEntity)

    @Query("DELETE FROM REFERENCE_EV WHERE uuid = :uuid")
    suspend fun deleteReferenceEvById(uuid: String)

    @Query("DELETE FROM REFERENCE_EV")
    suspend fun deleteAllReferenceEv(): Int

    @Query("SELECT COUNT(*) FROM REFERENCE_EV")
    suspend fun getReferenceEvCount(): Int

    @Query("SELECT * FROM REFERENCE_EV_EQUATIONS WHERE referenceEvId IN (:referenceEvIds)")
    suspend fun getEquationsForReferences(referenceEvIds: List<String>): List<ReferenceEvEquationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEquationRelation(relation: ReferenceEvEquationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEquationRelations(relations: List<ReferenceEvEquationEntity>)

    @Query("DELETE FROM REFERENCE_EV_EQUATIONS WHERE referenceEvId = :referenceEvId")
    suspend fun deleteEquationsForReference(referenceEvId: String)

    @Query("SELECT * FROM REFERENCE_EV_COEFFICIENTS WHERE referenceEvId IN (:referenceEvIds)")
    suspend fun getCoefficientsForReferences(referenceEvIds: List<String>): List<ReferenceEvCoefficientEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCoefficient(coefficient: ReferenceEvCoefficientEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCoefficients(coefficients: List<ReferenceEvCoefficientEntity>)

    @Query("DELETE FROM REFERENCE_EV_COEFFICIENTS WHERE referenceEvId = :referenceEvId")
    suspend fun deleteCoefficientsForReference(referenceEvId: String)

    @Query("SELECT * FROM REFERENCE_EV_NUTRIENTS WHERE referenceEvId IN (:referenceEvIds)")
    suspend fun getNutrientsForReferences(referenceEvIds: List<String>): List<ReferenceEvNutrientEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNutrient(nutrient: ReferenceEvNutrientEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNutrients(nutrients: List<ReferenceEvNutrientEntity>)

    @Query("DELETE FROM REFERENCE_EV_NUTRIENTS WHERE referenceEvId = :referenceEvId")
    suspend fun deleteNutrientsForReference(referenceEvId: String)
}

/** Publications citées par les aliments (table de jonction). */
@Dao
interface AlimentBiblioRefDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<AlimentBiblioRefEntity>)

    @Query("DELETE FROM ALIMENT_BIBLIO_REFS WHERE alimentUuid IN (:alimentUuids)")
    suspend fun deleteForAliments(alimentUuids: List<String>)

    @Query("SELECT biblioRefUuid FROM ALIMENT_BIBLIO_REFS WHERE alimentUuid = :alimentUuid")
    suspend fun getBiblioRefUuids(alimentUuid: String): List<String>

    @Query("SELECT * FROM ALIMENT_BIBLIO_REFS WHERE alimentUuid IN (:alimentUuids)")
    suspend fun getBiblioRefsForAliments(alimentUuids: List<String>): List<AlimentBiblioRefEntity>
}

/** Sections HTML réutilisables : conseils (catégories `CONSEIL…`) et modèles de conseil. */
@Dao
interface HtmlSectionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSection(section: HtmlSectionEntity)

    @Delete
    suspend fun deleteSection(section: HtmlSectionEntity)

    @Query("SELECT * FROM HTML_SECTIONS")
    suspend fun getAllSections(): List<HtmlSectionEntity>

    @Query("SELECT * FROM HTML_SECTIONS WHERE id = :id")
    suspend fun getSectionById(id: String): HtmlSectionEntity?

    @Query("SELECT * FROM HTML_SECTIONS WHERE isTemplate = 1")
    suspend fun getTemplateSections(): List<HtmlSectionEntity>

    @Query("SELECT COUNT(*) FROM HTML_SECTIONS WHERE category LIKE '%CONSEIL%' AND isTemplate = 0 AND isActive = 1")
    suspend fun getConseilsCount(): Int
}

/** Journal des calculs de prévision du poids. */
@Dao
interface WeightForecastLogDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: WeightForecastLogEntity)

    @Query("SELECT * FROM WEIGHT_FORECAST_LOGS WHERE animalUuid = :animalUuid ORDER BY createdAt DESC LIMIT 1")
    suspend fun getLastForAnimal(animalUuid: String): WeightForecastLogEntity?

    @Query("SELECT * FROM WEIGHT_FORECAST_LOGS ORDER BY createdAt")
    suspend fun getAll(): List<WeightForecastLogEntity>
}

/** Explorations multiration enregistrées (configuration en JSON). */
@Dao
interface MultiRationExplorationDao {
    @Query("SELECT * FROM MULTI_RATION_EXPLORATIONS ORDER BY updatedAt DESC")
    suspend fun getAll(): List<MultiRationExplorationEntity>

    @Query("SELECT * FROM MULTI_RATION_EXPLORATIONS WHERE uuid = :uuid")
    suspend fun getById(uuid: String): MultiRationExplorationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(exploration: MultiRationExplorationEntity)

    @Query("DELETE FROM MULTI_RATION_EXPLORATIONS WHERE uuid = :uuid")
    suspend fun deleteById(uuid: String)
}

/** Identifiant du mot-clé [conserve] ou, s'il manque, de celui qui porte déjà son libellé ; créé à défaut. */
private suspend fun ConsultationDao.cibleDeFusion(conserve: ConsultationKeywordEntity, presents: Set<String>): String {
    if (conserve.uuid in presents) return conserve.uuid
    getConsultationKeywordByLabel(conserve.label)?.let { return it.uuid }
    insertConsultationKeyword(conserve)
    return conserve.uuid
}
