package fr.vetbrain.vetnutri_mp.EnLigne

import fr.vetbrain.vetnutri_mp.DaosApplication
import fr.vetbrain.vetnutri_mp.DataBase.AlimentBiblioRefDao
import fr.vetbrain.vetnutri_mp.DataBase.AlimentBiblioRefEntity
import fr.vetbrain.vetnutri_mp.DataBase.AlimentRationEntity
import fr.vetbrain.vetnutri_mp.DataBase.AlimentRecetteEntity
import fr.vetbrain.vetnutri_mp.DataBase.AnimalDao
import fr.vetbrain.vetnutri_mp.DataBase.AnimalEntity
import fr.vetbrain.vetnutri_mp.DataBase.BiblioRefDao
import fr.vetbrain.vetnutri_mp.DataBase.BiblioRefEntity
import fr.vetbrain.vetnutri_mp.DataBase.ConsultationDao
import fr.vetbrain.vetnutri_mp.DataBase.ConsultationEntity
import fr.vetbrain.vetnutri_mp.DataBase.ConsultationKeywordEntity
import fr.vetbrain.vetnutri_mp.DataBase.ConsultationKeywordLink
import fr.vetbrain.vetnutri_mp.DataBase.ConsultationSummaryRow
import fr.vetbrain.vetnutri_mp.DataBase.CustomNutrientDao
import fr.vetbrain.vetnutri_mp.DataBase.CustomNutrientEntity
import fr.vetbrain.vetnutri_mp.DataBase.EnergyPerSpeciesDao
import fr.vetbrain.vetnutri_mp.DataBase.EnergyPerSpeciesEntity
import fr.vetbrain.vetnutri_mp.DataBase.EquationDao
import fr.vetbrain.vetnutri_mp.DataBase.EquationEntity
import fr.vetbrain.vetnutri_mp.DataBase.EspeceAlimentEntity
import fr.vetbrain.vetnutri_mp.DataBase.ExamGradeEntity
import fr.vetbrain.vetnutri_mp.DataBase.ExamGradingDao
import fr.vetbrain.vetnutri_mp.DataBase.ExamGradingRuleEntity
import fr.vetbrain.vetnutri_mp.DataBase.FoodDao
import fr.vetbrain.vetnutri_mp.DataBase.FoodEntity
import fr.vetbrain.vetnutri_mp.DataBase.HtmlSectionDao
import fr.vetbrain.vetnutri_mp.DataBase.HtmlSectionEntity
import fr.vetbrain.vetnutri_mp.DataBase.MultiRationExplorationDao
import fr.vetbrain.vetnutri_mp.DataBase.MultiRationExplorationEntity
import fr.vetbrain.vetnutri_mp.DataBase.NutrientValueDao
import fr.vetbrain.vetnutri_mp.DataBase.NutrientValueEntity
import fr.vetbrain.vetnutri_mp.DataBase.RationEntity
import fr.vetbrain.vetnutri_mp.DataBase.RationSupplementalVariableEntity
import fr.vetbrain.vetnutri_mp.DataBase.RecetteEntity
import fr.vetbrain.vetnutri_mp.DataBase.RecipeDao
import fr.vetbrain.vetnutri_mp.DataBase.ReferenceEvCoefficientEntity
import fr.vetbrain.vetnutri_mp.DataBase.ReferenceEvDao
import fr.vetbrain.vetnutri_mp.DataBase.ReferenceEvEntity
import fr.vetbrain.vetnutri_mp.DataBase.ReferenceEvEquationEntity
import fr.vetbrain.vetnutri_mp.DataBase.ReferenceEvNutrientEntity
import fr.vetbrain.vetnutri_mp.DataBase.SupplementalVariableEntity
import fr.vetbrain.vetnutri_mp.DataBase.WeightEntity
import fr.vetbrain.vetnutri_mp.DataBase.WeightForecastLogDao
import fr.vetbrain.vetnutri_mp.DataBase.WeightForecastLogEntity
import fr.vetbrain.vetnutri_mp.EnLigne.CodecsEnLigne as T

