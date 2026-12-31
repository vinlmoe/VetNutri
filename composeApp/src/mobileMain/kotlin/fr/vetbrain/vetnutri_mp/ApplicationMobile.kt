package fr.vetbrain.vetnutri_mp

import androidx.compose.runtime.Composable
import fr.vetbrain.vetnutri_mp.DataBase.demanderMiseDeCote
import fr.vetbrain.vetnutri_mp.DataBase.getDatabaseBuilder
import fr.vetbrain.vetnutri_mp.DataBase.getDatabasePath
import fr.vetbrain.vetnutri_mp.DataBase.getRoomDatabase
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation

/** Application Android ou iOS, sur la base de l'appareil ou sur celle d'un autre espace, rangée à côté. */
@Composable
internal fun ApplicationMobile() = AppWithDatabase(
        open = { getRoomDatabase(getDatabaseBuilder(), getDatabasePath()) },
        cheminPrincipal = getDatabasePath(),
        ouvrirChemin = { chemin -> getRoomDatabase(getDatabaseBuilder(chemin), chemin) }
)

/** La base est mise de côté à la prochaine ouverture : l'application ne peut pas se relancer elle-même. */
actual fun performDatabaseFactoryReset(): String? = try {
    demanderMiseDeCote(getDatabasePath())
    null
} catch (e: Exception) {
    e.rethrowIfCancellation()
    e.messageLisible()
}
