package fr.vetbrain.vetnutri_mp.Recherche

import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Sync.SyncException
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Utils.apiDeTest
import fr.vetbrain.vetnutri_mp.Utils.exigerLeServeur
import fr.vetbrain.vetnutri_mp.Utils.lireJson
import fr.vetbrain.vetnutri_mp.Utils.racineDepot
import fr.vetbrain.vetnutri_mp.Utils.requis
import fr.vetbrain.vetnutri_mp.ViewModel.AccordRechercheViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.ExclusionRechercheViewModel
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject

/**
 * Recherche sur données anonymisées côté application : chemins de l'API appelés par
 * [ClientRecherche] (communs à la version web et aux applications installées), accord jamais
 * envoyé sans la case cochée, retrait, opposition par animal, fonction indisponible sans compte.
 */
class RechercheTest {

    /**
     * Faux serveur des routes /workspaces/{id}/research/… sous la version [regle] du texte ;
     * [lecture] : rôle lecture, opposition non modifiable.
     */
    private class FauxServeurRecherche(
        private val responsable: Boolean = true,
        private val regle: String = "2026-12",
        private val lecture: Boolean = false
    ) : AppelApi {
        val appels = mutableListOf<String>()
        val methodes get() = appels.map { it.substringBefore(' ') }
        var accord = false
            private set
        val exclus = mutableSetOf<String>()

        override suspend fun appelJson(methode: String, chemin: String, corps: String?): String {
            appels += "$methode $chemin"
            val prefixe = "/workspaces/ws%201/research"
            require(chemin.startsWith(prefixe)) { "chemin inattendu : $chemin" }
            val reste = chemin.removePrefix(prefixe)
            return when {
                reste == "/consent" -> {
                    if (methode == "PUT") decider(lireJson(corps))
                    etat()
                }
                reste.startsWith("/opt-outs/") -> opposer(methode, reste.removePrefix("/opt-outs/"))
                else -> error("route inconnue $methode $chemin")
            }
        }

        private fun decider(recu: JsonObject) {
            val donne = recu.requis("granted") == "true"
            if (donne && recu.texte("policyVersion") != regle) throw SyncException("409 policy_outdated")
            accord = donne
        }

        private fun opposer(methode: String, animal: String): String {
            if (methode != "GET" && lecture) throw SyncException("403 insufficient_role")
            when (methode) {
                "PUT" -> exclus += animal
                "DELETE" -> exclus -= animal
            }
            return """{"animalId":"$animal","optedOut":${animal in exclus},"decidedAt":null,"canChange":${!lecture}}"""
        }

        private fun etat() = """{"workspaceId":"ws 1","eligible":true,"canDecide":$responsable,"granted":$accord,
            "policyVersion":${if (accord) "\"$regle\"" else "null"},"currentPolicyVersion":"$regle","outdated":false,
            "decidedAt":null,"decidedByMe":true,"history":[],"champFutur":1}"""
    }

    private fun accord(api: AppelApi, versionTexte: String = VERSION_TEXTE_RECHERCHE) =
        AccordRechercheViewModel({ ClientRecherche(api, "ws 1") }, Dispatchers.Unconfined, versionTexte)

    private fun opposition(api: AppelApi, animal: String = "a1", ancienEspace: Boolean = false) =
        ExclusionRechercheViewModel(
            { ClientRecherche(api, "ws 1") }, animal, Dispatchers.Unconfined, ficheDUnAncienEspace = { ancienEspace }
        )

    @Test
    fun accordSeulementApresLaCaseCochee() = runBlocking {
        val api = FauxServeurRecherche()
        val vm = accord(api)
        vm.charger().join()
        assertEquals(true, vm.ecran.value.disponible)
        assertFalse(vm.ecran.value.accord!!.granted, "non coché par défaut")
        assertFalse(vm.ecran.value.caseCochee)

        vm.donnerAccord().join()
        assertFalse(api.accord, "aucun envoi sans la case cochée")
        assertEquals(listOf("GET /workspaces/ws%201/research/consent"), api.appels)

        vm.cocher(true)
        vm.donnerAccord().join()
        assertTrue(api.accord)
        assertTrue(vm.ecran.value.accord!!.granted)
        assertFalse(vm.ecran.value.caseCochee)
        assertNotNull(vm.ecran.value.message)

        vm.demanderRetrait()
        assertTrue(vm.ecran.value.retraitDemande)
        vm.confirmerRetrait().join()
        assertFalse(api.accord)
        assertFalse(vm.ecran.value.retraitDemande)
        assertNull(vm.ecran.value.erreur)
    }

