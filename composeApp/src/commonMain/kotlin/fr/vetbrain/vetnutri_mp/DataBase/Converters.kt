package fr.vetbrain.vetnutri_mp.DataBase

import androidx.room.TypeConverter
import kotlinx.datetime.LocalDate
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Conversions que Room peut appliquer aux colonnes ; une valeur illisible donne null, sauf une liste JSON. */
class Converters {
    @TypeConverter
    fun fromLocalDate(date: LocalDate?): String? = date?.toString()

    @TypeConverter
    fun toLocalDate(value: String?): LocalDate? = value.lireDate()

    @TypeConverter
    fun fromBoolean(value: Boolean?): Int? = value?.let { if (it) 1 else 0 }

    @TypeConverter
    fun toBoolean(value: Int?): Boolean? = value?.let { it == 1 }

    @TypeConverter
    fun fromDouble(value: Double?): String? = value?.toString()

    @TypeConverter
    fun toDouble(value: String?): Double? = value?.toDoubleOrNull()

    @TypeConverter
    fun fromStringList(value: List<String>?): String? = value?.let { Json.encodeToString(it) }

    @TypeConverter
    fun toStringList(value: String?): List<String>? = value?.let { Json.decodeFromString<List<String>>(it) }
}
