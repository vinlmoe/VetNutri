package fr.vetbrain.vetnutri_mp.DataBase

import androidx.room.RoomDatabase

/** Chemin de la base de l'appareil ; le fichier n'existe pas avant la première ouverture. */
expect fun getDatabasePath(): String

/** Constructeur Room de la base rangée à [chemin] : celle de l'appareil ou celle d'un autre espace. */
expect fun getDatabaseBuilder(chemin: String = getDatabasePath()): RoomDatabase.Builder<AppDatabase>

/** Dossier de l'application, où `FileService` range `backups` et `data`. */
internal expect fun dossierApplication(): String
