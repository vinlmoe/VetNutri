package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Utils.LiensReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Aliments du commerce pour chevaux livrés avec l'application, saisis d'après les fiches des fabricants (Horse Up,
 * Dynavena, Lambey, Certivet, Dodson & Horrell) : règles de reprise dans
 * `docs/ETUDE_AUTRES_ESPECES_2026-12-29.tex`. Les fiches donnent les teneurs par kilogramme et en milligrammes ; les
 * champs sont pour 100 g, et en microgrammes pour l'iode, le sélénium, la biotine, les folates et la vitamine B12.
 */
class AlimentsChevalCommerciauxTest {

    private companion object {
        val fiches: List<FoodApi> by lazy { DonneesInitiales.lire().foods.filter { it.dataB == "CHEVAL" } }

        fun fiche(marque: String, nom: String): FoodApi = fiches.single { it.brand == marque && it.name == nom }

        const val DODSON = "Dodson & Horrell"

        /** Sans « Cush Care », ancienne formule livrée avant la lecture des fiches. */
        val dodson: List<FoodApi> by lazy { fiches.filter { it.brand == DODSON && it.name != "Cush Care" } }

        val NON_REPRIS = Regex("non repris(es|e)? :")
    }

    private val FoodApi.titre get() = "$brand $name"
    private val FoodApi.texte get() = ingredients.orEmpty()

    private fun FoodApi.verifie(vararg attendus: Pair<String, Double>) = attendus.forEach { (label, valeur) ->
        assertEquals(valeur, assertNotNull(this[label], "$titre : $label absent"), 0.002 * valeur, "$titre : $label")
    }

    @Test
    fun produitsParMarqueSansDoublon() {
        val parMarque = fiches.groupingBy { it.brand.orEmpty() }.eachCount()
        val attendus = mapOf("Certivet" to 31, "Dynavena" to 40, "Horse Up" to 43, "Lambey" to 35, DODSON to 45)
        assertEquals(attendus, parMarque.filterKeys { it in attendus })
        assertTrue(
            parMarque.keys.none { it != DODSON && it.startsWith("Dodson") },
            "Une seule écriture de la marque : ${parMarque.keys}"
        )
        assertEquals(fiches.size, fiches.distinctBy { it.titre }.size)
    }

    /**
     * La composition finit par l'adresse de la page du produit, cliquable dans l'application. Le site de Dynavena
     * n'admet pas de lien sans accord, celui de Dodson & Horrell seulement vers sa page d'accueil.
     */
    @Test
    fun adresseDeLaFiche() {
        val sites = mapOf(
            "Certivet" to "https://www.certivet.com/acheter/",
            "Horse Up" to "https://www.horseupnutrition.com/fr/boutique/",
            "Lambey" to "https://www.lambey.com/fr/"
        )
        // Seule adresse du texte, à sa toute fin
        fun adresse(f: FoodApi): String {
            val lien = assertNotNull(LiensReference.liens(f.texte).singleOrNull(), "${f.titre} : une adresse attendue")
            assertEquals(f.texte.length, lien.fin, "${f.titre} : ${lien.adresse}")
            return lien.adresse
        }
        val adresses = fiches.filter { it.brand in sites }.map { f ->
            adresse(f).also { assertTrue(it.startsWith(sites.getValue(f.brand.orEmpty())), "${f.titre} : $it") }
        }
        assertEquals(adresses.size, adresses.distinct().size, "Une adresse par produit")
        assertTrue(fiches.filter { it.brand == "Dynavena" }.none { LiensReference.liens(it.texte).isNotEmpty() })
        dodson.forEach { assertEquals("https://dodsonandhorrell.com/", adresse(it), it.titre) }
    }

    /** Sans humidité, la matière sèche de la ration est inconnue, donc ses seuils par kg et sa part de fourrage. */
    @Test
    fun humiditeConnueEtExpliquee() {
        val marques = setOf("Certivet", "Dynavena", "Horse Up", "Lambey", DODSON)
        val sans = fiches.filter { it.brand in marques && it["HUMIDITE"] == null }
        assertTrue(sans.isEmpty(), "Humidité absente : ${sans.map { it.titre }}")
        fun supposee(f: FoodApi, humidite: Int) = "Humidité non donnée par la fiche : $humidite %" in f.texte
        assertTrue(fiches.filter { it.brand == "Lambey" }.all { supposee(it, 12) })
        assertTrue(dodson.all { supposee(it, if (it["HUMIDITE"] == 12.0) 12 else 10) })
        assertTrue(
            fiches.filter { it.brand in marques && it.name != "Cush Care" }.all { "Fiche ${it.brand}" in it.texte },
            "Fiche d'origine non citée"
        )
    }

