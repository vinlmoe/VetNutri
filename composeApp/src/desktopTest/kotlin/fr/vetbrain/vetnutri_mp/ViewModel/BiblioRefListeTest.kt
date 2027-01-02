package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import fr.vetbrain.vetnutri_mp.Utils.attendre
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** Liste des références bibliographiques : à jour après chaque écriture, sans quitter l'écran. */
class BiblioRefListeTest {

    private fun ref(id: String, auteur: String, annee: Int) =
        BiblioRef(uuid = id, firstAuthor = auteur, year = annee, completeRef = "$auteur $annee")

    @Test
    fun suppressionEtDuplicationVuesAussitot() = BaseDeTest().use { base ->
        val depot = RoomRepositories(base.db).biblioRefRepository
        val vm = base.suivre(BiblioRefViewModel(depot))
        runBlocking {
            depot.insertBiblioRef(ref("b", "Zeyner", 2002))
            depot.insertBiblioRef(ref("a", "Élan", 2019))
            depot.insertBiblioRef(ref("c", "Élan", 2006))
            // Première lecture : la base, jamais un cache encore vide
            assertEquals(3, depot.getAllBiblioRefs().first().size)

            val ecran = launch { vm.allBiblioRefs.collect {} }
            suspend fun attendre(vararg attendues: String) = attendre {
                vm.allBiblioRefs.value.map { "${it.firstAuthor} ${it.year}" } == attendues.toList()
            }
            attendre("Élan 2006", "Élan 2019", "Zeyner 2002")
            vm.deleteBiblioRef(ref("c", "Élan", 2006))
            attendre("Élan 2019", "Zeyner 2002")
            vm.saveBiblioRefDuplicated(ref("b", "Zeyner", 2002))
            attendre("Élan 2019", "Zeyner 2002", "Zeyner (copie) 2002")
            ecran.cancel()
        }
    }
}
