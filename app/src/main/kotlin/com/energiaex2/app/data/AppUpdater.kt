package com.energiaex2.app.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.Log
import com.energiaex2.app.BuildConfig
import com.energiaex2.app.MainActivity
import com.energiaex2.app.car.LocalAdbShell
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class AppRelease(
    val version: String,
    val title: String,
    val notes: String,
    val apkUrl: String,
    val sizeBytes: Long,
    val htmlUrl: String,
)

data class UpdateUiState(
    val checking: Boolean = false,
    val downloading: Boolean = false,
    val installing: Boolean = false,
    val progress: Float = 0f,
    val latest: AppRelease? = null,
    val hasUpdate: Boolean = false,
    val showPopup: Boolean = false,
    val statusText: String = "",
    val errorText: String? = null,
    val autoCheck: Boolean = true,
) {
    val busy: Boolean get() = checking || downloading || installing
}

/**
 * Verificador e instalador de atualizações via GitHub Releases (saullomiguel-lab/Ex2-Energia).
 *
 * - Consulta a API pública do GitHub ao iniciar (respeitando intervalo de 6 h) ou sob demanda.
 * - Exibe popup discreto quando há versão mais nova que [BuildConfig.VERSION_NAME].
 * - Baixa o APK com progresso real e instala silenciosamente via PackageInstaller
 *   (com fallback para pm install-create/write/commit como app de sistema).
 */
object AppUpdater {
    private const val TAG = "AppUpdater"
    private const val REPO = "saullomiguel-lab/Ex2-Energia"
    private const val LATEST_API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val INSTALL_ACTION = "com.energiaex2.app.INSTALL_RESULT"
    private const val CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L

    private const val KEY_AUTO = "upd_auto"
    private const val KEY_LAST_CHECK = "upd_last_check_ms"
    private const val KEY_CACHED = "upd_cached_json"
    private const val KEY_DISMISSED = "upd_dismissed_ver"

    private val _state = MutableStateFlow(UpdateUiState())
    val state: StateFlow<UpdateUiState> = _state

