package fr.vetbrain.vetnutri_mp

import fr.vetbrain.vetnutri_mp.ViewModel.AnimalListViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.ImportViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel

actual fun importAnimalsFromFile(viewModel: AnimalListViewModel) = importAnimalJsonFile(viewModel)

actual fun importFoodsFromFile(viewModel: SettingsViewModel) = importFoodJsonFile(viewModel)

actual fun importApiFromFile(viewModel: SettingsViewModel) = importApiJsonFile(viewModel)

actual fun importNutritionalRequirementsFromFile(viewModel: ImportViewModel) =
        viewModel.pickNutritionalRequirementsFile()
