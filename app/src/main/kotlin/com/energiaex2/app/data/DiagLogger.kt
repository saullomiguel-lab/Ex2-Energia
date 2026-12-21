package com.energiaex2.app.data

import android.content.Context
import android.os.Build
import android.os.Environment
import android.util.Log
import com.energiaex2.app.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPOutputStream

data class LogStats(
    val recording: Boolean = false,
    val totalBytes: Long = 0L,
    val maxBytes: Long = DiagLogger.MAX_TOTAL_BYTES,
    val fileCount: Int = 0,
    val eventsLogged: Long = 0L,
    val discoveryLogged: Long = 0L,
    val vhalPropCount: Int = 0,
    val uniqueChangedProps: Int = 0,
    val lastScanMs: Long = 0L,
    val recentLines: List<String> = emptyList(),
)

/**
 * Logger de diagnóstico contínuo com deduplicação, rotação diária, compactação GZIP
 * e controle automático de espaço em disco.
 *
 * Tudo fica em `filesDir/diag_logs/` (não precisa de permissão e sobrevive a atualizações).
 * Os arquivos são `.jsonl` (1 JSON por linha) para facilitar análise posterior.
 */
object DiagLogger {
    private const val TAG = "DiagLogger"
    const val MAX_TOTAL_BYTES = 25L * 1024 * 1024   // 25 MB teto rígido
    private const val SOFT_CAP_BYTES = 18L * 1024 * 1024 // acima de 18 MB compacta/enxuga
    private const val MAX_FILE_BYTES = 3L * 1024 * 1024  // gira arquivo se passar de 3 MB no mesmo dia

    private lateinit var appCtx: Context
    private lateinit var dir: File
    @Volatile private var initialized = false
    private val crashHandlerInstalled = AtomicBoolean(false)
    private val lock = Any()

