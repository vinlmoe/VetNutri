package fr.vetbrain.vetnutri_mp.EnLigne

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.ChoixConflit
import fr.vetbrain.vetnutri_mp.Sync.ConflitSync
import fr.vetbrain.vetnutri_mp.Sync.EtatConflit
import fr.vetbrain.vetnutri_mp.Sync.FauxServeur
import fr.vetbrain.vetnutri_mp.Sync.ReseauException
import fr.vetbrain.vetnutri_mp.Sync.TypeConflit
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.attendre
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate

/**
 * Version web : fiche d'un patient modifiée ailleurs pendant qu'elle est ouverte ici. Rien n'est
 * perdu ni refusé : les saisies se réunissent, et ce qui ne se réunit pas est laissé au choix.
 */
class EnLigneFusionTest {

    private val serveur = FauxServeur()
    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())

    private inner class Page(val c: ConteneurWeb, val sync: SynchronisationEnLigne) {
        suspend fun consultation(): ConsultationEv = c.consultation("co")
        suspend fun animal(): AnimalEv = c.animal("an")
        fun conflits(): List<ConflitSync> = c.base.conflits.value[serveur.espace].orEmpty()
        suspend fun rations() = consultation().rations.associate { it.name to it.quantites() }
        suspend fun enregistrer(consultation: ConsultationEv) =
            c.consultations.enregistrerConsultation(consultation)
    }

    private suspend fun page(): Page {
        val c = serveur.page()
        return Page(c, c.synchronisation(scope, ecartReceptionsMs = 0).also { it.demarrer() })
    }

    /** Un animal, une consultation et sa ration, ouverts sur deux postes. */
    private suspend fun deuxPages(): Pair<Page, Page> {
        val a = page()
        for (nom in listOf("Croquettes", "Huile", "Riz")) {
            a.c.aliments.insertFood(AlimentEv(uuid = nom.lowercase(), nom = nom))
        }
        a.c.animaux.saveAnimal(AnimalEv(uuid = "an", nom = "Rex", ownerName = "Mme Martin"))
        val ration = Ration(uuid = "ra", idConsult = "co", name = "Ration A", number = 1)
        ration.ajouter("croquettes", 100.0)
        a.c.consultations.saveConsultation(
            ConsultationEv(
                uuid = "co", idAnim = "an", date = LocalDate(2026, 12, 1), observation = "avant",
                rations = mutableListOf(ration)
            )
        )
        return a to page()
    }

    /** Modification faite par une autre personne depuis le poste [p]. */
    private suspend fun parUneCollegue(p: Page, bloc: suspend Page.() -> Unit) {
        serveur.auteur = "u-2"
        p.c.magasin.rafraichir()
        p.bloc()
        serveur.auteur = "u-1"
    }

    private suspend fun consultationModifieeParUneCollegue(p: Page, change: (ConsultationEv) -> ConsultationEv) =
        parUneCollegue(p) { c.consultations.saveConsultation(change(consultation())) }

    private fun Ration.quantites() = alimentMutableList.associate { it.refAlimUnif.orEmpty() to it.quantite }

    private fun ConsultationEv.avec(aliment: String, quantite: Double) = copy(rations = rations.map { r ->
        val (lignes, autres) = r.alimentMutableList.partition { it.refAlimUnif == aliment }
        val ligne = lignes.firstOrNull()?.copy(quantite = quantite)
            ?: AlimentRation(uuidUnif = aliment, refAlimUnif = aliment, refRation = r.uuid, quantite = quantite)
        r.copy(alimentMutableList = (autres + ligne).toMutableList())
    }.toMutableList())

    @BeforeTest
    fun preparer() = UserErrors.dismiss()

    @AfterTest
    fun nettoyer() {
        scope.cancel()
        UserErrors.dismiss()
    }

    @Test
    fun memeChampModifieDesDeuxCotesPuisReprisParLUtilisateur() = runBlocking<Unit> {
        val (a, b) = deuxPages()
        val ouverte = b.consultation()
        consultationModifieeParUneCollegue(a) { it.copy(observation = "De la collègue", cRendu = "Compte rendu") }

        assertTrue(b.enregistrer(ouverte.copy(observation = "De moi", objectConsult = "Contrôle")))
        assertEquals("De la collègue", serveur.texte("CONSULTATIONS", "co", "observation"))
        assertEquals("Contrôle", serveur.texte("CONSULTATIONS", "co", "objectConsult"), "reste de la saisie")
        assertEquals("Compte rendu", serveur.texte("CONSULTATIONS", "co", "cRendu"))
        assertNull(UserErrors.current.value)

        val affiche = b.sync.conflitsAffiches().single()
        assertEquals("Dr Claire Petit", affiche.conflit.auteur)
        assertNotNull(affiche.conflit.dateAuteur)
        assertTrue(affiche.libelle.endsWith("· Rex"), affiche.libelle)
        assertEquals(1, b.sync.etat.value.conflitsADecider)
        val detail = b.sync.detailConflit(affiche.conflit)
        assertEquals(EtatConflit.A_TRANCHER, detail.etat)
        val difference = detail.champs.single().differences.single()
        assertEquals(translate("consultation.observation"), difference.libelle)
        assertEquals("De la collègue" to "De moi", difference.actuelle to difference.ecartee)

        // Entre-temps, le compte rendu change encore : reprendre l'observation n'y touche pas.
        consultationModifieeParUneCollegue(a) { it.copy(cRendu = "Compte rendu 2") }
        b.c.magasin.rafraichir()
        assertNull(b.sync.trancherConflit(affiche.conflit, ChoixConflit.REPRENDRE, detail.champs.single().colonnes))
        assertEquals("De moi", serveur.texte("CONSULTATIONS", "co", "observation"))
        assertEquals("Compte rendu 2", serveur.texte("CONSULTATIONS", "co", "cRendu"))
        assertEquals(0, b.sync.etat.value.conflitsADecider)
        assertTrue(a.conflits().isEmpty(), "l'autre personne n'a rien à trancher")
    }

    @Test
    fun choixDejaFaitAilleurs() = runBlocking<Unit> {
        val (a, b) = deuxPages()
        val ouverte = b.consultation()
        consultationModifieeParUneCollegue(a) { it.copy(observation = "X") }
        b.enregistrer(ouverte.copy(observation = "Y"))
        val conflit = b.conflits().single()
        consultationModifieeParUneCollegue(a) { it.copy(observation = "Y") }
        b.c.magasin.rafraichir()
        assertEquals(EtatConflit.IDENTIQUES, b.sync.detailConflit(conflit).etat)

        parUneCollegue(a) { c.consultations.deleteConsultation(consultation()) }
        b.c.magasin.rafraichir()
        assertEquals(EtatConflit.DISPARUE, b.sync.detailConflit(conflit).etat)
        assertNull(b.sync.trancherConflit(conflit, ChoixConflit.REPRENDRE, conflit.champs.toSet()))
        assertTrue(serveur.vivantes("CONSULTATIONS").isEmpty(), "une fiche supprimée n'est pas recréée")
    }

    /** Poste où la même ration, composée des deux côtés, attend un choix. */
    private suspend fun rationDouble(): Page {
        val (a, b) = deuxPages()
        val ouverte = b.consultation()
        consultationModifieeParUneCollegue(a) { it.avec("riz", 40.0) }
        assertTrue(b.enregistrer(ouverte.avec("croquettes", 80.0).avec("huile", 5.0)))
        assertEquals(mapOf("croquettes" to 100.0, "riz" to 40.0), b.rations()["Ration A"])
        assertEquals(mapOf("croquettes" to 80.0, "huile" to 5.0), b.rations()["Ration A (autre version)"])
        val conflit = b.conflits().single()
        assertEquals(TypeConflit.RATION_DOUBLE, conflit.type)
        assertEquals("Dr Claire Petit", conflit.auteur)
        val detail = b.sync.detailConflit(conflit)
        assertEquals(EtatConflit.A_TRANCHER, detail.etat)
        assertEquals(
            mapOf("Croquettes" to ("100 g" to "80 g"), "Riz" to ("40 g" to null), "Huile" to (null to "5 g")),
            detail.composition.associate { it.libelle to (it.actuelle to it.ecartee) }
        )
        return b
    }

    @Test
    fun rationDoubleGarderLaRationEnregistree() = runBlocking<Unit> {
        val b = rationDouble()
        assertNull(b.sync.trancherConflit(b.conflits().single(), ChoixConflit.GARDER, emptySet()))
        assertEquals(mapOf("Ration A" to mapOf("croquettes" to 100.0, "riz" to 40.0)), b.rations())
        assertEquals(1, serveur.vivantes("RATIONS").size)
        assertEquals(2, serveur.vivantes("ALIMENTS").size)
        assertEquals(0, b.sync.etat.value.conflitsADecider)
    }

    @Test
    fun rationDoubleGarderMaRation() = runBlocking<Unit> {
        val b = rationDouble()
        assertNull(b.sync.trancherConflit(b.conflits().single(), ChoixConflit.REPRENDRE, emptySet()))
        assertEquals(mapOf("Ration A" to mapOf("croquettes" to 80.0, "huile" to 5.0)), b.rations())
        assertEquals("ra", b.consultation().rations.single().uuid, "la ration garde son identifiant")
        assertEquals(2, serveur.vivantes("ALIMENTS").size)
    }

    @Test
    fun rationDoubleGarderLesDeux() = runBlocking<Unit> {
        val b = rationDouble()
        assertNull(b.sync.trancherConflit(b.conflits().single(), ChoixConflit.GARDER_LES_DEUX, emptySet()))
        assertEquals(2, b.rations().size)
        assertEquals(0, b.sync.etat.value.conflitsADecider)
    }

    @Test
    fun consultationSupprimeeAilleursEtModifieeIci() = runBlocking<Unit> {
        val (a, b) = deuxPages()
        val ouverte = b.consultation()
        parUneCollegue(a) { c.consultations.deleteConsultation(consultation()) }
        b.c.magasin.rafraichir()
        b.enregistrer(ouverte.copy(observation = "Saisie"))
        assertEquals("Saisie", serveur.texte("CONSULTATIONS", "co", "observation"))
        assertEquals(mapOf("Ration A" to mapOf("croquettes" to 100.0)), b.rations(), "fiche revenue avec ses rations")
        val conflit = b.conflits().single()
        assertEquals(TypeConflit.SUPPRESSION, conflit.type)
        assertFalse(conflit.aDecider)
        assertEquals(1, b.sync.etat.value.suppressionsEcartees)
        b.sync.marquerConflitsVus()
        assertEquals(0, b.sync.etat.value.suppressionsEcartees)
    }

    /** L'identité est modifiée ici, l'animal supprimé ailleurs : ses consultations reviennent aussi. */
    @Test
    fun animalSupprimeAilleursEtIdentiteModifieeIci() = runBlocking<Unit> {
        val (a, b) = deuxPages()
        val ouvert = b.animal()
        parUneCollegue(a) { c.animaux.deleteAnimal(animal()) }
        b.c.magasin.rafraichir()
        b.c.animaux.enregistrerAnimal(ouvert.copy(ownerName = "M. Durand"))
        assertEquals("M. Durand", serveur.texte("ANIMALS", "an", "ownerName"))
        assertEquals(mapOf("Ration A" to mapOf("croquettes" to 100.0)), b.rations())
        assertEquals("ANIMALS", b.conflits().single().table)
    }

    /** Nouvelle consultation d'un animal supprimé ailleurs pendant la saisie. */
    @Test
    fun consultationCreeePourUnAnimalSupprimeAilleurs() = runBlocking<Unit> {
        val (a, b) = deuxPages()
        b.animal()
        parUneCollegue(a) { c.animaux.deleteAnimal(animal()) }
        b.c.magasin.rafraichir()
        b.enregistrer(
            ConsultationEv(uuid = "co-2", idAnim = "an", date = LocalDate(2026, 12, 2), observation = "Nouvelle")
        )
        assertEquals("Rex", serveur.texte("ANIMALS", "an", "nom"))
        assertEquals("Nouvelle", serveur.texte("CONSULTATIONS", "co-2", "observation"))
        assertEquals(setOf("co", "co-2"), b.c.consultations.getConsultationsForAnimal("an").map { it.uuid }.toSet())
    }

    @Test
    fun suppressionIciDUneConsultationModifieeAilleurs() = runBlocking<Unit> {
        val (a, b) = deuxPages()
        val ouverte = b.consultation()
        consultationModifieeParUneCollegue(a) { it.copy(observation = "Ajout important") }
        b.c.magasin.rafraichir()
        b.c.consultations.deleteConsultation(ouverte)
        assertEquals("Ajout important", serveur.texte("CONSULTATIONS", "co", "observation"))
        assertEquals(TypeConflit.SUPPRESSION, b.conflits().single().type)
        // Relue, elle se supprime.
        b.c.consultations.deleteConsultation(b.consultation())
        assertTrue(serveur.vivantes("CONSULTATIONS").isEmpty())
    }

    /** L'écran garde sa version d'ouverture : revenir à l'ancienne valeur après un enregistrement est une saisie. */
    @Test
    fun retourEnArriereApresUneFusion() = runBlocking<Unit> {
        val (a, b) = deuxPages()
        val ouverte = b.consultation()
        consultationModifieeParUneCollegue(a) { it.copy(cRendu = "Compte rendu") }
        b.enregistrer(ouverte.copy(observation = "essai"))
        b.enregistrer(ouverte.copy(observation = "avant"))
        assertEquals("avant", serveur.texte("CONSULTATIONS", "co", "observation"))
        assertEquals("Compte rendu", serveur.texte("CONSULTATIONS", "co", "cRendu"))
    }

    /** L'autre écriture arrive entre la relecture et l'envoi : la page relit et réunit sans message. */
    @Test
    fun modifieeALInstantDeLEnvoi() = runBlocking<Unit> {
        val (_, b) = deuxPages()
        val ouverte = b.consultation()
        serveur.avantEnvoi = { serveur.modifierAilleurs("CONSULTATIONS", "co", "cRendu" to "À l'instant") }
        assertTrue(b.enregistrer(ouverte.copy(observation = "Saisie")))
        assertEquals("Saisie", serveur.texte("CONSULTATIONS", "co", "observation"))
        assertEquals("À l'instant", serveur.texte("CONSULTATIONS", "co", "cRendu"))
        assertNull(UserErrors.current.value)
        assertTrue(b.conflits().isEmpty())
    }

    /** Réponse perdue, puis saisie corrigée : pas de conflit avec ce que ce poste avait lui-même enregistré. */
    @Test
    fun reponsePerduePuisSaisieCorrigee() = runBlocking<Unit> {
        val (_, b) = deuxPages()
        val ouverte = b.consultation()
        serveur.perdreReponseEnvoi = true
        assertFailsWith<ReseauException> {
            b.enregistrer(ouverte.copy(observation = "essai").avec("huile", 5.0))
        }
        assertEquals("essai", serveur.texte("CONSULTATIONS", "co", "observation"), "le serveur l'avait enregistrée")
        UserErrors.dismiss()
        b.enregistrer(ouverte.copy(observation = "corrigée").avec("huile", 7.0))
        assertEquals("corrigée", serveur.texte("CONSULTATIONS", "co", "observation"))
        assertEquals(mapOf("Ration A" to mapOf("croquettes" to 100.0, "huile" to 7.0)), b.rations())
        assertTrue(b.conflits().isEmpty())
    }

    @Test
    fun receptionReguliereNeSignaleQueLesNouveautes() = runBlocking<Unit> {
        val (a, b) = deuxPages()
        val ouvert = b.animal()
        val avant = b.sync.receptions.value.numero
        b.sync.recevoirModifications()
        assertEquals(avant, b.sync.receptions.value.numero, "rien de nouveau : les écrans ne se rechargent pas")
        assertFalse(b.c.animaux.modifieAilleurs(ouvert))

        consultationModifieeParUneCollegue(a) { it.copy(observation = "Nouveau") }
        b.sync.recevoirModifications()
        // Signalée par un autre collecteur, parfois après le retour de l'appel ; les écrans observent ce flux.
        attendre("écrans prévenus") { b.sync.receptions.value.numero > avant }
        assertTrue(b.c.animaux.modifieAilleurs(ouvert))
        assertEquals("Nouveau", b.consultation().observation)
    }

    /** Rien de neuf : une seule petite demande ; sinon, seulement ce qui a changé. */
    @Test
    fun receptionReguliereNeLitQueCeQuiAChange() = runBlocking<Unit> {
        val (a, b) = deuxPages()
        b.c.catalogue.contenu()
        suspend fun demandes(): List<String> {
            val avant = serveur.requetes.size
            b.sync.recevoirModifications()
            return serveur.requetes.drop(avant).map { it.replace("/workspaces/${serveur.espace}", "") }
        }
        fun verifierAttente(minutes: Int, message: String) {
            val attente = (b.sync.prochaineReception.value - System.currentTimeMillis()) / 60_000.0
            assertTrue(attente in minutes - 0.1..minutes.toDouble(), "$message : $attente min")
        }
        val etat = "GET /sync/state"
        verifierAttente(1, "la page vient d'être lue")
        assertEquals(listOf(etat), demandes())
        verifierAttente(10, "personne d'autre")
        serveur.autrePosteActif = true
        consultationModifieeParUneCollegue(a) { it.copy(observation = "Nouveau") }
        assertEquals(listOf(etat, "GET /sync"), demandes())
        verifierAttente(1, "un autre poste est actif")
        serveur.empreinteGroupe = "fp-1"
        assertEquals(listOf(etat, "GET /catalog/visible"), demandes())

        serveur.connaitEtat = false
        val toutes = listOf(etat, "GET /sync", "GET /catalog/visible", "GET /catalog/version")
        assertEquals(toutes, demandes(), "serveur plus ancien : tout est relu")
        serveur.expirerSessions()
        b.sync.recevoirModifications()
        verifierAttente(1, "échec : nouvel essai")
    }

    /** Enregistrer sans rien changer une fiche modifiée ailleurs ne l'écrase pas et n'envoie rien. */
    @Test
    fun enregistrerSansRienChanger() = runBlocking<Unit> {
        val (a, b) = deuxPages()
        val ouverte = b.consultation()
        consultationModifieeParUneCollegue(a) { it.avec("riz", 40.0).copy(observation = "Nouveau") }
        b.c.magasin.rafraichir()
        val revision = serveur.revision
        b.enregistrer(ouverte)
        assertEquals(revision, serveur.revision)
        assertEquals(mapOf("Ration A" to mapOf("croquettes" to 100.0, "riz" to 40.0)), b.rations())
        assertTrue(b.conflits().isEmpty())
    }
}
