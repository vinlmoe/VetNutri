package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** Référentiels du lapin livrés : valeurs de la FEDIAF 2024 (table IV-1), énergie des aliments, ration de fourrage. */
class ReferentielsLapinTest {

    private val adulte = DonneesInitiales.reference(Espece.LAPIN, "Lapin adulte (énergie digestible)")
    private val croissance = DonneesInitiales.reference(Espece.LAPIN, "Lapin en croissance (énergie digestible)")

    /**
     * Table recopiée du document, par kg d'aliment à 12 % d'eau : « nutriment bas haut limite », `-` si elle n'est pas
     * donnée. Iode et sélénium imprimés en mg, écrits ici en µg comme dans l'application.
     */
    private val tableAdulte = """
        PROTEINE 120 170 - | ARGININE 8 9 - | LYSINE 5 8 - | METHCYS 5.4 6.5 - | THREONINE 5.8 6.5 - | AMIDON - 200 -
        ADF 170 - - | NDF 300 450 - | ADL 55 - - | CELLULOSE 140 250 - | LIPIDE 25 50 - | CAL 5 - 10 | PHOS 4 - 9
        K 6 - 16 | NA 2 - 8 | CHL 1.7 - 4.8 | MG 0.3 3 3.4 | CU 5 20 25 | I 400 500 2000 | FE 30 400 - | MN 8 15 75
        SE 50 320 350 | ZN 50 150 - | VITA 10000 12000 - | VITD 800 1000 2000 | VITE 50 160 - | VITC - - 2000
    """
    private val tableCroissance = """
        PROTEINE 150 180 - | ARGININE 7 - - | HISTIDINE 3 - - | ISOLEUCINE 6 - - | LEUCINE 11 - - | LYSINE 5 9 -
        METHCYS 5.5 - - | THREONINE 6 - - | TRYPTOPHANE 2 - - | VALINE 7 - - | AMIDON - 135 - | CELLULOSE 140 160 -
        LIPIDE 30 50 - | CAL 5 - 10 | PHOS 4 - 9 | K 2 6 16 | NA 1 2 8 | CHL 1 5 4.8 | MG 0.4 0.7 3.4 | CU 3 6 25
        I - - 2000 | FE 100 - - | MN 20 40 75 | SE 100 - 350 | ZN 40 - - | VITA 6000 10000 - | VITD 500 - 2000
        VITE 50 - - | VITC - - 2000
    """

    private fun attendus(table: String, bas: String): Map<Pair<String, String>, Double> =
        table.lines().flatMap { it.split("|") }.map { it.trim() }.filter { it.isNotEmpty() }.flatMap { ligne ->
            val (nom, min, haut, limite) = ligne.split(" ")
            // La limite de sécurité remplace le haut de la plage
            listOf(bas to min, if (limite != "-") "MAX" to limite else "OPTIMAX" to haut).filter { it.second != "-" }
                .map { (niveau, v) -> (nom to niveau) to v.toDouble() }
        }.toMap()

    @Test
    fun valeursDeLaFediaf_parKgDeMatiereSeche() {
        for ((reference, table, bas) in listOf(
            Triple(adulte, tableAdulte, "OPTIMIN"), Triple(croissance, tableCroissance, "MIN")
        )) {
            val attendus = attendus(table, bas)
            val livres = reference.nutrients.map { it.nutrientLabel to it.reflevel }
            assertEquals(attendus.keys.sortedBy { it.toString() }, livres.sortedBy { it.toString() })
            reference.nutrients.forEach { n ->
                assertEquals(7, n.uniteReqId, n.nutrientLabel)
                val imprime = attendus.getValue(n.nutrientLabel to n.reflevel)
                assertEquals(imprime, n.quantity * 0.88, 1e-3 * imprime, "${n.nutrientLabel} ${n.reflevel}")
            }
        }
    }

    @Test
    fun besoinDEnergieDeLAdulteEtDuJeune() {
        for ((reference, facteur) in listOf(adulte to 105.0, croissance to 210.0)) {
            val besoin = CalculMetabolique.besoinEnergetiqueStandard(2.0, DonneesInitiales.domaine(reference))
            assertEquals(facteur * 2.0.pow(0.75), assertNotNull(besoin), 1e-6)
        }
    }

    private fun aliment(nom: String, type: FoodKind, vararg valeurs: Pair<Nutrient, Double>) =
        AlimentEv(nom = nom, typeAliment = type).apply { valeurs.forEach { (n, v) -> setNutrient(n, v) } }

    /** Fiche INRAE-CIRAD-AFZ citée par l'étude ; [kcalLapin] : énergie digestible pour le lapin, kcal/kg brut. */
    private class Fourrage(val nom: String, val kcalLapin: Double, vararg val teneurs: Pair<Nutrient, Double>)

