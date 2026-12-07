package ru.unitv.app

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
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

private const val CATALOG_URL = "https://iptv-org.github.io/iptv/index.m3u"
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
    private lateinit var list: RecyclerView
    private lateinit var status: TextView
    private lateinit var adapter: ChannelAdapter
    private lateinit var search: EditText
    private lateinit var category: Spinner
    private val channels = mutableListOf<Channel>()
    private val radioStations = mutableListOf<RadioStation>()
    private lateinit var radioAdapter: RadioStationAdapter
    private lateinit var radioController: RadioController
    private var radioMode = false
    private var radioFavoritesOnly = false
    private val epgNow = mutableMapOf<String, String>()
    private var favoritesOnly = false
    private var selectedGroup = "Все категории"
    private val favorites by lazy { getSharedPreferences("unitv", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
        player = ExoPlayer.Builder(this).build()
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
            singleLine = true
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
        right.addView(tabs)
        right.addView(actions)
        right.addView(search)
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
        radioAdapter.submit(filtered)
    }

    private fun playRadio(station: RadioStation) {
        player.setMediaItem(MediaItem.fromUri(station.streamUrl))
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
                    }
                } catch (_: Exception) {
                    runOnUiThread { status.text = "Ошибка каталога: ${e.message ?: "нет соединения"}" }
                }
            }
        }
    }

    private fun get(url: String): String {
        val request = Request.Builder().url(url).header("User-Agent", "UniTV/1.0 Android").build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            return response.body?.string() ?: error("Пустой ответ")
        }
    }

    private fun parseCatalog(json: String): List<PlaylistSource> {
        val result = linkedMapOf<String, PlaylistSource>()
        fun walk(value: Any?, label: String = "IPTV") {
            when (value) {
                is JSONObject -> {
                    val title = value.optString("name", value.optString("title", value.optString("label", label)))
                    listOf("url", "src", "playlist", "m3u", "link", "file").forEach { key ->
                        val url = value.optString(key, "")
                        if (url.startsWith("http") && (url.contains(".m3u", true) || url.contains("playlist", true))) {
                            result[url] = PlaylistSource(title, url)
                        }
                    }
                    val keys = value.keys()
                    while (keys.hasNext()) {
                        val child = value.opt(keys.next())
                        if (child is JSONObject || child is JSONArray) walk(child, title)
                    }
                }
                is JSONArray -> for (i in 0 until value.length()) walk(value.opt(i), label)
                is String -> if (value.startsWith("http") && (value.contains(".m3u", true) || value.contains("playlist", true))) {
                    result[value] = PlaylistSource(label, value)
                }
            }
        }
        val root = json.trim()
        if (root.startsWith("{")) walk(JSONObject(root))
        else if (root.startsWith("[")) walk(JSONArray(root))
        return result.values.toList()
    }

    private fun findEpgUrl(json: String): String? {
        fun walk(value: Any?): String? {
            when (value) {
                is JSONObject -> {
                    val keys = value.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val child = value.opt(key)
                        if ((key.contains("epg", true) || key.contains("xmltv", true)) && child is String && child.startsWith("http")) return child
                        walk(child)?.let { return it }
                    }
                }
                is JSONArray -> for (i in 0 until value.length()) walk(value.opt(i))?.let { return it }
            }
            return null
        }
        return try {
            when {
                json.trim().startsWith("{") -> walk(JSONObject(json))
                json.trim().startsWith("[") -> walk(JSONArray(json))
                else -> null
            }
        } catch (_: Exception) { null }
    }

    private fun extractTvgUrl(playlist: String): String? {
        val header = playlist.lineSequence().firstOrNull { it.trim().startsWith("#EXTM3U", true) } ?: return null
        return Regex("""(?:x-tvg-url|url-tvg|tvg-url)=["']?([^ "'、]+)""", RegexOption.IGNORE_CASE)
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
        adapter.submit(filtered)
    }

    private fun play(channel: Channel) {
        player.setMediaItem(MediaItem.fromUri(channel.url))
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
