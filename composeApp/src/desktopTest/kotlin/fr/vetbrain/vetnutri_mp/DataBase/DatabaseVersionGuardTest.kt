package fr.vetbrain.vetnutri_mp.DataBase

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Bascules entre une version récente de l'application et une plus ancienne : aucune base n'est vidée ni perdue,
 * chaque version retrouve la sienne.
 */
class DatabaseVersionGuardTest : FichierDeBase() {

    /** Crée une base de la version donnée contenant une ligne marquée [marque]. */
    private fun creerBase(version: Int, marque: String, fichier: String = chemin) = executerSql(
        "CREATE TABLE IF NOT EXISTS T (v TEXT)", "INSERT INTO T VALUES ('$marque')", "PRAGMA user_version = $version",
        fichier = fichier
    )

    private fun marque(fichier: String = chemin): String = enSql(fichier) { connexion ->
        connexion.prepare("SELECT v FROM T").use { it.step(); it.getText(0) }
    }

    /** Chemin de la base d'une autre version, mise de côté. */
    private fun garee(version: Int) = parkedDatabasePath(chemin, version)

    @Test
    fun ouvertureParVersionPlusAncienne_miseDeCote_puisRestaurationAuRetour() {
        creerBase(37, "donnees-v37")

        // La version 36 démarre : la base 37 est mise de côté, jamais vidée
        assertNotNull(protectDatabaseAgainstVersionChange(chemin, 36))
        assertFalse(base.exists())
        assertEquals("donnees-v37", marque(garee(37)))

        // Elle crée sa propre base et y travaille
        creerBase(36, "donnees-v36")

        // Retour à la version 37 : sa base est restaurée, l'autre mise de côté
        assertNotNull(protectDatabaseAgainstVersionChange(chemin, 37))
        assertEquals("donnees-v37", marque())
        assertEquals("donnees-v36", marque(garee(36)))
        assertFalse(File(garee(37)).exists())

        // Nouveau passage à la version 36 : chacune retrouve sa base
        assertNotNull(protectDatabaseAgainstVersionChange(chemin, 36))
        assertEquals("donnees-v36", marque())
        assertEquals("donnees-v37", marque(garee(37)))
    }

    @Test
    fun migrationNormale_rienNestDeplace() {
        creerBase(36, "donnees-v36")
        assertNull(protectDatabaseAgainstVersionChange(chemin, 37))
        assertEquals("donnees-v36", marque())
        assertNull(protectDatabaseAgainstVersionChange(chemin, 36))
    }

    @Test
    fun premierLancement_sansBase_rienNestFait() {
        assertNull(protectDatabaseAgainstVersionChange(chemin, 37))
        assertFalse(base.exists())
    }

    @Test
    fun cibleDejaPresente_estConserveeEtNonEcrasee() {
        creerBase(37, "ancienne-v37", garee(37))
        creerBase(37, "recente-v37")

        protectDatabaseAgainstVersionChange(chemin, 36)

        assertEquals("recente-v37", marque(garee(37)))
        assertTrue(misDeCote("v37.old").isNotEmpty())
    }
}
