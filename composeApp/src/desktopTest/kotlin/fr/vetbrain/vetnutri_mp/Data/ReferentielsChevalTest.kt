package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.ActivitePhysique
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import kotlin.math.exp
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** Référentiels du cheval livrés, comparés au NRC 2007 (chapitre 16, poids adulte de 500 kg). */
class ReferentielsChevalTest {

    private val donnees = DonneesInitiales.donnees
    private fun livre(debut: String) = DonneesInitiales.domaine(
        donnees.references.single { it.espece == Espece.CHEVAL.name && it.nom.startsWith(debut) }
    )
    private val entretien = livre("Horse Moderate")
    private val adulte = livre("Cheval adulte")
    private val gestante = livre("Jument gestante")
    private val allaitante = livre("Jument allaitante")
    private val jeune = livre("Poulain")

    /** Besoin du jour : énergie en Mcal, nutriments dans l'unité de l'application (iode et sélénium en µg). */
    private fun besoin(
        reference: ReferenceEv, label: String, poids: Double, matiereSeche: Double, variable: SupplementalvariableP?
    ): Double? {
        val variables = listOfNotNull(variable)
        val energie = CalculMetabolique.besoinEnergetiqueStandard(poids, reference, variables)
        if (label == "ENERGIE") return energie?.div(1000)
        val metabolique = poids.pow(0.75)
        val vue = reference.avecBesoinsCalcules(poids, metabolique, energie, variables)
        val nutriment = NutrientResolver.resolveStoredLabel(label)
        if (!vue.contientNutriment(nutriment, Reflevel.OPTIMIN)) return null
        return calculerBesoinAbsolu(
            vue.obtenirNutriment(nutriment, Reflevel.OPTIMIN),
            UnitReqEnum.getById(vue.obtenirUniteNutriment(nutriment, Reflevel.OPTIMIN)),
            energie, poids, metabolique, matiereSeche
        )
    }

    /**
     * Besoins comparés à [imprime], « nutriment valeur nutriment valeur… ». [ingestion] : kg de matière sèche mangés
     * par kg de poids. Le livre arrondit à la dernière décimale imprimée.
     */
    private fun verifier(
        titre: String, reference: ReferenceEv, poids: Double, ingestion: Double, variable: SupplementalvariableP?,
        imprime: String
    ) {
        imprime.split(" ").chunked(2).forEach { (label, texte) ->
            val attendu = texte.toDouble()
            val calcule = assertNotNull(besoin(reference, label, poids, poids * ingestion, variable), "$titre : $label")
            val arrondi = 0.5 * 10.0.pow(-texte.substringAfter('.', "").length)
            assertEquals(attendu, calcule, arrondi * 1.001 + 0.0005 * attendu, "$titre : $label")
        }
    }

    private fun activite(a: ActivitePhysique) = SupplementalvariableP(VariableKind.Activity, a.valeur)

    @Test
    fun adulte_entretienTravailEtMonte() {
        fun cas(a: ActivitePhysique, ingestion: Double, imprime: String) =
            verifier(a.name, adulte, 500.0, ingestion, activite(a), imprime)
        cas(ActivitePhysique.CALME, 0.02, "ENERGIE 15.2 PROTEINE 540 LYSINE 23.2 CAL 20.0")
        cas(ActivitePhysique.VIVE, 0.02, "ENERGIE 18.2 PROTEINE 720 LYSINE 31.0 CHL 40.0")
        cas(
            ActivitePhysique.TRAVAIL_MODERE, 0.0225,
            "ENERGIE 23.3 PROTEINE 768 LYSINE 33.0 CAL 35.0 PHOS 21.0 MG 11.5 K 32.0 NA 17.8 CHL 53.3 CU 112.5 " +
                "FE 450.0 MN 450.0 ZN 450.0 VITA 22500 VITD 3300 VITE 900 VITB2 22.5"
        )
        cas(
            ActivitePhysique.TRAVAIL_LEGER, 0.02,
            "ENERGIE 20.0 PROTEINE 699 LYSINE 30.1 CAL 30.0 PHOS 18.0 MG 9.5 K 28.5 NA 13.9 CHL 46.6 CU 100.0 " +
                "VITA 22500 VITE 800 VITB1 30.0 VITB2 20.0"
        )
        cas(
            ActivitePhysique.TRAVAIL_INTENSE, 0.025,
            "ENERGIE 26.6 PROTEINE 862 LYSINE 37.1 CAL 40.0 PHOS 29.0 MG 15.0 K 39.0 NA 25.5 CHL 66.5 CU 125.0 " +
                "VITE 1000 VITB1 62.5 VITB2 25.0"
        )
        cas(
            ActivitePhysique.TRAVAIL_TRES_INTENSE, 0.025,
            "ENERGIE 34.5 PROTEINE 1004 LYSINE 43.2 CAL 40.0 PHOS 29.0 MG 15.0 K 53.0 NA 41.0 CHL 93.0 CU 125.0 " +
                "SE 1250 VITE 1000 VITB1 62.5 VITB2 25.0"
        )
        cas(
            ActivitePhysique.MONTE, 0.02, "ENERGIE 21.8 PROTEINE 789 LYSINE 33.9 CAL 30.0 NA 13.9 CHL 46.6 VITE 800"
        )
    }

