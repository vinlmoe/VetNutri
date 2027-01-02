package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMin
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.translate
import kotlin.math.abs
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Conversion des seuils d'un référentiel d'une unité à l'autre, pour un adulte et un aliment donnés. */
class ConversionSeuilsTest {

    private val source = BiblioRef(uuid = "source")

    private fun reference(espece: Espece, mw: String?, bee: String?, remplir: ReferenceEv.() -> Unit) =
        ReferenceEv(uuid = "ref", nom = "Adulte", espece = espece).apply {
            equationBW = mw?.let { Equation(uuid = "mw", equationScript = it) }
            equationBEE = bee?.let { Equation(uuid = "bee", equationScript = it) }
            remplir()
        }

    /** Un seul seuil : 1 g de calcium pour 1000 kcal. */
    private val calcium: ReferenceEv.() -> Unit =
        { definirNutriment(1.0, NutrientMacro.CAL, Reflevel.MIN, UnitReqEnum.PERKCAL, source) }

    private fun chien(remplir: ReferenceEv.() -> Unit) = reference(Espece.CHIEN, "BW^0.75", "130*BW^0.75", remplir)

    private fun saisie(
        vers: UnitReqEnum,
        vararg sources: UnitReqEnum = arrayOf(UnitReqEnum.PERKCAL),
        poids: Double? = 10.0,
        densite: Double? = 4000.0,
        variables: Map<String, Double> = emptyMap()
    ) = SaisieConversion(vers, sources.toSet(), poids, densite, variables)

    /** FEDIAF 2025, facteurs de conversion à 4 kcal/g : « Units/1000 kcal × 0,4 = units/100 g DM ». */
    @Test
    fun par1000KcalVersMatiereSeche_neDependPasDeLAnimal() {
        val ref = chien { definirNutriment(52.1, NutrientMain.PROTEINE, Reflevel.MIN, UnitReqEnum.PERKCAL, source) }
        val apercu = ref.apercuConversion(saisie(UnitReqEnum.PERKGDM))
        assertNull(apercu.probleme)
        assertEquals(208.4, apercu.lignes.single().valeur, 1e-9)
        assertFalse(apercu.dependDuPoids)
        assertEquals(130 * 10.0.pow(0.75), assertNotNull(apercu.besoin), 1e-6)
        val pour40Kg = ref.apercuConversion(saisie(UnitReqEnum.PERKGDM, poids = 40.0))
        assertEquals(208.4, pour40Kg.lignes.single().valeur, 1e-9)
    }

    /**
     * NRC 2007, tableau 16-3 : cheval de 500 kg à l'entretien moyen, 16,7 Mcal, 20 g de calcium et 100 mg de cuivre par
     * jour.
     */
    @Test
    fun chevalDuNrc_quantitesParJourEtTeneursSeCorrespondent() {
        val ref = reference(Espece.CHEVAL, "BW^0.75", "33.3*BW") {
            definirNutriment(20.0, NutrientMacro.CAL, Reflevel.OPTIMIN, UnitReqEnum.ABSOLUTE, source)
            definirNutriment(10.0, NutrientMin.CU, Reflevel.OPTIMIN, UnitReqEnum.PERKGDM, source)
        }
        val adulte = AdulteDeReference.CHEVAL
        val choix = saisie(
            UnitReqEnum.PERKG, UnitReqEnum.ABSOLUTE, UnitReqEnum.PERKGDM,
            poids = adulte.poids, densite = adulte.kcalParKgMs
        )
        val apercu = ref.apercuConversion(choix)
        assertEquals(10.0, assertNotNull(apercu.matiereSecheKg), 1e-9)
        assertEquals(mapOf("CAL" to 0.04, "CU" to 0.2), apercu.lignes.associate { it.nutriment.label to it.valeur })
        // 20 g par jour ne vaut 0,04 g/kg que pour 500 kg
        assertTrue(apercu.dependDuPoids)
        // Énergie proportionnelle au poids : par kg de matière sèche ou de poids, la conversion vaut à tout poids
        assertFalse(ref.apercuConversion(choix.copy(sources = setOf(UnitReqEnum.PERKGDM))).dependDuPoids)
    }

    /** Ce que doit garantir la conversion : pour cet adulte, le seuil par jour, donc l'analyse, ne change pas. */
    @Test
    fun toutesLesUnites_gardentLeSeuilParJourDeCetAdulte() {
        val unites = UNITES_DE_CONVERSION + UnitReqEnum.ABSOLUTE
        val mw = 10.0.pow(0.75)
        val bee = 130 * mw
        for (de in unites) for (vers in UNITES_DE_CONVERSION) if (de != vers) {
            val ref = chien { definirNutriment(3.0, NutrientMacro.CAL, Reflevel.MIN, de, source) }
            val apercu = ref.apercuConversion(saisie(vers, de))
            ref.appliquerConversion(apercu, vers)
            val seuil = ref.getRefMapMin().getValue(NutrientMacro.CAL)
            assertEquals(vers, seuil.uniteReq)
            val avant = assertNotNull(calculerBesoinAbsolu(3.0, de, bee, 10.0, mw, bee / 4000))
            val apres = assertNotNull(calculerBesoinAbsolu(seuil.quantite, vers, bee, 10.0, mw, bee / 4000))
            assertTrue(abs(apres / avant - 1) < 6e-4, "$de → $vers : $avant, $apres")
        }
    }