/**
 * DAO de l'application servis par [BaseEnLigne] (version web) : mêmes requêtes que les DAO Room,
 * exécutées sur les lignes de la base partagée et de l'espace. Les méthodes `@Transaction` gardent
 * leur corps par défaut (interfaces de `DataBase/CommonDao.kt`) ; les dépôts communs
 * (`Repository/Database*Repository`) s'en servent sans savoir où sont les données.
 *
 * Index uniques reproduits : une même fiche une seule fois par ration ou recette
 * (`ALIMENTS`, `ALIMENTS_RECETTES` : la nouvelle ligne remplace l'ancienne, comme `REPLACE`).
 */
class DaosEnLigne(private val base: BaseEnLigne) : DaosApplication {

    private val animal = object : AnimalDao {
        override suspend fun insert(animal: AnimalEntity) = base.ecrireLigne(T.ANIMALS, animal, remplacer = false)
        override suspend fun update(animal: AnimalEntity) = base.mettreAJour(T.ANIMALS, animal)
        override suspend fun delete(animal: AnimalEntity) = base.supprimer(T.ANIMALS, animal)
        override suspend fun getAllAnimals() = base.toutes(T.ANIMALS)
        override suspend fun getAnimalsCount() = base.toutes(T.ANIMALS).size
        override suspend fun deleteAllAnimals() = base.supprimerSi(T.ANIMALS) { true }
        override suspend fun getAnimalById(id: String) = base.parId(T.ANIMALS, id)
        override suspend fun insertWeight(weight: WeightEntity) = base.ecrireLigne(T.WEIGHT, weight)
        override suspend fun insertConsultation(consultation: ConsultationEntity) =
                base.ecrireLigne(T.CONSULTATIONS, consultation, remplacer = false)
        override suspend fun insertRation(ration: RationEntity) = base.ecrireLigne(T.RATIONS, ration, remplacer = false)
        override suspend fun insertAlimentRation(aliment: AlimentRationEntity) =
                ligneDeRation(aliment, remplacer = false)
        override suspend fun insertSupplementalVariable(supplementalVariable: SupplementalVariableEntity) =
                base.ecrireLigne(T.SUPPLEMENTAL_VARIABLES, supplementalVariable, remplacer = false)
        override suspend fun getWeightsForAnimal(animalId: String) = base.enfants(T.WEIGHT, animalId)
        override suspend fun getAllWeights() = base.toutes(T.WEIGHT)
        override suspend fun deleteWeightsForAnimal(animalId: String) = base.supprimerEnfants(T.WEIGHT, animalId)
        override suspend fun getConsultationsForAnimal(animalId: String) = base.enfants(T.CONSULTATIONS, animalId)
        override suspend fun deleteConsultation(consultation: ConsultationEntity) =
                base.supprimer(T.CONSULTATIONS, consultation)
    }

    /** Écrit plusieurs lignes en un seul envoi. */
    private suspend fun <E : Any> ecrireLignes(codec: CodecLigne<E>, lignes: List<E>) =
            base.ecrire { lignes.forEach { base.ecrireLigne(codec, it) } }

    private suspend fun supprimerId(codec: CodecLigne<*>, id: String) =
            base.supprimerCle(codec.table, codec.cleDe(id))

    private suspend fun <E : Any> enfantsDe(codec: CodecLigne<E>, parents: List<String>): List<E> =
            parents.distinct().flatMap { base.enfants(codec, it) }

    /** Supprime en un seul envoi les lignes rattachées à [parents]. */
    private suspend fun supprimerEnfantsDe(codec: CodecLigne<*>, parents: List<String>) =
            base.ecrire { parents.forEach { base.supprimerEnfants(codec, it) } }

    /** Ligne de ration : une fiche n'apparaît qu'une fois par ration (index unique Room). */
    private suspend fun ligneDeRation(aliment: AlimentRationEntity, remplacer: Boolean) = base.ecrire {
        base.enfants(T.ALIMENTS, aliment.refRation)
                .filter { it.refAlimUnif == aliment.refAlimUnif && it.uuid != aliment.uuid }
                .forEach {
                    if (remplacer) base.supprimer(T.ALIMENTS, it) else error("UNIQUE constraint failed: ALIMENTS")
                }
        base.ecrireLigne(T.ALIMENTS, aliment, remplacer)
    }

