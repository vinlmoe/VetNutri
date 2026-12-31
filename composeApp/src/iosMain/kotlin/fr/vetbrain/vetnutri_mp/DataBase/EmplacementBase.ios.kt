package fr.vetbrain.vetnutri_mp.DataBase

import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSUserDomainMask

actual fun getDatabasePath(): String = "${dossierDuBacASable(NSDocumentDirectory)}/${AppDatabase.DATABASE_NAME}"

actual fun getDatabaseBuilder(chemin: String): RoomDatabase.Builder<AppDatabase> =
        Room.databaseBuilder<AppDatabase>(name = chemin)

internal actual fun dossierApplication(): String = "${dossierDuBacASable(NSDocumentDirectory)}/VetNutriMP"

/** Chemin d'un dossier standard du bac à sable (Documents, Caches), créé au besoin. */
@OptIn(ExperimentalForeignApi::class)
internal fun dossierDuBacASable(dossier: NSSearchPathDirectory): String =
        requireNotNull(
                NSFileManager.defaultManager.URLForDirectory(
                        directory = dossier,
                        inDomain = NSUserDomainMask,
                        appropriateForURL = null,
                        create = true,
                        error = null
                )?.path
        ) { "Dossier du bac à sable introuvable" }
