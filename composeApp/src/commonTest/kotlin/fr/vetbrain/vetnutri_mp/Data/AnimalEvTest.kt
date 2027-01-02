package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Sex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Lecture de l'espèce et du sexe d'une fiche. */
class AnimalEvTest {

    @Test
    fun sexe_nonPrecise_nEnAffirmeAucun() {
        assertNull(AnimalEv(sexId = Sex.ID_NON_PRECISE).sexe())
        assertEquals(Sex.FEMELLE_ENTIERE, AnimalEv(sexId = Sex.FEMELLE_ENTIERE.id).sexe())
    }

    /** Une espèce inconnue n'est jamais prise pour un chien. */
    @Test
    fun espece_lueParEtiquetteNomOuNumero() {
        assertEquals(Espece.CHIEN, AnimalEv().getEspece(), "par défaut")
        val cas = mapOf(
            Espece.LAPIN.label to Espece.LAPIN,
            "CHAT" to Espece.CHAT,
            Espece.CHEVAL.id to Espece.CHEVAL,
            "UNKNOWN_ANIMAL_XYZ" to Espece.INCONNUE
        )
        for ((lue, attendue) in cas) assertEquals(attendue, AnimalEv(specieId = lue).getEspece(), lue)
    }
}