    private val consultation = object : ConsultationDao {
        override suspend fun insert(consultation: ConsultationEntity) = base.ecrireLigne(T.CONSULTATIONS, consultation)
        override suspend fun update(consultation: ConsultationEntity) = base.mettreAJour(T.CONSULTATIONS, consultation)
        override suspend fun delete(consultation: ConsultationEntity) = base.supprimer(T.CONSULTATIONS, consultation)
        override suspend fun getConsultationsForAnimals(animalIds: List<String>) = enfantsDe(T.CONSULTATIONS, animalIds)
        override suspend fun getConsultationById(id: String) = base.parId(T.CONSULTATIONS, id)
        override suspend fun getSupplementalVariablesForConsultations(consultationIds: List<String>) =
                enfantsDe(T.SUPPLEMENTAL_VARIABLES, consultationIds)
        override suspend fun getRationsForConsultations(consultationIds: List<String>) =
                enfantsDe(T.RATIONS, consultationIds)
        override suspend fun getAlimentsForRations(rationIds: List<String>) = enfantsDe(T.ALIMENTS, rationIds)
        override suspend fun getSupplementalVariablesForRations(rationIds: List<String>) =
                enfantsDe(T.RATION_SUPPLEMENTAL_VARIABLES, rationIds)
        override suspend fun insertRationSupplementalVariable(supplementalVariable: RationSupplementalVariableEntity) =
                base.ecrireLigne(T.RATION_SUPPLEMENTAL_VARIABLES, supplementalVariable)
        override suspend fun insertSupplementalVariable(supplementalVariable: SupplementalVariableEntity) =
                base.ecrireLigne(T.SUPPLEMENTAL_VARIABLES, supplementalVariable)
        override suspend fun insertRation(ration: RationEntity) = base.ecrireLigne(T.RATIONS, ration)
        override suspend fun insertAlimentRation(aliment: AlimentRationEntity) =
                ligneDeRation(aliment, remplacer = true)
        override suspend fun deleteRationsForConsultation(consultationId: String) =
                base.supprimerEnfants(T.RATIONS, consultationId)
        override suspend fun deleteSupplementalVariablesForConsultation(consultationId: String) =
                base.supprimerEnfants(T.SUPPLEMENTAL_VARIABLES, consultationId)
        override suspend fun getAllConsultationKeywords() = base.toutes(T.CONSULTATION_KEYWORDS).sortedBy { it.label }
        override suspend fun getConsultationKeywordByLabel(label: String) =
                base.toutes(T.CONSULTATION_KEYWORDS).firstOrNull { it.label == label }
        override suspend fun insertConsultationKeyword(keyword: ConsultationKeywordEntity) = base.ecrire {
            // Index unique sur le libellé : REPLACE retire l'homonyme.
            base.toutes(T.CONSULTATION_KEYWORDS).filter { it.label == keyword.label && it.uuid != keyword.uuid }
                    .forEach { base.supprimer(T.CONSULTATION_KEYWORDS, it) }
            base.ecrireLigne(T.CONSULTATION_KEYWORDS, keyword)
        }
        override suspend fun getConsultationKeywordLinks() = base.deLEspace(T.CONSULTATIONS).mapNotNull { c ->
            c.keywordsJson?.takeIf { it.isNotEmpty() }?.let { ConsultationKeywordLink(c.uuid, it) }
        }
        override suspend fun getConsultationSummaries() = base.deLEspace(T.CONSULTATIONS)
                .map { c -> ConsultationSummaryRow(c.uuid, c.idAnim, c.date, c.keywordsJson) }
        override suspend fun updateConsultationKeywords(consultationId: String, keywordsJson: String) {
            val c = base.parId(T.CONSULTATIONS, consultationId) ?: return
            base.ecrireLigne(T.CONSULTATIONS, c.copy(keywordsJson = keywordsJson))
        }
        override suspend fun deleteConsultationKeywords(uuids: List<String>) {
            base.supprimerSi(T.CONSULTATION_KEYWORDS) { it.uuid in uuids }
        }
        override suspend fun renameConsultationKeyword(uuid: String, label: String) {
            val mots = base.toutes(T.CONSULTATION_KEYWORDS)
            if (mots.any { it.label == label && it.uuid != uuid }) return // UPDATE OR IGNORE
            val m = mots.firstOrNull { it.uuid == uuid } ?: return
            base.ecrireLigne(T.CONSULTATION_KEYWORDS, m.copy(label = label))
        }
    }

