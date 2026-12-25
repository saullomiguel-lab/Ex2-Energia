package com.energiaex2.app.data

import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.energiaex2.app.BuildConfig
import com.energiaex2.app.car.LocalAdbShell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class InstalledAppItem(
    val packageName: String,
    val label: String,
)

@Immutable
data class AppsCardSnapshot(
    val allApps: List<InstalledAppItem> = emptyList(),
    val favoritePkgs: List<String> = emptyList(),
    val recentPkgs: List<String> = emptyList(),
    val loaded: Boolean = false,
) {
    val favorites: List<InstalledAppItem>
        get() {
            val map = allApps.associateBy { it.packageName }
            return favoritePkgs.mapNotNull { map[it] }
        }

    /**
     * Garante ZERO repetição: nenhum app que esteja nos Favoritos aparece em Recentes.
     */
    val recentsDeduplicated: List<InstalledAppItem>
        get() {
            val favSet = favoritePkgs.toHashSet()
            val map = allApps.associateBy { it.packageName }
            val out = mutableListOf<InstalledAppItem>()
            val seen = HashSet<String>(favSet)
            for (pkg in recentPkgs) {
                if (pkg !in seen) {
                    map[pkg]?.let {
                        out += it
                        seen += pkg
                    }
                }
            }
            // Se ainda não houver recentes suficientes (ex: primeiro boot sem UsageStats),
            // completa com outros apps úteis instalados sem repetir os favoritos.
            if (out.size < 6) {
                for (app in allApps) {
                    if (app.packageName !in seen) {
                        out += app
                        seen += app.packageName
                        if (out.size >= 8) break
                    }
                }
            }
            return out
        }
}

/**
 * Gerenciador de Apps Favoritos & Recentes para o módulo modular de Apps do Dash.
 * - Carrega apps lançáveis e ícones de forma assíncrona em Dispatchers.IO com cache em memória.
 * - Lê apps recentes via UsageStatsManager + ActivityManager + fallback LocalAdbShell (dumpsys activity recents)
 *   para funcionar na central Android 9 mesmo sem permissão manual de Usage Access.
 * - Garante estritamente que Favoritos e Recentes nunca repitam o mesmo app.
 */
object AppLauncherHelper {
    const val KEY_FAV_APPS = "dash_fav_apps"
    private const val KEY_LOCAL_RECENTS = "dash_recent_apps_local"

    private val EXCLUDED_PKGS = setOf(
        "com.energiaex2.app",
        "com.energiaex2.app.emu",
        "com.android.systemui",
        "com.flyme.auto.launcher",
        "com.ecarx.launcher",
    )

    private val SMART_DEFAULT_HINTS = listOf(
        "waze",
        "maps",
        "spotify",
        "youtube",
        "music",
        "radio",
        "hvac",
        "energy",
        "settings",
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val iconCache = ConcurrentHashMap<String, ImageBitmap>()
    private val _snapshot = MutableStateFlow(AppsCardSnapshot())
    val snapshot: StateFlow<AppsCardSnapshot> = _snapshot

    @Volatile private var lastRefreshMs = 0L

    fun ensureLoaded(context: Context, db: Db, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && _snapshot.value.loaded && now - lastRefreshMs < 20_000L) return
        lastRefreshMs = now
        val appCtx = context.applicationContext
        scope.launch {
            runCatching {
                val pm = appCtx.packageManager
                val installed = queryLaunchableApps(pm, appCtx.packageName)
                val favs = loadFavorites(db, installed)
                val recents = queryRecentPackages(appCtx, db, installed.map { it.packageName }.toHashSet())
                _snapshot.value = AppsCardSnapshot(
                    allApps = installed,
                    favoritePkgs = favs,
                    recentPkgs = recents,
                    loaded = true,
                )
            }
        }
    }

    fun getIcon(context: Context, packageName: String): ImageBitmap? {
        iconCache[packageName]?.let { return it }
        return runCatching {
            val d = context.packageManager.getApplicationIcon(packageName)
            drawableToImageBitmap(d, 96).also { iconCache[packageName] = it }
        }.getOrNull()
    }

