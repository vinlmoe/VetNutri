package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.MainNutrientEnum
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.Csv
import fr.vetbrain.vetnutri_mp.Utils.NutrientUtils
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Cellule du tableau : un seuil d'un référentiel. Désignée par le nutriment lui-même, pas par son
 * libellé : chlore et choline partagent « CHL ».
 */
data class CelluleSeuil(val refUuid: String, val nutrient: Nutrient, val level: Reflevel)

/** Deux seuils d'un nutriment se contredisent dans ce référentiel. */
data class ConsistencyError(val refUuid: String, val nutrient: Nutrient)

/** Catégories de nutriments du tableau, dans l'ordre des onglets et des lignes du CSV. */
val BULK_EDITABLE_CATEGORIES =
        listOf(
                MainNutrientEnum.MACRO,
                MainNutrientEnum.MIN,
                MainNutrientEnum.VITAM,
                MainNutrientEnum.LIPID,
                MainNutrientEnum.AMA,
                MainNutrientEnum.OTHER,
                MainNutrientEnum.ANA,
                MainNutrientEnum.BASE
        )

/** Couples de seuils dont le premier ne doit pas dépasser le second. */
private val SEUILS_ORDONNES =
        listOf(
                Reflevel.MIN to Reflevel.MAX,
                Reflevel.MIN to Reflevel.OPTIMIN,
                Reflevel.OPTIMIN to Reflevel.OPTIMAX,
                Reflevel.OPTIMAX to Reflevel.MAX
        )