    private val examen = object : ExamGradingDao {
        override suspend fun getRule(examId: String, exerciseId: String) =
                base.parId(T.EXAM_GRADING_RULES, examId, exerciseId)
        override suspend fun upsertRule(rule: ExamGradingRuleEntity) = base.ecrireLigne(T.EXAM_GRADING_RULES, rule)
        override suspend fun getGrades(examId: String, exerciseId: String) =
                base.toutes(T.EXAM_GRADES).filter { it.examId == examId && it.exerciseId == exerciseId }
        override suspend fun upsertGrades(grades: List<ExamGradeEntity>) = ecrireLignes(T.EXAM_GRADES, grades)
        override suspend fun deleteGrades(examId: String, exerciseId: String) {
            base.supprimerSi(T.EXAM_GRADES) { it.examId == examId && it.exerciseId == exerciseId }
        }
    }

    private val recette = object : RecipeDao {
        override suspend fun insertRecipe(recipe: RecetteEntity) =
                base.ecrireLigne(T.RECETTES, recipe, remplacer = false)
        override suspend fun updateRecipe(recipe: RecetteEntity) = base.mettreAJour(T.RECETTES, recipe)
        override suspend fun deleteRecipe(recipe: RecetteEntity) = base.supprimer(T.RECETTES, recipe)
        override suspend fun insertAlimentRecette(aliment: AlimentRecetteEntity) = base.ecrire {
            base.enfants(T.ALIMENTS_RECETTES, aliment.refRecipe)
                    .filter { it.refAlimUnif == aliment.refAlimUnif && it.uuid != aliment.uuid }
                    .forEach { error("UNIQUE constraint failed: ALIMENTS_RECETTES ${it.uuid}") }
            base.ecrireLigne(T.ALIMENTS_RECETTES, aliment, remplacer = false)
        }
        override suspend fun getAllRecipes() = base.toutes(T.RECETTES)
        override suspend fun getAllAlimentsRecettes() = base.toutes(T.ALIMENTS_RECETTES)
        override suspend fun getRecipeById(id: String) = base.parId(T.RECETTES, id)
        override suspend fun getAlimentsForRecipe(recipeId: String) = base.enfants(T.ALIMENTS_RECETTES, recipeId)
        override suspend fun deleteAlimentsForRecipe(recipeId: String) =
                base.supprimerEnfants(T.ALIMENTS_RECETTES, recipeId)
    }

    private val aliment = object : FoodDao {
        override suspend fun update(food: FoodEntity) = base.mettreAJour(T.FOOD, food)
        override suspend fun getFoodById(id: String) = base.parId(T.FOOD, id)
        override suspend fun insertFood(food: FoodEntity) = base.ecrireLigne(T.FOOD, food)
        override suspend fun deleteFood(uuid: String) = supprimerId(T.FOOD, uuid)
        override suspend fun getAllFoods() = base.toutes(T.FOOD)
        override suspend fun getFoodsCount() = base.toutes(T.FOOD).size
        override suspend fun deleteUnusedFoods(): Int {
            val utilises = (base.toutes(T.ALIMENTS).map { it.refAlimUnif } +
                    base.toutes(T.ALIMENTS_RECETTES).map { it.refAlimUnif }).toSet()
            return base.supprimerSi(T.FOOD) { it.uuid !in utilises }
        }
        override suspend fun getRationsCount(uuid: String) = base.toutes(T.ALIMENTS).count { it.refAlimUnif == uuid }
        override suspend fun getRecipesCount(uuid: String) =
                base.toutes(T.ALIMENTS_RECETTES).count { it.refAlimUnif == uuid }
        override suspend fun getAllFoodIds() = base.toutes(T.FOOD).map { it.uuid }
        override suspend fun insertFoods(foods: List<FoodEntity>) = ecrireLignes(T.FOOD, foods)
        override suspend fun updateFoods(foods: List<FoodEntity>) =
                base.ecrire { foods.forEach { base.mettreAJour(T.FOOD, it) } }
        override suspend fun getFoodsByIds(uuids: List<String>) = uuids.distinct().mapNotNull { base.parId(T.FOOD, it) }
        override suspend fun insertEspeces(especes: List<EspeceAlimentEntity>) =
                ecrireLignes(T.ESPECES_ALIMENTS, especes)
        override suspend fun getEspecesForAliment(alimentUuid: String) = base.enfants(T.ESPECES_ALIMENTS, alimentUuid)
        override suspend fun deleteEspecesForAliment(alimentUuid: String) =
                base.supprimerEnfants(T.ESPECES_ALIMENTS, alimentUuid)
    }

