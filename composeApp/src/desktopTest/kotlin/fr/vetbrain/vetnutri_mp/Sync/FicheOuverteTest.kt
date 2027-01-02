package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.WeightDate
import fr.vetbrain.vetnutri_mp.DataBase.JournalReceptions
import fr.vetbrain.vetnutri_mp.Repository.AnimalRepositorySynchronise
import fr.vetbrain.vetnutri_mp.Repository.ConsultationRepositorySynchronise
import fr.vetbrain.vetnutri_mp.RoomRepositories
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate

/**
 * Fiche restée à l'écran pendant que la synchronisation la change : son enregistrement n'efface pas
 * ce qui a été fait ailleurs.
 */
class FicheOuverteTest {

    private val serveur = FauxServeur()
    private val appareils = Appareils(serveur)

    /** Poste qui lit et enregistre par les dépôts de l'application. */
    private class Poste(private val appareil: Appareil) {
        val base = appareil.base
        private val depots = RoomRepositories(base.db)
        val animaux = AnimalRepositorySynchronise(depots.animalRepository, base.store, base.db.receptions)
        val consultations =
            ConsultationRepositorySynchronise(depots.consultationRepository, base.store, base.db.receptions)

        suspend fun associer() = appareil.associerEtEnvoyer()
        suspend fun synchroniser() = appareil.synchroniser()
        suspend fun animal(): AnimalEv = assertNotNull(animaux.getAnimalById("an-1"))
        suspend fun consultation(id: String = "co-1"): ConsultationEv =
            assertNotNull(consultations.getConsultationById(id))
        suspend fun conflits() = base.store.conflits()
        suspend fun verifierRienEnAttente() = appareil.verifierRienEnAttente()
    }

    @AfterTest
    fun fermer() = appareils.close()

    private suspend fun deuxPostes(): Pair<Poste, Poste> {
        val a = Poste(appareils.nouveau())
        for (nom in listOf("Croquettes", "Huile", "Riz")) a.base.aliment(nom.lowercase(), nom)
        a.base.animalAvecRation("an-1", "co-1", "ra-1", "croquettes")
        // Lignes telles que l'application les écrit.
        a.consultations.saveConsultation(a.consultation())
        a.animaux.updateAnimal(a.animal())
        a.associer()
        return a to Poste(appareils.nouveau()).also { it.associer() }
    }

    /** Le poste reçoit ce que [autre] vient d'enregistrer. */
    private suspend fun Poste.recevoirDe(autre: Poste) {
        autre.synchroniser()
        synchroniser()
    }

    private suspend fun animalSupprimeAilleurs(a: Poste, b: Poste) {
        a.animaux.deleteAnimal(a.animal())
        b.recevoirDe(a)
    }

    private suspend fun converger(a: Poste, b: Poste) = repeat(2) {
        a.recevoirDe(b)
    }

    private fun Ration.quantites() = alimentMutableList.associate { it.refAlimUnif.orEmpty() to it.quantite }

    /** La consultation, [quantite] grammes d'[aliment] dans sa ration « ra-1 ». */
    private fun ConsultationEv.avec(aliment: String, quantite: Double) = copy(rations = rations.map { ration ->
        if (ration.uuid != "ra-1") return@map ration
        val (lignes, autres) = ration.alimentMutableList.partition { it.refAlimUnif == aliment }
        val ligne = lignes.firstOrNull()?.copy(quantite = quantite)
            ?: AlimentRation(refAlimUnif = aliment, refRation = ration.uuid, quantite = quantite)
        ration.copy(alimentMutableList = (autres + ligne).toMutableList())
    }.toMutableList())

