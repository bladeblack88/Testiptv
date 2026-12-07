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
    val genre: String = "Radio Record"
)

/**
 * Radio catalogue adapter based on the Radio Record endpoint referenced
 * by the supplied UnisGPT APK. It deliberately consumes the public station
 * catalogue; no UnisGPT code or credentials are reused.
 */
class RadioController(private val client: OkHttpClient) {
    companion object {
        const val RADIO_RECORD_STATIONS = "https://app-api.radiorecord.ru/api/stations/"
        const val RADIO_RECORD_HISTORY = "https://app-api.radiorecord.ru/api/station/history/?id="
    }

    fun loadRadioRecordStations(): List<RadioStation> {
        val request = Request.Builder()
            .url(RADIO_RECORD_STATIONS)
            .header("User-Agent", "UniTV/1.0 Android")
            .header("Accept", "application/json")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("Radio Record HTTP ${response.code}")
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) error("Radio Record вернул пустой каталог")
            return parseStations(body)
        }
    }

    private fun parseStations(raw: String): List<RadioStation> {
        val root: Any = when {
            raw.trimStart().startsWith("{") -> JSONObject(raw)
            raw.trimStart().startsWith("[") -> JSONArray(raw)
            else -> error("Неизвестный формат каталога Radio Record")
        }
        val found = linkedMapOf<String, RadioStation>()

        fun firstString(obj: JSONObject, keys: List<String>): String? {
            for (key in keys) {
                val value = obj.opt(key)
                if (value is String && value.isNotBlank() && value != "null") return value
                if (value is Number) return value.toString()
            }
            return null
        }

        fun walk(value: Any?) {
            when (value) {
                is JSONObject -> {
                    val name = firstString(value, listOf("name", "title", "station_name", "stationName", "label"))
                    val id = firstString(value, listOf("id", "station_id", "stationId", "slug"))
                    val stream = firstString(value, listOf(
                        "stream_320", "stream_256", "stream_128", "stream_64",
                        "stream_hls", "stream_mp3", "stream_aac", "streamUrl",
                        "stream_url", "stream", "url"
                    ))
                    val logo = firstString(value, listOf("logo", "logo_url", "image", "image_url", "cover", "artwork"))
                    if (!name.isNullOrBlank() && !stream.isNullOrBlank() &&
                        (stream.startsWith("http://") || stream.startsWith("https://")) &&
                        (stream.contains("radiorecord", true) || stream.contains(".m3u8", true) ||
                            stream.contains(".mp3", true) || stream.contains(".aac", true) ||
                            stream.contains("stream", true))) {
                        val key = id ?: stream
                        found[key] = RadioStation(
                            id = id ?: key,
                            name = name,
                            streamUrl = stream,
                            logoUrl = logo,
                            genre = firstString(value, listOf("genre", "category", "description")) ?: "Radio Record"
                        )
                    }
                    val keys = value.keys()
                    while (keys.hasNext()) walk(value.opt(keys.next()))
                }
                is JSONArray -> for (i in 0 until value.length()) walk(value.opt(i))
            }
        }

        walk(root)
        return found.values.toList()
    }
}
