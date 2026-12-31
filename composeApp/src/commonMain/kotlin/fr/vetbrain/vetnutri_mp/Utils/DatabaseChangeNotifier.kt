package fr.vetbrain.vetnutri_mp.Utils

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Annonce les changements d'ensemble de la base (import, vidage, nouvelle version) à l'écran d'accueil. */
object DatabaseChangeNotifier {

    enum class ChangeType {
        FOOD_DELETED,
        FOOD_IMPORTED,
        DATABASE_VERSION_UPDATED,
        DATABASE_MIGRATION_FAILED,
        DATABASE_CORRUPTION_DETECTED
    }

    /** Changement annoncé ; [timestamp] distingue deux annonces de même nature. */
    data class DatabaseChangeEvent(val type: ChangeType, val timestamp: Long = maintenantMs())

    private val _changeEvents = MutableStateFlow<DatabaseChangeEvent?>(null)
    /** Dernier changement annoncé ; null s'il a été traité ([clearLastEvent]). */
    val changeEvents: StateFlow<DatabaseChangeEvent?> = _changeEvents.asStateFlow()

    /** Annonce un changement ; [details] et [count] (fiches touchées) vont au journal. */
    fun notifyChange(type: ChangeType, details: String? = null, count: Int? = null) {
        AppLog.d("DatabaseChangeNotifier", listOfNotNull(type, details, count).joinToString(" | "))
        _changeEvents.value = DatabaseChangeEvent(type)
    }

    /** Annonce l'import de [count] aliments. */
    fun notifyFoodImport(count: Int, source: String) =
        notifyChange(ChangeType.FOOD_IMPORTED, "Import depuis $source", count)

    /** Annonce le passage de la base, ou des données intégrées, à une nouvelle version. */
    fun notifyVersionUpdate(oldVersion: String, newVersion: String) =
        notifyChange(ChangeType.DATABASE_VERSION_UPDATED, "Mise à jour de $oldVersion vers $newVersion")

    /** Oublie le dernier changement, une fois traité. */
    fun clearLastEvent() {
        _changeEvents.value = null
    }
}
