package com.luminus.dsuloader.history

import org.json.JSONArray
import org.json.JSONObject

/**
 * Histórico de downloads por URL do LUMINUS.
 * Persistido como JSON em SharedPreferences; lógica pura e testável fora do Android.
 */
data class HistoryEntry(
    val url: String,
    val fileName: String,
    val timestampMillis: Long,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put(KEY_URL, url)
        put(KEY_FILE_NAME, fileName)
        put(KEY_TIMESTAMP, timestampMillis)
    }

    companion object {
        const val KEY_URL = "url"
        const val KEY_FILE_NAME = "file_name"
        const val KEY_TIMESTAMP = "timestamp"

        fun fromJson(obj: JSONObject): HistoryEntry? {
            val url = obj.optString(KEY_URL)
            if (url.isBlank()) return null
            return HistoryEntry(
                url = url,
                fileName = obj.optString(KEY_FILE_NAME).ifBlank { guessFileName(url) },
                timestampMillis = obj.optLong(KEY_TIMESTAMP),
            )
        }

        fun guessFileName(url: String): String =
            url.substringBefore('#').substringBefore('?')
                .substringAfterLast('/')
                .ifBlank { url }
    }
}

object DownloadHistory {
    const val MAX_ENTRIES = 10

    fun encode(entries: List<HistoryEntry>): String {
        val array = JSONArray()
        entries.forEach { array.put(it.toJson()) }
        return array.toString()
    }

    fun decode(json: String?): List<HistoryEntry> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    HistoryEntry.fromJson(obj)?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    /** Remove entradas duplicadas pela URL (mantém a mais recente) e limita o tamanho. */
    fun record(
        entries: List<HistoryEntry>,
        entry: HistoryEntry,
        maxEntries: Int = MAX_ENTRIES,
    ): List<HistoryEntry> {
        val deduplicated = entries.filterNot { it.url == entry.url }
        return (listOf(entry) + deduplicated).take(maxEntries.coerceAtLeast(1))
    }

    fun remove(entries: List<HistoryEntry>, url: String): List<HistoryEntry> =
        entries.filterNot { it.url == url }
}