    private val valeurs = object : NutrientValueDao {
        override suspend fun getNutrientValues(alimentUuid: String) = base.enfants(T.NUTRIENT_VALUES, alimentUuid)
        override suspend fun getNutrientValuesForAliments(alimentUuids: List<String>): List<NutrientValueEntity> {
            // Valeurs partagées lues à la demande : un seul appel pour tous les aliments demandés.
            base.catalogue.contenu().valeurs.pourAliments(alimentUuids)
            return alimentUuids.distinct().flatMap { base.enfants(T.NUTRIENT_VALUES, it) }
        }
        override suspend fun getNutrientValueForAliments(
                alimentUuids: List<String>,
                nutrientLabel: String
        ): List<NutrientValueEntity> {
            val valeurs = base.catalogue.contenu().valeurs
            if (!valeurs.aLaDemande || alimentUuids.size <= ValeursNutritivesPartagees.SEUIL_COLONNE) {
                return getNutrientValuesForAliments(alimentUuids).filter { it.nutrientLabel == nutrientLabel }
            }
            // Longue liste (tri ou filtre par nutriment) : la colonne du nutriment pour la base
            // partagée, et les valeurs de l'espace et des groupes, déjà en mémoire.
            val demandes = alimentUuids.toSet()
            val locales = base.deLEspace(T.NUTRIENT_VALUES)
                    .filter { it.nutrientLabel == nutrientLabel && it.refAliment in demandes }
            val dejaLocales = locales.mapTo(HashSet()) { it.refAliment }
            return locales + valeurs.pourLibelle(alimentUuids, nutrientLabel).filter { it.refAliment !in dejaLocales }
        }
        override suspend fun insertNutrientValues(values: List<NutrientValueEntity>) =
                ecrireLignes(T.NUTRIENT_VALUES, values)
        override suspend fun deleteAllForAliments(alimentUuids: List<String>) =
                base.ecrire { alimentUuids.forEach { base.supprimerEnfants(T.NUTRIENT_VALUES, it) } }
        override suspend fun getDistinctNutrientLabels(): List<String> =
                (base.catalogue.contenu().valeurs.libelles + base.deLEspace(T.NUTRIENT_VALUES).map { it.nutrientLabel })
                        .distinct()
    }

    private val energie = object : EnergyPerSpeciesDao {
        override suspend fun getForAliment(alimentUuid: String) = base.enfants(T.ENERGY_PER_SPECIES, alimentUuid)
        override suspend fun getForAliments(alimentUuids: List<String>) =
                alimentUuids.distinct().flatMap { base.enfants(T.ENERGY_PER_SPECIES, it) }
        override suspend fun insert(values: List<EnergyPerSpeciesEntity>) = ecrireLignes(T.ENERGY_PER_SPECIES, values)
        override suspend fun deleteForAliments(alimentUuids: List<String>) =
                supprimerEnfantsDe(T.ENERGY_PER_SPECIES, alimentUuids)
    }

    private val biblio = object : BiblioRefDao {
        override suspend fun getAllBiblioRefs() = base.toutes(T.BIBLIO_REFS)
        override suspend fun getBiblioRefById(uuid: String) = base.parId(T.BIBLIO_REFS, uuid)
        override suspend fun getBiblioRefsByIds(uuids: List<String>) =
                uuids.distinct().mapNotNull { base.parId(T.BIBLIO_REFS, it) }
        override suspend fun insertBiblioRef(biblioRef: BiblioRefEntity) = base.ecrireLigne(T.BIBLIO_REFS, biblioRef)
        override suspend fun updateBiblioRef(biblioRef: BiblioRefEntity) = base.mettreAJour(T.BIBLIO_REFS, biblioRef)
        override suspend fun deleteBiblioRef(biblioRef: BiblioRefEntity) = base.supprimer(T.BIBLIO_REFS, biblioRef)
        override suspend fun deleteAllBiblioRefs() = base.supprimerSi(T.BIBLIO_REFS) { true }
    }

