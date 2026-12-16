package com.auroranet.app.data.local

import com.auroranet.app.core.model.HistoryRecord
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * History is serialized as a plain JSON array of numbers and tags. Keeping the codec free of
 * Android types makes it directly unit-testable, including corrupt-input handling.
 */
object HistoryCodec {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(records: List<HistoryRecord>): String = json.encodeToString(records)

    fun decode(raw: String?): List<HistoryRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            json.decodeFromString<List<HistoryRecord>>(raw)
        } catch (e: Exception) {
            emptyList()
        }
    }
}
