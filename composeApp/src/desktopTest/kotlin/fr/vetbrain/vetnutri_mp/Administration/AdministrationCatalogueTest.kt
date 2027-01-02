package fr.vetbrain.vetnutri_mp.Administration

import fr.vetbrain.vetnutri_mp.Data.NatureCellule
import fr.vetbrain.vetnutri_mp.EnLigne.CodecsEnLigne
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Utils.lireJson
import fr.vetbrain.vetnutri_mp.Utils.objets
import fr.vetbrain.vetnutri_mp.View.cleLisible
import fr.vetbrain.vetnutri_mp.View.valeurLisible
import fr.vetbrain.vetnutri_mp.ViewModel.AdministrationSiteViewModel
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Administration : revue des propositions, correction des fiches partagées et publication du catalogue. */
class AdministrationCatalogueTest {

    private val api = FauxServeurAdministration()

    @BeforeTest
    fun francais() = LocalizationManager.initialize("fr")

    private suspend fun AdministrationSiteViewModel.ouvrirLaProposition() =
        ouvrirProposition(ecran.value.propositions.single()).join()

    private fun JsonElement?.nombre() = assertNotNull(this).jsonPrimitive.double

    /** Lignes de [table] dans la fiche envoyée. */
    private fun JsonObject.lignes(table: String) =
        getValue("content").jsonObject.getValue("rows").jsonObject.objets(table)

    @Test
    fun propositionCompareeAccepteePuisPubliee() = runBlocking {
        val vm = api.ecranAdministrationCharge()
        vm.ouvrirLaProposition()
        val comparaison = assertNotNull(vm.ecran.value.comparaison)
        assertEquals(1, comparaison.summary.changed)
        val ligne = comparaison.tables.single().rows.first()
        assertEquals("changed", ligne.status)
        assertEquals(20.0, ligne.columns.single().deltaPercent)

        vm.accepter("Merci").join()
        assertNull(vm.ecran.value.comparaison)
        val envoi = api.envoi("/accept")
        assertEquals(3, envoi["rowVersion"]?.jsonPrimitive?.int, "la décision porte la version relue")
        assertEquals("Merci", envoi.texte("response"))
        assertEquals(1, vm.ecran.value.changements.size)
        assertTrue(vm.ecran.value.propositions.isEmpty(), "la proposition acceptée quitte la file en attente")

        // Sans notes, pas de publication
        vm.publier(" ").join()
        assertEquals(1, vm.ecran.value.changements.size)
        vm.publier("Mise à jour de décembre").join()
        assertTrue(vm.ecran.value.changements.isEmpty())
        assertTrue("8" in vm.ecran.value.message.orEmpty(), vm.ecran.value.message)
    }

    @Test
    fun propositionRevueCaseParCaseAccepteeAvecRetouche() = runBlocking {
        val vm = api.ecranAdministrationCharge()
        vm.ouvrirLaProposition()
        val revue = assertNotNull(vm.ecran.value.revue, "la fiche proposée est lue en entier")
        assertEquals(2, revue.changees.size)
        val marque = revue.cellules.single { it.table == "FOOD" && it.colonne == "brand" }
        assertFalse(marque.changee, "colonnes inchangées montrées")
        val calcium = revue.changees.single { it.nature == NatureCellule.MODIFIEE }
        assertEquals(1.0, calcium.avant.nombre())
        assertEquals(1.2, calcium.apres.nombre())
        val zinc = revue.changees.single { it.nature == NatureCellule.AJOUTEE }

        // Tout écarté : rien à accepter, rien ne part
        vm.retenirTout(false)
        vm.accepter("").join()
        assertNotNull(vm.ecran.value.erreur)
        assertNotNull(vm.ecran.value.comparaison, "la revue reste ouverte")
        assertFalse(api.aRecu("/accept"))

        // Calcium retenu et retouché, zinc écarté : la fiche décidée part avec l'acceptation
        vm.retenirTout(true)
        vm.retenir(zinc, false)
        vm.retoucher(calcium, JsonPrimitive(1.15))
        vm.accepter("Zinc non retenu").join()
        assertNull(vm.ecran.value.comparaison)
        assertNull(vm.ecran.value.revue)
        val envoi = api.envoi("/accept")
        assertEquals("f-1", envoi.getValue("content").jsonObject.texte("rowId"))
        val valeurs = envoi.lignes("NUTRIENT_VALUES")
        assertEquals(listOf("Calcium", "Phosphore"), valeurs.map { it.texte("nutrientLabel") })
        assertEquals(1.15, valeurs.first()["value"].nombre())
        assertEquals("Croquettes test", envoi.lignes("FOOD").single().texte("nameDef"))
    }