    /**
     * En mg au lieu de µg, ces teneurs seraient mille fois trop basses. Planchers : juste sous la plus basse des fiches
     * (iode de Boost & Fib : 0,15 mg/kg) ; un produit très concentré saisi en mg peut rester au-dessus.
     */
    @Test
    fun oligoelementsEtVitaminesEnMicrogrammes() {
        val planchers = mapOf("I" to 14.0, "SE" to 4.0, "VITB8" to 5.0, "VITB12" to 1.0)
        val bas = fiches.flatMap { f ->
            planchers.filter { (label, plancher) -> (f[label] ?: plancher) < plancher }.keys
                .map { "${f.titre} : $it = ${f[it]}" }
        }
        assertTrue(bas.isEmpty(), "Saisi en mg ? $bas")
        fiche("Reverdy", "Reverdy Oligovit").verifie("I" to 3_500.0, "VITB8" to 2_000.0, "VITB9" to 55_000.0)
        fiche(DODSON, "Cush Care").verifie("SE" to 50.0, "VITB9" to 1_000.0)
        fiche("Audevard", "Bonutron 17 +").verifie("I" to 4_800.0, "VITB12" to 200.0)
    }

    @Test
    fun constituantsMinerauxEtAcidesAmines() {
        fiches.forEach { f ->
            fun total(labels: List<String>) = labels.sumOf { f[it] ?: 0.0 }
            assertTrue(total(DonneesInitiales.constituants) < 101.0, "${f.titre} : plus de 100 %")
            val mineraux = total(DonneesInitiales.mineraux)
            f["CENDRE"]?.let { assertTrue(mineraux <= 1.02 * it, "${f.titre} : minéraux $mineraux, cendres $it") }
            f["LIPIDE"]?.let { assertTrue(total(listOf("O3", "O6")) <= it, "${f.titre} : oméga 3 et 6, lipides $it") }
            // Pour 100 g de protéines ; saisie pour 100 g d'aliment, la lysine serait sous 1,5
            if (f.kind == "COMPLEMENTAIRE") {
                f["LYSINE"]?.let { assertTrue(it in 1.5..25.0, "${f.titre} : lysine $it g pour 100 g de protéines") }
            }
        }
    }

    /** Valeurs recalculées à la main d'après les fiches, une ou deux par marque et par façon d'imprimer. */
    @Test
    fun teneursRecalculeesALaMain() {
        // Lysine 10 g/kg pour 18 % de protéines ; sélénium 0,64 mg/kg ; iode 0,8 mg/kg
        fiche("Dynavena", "Balancer").verifie(
            "PROTEINE" to 18.0, "CAL" to 2.3, "CU" to 6.8, "ZN" to 21.4, "SE" to 64.0, "I" to 80.0, "VITA" to 2_000.0,
            "VITE" to 70.0, "LYSINE" to 5.556, "O3" to 1.08, "ENA" to 43.5
        )
        // Zinc 113 + 62 mg/kg (sulfate et oxyde), sélénium 0,26 + 0,26 mg/kg ; matière sèche 87,5 % ; 2 L = 1 kg
        fiche("Horse Up", "Care Activity").verifie(
            "HUMIDITE" to 12.5, "CAL" to 0.97, "ZN" to 17.5, "SE" to 52.0, "VITE" to 26.0, "VITB3" to 1.6,
            "VITB12" to 4.0, "LYSINE" to 3.84
        )
        // Chlorure de choline 149,4 mg/kg, dont 74,6 % de choline
        fiche("Horse Up", "Up Care").verifie(
            "HUMIDITE" to 10.5, "MG" to 1.02, "NA" to 0.06, "LYSINE" to 4.074, "METHIONINE" to 1.481,
            "VITB9" to 2_490.0, "CHOLINE" to 11.15,
            "AMIDON" to 8.0 // « < 8 % » : la limite, sinon l'application compterait les 42,6 % d'ENA
        )
        // La fiche donne 45,3 mg de sélénite de sodium, la page du produit 20 mg de sélénium
        fiche("Horse Up", "Edhya Oligo'Spyr Foal").verifie("SE" to 2_000.0, "FE" to 2_475.0)
        fiche("Horse Up", "Edhya Min Up").verifie("SE" to 2_000.0, "CU" to 181.0, "CAL" to 9.8, "PHOS" to 3.2)
        // Foin : fiche par kg de matière sèche (89,4 %), ramenée au produit brut
        fiche("Horse Up", "Foin de prairie Equinor")
            .verifie("HUMIDITE" to 10.6, "PROTEINE" to 4.953, "NDF" to 52.84, "K" to 1.174, "MN" to 34.71)
        fiche("Certivet", "OxiPherol").verifie("VITE" to 22_000.0)
        // Fiche PDF : cuivre 35, zinc 118, fer 185, iode 1,0, sélénium 0,5 et biotine 2,0 mg/kg ; lysine 0,7 % pour
        // 14 % de protéines
        fiche(DODSON, "Build Up Cool Conditioning Low Starch Mash").verifie(
            "CAL" to 0.9, "CU" to 3.5, "ZN" to 11.8, "FE" to 18.5, "I" to 100.0, "SE" to 50.0, "VITB8" to 200.0,
            "VITA" to 1_400.0, "VITE" to 50.0, "LYSINE" to 5.0, "ENA" to 39.2
        )
        // Iode 2,5, sélénium 0,25, zinc 40 et vitamine E 146 mg/kg
        fiche(DODSON, "Equilac")
            .verifie("I" to 250.0, "SE" to 25.0, "ZN" to 4.0, "VITE" to 14.6, "VITD" to 785.0)
        // Biotine 600 mg/kg ; méthionine 125 g/kg pour 15 % de protéines
        fiche(DODSON, "Hoof Support").verifie("VITB8" to 60_000.0, "METHIONINE" to 83.33, "CAL" to 7.5)
        fiche(DODSON, "Sixteen Plus Cool Conditioning Low Starch Mash")
            .verifie("VITC" to 35.0, "MN" to 12.1, "CHL" to 0.8)
        fiche(DODSON, "Daily Vitamins & Minerals").verifie("VITE" to 877.0, "PHOS" to 2.4)
    }

