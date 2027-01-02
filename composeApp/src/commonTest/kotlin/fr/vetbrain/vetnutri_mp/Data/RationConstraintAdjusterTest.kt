package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMin
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.translate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/**
 * Ajustement d'une ration par programmation linéaire : minimum et maximum, aliments verrouillés, unités des seuils ; et
 * les cas que [calculerAjustement] doit refuser ou borner.
 */
class RationConstraintAdjusterTest {

    private fun aliment(nom: String, proteines: Double, energie: Double) =
        aliment(nom, NutrientMain.PROTEINE to proteines, NutrientMain.ENERGIE to energie)

    private fun reference(remplir: ReferenceEv.() -> Unit = {}) =
        ReferenceEv(nom = "Ref test", espece = Espece.CHIEN).apply(remplir)

    private fun ReferenceEv.poserAbsolu(nutriment: Nutrient, niveau: Reflevel, valeur: Double) =
        poserSeuil(nutriment, niveau, valeur, UnitReqEnum.ABSOLUTE)

    /** Chien de 10 kg dont le besoin énergétique total, 100 kcal, est déjà couvert par les quantités de départ. */
    private suspend fun ajuster(
        ration: Ration,
        reference: ReferenceEv,
        verrouilles: Set<String> = emptySet(),
        besoinStandard: Double = 100.0,
        niveaux: Map<String, Reflevel> = emptyMap()
    ) = adjustRationByConstraints(
        ration = ration,
        adjustmentData = ration.alimentMutableList.map {
            AlimentAdjustmentData(alimentRation = it, isLocked = it.aliment?.nom in verrouilles)
        },
        referenceUtilisee = reference,
        besoinEnergetiqueTotal = 100.0,
        besoinEnergetiqueStandard = besoinStandard,
        poidsAnimal = 10.0,
        poidsMetabolique = 5.6,
        equations = null,
        niveaux = niveaux
    )

    private fun ConstraintAdjustmentResult.quantites(): Map<String?, Double> {
        assertTrue(success, message)
        return assertNotNull(adjustedAliments).associate { it.aliment?.nom to it.quantite }
    }

    private val a = aliment("A", proteines = 20.0, energie = 400.0)

    @Test
    fun minimum_couvertParLeSeulAlimentQuiApporteLeNutriment() = runTest {
        val depart = ration(a to 100.0, aliment("B", proteines = 0.0, energie = 300.0) to 100.0)
        val minimum = reference { poserAbsolu(NutrientMain.PROTEINE, Reflevel.MIN, 45.0) }
        val quantites = ajuster(depart, minimum).quantites()
        assertEquals(225.0, quantites.getValue("A"), 1e-3)
        assertEquals(100.0, quantites.getValue("B"), 1e-3)
    }

    @Test
    fun alimentVerrouille_gardeSaQuantiteEtReduitLeBesoinDesAutres() = runTest {
        // B apporte 10 g de protéines : il en reste 35 g à trouver dans A
        val depart = ration(a to 100.0, aliment("B", proteines = 10.0, energie = 300.0) to 100.0)
        val seuils = reference { poserAbsolu(NutrientMain.PROTEINE, Reflevel.MIN, 45.0) }
        val quantites = ajuster(depart, seuils, verrouilles = setOf("B")).quantites()
        assertEquals(175.0, quantites.getValue("A"), 1e-3)
        assertEquals(100.0, quantites.getValue("B"))
    }

    @Test
    fun minimumAuDessusDuMaximum_impossibleEtNomme() = runTest {
        val seuils = reference {
            poserAbsolu(NutrientMain.PROTEINE, Reflevel.MIN, 80.0)
            poserAbsolu(NutrientMain.PROTEINE, Reflevel.MAX, 50.0)
        }
        val resultat = ajuster(ration(a to 100.0), seuils)
        assertFalse(resultat.success)
        assertTrue(resultat.violatedConstraints.any { it.nutrient == NutrientMain.PROTEINE })
    }

