package com.energiaex2.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.util.Log
import com.energiaex2.app.BuildConfig
import com.energiaex2.app.ui.I18n
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.Locale

data class HourlyForecast(
    val hourLabel: String,
    val tempC: Int,
    val rainPct: Int,
)

data class WeatherState(
    val cityArea: String = "Localizando GPS…",
    val tempC: Int? = null,
    val minC: Int? = null,
    val maxC: Int? = null,
    val condition: String = "Aguardando previsão",
    val rainPct: Int? = null,
    val hourly: List<HourlyForecast> = emptyList(),
    val updatedMs: Long = 0L,
)

data class CompassState(
    val headingDeg: Float? = null,
    val gpsEnabled: Boolean = true,
    val hasFix: Boolean = false,
) {
    val cardinal: String
        get() {
            val d = headingDeg ?: return "--"
            val norm = ((d % 360f) + 360f) % 360f
            val dirs = arrayOf("N", "NE", "L", "SE", "S", "SO", "O", "NO")
            val idx = (((norm + 22.5f) / 45f).toInt()) % 8
            return dirs[idx]
        }
}

/**
 * Obtém localização via GPS/rede da central (Cidade · Bairro) e previsão do tempo gratuita via Open-Meteo,
 * com cache em Db.settings e atualização a cada 15 minutos.
 */
object WeatherLocationManager {
    private const val TAG = "WeatherLocMgr"
    private const val CACHE_KEY = "dash_weather_cache"
    private const val REFRESH_MS = 15 * 60_000L

    private val _weather = MutableStateFlow(
        if (BuildConfig.DEMO) WeatherState(
            cityArea = "São Paulo · Pinheiros",
            tempC = 28,
            minC = 21,
            maxC = 30,
            condition = "Parcialmente nublado",
            rainPct = 15,
            hourly = listOf(
                HourlyForecast("15h", 29, 10),
                HourlyForecast("16h", 28, 20),
                HourlyForecast("17h", 26, 40),
                HourlyForecast("18h", 24, 30),
            ),
            updatedMs = System.currentTimeMillis(),
        ) else WeatherState()
    )
    val weather: StateFlow<WeatherState> = _weather

    private val _compass = MutableStateFlow(
        if (BuildConfig.DEMO) CompassState(headingDeg = 42f, gpsEnabled = true, hasFix = true)
        else CompassState()
    )
    val compass: StateFlow<CompassState> = _compass