    private val equation = object : EquationDao {
        override suspend fun getAllEquations() = base.toutes(T.EQUATIONS)
        override suspend fun getEquationById(uuid: String) = base.parId(T.EQUATIONS, uuid)
        override suspend fun getEquationsByIds(uuids: List<String>) =
                uuids.distinct().mapNotNull { base.parId(T.EQUATIONS, it) }
        override suspend fun insertEquation(equation: EquationEntity) = base.ecrireLigne(T.EQUATIONS, equation)
        override suspend fun updateEquation(equation: EquationEntity) = base.mettreAJour(T.EQUATIONS, equation)
        override suspend fun deleteEquation(uuid: String) = supprimerId(T.EQUATIONS, uuid)
        override suspend fun deleteAllEquations() = base.supprimerSi(T.EQUATIONS) { true }
    }

    private val nutrimentPerso = object : CustomNutrientDao {
        override suspend fun getAll() = base.toutes(T.CUSTOM_NUTRIENTS)
        override suspend fun insertOrReplaceAll(entities: List<CustomNutrientEntity>) =
                ecrireLignes(T.CUSTOM_NUTRIENTS, entities)
    }

    private val referentiel = object : ReferenceEvDao {
        override suspend fun getAllReferenceEv() = base.toutes(T.REFERENCE_EV)
        override suspend fun getReferenceEvById(uuid: String) = base.parId(T.REFERENCE_EV, uuid)
        override suspend fun insertReferenceEv(referenceEv: ReferenceEvEntity) =
                base.ecrireLigne(T.REFERENCE_EV, referenceEv)
        override suspend fun updateReferenceEv(referenceEv: ReferenceEvEntity) =
                base.mettreAJour(T.REFERENCE_EV, referenceEv)
        override suspend fun deleteReferenceEvById(uuid: String) = supprimerId(T.REFERENCE_EV, uuid)
        override suspend fun deleteAllReferenceEv() = base.supprimerSi(T.REFERENCE_EV) { true }
        override suspend fun getReferenceEvCount() = base.toutes(T.REFERENCE_EV).size
        override suspend fun getEquationsForReferences(referenceEvIds: List<String>) =
                enfantsDe(T.REFERENCE_EV_EQUATIONS, referenceEvIds)
        override suspend fun getCoefficientsForReferences(referenceEvIds: List<String>) =
                enfantsDe(T.REFERENCE_EV_COEFFICIENTS, referenceEvIds)
        override suspend fun getNutrientsForReferences(referenceEvIds: List<String>) =
                enfantsDe(T.REFERENCE_EV_NUTRIENTS, referenceEvIds)
        override suspend fun insertEquationRelation(relation: ReferenceEvEquationEntity) =
                base.ecrireLigne(T.REFERENCE_EV_EQUATIONS, relation)
        override suspend fun insertEquationRelations(relations: List<ReferenceEvEquationEntity>) =
                ecrireLignes(T.REFERENCE_EV_EQUATIONS, relations)
        override suspend fun deleteEquationsForReference(referenceEvId: String) =
                base.supprimerEnfants(T.REFERENCE_EV_EQUATIONS, referenceEvId)
        override suspend fun insertCoefficient(coefficient: ReferenceEvCoefficientEntity) =
                base.ecrireLigne(T.REFERENCE_EV_COEFFICIENTS, coefficient)
        override suspend fun insertCoefficients(coefficients: List<ReferenceEvCoefficientEntity>) =
                ecrireLignes(T.REFERENCE_EV_COEFFICIENTS, coefficients)
        override suspend fun deleteCoefficientsForReference(referenceEvId: String) =
                base.supprimerEnfants(T.REFERENCE_EV_COEFFICIENTS, referenceEvId)
        override suspend fun insertNutrient(nutrient: ReferenceEvNutrientEntity) =
                base.ecrireLigne(T.REFERENCE_EV_NUTRIENTS, nutrient)
        override suspend fun insertNutrients(nutrients: List<ReferenceEvNutrientEntity>) =
                ecrireLignes(T.REFERENCE_EV_NUTRIENTS, nutrients)
        override suspend fun deleteNutrientsForReference(referenceEvId: String) =
                base.supprimerEnfants(T.REFERENCE_EV_NUTRIENTS, referenceEvId)
    }

