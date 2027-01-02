package fr.vetbrain.vetnutri_mp.View

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import fr.vetbrain.vetnutri_mp.Repository.PreferencesRepository
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import fr.vetbrain.vetnutri_mp.Utils.PreferencesStorage
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel

/** Nombre de textes affichés égaux à [texte], ou qui le contiennent s'il n'est qu'un [extrait]. */
@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.nombreDe(texte: String, extrait: Boolean = false): Int =
    onAllNodesWithText(texte, substring = extrait, useUnmergedTree = true).fetchSemanticsNodes().size

/** Attend, 20 s au plus, que [texte] s'affiche. */
@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.attendreTexte(texte: String, extrait: Boolean = false) =
    waitUntil("« $texte » affiché", 20_000) { nombreDe(texte, extrait) > 0 }

/** Fiche d'un animal sur cette base, arrêtée avant qu'elle ne se ferme. */
fun BaseDeTest.ficheAnimal(depots: RoomRepositories): AnimalDetailViewModel = suivre(
    AnimalDetailViewModel(
        depots.consultationRepository, depots.animalRepository, depots.referenceRepository,
        PreferencesRepository(PreferencesStorage()), depots.foodRepository, depots.equationRepository
    )
)
