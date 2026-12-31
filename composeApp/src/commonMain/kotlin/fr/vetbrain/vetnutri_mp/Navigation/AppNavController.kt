package fr.vetbrain.vetnutri_mp.Navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.View.SettingsComponents.OngletParametres
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel

/** Écran affiché, et ce que chaque écran transmet au suivant. */
internal class AppNavController {
    var screen by mutableStateOf<Screen>(Screen.List)

    /** Aliment ouvert dans son éditeur ; null : un nouveau. */
    var selectedFoodUuid by mutableStateOf<String?>(null)
        private set

    /** Change à chaque ouverture de l'éditeur d'aliment : deux nouveaux aliments de suite ont chacun leur fiche. */
    var ouvertureAliment by mutableStateOf(0)
        private set

    // null : la fiche ouverte est nouvelle
    var selectedReferenceEvId by mutableStateOf<String?>(null)
    var selectedConseilId by mutableStateOf<String?>(null)

    var selectedCalculationTab by mutableStateOf(0)
    var selectedSpecies by mutableStateOf<Espece?>(null)

    /** Écran de retour de la fiche animal (liste, cas, ou notation). */
    var detailReturnScreen by mutableStateOf<Screen>(Screen.List)

    /** Onglet où s'ouvre Paramètres la prochaine fois. */
    var ongletParametres by mutableStateOf(OngletParametres.INTERFACE)

    /** Écran d'où Paramètres a été ouvert : son bouton Retour y ramène. */
    var retourParametres by mutableStateOf<Screen>(Screen.List)

    fun navigate(target: Screen) { screen = target }

    /** Ouvre Paramètres depuis l'écran affiché (les sous-écrans de Paramètres y reviennent par [navigate]). */
    fun ouvrirParametres() {
        if (screen != Screen.Settings) retourParametres = screen
        screen = Screen.Settings
    }

    /** Ouvre l'éditeur sur l'aliment [uuid], ou sur un nouveau s'il est null. */
    fun ouvrirAliment(uuid: String?) {
        selectedFoodUuid = uuid
        ouvertureAliment++
        screen = Screen.FoodEdit
    }

    /** Ouvre la fiche modifiable d'[animal] ; son bouton Retour ramène à la liste. */
    fun ouvrirFiche(animal: AnimalEv, fiche: AnimalDetailViewModel) {
        detailReturnScreen = Screen.List
        fiche.setAnimal(animal, lectureSeule = false)
        screen = Screen.Detail
    }
}
