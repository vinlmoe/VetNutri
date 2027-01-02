package fr.vetbrain.vetnutri_mp.Enumer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Noms courants d'un nutriment ramenés au nutriment attendu ; [NutrientResolverTableauTest] fige tous les autres. */
class NutrientResolverTest {

    @Test
    fun nomsCourants_ramenesALEtiquetteDuNutriment() {
        val attendus = mapOf(
            "PROTEINE" to listOf("PROTEIN", "CP", "MAT", "[\"PROTEIN\"]", "  PROTEIN  "),
            "LIPIDE" to listOf("FAT", "EE"),
            "CAL" to listOf("CA", "CALCIUM"),
            "O3" to listOf("OMEGA-3", "OMEGA_3"),
            "O6" to listOf("OMEGA-6", "N6"),
            "VITA" to listOf("VITAMIN_A", "RETINOL", "VIT_A"),
            "VITD" to listOf("VITAMIN_D", "CHOLECALCIFEROL"),
            "PHOS" to listOf("PHOSPHORUS", "P"),
            "ZN" to listOf("ZINC", "ZN"),
            "DM" to listOf("MS", "DRY_MATTER")
        )
        for ((etiquette, noms) in attendus) for (nom in noms) {
            assertEquals(etiquette, NutrientResolver.normalizeLabel(nom), "« $nom »")
        }
    }

    @Test
    fun nomOuEtiquette_donneLeNutriment() {
        val attendus = mapOf<Nutrient, List<String>>(
            NutrientMain.PROTEINE to listOf("PROTEINE", "PROTEIN"),
            NutrientMacro.CAL to listOf("CALCIUM"),
            NutrientMain.LIPIDE to listOf("LIPIDE", "FAT"),
            NutrientMain.HUMIDITE to listOf("HUMIDITE", "WATER")
        )
        for ((nutriment, noms) in attendus) for (nom in noms) {
            assertEquals<Nutrient?>(nutriment, NutrientResolver.AllNutrientResolver(nom), "« $nom »")
        }
    }

    @Test
    fun nomAvecAccentsOuEspaces_donneLeNutriment() {
        val attendus = mapOf<Nutrient, List<String>>(
            NutrientMain.DM to listOf("Matière sèche", "matiere seche"),
            NutrientMain.HUMIDITE to listOf("Humidité"),
            NutrientMin.SE to listOf("Sélénium"),
            NutrientVitam.VITA to listOf("Vitamine A", "vitamine a"),
            NutrientLipid.O3 to listOf("Oméga 3")
        )
        for ((nutriment, noms) in attendus) for (nom in noms) {
            assertEquals<Nutrient?>(nutriment, NutrientResolver.AllNutrientResolver(nom), "« $nom »")
        }
    }

    @Test
    fun nomInconnu_neDonneAucunNutriment() {
        for (nom in listOf("Bénazépril", "Sélénium organique", "Stock", "维生素 A", "维生素K", "???", "")) {
            assertNull(NutrientResolver.AllNutrientResolver(nom), "« $nom »")
        }
    }

    @Test
    fun nomsChinois_ontChacunLeurEtiquette() {
        val noms = listOf("硅", "硼", "维生素_K")
        assertEquals(noms, noms.map { CustomNutrient.fromRaw(it).label })
        assertEquals("维生素K", NutrientResolver.normalizeLabel("维生素 K"))
        assertEquals("BNAZPRIL", CustomNutrient.fromRaw("Bénazépril").label)
    }

    @Test
    fun etiquetteEnregistree_donneLeNutriment() {
        assertEquals(NutrientMain.PROTEINE, NutrientResolver.resolveStoredLabel("PROTEINE"))
        assertEquals(NutrientMain.PROTEINE, NutrientResolver.resolveStoredLabel("[\"PROTEINE\"]"))
        assertEquals(NutrientMacro.CAL, NutrientResolver.resolveStoredLabel("CAL"))
    }

    @Test
    fun findNutrientByLabel_etiquetteExacteSeulement() {
        assertEquals(NutrientMacro.CAL, NutrientResolver.findNutrientByLabel("CAL"))
        assertNull(NutrientResolver.findNutrientByLabel("cal"))
        assertNull(NutrientResolver.findNutrientByLabel(NutrientAnalysis.PCa.label))
    }
}
