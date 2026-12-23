package dev.jotnar.materialisland.core

import android.app.AlarmManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import dev.jotnar.materialisland.data.GlanceView
import dev.jotnar.materialisland.data.IslandSettings
import dev.jotnar.materialisland.data.League
import dev.jotnar.materialisland.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import kotlin.math.abs

/**
 * Datos de At a glance: clima (Open-Meteo), calendario (el del teléfono, sin internet) y marcadores (ESPN).
 * Es lo único de la app que usa internet, solo si el usuario lo activa, sin cuentas ni rastreo.
 * Sin conexión simplemente no hay datos y el resto de la isla sigue igual.
 */
object Glance {
    private const val TAG = "Glance"
    private const val UA = "Mozilla/5.0 (Linux; Android) MaterialIsland"

    data class Hour(val time: Long, val temp: Double, val code: Int, val isDay: Boolean, val rainChance: Int)
    data class Weather(
        val temp: Double, val code: Int, val isDay: Boolean, val high: Double, val low: Double,
        val tomorrowLow: Double, val uvMax: Double, val place: String, val hours: List<Hour>, val fahrenheit: Boolean,
        /** Amaneceres y atardeceres de hoy y mañana (hora local del lugar en ms). */
        val sun: List<SunEvent> = emptyList(),
    )
    data class SunEvent(val time: Long, val sunrise: Boolean)

    /** ¿La región del teléfono usa °F? Android 14+ lo sabe (incluida la preferencia del usuario); antes, por país. */
    fun localeUsesFahrenheit(): Boolean {
        val unit = runCatching { androidx.core.text.util.LocalePreferences.getTemperatureUnit() }.getOrNull()
        if (unit != null) return unit == androidx.core.text.util.LocalePreferences.TemperatureUnit.FAHRENHEIT
        return java.util.Locale.getDefault().country in setOf("US", "LR", "MM", "BS", "BZ", "KY", "PW", "FM", "MH")
    }
    data class Team(val abbr: String, val name: String, val score: String?, val logo: Bitmap?, val favorite: Boolean)
    data class Game(
        val league: String, val sport: String, val home: Team, val away: Team,
        /** pre / in / post */
        val state: String, val detail: String, val start: Long,
    ) {
        val live get() = state == "in"
        val favorite get() = home.favorite || away.favorite
    }
    enum class AlertKind { EVENT, ALARM, RAIN, SNOW, UV, COLD, HEAT, LIVE }
    data class Alert(val kind: AlertKind, val title: String, val text: String)

    data class Data(
        val weather: Weather? = null,
        val games: List<Game> = emptyList(),
        val alerts: List<Alert> = emptyList(),
        val events: List<CalendarReader.Event> = emptyList(),
        /** Falso si falta el permiso de calendario. */
        val calendarAllowed: Boolean = true,
        /** Eventos ocultos por la pantalla de bloqueo. */
        val calendarLocked: Boolean = false,
        val online: Boolean = true,
        val updatedAt: Long = 0,
    ) {
        val hasAny get() = weather != null || events.isNotEmpty() || games.isNotEmpty() || alerts.isNotEmpty()
        /** Partido en vivo para la píldora: primero los de equipos favoritos. */
        val liveGame get() = games.firstOrNull { it.live && it.favorite } ?: games.firstOrNull { it.live }
        fun withoutCalendar() = copy(events = emptyList(), alerts = alerts.filter { it.kind != AlertKind.EVENT }, calendarLocked = true)
    }

    private val _data = MutableStateFlow(Data())
    val data: StateFlow<Data> = _data.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loop: Job? = null
    private val kick = Channel<Boolean>(Channel.CONFLATED)
    @Volatile var cardOpen = false
    @Volatile private var screenOn = true
    private var observer: android.database.ContentObserver? = null
    private var resolver: android.content.ContentResolver? = null

    private var weatherAt = 0L
    private var sportsAt = 0L
    private var lastKey = ""
    private const val LOGO_MAX_BYTES = 1024 * 1024
    private const val LOGO_MAX_SIDE = 160
    private val logos = android.util.LruCache<String, Bitmap>(40)