    /** Aucun aliment ne porte la valeur d'un rapport : contraint, un Ca:P hors de portée bloquerait tout. */
    @Test
    fun rapport_ignore() = runTest {
        val seuils = reference {
            poserAbsolu(NutrientMain.PROTEINE, Reflevel.MIN, 15.0)
            poserAbsolu(NutrientAnalysis.PCa, Reflevel.MIN, 1_000_000.0)
        }
        val resultat = ajuster(ration(a to 100.0), seuils)
        assertTrue(resultat.success, resultat.message)
    }

    @Test
    fun toutVerrouille_echecSansException() = runTest {
        val seuils = reference { poserAbsolu(NutrientMain.PROTEINE, Reflevel.MIN, 15.0) }
        assertFalse(ajuster(ration(a to 100.0), seuils, verrouilles = setOf("A")).success)
    }

    /** Un seuil en mg se compare à des teneurs en mg, un acide aminé à sa part des protéines. */
    @Test
    fun seuilEnMilligrammes_kilojoulesOuAcideAmine_tenuALaBonneQuantite() = runTest {
        // Pour 100 g : 2 mg de fer, et 5 g de lysine pour 100 g de protéines, soit 1 g
        val riche = aliment("A", 20.0, 400.0).avecTeneurs(NutrientMin.FE to 2.0, AAEnum.LYSINE to 5.0)
        val cas = listOf(
            Triple(NutrientMin.FE, 4.0, UnitReqEnum.PERKCAL),
            Triple(NutrientMin.FE, 4.0 / 4.184, UnitReqEnum.PERKJ),
            Triple(NutrientMain.PROTEINE, 40.0, UnitReqEnum.PERKCAL),
            Triple(AAEnum.LYSINE, 2.0, UnitReqEnum.PERKCAL)
        )
        for ((nutriment, valeur, unite) in cas) {
            val seuil = reference { poserSeuil(nutriment, Reflevel.MIN, valeur, unite) }
            val quantites = ajuster(ration(riche to 100.0), seuil, besoinStandard = 1000.0).quantites()
            assertEquals(200.0, quantites.getValue("A"), 0.1, "${nutriment.label} $unite")
        }
    }

    @Test
    fun besoinAbsolu_dansLUniteDuNutriment() {
        fun verifier(attendu: Double, nutriment: Nutrient, valeur: Double, unite: UnitReqEnum, saisie: UnitEnum) {
            val seuil = reference { definirNutriment(valeur, nutriment, Reflevel.MIN, unite, BiblioRef(), saisie) }
                .getRefMapMin().getValue(nutriment)
            val besoin = computeAbsoluteNeed(seuil, 10.0, 5.6, 1000.0, matiereSecheKg = 0.2)
            assertEquals(attendu, besoin, 1e-3, "${nutriment.label} $valeur $saisie $unite")
        }
        val fer = mapOf(
            UnitReqEnum.PERKCAL to 4.0, UnitReqEnum.PERKG to 40.0, UnitReqEnum.PERMS to 22.4,
            UnitReqEnum.PERKJ to 16.736, UnitReqEnum.PERKGDM to 0.8, UnitReqEnum.ABSOLUTE to 4.0
        )
        for ((unite, attendu) in fer) verifier(attendu, NutrientMin.FE, 4.0, unite, NutrientMin.FE.ue)
        verifier(4.0, NutrientMin.FE, 0.004, UnitReqEnum.ABSOLUTE, UnitEnum.BUg)
        verifier(5000.0, NutrientVitam.VITA, 5000.0, UnitReqEnum.PERKCAL, NutrientVitam.VITA.ue)
    }

    private val proteines40 = reference { poserSeuil(NutrientMain.PROTEINE, Reflevel.MIN, 40.0) }