    fun launchApp(context: Context, db: Db, packageName: String) {
        recordLocalRecent(db, packageName)
        runCatching {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                context.startActivity(intent)
            }
        }
        // Atualiza recentes em memória imediatamente
        val cur = _snapshot.value
        val updatedRecents = (listOf(packageName) + cur.recentPkgs.filter { it != packageName }).take(14)
        _snapshot.value = cur.copy(recentPkgs = updatedRecents)
    }

    fun toggleFavorite(db: Db, packageName: String) {
        val cur = _snapshot.value
        val list = cur.favoritePkgs.toMutableList()
        if (packageName in list) {
            list.remove(packageName)
        } else {
            if (list.size < 8) list.add(packageName)
        }
        saveFavorites(db, list)
        _snapshot.value = cur.copy(favoritePkgs = list)
    }

    fun setFavorites(db: Db, pkgs: List<String>) {
        val clean = pkgs.distinct().take(8)
        saveFavorites(db, clean)
        _snapshot.value = _snapshot.value.copy(favoritePkgs = clean)
    }

    private fun queryLaunchableApps(pm: PackageManager, ownPkg: String): List<InstalledAppItem> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(intent, 0)
        val seen = HashSet<String>()
        val list = mutableListOf<InstalledAppItem>()
        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == ownPkg || pkg in EXCLUDED_PKGS || !seen.add(pkg)) continue
            val lbl = runCatching { ri.loadLabel(pm).toString().trim() }.getOrDefault(pkg)
            list += InstalledAppItem(pkg, lbl.ifBlank { pkg })
        }
        return list.sortedBy { it.label.lowercase() }
    }

    private fun loadFavorites(db: Db, installed: List<InstalledAppItem>): List<String> {
        val valid = installed.map { it.packageName }.toHashSet()
        val raw = db.setting(KEY_FAV_APPS)
        if (!raw.isNullOrBlank()) {
            val parsed = runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { i ->
                    arr.optString(i).takeIf { it.isNotBlank() && it in valid }
                }.distinct()
            }.getOrDefault(emptyList())
            if (parsed.isNotEmpty() || raw == "[]") return parsed
        }
        // Sugestão inteligente inicial (até 5 favoritos) na primeira abertura
        val picked = mutableListOf<String>()
        for (hint in SMART_DEFAULT_HINTS) {
            val match = installed.firstOrNull { app ->
                app.packageName !in picked &&
                    (app.packageName.contains(hint, ignoreCase = true) || app.label.contains(hint, ignoreCase = true))
            }
            if (match != null) {
                picked += match.packageName
                if (picked.size >= 5) break
            }
        }
        if (picked.size < 4) {
            for (app in installed) {
                if (app.packageName !in picked) {
                    picked += app.packageName
                    if (picked.size >= 4) break
                }
            }
        }
        return picked
    }

    private fun saveFavorites(db: Db, pkgs: List<String>) {
        val arr = JSONArray()
        pkgs.forEach { arr.put(it) }
        db.setSetting(KEY_FAV_APPS, arr.toString())
    }

    private fun recordLocalRecent(db: Db, pkg: String) {
        scope.launch {
            runCatching {
                val cur = loadLocalRecents(db).toMutableList()
                cur.remove(pkg)
                cur.add(0, pkg)
                val arr = JSONArray()
                cur.take(14).forEach { arr.put(it) }
                db.setSetting(KEY_LOCAL_RECENTS, arr.toString())
            }
        }
    }

    private fun loadLocalRecents(db: Db): List<String> {
        val raw = db.setting(KEY_LOCAL_RECENTS) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
        }.getOrDefault(emptyList())
    }

    private fun queryRecentPackages(ctx: Context, db: Db, validPkgs: Set<String>): List<String> {
        val ordered = LinkedHashSet<String>()
        // 1. Recentes registrados localmente pelo próprio toque no Dash (sempre instantâneo)
        loadLocalRecents(db).forEach { if (it in validPkgs) ordered += it }

        // 2. UsageStatsManager (últimos 7 dias)
        runCatching {
            val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            val end = System.currentTimeMillis()
            val stats = usm?.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, end - 7L * 86_400_000L, end)
            stats?.filter { it.lastTimeUsed > 0L && it.packageName in validPkgs }
                ?.sortedByDescending { it.lastTimeUsed }
                ?.forEach { ordered += it.packageName }
        }

        // 3. ActivityManager recentTasks (Android 9)
        @Suppress("DEPRECATION")
        runCatching {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am?.getRecentTasks(18, ActivityManager.RECENT_IGNORE_UNAVAILABLE)?.forEach { info ->
                val pkg = info.baseIntent?.component?.packageName
                if (pkg != null && pkg in validPkgs) ordered += pkg
            }
        }

        // 4. Fallback via LocalAdbShell (dumpsys activity recents) — funciona em 100% das centrais EX2
        if (!BuildConfig.DEMO && ordered.size < 8) {
            runCatching {
                val out = LocalAdbShell().execute(
                    "dumpsys activity recents | grep -E 'realActivity=|baseIntent=' | head -n 30",
                    ioTimeoutMs = 3_000,
                )
                val rx = Regex("([a-zA-Z0-9_]+(?:\\.[a-zA-Z0-9_]+)+)/")
                rx.findAll(out).forEach { m ->
                    val pkg = m.groupValues[1]
                    if (pkg in validPkgs) ordered += pkg
                }
            }
        }

        return ordered.toList()
    }

    private fun drawableToImageBitmap(drawable: Drawable, sizePx: Int): ImageBitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val b = drawable.bitmap
            if (b.width <= sizePx * 2 && b.height <= sizePx * 2) return b.asImageBitmap()
            return Bitmap.createScaledBitmap(b, sizePx, sizePx, true).asImageBitmap()
        }
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bmp.asImageBitmap()
    }
}
