package fr.vetbrain.vetnutri_mp.View

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** Valeurs des graphiques, de la carte des besoins et de l'analyse détaillée de deux aliments. */
class AnalyseAlimentsTest {
    private val equations = InMemoryEquationRepository()

    /** 351 kcal pour 100 g d'après ses macronutriments. */
    private val croquettes = AlimentEv(uuid = "sec", nom = "Croquettes", typeAliment = FoodKind.COMPLET).apply {
        setNutrient(NutrientMain.PROTEINE, 28.0)
        setNutrient(NutrientMain.LIPIDE, 10.0)
        setNutrient(NutrientMain.ENA, 48.0)
        setNutrient(NutrientMain.HUMIDITE, 8.0)
        setNutrient(NutrientMacro.CAL, 1.4)
        setNutrient(NutrientMacro.PHOS, 0.7)
        setNutrient(CustomNutrient("Silicium", "silicium", "mg"), 3.5)
    }
    private val patee = AlimentEv(uuid = "humide", nom = "Pâtée", typeAliment = FoodKind.COMPLET).apply {
        setNutrient(NutrientMain.PROTEINE, 10.0)
        setNutrient(NutrientMain.ENA, 0.0)
        setNutrient(NutrientMain.HUMIDITE, 80.0)
    }

    private suspend fun analyser(sec: Boolean, reference: ReferenceEv? = null) =
        analyserAliments(listOf(patee, croquettes), reference, equations, sec)

    private val energieCroquettes = 28 * 3.5 + 10 * 8.5 + 48 * 3.5

    @Test
    fun `une teneur se ramene a 1000 kcal ou a la matiere seche`() {
        assertEquals(80.0, rameneeALaBase(28.0, 92.0, 350.0, enMatiereSeche = false))
        assertEquals(25.0, rameneeALaBase(5.0, 20.0, 350.0, enMatiereSeche = true))
        assertNull(rameneeALaBase(28.0, 92.0, 0.0, enMatiereSeche = false))
        assertEquals(5.0, rameneeALaBase(5.0, 0.0, 350.0, enMatiereSeche = true), "Humidité aberrante : teneur gardée")
    }

    @Test
    fun `les aliments sont numerotes du plus dense au moins dense`() = runTest {
        val (premier, second) = analyser(sec = false)
        assertEquals(listOf("sec" to 1, "humide" to 2), listOf(premier, second).map { it.aliment.uuid to it.numero })
        assertEquals(energieCroquettes, premier.densiteEnergetique, 1e-9)
        assertEquals(28 * 3.5 / energieCroquettes * 100, premier.pourcentageProteines, 1e-9)
        assertEquals(28 / energieCroquettes * 1000, premier.proteinePer1000Kcal, 1e-9)
        val sec = analyser(sec = true).first { it.aliment.uuid == "humide" }
        assertEquals(50.0, sec.proteinePer1000Kcal, 1e-9)
        assertEquals(35.0 / 20 * 100, sec.densiteEnergetique, 1e-9)
        assertEquals(35.0, sec.energyAsFed)
    }

    @Test
    fun `chaque onglet place les aliments selon ses deux mesures`() = runTest {
        val aliments = analyser(sec = false)
        fun places(onglet: OngletAliments) = assertNotNull(nuageAliments(onglet, false)).places(aliments)
        val croquettes = aliments.first()
        assertEquals(
            croquettes.pourcentageProteines.toFloat() to croquettes.pourcentageLipides.toFloat(),
            places(OngletAliments.PROTEINES_LIPIDES).first()
        )
        assertEquals(
            croquettes.phosphorePer1000Kcal.toFloat() to croquettes.proteinePer1000Kcal.toFloat(),
            places(OngletAliments.PHOSPHORE_PROTEINES).first()
        )
        // Le calcium en ordonnée : la droite 2:1 est celle d'un rapport Ca/P de 2, le sien
        val (phosphore, calcium) = places(OngletAliments.CALCIUM_PHOSPHORE).first()
        assertEquals(2f, calcium / phosphore, 1e-4f)
        assertEquals(listOf(1f, 2f), nuageAliments(OngletAliments.CALCIUM_PHOSPHORE, false)?.droites?.map { it.pente })
        assertNull(nuageAliments(OngletAliments.DENSITE, false))
    }

    private fun reference(vararg seuils: Triple<NutrientMain, Reflevel, Double>) = ReferenceEv(uuid = "ref").apply {
        seuils.forEach { (nutriment, niveau, valeur) ->
            definirNutriment(valeur, nutriment, niveau, UnitReqEnum.PERKCAL, BiblioRef())
        }
    }

