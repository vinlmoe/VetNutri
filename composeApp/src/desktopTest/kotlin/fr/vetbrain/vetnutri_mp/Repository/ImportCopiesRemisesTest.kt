package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.ChoixFichePublique
import fr.vetbrain.vetnutri_mp.Data.preparerFichePublique
import fr.vetbrain.vetnutri_mp.Data.remiseDeLAnimal
import fr.vetbrain.vetnutri_mp.EnLigne.BaseEnLigne
import fr.vetbrain.vetnutri_mp.EnLigne.CatalogueEnLigne
import fr.vetbrain.vetnutri_mp.EnLigne.DaosEnLigne
import fr.vetbrain.vetnutri_mp.EnLigne.DepotsWeb
import fr.vetbrain.vetnutri_mp.EnLigne.InstantaneTexte
import fr.vetbrain.vetnutri_mp.EnLigne.MagasinEnLigne
import fr.vetbrain.vetnutri_mp.EnLigne.TransportEspace
import fr.vetbrain.vetnutri_mp.EnLigne.TransportMemoire
import fr.vetbrain.vetnutri_mp.Examens.CopieRemise
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Modules.BaseDocuments
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.ChangementEnvoye
import fr.vetbrain.vetnutri_mp.Sync.ReponseEnvoi
import fr.vetbrain.vetnutri_mp.Sync.SyncException
import fr.vetbrain.vetnutri_mp.Utils.createPreferencesStorage
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** Copies remises chargées dans l'espace en ligne de l'enseignant : par lots, sans qu'une copie refusée arrête les autres. */
class ImportCopiesRemisesTest {
    @BeforeTest
    fun francais() = LocalizationManager.initialize("fr")

    /** Espace en ligne qui compte ses envois, et refuse ceux qui contiennent [refuse]. */
    private class Serveur(private val refuse: String? = null, private val memoire: TransportMemoire = TransportMemoire()) :
        TransportEspace by memoire {
        val envois = mutableListOf<Int>()

        override suspend fun envoyer(
            espace: String, changements: List<ChangementEnvoye>, revisionDeBase: Long?
        ): ReponseEnvoi {
            envois += changements.size
            if (refuse != null && changements.any { refuse in it.row.toString() }) throw SyncException("refusé")
            return memoire.envoyer(espace, changements, revisionDeBase)
        }
    }

    private suspend fun copies(nombre: Int): List<CopieRemise> = with(RoomRepositories(BaseDocuments.base)) {
        val reglages = SettingsViewModel(
            animalRepository = animalRepository, foodRepository = foodRepository, recipeRepository = recipeRepository,
            referenceEvRepository = referenceRepository, equationRepository = equationRepository,
            biblioRefRepository = biblioRefRepository, consultationRepository = consultationRepository,
            conseilRepository = conseilRepository,
            preferencesRepository = PreferencesRepository(createPreferencesStorage())
        )
        val rex = assertNotNull(animalRepository.getAnimalById("ex-rex"))
        val contenu = preparerFichePublique(
            reglages.exportAnimalJson(rex), ChoixFichePublique(avecCorrige = false, avecRationActuelle = true)
        )
        List(nombre) {
            CopieRemise(
                id = "00000000-0000-4000-8000-%012d".format(it), studentUserId = "", attempt = 1, copy = contenu,
                withoutAccount = true, studentNumber = "E-$it"
            )
        }
    }

    /** Importe [copies] ; rend les dépôts, et les copies en échec. */
    private suspend fun importer(serveur: Serveur, copies: List<CopieRemise>): Pair<DepotsWeb, List<String>> {
        val magasin = MagasinEnLigne(serveur).also { it.charger("ecole") }
        val base = BaseEnLigne(magasin, CatalogueEnLigne { InstantaneTexte("") })
        val depots = DepotsWeb(base, DaosEnLigne(base))
        val fiches = FichesRecues(depots.exportImport, depots.aliments, depots.referentiels, depots.animaux)
        val importation = ImportCopiesRemises(fiches, copies, "NUT", "EX") { false }
        val echecs = fiches.enSerie {
            copies.filter { runCatching { importation.importer(it) }.getOrNull() == null }.map { it.id }
        }
        return depots to echecs
    }

    @Test
    fun lesCopiesPartentParLots() = runBlocking {
        val serveur = Serveur()
        val copies = copies(12)
        val (depots, echecs) = importer(serveur, copies)
        assertEquals(emptyList(), echecs)
        assertTrue(serveur.envois.size < copies.size, "envois : ${serveur.envois}")
        assertTrue(serveur.envois.all { it <= 500 }, "envois : ${serveur.envois}")
        val animaux = depots.animaux.getAllAnimals()
        assertEquals(copies.map { it.id }.toSet(), animaux.map { remiseDeLAnimal(it.uuid) }.toSet())
        for (a in animaux) {
            val lues = depots.consultations.getConsultationsForAnimal(a.uuid)
            assertTrue(lues.any { c -> c.rations.any { it.alimentMutableList.isNotEmpty() } }, "ration de ${a.uuid}")
        }
    }

    @Test
    fun uneCopieRefuseeNArretePasLesAutres() = runBlocking {
        val copies = copies(6)
        val refusee = copies[2].id
        val (depots, echecs) = importer(Serveur(refuse = refusee), copies)
        assertEquals(listOf(refusee), echecs)
        assertEquals(
            copies.map { it.id }.toSet() - refusee,
            depots.animaux.getAllAnimals().map { remiseDeLAnimal(it.uuid) }.toSet()
        )
    }

    @Test
    fun uneCopieIllisibleEstSignalee() = runBlocking {
        val copies = copies(3).mapIndexed { i, c -> if (i == 0) c.copy(copy = "{") else c }
        val (depots, echecs) = importer(Serveur(), copies)
        assertEquals(listOf(copies[0].id), echecs)
        assertEquals(2, depots.animaux.getAllAnimals().size)
    }
}
