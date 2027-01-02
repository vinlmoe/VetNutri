package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.PreferencesApplication
import fr.vetbrain.vetnutri_mp.Data.PreferencesEspece
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Utils.DossierPersonnelDeTest
import fr.vetbrain.vetnutri_mp.Utils.PreferencesStorage
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

/**
 * Les vues lisent les préférences via le flux de l'instance partagée : une sauvegarde faite dans les Paramètres doit
 * y apparaître sans rechargement, et le stockage n'est lu qu'une fois. Le texte enregistré est aussi figé : toutes les
 * versions de l'application le lisent.
 */
class PreferencesRepositorySharedStateTest {
    private val personnel = DossierPersonnelDeTest()
    private val stockage = PreferencesStorage()
    private val depot = PreferencesRepository(stockage)

    @AfterTest
    fun terminer() {
        UserErrors.dismiss()
        personnel.close()
    }

    @Test
    fun flowIsNullUntilFirstLoad() = runTest {
        assertNull(depot.preferencesFlow.value)
        depot.getLoadedPreferences()
        assertNotNull(depot.preferencesFlow.value)
    }

    @Test
    fun savedPreferencesReachTheFlowWithoutReload() = runTest {
        depot.savePreferences(depot.getLoadedPreferences().copy(nomUtilisateur = "Dr Martin"))
        assertEquals("Dr Martin", depot.preferencesFlow.value?.nomUtilisateur)
        assertEquals("Dr Martin", depot.getLoadedPreferences().nomUtilisateur)
    }

    @Test
    fun storageIsReadOnlyOnce() = runTest {
        val chargees = depot.getLoadedPreferences()
        // Écriture directe sur le stockage : l'instance partagée garde sa copie déjà chargée
        PreferencesRepository(stockage).savePreferences(chargees.copy(nomUtilisateur = "Autre"))
        assertEquals("", depot.getLoadedPreferences().nomUtilisateur)
    }

    @Test
    fun storedTextKeepsItsFormat() = runTest {
        val chien =
            PreferencesEspece("CHIEN", 2, mapOf("BASE" to listOf(1, 2), "MIN" to emptyList()), mapOf("eq1" to "eq1"))
        depot.savePreferences(
            PreferencesApplication(
                mapOf("CHIEN" to chien), 3, "Dr Müller", "42", "1 rue A", "75000", "Paris", "01", "a@b.fr"
            )
        )
        assertEquals(
            """{"version":3,"user":{"name":"Dr Müller","orderNumber":"42","address":"1 rue A",""" +
                """"postalCode":"75000","city":"Paris","phone":"01","email":"a@b.fr"},""" +
                """"species":{"CHIEN":{"expressionId":2,"nutrients":{"BASE":[1,2],"MIN":[]},"equations":["eq1"]}}}""",
            stockage.getString(CLE, "")
        )

        val relu = relues().getPreferencesEspece(Espece.CHIEN)
        assertEquals(2, relu.typeExpressionBesoinId)
        assertEquals(mapOf("eq1" to "eq1"), relu.equationsComplementaires)
        assertEquals(mapOf("BASE" to listOf(1, 2)), relu.nutrimentsSelectionnes.filterValues { it.isNotEmpty() })
    }

    @Test
    fun quotesBackslashesAndLinesAreKept() = runTest {
        val saisie = PreferencesApplication(
            nomUtilisateur = "Clinique \"Les Tilleuls\"", adressePostale = "bât. A\\B\n1 rue C"
        )
        depot.savePreferences(saisie)
        assertEquals(saisie.nomUtilisateur, relues().nomUtilisateur)
        assertEquals(saisie.adressePostale, relues().adressePostale)
    }

    /** Jusqu'à la version 3.4.4, « \ » et les retours à la ligne étaient écrits tels quels. */
    @Test
    fun textStoredByAnOlderVersionIsStillRead() = runTest {
        stockage.saveString(
            CLE,
            """{"version":1,"user":{"name":"Dr \"A\"","address":"bât. A\Z""" + "\n" +
                """1 rue C","city":"Lyon"},"species":{"CHAT":""" +
                """{"expressionId":1,"nutrients":{"BASE":[7]},"equations":[]}}}"""
        )
        val relues = relues()
        assertEquals("Lyon", relues.ville)
        assertEquals("Dr \"A\"", relues.nomUtilisateur)
        assertEquals("bât. A\\Z\n1 rue C", relues.adressePostale)
        assertEquals(listOf(7), relues.preferencesParEspece.getValue("CHAT").nutrimentsSelectionnes["BASE"])
    }

    /** Le texte illisible reste sur le poste, sous une autre clé, même après un enregistrement ou un second échec. */
    @Test
    fun unreadableTextIsKeptAside() = runTest {
        for (texte in listOf("abîmé 1", "abîmé 2")) {
            UserErrors.dismiss()
            stockage.saveString(CLE, texte)
            assertEquals("", relues().nomUtilisateur)
            assertNotNull(UserErrors.current.value, "l'utilisateur est prévenu")
            // Relu avant tout enregistrement : gardé une seule fois
            val depot = PreferencesRepository(stockage)
            depot.savePreferences(depot.getLoadedPreferences().copy(nomUtilisateur = "Dr Martin"))
            assertEquals("Dr Martin", relues().nomUtilisateur)
        }
        assertEquals(
            listOf("abîmé 1", "abîmé 2", ""),
            listOf("app_preferences_illisibles", "app_preferences_illisibles_2", "app_preferences_illisibles_3")
                .map { stockage.getString(it) }
        )
    }

    @Test
    fun failedSaveIsReportedAndChangesNothing() = runTest {
        depot.savePreferences(depot.getLoadedPreferences().copy(nomUtilisateur = "Dr Martin"))
        // Un dossier à la place du fichier
        File(personnel.dossier, ".vetnutri_preferences.properties").run { delete(); mkdir() }
        assertFails { depot.savePreferences(PreferencesApplication(nomUtilisateur = "Autre")) }
        assertEquals("Dr Martin", depot.getLoadedPreferences().nomUtilisateur)
    }

    /** Préférences relues du stockage, comme au démarrage suivant. */
    private suspend fun relues() = PreferencesRepository(stockage).getLoadedPreferences()

    private companion object {
        const val CLE = "app_preferences"
    }
}