    /** Un aliment couvre le besoin quand 1000 kcal en apportent autant que 1000 kcal du besoin d'entretien. */
    @Test
    fun `la carte rapporte chaque aliment au besoin pour 1000 kcal`() = runTest {
        val aliments = analyser(sec = true)
        val reference = reference(
            Triple(NutrientMain.PROTEINE, Reflevel.MIN, 40.0),
            Triple(NutrientMain.PROTEINE, Reflevel.OPTIMIN, 50.0),
            Triple(NutrientMain.CELLULOSE, Reflevel.MIN, 5.0)
        )
        suspend fun apports(auMinimum: Boolean) =
            apportsAuxBesoins(aliments, reference, equations, 800.0, 10.0, 5.6, auMinimum)

        // Aucun aliment ne donne sa cellulose : pas de ligne
        val optimum = apports(auMinimum = false).single()
        assertEquals("OPTIMIN", optimum.niveau)
        assertTrue(optimum.besoin.startsWith("50"), optimum.besoin)
        assertEquals(28 / energieCroquettes * 1000 / 50, optimum.rapports.getValue("sec"), 1e-9)
        assertEquals(10 / 35.0 * 1000 / 50, optimum.rapports.getValue("humide"), 1e-9)
        val minimum = apports(auMinimum = true).single()
        assertEquals("MIN", minimum.niveau)
        assertEquals(1.25, minimum.rapports.getValue("sec") / optimum.rapports.getValue("sec"), 1e-9)
        assertEquals(emptyList(), apportsAuxBesoins(aliments, reference, equations, null, 10.0, 5.6, false))
        assertEquals(emptyList(), apportsAuxBesoins(aliments, null, equations, 800.0, 10.0, 5.6, false))
    }

    @Test
    fun `le tableau exporte de la carte multiplie les rapports`() = runTest {
        val aliments = analyser(sec = false)
        val entretien = EntretienAnimal(800.0, 10.0, 5.6)
        val reference = reference(Triple(NutrientMain.LIPIDE, Reflevel.MIN, 10.0))
        val tableau = assertNotNull(
            tableauHeatMap(aliments, reference, equations, entretien, false, 2.0) { "${(it * 100).toInt()}" }
        )
        assertEquals(aliments.map { it.graphLabel }, tableau.entetes.drop(1))
        val ligne = tableau.lignes.single()
        assertTrue("(MIN, 10" in ligne.first(), ligne.first())
        assertEquals(listOf("${(10 / energieCroquettes * 1000 / 10 * 2 * 100).toInt()}", "-"), ligne.drop(1))
        assertNull(tableauHeatMap(aliments, ReferenceEv(), equations, entretien, false, 1.0) { "$it" })
    }

    @Test
    fun `l analyse detaillee donne composition et rapports`() = runTest {
        val aliments = analyser(sec = true)
        val composition = compositionDetaillee(aliments.first { it.aliment.uuid == "sec" }, true, null, equations)
        assertEquals(28 / 0.92, composition.nutriments.getValue(NutrientMain.PROTEINE), 1e-9)
        assertNull(composition.nutriments[NutrientMain.HUMIDITE], "Sans objet dans la matière sèche")
        val (calciumPhosphore, proteinesPhosphore) = composition.rapports.map { it.second }
        assertEquals(2.0, calciumPhosphore, 1e-9)
        assertEquals(40.0, proteinesPhosphore, 1e-9)
        val silicium = composition.personnels.single()
        assertEquals("Silicium", silicium.nom)
        assertEquals(3.5 / 0.92, silicium.valeur, 1e-9)
        val sansPhosphore = compositionDetaillee(aliments.first { it.aliment.uuid == "humide" }, false, null, equations)
        assertTrue(sansPhosphore.rapports.isEmpty())
        assertEquals(80.0, sansPhosphore.nutriments[NutrientMain.HUMIDITE])
    }

    @Test
    fun `le tableau exporte de l analyse detaillee a une colonne par aliment`() = runTest {
        val aliments = analyser(sec = false)
        suspend fun tableau(sec: Boolean) =
            assertNotNull(tableauAnalyseDetaillee(aliments, null, equations, sec) { it.toString() })
        // Densité, deux parts d'énergie, onze nutriments, un nutriment personnel et deux rapports
        assertEquals(17, tableau(sec = false).lignes.size)
        assertEquals(16, tableau(sec = true).lignes.size)
        assertTrue(tableau(sec = false).lignes.all { it.size == 3 })
        assertEquals("-", tableau(sec = false).lignes.last().last())
        assertNull(tableauAnalyseDetaillee(emptyList(), null, equations, false) { it.toString() })
    }

    @Test
    fun `chaque nutriment propose a une cle et une seule`() {
        assertEquals(NUTRIMENT_OPTIONS.size, NUTRIMENT_OPTIONS.map { it.key }.distinct().size)
        NUTRIMENT_OPTIONS.forEach { assertEquals(it.nutriment, nutrimentDeCle(it.key)) }
        assertEquals(NutrientMain.PROTEINE, nutrimentDeCle("proteine"))
        assertNull(nutrimentDeCle("inconnu"))
    }
}