    @Volatile private var started = false
    @Volatile private var receiverRegistered = false
    @Volatile private var pendingApkPath: String? = null
    private var appCtx: Context? = null

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, t ->
            Log.w(TAG, "Erro no AppUpdater", t)
            _state.value = _state.value.copy(
                checking = false,
                downloading = false,
                installing = false,
                errorText = t.message ?: "Erro ao verificar atualização",
            )
        }
    )

    private val installReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
            val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
            when (status) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                    if (confirm != null) {
                        confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(confirm) }
                    }
                }
                PackageInstaller.STATUS_SUCCESS -> {
                    _state.value = _state.value.copy(
                        downloading = false,
                        installing = false,
                        progress = 1f,
                        statusText = "Atualizado! O app vai reiniciar.",
                        errorText = null,
                        showPopup = false,
                    )
                }
                else -> {
                    Log.w(TAG, "PackageInstaller recusou ($status): $msg — tentando fallback pm")
                    val path = pendingApkPath
                    if (path != null && File(path).exists()) {
                        scope.launch { shellInstall(path) }
                    } else {
                        _state.value = _state.value.copy(
                            downloading = false,
                            installing = false,
                            errorText = "Não deu para instalar ($status)",
                        )
                    }
                }
            }
        }
    }

    @Synchronized
    fun start(context: Context) {
        val app = context.applicationContext
        appCtx = app
        if (!receiverRegistered) {
            receiverRegistered = true
            runCatching { app.registerReceiver(installReceiver, IntentFilter(INSTALL_ACTION)) }
        }
        if (started) return
        started = true

        val db = runCatching { Db.get(app) }.getOrNull()
        val auto = (db?.setting(KEY_AUTO) ?: "1") != "0"
        val cached = loadCached(db)
        val dismissed = db?.setting(KEY_DISMISSED)
        val hasUpd = cached != null && isNewer(cached.version, BuildConfig.VERSION_NAME)
        _state.value = _state.value.copy(
            autoCheck = auto,
            latest = cached,
            hasUpdate = hasUpd,
            showPopup = hasUpd && cached?.version != dismissed,
        )

        if (auto && !BuildConfig.DEMO) {
            val lastMs = db?.setting(KEY_LAST_CHECK)?.toLongOrNull() ?: 0L
            if (System.currentTimeMillis() - lastMs >= CHECK_INTERVAL_MS || cached == null) {
                check(app, manual = false)
            }
        }
    }

    fun setAutoCheck(context: Context, enabled: Boolean) {
        _state.value = _state.value.copy(autoCheck = enabled)
        val app = context.applicationContext
        scope.launch {
            runCatching { Db.get(app).setSetting(KEY_AUTO, if (enabled) "1" else "0") }
        }
    }

    fun dismissPopup(context: Context) {
        val ver = _state.value.latest?.version
        _state.value = _state.value.copy(showPopup = false)
        if (ver != null) {
            val app = context.applicationContext
            scope.launch {
                runCatching { Db.get(app).setSetting(KEY_DISMISSED, ver) }
            }
        }
    }

    fun check(context: Context, manual: Boolean) {
        val app = context.applicationContext
        appCtx = app
        if (_state.value.busy) return

        if (!isOnline(app)) {
            if (manual) {
                _state.value = _state.value.copy(
                    checking = false,
                    statusText = "",
                    errorText = "Sem internet agora",
                )
            }
            return
        }

        _state.value = _state.value.copy(
            checking = true,
            errorText = null,
            statusText = if (manual) "Procurando atualização…" else _state.value.statusText,
        )

        scope.launch {
            val db = runCatching { Db.get(app) }.getOrNull()
            val rel = fetchLatestRelease()
            if (rel == null) {
                _state.value = _state.value.copy(
                    checking = false,
                    statusText = "",
                    errorText = if (manual) "Não foi possível consultar o GitHub agora." else null,
                )
                return@launch
            }
            saveCached(db, rel)
            runCatching { db?.setSetting(KEY_LAST_CHECK, System.currentTimeMillis().toString()) }

            val newer = isNewer(rel.version, BuildConfig.VERSION_NAME)
            val dismissed = db?.setting(KEY_DISMISSED)
            _state.value = _state.value.copy(
                checking = false,
                latest = rel,
                hasUpdate = newer,
                showPopup = newer && (manual || rel.version != dismissed),
                statusText = if (newer) "Nova versão disponível: v${rel.version}" else "Você já está na versão mais recente.",
                errorText = null,
            )
        }
    }

    fun downloadAndInstall(context: Context, release: AppRelease) {
        val app = context.applicationContext
        appCtx = app
        if (_state.value.busy) return
        if (release.apkUrl.isBlank()) {
            _state.value = _state.value.copy(errorText = "Nenhum APK encontrado nesta versão.")
            return
        }
        if (!isOnline(app)) {
            _state.value = _state.value.copy(errorText = "Sem internet agora")
            return
        }

        _state.value = _state.value.copy(
            downloading = true,
            installing = false,
            progress = 0f,
            errorText = null,
            statusText = "Baixando a versão ${release.version}…",
        )

        scope.launch {
            val apkFile = File(app.cacheDir, "energia_ex2_update.apk")
            val ok = downloadFile(release.apkUrl, apkFile, release.sizeBytes) { p ->
                _state.value = _state.value.copy(progress = p)
            }
            if (!ok || !apkFile.exists() || apkFile.length() < 100_000L) {
                _state.value = _state.value.copy(
                    downloading = false,
                    installing = false,
                    errorText = "Falha ao baixar o APK da atualização.",
                )
                return@launch
            }
            pendingApkPath = apkFile.absolutePath
            _state.value = _state.value.copy(
                downloading = false,
                installing = true,
                progress = 1f,
                statusText = "Instalando a versão ${release.version}…",
            )
            // Caminho 1 (preferencial na central EX2): ADB local root instala com -r,
            // compila ART AOT (speed = 60 FPS) e reabre o Energia EX2 automaticamente!
            val launchedAdb = tryAdbSelfUpdate(apkFile.absolutePath)
            if (launchedAdb) {
                _state.value = _state.value.copy(
                    statusText = "Instalando e otimizando… o app vai reabrir sozinho.",
                )
                return@launch
            }
            // Caminho 2 (central sem ADB local): agenda reabertura segura e usa PackageInstaller silencioso
            schedulePostUpdateRelaunch(app)
            val committed = installViaPackageInstaller(app, apkFile)
            if (!committed) {
                shellInstall(apkFile.absolutePath)
            }
        }
    }

    private fun fetchLatestRelease(): AppRelease? = runCatching {
        val conn = (URL(LATEST_API).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "EnergiaEX2/${BuildConfig.VERSION_NAME}")
        }
        val body = try {
            if (conn.responseCode != 200) return null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
        val root = JSONObject(body)
        val tag = root.optString("tag_name").trim().removePrefix("v").removePrefix("V")
        if (tag.isBlank()) return null
        val title = root.optString("name").ifBlank { "v$tag" }
        val notes = root.optString("body").trim()
        val htmlUrl = root.optString("html_url")
        val assets = root.optJSONArray("assets")
        var apkUrl = ""
        var apkSize = 0L
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                val name = a.optString("name")
                if (name.endsWith(".apk", ignoreCase = true) && !name.contains("-emu", ignoreCase = true)) {
                    apkUrl = a.optString("browser_download_url")
                    apkSize = a.optLong("size", 0L)
                    break
                }
            }
        }
        AppRelease(
            version = tag,
            title = title,
            notes = notes,
            apkUrl = apkUrl,
            sizeBytes = apkSize,
            htmlUrl = htmlUrl,
        )
    }.getOrNull()

    private fun downloadFile(urlStr: String, dest: File, expectedSize: Long, onProgress: (Float) -> Unit): Boolean = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "EnergiaEX2/${BuildConfig.VERSION_NAME}")
        }
        try {
            if (conn.responseCode !in 200..299) return false
            val total = conn.contentLengthLong.takeIf { it > 0L } ?: expectedSize
            var readTotal = 0L
            val buf = ByteArray(16 * 1024)
            conn.inputStream.use { input ->
                FileOutputStream(dest).use { out ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        readTotal += n
                        if (total > 0L) {
                            onProgress((readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                    out.flush()
                }
            }
            true
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(false)

    /**
     * Auto-atualização completa via adbd root local (127.0.0.1:5555):
     * copia o APK para /data/local/tmp, dispara script desacoplado (setsid) que sobrevive
     * ao encerramento do processo durante pm install -r, compila ART AOT (speed) para manter
     * 60 FPS e reabre o Energia EX2 automaticamente após concluir.
     */
    private fun tryAdbSelfUpdate(apkPath: String): Boolean = runCatching {
        val adb = LocalAdbShell()
        val safePath = apkPath.replace("\"", "")
        val tmpApk = "/data/local/tmp/ex2_ota.apk"
        val logFile = "/data/local/tmp/ex2_ota.log"
        val copyRes = adb.execute("cp \"$safePath\" $tmpApk && chmod 644 $tmpApk && test -s $tmpApk && echo COPIED")
        if (!copyRes.contains("COPIED")) return false

        val script = "sleep 1; " +
            "pm install -r $tmpApk >$logFile 2>&1 && " +
            "cmd package compile -m speed -f com.energiaex2.app >>$logFile 2>&1; " +
            "rm -f $tmpApk; " +
            "am start -n com.energiaex2.app/.MainActivity >>$logFile 2>&1"
        val launchRes = adb.execute("setsid sh -c '$script' </dev/null >/dev/null 2>&1 & echo LAUNCHED")
        launchRes.contains("LAUNCHED")
    }.onFailure {
        Log.w(TAG, "ADB self-update indisponível, usando PackageInstaller: ${it.message}")
    }.getOrDefault(false)

    private fun schedulePostUpdateRelaunch(ctx: Context) {
        runCatching {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val launch = Intent(ctx, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pi = PendingIntent.getActivity(ctx, 9021, launch, PendingIntent.FLAG_UPDATE_CURRENT)
            am.setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 7_000L, pi)
        }
    }

    private fun installViaPackageInstaller(ctx: Context, apk: File): Boolean = runCatching {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        val sessionId = pi.createSession(params)
        pi.openSession(sessionId).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                FileInputStream(apk).use { input ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                    }
                    session.fsync(out)
                }
            }
            val intent = Intent(INSTALL_ACTION).setPackage(ctx.packageName)
            val piFlags = PendingIntent.FLAG_UPDATE_CURRENT
            val sender = PendingIntent.getBroadcast(ctx, sessionId, intent, piFlags).intentSender
            session.commit(sender)
        }
        true
    }.onFailure {
        Log.w(TAG, "PackageInstaller falhou: ${it.message}")
    }.getOrDefault(false)

    private fun shellInstall(path: String) {
        val cmd = """
            SZ=${'$'}(wc -c < "$path");
            SID=${'$'}(pm install-create -r -t 2>/dev/null | tr -dc '0-9');
            if [ -n "${'$'}SID" ]; then
              cat "$path" | pm install-write -S "${'$'}SZ" "${'$'}SID" base - >/dev/null 2>&1;
              OUT=${'$'}(pm install-commit "${'$'}SID" 2>&1);
              echo "${'$'}OUT";
            else
              pm install -r -t "$path" 2>&1;
            fi
        """.trimIndent().replace("\n", " ")
        val out = runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf("sh", "-c", cmd))
            val res = proc.inputStream.bufferedReader().use { it.readText() }
            proc.waitFor()
            res
        }.getOrDefault("")
        if (out.contains("Success", ignoreCase = true)) {
            _state.value = _state.value.copy(
                downloading = false,
                installing = false,
                progress = 1f,
                statusText = "Atualizado! O app vai reiniciar.",
                errorText = null,
                showPopup = false,
            )
        } else {
            _state.value = _state.value.copy(
                downloading = false,
                installing = false,
                errorText = "Não deu para instalar",
            )
        }
    }

    private fun isOnline(ctx: Context): Boolean = runCatching {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)

    fun isNewer(remote: String, current: String): Boolean {
        val a = remote.trim().removePrefix("v").removePrefix("V").split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val b = current.trim().removePrefix("v").removePrefix("V").split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val n = maxOf(a.size, b.size)
        for (i in 0 until n) {
            val va = a.getOrElse(i) { 0 }
            val vb = b.getOrElse(i) { 0 }
            if (va != vb) return va > vb
        }
        return false
    }

    private fun loadCached(db: Db?): AppRelease? {
        val raw = runCatching { db?.setting(KEY_CACHED) }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
        return runCatching {
            val o = JSONObject(raw)
            AppRelease(
                version = o.getString("v"),
                title = o.optString("t"),
                notes = o.optString("n"),
                apkUrl = o.optString("u"),
                sizeBytes = o.optLong("s", 0L),
                htmlUrl = o.optString("p"),
            )
        }.getOrNull()
    }

    private fun saveCached(db: Db?, r: AppRelease) {
        if (db == null) return
        runCatching {
            val o = JSONObject()
                .put("v", r.version)
                .put("t", r.title)
                .put("n", r.notes)
                .put("u", r.apkUrl)
                .put("s", r.sizeBytes)
                .put("p", r.htmlUrl)
            db.setSetting(KEY_CACHED, o.toString())
        }
    }
}
