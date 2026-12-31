package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentEvJson
import fr.vetbrain.vetnutri_mp.Data.AlimentEvLight
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Bilan d'un import d'aliments ; [totalCount] : aliments en base après l'import. */
data class FoodImportResult(
    val importedCount: Int,
    val updatedCount: Int,
    val errorCount: Int,
    val totalCount: Int
)

/** Valeur d'un aliment importé dont le nutriment est inconnu ; [nutriment] : celui que l'utilisateur peut créer. */
data class ValeurInconnue(val nutriment: CustomNutrient, val aliment: String, val valeur: Double)

/** Aliments et leurs valeurs nutritionnelles. Implémentation Room : [DatabaseFoodRepository]. */
interface FoodRepository {
    /** Tous les aliments complets (des centaines de milliers de valeurs), gardés quelques minutes en mémoire. */
    suspend fun getAllFoods(): List<AlimentEv>

    /** Tous les aliments, réduits à ce que les listes et la recherche affichent. */
    suspend fun getAllFoodsLight(): List<AlimentEvLight>

    /** Aliments sans leurs valeurs nutritionnelles, relus après chaque écriture. */
    fun observeAllFoods(): Flow<List<AlimentEv>>

    suspend fun getAllFoodIds(): Set<String>

    suspend fun getFoodsCount(): Int

    /** Aliment complet ; null si introuvable. */
    suspend fun getFood(uuid: String): AlimentEv?

    /** Même lecture que [getFood]. */
    suspend fun getFoodById(id: String): AlimentEv? = getFood(id)

    /** Aliments complets par identifiant, lus en une fois ; un identifiant inconnu est absent du résultat. */
    suspend fun getFoodsByUuids(uuids: List<String>): Map<String, AlimentEv>

    /** Libellés des nutriments qui ont au moins une valeur en base. */
    suspend fun getDistinctNutrientLabels(): List<String>

    /** Valeurs des seuls [nutrients] demandés, par identifiant d'aliment. */
    suspend fun loadNutrientsForFoods(
        foodUuids: List<String>,
        nutrients: List<Nutrient>
    ): Map<String, Map<Nutrient, Double>>

    /** Crée un aliment, ou remplace celui qui porte déjà son identifiant. */
    suspend fun insertFood(food: AlimentEv)

    /** Remplace la fiche et les valeurs d'un aliment ; échoue s'il n'existe pas. */
    suspend fun updateFood(food: AlimentEv)

    /** Supprime un aliment ; échoue, en disant combien l'utilisent, s'il est dans une ration ou une recette. */
    suspend fun deleteFood(uuid: String)

    /** Supprime les aliments qu'aucune ration ni recette n'utilise ; renvoie leur nombre. */
    suspend fun clearAllFoods(): Int

    /**
     * Importe des aliments de l'ancien format JSON. [mergeNutrients] : garder les valeurs que le fichier ne cite
     * pas ; [importOnlyIfNewer] : ne remplacer un aliment que par une fiche plus récente.
     */
    suspend fun importFoods(
        foods: List<AlimentEvJson>,
        mergeNutrients: Boolean = false,
        importOnlyIfNewer: Boolean = false
    ): FoodImportResult

    /**
     * Importe des aliments et leurs publications ; mêmes options qu'[importFoods]. [inconnues] : valeurs du fichier
     * dont le nutriment est inconnu, à soumettre à l'utilisateur ([valeursInconnues]).
     */
    suspend fun importFoodsDomain(
        aliments: List<AlimentEv>,
        mergeNutrients: Boolean = false,
        importOnlyIfNewer: Boolean = false,
        inconnues: List<ValeurInconnue> = emptyList()
    ): FoodImportResult

    /** Valeurs importées dont le nutriment est inconnu, à enregistrer par [creerNutriments] ou à oublier. */
    val valeursInconnues: StateFlow<List<ValeurInconnue>>

    fun oublierValeursInconnues()

    /** Crée les nutriments personnels de ces [valeurs], puis enregistre celles-ci dans leurs aliments. */
    suspend fun creerNutriments(valeurs: List<ValeurInconnue>)

    /** Relit la base : à appeler quand elle a été écrite sans passer par ce dépôt. */
    suspend fun forceRefresh()

    /** Début d'une série d'écritures : [observeAllFoods] n'est rafraîchi qu'à [endBatch]. */
    fun beginBatch()

    fun endBatch()
}

/** Aliment réduit au contenu de la fiche légère, sans valeurs nutritionnelles. */
internal fun AlimentEvLight.toAlimentEv(): AlimentEv = AlimentEv(
    uuid = uuid,
    nom = nom,
    brand = brand,
    group = group,
    typeAliment = typeAliment,
    gamme = gamme,
    deprecated = deprecated,
    dataB = dataB,
    especes = especes.toMutableList(),
    indicat = indicat.toMutableList()
)
