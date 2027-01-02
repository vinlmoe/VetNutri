package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Data.AnimalApi
import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** Anonymisation d'un export partagé par lien : la fenêtre de partage dit ce qui est retiré et ce qui reste. */
class AnonymizationUtilsTest {

    @Test
    fun export_perdLeProprietaireEtLIdentifiant() {
        val animal = AnimalApi(
            uuid = "a1", name = "Rex", isDead = false, externalId = "250268", sexId = 1, specieId = "0",
            ownerName = "Dupont", breed = "", summary = "Rex, chez Dupont", birthdate = LocalDate(2024, 5, 17)
        )
        val envelope = ApiEnvelope(version = "1", generatedAtEpochMs = 0, animals = listOf(animal))
        val texte = Json.encodeToString(ApiEnvelope.serializer(), envelope)

        val anonyme = Json.decodeFromString(ApiEnvelope.serializer(), anonymizeExportJson(texte)).animals.single()

        assertEquals("anonyme", anonyme.ownerName)
        assertEquals("anonyme", anonyme.externalId)
        assertEquals(animal, anonyme.copy(ownerName = "Dupont", externalId = "250268"), "le reste part tel quel")
    }

    @Test
    fun exportIllisible_nEstPasRenduTelQuel() {
        assertFails { anonymizeExportJson("""{"animals": "Dupont"}""") }
    }
}
