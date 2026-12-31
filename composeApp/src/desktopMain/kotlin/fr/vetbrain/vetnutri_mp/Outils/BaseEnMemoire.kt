package fr.vetbrain.vetnutri_mp.Outils

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.jsonEchange
import fr.vetbrain.vetnutri_mp.DataBase.AppDatabase
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.decoderEnveloppe
import java.io.File
import kotlinx.coroutines.withContext
import okio.buffer
import okio.source

/** Contenu du JSON d'initialisation de l'application. */
internal suspend fun lireInitialisation(source: File): ApiEnvelope = withContext(AppDispatchers.IO) {
    source.source().buffer().use { jsonEchange.decoderEnveloppe(it) }
}

/** Base Room vide, en mémoire, à fermer. */
internal fun baseEnMemoire(): AppDatabase = Room.inMemoryDatabaseBuilder<AppDatabase>()
    .setDriver(BundledSQLiteDriver())
    .setQueryCoroutineContext(AppDispatchers.IO)
    .build()
