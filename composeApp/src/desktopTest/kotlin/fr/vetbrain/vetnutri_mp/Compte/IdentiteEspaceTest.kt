package fr.vetbrain.vetnutri_mp.Compte

import fr.vetbrain.vetnutri_mp.Export.CliniqueInfo
import fr.vetbrain.vetnutri_mp.Export.DocumentType
import fr.vetbrain.vetnutri_mp.Export.ExportData
import fr.vetbrain.vetnutri_mp.Export.HtmlDocumentBuilder
import fr.vetbrain.vetnutri_mp.Export.IdentiteDocuments
import fr.vetbrain.vetnutri_mp.Export.PractitionerInfo
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Utils.apiDeTest
import fr.vetbrain.vetnutri_mp.Utils.lireJson
import fr.vetbrain.vetnutri_mp.Utils.routeInconnue
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject

/** Coordonnées et logo d'un espace partagé : lecture, modification et en-tête des documents. */
class IdentiteEspaceTest {
    private val png = "iVBORw0KGgo="
    private val logo = "data:image/png;base64,$png"
    private val praticien =
        PractitionerInfo("Dr Petit", "12345", "1 rue perso", "26000", "Valence", "0600000000", "perso@exemple.fr")

    private suspend fun ordonnance() = HtmlDocumentBuilder.buildHtml(
        DocumentType.PRESCRIPTION, ExportData(null, null, null, practitioner = praticien)
    )

    private suspend fun compteRendu() =
        HtmlDocumentBuilder.buildHtml(DocumentType.RATION_ANALYSIS, ExportData(null, null, null))

    @AfterTest
    fun oublier() {
        IdentiteDocuments.courante = null
    }

    @Test
    fun lesCoordonneesGardentLesAutresChampsDuServeur() = runBlocking {
        var envoye: String? = null
        fun espace(ville: String) =
            """{"id": "w-1", "name": "Clinique des Tilleuls", "coordonnees": {"ville": "$ville", "siret": "123"}}"""
        val api = apiDeTest { methode, chemin, corps ->
            when {
                chemin == "/workspaces/w-1" && methode == "GET" -> espace("Valence")
                chemin == "/workspaces/w-1" -> espace("Lyon").also { envoye = corps }
                chemin == "/workspaces/w-1/logo" && methode == "GET" ->
                    """{"logo": {"mime": "image/png", "data": "$png"}}"""
                else -> routeInconnue()
            }
        }
        val client = ClientIdentiteEspace(api)
        val lue = client.identite("w-1")
        assertEquals("Valence", lue.coordonnees.ville)
        assertEquals(logo, lue.pourDocuments()?.logoDataUri)
        val modifiee = client.modifierCoordonnees("w-1", lue.coordonnees.copy(ville = " Lyon "), lue.brut)
        val coordonnees = lireJson(envoye).getValue("coordonnees").jsonObject
        assertEquals("123", coordonnees.texte("siret"), "un champ inconnu de l'application reste")
        assertEquals("Lyon", coordonnees.texte("ville"))
        assertEquals("Lyon", modifiee.coordonnees.ville)
        // Rien de renseigné : pas d'en-tête d'espace
        assertNull(IdentiteEspace("Perso", CoordonneesEspace(), null).pourDocuments())
    }

    @Test
    fun lOrdonnanceEtLeCompteRenduPortentLeLogoDeLEspaceOuvert() = runBlocking {
        IdentiteDocuments.courante = CliniqueInfo(
            "Clinique des Tilleuls", "12 avenue des Tilleuls", "69000", "Lyon", "0400000000", "", logo
        )
        val ordonnance = ordonnance()
        assertTrue(ordonnance.contains("<img src='$logo'"))
        assertTrue(ordonnance.contains("Dr Petit") && ordonnance.contains("12345"), "nom et numéro du praticien")
        assertTrue(ordonnance.contains("12 avenue des Tilleuls") && ordonnance.contains("0400000000"), "clinique")
        assertFalse(ordonnance.contains("1 rue perso"))
        assertTrue(ordonnance.contains("perso@exemple.fr"), "courriel vide pour la clinique : celui du praticien")
        val compteRendu = compteRendu()
        assertTrue(compteRendu.contains("Clinique des Tilleuls") && compteRendu.contains("<img src='data:image/png"))

        // Jamais une adresse externe ni une image d'un autre type
        for (refusee in listOf("https://exemple.fr/logo.png", "data:image/svg+xml;base64,PHN2Zz4=")) {
            IdentiteDocuments.courante = CliniqueInfo("X", "", "", "", "", "", refusee)
            for (document in listOf(ordonnance(), compteRendu())) assertFalse(document.contains("<img"), refusee)
        }
        // Sans espace : l'en-tête des préférences
        IdentiteDocuments.courante = null
        val sansEspace = ordonnance()
        assertTrue(sansEspace.contains("1 rue perso") && !sansEspace.contains("<img"))
    }
}
