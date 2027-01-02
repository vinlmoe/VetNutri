package fr.vetbrain.vetnutri_mp.DataBase

import fr.vetbrain.vetnutri_mp.Data.NutrientQuantity
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toNutrientValueEntities
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import kotlin.test.Test
import kotlin.test.assertEquals

/** Valeurs nutritionnelles d'un aliment vers leurs lignes Room : un zéro mesuré n'est pas une valeur absente. */
class NutrientValueMapperTest {

    @Test
    fun toNutrientValueEntities_conserveValeurExpliciteZero() {
        val valeurs: Map<Nutrient, NutrientQuantity> =
            mapOf(NutrientMain.ENA to NutrientQuantity(0.0, NutrientMain.ENA.ue.label))
        val ligne = valeurs.toNutrientValueEntities("aliment-test").single()
        assertEquals(NutrientMain.ENA.label, ligne.nutrientLabel)
        assertEquals(0.0, ligne.value)
    }
}
