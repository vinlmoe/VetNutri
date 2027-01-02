package fr.vetbrain.vetnutri_mp.Utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Numéros, étiquettes et scripts de la version 2 traduits dans ceux de l'application. */
class LegacyV2MappingsTest {

    @Test
    fun nutrientTableLabels_preserveLegacyEnumOrdering() {
        assertEquals("HUMIDITE", LegacyV2Mappings.nutrientTableLabels.getValue("VALUEBASE")[0])
        assertEquals("PROTEINE", LegacyV2Mappings.nutrientTableLabels.getValue("VALUEBASE")[1])
        assertEquals("CAL", LegacyV2Mappings.nutrientTableLabels.getValue("VALUEMACRO")[0])
        assertEquals("O3", LegacyV2Mappings.nutrientTableLabels.getValue("VALUELIPID")[18])
    }

    @Test
    fun speciesMappings_convertLegacyIdsAndLabels() {
        assertEquals("DOG", LegacyV2Mappings.speciesLabels[0])
        assertEquals("CHAT", LegacyV2Mappings.speciesEnumNames[1])
        assertNull(LegacyV2Mappings.speciesEnumNames[2])
        assertEquals("CHIEN", LegacyV2Mappings.speciesEnumName("dog"))
        assertEquals("CHAT", LegacyV2Mappings.speciesEnumName(" CHAT "))
        assertNull(LegacyV2Mappings.speciesEnumName("ALL"))
        assertNull(LegacyV2Mappings.speciesEnumName("unknown"))
    }

    @Test
    fun stageAndEquationMappings_coverEveryKnownV2Ordinal() {
        assertEquals(
            listOf("ADULTE", "CROISSANCE", "LACTATION", "GESTATION", "HOSPIT"),
            (0..4).map { LegacyV2Mappings.stageLabels.getValue(it) }
        )
        assertEquals(7, LegacyV2Mappings.equationKindNames.size)
        assertEquals("COMPLEMENTARY_NUTRIENT", LegacyV2Mappings.equationKindNames[5])
    }

    @Test
    fun unitRequirementMappings_convertEveryV2Unit() {
        assertEquals(listOf(1, 0, 2, 6, 5), (0..4).map { LegacyV2Mappings.unitRequirementIds.getValue(it) })
    }

    @Test
    fun transpileScript_convertsMathFunctionsPowerAndLogicalOr() {
        val migrated = LegacyV2Mappings.transpileScript("Math.pow(BW, 0.75) + Math.exp(K) + (A | B)")

        assertEquals("pow(BW, 0.75) + exp(K) + (A + B)", migrated)
        assertEquals("BW ^ 0.75", LegacyV2Mappings.transpileScript("BW ** 0.75"))
    }

    @Test
    fun transpileScript_foldsLegacyValueAssignments() {
        val migrated = LegacyV2Mappings.transpileScript(
            """
            value = 70 * BW;
            value = value + SUPP;
            """.trimIndent()
        )

        assertEquals("70 * BW+SUPP", migrated)
    }

    @Test
    fun transpileScript_foldsLegacyConditionalAssignments() {
        val migrated = LegacyV2Mappings.transpileScript(
            """
            value = BASE;
            if (BW > 10) {
            value = value + LARGE;
            } else {
            value = value + SMALL;
            value = value + EXTRA;
            }
            """.trimIndent()
        )

        assertEquals("BASE+if(BW > 10,LARGE,SMALL+EXTRA)", migrated)
    }

    @Test
    fun transpiledExpression_canBeEvaluatedByCurrentMathParser() {
        val migrated = LegacyV2Mappings.transpileScript("Math.pow(BW, 2) + 5")
        val result = ExpressionEvaluator.evaluer(migrated, mapOf("BW" to 3.0))

        assertEquals(14.0, result)
    }

    @Test
    fun raceCodeMapper_handlesV2NamedAndZeroPaddedCodes() {
        assertEquals("Labrador", RaceCodeMapper.resolveRaceCode("DOG", "Labrador"))
        assertTrue(assertNotNull(RaceCodeMapper.resolveRaceCode("CAT", "A01")).isNotBlank())
        assertNull(RaceCodeMapper.resolveRaceCode("RAT", "A1"))
    }

    /** La liste de V2 venait d'une page web : ses titres ne sont pas des races, et les noms n'en gardent rien. */
    @Test
    fun raceCodeMapper_neGardeRienDeLaPageWeb() {
        fun noms(espece: String) = (1..503).associate { "A$it" to RaceCodeMapper.resolveRaceCode(espece, "A$it") }
        val restes = Regex("""\[|race disparue|- voir|[( )]$|^$""")
        fun abimes(espece: String) = noms(espece).filterValues { it != null && restes.containsMatchIn(it) }
        assertEquals(setOf("A167", "A179", "A215", "A247", "A289", "A327"), abimes("DOG").keys)
        assertEquals(setOf(""), abimes("DOG").values.toSet())
        assertEquals(emptyMap(), abimes("CAT"))
        assertEquals("Highland fold", RaceCodeMapper.resolveRaceCode("CAT", "A64"))
        assertEquals("Papillon", RaceCodeMapper.resolveRaceCode("DOG", "A347"))
        val titres = listOf("Portail", "Liste", "Domestication", "Société")
        assertTrue(noms("DOG").values.filterNotNull().none { nom -> nom == "Race" || titres.any { it in nom } })
    }
}