    @Test
    fun accordReserveAuResponsable() = runBlocking {
        val api = FauxServeurRecherche(responsable = false)
        val vm = accord(api)
        vm.charger().join()
        vm.cocher(true)
        vm.donnerAccord().join()
        assertFalse(api.accord, "un rôle non responsable ne fait que lire")
    }

    /**
     * L'accord part avec la version du texte livré avec l'application, jamais avec celle que le
     * serveur vient de renvoyer ; règle plus récente : pas d'accord, message.
     */
    @Test
    fun accordPourLaVersionDuTexteAffiche() = runBlocking {
        val api = FauxServeurRecherche(regle = "2027-06")
        val vm = accord(api)
        vm.charger().join()
        assertFalse(vm.ecran.value.texteAJour, "texte de l'application (2026-12) plus ancien que la règle du serveur")
        vm.cocher(true)
        vm.donnerAccord().join()
        assertFalse(api.accord, "aucun accord pour un texte non affiché")
        assertEquals(listOf("GET /workspaces/ws%201/research/consent"), api.appels)
        assertNotNull(vm.ecran.value.erreur)
        assertFalse(vm.ecran.value.caseCochee)

        // Règle changée entre la lecture et l'envoi : la version du texte part, le serveur refuse.
        val serveur = FauxServeurRecherche(regle = "2026-12")
        val course = accord(serveur, versionTexte = "2025-01")
        course.charger().join()
        assertFalse(course.ecran.value.texteAJour)
        assertFailsWith<SyncException> { ClientRecherche(serveur, "ws 1").definirAccord(true, "2025-01") }
        assertFalse(serveur.accord)
    }

    /** La version du texte embarqué suit celle du serveur (ResearchConsents::POLICY_VERSION). */
    @Test
    fun versionDuTexteEgaleALaRegleDuServeur() {
        exigerLeServeur()
        val php = File(racineDepot, "server/src/Research/ResearchConsents.php").readText()
        assertEquals(VERSION_TEXTE_RECHERCHE, Regex("POLICY_VERSION = '([^']+)'").find(php)!!.groupValues[1])
    }

    /** Rôle lecture : case désactivée et aucune écriture envoyée. */
    @Test
    fun oppositionEnLectureSeulePourLeRoleLecture() = runBlocking {
        val api = FauxServeurRecherche(lecture = true)
        val vm = opposition(api)
        vm.charger().join()
        assertFalse(vm.ecran.value.modifiable)
        vm.definir(true).join()
        assertEquals(listOf("GET"), api.methodes, "pas de PUT refusé par le serveur")
        assertNull(vm.ecran.value.erreur)
        assertFalse(vm.ecran.value.exclu)
    }

    /** L'opposition d'une fiche d'un espace quitté est tenue par lui : rien n'est lu ni écrit dans l'espace associé. */
    @Test
    fun oppositionMasqueePourUneFicheDUnAncienEspace() = runBlocking {
        val api = FauxServeurRecherche()
        val vm = opposition(api, ancienEspace = true)
        vm.charger().join()
        assertTrue(vm.ecran.value.ancienEspace)
        vm.definir(true).join()
        assertEquals(emptyList(), api.appels)
        assertTrue(api.exclus.isEmpty())
    }

    @Test
    fun indisponibleSansCompte() = runBlocking {
        val vm = AccordRechercheViewModel({ null }, Dispatchers.Unconfined)
        vm.charger().join()
        assertEquals(false, vm.ecran.value.disponible)
        val exclusion = ExclusionRechercheViewModel({ null }, "a1", Dispatchers.Unconfined)
        exclusion.charger().join()
        assertEquals(false, exclusion.ecran.value.disponible)
    }

    @Test
    fun oppositionParAnimal() = runBlocking {
        val api = FauxServeurRecherche()
        val vm = opposition(api, "animal/1")
        vm.charger().join()
        assertFalse(vm.ecran.value.exclu)
        vm.definir(true).join()
        assertTrue(vm.ecran.value.exclu)
        assertEquals(setOf("animal%2F1"), api.exclus, "identifiant encodé dans le chemin")
        vm.definir(false).join()
        assertFalse(vm.ecran.value.exclu)
        assertEquals(listOf("GET", "PUT", "DELETE"), api.methodes)
    }

    @Test
    fun erreurMontreeSansPlanter() = runBlocking {
        val vm = opposition(apiDeTest { _, _, _ -> throw SyncException("Serveur injoignable.") })
        vm.definir(true).join()
        assertFalse(vm.ecran.value.exclu)
        assertNotNull(vm.ecran.value.erreur)
        assertFalse(vm.ecran.value.chargement)
    }
}