    private val biblioAliment = object : AlimentBiblioRefDao {
        override suspend fun insertAll(entities: List<AlimentBiblioRefEntity>) =
                ecrireLignes(T.ALIMENT_BIBLIO_REFS, entities)
        override suspend fun deleteForAliments(alimentUuids: List<String>) =
                supprimerEnfantsDe(T.ALIMENT_BIBLIO_REFS, alimentUuids)
        override suspend fun getBiblioRefUuids(alimentUuid: String) =
                base.enfants(T.ALIMENT_BIBLIO_REFS, alimentUuid).map { it.biblioRefUuid }
        override suspend fun getBiblioRefsForAliments(alimentUuids: List<String>) =
                alimentUuids.distinct().flatMap { base.enfants(T.ALIMENT_BIBLIO_REFS, it) }
    }

    private val sections = object : HtmlSectionDao {
        private suspend fun conseils() =
                base.toutes(T.HTML_SECTIONS).filter { it.category.contains("CONSEIL") && !it.isTemplate }

        override suspend fun insertSection(section: HtmlSectionEntity) = base.ecrireLigne(T.HTML_SECTIONS, section)
        override suspend fun deleteSection(section: HtmlSectionEntity) = base.supprimer(T.HTML_SECTIONS, section)
        override suspend fun getAllSections() = base.toutes(T.HTML_SECTIONS)
        override suspend fun getSectionById(id: String) = base.parId(T.HTML_SECTIONS, id)
        override suspend fun getTemplateSections() = base.toutes(T.HTML_SECTIONS).filter { it.isTemplate }
        override suspend fun getConseilsCount() = conseils().count { it.isActive }
    }

    private val prevision = object : WeightForecastLogDao {
        override suspend fun insert(log: WeightForecastLogEntity) = base.ecrireLigne(T.WEIGHT_FORECAST_LOGS, log)
        override suspend fun getLastForAnimal(animalUuid: String) =
                base.toutes(T.WEIGHT_FORECAST_LOGS).filter { it.animalUuid == animalUuid }.maxByOrNull { it.createdAt }
        override suspend fun getAll() = base.toutes(T.WEIGHT_FORECAST_LOGS).sortedBy { it.createdAt }
    }

    private val exploration = object : MultiRationExplorationDao {
        override suspend fun getAll() = base.toutes(T.MULTI_RATION_EXPLORATIONS).sortedByDescending { it.updatedAt }
        override suspend fun getById(uuid: String) = base.parId(T.MULTI_RATION_EXPLORATIONS, uuid)
        override suspend fun upsert(exploration: MultiRationExplorationEntity) =
                base.ecrireLigne(T.MULTI_RATION_EXPLORATIONS, exploration)
        override suspend fun deleteById(uuid: String) = supprimerId(T.MULTI_RATION_EXPLORATIONS, uuid)
    }

    override fun foodDao(): FoodDao = aliment
    override fun animalDao(): AnimalDao = animal
    override fun consultationDao(): ConsultationDao = consultation
    override fun recipeDao(): RecipeDao = recette
    override fun nutrientValueDao(): NutrientValueDao = valeurs
    override fun customNutrientDao(): CustomNutrientDao = nutrimentPerso
    override fun biblioRefDao(): BiblioRefDao = biblio
    override fun alimentBiblioRefDao(): AlimentBiblioRefDao = biblioAliment
    override fun equationDao(): EquationDao = equation
    override fun referenceEvDao(): ReferenceEvDao = referentiel
    override fun htmlSectionDao(): HtmlSectionDao = sections
    override fun examGradingDao(): ExamGradingDao = examen
    override fun energyPerSpeciesDao(): EnergyPerSpeciesDao = energie
    override fun multiRationExplorationDao(): MultiRationExplorationDao = exploration
    override fun weightForecastLogDao(): WeightForecastLogDao = prevision
}