    /** Rien reçu : l'enregistrement est celui d'avant, sans fusion ni conflit. */
    @Test
    fun sansReceptionLEnregistrementEstDirect() = runBlocking<Unit> {
        val (_, b) = deuxPostes()
        val ouverte = b.consultation()
        assertNotNull(ouverte.ouverture)
        // La seconde saisie revient à la valeur d'avant.
        for (observation in listOf("vu", "")) {
            assertFalse(b.consultations.enregistrerConsultation(ouverte.copy(observation = observation)))
        }
        assertEquals("", b.consultation().observation)
        assertTrue(b.conflits().isEmpty())
    }

    /** Une réception qui ne concerne pas la fiche ne change rien à son enregistrement. */
    @Test
    fun receptionDUneAutreFiche() = runBlocking<Unit> {
        val (a, b) = deuxPostes()
        val ouverte = b.consultation()
        val animal = b.animal()
        a.base.animalAvecRation("an-2", "co-2", "ra-2", "riz")
        b.recevoirDe(a)
        assertFalse(b.animaux.modifieAilleurs(animal))
        assertFalse(b.consultations.enregistrerConsultation(ouverte.copy(observation = "vu")))
        assertEquals("vu", b.consultation().observation)
    }

    @Test
    fun champsDifferentsReunis() = runBlocking<Unit> {
        val (a, b) = deuxPostes()
        val ouverte = b.consultation()
        val animal = b.animal()
        assertFalse(b.animaux.modifieAilleurs(animal))
        a.consultations.saveConsultation(a.consultation().copy(cRendu = "Compte rendu de A"))
        b.recevoirDe(a)
        assertTrue(b.animaux.modifieAilleurs(animal))

        assertTrue(b.consultations.enregistrerConsultation(ouverte.copy(observation = "Vu par B")))
        val relue = b.consultation()
        assertEquals("Compte rendu de A", relue.cRendu)
        assertEquals("Vu par B", relue.observation)
        assertTrue(b.conflits().isEmpty())
        assertFalse(b.animaux.modifieAilleurs(b.animal()))

        a.recevoirDe(b)
        assertEquals("Vu par B", a.consultation().observation)
        assertEquals("Compte rendu de A", a.consultation().cRendu)
    }

    /** L'écran n'a pas encore relu la fiche : une seconde saisie part de la première, pas de l'ouverture. */
    @Test
    fun retourEnArriereApresUneFusion() = runBlocking<Unit> {
        val (a, b) = deuxPostes()
        val ouverte = b.consultation()
        a.consultations.saveConsultation(a.consultation().copy(cRendu = "A"))
        b.recevoirDe(a)
        b.consultations.enregistrerConsultation(ouverte.copy(observation = "essai"))
        b.consultations.enregistrerConsultation(ouverte.copy(observation = ""))
        assertEquals("", b.consultation().observation)
        assertEquals("A", b.consultation().cRendu)
    }

    @Test
    fun memeChampModifieDesDeuxCotesEstATrancher() = runBlocking<Unit> {
        val (a, b) = deuxPostes()
        val ouverte = b.consultation()
        a.consultations.saveConsultation(a.consultation().copy(observation = "De A"))
        b.recevoirDe(a)
        assertTrue(b.consultations.enregistrerConsultation(ouverte.copy(observation = "De B")))
        assertEquals("De A", b.consultation().observation)
        val conflit = b.conflits().single()
        assertEquals(TypeConflit.MODIFICATION, conflit.type)
        assertEquals("CONSULTATIONS", conflit.table)
        assertEquals(1, conflit.champs.size)
        assertEquals("Dr Test", conflit.auteur)
        assertNotNull(conflit.dateAuteur)
        assertTrue("De B" in conflit.ligneEcartee.orEmpty())
        // Enregistrée encore une fois sans être relue : pas de second conflit.
        b.consultations.enregistrerConsultation(ouverte.copy(observation = "De B"))
        assertEquals(1, b.conflits().size)
    }