    fun start(ctx: Context) {
        if (loop != null) return
        val app = ctx.applicationContext
        // El calendario se relee en cuanto cambia (evento nuevo, movido o borrado).
        val calendar = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { kick.trySend(true) }
        }
        runCatching {
            app.contentResolver.registerContentObserver(android.provider.CalendarContract.CONTENT_URI, true, calendar)
            observer = calendar
        }
        resolver = app.contentResolver
        screenOn = app.getSystemService(android.os.PowerManager::class.java)?.isInteractive != false
        loop = scope.launch {
            while (true) {
                // Con la pantalla apagada nadie lo ve: se espera a que vuelva a encenderse.
                if (!screenOn) { kick.receive(); continue }
                runCatching { tick(app) }.onFailure { Log.w(TAG, "tick", it); Diagnostics.error("at a glance", it) }
                // Cada minuto, o antes si se abre la tarjeta o cambian los ajustes.
                withTimeoutOrNull(60_000) { kick.receive() }
            }
        }
    }

    fun stop() {
        loop?.cancel(); loop = null
        observer?.let { runCatching { resolver?.unregisterContentObserver(it) } }
        observer = null; resolver = null
    }

    fun setScreenOn(on: Boolean) {
        screenOn = on
        if (on) kick.trySend(true)
    }

    /** Pide datos frescos (al abrir la tarjeta o cambiar los ajustes). */
    fun refresh(force: Boolean = false) {
        if (force) { weatherAt = 0; sportsAt = 0 }
        kick.trySend(true)
    }

    private fun online(ctx: Context): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun tick(ctx: Context) {
        val s = SettingsStore.current
        if (!s.glanceEnabled) {
            if (_data.value.hasAny) _data.value = Data()
            weatherAt = 0; sportsAt = 0
            return
        }
        // Si cambian los ajustes de At a glance, se vuelve a pedir todo.
        val key = listOf(s.glanceViews, s.glanceLat, s.glanceLon, s.glanceFahrenheit, s.glanceLeagues, s.glanceTeams).toString()
        if (key != lastKey) { lastKey = key; weatherAt = 0; sportsAt = 0 }

        val now = System.currentTimeMillis()
        // Calendario: local, funciona también sin conexión.
        val calOn = GlanceView.CALENDAR in s.glanceViews || GlanceView.ALERTS in s.glanceViews
        val cal = _data.value.copy(
            events = if (calOn) CalendarReader.upcoming(ctx, s.glanceAllDay) else emptyList(),
            calendarAllowed = CalendarReader.allowed(ctx),
        )
        if (!online(ctx)) {
            _data.value = cal.copy(online = false, alerts = buildAlerts(ctx, s, cal))
            return
        }
        _data.value = cal
        var d = _data.value.copy(online = true)
        val views = s.glanceViews.toSet()
        val needWeather = GlanceView.WEATHER in views || GlanceView.ALERTS in views

        if (needWeather && s.glanceLat != null && s.glanceLon != null && now - weatherAt > 30 * 60_000) {
            fetchWeather(s)?.let { d = d.copy(weather = it); weatherAt = now }
        }
        if (!needWeather || s.glanceLat == null) d = d.copy(weather = null)

        if (GlanceView.SPORTS in views || GlanceView.ALERTS in views) {
            // En vivo: cada minuto. Sin partidos en juego: cada 10 minutos.
            val every = if (d.games.any { it.live }) 60_000L else 10 * 60_000L
            if (now - sportsAt > every - 5_000) {
                d = d.copy(games = fetchSports(s)); sportsAt = now
            }
        } else d = d.copy(games = emptyList())


        d = d.copy(alerts = buildAlerts(ctx, s, d), updatedAt = now)
        _data.value = d
    }

    // ── Red ─────────────────────────────────────────────────────────────

    private fun get(url: String): String? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept", "application/json")
        try {
            if (c.responseCode !in 200..299) null else c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }.onFailure { Log.w(TAG, "GET ${url.substringBefore('?')}: ${it.message}") }.getOrNull()

    private fun logo(url: String?): Bitmap? {
        if (url == null || !isLogoUrl(url)) return null
        logos.get(url)?.let { return it }
        val bmp = runCatching {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000; c.setRequestProperty("User-Agent", UA)
            try { c.inputStream.use { decodeLogo(it.readAtMost(LOGO_MAX_BYTES)) } } finally { c.disconnect() }
        }.getOrNull()
        if (bmp != null) logos.put(url, bmp)
        return bmp
    }

    /** La dirección viene en el JSON de ESPN: solo se acepta HTTPS de sus dominios. */
    internal fun isLogoUrl(url: String): Boolean = runCatching {
        val u = URL(url)
        u.protocol == "https" && listOf("espn.com", "espncdn.com").any { u.host == it || u.host.endsWith(".$it") }
    }.getOrDefault(false)

    private fun InputStream.readAtMost(max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = read(buf); if (n < 0) return out.toByteArray()
            if (out.size() + n > max) error("Logo too big")
            out.write(buf, 0, n)
        }
    }

    /** Primero solo las medidas, para no decodificar una imagen enorme. */
    private fun decodeLogo(bytes: ByteArray): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        val side = maxOf(o.outWidth, o.outHeight)
        if (side <= 0 || side > 4096) return null
        o.inJustDecodeBounds = false
        o.inSampleSize = 1
        while (side / o.inSampleSize > LOGO_MAX_SIDE) o.inSampleSize *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
    }

    // ── Clima ───────────────────────────────────────────────────────────

    private fun fetchWeather(s: IslandSettings): Weather? {
        val unit = if (s.glanceFahrenheit) "&temperature_unit=fahrenheit" else ""
        val json = get(
            "https://api.open-meteo.com/v1/forecast?latitude=${s.glanceLat}&longitude=${s.glanceLon}" +
                "&current=temperature_2m,weather_code,is_day" +
                "&hourly=temperature_2m,weather_code,precipitation_probability,is_day" +
                "&daily=temperature_2m_max,temperature_2m_min,uv_index_max,sunrise,sunset" +
                "&timezone=auto&forecast_days=2&timeformat=unixtime$unit",
        ) ?: return null
        return runCatching {
            val o = JSONObject(json)
            val cur = o.getJSONObject("current")
            val daily = o.getJSONObject("daily")
            val h = o.getJSONObject("hourly")
            val now = System.currentTimeMillis() / 1000
            val times = h.getJSONArray("time")
            val hours = (0 until times.length()).map { i ->
                Hour(
                    times.getLong(i) * 1000, h.getJSONArray("temperature_2m").optDouble(i),
                    h.getJSONArray("weather_code").optInt(i), h.getJSONArray("is_day").optInt(i) == 1,
                    h.getJSONArray("precipitation_probability").optInt(i),
                )
            }.filter { it.time / 1000 >= now - 1800 }.take(24)
            Weather(
                temp = cur.getDouble("temperature_2m"), code = cur.getInt("weather_code"), isDay = cur.optInt("is_day", 1) == 1,
                high = daily.getJSONArray("temperature_2m_max").getDouble(0),
                low = daily.getJSONArray("temperature_2m_min").getDouble(0),
                tomorrowLow = daily.getJSONArray("temperature_2m_min").optDouble(1, Double.NaN),
                uvMax = daily.getJSONArray("uv_index_max").optDouble(0, 0.0),
                place = s.glancePlace, hours = hours, fahrenheit = s.glanceFahrenheit,
                sun = buildList {
                    val rise = daily.optJSONArray("sunrise"); val set = daily.optJSONArray("sunset")
                    for (i in 0 until (rise?.length() ?: 0)) add(SunEvent(rise!!.getLong(i) * 1000, true))
                    for (i in 0 until (set?.length() ?: 0)) add(SunEvent(set!!.getLong(i) * 1000, false))
                }.sortedBy { it.time },
            )
        }.onFailure { Log.w(TAG, "weather parse", it) }.getOrNull()
    }

    /** Busca una ciudad (para los ajustes). Devuelve nombre, latitud y longitud. */
    fun searchCity(name: String): Triple<String, Double, Double>? {
        val json = get("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + URLEncoder.encode(name.trim(), "UTF-8")) ?: return null
        return runCatching {
            val r = JSONObject(json).getJSONArray("results").getJSONObject(0)
            val label = listOfNotNull(r.optString("name").takeIf { it.isNotBlank() }, r.optString("admin1").takeIf { it.isNotBlank() })
                .distinct().joinToString(", ")
            Triple(label, r.getDouble("latitude"), r.getDouble("longitude"))
        }.getOrNull()
    }

    // ── Deportes ────────────────────────────────────────────────────────

    private class RawGame(val game: Game, val homeLogo: String, val awayLogo: String)

    private fun fetchSports(s: IslandSettings): List<Game> {
        val fav = s.glanceTeams.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        fun isFav(abbr: String, name: String) = fav.any { f -> abbr.lowercase() == f || name.lowercase().contains(f) }
        val raw = League.entries.filter { it.path in s.glanceLeagues }.flatMap { lg ->
            val json = get("https://site.api.espn.com/apis/site/v2/sports/${lg.path}/scoreboard") ?: return@flatMap emptyList()
            runCatching {
                val evs = JSONObject(json).optJSONArray("events") ?: return@runCatching emptyList<RawGame>()
                (0 until evs.length()).mapNotNull { i ->
                    val ev = evs.getJSONObject(i)
                    val cs = ev.getJSONArray("competitions").getJSONObject(0).getJSONArray("competitors")
                    var home: Pair<Team, String>? = null
                    var away: Pair<Team, String>? = null
                    for (j in 0 until cs.length()) {
                        val c = cs.getJSONObject(j); val t = c.getJSONObject("team")
                        val abbr = t.optString("abbreviation")
                        val team = Team(
                            abbr, t.optString("shortDisplayName", t.optString("displayName")),
                            c.optString("score").takeIf { it.isNotBlank() }, null, isFav(abbr, t.optString("displayName")),
                        )
                        if (c.optString("homeAway") == "home") home = team to t.optString("logo") else away = team to t.optString("logo")
                    }
                    val h = home ?: return@mapNotNull null
                    val a = away ?: return@mapNotNull null
                    val st = ev.getJSONObject("status").getJSONObject("type")
                    // ESPN da "2026-11-25T20:00Z" (sin segundos).
                    val date = ev.optString("date").let { if (it.length == 17) it.dropLast(1) + ":00Z" else it }
                    RawGame(
                        Game(lg.label, lg.sport, h.first, a.first, st.optString("state"), st.optString("shortDetail"),
                            runCatching { Instant.parse(date).toEpochMilli() }.getOrDefault(0L)),
                        h.second, a.second,
                    )
                }
            }.onFailure { Log.w(TAG, "sports ${lg.path}", it) }.getOrDefault(emptyList())
        }
        val filtered = if (fav.isEmpty()) raw else raw.filter { it.game.favorite }
        // En vivo, luego próximos, luego terminados; favoritos primero dentro de cada grupo.
        val rank = mapOf("in" to 0, "pre" to 1, "post" to 2)
        return filtered
            .sortedWith(compareBy({ rank[it.game.state] ?: 3 }, { !it.game.favorite }, { if (it.game.state == "post") -it.game.start else it.game.start }))
            .take(4)
            .map { r -> r.game.copy(home = r.game.home.copy(logo = logo(r.homeLogo)), away = r.game.away.copy(logo = logo(r.awayLogo))) }
    }

    // ── Alertas ─────────────────────────────────────────────────────────

    private fun buildAlerts(ctx: Context, s: IslandSettings, d: Data): List<Alert> = buildList {
        val tf = android.text.format.DateFormat.getTimeFormat(ctx)
        val now = System.currentTimeMillis()
        // Evento que empieza en los próximos 30 minutos (o ya empezó hace menos de 5).
        d.events.firstOrNull { !it.allDay && it.begin - now in -5 * 60_000L..30 * 60_000L }?.let { e ->
            val mins = ((e.begin - now) / 60_000).toInt()
            add(Alert(AlertKind.EVENT, e.title, if (mins <= 0) "Starting now" + (e.meetUrl?.let { " · has a video call" } ?: "") else "In $mins min · ${tf.format(java.util.Date(e.begin))}"))
        }
        ctx.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.let { a ->
            if (a.triggerTime - now in 0..24 * 3_600_000L) {
                val day = if (android.text.format.DateUtils.isToday(a.triggerTime)) "Today" else "Tomorrow"
                add(Alert(AlertKind.ALARM, "Alarm", "$day at ${tf.format(java.util.Date(a.triggerTime))}"))
            }
        }
        d.liveGame?.let { g ->
            add(Alert(AlertKind.LIVE, "Live · ${g.league}", "${g.away.abbr} ${g.away.score ?: ""} – ${g.home.score ?: ""} ${g.home.abbr} · ${g.detail}"))
        }
        d.weather?.let { w ->
            val deg = if (w.fahrenheit) "°F" else "°C"
            w.hours.take(12).firstOrNull { it.rainChance >= 50 }?.let { h ->
                val snow = h.code in 71..77 || h.code in 85..86
                add(Alert(if (snow) AlertKind.SNOW else AlertKind.RAIN, if (snow) "Snow likely" else "Rain likely",
                    "Around ${tf.format(java.util.Date(h.time))} · ${h.rainChance}% chance"))
            }
            if (w.uvMax >= 6) add(Alert(AlertKind.UV, "High UV today", "UV index up to ${w.uvMax.toInt()}"))
            val freeze = if (w.fahrenheit) 32.0 else 0.0
            val hot = if (w.fahrenheit) 90.0 else 32.0
            if (!w.tomorrowLow.isNaN() && w.tomorrowLow <= freeze) add(Alert(AlertKind.COLD, "Freezing temperatures", "Low of ${w.tomorrowLow.toInt()}$deg"))
            if (w.high >= hot) add(Alert(AlertKind.HEAT, "Hot day", "High of ${w.high.toInt()}$deg"))
        }
    }

    // ── Texto del clima (códigos WMO) ───────────────────────────────────

    fun condition(code: Int): String = when (code) {
        0 -> "Clear"
        1 -> "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        in 51..57 -> "Drizzle"
        in 61..67 -> "Rain"
        in 71..77 -> "Snow"
        in 80..82 -> "Showers"
        85, 86 -> "Snow showers"
        in 95..99 -> "Thunderstorm"
        else -> "—"
    }
}
