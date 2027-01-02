package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import fr.vetbrain.vetnutri_mp.Export.RichTextContent
import fr.vetbrain.vetnutri_mp.Export.SectionCategory
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import fr.vetbrain.vetnutri_mp.Utils.attendre
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.runBlocking

/** Un conseil désactivé reste dans la liste, où il se réactive ; les ordonnances ne le proposent pas. */
class ConseilsDesactivesTest {
    private val base = BaseDeTest()
    private val depots = RoomRepositories(base.db)
    private val conseils = depots.conseilRepository

    @AfterTest
    fun fermer() = base.close()

    private fun conseil(id: String, actif: Boolean) = HtmlSection(
        id = id, title = id, content = RichTextContent(), category = SectionCategory.CONSEIL_HYGIENE, isActive = actif
    )

    private suspend fun proposes() = conseils.getConseilsActifs().getOrThrow().map { it.id }.toSet()

    @Test
    fun conseilDesactive_montreReactivableJamaisPropose() = runBlocking<Unit> {
        listOf(conseil("eau", true), conseil("jeu", false)).forEach { conseils.saveConseil(it).getOrThrow() }
        val vm = base.suivre(ConseilsViewModel(conseils))
        suspend fun attendreListe(vararg attendus: Pair<String, Boolean>) {
            vm.loadConseils()
            attendre { vm.conseils.value.associate { it.id to it.isActive } == attendus.toMap() }
        }
        attendreListe("eau" to true, "jeu" to false)
        assertEquals(setOf("eau"), proposes())

        // Sa fiche s'ouvre et le réactive
        val ouvert = assertNotNull(vm.conseil("jeu").getOrThrow())
        vm.saveAdvice(ouvert.copy(isActive = true)).getOrThrow()
        attendreListe("eau" to true, "jeu" to true)
        assertEquals(setOf("eau", "jeu"), proposes())
    }

    @Test
    fun sauvegarde_gardeLesConseilsDesactives() = runBlocking {
        conseils.saveConseil(conseil("jeu", false)).getOrThrow()
        val sauvegarde = depots.exportImportRepository.exportAllEnvelope()
        BaseDeTest().use { autre ->
            val restaures = RoomRepositories(autre.db)
            restaures.exportImportRepository.importAll(sauvegarde).requireComplete()
            val relus = restaures.conseilRepository.getConseils().getOrThrow()
            assertEquals(listOf("jeu" to false), relus.map { it.id to it.isActive })
        }
    }
}