    private val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val tsFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US)
    private val uiFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val errorSeenAt = HashMap<String, Long>()
    private val recent = ArrayDeque<String>()
    private var eventsCount = 0L
    private var discoveryCount = 0L
    private var lastMaintMs = 0L

    private val _stats = MutableStateFlow(LogStats())
    val stats: StateFlow<LogStats> = _stats

    /**
     * Instala um handler global de crash antes de qualquer inicialização, gravando o stack trace
     * em `filesDir/diag_logs/last_crash.txt` (e tentativa em Downloads) antes de repassar ao sistema.
     */
    fun installCrashHandler(context: Context) {
        if (!crashHandlerInstalled.compareAndSet(false, true)) return
        val app = context.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val now = System.currentTimeMillis()
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val report = buildString {
                    appendLine("=== CRASH Energia EX2 ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ===")
                    appendLine("time=${formatIso(now)} thread=${thread.name} sdk=${Build.VERSION.SDK_INT} model=${Build.MODEL}")
                    appendLine(sw.toString())
                }
                val logDir = File(app.filesDir, "diag_logs").apply { mkdirs() }
                File(logDir, "last_crash.txt").writeText(report)
                runCatching {
                    val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    if (dl != null && dl.exists()) {
                        File(dl, "energia_ex2_crash.txt").writeText(report)
                    }
                }
            }
            prev?.uncaughtException(thread, throwable)
        }
    }

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        installCrashHandler(context)
        runCatching {
            appCtx = context.applicationContext
            dir = File(appCtx.filesDir, "diag_logs").apply { mkdirs() }
            initialized = true
            writeDeviceMeta()
            logEvent("SYSTEM", "logger_started", JSONObject().apply {
                put("version", BuildConfig.VERSION_NAME)
                put("versionCode", BuildConfig.VERSION_CODE)
                put("demo", BuildConfig.DEMO)
                put("tz", TimeZone.getDefault().id)
                put("tzOffsetMin", TimeZone.getDefault().rawOffset / 60_000)
            })
            enforceQuota(force = false)
            refreshStats()
        }.onFailure { t ->
            Log.e(TAG, "Falha ao inicializar DiagLogger (app segue funcionando)", t)
        }
    }

    fun logsDir(): File {
        check(initialized) { "DiagLogger não inicializado" }
        return dir
    }

    /** Grava um evento estruturado em `events_YYYY-MM-DD.jsonl`. */
    fun logEvent(category: String, type: String, data: JSONObject? = null) {
        if (!initialized) return
        runCatching {
            val now = System.currentTimeMillis()
            val obj = JSONObject().apply {
                put("ts", now)
                put("iso", formatIso(now))
                put("cat", category)
                put("type", type)
                if (data != null) put("d", data)
            }
            synchronized(lock) {
                appendLine("events", now, obj.toString())
                eventsCount++
                pushRecent("[${formatUi(now)}] $category/$type" + brief(data))
                maybeMaintain(now)
            }
            refreshStats()
        }.onFailure { t ->
            Log.w(TAG, "logEvent falhou: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    /**
     * Registra erro com deduplicação: o mesmo `key` só volta a ser gravado após [cooldownMs]
     * (padrão 10 min) para nunca inundar o log.
     */
    fun logErrorOnce(key: String, msg: String, cooldownMs: Long = 10 * 60_000L) {
        if (!initialized) return
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val prev = errorSeenAt[key]
            if (prev != null && now - prev < cooldownMs) return
            errorSeenAt[key] = now
        }
        logEvent("ERROR", key, JSONObject().put("msg", msg))
    }

    /** Grava mudança descoberta de propriedade VHAL em `discovery_YYYY-MM-DD.jsonl`. */
    fun logDiscovery(type: String, data: JSONObject) {
        if (!initialized) return
        runCatching {
            val now = System.currentTimeMillis()
            val obj = JSONObject().apply {
                put("ts", now)
                put("iso", formatIso(now))
                put("type", type)
                put("d", data)
            }
            synchronized(lock) {
                appendLine("discovery", now, obj.toString())
                discoveryCount++
                if (type != "prop_change") {
                    pushRecent("[${formatUi(now)}] DISCOVERY/$type" + brief(data))
                }
                maybeMaintain(now)
            }
        }.onFailure { t ->
            Log.w(TAG, "logDiscovery falhou: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    /** Substitui o inventário completo de propriedades VHAL (`vhal_inventory.jsonl`). */
    fun writeInventory(lines: List<String>, propCount: Int) {
        if (!initialized) return
        runCatching {
            synchronized(lock) {
                val tmp = File(dir, "vhal_inventory.jsonl.tmp")
                val dst = File(dir, "vhal_inventory.jsonl")
                tmp.bufferedWriter().use { w ->
                    lines.forEach { w.appendLine(it) }
                }
                if (dst.exists()) dst.delete()
                tmp.renameTo(dst)
            }
            updateDiscoveryCounters(propCount = propCount, lastScanMs = System.currentTimeMillis())
            refreshStats()
        }.onFailure { t ->
            Log.w(TAG, "writeInventory falhou: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    fun updateDiscoveryCounters(propCount: Int? = null, uniqueChanged: Int? = null, lastScanMs: Long? = null) {
        val cur = _stats.value
        _stats.value = cur.copy(
            vhalPropCount = propCount ?: cur.vhalPropCount,
            uniqueChangedProps = uniqueChanged ?: cur.uniqueChangedProps,
            lastScanMs = lastScanMs ?: cur.lastScanMs,
            discoveryLogged = discoveryCount,
        )
    }

    /** Grava metadados do aparelho/central e status de serviços. */
    fun writeDeviceMeta(extra: JSONObject? = null) {
        if (!initialized) return
        runCatching {
            val now = System.currentTimeMillis()
            val meta = JSONObject().apply {
                put("updatedAt", now)
                put("updatedIso", formatIso(now))
                put("appVersion", BuildConfig.VERSION_NAME)
                put("appVersionCode", BuildConfig.VERSION_CODE)
                put("applicationId", BuildConfig.APPLICATION_ID)
                put("demo", BuildConfig.DEMO)
                put("androidSdk", Build.VERSION.SDK_INT)
                put("androidRelease", Build.VERSION.RELEASE)
                put("brand", Build.BRAND)
                put("manufacturer", Build.MANUFACTURER)
                put("model", Build.MODEL)
                put("device", Build.DEVICE)
                put("hardware", Build.HARDWARE)
                put("fingerprint", Build.FINGERPRINT)
                put("timezone", TimeZone.getDefault().id)
                put("timezoneOffsetMin", TimeZone.getDefault().rawOffset / 60_000)
                if (extra != null) {
                    val keys = extra.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        put(k, extra.get(k))
                    }
                }
            }
            synchronized(lock) {
                File(dir, "meta_device.json").writeText(meta.toString(2))
            }
        }.onFailure { t ->
            Log.w(TAG, "writeDeviceMeta falhou: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    /**
     * Compacta dias anteriores em `.gz` e, se ainda passar do teto, remove primeiro os
     * `discovery_*.gz` mais antigos, preservando `meta_device.json`, `vhal_inventory.jsonl`
     * e `events_*`.
     */
    fun enforceQuota(force: Boolean = true): Pair<Int, Long> {
        if (!initialized) return 0 to 0L
        return runCatching {
            var compressed = 0
            var freed = 0L
            synchronized(lock) {
                val today = formatDay(System.currentTimeMillis())
                val files = dir.listFiles()?.toList().orEmpty()
                var total = files.sumOf { it.length() }

                // 1) Compacta .jsonl de dias anteriores (ou todos rotacionados)
                if (force || total > SOFT_CAP_BYTES) {
                    files.filter { f ->
                        f.isFile && f.name.endsWith(".jsonl") &&
                            f.name != "vhal_inventory.jsonl" &&
                            !f.name.contains(today)
                    }.forEach { f ->
                        val before = f.length()
                        if (gzipFile(f)) {
                            compressed++
                            val gz = File(f.parentFile, f.name + ".gz")
                            freed += (before - gz.length()).coerceAtLeast(0L)
                        }
                    }
                }

                // 2) Se ainda passar do limite rígido, remove discovery mais antigo primeiro
                val after = dir.listFiles()?.toList().orEmpty()
                total = after.sumOf { it.length() }
                if (total > MAX_TOTAL_BYTES) {
                    val candidates = after
                        .filter { it.isFile && it.name.startsWith("discovery_") }
                        .sortedBy { it.lastModified() }
                    for (f in candidates) {
                        if (total <= SOFT_CAP_BYTES) break
                        if (f.name.contains(today) && f.name.endsWith(".jsonl")) continue
                        val len = f.length()
                        if (f.delete()) {
                            total -= len
                            freed += len
                        }
                    }
                }

                // 3) Em último caso, remove events_*.gz mais antigos
                if (total > MAX_TOTAL_BYTES) {
                    val evCandidates = dir.listFiles()?.toList().orEmpty()
                        .filter { it.isFile && it.name.startsWith("events_") && it.name.endsWith(".gz") }
                        .sortedBy { it.lastModified() }
                    for (f in evCandidates) {
                        if (total <= SOFT_CAP_BYTES) break
                        val len = f.length()
                        if (f.delete()) {
                            total -= len
                            freed += len
                        }
                    }
                }
            }
            refreshStats()
            compressed to freed
        }.getOrDefault(0 to 0L)
    }

    /** Limpa arquivos de eventos/descoberta antigos, mantendo meta e inventário atual. */
    fun clearLogs() {
        if (!initialized) return
        runCatching {
            synchronized(lock) {
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && (f.name.startsWith("events_") || f.name.startsWith("discovery_"))) {
                        f.delete()
                    }
                }
                eventsCount = 0L
                discoveryCount = 0L
                recent.clear()
                errorSeenAt.clear()
            }
            logEvent("SYSTEM", "logs_cleared_by_user")
            refreshStats()
        }
    }

    fun refreshStats() {
        if (!initialized) return
        runCatching {
            val files = synchronized(lock) { dir.listFiles()?.filter { it.isFile }.orEmpty() }
            val total = files.sumOf { it.length() }
            val lines = synchronized(lock) { recent.toList() }
            val cur = _stats.value
            _stats.value = cur.copy(
                recording = true,
                totalBytes = total,
                fileCount = files.size,
                eventsLogged = eventsCount,
                discoveryLogged = discoveryCount,
                recentLines = lines,
            )
        }
    }

    /** Grava snapshot completo dos dados atuais do banco e métricas da UI (para diagnóstico dos bugs). */
    fun logUiMetricsSnapshot(db: Db, reason: String) {
        if (!initialized) return
        runCatching {
            val now = System.currentTimeMillis()
            val trips = db.trips(limit = 500)
            val doneTrips = trips.filter { !it.active }
            val activeTrip = db.activeTrip()
            val charges = db.charges()
            val activeCharge = db.activeCharge()
            val stations = db.stations()
            val ew = Recorder.energyWindow(activeTrip?.startMs ?: (now - 3_600_000L))
            val data = JSONObject().apply {
                put("reason", reason)
                put("nowMs", now)
                put("tripsTotal", trips.size)
                put("tripsDone", doneTrips.size)
                put("tripsDoneKm", doneTrips.sumOf { it.km.toDouble() })
                put("tripsWithDiag", doneTrips.count { it.hasDiag && it.km >= 1f })
                put("chargesTotal", charges.size)
                put("chargesDone", charges.count { !it.active })
                put("stationsCount", stations.size)
                put("defaultPrice", db.defaultPrice)
                put("baseStationRaw", db.baseStationRaw() ?: JSONObject.NULL)
                put("baseKwhPrice", db.baseKwhPrice())
                put("costPerKm", db.costPerKm() ?: JSONObject.NULL)
                put("activeTrip", activeTrip?.let {
                    JSONObject().apply {
                        put("id", it.id); put("km", it.km); put("soc0", it.soc0); put("soc1", it.soc1)
                        put("kwh", it.kwh); put("driveSec", it.driveSec); put("maxKmh", it.maxKmh)
                    }
                } ?: JSONObject.NULL)
                put("activeCharge", activeCharge?.let {
                    JSONObject().apply {
                        put("id", it.id); put("type", it.type); put("soc0", it.soc0); put("soc1", it.soc1)
                        put("kwh", it.kwh); put("peakKw", it.peakKw)
                    }
                } ?: JSONObject.NULL)
                put("energyWin", JSONObject().apply {
                    put("driveKwh", ew.driveKwh); put("parkKwh", ew.parkKwh); put("regenKwh", ew.regenKwh)
                    put("km", ew.km); put("hours", ew.hours)
                })
                val last3 = JSONArray()
                doneTrips.take(3).forEach { t ->
                    last3.put(JSONObject().apply {
                        put("id", t.id); put("startMs", t.startMs); put("endMs", t.endMs ?: 0L)
                        put("odo0", t.odo0); put("odo1", t.odo1); put("km", t.km)
                        put("soc0", t.soc0); put("soc1", t.soc1); put("kwh", t.kwh)
                        put("maxKmh", t.maxKmh); put("hardAcc", t.hardAcc); put("hardBrk", t.hardBrk)
                    })
                }
                put("last3Trips", last3)
            }
            logEvent("METRICS", "snapshot", data)
        }
    }

    private fun appendLine(prefix: String, now: Long, line: String) {
        val day = formatDay(now)
        var target = File(dir, "${prefix}_$day.jsonl")
        if (target.exists() && target.length() >= MAX_FILE_BYTES) {
            // Rotaciona e já compacta o bloco cheio
            var idx = 1
            while (File(dir, "${prefix}_${day}_$idx.jsonl.gz").exists() || File(dir, "${prefix}_${day}_$idx.jsonl").exists()) {
                idx++
            }
            val rotated = File(dir, "${prefix}_${day}_$idx.jsonl")
            if (target.renameTo(rotated)) {
                gzipFile(rotated)
            }
            target = File(dir, "${prefix}_$day.jsonl")
        }
        FileOutputStream(target, true).bufferedWriter().use { w ->
            w.write(line)
            w.newLine()
        }
    }

    private fun maybeMaintain(now: Long) {
        if (now - lastMaintMs < 5 * 60_000L) return
        lastMaintMs = now
        enforceQuota(force = false)
    }

    private fun gzipFile(src: File): Boolean = runCatching {
        val dst = File(src.parentFile, src.name + ".gz")
        FileInputStream(src).use { input ->
            GZIPOutputStream(BufferedOutputStream(FileOutputStream(dst))).use { gz ->
                input.copyTo(gz, bufferSize = 16_384)
            }
        }
        src.delete()
        true
    }.getOrDefault(false)

    private fun pushRecent(line: String) {
        recent.addFirst(line)
        while (recent.size > 25) recent.removeLast()
    }

    private fun brief(data: JSONObject?): String {
        if (data == null || data.length() == 0) return ""
        val sb = StringBuilder(" · ")
        val keys = data.keys()
        var shown = 0
        while (keys.hasNext() && shown < 4) {
            val k = keys.next()
            val v = data.opt(k)
            if (v is JSONObject || v is JSONArray) continue
            if (shown > 0) sb.append(", ")
            sb.append(k).append('=').append(v)
            shown++
        }
        return if (shown > 0) sb.toString() else ""
    }

    private fun formatDay(ms: Long): String = synchronized(dayFmt) { dayFmt.format(Date(ms)) }
    private fun formatIso(ms: Long): String = synchronized(tsFmt) { tsFmt.format(Date(ms)) }
    private fun formatUi(ms: Long): String = synchronized(uiFmt) { uiFmt.format(Date(ms)) }
}
