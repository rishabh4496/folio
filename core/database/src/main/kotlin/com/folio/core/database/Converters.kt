package com.folio.core.database

import androidx.room.TypeConverter
import com.folio.core.domain.model.MediaType
import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

class FolioTypeConverters {
    @TypeConverter
    fun stringsFromJson(value: String): List<String> = Json.decodeFromString(value)

    @TypeConverter
    fun stringsToJson(value: List<String>): String = Json.encodeToString(value)

    @TypeConverter
    fun stringSetFromJson(value: String): Set<String> = Json.decodeFromString(value)

    @TypeConverter
    fun stringSetToJson(value: Set<String>): String = Json.encodeToString(value)

    @TypeConverter
    fun mediaTypeFromString(value: String): MediaType = MediaType.valueOf(value)

    @TypeConverter
    fun mediaTypeToString(value: MediaType): String = value.name
}
