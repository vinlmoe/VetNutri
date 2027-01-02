package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Modules.analyserRation
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** Fourrages, grains et coproduits repris de Feedipedia, avec mention de la source, pour le cheval et le lapin. */
class AlimentsFeedipediaTest {

    private val aliments = DonneesInitiales.donnees.foods
    private fun fiche(nom: String) = aliments.single { it.name == nom }
    private fun reference(debut: String) =
        DonneesInitiales.domaine(DonneesInitiales.donnees.references.single { it.nom.startsWith(debut) })

    /** Énergie digestible en MJ par kg de matière sèche, comme l'analyse d'une ration la calcule. */
    private fun energie(aliment: FoodApi, reference: ReferenceEv): Double = runBlocking {
        assertNotNull(DonneesInitiales.energiePour100g(aliment.toDomain(), reference)) * 10 * 4.184 / 1000 /
            (1 - aliment.nutrients.getValue("HUMIDITE") / 100)
    }

    /** 81,8 % de la matière sèche vient du foin. */
    private val foinEtAvoine = listOf("Foin de fléole des prés" to 9000.0, "Avoine, grain" to 2000.0)
        .map { (nom, grammes) -> AlimentRation(quantite = grammes, aliment = fiche(nom).toDomain()) }

    @Test
    fun chaqueAlimentCiteSaSource() {
        assertTrue(aliments.size > 60, "${aliments.size} aliments")
        val source = DonneesInitiales.donnees.biblioRefs.single { "feedipedia.org" in it.completeRef }
        val adresse = Regex("https://www\\.feedipedia\\.org/node/\\d+$")
        val marquesDeFourrage = setOf("Foins et fourrages secs", "Fourrages verts", "Ensilages")
        aliments.forEach { a ->
            assertEquals(listOf(source.uuid), a.biblioRefIds, a.name)
            assertTrue(adresse.containsMatchIn(a.ingredients.orEmpty()), a.ingredients)
            assertEquals(setOf(Espece.CHEVAL.name, Espece.LAPIN.name), a.species.toSet(), a.name)
            val fourrage = a.brand in marquesDeFourrage || a.name.orEmpty().startsWith("Paille ")
            val type = if (fourrage) FoodKind.FOURRAGE else FoodKind.MATIERE_PREMIERE
            assertEquals(type, a.toDomain().typeAliment, a.name)
        }
        val tableaux = aliments.map { it.ingredients.orEmpty().substringAfterLast('/') }
        assertEquals(tableaux.distinct(), tableaux, "Un tableau repris deux fois")
    }

    @Test
    fun constituantsComplets() {
        aliments.forEach { a ->
            assertEquals(100.0, DonneesInitiales.constituants.sumOf { a.nutrients.getValue(it) }, 0.05, a.name)
            // Un nutriment par unité : un minéral en g, un oligoélément en mg pour 100 g
            val mineraux = DonneesInitiales.mineraux.sumOf { a[it] ?: 0.0 }
            assertTrue(mineraux <= a.nutrients.getValue("CENDRE"), "${a.name} : minéraux $mineraux g")
            a["LYSINE"]?.let { assertTrue(it in 1.0..9.0, "${a.name} : lysine $it g pour 100 g de protéines") }
            a["CU"]?.let { assertTrue(it in 0.05..5.0, "${a.name} : cuivre $it mg") }
        }
    }

    /** Tableau 11743 : 89,4 % de matière sèche ; par kg de celle-ci, protéines 182 g, calcium 16,8 g ; lapin 8,3 MJ. */
    @Test
    fun foinDeLuzerneConvertiDeLaMatiereSecheAuProduitBrut() {
        val foin = fiche("Foin de luzerne")
        assertEquals(10.6, foin.nutrients.getValue("HUMIDITE"), 1e-9)
        assertEquals(16.27, foin.nutrients.getValue("PROTEINE"), 0.005)
        assertEquals(1.502, foin.nutrients.getValue("CAL"), 0.001)
        assertEquals(8.3, energie(foin, reference("Lapin adulte")), 0.01)
    }

    /** Calculée par l'équation livrée, sans besoin posé d'avance ; absente des autres espèces. */
    @Test
    fun partDeFourrageDesReferentielsDuChevalEtDuLapin() = runBlocking {
        val ration = Ration(alimentMutableList = foinEtAvoine.toMutableList())
        val part = NutrientAnalysis.PartFourrage
        DonneesInitiales.donnees.references.forEach { r ->
            val herbivore = r.espece in setOf(Espece.CHEVAL.name, Espece.LAPIN.name)
            val domaine = DonneesInitiales.domaine(r)
            val equations = domaine.equationsNut
                .count { it.nutrient == part && it.ratio && it.kind == EquationKind.COMPLEMENTARY_NUTRIENT }
            assertEquals(if (herbivore) 1 else 0, equations, r.nom)
            if (herbivore) {
                val valeurs =
                    analyserValeursNutritionnellesRationAvecEquations(ration, InMemoryEquationRepository(), domaine)
                assertEquals(81.8, valeurs.getValue(part.label).valeur, 0.05, r.nom)
                assertTrue(part !in nutrimentsAvecSeuil(domaine), r.nom)
            }
        }
    }

    /** L'équation du cheval, sur le foin de fléole : Feedipedia estime 8,3 MJ par kg de matière sèche. */
    @Test
    fun energieDuChevalProcheDeCelleDeFeedipedia() {
        val cheval = reference("Cheval adulte")
        assertEquals(8.3, energie(fiche("Foin de fléole des prés"), cheval), 0.1 * 8.3)
        aliments.forEach { a ->
            // Une graine grasse (lin, tournesol) dépasse largement un grain de céréale
            val maximum = if (a.nutrients.getValue("LIPIDE") > 15) 25.0 else 18.0
            val energie = energie(a, cheval)
            assertTrue(energie in 5.0..maximum, "${a.name} : $energie MJ")
        }
        assertTrue(aliments.none { Espece.CHEVAL.name in it.energyPerSpecies }, "Le cheval garde son équation")
    }

    /** Documents Word et LaTeX : le seuil posé sur la part de fourrage, absent si la matière sèche est inconnue. */
    @Test
    fun seuilDeFourrageDesDocuments() = runBlocking {
        val part = NutrientAnalysis.PartFourrage
        val cheval = reference("Cheval adulte")
            .apply { definirNutriment(90.0, part, Reflevel.MIN, UnitReqEnum.PERKG, BiblioRef()) }
        val inconnu = AlimentRation(aliment = AlimentEv(uuid = "x", nom = "Sans analyse"), quantite = 500.0)
        suspend fun ligne(aliments: List<AlimentRation>) = analyserRation(
            ConsultationEv(uuid = "c", weight = 500.0), Ration(alimentMutableList = aliments.toMutableList()), cheval,
            emptyList(), InMemoryEquationRepository()
        ).lignes.single { it.nutriment == part }
        ligne(foinEtAvoine).let {
            assertEquals(81.84, it.valeur, 0.01)
            assertEquals(90.0, it.min)
            assertEquals(ConformiteStatus.CARENCE, it.statut)
        }
        ligne(foinEtAvoine + inconnu).let {
            assertNull(it.min)
            assertNull(it.statut)
        }
    }
}