    @Test
    fun rationComposeeDesDeuxCotesEstGardeeEnDouble() = runBlocking<Unit> {
        val (a, b) = deuxPostes()
        val ouverte = b.consultation()
        a.consultations.saveConsultation(a.consultation().avec("riz", 40.0))
        b.recevoirDe(a)
        assertTrue(b.consultations.enregistrerConsultation(ouverte.avec("huile", 5.0)))

        val rations = b.consultation().rations
        assertEquals(2, rations.size)
        assertEquals(mapOf("croquettes" to 100.0, "riz" to 40.0), rations.single { it.uuid == "ra-1" }.quantites())
        val copie = rations.single { it.uuid != "ra-1" }
        assertEquals(mapOf("croquettes" to 100.0, "huile" to 5.0), copie.quantites())
        assertEquals(TypeConflit.RATION_DOUBLE, b.conflits().single().type)
        assertEquals("Dr Test", b.conflits().single().auteur)

        a.recevoirDe(b)
        assertEquals(2, a.consultation().rations.size)
        assertTrue(a.conflits().isEmpty())
    }

    /** Ration ajoutée ailleurs : l'enregistrement d'une fiche qui ne la connaît pas la garde. */
    @Test
    fun rationAjouteeAilleursEstGardee() = runBlocking<Unit> {
        val (a, b) = deuxPostes()
        val ouverte = b.consultation()
        a.consultations.saveConsultation(a.consultation().let { c ->
            val ajoutee = Ration(uuid = "ra-2", idConsult = "co-1", name = "Ajoutée", number = 2)
            c.copy(rations = (c.rations + ajoutee).toMutableList())
        })
        b.recevoirDe(a)
        b.consultations.enregistrerConsultation(ouverte.avec("huile", 5.0))
        assertEquals(setOf("ra-1", "ra-2"), b.consultation().rations.map { it.uuid }.toSet())
        val completee = b.consultation().rations.single { it.uuid == "ra-1" }
        assertEquals(mapOf("croquettes" to 100.0, "huile" to 5.0), completee.quantites())
        assertTrue(b.conflits().isEmpty())
    }

    @Test
    fun peseesDesDeuxCotes() = runBlocking<Unit> {
        val (a, b) = deuxPostes()
        val ouvert = b.animal()
        val avant = ouvert.weightHistory.size
        suspend fun peser(p: Poste, id: String, poids: Double, animal: AnimalEv): Boolean {
            val pesee = WeightDate(uuid = id, refAnimal = "an-1", date = LocalDate(2026, 5, 1), value = poids)
            return p.animaux.enregistrerAnimal(
                animal.copy(weightHistory = (animal.weightHistory + pesee).toMutableList())
            )
        }
        peser(a, "pe-a", 11.0, a.animal())
        b.recevoirDe(a)
        assertTrue(peser(b, "pe-b", 12.0, ouvert))
        assertEquals(avant + 2, b.animal().weightHistory.size)
        assertTrue(b.conflits().isEmpty())
    }

    @Test
    fun suppressionDUneConsultationModifieeAilleursEstRefusee() = runBlocking<Unit> {
        val (a, b) = deuxPostes()
        val ouverte = b.consultation()
        a.consultations.saveConsultation(a.consultation().copy(observation = "De A"))
        b.recevoirDe(a)
        b.consultations.deleteConsultation(ouverte)
        assertEquals("De A", b.consultation().observation)
        assertEquals(1, b.consultation().rations.size)
        assertEquals(TypeConflit.SUPPRESSION, b.conflits().single().type)
        // Relue, elle peut être supprimée.
        b.consultations.deleteConsultation(b.consultation())
        assertNull(b.consultations.getConsultationById("co-1"))
    }

