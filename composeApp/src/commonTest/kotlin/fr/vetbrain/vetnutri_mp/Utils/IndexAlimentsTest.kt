package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.FoodSearchFilters
import fr.vetbrain.vetnutri_mp.Data.NutrientFilter
import fr.vetbrain.vetnutri_mp.Data.NutrientOperator
import fr.vetbrain.vetnutri_mp.Data.NutrientQuantity
import fr.vetbrain.vetnutri_mp.Data.SortCriteria
import fr.vetbrain.vetnutri_mp.Data.SortOrder
import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.AlimIndic
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.GroupAlim
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import kotlin.test.Test
import kotlin.test.assertEquals

class IndexAlimentsTest {
    private val jaune = aliment("Jaune d'œuf", NutrientMain.PROTEINE to 16.0, NutrientMain.LIPIDE to 27.0)
    private val boeuf = aliment("Bœuf haché", NutrientMain.PROTEINE to 20.0)
    private val oeuf = aliment("Œuf entier", NutrientMain.PROTEINE to 12.0, NutrientMain.LIPIDE to 10.0)
    private val croquettes = AlimentEv(
        uuid = "Croquettes", nom = "Croquettes", brand = "Marque", gamme = "Senior", ingredients = "poulet, riz",
        typeAliment = FoodKind.COMPLET, dataB = "VF24", especes = mutableListOf(Espece.CHAT.label),
        indicat = mutableListOf(AlimIndic.entries.last())
    )
    private val ancien = AlimentEv(uuid = "Ancien", nom = "Ancien", deprecated = true)
    private val index = IndexAliments(listOf(jaune, boeuf, oeuf, croquettes, ancien))

    private fun aliment(nom: String, vararg teneurs: Pair<Nutrient, Double>) = AlimentEv(
        uuid = nom, nom = nom,
        valMap = teneurs.associate { (n, valeur) -> n to NutrientQuantity(valeur, n.label) }.toMutableMap()
    )

    private fun noms(filtres: FoodSearchFilters, teneurs: TeneursParAliment = emptyMap()) =
        index.chercher(filtres, teneurs).map { it.nom }

    @Test
    fun ordreAlphabetiqueSansLesObsoletesParDefaut() {
        assertEquals(listOf("Bœuf haché", "Croquettes", "Jaune d'œuf", "Œuf entier"), noms(FoodSearchFilters()))
        assertEquals("Ancien", noms(FoodSearchFilters(includeDeprecated = true)).first())
    }

    @Test
    fun rechercheParMotsLeDebutDuNomDAbord() {
        assertEquals(listOf("Œuf entier", "Jaune d'œuf", "Bœuf haché"), noms(FoodSearchFilters("oeuf")))
        assertEquals(listOf("Croquettes"), noms(FoodSearchFilters("riz senior marque")))
        assertEquals(emptyList(), noms(FoodSearchFilters("riz saumon")))
    }

    @Test
    fun criteresDeLaFiche() {
        assertEquals(listOf("Croquettes"), noms(FoodSearchFilters(selectedFoodType = FoodKind.COMPLET)))
        val tous = FoodSearchFilters(selectedFoodType = FoodKind.ALL, selectedFoodGroup = GroupAlim.ALL)
        assertEquals(4, noms(tous).size)
        assertEquals(listOf("Croquettes"), noms(FoodSearchFilters(dataB = " VF24 ")))
        assertEquals(4, noms(FoodSearchFilters(dataB = "")).size)
        // Une fiche sans espèce convient à toutes
        assertEquals(3, noms(FoodSearchFilters(selectedEspece = Espece.CHIEN)).size)
        assertEquals(4, noms(FoodSearchFilters(selectedEspece = Espece.CHAT)).size)
        assertEquals(4, noms(FoodSearchFilters(selectedEspece = Espece.CH)).size)
    }

    @Test
    fun indicationsInclusesEtExclues() {
        val indication = setOf(AlimIndic.entries.last())
        assertEquals(listOf("Croquettes"), noms(FoodSearchFilters(selectedIndications = indication)))
        assertEquals(3, noms(FoodSearchFilters(excludedIndications = indication)).size)
        assertEquals(4, noms(FoodSearchFilters(selectedIndications = setOf(AlimIndic.ALL))).size)
    }

    @Test
    fun uneTeneurInconnuePasseLesFiltresEtSeTrieAZero() {
        val auMoins15 = NutrientFilter(NutrientMain.LIPIDE, NutrientOperator.GREATER_OR_EQUAL, 15.0)
        assertEquals(
            listOf("Bœuf haché", "Croquettes", "Jaune d'œuf"),
            noms(FoodSearchFilters(nutrientFilters = listOf(auMoins15)))
        )
        assertEquals(
            listOf("Jaune d'œuf", "Œuf entier", "Bœuf haché", "Croquettes"),
            noms(FoodSearchFilters(sortCriteria = SortCriteria.FAT, sortOrder = SortOrder.DESCENDING))
        )
        val incomplets = listOf(NutrientFilter(), auMoins15.copy(value = null))
        assertEquals(4, noms(FoodSearchFilters(nutrientFilters = incomplets)).size)
    }

    @Test
    fun triParNomDemande() {
        val filtres = FoodSearchFilters(sortCriteria = SortCriteria.NAME)
        assertEquals(listOf("Bœuf haché", "Croquettes", "Jaune d'œuf", "Œuf entier"), noms(filtres))
        assertEquals(noms(filtres).reversed(), noms(filtres.copy(sortOrder = SortOrder.DESCENDING)))
    }

    @Test
    fun teneursLuesEnBase() {
        val filtres = FoodSearchFilters(aminoOnly = true, sortCriteria = SortCriteria.CALCIUM)
        assertEquals(setOf(NutrientMacro.CAL, AAEnum.LYSINE, AAEnum.METHIONINE), filtres.nutrimentsRequis.toSet())
        assertEquals(emptyList(), FoodSearchFilters(sortCriteria = SortCriteria.NAME).nutrimentsRequis)

        val completes = mapOf<Nutrient, Double>(AAEnum.LYSINE to 7.0, AAEnum.METHIONINE to 2.0)
        val teneurs: TeneursParAliment = mapOf(
            oeuf.uuid to completes + (NutrientMacro.CAL to 50.0),
            boeuf.uuid to completes,
            jaune.uuid to mapOf(AAEnum.LYSINE to 7.0),
            // Aminogramme protégé de cette base : jamais retenu
            croquettes.uuid to completes
        )
        assertEquals(listOf("Bœuf haché", "Œuf entier"), noms(filtres, teneurs))
        assertEquals(50.0, index.chercher(filtres, teneurs).last().getNutrient(NutrientMacro.CAL))
    }
}
