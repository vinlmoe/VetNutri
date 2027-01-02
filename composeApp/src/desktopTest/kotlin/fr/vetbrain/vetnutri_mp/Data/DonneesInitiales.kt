package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import fr.vetbrain.vetnutri_mp.Utils.DataB
import fr.vetbrain.vetnutri_mp.Utils.EquationEvaluator
import fr.vetbrain.vetnutri_mp.Utils.moduleComposeApp
import java.io.File

/** Données livrées avec l'application, lues dans leur fichier source. */
internal object DonneesInitiales {
    val fichier = File(moduleComposeApp, "src/commonMain/resources/data/vetnutri_export_init.json")

    /** Tout le fichier. Des milliers d'aliments : à lire par le test qui s'en sert, sans le garder. */
    fun lire(): ApiEnvelope = jsonEchange.decodeFromString(ApiEnvelope.serializer(), fichier.readText())

    /** Le même, gardé en mémoire pour toute la suite de tests : des aliments, seuls restent ceux de Feedipedia. */
    val donnees: ApiEnvelope by lazy {
        lire().let { d -> d.copy(foods = d.foods.filter { it.dataB == DataB.FEEDIPEDIA.code }) }
    }

    /** Constituants de l'analyse d'un aliment, en g pour 100 g : leur somme ne dépasse pas 100. */
    val constituants = listOf("HUMIDITE", "PROTEINE", "LIPIDE", "ENA", "CELLULOSE", "CENDRE")

    /** Minéraux exprimés en g pour 100 g, contenus dans les cendres. */
    val mineraux = listOf("CAL", "PHOS", "MG", "NA", "K", "CHL")

    fun equation(debut: String): EquationApi = donnees.equations.single { it.uuid.startsWith(debut) }

    fun reference(espece: Espece, nom: String): ReferenceEvApi =
        donnees.references.single { it.espece == espece.name && it.nom == nom }

    /** Le référentiel tel que l'application le lit. */
    fun domaine(r: ReferenceEvApi): ReferenceEv {
        fun eq(id: String?) = id?.let { equation(it).toDomain() }
        return ReferenceEv(uuid = r.uuid, nom = r.nom, espece = Espece.valueOf(r.espece)).apply {
            equationBW = eq(r.equationBW)
            equationBEE = eq(r.equationBEE)
            equationDEcom = eq(r.equationDEcom)
            equationDEraw = eq(r.equationDEraw)
            equationsNut = r.equationsNut.map { equation(it).toDomain() }.toMutableList()
            r.nutrients.forEach {
                definirNutriment(
                    it.quantity, NutrientResolver.resolveStoredLabel(it.nutrientLabel), Reflevel.valueOf(it.reflevel),
                    UnitReqEnum.getById(it.uniteReqId), BiblioRef()
                )
            }
        }
    }

    /** Énergie de 100 g de l'aliment (kcal), comme l'analyse d'une ration la calcule. */
    suspend fun energiePour100g(
        aliment: AlimentEv,
        reference: ReferenceEv,
        equations: EquationSource = InMemoryEquationRepository()
    ): Double? = EquationEvaluator.calculerEnergiePour100g(
        AlimentRation(quantite = 100.0, aliment = aliment), equations, reference
    )
}

/** Teneur pour 100 g d'aliment, dans l'unité du nutriment ; null si la fiche ne la donne pas. */
internal operator fun FoodApi.get(nutriment: String): Double? = nutrients[nutriment]
