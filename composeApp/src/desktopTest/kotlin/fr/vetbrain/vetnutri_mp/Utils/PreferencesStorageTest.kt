package fr.vetbrain.vetnutri_mp.Utils

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

/** Fichier de préférences partagé par plusieurs instances : aucune clé perdue, échecs d'écriture remontés. */
class PreferencesStorageTest {
    private val personnel = DossierPersonnelDeTest()

    @AfterTest
    fun terminer() = personnel.close()

    @Test
    fun separateInstancesPreserveEachOthersKeysAndObserveFreshReads() = runTest {
        val first = PreferencesStorage()
        val second = PreferencesStorage()
        first.saveString("selected_locale", "en")
        second.saveString("app_preferences", "custom")
        assertEquals("en", second.getString("selected_locale", "fr"))
        assertEquals("custom", first.getString("app_preferences", ""))
        assertEquals("en", PreferencesStorage().getString("selected_locale", "fr"))
    }

    @Test
    fun concurrentWritesPreserveAllKeys() = runTest {
        coroutineScope {
            repeat(30) { i -> launch(Dispatchers.Default) { PreferencesStorage().saveString("key$i", "$i") } }
        }
        val reader = PreferencesStorage()
        repeat(30) { i -> assertEquals("$i", reader.getString("key$i", "missing")) }
    }

    @Test
    fun removedKeysAreNotResurrectedByOldInstances() = runTest {
        val first = PreferencesStorage()
        first.saveString("old", "value")
        val second = PreferencesStorage()
        first.remove("old")
        second.saveString("new", "value")
        assertEquals("absente", first.getString("old", "absente"))
        first.remove("new")
        assertEquals("absente", second.getString("new", "absente"))
    }

    @Test
    fun ioErrorsArePropagatedInsteadOfReportedAsSaved() = runTest {
        // Un dossier à la place du fichier
        File(personnel.dossier, ".vetnutri_preferences.properties").mkdir()
        assertFails { PreferencesStorage().saveString("key", "value") }
    }
}
