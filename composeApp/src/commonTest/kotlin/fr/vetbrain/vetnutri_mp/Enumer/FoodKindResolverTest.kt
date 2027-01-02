package fr.vetbrain.vetnutri_mp.Enumer

import kotlin.test.Test
import kotlin.test.assertEquals

/** Type d'aliment : rang enregistré et lecture d'un texte. */
class FoodKindResolverTest {

    /** La base enregistre le rang : l'ordre ne change jamais, un type s'ajoute à la fin. */
    @Test
    fun rangsEnregistresDansLaBase() {
        assertEquals(
            listOf("ALL", "COMPLET", "COMPLEMENTAIRE", "MEN", "BARF", "FOURRAGE", "MATIERE_PREMIERE"),
            FoodKind.entries.map { it.name }
        )
    }

    @Test
    fun chaqueTypeSeRelitParSonNomSonLibelleEtSonCode() {
        FoodKind.entries.filter { it != FoodKind.ALL }.forEach { type ->
            for (texte in listOf(type.name, type.label, type.coef.toString())) {
                assertEquals(type, FoodKindResolver.resoudreFoodKindBrut(texte), texte)
            }
        }
    }

    @Test
    fun fourrageEtMatierePremiereSousLeursNomsCourants() {
        assertEquals(FoodKind.FOURRAGE, FoodKindResolver.resoudreFoodKindBrut("Fourrages"))
        for (texte in listOf("Matière première", "matieres premieres", "Feed material", "raw material")) {
            assertEquals(FoodKind.MATIERE_PREMIERE, FoodKindResolver.resoudreFoodKindBrut(texte), texte)
        }
        assertEquals(FoodKind.BARF, FoodKindResolver.resoudreFoodKindBrut("raw meat"))
        assertEquals(FoodKind.MEN, FoodKindResolver.resoudreFoodKindBrut("Ménager"))
    }
}