    private suspend fun calculer(ration: Ration, donnees: List<AlimentAdjustmentData>, besoin: Double) =
        calculerAjustement(
            ration = ration, adjustmentData = donnees, referenceUtilisee = proteines40,
            besoinEnergetiqueTotal = besoin, besoinEnergetiqueStandard = besoin, poidsAnimal = 10.0,
            poidsMetabolique = 5.6, equations = null
        )

    private val proteinesAQuatreNiveaux = reference {
        mapOf(Reflevel.MIN to 45.0, Reflevel.OPTIMIN to 60.0, Reflevel.OPTIMAX to 70.0, Reflevel.MAX to 90.0)
            .forEach { (niveau, valeur) -> poserAbsolu(NutrientMain.PROTEINE, niveau, valeur) }
    }

    @Test
    fun niveauChoisi_remplaceLaBorneDuMemeCote() = runTest {
        suspend fun quantite(depart: Double, choisi: Reflevel?) = ajuster(
            ration(a to depart), proteinesAQuatreNiveaux,
            niveaux = listOfNotNull(choisi?.let { NutrientMain.PROTEINE.label to it }).toMap()
        ).quantites().getValue("A")
        // 20 g de protéines pour 100 g : 60 g demandés d'office au moins, 70 g au plus
        for ((choisi, bas, haut) in listOf(
            Triple(null, 300.0, 350.0), Triple(Reflevel.OPTIMIN, 300.0, 350.0), Triple(Reflevel.MIN, 225.0, 350.0),
            Triple(Reflevel.OPTIMAX, 300.0, 350.0), Triple(Reflevel.MAX, 300.0, 450.0)
        )) {
            assertEquals(bas, quantite(100.0, choisi), 1e-3, "$choisi")
            assertEquals(haut, quantite(500.0, choisi), 1e-3, "$choisi")
        }
    }

    @Test
    fun niveauChoisi_viseParLAjustementSuccessif() = runTest {
        val depart = ration(a to 100.0)
        val roles = depart.alimentMutableList
            .map { AlimentAdjustmentData(it, NutrientMain.PROTEINE.label, isEnergyAdjustable = false) }
        suspend fun quantite(reference: ReferenceEv, choisi: Reflevel?) = assertNotNull(
            calculerAjustement(
                depart, roles, reference, 1000.0, 1000.0, 10.0, 5.6, null,
                niveaux = listOfNotNull(choisi?.let { NutrientMain.PROTEINE.label to it }).toMap()
            ).adjustedAliments
        ).single().quantite
        for ((choisi, grammes) in listOf(
            null to 300.0, Reflevel.OPTIMIN to 300.0, Reflevel.MIN to 225.0, Reflevel.OPTIMAX to 350.0,
            Reflevel.MAX to 450.0
        )) assertEquals(grammes, quantite(proteinesAQuatreNiveaux, choisi), "$choisi")
        // Un niveau que le référentiel ne fixe pas : celui d'office
        assertEquals(200.0, quantite(proteines40, Reflevel.OPTIMIN))
    }

    /** Le niveau montré avant tout choix est celui que le calcul vise. */
    @Test
    fun niveauVise_optimumFixeSinonMinimum() {
        fun vise(vararg seuils: Pair<Reflevel, Double>) = reference {
            seuils.forEach { (niveau, valeur) -> poserAbsolu(NutrientMain.PROTEINE, niveau, valeur) }
        }.niveauVise(NutrientMain.PROTEINE)
        assertEquals(Reflevel.OPTIMIN, vise(Reflevel.MIN to 1.0, Reflevel.OPTIMIN to 2.0))
        assertEquals(Reflevel.MIN, vise(Reflevel.MIN to 1.0, Reflevel.OPTIMIN to 0.0))
        assertEquals(Reflevel.MIN, vise(Reflevel.MIN to 1.0, Reflevel.MAX to 3.0))
        assertNull(vise(Reflevel.MAX to 3.0))
    }