    @Test
    fun uneFichePartageeSeCorrigeSansProposition() = runBlocking<Unit> {
        val vm = api.ecranAdministrationCharge()
        vm.chercherFiches("FOOD", " croquettes ").join()
        assertTrue("q=croquettes&" in api.appels.last().chemin)
        val trouvee = vm.ecran.value.fichesPartagees!!.fiches.single()
        assertTrue(vm.ecran.value.fichesPartagees!!.more)

        vm.ouvrirFiche(trouvee).join()
        val fiche = assertNotNull(vm.ecran.value.ficheOuverte)
        assertFalse(fiche.modifiee)
        val calcium = fiche.revue.cellules.single { it.table == "NUTRIENT_VALUES" }
        val marque = fiche.revue.cellules.single { it.colonne == "brand" }
        val espece = fiche.revue.cellules.single { it.table == "ESPECES_ALIMENTS" }
        assertFalse(espece.retouchable, "une ligne sans valeur ne se corrige pas")
        val version = fiche.revue.cellules.single { it.colonne == "version" }
        assertFalse(version.retouchable, "la version est posée par le serveur")

        // Rien de corrigé : rien ne part. La valeur d'origine annule une correction.
        vm.enregistrerFiche().join()
        assertNotNull(vm.ecran.value.erreur)
        vm.corrigerFiche(calcium, JsonPrimitive(2.0))
        vm.corrigerFiche(calcium, JsonPrimitive(1.2))
        assertFalse(vm.ecran.value.ficheOuverte!!.modifiee)
        assertEquals(0, api.changements)

        vm.corrigerFiche(calcium, JsonPrimitive(1.35))
        vm.corrigerFiche(marque, JsonPrimitive("Marque"))
        assertEquals(2, fiche.revue.retouchees(vm.ecran.value.ficheOuverte!!.decisions))
        vm.enregistrerFiche().join()
        assertNull(vm.ecran.value.erreur)
        assertNull(vm.ecran.value.ficheOuverte)
        val envoi = api.envoi("/new-version")
        assertEquals(1.35, envoi.lignes("NUTRIENT_VALUES").single()["value"].nombre())
        assertEquals("Marque", envoi.lignes("FOOD").single().texte("brand"))
        assertEquals("CHIEN", envoi.lignes("ESPECES_ALIMENTS").single().texte("espece"))
        assertEquals(1, vm.ecran.value.changements.size)
        assertTrue(vm.ecran.value.fichesPartagees!!.fiches.single().pending)

        // Déjà en attente : la fiche se lit, sans correction ni retrait
        vm.ouvrirFiche(vm.ecran.value.fichesPartagees!!.fiches.single()).join()
        vm.corrigerFiche(calcium, JsonPrimitive(9.0))
        assertFalse(vm.ecran.value.ficheOuverte!!.modifiee)
        vm.retirerFiche("").join()
        assertFalse(api.aRecu("/deprecate"))

        api.ficheEnAttente = false
        vm.ouvrirFiche(trouvee).join()
        vm.retirerFiche(" Plus vendue ").join()
        assertEquals("Plus vendue", api.envoi("/deprecate").texte("reason"))
    }

    @Test
    fun valeurSaisieAuTypeDeLaColonne() {
        val valeurs = CodecsEnLigne.NUTRIENT_VALUES
        assertEquals(1.5, valeurs.saisie("value", " 1,5 ").nombre())
        assertNull(valeurs.saisie("value", "beaucoup"))
        assertNull(valeurs.saisie("value", ""), "une valeur obligatoire ne se vide pas")
        val aliment = CodecsEnLigne.FOOD
        assertEquals(JsonPrimitive("12"), aliment.saisie("brand", "12"), "un texte reste un texte")
        assertNull(aliment.saisie("inconnue", "x"))
    }

    @Test
    fun propositionAccepteeTelleQuellePartSansContenu() = runBlocking {
        val vm = api.ecranAdministrationCharge()
        vm.ouvrirLaProposition()
        assertNotNull(vm.ecran.value.revue)
        vm.accepter("Merci").join()
        val envoi = api.envoi("/accept")
        assertNull(envoi["content"], "aucune retouche : la proposition est acceptée telle quelle")

        // Contenu illisible : la proposition se décide d'un bloc sur la comparaison
        api.statutProposition = "pending"
        api.contenuLisible = false
        vm.charger().join()
        vm.ouvrirLaProposition()
        assertNotNull(vm.ecran.value.comparaison)
        assertNull(vm.ecran.value.revue)
        vm.accepter("").join()
        assertNull(vm.ecran.value.comparaison)
        assertEquals("accepted", api.statutProposition)
    }

    @Test
    fun propositionModifieeParLAuteurEstRelueSansDecision() = runBlocking {
        val vm = api.ecranAdministrationCharge()
        vm.ouvrirLaProposition()
        // L'auteur modifie sa proposition entre-temps
        api.versionProposition = 4

        vm.refuserProposition("Valeurs incohérentes").join()
        assertEquals("pending", api.statutProposition, "rien n'est décidé")
        assertEquals(4, vm.ecran.value.comparaison?.proposal?.rowVersion, "la proposition est relue")
        assertNotNull(vm.ecran.value.erreur)

        vm.refuserProposition("Valeurs incohérentes").join()
        assertEquals("refused", api.statutProposition)
        assertNull(vm.ecran.value.comparaison)
    }

    @Test
    fun refusEtComplementExigentUneReponse() = runBlocking {
        val vm = api.ecranAdministrationCharge()
        vm.ouvrirLaProposition()
        vm.refuserProposition("").join()
        vm.demanderComplement("  ").join()
        assertEquals("pending", api.statutProposition)
        vm.demanderComplement("Quelle est la source ?").join()
        assertEquals("needs_info", api.statutProposition)
    }

    @Test
    fun changementEnAttenteAnnuleRemetLaPropositionEnAttente() = runBlocking {
        val vm = api.ecranAdministrationCharge()
        vm.ouvrirLaProposition()
        vm.accepter("").join()
        assertNull(api.envoi("/accept")["response"])

        vm.annulerChangement(vm.ecran.value.changements.single()).join()
        assertEquals("DELETE", api.appels.last { it.chemin.startsWith("/admin/catalog/pending/") }.methode)
        assertTrue(vm.ecran.value.changements.isEmpty())
        assertEquals(1, vm.ecran.value.propositions.size)
    }

    @Test
    fun valeursDUneComparaisonLisibles() {
        assertEquals("—", valeurLisible(null))
        assertEquals("—", valeurLisible(JsonNull))
        assertEquals("Croquettes", valeurLisible(JsonPrimitive("Croquettes")))
        assertEquals("1.2", valeurLisible(JsonPrimitive(1.2)))
        assertEquals("nutrientId = CA", cleLisible(lireJson("""{"nutrientId": "CA"}""")))
    }
}
