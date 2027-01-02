package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.avecEspeceDuTroupeau
import fr.vetbrain.vetnutri_mp.Data.manques
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Sex
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.AnimalRepository
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.lireDate
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Formulaire de création d'un animal ou d'un troupeau. */
class CreateAnimalViewModel(private val animalRepository: AnimalRepository) : ViewModel() {
    private val _animal = MutableStateFlow(nouvelAnimal())
    val animal: StateFlow<AnimalEv> = _animal.asStateFlow()

    private val _texteDateNaissance = MutableStateFlow("")
    /** Date de naissance telle que tapée (facultative : vide pour un nouvel animal). */
    val texteDateNaissance: StateFlow<String> = _texteDateNaissance.asStateFlow()

    private val _dateInvalide = MutableStateFlow(false)
    val dateInvalide: StateFlow<Boolean> = _dateInvalide.asStateFlow()

    private val _nomManquant = MutableStateFlow(false)
    /** Enregistrement refusé faute de nom ; redevient faux dès qu'un nom est saisi. */
    val nomManquant: StateFlow<Boolean> = _nomManquant.asStateFlow()

    private val _groupesIncomplets = MutableStateFlow(false)
    /** Enregistrement refusé : l'espèce ou le poids d'un groupe du troupeau manque. */
    val groupesIncomplets: StateFlow<Boolean> = _groupesIncomplets.asStateFlow()

    private val _saveSuccess = MutableStateFlow(false)
    val saveSuccess: StateFlow<Boolean> = _saveSuccess.asStateFlow()

    /** Reprend la saisie en cours ; l'erreur « nom manquant » disparaît dès qu'un nom est tapé. */
    fun updateAnimal(animal: AnimalEv) {
        _animal.value = animal
        if (animal.nom.isNotBlank()) _nomManquant.value = false
    }

    /** Date tapée : un texte illisible ne garde pas l'ancienne date et bloque l'enregistrement. */
    fun saisirDateNaissance(texte: String) {
        val date = lireDate(texte)
        _texteDateNaissance.value = texte
        _dateInvalide.value = date == null && texte.isNotBlank()
        _animal.update { it.copy(birthdate = date) }
    }

    /** Enregistre si la saisie est valide ; sinon l'erreur s'affiche sous le champ en cause. */
    fun saveAnimal() {
        val saisie = _animal.value
        _nomManquant.value = saisie.nom.isBlank()
        _groupesIncomplets.value = saisie.typesTroupeau.orEmpty().any { it.manques().isNotEmpty() }
        // Un troupeau n'a pas de champ de date : une date illisible tapée avant le choix ne bloque pas
        if (_nomManquant.value || _groupesIncomplets.value || (_dateInvalide.value && !saisie.estTroupeau)) return
        viewModelScope.launch {
            try {
                // Troupeau : la fiche garde l'espèce du premier groupe (filtres, aliments proposés)
                animalRepository.saveAnimal(_animal.value.avecEspeceDuTroupeau())
                _saveSuccess.value = true
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                // Enregistrement refusé (serveur de la version web, base) : la saisie reste à l'écran.
                UserErrors.report(e.message ?: translate("web.erreur.enregistrement"), e)
            }
        }
    }

    /** À appeler une fois l'enregistrement pris en compte par l'écran, qui sinon se refermerait encore. */
    fun resetSaveStatus() {
        _saveSuccess.value = false
    }

    /** Vide le formulaire pour un nouvel animal, erreurs comprises. */
    fun resetAnimal() {
        _animal.value = nouvelAnimal()
        _texteDateNaissance.value = ""
        _dateInvalide.value = false
        _nomManquant.value = false
        _groupesIncomplets.value = false
    }

    /** Races connues de l'espèce [specieId]. */
    suspend fun getRacesBySpecies(specieId: String): List<String> = animalRepository.getRacesBySpecies(specieId)
}

/** Espèce d'une fiche vierge, que l'utilisateur n'a pas choisie. */
internal val ESPECE_DE_DEPART = Espece.CHIEN

/** Fiche vierge : le sexe reste « non précisé » tant qu'il n'est pas choisi. */
private fun nouvelAnimal() = AnimalEv(specieId = ESPECE_DE_DEPART.label, sexId = Sex.ID_NON_PRECISE)
