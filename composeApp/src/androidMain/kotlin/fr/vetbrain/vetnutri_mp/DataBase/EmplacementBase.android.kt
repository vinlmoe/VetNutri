package fr.vetbrain.vetnutri_mp.DataBase

import androidx.room.Room
import androidx.room.RoomDatabase
import fr.vetbrain.vetnutri_mp.Localization.AndroidContext

actual fun getDatabasePath(): String =
    AndroidContext.appContext.getDatabasePath(AppDatabase.DATABASE_NAME).absolutePath

actual fun getDatabaseBuilder(chemin: String): RoomDatabase.Builder<AppDatabase> =
    Room.databaseBuilder(AndroidContext.appContext, AppDatabase::class.java, chemin)

internal actual fun dossierApplication(): String = AndroidContext.appContext.filesDir.path