    @Test
    fun seulsLesSeuilsChoisisChangent_avecLeurUniteEtLeurSource() {
        val ref = chien {
            definirNutriment(1.0, NutrientMacro.CAL, Reflevel.MIN, UnitReqEnum.PERKCAL, source, UnitEnum.BUg)
            definirNutriment(4.5, NutrientMacro.CAL, Reflevel.MAX, UnitReqEnum.PERKCAL, source)
            definirNutriment(2.5, NutrientMain.PROTEINE, Reflevel.OPTIMIN, UnitReqEnum.PERMS, source)
            definirNutriment(500.0, NutrientMain.ENERGIE, Reflevel.MIN, UnitReqEnum.PERKCAL, source)
            definirNutriment(1.2, NutrientMacro.PHOS, Reflevel.MIN, UnitReqEnum.RATIO, source)
        }
        assertEquals(3, ref.seuilsConvertibles().size)
        val apercu = ref.apercuConversion(saisie(UnitReqEnum.PERKGDM, UnitReqEnum.PERKCAL, UnitReqEnum.RATIO))
        assertEquals(1.0, ref.getRefMapMin().getValue(NutrientMacro.CAL).quantite, "un aperçu ne change rien")
        ref.appliquerConversion(apercu, UnitReqEnum.PERKGDM)
        val min = ref.getRefMapMin().getValue(NutrientMacro.CAL)
        assertEquals(4.0, min.quantite)
        assertEquals(UnitReqEnum.PERKGDM, min.uniteReq)
        assertEquals(UnitEnum.BUg, min.unite)
        assertEquals("source", min.biblio.uuid)
        assertEquals(18.0, ref.getRefMapMax().getValue(NutrientMacro.CAL).quantite)
        assertEquals(UnitReqEnum.PERMS, ref.getRefMapOMin().getValue(NutrientMain.PROTEINE).uniteReq)
        assertEquals(500.0, ref.getRefMapMin().getValue(NutrientMain.ENERGIE).quantite)
        assertEquals(UnitReqEnum.RATIO, ref.getRefMapMin().getValue(NutrientMacro.PHOS).uniteReq)
    }

    @Test
    fun ceQuiManqueEstDit_etRienNEstConverti() {
        fun ReferenceEv.refuse(saisie: SaisieConversion, cle: String) {
            val apercu = apercuConversion(saisie)
            assertEquals(translate("conversion.probleme.$cle"), apercu.probleme)
            assertTrue(apercu.lignes.isEmpty(), cle)
        }
        chien(calcium).refuse(saisie(UnitReqEnum.PERKGDM, poids = null), "poids")
        chien(calcium).refuse(saisie(UnitReqEnum.PERKGDM, densite = null), "densite")
        // La densité ne sert pas entre les kcal et le poids
        assertNull(chien(calcium).apercuConversion(saisie(UnitReqEnum.PERKG, densite = null)).probleme)
        reference(Espece.CHIEN, null, null, calcium).refuse(saisie(UnitReqEnum.PERKG), "energie")
        reference(Espece.CHIEN, null, "130*BW^0.75", calcium).refuse(saisie(UnitReqEnum.PERMS), "poidsMetabolique")

        // L'activité se demande, le poids adulte non : c'est le poids saisi
        val actif = reference(Espece.CHEVAL, "BW^0.75", "33.3*AW + 1000*ACT", calcium)
        assertEquals(listOf(VariableKind.Activity), actif.variablesDeConversion())
        val sans = actif.apercuConversion(saisie(UnitReqEnum.PERKG, poids = 500.0))
        assertEquals(translate("conversion.probleme.variables", translate("variable.nom.Activity")), sans.probleme)
        val avec = actif.apercuConversion(saisie(UnitReqEnum.PERKG, poids = 500.0, variables = mapOf("ACT" to 2.0)))
        assertEquals(0.0373, avec.lignes.single().valeur, 1e-9)
    }

    /** Équation de croissance d'un chien : arrivé à son poids adulte, l'écart entre les deux poids est nul. */
    @Test
    fun poidsAdulte_estCeluiDeLAdulteQuelQueSoitSonPoids() {
        val ref = reference(Espece.CHIEN, "BW^0.75", "(254-135*BW/AW)*BW^0.75", calcium)
        val apercu = ref.apercuConversion(saisie(UnitReqEnum.PERMS))
        assertEquals(0.119, apercu.lignes.single().valeur, 1e-9)
        assertFalse(apercu.dependDuPoids)
    }

    @Test
    fun arrondiEtTexte_quatreChiffresSansExposant() {
        val arrondis = listOf(0.056818, 208.44, 11363.6, 0.0).map { arrondirSignificatif(it) }
        assertEquals(listOf(0.05682, 208.4, 11360.0, 0.0), arrondis)
        val textes = listOf(0.0004545, 12000.0, 2.5).map { texteSeuil(it).replace(',', '.') }
        assertEquals(listOf("0.0004545", "12000", "2.5"), textes)
    }
}