    /** L'animal est supprimé ailleurs pendant la saisie d'une consultation : tout est remis, y compris au serveur. */
    @Test
    fun animalSupprimeAilleursPendantLaSaisie() = runBlocking<Unit> {
        val (a, b) = deuxPostes()
        val ouverte = b.consultation()
        val animal = b.animal()
        animalSupprimeAilleurs(a, b)
        assertNull(b.animaux.getAnimalById("an-1"))
        assertTrue(b.animaux.modifieAilleurs(animal))

        b.consultations.enregistrerConsultation(ouverte.copy(observation = "Saisie de B"))
        assertNotNull(b.animaux.getAnimalById("an-1"))
        assertEquals("Saisie de B", b.consultation().observation)
        assertEquals(1, b.consultation().rations.size)
        val conflit = b.conflits().single()
        assertEquals(TypeConflit.SUPPRESSION, conflit.type)
        assertEquals("ANIMALS", conflit.table)
        assertEquals("local", conflit.gardee)

        converger(a, b)
        assertEquals("Saisie de B", a.consultation().observation)
        assertEquals(1, b.conflits().size, "déjà signalée")
        b.verifierRienEnAttente()
    }

    /** L'identité est modifiée ici, l'animal supprimé ailleurs : ses consultations reviennent aussi. */
    @Test
    fun animalSupprimeAilleursEtIdentiteModifieeIci() = runBlocking<Unit> {
        val (a, b) = deuxPostes()
        val animal = b.animal()
        animalSupprimeAilleurs(a, b)
        b.animaux.enregistrerAnimal(animal.copy(ownerName = "M. Durand"))
        assertEquals("M. Durand", b.animal().ownerName)
        assertEquals(mapOf("croquettes" to 100.0), b.consultation().rations.single().quantites())
        converger(a, b)
        assertEquals(mapOf("croquettes" to 100.0), a.consultation().rations.single().quantites())
        assertEquals("M. Durand", a.animal().ownerName)
    }

    /** Consultation créée ici pour un animal supprimé ailleurs pendant la saisie. */
    @Test
    fun consultationCreeePourUnAnimalSupprimeAilleurs() = runBlocking<Unit> {
        val (a, b) = deuxPostes()
        val animal = b.animal()
        animalSupprimeAilleurs(a, b)
        // Comme la fiche animal : la nouvelle consultation part du moment où l'animal a été lu.
        b.consultations.enregistrerConsultation(
            ConsultationEv(
                uuid = "co-2", idAnim = "an-1", date = LocalDate(2026, 12, 2), observation = "Nouvelle",
                ouverture = animal.ouverture
            )
        )
        assertNotNull(b.animaux.getAnimalById("an-1"))
        assertEquals("Nouvelle", b.consultation("co-2").observation)
        converger(a, b)
        assertEquals("Nouvelle", a.consultation("co-2").observation)
        b.verifierRienEnAttente()
    }

    /** Fiche supprimée ailleurs et enregistrée ici sans rien y changer : elle reste supprimée. */
    @Test
    fun ficheSupprimeeAilleursSansSaisie() = runBlocking<Unit> {
        val (a, b) = deuxPostes()
        val ouverte = b.consultation()
        a.consultations.deleteConsultation(a.consultation())
        b.recevoirDe(a)
        assertTrue(b.consultations.enregistrerConsultation(ouverte))
        assertNull(b.consultations.getConsultationById("co-1"))
        assertTrue(b.conflits().isEmpty())
    }

    /** Journal trop court pour remonter à l'ouverture : la version reçue reste, l'autre est à trancher. */
    @Test
    fun journalIncomplet() {
        val journal = JournalReceptions(limite = 2)
        val moment = journal.jeton()
        val cle = CleLigne("CONSULTATIONS", CleSync.simple("co-1"))
        repeat(3) { journal.publier(listOf(JournalReceptions.Entree(cle, null, null, null))) }
        assertEquals(3L, journal.jeton())
        assertEquals(emptyMap(), journal.depuis(moment).base(cle, emptyMap(), TablesSynchronisees.consultations))
        assertNull(journal.depuis(journal.jeton()).base(cle, emptyMap(), TablesSynchronisees.consultations))
    }
}
