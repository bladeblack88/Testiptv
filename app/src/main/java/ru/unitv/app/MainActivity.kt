package ru.unitv.app

import android.os.Bundle
import android.content.Intent
import android.app.AlertDialog
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.media3.session.MediaSession
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import android.util.Xml
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

private const val CATALOG_URL = "https://iptv-org.github.io/iptv/countries/ru.m3u"
private const val FALLBACK_URL = "https://iptv-org.github.io/iptv/countries/ru.m3u"

data class PlaylistSource(val title: String, val url: String)
data class Channel(
    val name: String,
    val url: String,
    val logo: String? = null,
    val group: String = "Каналы",
    val tvgId: String? = null
)

class MainActivity : AppCompatActivity() {
    private val http = OkHttpClient()
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var playerView: PlayerView
    private lateinit var player: ExoPlayer
    private var mediaSession: MediaSession? = null
    private lateinit var list: RecyclerView
    private lateinit var status: TextView
    private lateinit var adapter: ChannelAdapter
    private lateinit var search: EditText
    private lateinit var category: Spinner
    private val channels = mutableListOf<Channel>()
    private val radioStations = mutableListOf<RadioStation>()
    private var visibleChannels: List<Channel> = emptyList()
    private var visibleRadioStations: List<RadioStation> = emptyList()
    private lateinit var radioAdapter: RadioStationAdapter
    private lateinit var radioController: RadioController
    private var radioMode = false
    private var radioFavoritesOnly = false
    private val epgNow = mutableMapOf<String, String>()
    private var favoritesOnly = false
    private var selectedGroup = "Все категории"
    private val favorites by lazy { getSharedPreferences("unitv", MODE_PRIVATE) }
    private var keyDiagnosticsDialog: AlertDialog? = null
    private var keyDiagnosticsText: TextView? = null
    private val keyEventLog = ArrayDeque<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
        player = ExoPlayer.Builder(this).build()
        mediaSession = MediaSession.Builder(this, player).build()
        radioController = RadioController(http)
        buildUi()
        loadCatalog()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(0xFF090D16.toInt())
            setPadding(18, 12, 18, 12)
        }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val title = TextView(this).apply {
            text = "UniTV"
            textSize = 26f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(8, 2, 8, 8)
        }
        status = TextView(this).apply {
            text = "Загрузка каталога…"
            textSize = 12f
            setTextColor(0xFF9EABC2.toInt())
            setPadding(8, 0, 8, 8)
        }
        playerView = PlayerView(this).apply {
            player = this@MainActivity.player
            useController = true
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
        }
        left.addView(title)
        left.addView(status)
        left.addView(playerView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val right = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 0, 0, 0)
        }
        val tabs = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val tvTab = Button(this).apply {
            text = "ТЕЛЕВИДЕНИЕ"
            isAllCaps = false
            setOnClickListener {
                radioMode = false
                category.visibility = View.VISIBLE
                search.hint = "Поиск каналов"
                showChannels()
                status.text = "Телевидение · ${channels.size} каналов"
            }
        }
        val radioTab = Button(this).apply {
            text = "РАДИО"
            isAllCaps = false
            setOnClickListener {
                radioMode = true
                category.visibility = View.GONE
                search.hint = "Поиск радиостанций"
                showRadioStations()
                if (radioStations.isEmpty()) loadRadioCatalog()
            }
        }
        tabs.addView(tvTab)
        tabs.addView(radioTab)

        val actions = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val all = Button(this).apply {
            text = "Все"
            isAllCaps = false
            setOnClickListener { if (radioMode) { radioFavoritesOnly = false; showRadioStations() } else { favoritesOnly = false; showChannels() } }
        }
        val fav = Button(this).apply {
            text = "★ Избранное"
            isAllCaps = false
            setOnClickListener { if (radioMode) { radioFavoritesOnly = true; showRadioStations() } else { favoritesOnly = true; showChannels() } }
        }
        val reload = Button(this).apply {
            text = "↻"
            isAllCaps = false
            setOnClickListener { if (radioMode) loadRadioCatalog() else loadCatalog() }
        }
        actions.addView(all)
        actions.addView(fav)
        actions.addView(reload)
        search = EditText(this).apply {
            hint = "Поиск каналов"
            isSingleLine = true
            textSize = 14f
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF8794AA.toInt())
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { if (radioMode) showRadioStations() else showChannels() }
                override fun afterTextChanged(s: android.text.Editable?) = Unit
            })
        }
        category = Spinner(this)
        list = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            setBackgroundColor(0xFF111827.toInt())
        }
        adapter = ChannelAdapter { channel -> play(channel) }
        radioAdapter = RadioStationAdapter { station -> playRadio(station) }
        list.adapter = adapter
        val carTools = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val steering = Button(this).apply { text = "КНОПКИ РУЛЯ"; isAllCaps = false; setOnClickListener { showKeyDiagnostics() } }
        val fuel = Button(this).apply { text = "ТОПЛИВО"; isAllCaps = false; setOnClickListener { showFuelJournal() } }
        val navigation = Button(this).apply { text = "КАРТА"; isAllCaps = false; setOnClickListener { openNavigation() } }
        val weather = Button(this).apply { text = "ПОГОДА"; isAllCaps = false; setOnClickListener { showWeatherPrompt() } }
        carTools.addView(steering, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        carTools.addView(fuel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        carTools.addView(navigation, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        carTools.addView(weather, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        right.addView(tabs)
        right.addView(actions)
        right.addView(search)
        right.addView(carTools)
        right.addView(category)
        right.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.65f))
        root.addView(right, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        setContentView(root)
    }

    private fun loadRadioCatalog() {
        status.text = "Загрузка бесплатного каталога радио…"
        io.execute {
            try {
                val loaded = radioController.loadStations()
                runOnUiThread {
                    radioStations.clear()
                    radioStations.addAll(loaded)
                    showRadioStations()
                    status.text = "Бесплатный каталог Radio Browser · ${loaded.size} станций"
                    restoreLastPlayback()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "Не удалось загрузить радио: ${e.message ?: "ошибка каталога"}"
                }
            }
        }
    }

    private fun showRadioStations() {
        if (!::radioAdapter.isInitialized) return
        val query = if (::search.isInitialized) search.text.toString().trim() else ""
        val filtered = radioStations.filter {
            (!radioFavoritesOnly || favorites.getBoolean("radio:" + it.id, false)) &&
                (query.isBlank() || it.name.contains(query, true) || it.genre.contains(query, true))
        }
        list.adapter = radioAdapter
        visibleRadioStations = filtered
        radioAdapter.submit(filtered)
    }

    // Steering-wheel controls work only if Android forwards their key events to this app.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        recordKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    getSystemService(android.media.AudioManager::class.java)
                        ?.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_RAISE, 0)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    getSystemService(android.media.AudioManager::class.java)
                        ?.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_LOWER, 0)
                    return true
                }
                KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_MEDIA_NEXT -> {
                    playNextItem(1)
                    return true
                }
                KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    playNextItem(-1)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    if (player.isPlaying) player.pause() else player.play()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun recordKeyEvent(event: KeyEvent) {
        if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) return
        val actionName = if (event.action == KeyEvent.ACTION_DOWN) "DOWN" else "UP"
        val name = KeyEvent.keyCodeToString(event.keyCode)
        val line = "$actionName · $name · keyCode=${event.keyCode} · scanCode=${event.scanCode} · deviceId=${event.deviceId} · source=${event.source} · repeat=${event.repeatCount}"
        keyEventLog.addFirst(line)
        while (keyEventLog.size > 20) keyEventLog.removeLast()
        runOnUiThread {
            keyDiagnosticsText?.text = keyEventLog.joinToString("\n\n")
        }
    }

    private fun showKeyDiagnostics() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 16, 24, 8)
        }
        val explanation = TextView(this).apply {
            text = "Нажимайте кнопки на руле. Здесь появятся события, которые Android передал приложению. Если список не меняется, сигнал может перехватываться системой автомобиля."
            textSize = 14f
            setTextColor(0xFF202020.toInt())
        }
        val events = TextView(this).apply {
            text = if (keyEventLog.isEmpty()) "Пока событий нет. Нажмите кнопку громкости или переключения на руле." else keyEventLog.joinToString("\n\n")
            textSize = 13f
            setTextColor(0xFF202020.toInt())
            setPadding(0, 16, 0, 8)
        }
        keyDiagnosticsText = events
        val scroll = ScrollView(this).apply { addView(events) }
        content.addView(explanation)
        content.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 360))
        keyDiagnosticsDialog = AlertDialog.Builder(this)
            .setTitle("Диагностика кнопок руля")
            .setView(content)
            .setPositiveButton("Закрыть", null)
            .create()
        keyDiagnosticsDialog?.setOnDismissListener {
            keyDiagnosticsDialog = null
            keyDiagnosticsText = null
        }
        keyDiagnosticsDialog?.show()
    }

    private fun playNextItem(direction: Int) {
        if (radioMode) {
            val items = visibleRadioStations
            if (items.isEmpty()) return
            val current = favorites.getString("last_url", null)
            val index = items.indexOfFirst { it.streamUrl == current }
            val next = if (index < 0) 0 else (index + direction + items.size) % items.size
            playRadio(items[next])
        } else {
            val items = visibleChannels
            if (items.isEmpty()) return
            val current = favorites.getString("last_url", null)
            val index = items.indexOfFirst { it.url == current }
            val next = if (index < 0) 0 else (index + direction + items.size) % items.size
            play(items[next])
        }
    }

    private fun playRadio(station: RadioStation) {
        favorites.edit().putString("last_mode", "radio").putString("last_url", station.streamUrl).putString("last_name", station.name).apply()
        player.setMediaItem(MediaItem.Builder().setUri(station.streamUrl).setMediaMetadata(MediaMetadata.Builder().setTitle(station.name).setArtist("UniTV · Радио").build()).build())
        player.prepare()
        player.play()
        status.text = "Радио · ${station.name}"
    }

    private fun loadCatalog() {
        radioMode = false
        list.adapter = adapter
        status.text = "Подключение к каталогу…"
        io.execute {
            try {
                val playlist = get(CATALOG_URL)
                val loaded = parseM3u(playlist)
                if (loaded.isEmpty()) error("В открытом каталоге не найдены каналы")
                val epgUrl = extractTvgUrl(playlist)
                val epg = epgUrl?.let { try { parseXmltv(get(it)) } catch (_: Exception) { emptyMap() } } ?: emptyMap()
                runOnUiThread {
                    channels.clear()
                    channels.addAll(loaded.distinctBy { it.url })
                    epgNow.clear()
                    epgNow.putAll(epg)
                    updateCategories()
                    showChannels()
                    status.text = "Публичный IPTV-каталог · ${channels.size} каналов · EPG: ${if (epg.isEmpty()) "не предоставлена плейлистом" else "загружена"}"
                    restoreLastPlayback()
                }
            } catch (e: Exception) {
                try {
                    val fallback = parseM3u(get(FALLBACK_URL))
                    runOnUiThread {
                        channels.clear()
                        channels.addAll(fallback)
                        updateCategories()
                        showChannels()
                        status.text = "Резервный каталог · ${channels.size} каналов"
                        restoreLastPlayback()
                    }
                } catch (_: Exception) {
                    runOnUiThread { status.text = "Ошибка каталога: ${e.message ?: "нет соединения"}" }
                }
            }
        }
    }


    private fun restoreLastPlayback() {
        val url = favorites.getString("last_url", null) ?: return
        val mode = favorites.getString("last_mode", "tv")
        if (mode == "radio") {
            val station = radioStations.firstOrNull { it.streamUrl == url } ?: return
            playRadio(station)
            status.text = "Продолжено радио · " + station.name
        } else {
            val channel = channels.firstOrNull { it.url == url } ?: return
            play(channel)
            status.text = "Продолжено · " + channel.name
        }
    }

    private fun openNavigation() {
        val destination = EditText(this).apply {
            hint = "Введите адрес или место"
            isSingleLine = true
            setTextColor(0xFFFFFFFF.toInt())
        }
        AlertDialog.Builder(this)
            .setTitle("Навигация")
            .setMessage("Маршрут откроется в установленном навигационном приложении")
            .setView(destination)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Построить") { _, _ ->
                val query = destination.text.toString().trim()
                if (query.isNotBlank()) {
                    val uri = android.net.Uri.parse("geo:0,0?q=" + android.net.Uri.encode(query))
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, uri))
                    } catch (_: Exception) {
                        val web = "https://yandex.ru/maps/?text=" + android.net.Uri.encode(query)
                        startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(web)))
                    }
                }
            }
            .show()
    }


    private fun showWeatherPrompt() {
        val city = EditText(this).apply {
            hint = "Город, например Москва"
            setText(favorites.getString("weather_city", "Москва"))
            isSingleLine = true
            setTextColor(0xFFFFFFFF.toInt())
        }
        AlertDialog.Builder(this)
            .setTitle("Погода")
            .setMessage("Бесплатный прогноз Open-Meteo · без ключа и регистрации")
            .setView(city)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Показать") { _, _ ->
                val value = city.text.toString().trim()
                if (value.isNotBlank()) {
                    favorites.edit().putString("weather_city", value).apply()
                    loadWeather(value)
                }
            }
            .show()
    }

    private fun loadWeather(city: String) {
        status.text = "Загрузка погоды · " + city
        io.execute {
            try {
                val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=" +
                    android.net.Uri.encode(city) + "&count=1&language=ru&format=json"
                val geo = JSONObject(get(geoUrl)).optJSONArray("results")
                    ?.optJSONObject(0) ?: error("Город не найден")
                val lat = geo.getDouble("latitude")
                val lon = geo.getDouble("longitude")
                val forecastUrl = "https://api.open-meteo.com/v1/forecast?latitude=" + lat +
                    "&longitude=" + lon +
                    "&current=temperature_2m,relative_humidity_2m,apparent_temperature,precipitation,weather_code,wind_speed_10m&timezone=auto"
                val root = JSONObject(get(forecastUrl))
                val current = root.getJSONObject("current")
                val units = root.getJSONObject("current_units")
                val code = current.optInt("weather_code", -1)
                val description = when (code) {
                    0 -> "Ясно"
                    1, 2 -> "Преимущественно ясно"
                    3 -> "Облачно"
                    45, 48 -> "Туман"
                    51, 53, 55 -> "Морось"
                    61, 63, 65 -> "Дождь"
                    71, 73, 75, 77 -> "Снег"
                    80, 81, 82 -> "Ливень"
                    85, 86 -> "Снегопад"
                    95, 96, 99 -> "Гроза"
                    else -> "Погодные условия"
                }
                val report = geo.optString("name", city) + ", " + geo.optString("country", "") + "\n\n" +
                    description + "\n" +
                    "Температура: " + current.optString("temperature_2m") + " " + units.optString("temperature_2m") + "\n" +
                    "Ощущается: " + current.optString("apparent_temperature") + " " + units.optString("apparent_temperature") + "\n" +
                    "Влажность: " + current.optString("relative_humidity_2m") + " " + units.optString("relative_humidity_2m") + "\n" +
                    "Ветер: " + current.optString("wind_speed_10m") + " " + units.optString("wind_speed_10m") + "\n" +
                    "Осадки: " + current.optString("precipitation") + " " + units.optString("precipitation")
                runOnUiThread {
                    status.text = "Погода · " + geo.optString("name", city) + " · " + current.optString("temperature_2m") + "°"
                    AlertDialog.Builder(this).setTitle("Погода сейчас").setMessage(report).setPositiveButton("Закрыть", null).show()
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Погода недоступна: " + (e.message ?: "ошибка сети") }
            }
        }
    }

    private fun showFuelJournal() {
        val entries = try { JSONArray(favorites.getString("fuel_entries", "[]")) } catch (_: Exception) { JSONArray() }
        val text = StringBuilder()
        text.append("Записей: ").append(entries.length()).append("\n\n")
        for (i in entries.length() - 1 downTo 0) {
            val item = entries.optJSONObject(i) ?: continue
            text.append(item.optString("date")).append("\n")
            text.append(item.optString("liters")).append(" л · ")
            text.append(item.optString("price")).append(" ₽/л\n")
            text.append("Пробег: ").append(item.optString("odometer")).append(" км\n\n")
        }
        if (entries.length() == 0) text.append("Пока нет записей о заправках.")
        AlertDialog.Builder(this)
            .setTitle("Журнал топлива")
            .setMessage(text.toString())
            .setPositiveButton("Добавить заправку") { _, _ -> showAddFuelEntry() }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun showAddFuelEntry() {
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 12, 32, 4)
        }
        fun field(label: String, type: Int): EditText {
            val input = EditText(this).apply {
                hint = label
                inputType = type
                isSingleLine = true
                setTextColor(0xFFFFFFFF.toInt())
            }
            form.addView(input)
            return input
        }
        val liters = field("Литры", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val price = field("Цена за литр, ₽", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val odometer = field("Пробег, км", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        AlertDialog.Builder(this)
            .setTitle("Новая заправка")
            .setView(form)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить") { _, _ ->
                val l = liters.text.toString().replace(',', '.').toDoubleOrNull()
                val p = price.text.toString().replace(',', '.').toDoubleOrNull()
                val o = odometer.text.toString().replace(',', '.').toDoubleOrNull()
                if (l == null || p == null || o == null || l <= 0 || p <= 0 || o < 0) {
                    Toast.makeText(this, "Проверьте значения", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val data = try { JSONArray(favorites.getString("fuel_entries", "[]")) } catch (_: Exception) { JSONArray() }
                data.put(JSONObject().apply {
                    put("date", SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("ru", "RU")).format(java.util.Date()))
                    put("liters", l)
                    put("price", p)
                    put("odometer", o)
                })
                favorites.edit().putString("fuel_entries", data.toString()).apply()
                Toast.makeText(this, "Заправка сохранена", Toast.LENGTH_SHORT).show()
                showFuelJournal()
            }
            .show()
    }

    private fun get(url: String): String {
        val request = Request.Builder().url(url).header("User-Agent", "UniTV/1.0 Android").build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            return response.body?.string() ?: error("Пустой ответ")
        }
    }

    private fun extractTvgUrl(playlist: String): String? {
        val header = playlist.lineSequence().firstOrNull { it.trim().startsWith("#EXTM3U", true) } ?: return null
        return Regex("""(?:x-tvg-url|url-tvg|tvg-url)=["']?([^ "']+)""", RegexOption.IGNORE_CASE)
            .find(header)?.groupValues?.getOrNull(1)
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    }

    private fun parseM3u(text: String): List<Channel> {
        val result = mutableListOf<Channel>()
        var name = ""
        var logo: String? = null
        var group = "Каналы"
        var tvgId: String? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("#EXTINF", true)) {
                name = line.substringAfterLast(',').trim().ifBlank { "Без названия" }
                logo = Regex("tvg-logo=\"([^\"]*)\"").find(line)?.groupValues?.get(1)
                group = Regex("group-title=\"([^\"]*)\"").find(line)?.groupValues?.get(1) ?: "Каналы"
                tvgId = Regex("tvg-id=\"([^\"]*)\"").find(line)?.groupValues?.get(1)
            } else if (line.startsWith("http")) {
                result += Channel(name.ifBlank { line.substringAfterLast('/').take(50) }, line, logo, group, tvgId)
                name = ""
                logo = null
                group = "Каналы"
                tvgId = null
            }
        }
        return result
    }

    private fun parseXmltv(xml: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(xml))
        var event = parser.eventType
        var channel = ""
        var start = ""
        var stop = ""
        var title = ""
        var inTitle = false
        val now = System.currentTimeMillis()
        val formatter = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "programme" -> {
                        channel = parser.getAttributeValue(null, "channel") ?: ""
                        start = parser.getAttributeValue(null, "start") ?: ""
                        stop = parser.getAttributeValue(null, "stop") ?: ""
                        title = ""
                    }
                    "title" -> inTitle = true
                }
                XmlPullParser.TEXT -> if (inTitle) title += parser.text
                XmlPullParser.END_TAG -> when (parser.name) {
                    "title" -> inTitle = false
                    "programme" -> try {
                        val begins = formatter.parse(start.take(14))?.time ?: Long.MAX_VALUE
                        val ends = formatter.parse(stop.take(14))?.time ?: Long.MIN_VALUE
                        if (begins <= now && ends > now) result[channel] = title.trim()
                    } catch (_: Exception) { }
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun updateCategories() {
        val groups = listOf("Все категории") + channels.map { it.group }.distinct().sorted()
        category.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, groups)
        category.setSelection(groups.indexOf(selectedGroup).coerceAtLeast(0))
        category.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedGroup = groups[position]
                showChannels()
            }
        }
    }

    private fun showChannels() {
        if (!::adapter.isInitialized || radioMode) return
        if (::list.isInitialized && list.adapter !== adapter) list.adapter = adapter
        val query = if (::search.isInitialized) search.text.toString().trim() else ""
        val filtered = channels.filter { channel ->
            (!favoritesOnly || favorites.getBoolean(channel.url, false)) &&
                (selectedGroup == "Все категории" || channel.group == selectedGroup) &&
                (query.isBlank() || channel.name.contains(query, true) || channel.group.contains(query, true))
        }
        visibleChannels = filtered
        adapter.submit(filtered)
    }

    private fun play(channel: Channel) {
        favorites.edit().putString("last_mode", "tv").putString("last_url", channel.url).putString("last_name", channel.name).apply()
        player.setMediaItem(MediaItem.Builder().setUri(channel.url).setMediaMetadata(MediaMetadata.Builder().setTitle(channel.name).setArtist("UniTV · ТВ").build()).build())
        player.prepare()
        player.play()
        status.text = "Сейчас: ${channel.name}" + (channel.tvgId?.let { epgNow[it] }?.let { " · $it" } ?: "")
    }

    private inner class RadioStationAdapter(private val onClick: (RadioStation) -> Unit) : RecyclerView.Adapter<RadioStationAdapter.Holder>() {
        private val items = mutableListOf<RadioStation>()
        fun submit(values: List<RadioStation>) {
            items.clear()
            items.addAll(values)
            notifyDataSetChanged()
        }
        inner class Holder(val row: LinearLayout, val logo: ImageView, val label: TextView, val star: TextView, val play: TextView) : RecyclerView.ViewHolder(row)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val row = LinearLayout(parent.context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(12, 12, 12, 12)
                isFocusable = true
                isClickable = true
            }
            val logo = ImageView(parent.context).apply {
                layoutParams = LinearLayout.LayoutParams(54, 54)
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            val label = TextView(parent.context).apply {
                textSize = 15f
                setTextColor(0xFFFFFFFF.toInt())
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setPadding(12, 0, 8, 0)
            }
            val star = TextView(parent.context).apply {
                textSize = 20f
                setTextColor(0xFFFFD166.toInt())
                setPadding(8, 8, 8, 8)
                isFocusable = true
            }
            val play = TextView(parent.context).apply {
                text = "▶"
                textSize = 20f
                setTextColor(0xFF39B8FF.toInt())
                setPadding(12, 8, 12, 8)
            }
            row.addView(logo)
            row.addView(label)
            row.addView(star)
            row.addView(play)
            return Holder(row, logo, label, star, play)
        }
        override fun onBindViewHolder(holder: Holder, position: Int) {
            val station = items[position]
            holder.label.text = "${station.name}\n${station.genre}"
            if (!station.logoUrl.isNullOrBlank()) Glide.with(holder.logo).load(station.logoUrl).into(holder.logo)
            else holder.logo.setImageDrawable(null)
            holder.star.text = if (favorites.getBoolean("radio:" + station.id, false)) "★" else "☆"
            holder.star.setOnClickListener {
                val key = "radio:" + station.id
                favorites.edit().putBoolean(key, !favorites.getBoolean(key, false)).apply()
                notifyItemChanged(holder.bindingAdapterPosition)
            }
            holder.row.setOnClickListener { onClick(station) }
            holder.play.setOnClickListener { onClick(station) }
        }
        override fun getItemCount() = items.size
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        player.release()
        io.shutdown()
        super.onDestroy()
    }

    private inner class ChannelAdapter(private val onClick: (Channel) -> Unit) : RecyclerView.Adapter<ChannelAdapter.Holder>() {
        private val items = mutableListOf<Channel>()
        fun submit(values: List<Channel>) {
            items.clear()
            items.addAll(values)
            notifyDataSetChanged()
        }
        inner class Holder(val row: LinearLayout, val logo: ImageView, val label: TextView, val star: TextView) : RecyclerView.ViewHolder(row)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val row = LinearLayout(parent.context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(10, 10, 10, 10)
                isFocusable = true
                isClickable = true
            }
            val logo = ImageView(parent.context).apply {
                layoutParams = LinearLayout.LayoutParams(52, 52)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val label = TextView(parent.context).apply {
                textSize = 15f
                setTextColor(0xFFFFFFFF.toInt())
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val star = TextView(parent.context).apply {
                textSize = 20f
                setTextColor(0xFFFFD166.toInt())
                setPadding(12, 4, 8, 4)
                isFocusable = true
            }
            row.addView(logo)
            row.addView(label)
            row.addView(star)
            return Holder(row, logo, label, star)
        }
        override fun onBindViewHolder(holder: Holder, position: Int) {
            val channel = items[position]
            val now = channel.tvgId?.let { epgNow[it] }
            holder.label.text = "${channel.name}\n${channel.group}" + (now?.let { "\nСейчас: $it" } ?: "")
            if (!channel.logo.isNullOrBlank()) Glide.with(holder.logo).load(channel.logo).into(holder.logo)
            else holder.logo.setImageDrawable(null)
            holder.star.text = if (favorites.getBoolean(channel.url, false)) "★" else "☆"
            holder.row.setOnClickListener { onClick(channel) }
            holder.star.setOnClickListener {
                favorites.edit().putBoolean(channel.url, !favorites.getBoolean(channel.url, false)).apply()
                notifyItemChanged(holder.bindingAdapterPosition)
            }
        }
        override fun getItemCount() = items.size
    }
}