    /** Sans matières grasses ni cendres, l'équation ne donne rien : l'énergie de la fiche, 11 MJ/kg, est reprise. */
    @Test
    fun energieDeLaFicheQuandLEquationManqueDeDonnees() {
        val avecEnergie = fiches.filter { it["ENERGIE"] != null }.map { it.name }.toSet()
        assertEquals(setOf("Kwikbeet", "Cush Care"), avecEnergie)
        fiche(DODSON, "Kwikbeet").verifie("ENERGIE" to 11.0 / 4.184 * 100, "AMIDON" to 1.0)
        dodson.filter { it.name !in setOf("Kwikbeet", "Uniblock", "Electrolytes") }.forEach { f ->
            assertTrue(
                listOf("PROTEINE", "LIPIDE", "CELLULOSE", "CENDRE", "ENA").all { f[it] != null },
                "${f.titre} : énergie incalculable"
            )
        }
    }

    /** Une valeur écartée parce que la fiche se contredit : dite dans le texte de l'aliment, absente de ses teneurs. */
    @Test
    fun valeursEcarteesDites() {
        val ecartees = listOf(
            Triple("Horse Up", "Edhya Bronche", "VITE"), Triple("Horse Up", "Edhya Top Lyte", "CENDRE"),
            Triple("Horse Up", "Edhya Super Lyte", "CENDRE"), Triple("Horse Up", "Edhya Pulm", "VITC"),
            Triple("Certivet", "Florequin granulés", "CENDRE"), Triple("Certivet", "Coverlyte", "CAL"),
            Triple("Dynavena", "Capt'", "CENDRE"), Triple("Dynavena", "Minéral", "CENDRE")
        )
        ecartees.forEach { (marque, nom, label) ->
            val f = fiche(marque, nom)
            assertTrue(f[label] == null && NON_REPRIS.containsMatchIn(f.texte), "${f.titre} : $label")
        }
        assertEquals(ecartees.size, fiches.count { NON_REPRIS.containsMatchIn(it.texte) })
    }

    /** Sel pur : sans cendres, l'application lirait le reste comme de l'amidon. */
    @Test
    fun blocsDeSelSansEnergie() {
        fiches.filter { (it["NA"] ?: 0.0) > 30.0 }.also { assertEquals(2, it.size) }.forEach { f ->
            assertEquals(100.0, f["CENDRE"], f.titre)
            assertEquals(0.0, f["HUMIDITE"], f.titre)
        }
    }

    /** Seuls les produits faits uniquement de fourrage comptent dans la part de fourrage. */
    @Test
    fun typesDAliment() {
        val fourrages = fiches.filter { it.kind == "FOURRAGE" && it.brand == "Horse Up" }.map { it.name }.toSet()
        assertEquals(setOf("Foin de prairie Equinor", "Herb'N Care"), fourrages)
        assertEquals("COMPLET", fiche("Certivet", "Milk-Foal").kind)
        assertEquals(listOf("Equilac"), dodson.filter { it.kind != "COMPLEMENTAIRE" }.map { it.name })
    }
}
