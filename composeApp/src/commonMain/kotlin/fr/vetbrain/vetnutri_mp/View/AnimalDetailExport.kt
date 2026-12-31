package fr.vetbrain.vetnutri_mp.View

import androidx.compose.material.SnackbarDuration
import androidx.compose.material.SnackbarHostState
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnimalDetail
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Service.ShareLink
import fr.vetbrain.vetnutri_mp.Service.ShareOptions
import fr.vetbrain.vetnutri_mp.Service.createJsonShareService
import fr.vetbrain.vetnutri_mp.Sync.SynchronisationService
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.anonymizeExportJson
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.nomFichierSur
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import fr.vetbrain.vetnutri_mp.exportApiEnvelopeToFile
import kotlinx.coroutines.withContext

private const val TAG = "AnimalDetailExport"
private const val DUREE_DU_PARTAGE_H = 168

/** Nom de fichier lisible : l'identifiant saisi, le nom, puis [suite], jamais l'identifiant technique. */
internal fun nomDeFichier(animal: AnimalEv, vararg suite: String?): String =
    nomFichierSur(listOfNotNull(animal.id, animal.nom, *suite).filter { it.isNotBlank() }.joinToString("_"))

/** Nom du fichier où exporter [animal]. */
internal fun nomFichierAnimal(animal: AnimalEv): String = nomDeFichier(animal) + "_export.json"

/**
 * Sorties de la fiche affichée : l'animal, les aliments de ses rations, ses référentiels et leurs équations, en
 * fichier, en ligne ou dans un cas envoyé.
 */
internal class ExportDeFiche(
    private val viewModel: AnimalDetailViewModel,
    private val reglages: SettingsViewModel,
    private val synchronisation: SynchronisationService?
) {
    /** Export de [animal] tel qu'il est affiché. */
    suspend fun json(animal: AnimalEv): String = reglages.exportAnimalJson(animal)

    /**
     * Export pour un cas : synchronisé puis relu, pour ne pas partir sans les consultations faites ailleurs (collègue
     * de la clinique, autre poste) depuis l'ouverture. Si [afficher], la fiche affichée suit
     * ([AnimalDetailViewModel.ficheAJour]).
     */
    suspend fun jsonAJour(animal: AnimalEv, afficher: Boolean): String {
        lireOuNull(TAG, "Synchronisation avant l'envoi impossible") {
            synchronisation?.synchroniserMaintenant()?.join()
        }
        return json(viewModel.ficheAJour(afficher)?.takeIf { it.uuid == animal.uuid } ?: animal)
    }

    /** Enregistre [animal] dans un fichier choisi par l'utilisateur, et dit le résultat dans [messages]. */
    suspend fun enFichier(animal: AnimalEv, messages: SnackbarHostState) {
        val (message, duree) = try {
            val contenu = reglages.exportAnimalEnvelope(animal)
            val nom = nomFichierAnimal(animal)
            // Hors du fil de Compose : la version ordinateur ouvre elle-même son sélecteur sur le fil de Swing
            if (withContext(AppDispatchers.IO) { exportApiEnvelopeToFile(contenu, nom) })
                translate(AnimalDetail.EXPORT_SUCCESS) + nom to SnackbarDuration.Short
            else translate("commun.exportNonEnregistre") to SnackbarDuration.Long
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.e(TAG, "Export de l'animal impossible", e)
            translate(AnimalDetail.EXPORT_ERROR) + e.messageLisible() to SnackbarDuration.Long
        }
        messages.showSnackbar(message, duration = duree)
    }

    /** Dépose [animal] sur jsonbin, à la place de son dépôt précédent s'il en a un, et rend le lien à donner. */
    suspend fun enLigne(animal: AnimalEv, anonymiser: Boolean, chiffrer: Boolean): Result<ShareLink> = try {
        val complet = json(animal)
        val contenu =
            if (anonymiser) withContext(AppDispatchers.IO) { anonymizeExportJson(complet) } else complet
        // Le dépôt précédent peut n'être connu que de la base
        val enBase = reglages.reloadAnimal(animal.uuid)
        if (enBase != null && enBase.jsonbinId != animal.jsonbinId) viewModel.setAnimal(enBase)
        val fiche = enBase ?: animal
        val options = ShareOptions(
            expiresInHours = DUREE_DU_PARTAGE_H,
            binName = fiche.uuid,
            binId = fiche.jsonbinId,
            encryptJson = chiffrer
        )
        withContext(AppDispatchers.IO) { createJsonShareService().uploadJson(contenu, options) }
            .onSuccess { viewModel.updateAnimal(fiche.copy(jsonbinId = it.binId)) }
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        AppLog.e(TAG, "Partage de l'animal impossible", e)
        Result.failure(e)
    }
}
