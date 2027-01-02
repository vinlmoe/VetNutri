package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.MainNutrientEnum
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Nutriments cochés d'une espèce, et préférences d'office. */
class PreferencesEspeceTest {

    /** Ce qui est coché d'office, et l'unité des besoins, pour chaque espèce. */
    @Test
    fun parDefaut_nutrimentsEtUniteParEspece() {
        val communs = mapOf(
            "BASE" to listOf(0, 1, 2, 4, 6, 7),
            "MACRO" to listOf(0, 1, 2, 3),
            "MIN" to emptyList(),
            "VITAM" to listOf(0, 2, 3, 5, 10, 11, 12),
            "LIPID" to (15..20).toList(),
            "AMA" to (0..21).toList(),
            "ANA" to listOf(1, 0, 2, 3),
            "OTHER" to emptyList(),
            "INDICAT" to emptyList(),
            "INGREDIENT" to emptyList(),
            "ENERGIE" to emptyList()
        )
        assertEquals(communs, PreferencesEspece().nutrimentsSelectionnes)
        Espece.entries.forEach { espece ->
            val prefs = DefaultPreferencesConfig.getDefaultPreferencesForSpecies(espece)
            val base = communs.getValue("BASE")
            val analyses = communs.getValue("ANA")
            val attendus = when (espece) {
                Espece.CHEVAL -> communs + mapOf("BASE" to base + 10, "ANA" to analyses + listOf(10, 11))
                Espece.LAPIN -> communs + mapOf("BASE" to base + listOf(10, 13, 14, 16), "ANA" to analyses + 10)
                Espece.HERBIVORE -> communs + mapOf("ANA" to analyses + 10)
                else -> communs
            }
            assertEquals(attendus, prefs.nutrimentsSelectionnes, espece.name)
            assertEquals(attendus.keys.toList(), prefs.nutrimentsSelectionnes.keys.toList(), espece.name)
            val unite = when (espece) {
                Espece.CHEVAL -> TypeExpressionBesoin.PAR_KG
                Espece.LAPIN -> TypeExpressionBesoin.PAR_KG_MS
                else -> TypeExpressionBesoin.PAR_KCAL
            }
            assertEquals(unite, prefs.getTypeExpressionBesoinEnum(), espece.name)
            assertTrue(prefs.equationsComplementaires.isEmpty())
        }
    }

    private val vides = PreferencesEspece(nutrimentsSelectionnes = emptyMap())
    private val unEtDeux = PreferencesEspece(nutrimentsSelectionnes = mapOf("BASE" to listOf(1, 2)))

    @Test
    fun nutrimentCoche_dansSaCategorieSeulement() {
        assertTrue(unEtDeux.isNutrientSelected("BASE", 1))
        assertFalse(unEtDeux.isNutrientSelected("BASE", 99))
        assertFalse(vides.isNutrientSelected("BASE", 1))
    }

    @Test
    fun cocher_ajouteUneFoisSansModifierLOriginal() {
        val un = vides.addNutrient(MainNutrientEnum.BASE, 1)
        assertEquals(listOf(1), un.nutrimentsSelectionnes["BASE"])
        assertEquals(listOf(1), un.addNutrient(MainNutrientEnum.BASE, 1).nutrimentsSelectionnes["BASE"])
        val trois = un.addNutrient(MainNutrientEnum.BASE, 2).addNutrient(MainNutrientEnum.BASE, 3)
        assertEquals(listOf(1, 2, 3), trois.nutrimentsSelectionnes["BASE"])
        assertFalse(vides.isNutrientSelected("BASE", 1))
    }

    @Test
    fun decocher_gardeLesAutresSansModifierLOriginal() {
        val deux = unEtDeux.removeNutrient(MainNutrientEnum.BASE, 1)
        assertFalse(deux.isNutrientSelected("BASE", 1))
        assertTrue(deux.isNutrientSelected("BASE", 2))
        assertTrue(unEtDeux.isNutrientSelected("BASE", 1))
        assertEquals(vides, vides.removeNutrient(MainNutrientEnum.BASE, 1), "catégorie absente")
    }
}

/** Préférences rangées par espèce : lecture, repli sur celles d'office, mise à jour. */
class PreferencesApplicationTest {

    /** Deux espèces proches, comme la souris et le rat, partagent leurs préférences d'office mais pas leurs choix. */
    @Test
    fun preferencesParDefaut_unNutrimentCocheResteDansSonEspece() {
        Espece.valuesExcept().forEach { espece ->
            val app = PreferencesApplication.createDefault()
            val modifiees = app.updatePreferencesEspece(
                app.getPreferencesEspece(espece).addNutrient(MainNutrientEnum.MIN, 3)
            )
            Espece.valuesExcept().forEach { autre ->
                assertEquals(
                    autre == espece,
                    modifiees.getPreferencesEspece(autre).isNutrientSelected(MainNutrientEnum.MIN.name, 3),
                    "$espece → $autre"
                )
            }
        }
    }

    @Test
    fun lecture_celleDeLEspeceSinonCelleDOffice() {
        val chien = PreferencesEspece(espece = Espece.CHIEN.name)
        val app = PreferencesApplication(preferencesParEspece = mapOf(Espece.CHIEN.name to chien))
        assertEquals(chien, app.getPreferencesEspece(Espece.CHIEN))
        val sansChien = PreferencesApplication(preferencesParEspece = emptyMap())
        assertEquals(Espece.CHIEN.name, sansChien.getPreferencesEspece(Espece.CHIEN).espece)
    }

    @Test
    fun miseAJour_sansModifierLOriginal() {
        val app = PreferencesApplication(preferencesParEspece = emptyMap())
        val chat = PreferencesEspece(espece = Espece.CHAT.name)
        assertEquals(chat, app.updatePreferencesEspece(chat).getPreferencesEspece(Espece.CHAT))
        assertTrue(app.preferencesParEspece.isEmpty())
    }
}
