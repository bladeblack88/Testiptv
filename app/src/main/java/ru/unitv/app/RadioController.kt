package ru.unitv.app

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class RadioStation(
    val id: String,
    val name: String,
    val streamUrl: String,
    val logoUrl: String? = null,
    val genre: String = "Radio",
    val country: String = "",
    val language: String = ""
)

/**
 * Radio Browser is a free, open community directory.
 * No API key, account, subscription or Radio Record/Yandex credentials are used.
 * Individual streams are provided by their broadcasters/station operators.
 */
class RadioController(private val client: OkHttpClient) {
    companion object {
        private val API_MIRRORS = listOf(
            "https://de1.api.radio-browser.info",
            "https://de2.api.radio-browser.info",
            "https://nl1.api.radio-browser.info"
        )
        private const val USER_AGENT = "UniTV/1.0 (Android; free public radio directory)"
    }

    fun loadStations(): List<RadioStation> {
        var lastError: Exception? = null
        for (host in API_MIRRORS) {
            try {
                val url = "$host/json/stations/search?language=Russian&limit=500&hidebroken=true&order=clickcount&reverse=true"
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) error("Radio Browser HTTP ${response.code}")
                    val body = response.body?.string().orEmpty()
                    if (body.isBlank()) error("Radio Browser вернул пустой каталог")
                    return parseStations(body)
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("Нет доступных серверов Radio Browser")
    }

    private fun parseStations(raw: String): List<RadioStation> {
        val array = JSONArray(raw)
        val result = linkedMapOf<String, RadioStation>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val name = item.optString("name").trim()
            val id = item.optString("stationuuid").trim()
            val stream = item.optString("url_resolved").ifBlank { item.optString("url") }.trim()
            if (name.isBlank() || id.isBlank() ||
                !(stream.startsWith("https://") || stream.startsWith("http://"))) continue
            val stationLanguage = item.optString("language")\n            if (!stationLanguage.contains("russian", ignoreCase = true) && !stationLanguage.contains("рус", ignoreCase = true)) continue\n            val tags = item.optString("tags")
                .split(",")
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .take(3)
                .joinToString(" · ")
            result[id] = RadioStation(
                id = id,
                name = name,
                streamUrl = stream,
                logoUrl = item.optString("favicon").takeIf { it.startsWith("http") },
                genre = tags.ifBlank { "Радио" },
                country = item.optString("country"),
                language = stationLanguage
            )
        }
        return result.values.toList()
    }
}