    private val herbe = Fourrage(
        "Herbe déshydratée", 1960.0, NutrientMain.HUMIDITE to 10.0, NutrientMain.PROTEINE to 14.6,
        NutrientMain.LIPIDE to 3.0, NutrientMain.CELLULOSE to 23.4, NutrientMain.CENDRE to 7.7,
        NutrientMain.NDF to 48.8, NutrientMain.ADF to 27.6, NutrientMacro.CAL to 0.53
    )
    private val luzerne = Fourrage(
        "Luzerne déshydratée", 1790.0, NutrientMain.HUMIDITE to 9.4, NutrientMain.PROTEINE to 16.2,
        NutrientMain.LIPIDE to 2.2, NutrientMain.CELLULOSE to 26.2, NutrientMain.CENDRE to 11.1,
        NutrientMain.NDF to 40.9, NutrientMain.ADF to 29.8, NutrientMacro.CAL to 2.12
    )
    private val paille = Fourrage(
        "Paille de blé", 1190.0, NutrientMain.HUMIDITE to 9.7, NutrientMain.PROTEINE to 3.5,
        NutrientMain.LIPIDE to 1.3, NutrientMain.CELLULOSE to 37.5, NutrientMain.CENDRE to 6.0,
        NutrientMain.NDF to 70.4, NutrientMain.ADF to 45.1, NutrientMacro.CAL to 0.40
    )

    private fun aliment(f: Fourrage, avecAdf: Boolean = true) = aliment(
        f.nom, FoodKind.MEN, *f.teneurs.filter { avecAdf || it.first != NutrientMain.ADF }.toTypedArray()
    )

    private fun kcalParKg(a: AlimentEv) =
        10 * assertNotNull(a.getNutrient(NutrientMain.ENERGIE, DonneesInitiales.domaine(adulte)))

    @Test
    fun energieDesFourrages_procheDesTables() {
        for (f in listOf(herbe, luzerne, paille)) {
            assertEquals(1.0, kcalParKg(aliment(f)) / f.kcalLapin, 0.10, f.nom)
            // Sans ADF : cellulose brute, plus basse que la table mais du même ordre
            val sansAdf = kcalParKg(aliment(f, avecAdf = false))
            assertTrue(sansAdf / f.kcalLapin in 0.75..1.0, "${f.nom} sans ADF : $sansAdf")
        }
    }

    @Test
    fun energieDesAlimentsFraisEtDesGranules() {
        // Carotte crue de Ciqual : l'équation de Lowe 2020, écrite pour un aliment sec, y donnerait une valeur négative
        val carotte = aliment(
            "Carotte", FoodKind.MEN, NutrientMain.HUMIDITE to 89.6, NutrientMain.PROTEINE to 0.77,
            NutrientMain.LIPIDE to 0.26, NutrientMain.CELLULOSE to 2.7, NutrientMain.CENDRE to 0.22
        )
        assertEquals((0.13 * 0.77 + 0.36 * 0.26 + 0.17 * 6.45 + 0.06 * 2.7) * 1000 / 4.184, kcalParKg(carotte), 0.1)
        // Granulé du commerce, étiquette seule : la FEDIAF attend 9 à 10,5 MJ/kg pour une ration mélangée ordinaire
        val granule = aliment(
            "Granulé", FoodKind.COMPLET, NutrientMain.HUMIDITE to 11.0, NutrientMain.PROTEINE to 15.0,
            NutrientMain.LIPIDE to 3.0, NutrientMain.CELLULOSE to 16.0, NutrientMain.CENDRE to 8.0
        )
        assertTrue(kcalParKg(granule) * 4.184 / 1000 in 9.0..10.5, "${kcalParKg(granule)} kcal/kg")
    }

    /** Lapin de 2 kg au fourrage : seuls les vrais écarts sont signalés, que l'animal mange son besoin ou à volonté. */
    @Test
    fun rationDeFourrage_jugeeSurSaMatiereSeche() = runTest {
        val reference = DonneesInitiales.domaine(adulte)
        val besoin = CalculMetabolique.besoinEnergetiqueStandard(2.0, reference)
        suspend fun statuts(fourrage: Fourrage, matiereSeche: Double): Map<String, ConformiteResult?> {
            val aliment = aliment(fourrage)
            val quantite = matiereSeche / (1 - assertNotNull(aliment.getNutrient(NutrientMain.HUMIDITE)) / 100)
            val ligne = AlimentRation(quantite = quantite, aliment = aliment)
            val ration = Ration(alimentMutableList = mutableListOf(ligne))
            assertEquals(matiereSeche / 1000, assertNotNull(ration.matiereSecheKg()), 1e-9)
            val valeurs =
                analyserValeursNutritionnellesRationAvecEquations(ration, InMemoryEquationRepository(), reference)
            return listOf("PROTEINE", "NDF", "ADF", "CAL").associateWith {
                calculerConformite(valeurs.getValue(it), reference, besoin, 2.0, 2.0.pow(0.75), ration.matiereSecheKg())
            }
        }
        for (matiereSeche in listOf(81.0, 100.0)) {
            val statutsHerbe = statuts(herbe, matiereSeche)
            val conformes = statutsHerbe.filterValues { it == null }.keys
            assertEquals(setOf("PROTEINE", "ADF", "CAL"), conformes, "$matiereSeche g")
            // Au-dessus de la plage de fibres : un avis, pas une alerte critique
            val fibres = statutsHerbe["NDF"]
            assertEquals(ConformiteStatus.EXCES to false, fibres?.status to fibres?.isCritical, "$matiereSeche g")
            val calcium = statuts(luzerne, matiereSeche)["CAL"]
            assertEquals(ConformiteStatus.EXCES to true, calcium?.status to calcium?.isCritical, "$matiereSeche g")
        }
        val energie = assertNotNull(DonneesInitiales.energiePour100g(aliment(herbe), reference))
        assertEquals(kcalParKg(aliment(herbe)) / 10, energie, 1e-6)
    }
}