    private var job: Job? = null
    private var gpsListenerRegistered = false
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, t ->
            Log.w(TAG, "Erro no WeatherLocationManager", t)
        }
    )

    @SuppressLint("MissingPermission")
    private fun startGpsCompass(app: Context) {
        if (gpsListenerRegistered) return
        val lm = app.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        val enabled = runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
        val last = runCatching { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull()
        _compass.value = CompassState(
            headingDeg = if (last != null && last.hasBearing() && (last.bearing != 0f || last.speed > 0.5f)) last.bearing else _compass.value.headingDeg,
            gpsEnabled = enabled,
            hasFix = last != null,
        )
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                val prev = _compass.value.headingDeg
                val bearing = if (location.hasBearing() && (location.speed > 0.8f || prev == null)) {
                    ((location.bearing % 360f) + 360f) % 360f
                } else {
                    prev
                }
                _compass.value = CompassState(headingDeg = bearing, gpsEnabled = true, hasFix = true)
            }
            override fun onProviderEnabled(provider: String) {
                _compass.value = _compass.value.copy(gpsEnabled = true)
            }
            override fun onProviderDisabled(provider: String) {
                _compass.value = _compass.value.copy(gpsEnabled = false, hasFix = false)
            }
            @Deprecated("Deprecated in API 29")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }
        val ok = runCatching {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_500L, 0f, listener, Looper.getMainLooper())
            true
        }.getOrDefault(false)
        if (ok) gpsListenerRegistered = true
    }

    @Synchronized
    fun start(context: Context) {
        if (job != null || BuildConfig.DEMO) return
        val app = context.applicationContext
        val db = runCatching { Db.get(app) }.getOrNull()
        loadCache(db)
        startGpsCompass(app)
        job = scope.launch {
            while (isActive) {
                val age = System.currentTimeMillis() - _weather.value.updatedMs
                val isCoords = _weather.value.cityArea.matches(Regex("-?\\d+\\.\\d+,\\s*-?\\d+\\.\\d+"))
                if (age >= REFRESH_MS || _weather.value.tempC == null || isCoords) {
                    runCatching { refreshOnce(app, db) }
                        .onFailure { Log.w(TAG, "Atualização de clima falhou: ${it.message}") }
                }
                delay(60_000L)
            }
        }
    }

    fun forceRefresh(context: Context) {
        if (BuildConfig.DEMO) return
        val app = context.applicationContext
        val db = runCatching { Db.get(app) }.getOrNull()
        scope.launch {
            runCatching { refreshOnce(app, db) }
                .onFailure { Log.w(TAG, "Refresh manual de clima falhou: ${it.message}") }
        }
    }

    @SuppressLint("MissingPermission")
    private fun bestLocation(ctx: Context): Location? {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        )
        var best: Location? = null
        for (p in providers) {
            val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
            if (best == null || loc.time > best.time) best = loc
        }
        return best
    }

    private fun refreshOnce(ctx: Context, db: Db?) {
        val loc = bestLocation(ctx)
        if (loc == null) {
            if (_weather.value.tempC == null) {
                _weather.value = _weather.value.copy(
                    cityArea = "GPS aguardando sinal",
                    condition = "Sem posição ainda",
                )
            }
            return
        }
        val cityArea = resolveCityArea(ctx, loc.latitude, loc.longitude)
            ?: resolveCityAreaHttp(loc.latitude, loc.longitude)
            ?: _weather.value.cityArea.takeIf { !it.startsWith("GPS") && !it.startsWith("Localizando") && !it.matches(Regex("-?\\d+\\.\\d+,\\s*-?\\d+\\.\\d+")) }
            ?: String.format(Locale.US, "%.2f, %.2f", loc.latitude, loc.longitude)

        val urlStr = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f" +
                "&current=temperature_2m,weather_code" +
                "&hourly=temperature_2m,precipitation_probability" +
                "&daily=temperature_2m_max,temperature_2m_min" +
                "&timezone=auto&forecast_days=2",
            loc.latitude,
            loc.longitude,
        )
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "EnergiaEX2/1.0")
        }
        val body = try {
            if (conn.responseCode != 200) return
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
        val parsed = parseOpenMeteo(body, cityArea) ?: return
        _weather.value = parsed
        saveCache(db, parsed)
    }

    @Suppress("DEPRECATION")
    private fun resolveCityArea(ctx: Context, lat: Double, lon: Double): String? = runCatching {
        if (!Geocoder.isPresent()) return null
        val list = Geocoder(ctx, I18n.locale()).getFromLocation(lat, lon, 1)
        val a = list?.firstOrNull() ?: return null
        val city = a.locality ?: a.subAdminArea ?: a.adminArea
        val area = a.subLocality?.takeIf { it.isNotBlank() && it != city }
        when {
            city != null && area != null -> "$city · $area"
            city != null -> city
            else -> null
        }
    }.getOrNull()

    /** Fallback HTTP gratuito para centrais sem Google Play Services (Geocoder vazio). */
    private fun resolveCityAreaHttp(lat: Double, lon: Double): String? = runCatching {
        val lang = I18n.code.value
        val urlStr = String.format(
            Locale.US,
            "https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=%.4f&longitude=%.4f&localityLanguage=%s",
            lat,
            lon,
            lang,
        )
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 6_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "EnergiaEX2/1.0")
        }
        val body = try {
            if (conn.responseCode != 200) return null
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
        val o = JSONObject(body)
        val city = o.optString("city").takeIf { it.isNotBlank() }
            ?: o.optString("locality").takeIf { it.isNotBlank() }
        val area = o.optString("locality").takeIf { it.isNotBlank() && it != city }
            ?: o.optString("principalSubdivisionCode").substringAfter('-', "").takeIf { it.isNotBlank() }
        when {
            city != null && area != null -> "$city · $area"
            city != null -> city
            else -> null
        }
    }.getOrNull()

    private fun parseOpenMeteo(jsonStr: String, cityArea: String): WeatherState? = runCatching {
        val root = JSONObject(jsonStr)
        val cur = root.getJSONObject("current")
        val tempC = Math.round(cur.getDouble("temperature_2m")).toInt()
        val code = cur.optInt("weather_code", -1)
        val daily = root.optJSONObject("daily")
        val maxC = daily?.optJSONArray("temperature_2m_max")?.optDouble(0)?.takeIf { !it.isNaN() }?.let { Math.round(it).toInt() }
        val minC = daily?.optJSONArray("temperature_2m_min")?.optDouble(0)?.takeIf { !it.isNaN() }?.let { Math.round(it).toInt() }

        val hourlyObj = root.optJSONObject("hourly")
        val times = hourlyObj?.optJSONArray("time")
        val temps = hourlyObj?.optJSONArray("temperature_2m")
        val rains = hourlyObj?.optJSONArray("precipitation_probability")

        val nowHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val hourlyList = mutableListOf<HourlyForecast>()
        var currentRain: Int? = null

        if (times != null && temps != null) {
            val n = times.length()
            // Índice aproximado da hora atual no primeiro dia (0..23)
            val startIdx = (nowHour + 1).coerceIn(0, (n - 1).coerceAtLeast(0))
            if (rains != null && nowHour in 0 until rains.length()) {
                currentRain = rains.optInt(nowHour, 0)
            }
            for (i in startIdx until (startIdx + 4).coerceAtMost(n)) {
                val ts = times.optString(i, "")
                val hh = ts.substringAfter('T', "").take(2).toIntOrNull() ?: ((nowHour + 1 + (i - startIdx)) % 24)
                val tVal = Math.round(temps.optDouble(i, tempC.toDouble())).toInt()
                val rVal = rains?.optInt(i, 0) ?: 0
                hourlyList += HourlyForecast("${hh}h", tVal, rVal)
            }
        }

        WeatherState(
            cityArea = cityArea,
            tempC = tempC,
            minC = minC,
            maxC = maxC,
            condition = wmoToPtBr(code),
            rainPct = currentRain,
            hourly = hourlyList,
            updatedMs = System.currentTimeMillis(),
        )
    }.getOrNull()

    private fun wmoToPtBr(code: Int): String = when (code) {
        0 -> "Céu limpo"
        1 -> "Predom. limpo"
        2 -> "Parcialmente nublado"
        3 -> "Nublado"
        45, 48 -> "Neblina"
        51, 53, 55 -> "Garoa"
        56, 57 -> "Garoa gelada"
        61, 63 -> "Chuva"
        65 -> "Chuva forte"
        80, 81, 82 -> "Pancadas de chuva"
        95, 96, 99 -> "Tempestade"
        else -> "Tempo estável"
    }

    private fun loadCache(db: Db?) {
        val raw = runCatching { db?.setting(CACHE_KEY) }.getOrNull() ?: return
        runCatching {
            val o = JSONObject(raw)
            val arr = o.optJSONArray("hourly")
            val list = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val h = arr.getJSONObject(i)
                        add(HourlyForecast(h.getString("h"), h.getInt("t"), h.getInt("r")))
                    }
                }
            }
            _weather.value = WeatherState(
                cityArea = o.optString("city", "Localizando GPS…"),
                tempC = if (o.has("temp")) o.getInt("temp") else null,
                minC = if (o.has("min")) o.getInt("min") else null,
                maxC = if (o.has("max")) o.getInt("max") else null,
                condition = o.optString("cond", ""),
                rainPct = if (o.has("rain")) o.getInt("rain") else null,
                hourly = list,
                updatedMs = o.optLong("ts", 0L),
            )
        }
    }

    private fun saveCache(db: Db?, w: WeatherState) {
        if (db == null) return
        runCatching {
            val o = JSONObject().apply {
                put("city", w.cityArea)
                w.tempC?.let { put("temp", it) }
                w.minC?.let { put("min", it) }
                w.maxC?.let { put("max", it) }
                put("cond", w.condition)
                w.rainPct?.let { put("rain", it) }
                put("ts", w.updatedMs)
                put("hourly", JSONArray().apply {
                    w.hourly.forEach { h ->
                        put(JSONObject().put("h", h.hourLabel).put("t", h.tempC).put("r", h.rainPct))
                    }
                })
            }
            db.setSetting(CACHE_KEY, o.toString())
        }
    }
}