    /** Un besoin énergétique inconnu (0 kcal) ne ramène pas les aliments à 0 g. */
    @Test
    fun besoinEnergetiqueInconnu_laRationNEstPasAjustee() = runTest {
        val depart = ration(a to 100.0)
        val resultat = calculer(depart, depart.alimentMutableList.map { AlimentAdjustmentData(it) }, besoin = 0.0)
        assertFalse(resultat.success)
        assertNull(resultat.adjustedAliments)
        assertEquals(translate("ajustement.besoinInconnu"), resultat.message)
        assertEquals(100.0, depart.alimentMutableList.single().quantite)
    }

    /** Une huile choisie pour le calcium ne peut pas relever Ca:P : sa quantité ne doit pas devenir infinie. */
    @Test
    fun rapportCaP_sourceSansCalciumNiPhosphore_gardeUneQuantiteFinie() = runTest {
        val viande = aliment("Viande", 20.0, 100.0).avecTeneurs(NutrientMacro.PHOS to 200.0)
        val depart = ration(viande to 0.0, aliment("Huile", 0.0, 900.0) to 0.0)
        val donnees = depart.alimentMutableList.zip(listOf(NutrientMain.PROTEINE, NutrientMacro.CAL)) { ligne, vise ->
            AlimentAdjustmentData(alimentRation = ligne, selectedNutrient = vise.label)
        }
        val resultat = calculer(depart, donnees, besoin = 1000.0)
        assertTrue(resultat.success, resultat.message)
        assertTrue(assertNotNull(resultat.adjustedAliments).all { it.quantite.isFinite() })
    }

    @Test
    fun ajustementImpossible_ditQuelleVariableManque() {
        val seuils = listOf(
            reference {
                equationBW = Equation(equationScript = "BW^0.75")
                equationBEE = Equation(uuid = "bee", equationScript = "130 * BW^0.75 + wG")
            }.avecBesoinsCalcules(10.0, 5.6, null)
        )
        val inconnu = translate("ajustement.besoinInconnu")
        assertNull(raisonAjustementImpossible(1300.0, 1000.0, seuils))
        val variables = assertNotNull(seuils.texteBesoinsNonCalcules())
        assertEquals("$inconnu $variables", raisonAjustementImpossible(null, null, seuils + seuils))
        assertEquals(inconnu, raisonAjustementImpossible(null, 1000.0, emptyList()))
    }

    @Test
    fun nutrimentsAjustables_contenusEtAvecSeuil_energieEnDernier() {
        val aliment = aliment("A", 20.0, 400.0)
            .avecTeneurs(NutrientMacro.CAL to 1.0, NutrientMacro.NA to 1.0, NutrientMain.CELLULOSE to 0.0)
        val ref = reference {
            listOf(NutrientMacro.CAL, NutrientMain.PROTEINE, NutrientMain.CELLULOSE, NutrientMain.LIPIDE)
                .forEach { poserAbsolu(it, Reflevel.MIN, 1.0) }
        }
        assertEquals(
            listOf<Nutrient>(NutrientMain.PROTEINE, NutrientMacro.CAL, NutrientMain.ENERGIE),
            nutrimentsAjustables(aliment, ref)
        )
    }

    @Test
    fun ajusterEnergieAProportions_gardeLesProportionsEtArronditAuGramme() = runTest {
        val ration = ration(aliment("A", 20.0, 400.0) to 100.0, aliment("B", 0.0, 200.0) to 50.0)
        val resultat = ajusterEnergieAProportions(ration, reference(), besoin = 750.0, equations = null)
        assertTrue(resultat.success)
        assertEquals(listOf(150.0, 75.0), resultat.adjustedAliments?.map { it.quantite })

        val vide = ajusterEnergieAProportions(Ration(), reference(), besoin = 750.0, equations = null)
        assertFalse(vide.success)
        assertNull(vide.adjustedAliments)
    }
}