    /** L'ancienne fiche, sans activité à choisir, donne les mêmes besoins que la nouvelle pour un entretien moyen. */
    @Test
    fun entretienMoyen_memesBesoinsDansLesDeuxFiches() {
        val moyen = "ENERGIE 16.7 PROTEINE 630 CAL 20.0 PHOS 14.0 MG 7.5 K 25.0 NA 10.0 CHL 40.0 CU 100.0 I 3500 " +
            "FE 400.0 MN 400.0 SE 1000 ZN 400.0 VITA 15000 VITD 3300 VITE 500 VITB1 30.0 VITB2 20.0"
        verifier("cheval adulte", adulte, 500.0, 0.02, activite(ActivitePhysique.MOYENNE), moyen)
        verifier("fiche d'entretien", entretien, 500.0, 0.02, null, moyen)
    }

    @Test
    fun jumentGestante_parSemaine() {
        fun cas(mois: Double, imprime: String) = verifier(
            "$mois mois", gestante, 500.0, 0.02,
            SupplementalvariableP(VariableKind.WeekGestation, mois * 30.4 / 7), imprime
        )
        cas(3.0, "ENERGIE 16.7 PROTEINE 630 CAL 20.0 I 3500 FE 400.0 VITE 800")
        cas(7.0, "ENERGIE 17.9 PROTEINE 729 LYSINE 31.3 CAL 28.0 PHOS 20.0 MG 7.6 VITE 800")
        cas(
            11.0,
            "ENERGIE 21.4 PROTEINE 893 LYSINE 38.4 CAL 36.0 PHOS 26.3 MG 7.7 K 25.9 NA 11.0 CHL 41.0 CU 125.0 " +
                "I 4000 FE 500.0 ZN 400.0 VITA 30000 VITE 800 VITB1 30.0"
        )
    }

    @Test
    fun jumentAllaitante_parSemaine() {
        fun cas(semaine: Double, imprime: String, poids: Double = 500.0) = verifier(
            "$poids kg, semaine $semaine", allaitante, poids, 0.025,
            SupplementalvariableP(VariableKind.WeekLactation, semaine), imprime
        )
        cas(
            2.0,
            "ENERGIE 31.7 PROTEINE 1535 LYSINE 84.8 CAL 59.1 PHOS 38.3 MG 11.2 K 47.8 NA 12.8 CHL 45.5 CU 125.0 " +
                "FE 625.0 SE 1250 VITA 30000 VITE 1000 VITB1 37.5"
        )
        cas(6.5, "ENERGIE 31.7 PROTEINE 1530 LYSINE 84.4 CAL 58.9 PHOS 38.1 K 47.7")
        cas(11.0, "ENERGIE 30.6 PROTEINE 1468 LYSINE 80.3 CAL 55.9 PHOS 36.0 MG 10.9 K 45.9 NA 12.5")
        cas(15.0, "ENERGIE 29.4 PROTEINE 1398 CAL 41.7 PHOS 26.2 K 35.8")
        cas(19.5, "ENERGIE 28.3 PROTEINE 1330 LYSINE 71.2 CAL 39.5 PHOS 24.7 MG 10.2 K 34.8 NA 11.7")
        cas(24.0, "ENERGIE 27.2 PROTEINE 1265 LYSINE 66.9 CAL 37.4 PHOS 23.2 MG 8.7 K 33.7 NA 11.5")
        // Au-dessus de 700 kg, l'énergie d'entretien est celle d'un cheval moyen
        cas(2.0, "ENERGIE 54.4 PROTEINE 2763 LYSINE 152.6 CAL 106.4 PHOS 68.9 NA 23.0", poids = 900.0)
    }

