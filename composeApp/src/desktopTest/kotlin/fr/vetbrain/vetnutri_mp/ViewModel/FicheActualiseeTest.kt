package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Repository.AnimalRepositorySynchronise
import fr.vetbrain.vetnutri_mp.Repository.ConsultationRepository
import fr.vetbrain.vetnutri_mp.Repository.ConsultationRepositorySynchronise
import fr.vetbrain.vetnutri_mp.Repository.PreferencesRepository
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import fr.vetbrain.vetnutri_mp.Sync.FauxServeur
import fr.vetbrain.vetnutri_mp.Sync.MemoireSessionStore
import fr.vetbrain.vetnutri_mp.Sync.SyncApiClient
import fr.vetbrain.vetnutri_mp.Sync.SyncEngine
import fr.vetbrain.vetnutri_mp.Utils.PreferencesStorage
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Fiche animal affichée pendant qu'une synchronisation la change, ou que son enregistrement échoue. */
@OptIn(ExperimentalTestApi::class)
class FicheActualiseeTest {
    private val serveur = FauxServeur()
    private val base = BaseDeTest()
    private val dossier = createTempDirectory("vetnutri-fiche-actualisee").toFile()
    private val api = SyncApiClient(serveur.client(), "http://127.0.0.1:8080", MemoireSessionStore())
    private val moteur = SyncEngine(base.store, api, dossier.path)

    /** Écritures refusées (réseau coupé, disque plein). */
    @Volatile
    private var enPanne = false

    @AfterTest
    fun fermer() {
        UserErrors.dismiss()
        base.close()
        dossier.deleteRecursively()
    }

    private fun fiche(essai: DesktopComposeUiTest.(AnimalDetailViewModel) -> Unit) {
        val depots = RoomRepositories(base.db)
        val animaux = AnimalRepositorySynchronise(depots.animalRepository, base.store, base.db.receptions)
        val consultations =
            ConsultationRepositorySynchronise(depots.consultationRepository, base.store, base.db.receptions)
        val fragile = object : ConsultationRepository by consultations {
            override suspend fun enregistrerConsultation(consultation: ConsultationEv): Boolean {
                check(!enPanne) { "Serveur injoignable" }
                return consultations.enregistrerConsultation(consultation)
            }
        }
        val animal = runBlocking {
            base.aliment("croquettes", "Croquettes")
            base.animalAvecRation("an-1", "co-1", "ra-1", "croquettes")
            consultations.saveConsultation(assertNotNull(consultations.getConsultationById("co-1")))
            api.connecter("veto@test.invalid", "secret")
            base.store.modifierEtat {
                it.copy(serverUrl = api.baseUrl, workspaceId = serveur.espace, trackingEnabled = true)
            }
            moteur.envoiInitial()
            assertNotNull(animaux.getAnimalById("an-1"))
        }
        val vm = base.suivre(
            AnimalDetailViewModel(
                fragile, animaux, depots.referenceRepository,
                PreferencesRepository(PreferencesStorage()), depots.foodRepository, depots.equationRepository
            )
        )
        runDesktopComposeUiTest(400, 400) {
            setContent { }
            vm.setAnimal(animal, lectureSeule = false)
            waitUntil(timeoutMillis = 20_000) {
                vm.selectedConsultation.value?.uuid == "co-1" && vm.selectedRation.value?.uuid == "ra-1"
            }
            essai(vm)
        }
    }

    private fun affichee(vm: AnimalDetailViewModel) = assertNotNull(vm.selectedConsultation.value)

    private fun ligne(vm: AnimalDetailViewModel) = assertNotNull(vm.selectedRation.value).alimentMutableList.single()

    /** Reçoit l'observation « Vu ailleurs », saisie sur un autre appareil. */
    private fun recevoir() = runBlocking {
        val ligne = assertNotNull(serveur.ligne("CONSULTATIONS", """["co-1"]""")).row
        serveur.ecrireDirectement(
            "CONSULTATIONS", JsonObject(ligne + ("observation" to JsonPrimitive("Vu ailleurs")))
        )
        moteur.synchroniser()
    }

    private fun DesktopComposeUiTest.attendreObservation(vm: AnimalDetailViewModel) =
        waitUntil(timeoutMillis = 20_000) { vm.selectedConsultation.value?.observation == "Vu ailleurs" }

    @Test
    fun laFicheAfficheeSuitUneReception() = fiche { vm ->
        recevoir()
        vm.actualiserApresReception()
        attendreObservation(vm)
        assertEquals("ra-1", vm.selectedRation.value?.uuid, "la ration affichée reste la même")
        assertEquals(100.0, ligne(vm).quantite)
        assertEquals("Vu ailleurs", assertNotNull(vm.animal.value).consultations.single().observation)
        assertEquals(1, assertNotNull(vm.animal.value).consultations.single().rations.size)
    }

    /** Quantité changée pendant que la fiche est relue : ni perdue, ni remise à son ancienne valeur à l'écran. */
    @Test
    fun quantiteChangeePendantLaRelecture() = fiche { vm ->
        recevoir()
        vm.updateAlimentQuantity(ligne(vm).uuid, 130.0)
        vm.actualiserApresReception()
        waitUntil(timeoutMillis = 20_000) { runBlocking { base.valeur("SELECT quantity FROM ALIMENTS") } == 130.0 }
        attendreObservation(vm)
        waitForIdle()
        assertEquals(130.0, ligne(vm).quantite)
        assertEquals(130.0, affichee(vm).rations.single().alimentMutableList.single().quantite)
    }

    @Test
    fun leFormulaireOuvertNEstPasRemplaceEtSEnregistreParFusion() = fiche { vm ->
        val ouverte = affichee(vm)
        vm.startEditingConsultation()
        vm.openFullScreenEdit()
        recevoir()
        runBlocking { vm.ficheAJour(afficher = true) }
        assertEquals("", affichee(vm).observation, "une saisie en cours n'est pas remplacée")

        vm.saveFromFullScreen(ouverte.copy(cRendu = "Compte rendu d'ici"))
        waitUntil(timeoutMillis = 20_000) { !vm.showFullScreenEdit.value }
        attendreObservation(vm)
        assertEquals("Compte rendu d'ici", affichee(vm).cRendu)
        assertTrue(runBlocking { base.store.conflits() }.isEmpty())
        assertNull(UserErrors.current.value)
    }

    @Test
    fun laSaisieResteALEcranSiLEnregistrementEchoue() = fiche { vm ->
        val ouverte = affichee(vm)
        vm.startEditingConsultation()
        vm.openFullScreenEdit()
        enPanne = true
        vm.saveFromFullScreen(ouverte.copy(cRendu = "À ne pas perdre"))
        waitUntil(timeoutMillis = 20_000) { UserErrors.current.value != null }
        waitForIdle()
        assertTrue(vm.showFullScreenEdit.value && vm.isEditingConsultation, "le formulaire reste ouvert")

        enPanne = false
        UserErrors.dismiss()
        vm.saveFromFullScreen(ouverte.copy(cRendu = "À ne pas perdre"))
        waitUntil(timeoutMillis = 20_000) { !vm.showFullScreenEdit.value }
        assertFalse(vm.isEditingConsultation)
        assertEquals("À ne pas perdre", runBlocking { base.valeur("SELECT cRendu FROM CONSULTATIONS") })
    }
}