/** Édition des seuils de plusieurs référentiels côte à côte ; rien n'est écrit avant [saveAll]. */
class BulkReferenceEditorViewModel(
        private val referenceEvRepository: ReferenceEvRepositoryInterface
) : ViewModel(porteeViewModel()) {
    private val _references = MutableStateFlow<List<ReferenceEv>>(emptyList())
    val references: StateFlow<List<ReferenceEv>> = _references.asStateFlow()

    private val _selectedCategory = MutableStateFlow(MainNutrientEnum.MACRO)
    val selectedCategory: StateFlow<MainNutrientEnum> = _selectedCategory.asStateFlow()

    private val _selectedLevel = MutableStateFlow(Reflevel.MIN)
    val selectedLevel: StateFlow<Reflevel> = _selectedLevel.asStateFlow()

    private val _editedValues = MutableStateFlow<Map<CelluleSeuil, String>>(emptyMap())
    /** Valeurs tapées et pas encore enregistrées. */
    val editedValues: StateFlow<Map<CelluleSeuil, String>> = _editedValues.asStateFlow()

    private val _copyVersion = MutableStateFlow(0)
    /** Change à chaque copie de colonne : les champs affichés relisent alors leur valeur. */
    val copyVersion: StateFlow<Int> = _copyVersion.asStateFlow()

    private val _consistencyErrors = MutableStateFlow<List<ConsistencyError>>(emptyList())
    val consistencyErrors: StateFlow<List<ConsistencyError>> = _consistencyErrors.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow("")
    val error: StateFlow<String> = _error.asStateFlow()

    /** Ouvre le tableau sur les référentiels [ids] ; les saisies précédentes sont oubliées. */
    fun loadReferences(ids: List<String>) = lancer("editeurReferentiels.erreurLecture") {
        _references.value = ids.mapNotNull { referenceEvRepository.getReferenceEvById(it) }
        _editedValues.value = emptyMap()
        _consistencyErrors.value = emptyList()
    }

    fun selectCategory(type: MainNutrientEnum) {
        _selectedCategory.value = type
    }

    fun selectLevel(level: Reflevel) {
        _selectedLevel.value = level
    }

    /** Note la valeur tapée pour le seuil affiché ([selectedLevel]). */
    fun updateCell(refUuid: String, nutrient: Nutrient, newValue: String) =
            _editedValues.update { it + (CelluleSeuil(refUuid, nutrient, _selectedLevel.value) to newValue) }

    /** Texte à afficher pour le seuil choisi ([selectedLevel]) ; vide s'il n'est pas fixé. */
    fun getCellValue(refUuid: String, nutrient: Nutrient): String =
            _references.value.find { it.uuid == refUuid }?.texteSeuil(nutrient, _selectedLevel.value).orEmpty()

    /** Valeur tapée, sinon celle du référentiel ; vide si le seuil n'est pas fixé. */
    private fun ReferenceEv.texteSeuil(nutrient: Nutrient, level: Reflevel): String =
            _editedValues.value[CelluleSeuil(uuid, nutrient, level)]
                    ?: obtenirNutriment(nutrient, level).takeIf { it != SEUIL_ABSENT }?.toString().orEmpty()

    /** Copie les seuils affichés (catégorie et niveau choisis) de [fromRefUuid] vers [toRefUuid]. */
    fun copyColumn(fromRefUuid: String, toRefUuid: String) {
        val level = _selectedLevel.value
        val copies = NutrientUtils.getNutrientsForCategory(_selectedCategory.value)
                .associate { CelluleSeuil(toRefUuid, it, level) to getCellValue(fromRefUuid, it) }
                .filterValues { it.isNotEmpty() }
        _editedValues.update { it + copies }
        _copyVersion.update { it + 1 }
    }

    fun clearConsistencyErrors() {
        _consistencyErrors.value = emptyList()
    }

    /** Cherche les seuils contradictoires ([SEUILS_ORDONNES]) dans toutes les catégories, saisies comprises. */
    fun validateConsistency() {
        _consistencyErrors.value = buildList {
            for (ref in _references.value) for (nutrient in nutrimentsDuTableau()) {
                val seuils = Reflevel.entries.associateWith { ref.texteSeuil(nutrient, it).enNombre() }
                for ((bas, haut) in SEUILS_ORDONNES) {
                    val valeurBasse = seuils[bas] ?: continue
                    val valeurHaute = seuils[haut] ?: continue
                    if (valeurBasse > valeurHaute) add(ConsistencyError(ref.uuid, nutrient))
                }
            }
        }
    }

    private fun nutrimentsDuTableau(): List<Nutrient> =
        BULK_EDITABLE_CATEGORIES.flatMap(NutrientUtils::getNutrientsForCategory)

    /**
     * Génère un CSV avec toutes les catégories, tous les niveaux et toutes les références.
     * Format : Catégorie;Nutriment;RefA - MIN;RefA - MAX;...;RefB - MIN;...
     */
    fun generateCsv(): String = buildString {
        val refs = _references.value
        append("Catégorie;Nutriment")
        for (ref in refs) for (level in Reflevel.entries) append(";").append(Csv.champ("${ref.nom} - ${level.name}"))
        append("\n")
        for (category in BULK_EDITABLE_CATEGORIES) for (nutrient in NutrientUtils.getNutrientsForCategory(category)) {
            append(Csv.champ(category.label)).append(";").append(Csv.champ(nutrient.label))
            for (ref in refs) for (level in Reflevel.entries) append(";").append(ref.texteSeuil(nutrient, level))
            append("\n")
        }
    }

    /**
     * Enregistre les référentiels dont une valeur a été tapée, dans l'unité qu'elle avait, puis appelle [onSaved] ; un
     * texte qui n'est pas un nombre est ignoré.
     */
    fun saveAll(onSaved: () -> Unit = {}) = lancer("editeurReferentiels.erreurEnregistrement") {
        val saisiesParReference = _editedValues.value.entries.groupBy { it.key.refUuid }
        for (reference in _references.value) {
            val saisies = saisiesParReference[reference.uuid].orEmpty()
                    .mapNotNull { (cellule, texte) -> texte.enNombre()?.let { cellule to it } }
            if (saisies.isEmpty()) continue
            for ((cellule, valeur) in saisies) {
                val ancien = reference.obtenirNutrimentRef(cellule.nutrient, cellule.level)
                reference.definirNutriment(
                        valeur,
                        cellule.nutrient,
                        cellule.level,
                        ancien?.uniteReq ?: UnitReqEnum.PERKG,
                        ancien?.biblio ?: BiblioRef(),
                        ancien?.unite ?: cellule.nutrient.ue
                )
            }
            referenceEvRepository.updateReferenceEv(reference)
        }
        onSaved()
    }

    /** Lance [action] en affichant le chargement ; un échec s'affiche avec le texte [cleErreur]. */
    private fun lancer(cleErreur: String, action: suspend () -> Unit) {
        viewModelScope.launch {
            _loading.value = true
            _error.value = ""
            try {
                action()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e("BulkReferenceEditorViewModel", cleErreur, e)
                _error.value = translate(cleErreur, e.messageLisible())
            } finally {
                _loading.value = false
            }
        }
    }

    private companion object {
        /** Valeur rendue par [ReferenceEv.obtenirNutriment] pour un seuil qui n'est pas fixé. */
        const val SEUIL_ABSENT = -1.0
    }
}