    @Test
    fun poulain_selonSonPoidsEtSonPoidsAdulte() {
        val adulte = SupplementalvariableP(VariableKind.AdultWeight, 500.0)
        fun poids(mois: Double) = 5 * (9.7 + 90.3 * (1 - exp(-0.0772 * mois)))
        assertEquals(216.0, poids(6.0), 0.5)
        fun cas(mois: Double, imprime: String) =
            verifier("$mois mois", jeune, poids(mois), 0.025, adulte, imprime)
        cas(
            6.0,
            "ENERGIE 15.5 PROTEINE 676 LYSINE 29.1 CAL 38.6 PHOS 21.5 MG 4.1 K 13.0 NA 5.0 CHL 20.1 CU 54.0 " +
                "FE 269.9 VITD 4793 VITE 432"
        )
        cas(12.0, "ENERGIE 18.8 PROTEINE 846 LYSINE 36.4 CAL 37.7 PHOS 20.9 VITD 5589")
        cas(24.0, "ENERGIE 18.7 PROTEINE 770 CAL 36.7 PHOS 20.4 CHL 35.4 VITD 5880")
        // Hors de la courbe (poids adulte atteint, ou poids inférieur à la naissance), rien n'est inventé
        val labels = listOf("ENERGIE", "PROTEINE", "LYSINE", "CAL", "PHOS", "MG", "K", "NA", "CHL", "VITD")
        for (horsCourbe in listOf(500.0, 505.0, 45.0)) for (label in labels) {
            assertNull(besoin(jeune, label, horsCourbe, 10.0, adulte), "$label à $horsCourbe kg")
        }
        // L'écran le dit, énergie comprise ; dans la courbe, il ne dit rien
        val variables = listOf(adulte)
        assertEquals(
            listOf("Cheval en croissance : besoin d'énergie (énergie digestible, kcal)"),
            BesoinsCalcules.energieNonCalculee(jeune, 505.0, variables).map { it.equation.name }
        )
        assertEquals(emptyList(), BesoinsCalcules.energieNonCalculee(jeune, 300.0, variables))
        assertNotNull(listOf(jeune).texteEnergieNonCalculee(505.0, variables))
    }

    @Test
    fun sansLaVariable_leBesoinNEstPasInvente() {
        for ((reference, variable) in listOf(
            adulte to VariableKind.Activity, gestante to VariableKind.WeekGestation,
            allaitante to VariableKind.WeekLactation, jeune to VariableKind.AdultWeight
        )) {
            assertNull(besoin(reference, "ENERGIE", 500.0, 10.0, null), reference.nom)
            val nonCalcules = reference.avecBesoinsCalcules(500.0, 500.0.pow(0.75), null).besoinsNonCalcules()
            assertTrue(nonCalcules.size >= 7 && nonCalcules.all { variable.label in it.manquantes }, reference.nom)
            assertNull(besoin(reference, "PROTEINE", 500.0, 10.0, null), reference.nom)
        }
    }

    /** Aucun besoin calculé ne dépasse le maximum toléré, du poney au cheval lourd. */
    @Test
    fun besoinsSousLesMaximums() {
        fun valeurs(variable: VariableKind, vararg v: Double) = v.map { SupplementalvariableP(variable, it) }
        for (poids in listOf(200.0, 500.0, 900.0)) for ((reference, variables, ingestion) in listOf(
            Triple(adulte, ActivitePhysique.entries.map { activite(it) }, 0.02),
            Triple(gestante, valeurs(VariableKind.WeekGestation, 10.0, 25.0, 47.0), 0.02),
            Triple(allaitante, valeurs(VariableKind.WeekLactation, 2.0, 15.0, 24.0), 0.025),
            Triple(jeune, valeurs(VariableKind.AdultWeight, 1.05 * poids, 1.5 * poids, 2.8 * poids), 0.025)
        )) for (variable in variables) {
            val maximums = reference.getRefMapMax().values
            assertEquals(11, maximums.size, reference.nom)
            maximums.forEach { m ->
                val ou = "${reference.nom} ${m.nutrient.label}"
                val matiereSeche = poids * ingestion
                val max = assertNotNull(calculerBesoinAbsolu(m.quantite, m.uniteReq, 1.0, poids, 1.0, matiereSeche), ou)
                val besoin = assertNotNull(besoin(reference, m.nutrient.label, poids, matiereSeche, variable), ou)
                assertTrue(besoin < max, "$ou : $besoin, maximum $max")
            }
        }
    }

