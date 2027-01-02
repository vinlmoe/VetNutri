package fr.vetbrain.vetnutri_mp.Data

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

/**
 * Teneurs des aliments livrés, contre les erreurs de reprise déjà rencontrées : colonne recopiée dans une autre,
 * vitamine A en µg de rétinol dans un champ en UI, fibres comptées deux fois, vitamine ou acides aminés dans une autre
 * unité (`docs/VERIFICATION_FONCTIONS_ET_BASE_2026-12-23.tex`).
 */
class ValeursAlimentsInitiauxTest {

    private companion object {
        const val CIQUAL = "0"

        /** Fichier canadien sur les éléments nutritifs. */
        const val FCEN = "1"

        val fiches: List<FoodApi> by lazy { DonneesInitiales.lire().foods }

        fun fiche(nom: String, base: String = FCEN): FoodApi =
            assertNotNull(fiches.firstOrNull { it.name == nom && it.dataB == base }, "Aliment absent : $nom")
    }

    private val FoodApi.titre get() = "$brand $name"
    private val FoodApi.complet get() = kind == "COMPLET"

    /** Aliments complets du commerce. */
    private fun industriels() = fiches.filter { it.complet && it.dataB != CIQUAL && it.dataB != FCEN }

    @Test
    fun aucuneColonneNEstLaCopieDUneAutre() {
        listOf(CIQUAL, FCEN).forEach { base ->
            val aliments = fiches.filter { it.dataB == base }
            val labels = aliments.flatMapTo(mutableSetOf()) { it.nutrients.keys }.sorted()
            labels.forEachIndexed { i, a ->
                labels.drop(i + 1).forEach { b ->
                    val rapports = aliments.mapNotNull { f ->
                        val x = f[a] ?: 0.0
                        val y = f[b] ?: 0.0
                        if (x > 0.0 && y > 0.0) x / y else null
                    }
                    if (rapports.size >= 300) {
                        listOf(0.001, 1.0, 1000.0).forEach { facteur ->
                            val egaux = rapports.count { abs(it / facteur - 1.0) < 1e-3 }
                            assertTrue(
                                egaux < 0.9 * rapports.size,
                                "Base $base : $a recopie $b (facteur $facteur, $egaux aliments sur ${rapports.size})"
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun teneursDuFcenConformesAuFichierDOrigine() {
        val lentilles = fiche("Lentilles, crues")
        assertEquals(6.51, lentilles["FE"])
        assertEquals(479.0, lentilles["VITB9"])
        assertEquals(3.58, assertNotNull(lentilles["THREONINE"]), 0.01)
        val huile = fiche("Huile de poisson, saumon")
        assertEquals(18.232, huile["AG226"])
        assertEquals(31.255, assertNotNull(huile["EPADHA"]), 1e-3)
        assertEquals(21.81, assertNotNull(fiche("Grains céréaliers, son de blé, brut")["ENA"]), 0.01)
    }

    @Test
    fun vitamineAEnUnitesInternationales() {
        assertEquals(100_000.0, fiche("Huile de poisson, foie de morue")["VITA"])
        assertEquals(100_000.0, fiche("Huile de foie de morue", CIQUAL)["VITA"])
        // Le bêta-carotène a sa colonne : un légume n'apporte pas de rétinol
        assertEquals(0.0, fiche("Épinard, cru")["VITA"])
    }

    @Test
    fun lesConstituantsNeDepassentPasCentPourCent() {
        val constituants = DonneesInitiales.constituants
        listOf(CIQUAL, FCEN).forEach { base ->
            val complets = fiches.filter { f -> f.dataB == base && constituants.all { it in f.nutrients } }
            val trop = complets.filter { f -> constituants.sumOf { f.nutrients.getValue(it) } > 103.0 }
            assertTrue(
                trop.size < 0.01 * complets.size,
                "Base $base : ${trop.size} aliments sur ${complets.size}, dont ${trop.take(5).map { it.name }}"
            )
        }
    }

    /** Un ordre de grandeur par nutriment : en dehors, la valeur a été saisie dans une autre unité. */
    @Test
    fun lesAlimentsCompletsOntLeursVitaminesDansLUniteDuChamp() {
        val bornes = mapOf(
            "VITB8" to 1.0..2_000.0, // µg
            "VITB9" to 5.0..5_000.0, // µg
            "VITB12" to 0.5..100.0, // µg
            "CHOLINE" to 10.0..1_000.0, // mg
            "TAURINE" to 0.0..5.0, // g
            "PROTEINE" to 1.0..90.0 // g
        )
        val hors = industriels().flatMap { f ->
            bornes.mapNotNull { (label, borne) ->
                f[label]?.takeIf { it > 0.0 && it !in borne }?.let { "${f.titre} : $label = $it" }
            }
        }
        assertTrue(hors.isEmpty(), "${hors.size} valeurs hors de l'unité du champ : ${hors.take(8)}")
    }

    /** Teneurs pour 100 g de protéines : saisies pour 100 g d'aliment, elles sont trois à dix fois trop basses. */
    @Test
    fun lesAcidesAminesSontPourCentGrammesDeProteines() {
        val reperes = mapOf("ARGININE" to 5.7, "LYSINE" to 5.4, "METHIONINE" to 2.6, "LEUCINE" to 8.3)
        val bas = industriels().filter { f ->
            val rapports = reperes.mapNotNull { (label, repere) -> f[label]?.takeIf { it > 0.0 }?.div(repere) }
            rapports.isNotEmpty() && rapports.max() < 0.35
        }.map { it.titre }
        assertTrue(bas.size <= 1, "Acides aminés pour 100 g d'aliment : $bas")
    }

    /** Un minéral ne pèse pas plus que les cendres, ni un acide gras plus que les lipides. */
    @Test
    fun aucunePartieNeDepasseLeTout() {
        val parties = mapOf(
            "CENDRE" to DonneesInitiales.mineraux,
            "LIPIDE" to listOf("O6", "AG182", "AG183", "AG205", "AG226")
        )
        val impossibles = fiches.filter { it.complet }.flatMap { f ->
            parties.flatMap { (tout, labels) ->
                val total = f[tout]?.takeIf { it > 0.0 } ?: return@flatMap emptyList()
                labels.filter { (f[it] ?: 0.0) > 1.2 * total }.map { "${f.titre} : $it = ${f[it]}, $tout = $total" }
            }
        }
        assertTrue(impossibles.isEmpty(), "Valeurs impossibles : $impossibles")
    }

    /** Les fibres NDF contiennent l'ADF, qui contient la lignine, et pèsent au moins autant que la cellulose brute. */
    @Test
    fun fibresNdfPlusLourdesQueCeQuEllesContiennent() {
        val fausses = fiches.filter { f ->
            val ndf = f["NDF"]
            (ndf != null && listOf("ADF", "ADL", "CELLULOSE").any { (f[it] ?: 0.0) > ndf }) ||
                (f["ADL"] ?: 0.0) > (f["ADF"] ?: Double.MAX_VALUE)
        }.map { it.titre }
        assertTrue(fausses.isEmpty(), "Fibres impossibles : $fausses")
    }

    @Test
    fun acidesAminesAbsentsDuFcenNonComptesNuls() {
        val nuls = fiches.filter { f -> f.dataB == FCEN && f["LEUCINE"] == null && f["VALINE"] == 0.0 }
        assertTrue(nuls.isEmpty(), "Valine inconnue comptée nulle : ${nuls.take(5).map { it.name }}")
        assertEquals(2.845, fiche("Produit de fromage fondu, cheddar, à tartiner")["AG181"])
    }

    @Test
    fun cendresMesureesDeCiqual() {
        assertEquals(0.0, fiche("Huile de paraffine", CIQUAL)["CENDRE"])
        assertEquals(0.32, fiche("Vin (aliment moyen)", CIQUAL)["CENDRE"])
    }

    /** Toute publication citée par un référentiel existe, et aucune n'est un exemple de développement. */
    @Test
    fun bibliographieSansPublicationFictive() {
        val donnees = DonneesInitiales.donnees
        val publications = donnees.biblioRefs.mapTo(mutableSetOf()) { it.uuid }
        assertTrue(publications.none { it.startsWith("test-") }, "Publications fictives : $publications")
        val citees = donnees.references.flatMap { r -> r.nutrients.mapNotNull { it.biblioRefId } }.toSet()
        assertEquals(emptySet(), citees - publications - "")
    }

    /** Accents perdus ou mal décodés (« bÃªta-glucanes », « sp\uF8FFcifi\uF8FFs »), dans tout le fichier. */
    @Test
    fun lesTextesSontLisibles() {
        val motif = Regex("[\\uE000-\\uF8FF\\uFFFD\\u0080-\\u009F]|Ã|Â|â€|Å“")
        // Relu puis réécrit : un caractère échappé (« \uFFFD ») dans le fichier redevient lui-même
        val texte = Json.parseToJsonElement(DonneesInitiales.fichier.readText()).toString()
        val abimes = motif.findAll(texte).take(20)
            .map { texte.substring(maxOf(0, it.range.first - 30), minOf(texte.length, it.range.last + 20)) }.toList()
        assertTrue(abimes.isEmpty(), "Textes abîmés : $abimes")
    }
}