    /** Consensus européen de 2015 sur les ulcères du cheval adulte : seuils calculés, jamais saisis. */
    @Test
    fun amidonAuPlusEtFourrageAuMoins_parDesEquations() {
        fun seuils(r: ReferenceEv, poids: Double): List<Pair<Double, Int>?> {
            val vue = r.avecBesoinsCalcules(poids, poids.pow(0.75), 16_000.0)
            return listOf(NutrientMain.AMIDON to Reflevel.MAX, NutrientAnalysis.MSFourrage to Reflevel.OPTIMIN)
                .map { (n, niveau) ->
                    if (!vue.contientNutriment(n, niveau)) null
                    else vue.obtenirNutriment(n, niveau) to vue.obtenirUniteNutriment(n, niveau)
                }
        }
        val parJour = UnitReqEnum.ABSOLUTE.id
        listOf(entretien, adulte, gestante, allaitante).forEach { r ->
            assertEquals(listOf(1000.0 to parJour, 7500.0 to parJour), seuils(r, 500.0), r.nom)
            assertEquals(listOf(400.0 to parJour, 3000.0 to parJour), seuils(r, 200.0), r.nom)
            assertTrue(!r.contientNutriment(NutrientMain.AMIDON, Reflevel.MAX), "${r.nom} : seuil fixe")
            val equations = r.equationsNut
                .filter { it.kind == EquationKind.NEEDMAX || it.nutrient == NutrientAnalysis.MSFourrage }
            val auteurs = equations.map { eq ->
                val source = donnees.equations.single { it.uuid == eq.uuid }.biblioRefId
                donnees.biblioRefs.single { it.uuid == source }.firstAuthor
            }
            assertEquals(listOf("Sykes", "Sykes"), auteurs, r.nom)
        }
        assertEquals(listOf(null, null), seuils(jeune, 200.0))
    }

    /** Amidon inconnu : l'ENA, saisie ou calculée ; 3 % de la matière sèche pour un fourrage. Connu : gardé. */
    @Test
    fun amidonInconnu_estLEnaSaufPourUnFourrage() = runTest {
        val source = InMemoryEquationRepository()
        suspend fun amidon(r: ReferenceEv?, type: FoodKind, teneurs: Map<NutrientMain, Double>): Double? {
            val aliment = AlimentEv(nom = "a", typeAliment = type)
            teneurs.forEach { (n, v) -> aliment.setNutrient(n, v) }
            return AlimentRation(aliment = aliment, quantite = 100.0)
                .getNutrientWithComplementary(NutrientMain.AMIDON, source, r)
        }
        val eau = mapOf(NutrientMain.HUMIDITE to 12.0)
        val avecEna = eau + (NutrientMain.ENA to 40.0)
        val analyse = eau + mapOf(
            NutrientMain.PROTEINE to 34.0, NutrientMain.LIPIDE to 3.0, NutrientMain.CELLULOSE to 9.0,
            NutrientMain.CENDRE to 6.0
        )
        val cas = listOf(
            Triple(FoodKind.MATIERE_PREMIERE, avecEna, 40.0),
            Triple(FoodKind.MATIERE_PREMIERE, analyse, 36.0),
            Triple(FoodKind.MATIERE_PREMIERE, analyse + (NutrientMain.ENA to 0.0), 0.0),
            Triple(FoodKind.FOURRAGE, avecEna, 2.64),
            Triple(FoodKind.FOURRAGE, avecEna + (NutrientMain.AMIDON to 1.5), 1.5),
            Triple(FoodKind.MATIERE_PREMIERE, avecEna + (NutrientMain.AMIDON to 35.0), 35.0)
        )
        for (r in listOf(entretien, adulte, gestante, allaitante, jeune)) for ((type, teneurs, attendu) in cas) {
            assertEquals(attendu, assertNotNull(amidon(r, type, teneurs)), 1e-9, "${r.nom} $type $teneurs")
        }
        // Pour une autre espèce, l'amidon inconnu le reste
        val lapin = DonneesInitiales.domaine(donnees.references.first { it.espece == Espece.LAPIN.name })
        assertNull(amidon(lapin, FoodKind.MATIERE_PREMIERE, avecEna))
        assertNull(amidon(null, FoodKind.MATIERE_PREMIERE, avecEna))
    }

    /** Les nutriments des seuils livrés sont cochés d'office pour un cheval. */
    @Test
    fun amidonEtFourrageAffichesParDefaut() {
        val coches = DefaultPreferencesConfig.getDefaultPreferencesForSpecies(Espece.CHEVAL).nutrimentsSelectionnes
        assertTrue(NutrientMain.AMIDON.coef in coches.getValue("BASE"))
        val analyse = coches.getValue("ANA")
        assertTrue(NutrientAnalysis.PartFourrage.coef in analyse && NutrientAnalysis.MSFourrage.coef in analyse)
    }
}
