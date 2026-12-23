package com.energiaex2.app.car

import android.car.Car
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.IBinder
import android.os.Parcel
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import com.energiaex2.app.BuildConfig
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
import java.io.File

data class MediaNowState(
    val title: String = "Nenhuma mídia ativa",
    val subtitle: String = "Toque em Play ou abra o rádio FM",
    val isPlaying: Boolean = false,
    val carPlayActive: Boolean = false,
    val androidAutoActive: Boolean = false,
)

data class AudioVolState(
    val current: Int = 18,
    val max: Int = 30,
)

/**
 * Controla funções de sistema da central Flyme Auto / Android 9 usadas pelo Dash:
 * - Volume via CarAudioManager (com fallback para AudioManager)
 * - Mídia via MediaSessionManager + teclas de mídia
 * - Atalhos para Apple CarPlay, Android Auto, Rádio FM, App Energia Geely e Câmera 360°
 * - Ativação/desativação do Dash como Launcher (.Home)
 * - Desligamento real do backlight da tela (/sys/.../control_backlight_status)
 */
object DashSystemController {
    private const val TAG = "DashSysCtrl"
    private const val HOME_ALIAS = "com.energiaex2.app.Home"
    private const val PKG_CARPLAY = "com.njda.carplay"
    private const val PKG_ANDROID_AUTO = "com.njda.aauto"
    private const val PKG_PROJECTION_ADAPTER = "com.njda.adapter"
    private const val ACT_CARPLAY_MAIN = "com.njda.adapter.view.CarplayMainActivity"
    private const val ACT_AUTO_MAIN = "com.njda.adapter.view.AutoMainActivity"
    private const val ACTION_CP_FOREGROUND = "com.bd.systemui.cp.foreground"
    private const val ACTION_AA_FOREGROUND = "com.bd.systemui.aa.foreground"
    private const val ACTION_CP_BROADCAST = "com.njda.carplay.broadcast"
    private const val ACTION_AA_BROADCAST = "com.njda.aauto.broadcast"
    private const val ACTION_BT_CONNECT_SETTINGS = "com.flyme.auto.intent.action.ACTION_BLUETOOTH_SETTINGS"
    private const val IFACE_CP_CONN = "com.njda.adapter.carplay.connection.IConnectionManager"
    private const val IFACE_AA_CONN = "com.njda.adapter.androidauto.connection.IConnectionManager"
    private const val TX_IS_CONNECTED = 3
    private const val TX_REQUEST_FOREGROUND = 4
    private const val PKG_FM_RADIO = "com.flyme.auto.localmusic.radio"
    private const val PKG_GEELY_ENERGY = "com.flyme.auto.energy"
    private const val PKG_CLIMATE_APP = "com.flyme.auto.hvac"
    private const val ACT_CLIMATE_HOME = "com.flyme.auto.hvac.home.HvacHomeActivity"
    private const val PKG_CAMERA_360 = "com.ecarx.parking"
    private const val BACKLIGHT_SYSFS = "/sys/devices/platform/11007000.i2c/i2c-0/0-002d/control_backlight_status"

    private val _media = MutableStateFlow(
        if (BuildConfig.DEMO) MediaNowState("Midnight City", "M83 · Spotify", isPlaying = true, carPlayActive = true)
        else MediaNowState()
    )
    val media: StateFlow<MediaNowState> = _media

    private val _volume = MutableStateFlow(AudioVolState())
    val volume: StateFlow<AudioVolState> = _volume

    private val _homeEnabled = MutableStateFlow(false)
    val homeEnabled: StateFlow<Boolean> = _homeEnabled

    private val _screenOff = MutableStateFlow(false)
    val screenOff: StateFlow<Boolean> = _screenOff

    private var appCtx: Context? = null
    private var job: Job? = null
    private var car: Car? = null
    private var carAudioMgr: Any? = null
    private var mediaGroupId: Int = 0
    private var maxGroupVol: Int = 30
    @Volatile private var lastVolWriteMs: Long = 0L
    @Volatile private var cpConnBinder: IBinder? = null
    @Volatile private var aaConnBinder: IBinder? = null
    private var projectionBound = false

    private val cpServiceConn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            cpConnBinder = service
            appCtx?.let { ctx -> scope.launch { runCatching { pollMedia(ctx) } } }
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            cpConnBinder = null
        }
    }

    private val aaServiceConn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            aaConnBinder = service
            appCtx?.let { ctx -> scope.launch { runCatching { pollMedia(ctx) } } }
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            aaConnBinder = null
        }
    }

    private val projectionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val ctx = appCtx ?: context?.applicationContext ?: return
            scope.launch { runCatching { pollMedia(ctx) } }
        }
    }

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, t ->
            Log.w(TAG, "Erro no DashSystemController", t)
        }
    )

    @Synchronized
    fun start(context: Context) {
        val app = context.applicationContext
        appCtx = app
        _homeEnabled.value = isHomeAliasEnabled(app)
        if (job != null) return
        if (BuildConfig.DEMO) return
        bindProjectionServices(app)
        job = scope.launch {
            initCarAudio(app)
            while (isActive) {
                if (cpConnBinder?.isBinderAlive != true || aaConnBinder?.isBinderAlive != true) {
                    bindProjectionServices(app)
                }
                runCatching { pollVolume(app) }
                runCatching { pollMedia(app) }
                delay(1_200L)
            }
        }
    }

    private fun bindProjectionServices(ctx: Context) {
        if (!projectionBound) {
            projectionBound = true
            runCatching {
                val filter = IntentFilter().apply {
                    addAction(ACTION_CP_BROADCAST)
                    addAction(ACTION_AA_BROADCAST)
                }
                ctx.registerReceiver(projectionReceiver, filter)
            }
        }
        if (cpConnBinder?.isBinderAlive != true) {
            runCatching {
                val i = Intent("carplay.connection.service")
                    .setPackage(PKG_PROJECTION_ADAPTER)
                    .putExtra("pkgName", ctx.packageName)
                ctx.bindService(i, cpServiceConn, Context.BIND_AUTO_CREATE)
            }
        }
        if (aaConnBinder?.isBinderAlive != true) {
            runCatching {
                val i = Intent("androidauto.connection.service")
                    .setPackage(PKG_PROJECTION_ADAPTER)
                    .putExtra("pkgName", ctx.packageName)
                ctx.bindService(i, aaServiceConn, Context.BIND_AUTO_CREATE)
            }
        }
    }

    private fun queryProjectionConnected(binder: IBinder?, iface: String): Boolean? {
        if (binder == null || !binder.isBinderAlive) return null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(iface)
            binder.transact(TX_IS_CONNECTED, data, reply, 0)
            reply.readException()
            reply.readInt() != 0
        } catch (_: Throwable) {
            null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun requestProjectionForeground(binder: IBinder?, iface: String): Boolean {
        if (binder == null || !binder.isBinderAlive) return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(iface)
            data.writeString("")
            data.writeInt(0)
            binder.transact(TX_REQUEST_FOREGROUND, data, reply, 0)
            reply.readException()
            true
        } catch (_: Throwable) {
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    // ---------- Volume ----------

    private fun initCarAudio(ctx: Context) {
        runCatching {
            val c = car ?: Car.createCar(ctx).also { car = it }
            val am = c.getCarManager(Car.AUDIO_SERVICE) ?: return
            carAudioMgr = am
            val gid = runCatching {
                am.javaClass.getMethod("getVolumeGroupIdForUsage", Integer.TYPE).invoke(am, 1) as? Int
            }.getOrNull() ?: 0
            mediaGroupId = gid
            val maxV = runCatching {
                am.javaClass.getMethod("getGroupMaxVolume", Integer.TYPE).invoke(am, gid) as? Int
            }.getOrNull()
            if (maxV != null && maxV > 0) maxGroupVol = maxV
        }.onFailure {
            Log.d(TAG, "CarAudioManager indisponível, usando AudioManager: ${it.message}")
        }
    }

    private fun pollVolume(ctx: Context) {
        if (SystemClock.uptimeMillis() - lastVolWriteMs < 1_500L) return
        val cam = carAudioMgr
        if (cam != null) {
            val cur = runCatching {
                cam.javaClass.getMethod("getGroupVolume", Integer.TYPE).invoke(cam, mediaGroupId) as? Int
            }.getOrNull()
            if (cur != null) {
                _volume.value = AudioVolState(cur.coerceIn(0, maxGroupVol), maxGroupVol)
                return
            }
        }
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        _volume.value = AudioVolState(cur, max)
    }

    fun setVolume(value: Int) {
        val max = _volume.value.max.coerceAtLeast(1)
        val target = value.coerceIn(0, max)
        lastVolWriteMs = SystemClock.uptimeMillis()
        _volume.value = AudioVolState(target, max)
        if (BuildConfig.DEMO) return
        val ctx = appCtx ?: return
        scope.launch {
            val cam = carAudioMgr
            var ok = false
            if (cam != null) {
                ok = runCatching {
                    cam.javaClass.getMethod("setGroupVolume", Integer.TYPE, Integer.TYPE, Integer.TYPE)
                        .invoke(cam, mediaGroupId, target, 0)
                    true
                }.getOrDefault(false)
            }
            if (!ok) {
                runCatching {
                    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    am?.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                }
            }
        }
    }

    fun stepVolume(delta: Int) = setVolume(_volume.value.current + delta)

    // ---------- Mídia ----------

    private fun pollMedia(ctx: Context) {
        var title = _media.value.title
        var sub = _media.value.subtitle
        var playing = false
        var cpActive = false
        var aaActive = false

        val msm = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        val controllers: List<MediaController> = runCatching {
            msm?.getActiveSessions(null).orEmpty()
        }.getOrElse { emptyList() }

        val active = controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers.firstOrNull()

        if (active != null) {
            val md = active.metadata
            val t = md?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
            val art = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
                ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }
            val appName = runCatching {
                val ai = ctx.packageManager.getApplicationInfo(active.packageName, 0)
                ctx.packageManager.getApplicationLabel(ai).toString()
            }.getOrNull()
            title = t ?: appName ?: "Mídia ativa"
            sub = listOfNotNull(art, appName?.takeIf { it != title }).joinToString(" · ").ifEmpty { "Tocando agora" }
            playing = active.playbackState?.state == PlaybackState.STATE_PLAYING
            if (active.packageName.contains("carplay", ignoreCase = true)) cpActive = true
            if (active.packageName.contains("aauto", ignoreCase = true) || active.packageName.contains("gearhead", ignoreCase = true)) aaActive = true
        } else {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            playing = am?.isMusicActive == true
            if (!playing) {
                title = "Nenhuma mídia ativa"
                sub = "Toque em Play ou abra o rádio FM"
            }
        }

        // Consulta o estado real de conexão direto nos serviços AIDL do adaptador CarPlay / Android Auto.
        val cpBinderState = queryProjectionConnected(cpConnBinder, IFACE_CP_CONN)
        val aaBinderState = queryProjectionConnected(aaConnBinder, IFACE_AA_CONN)
        if (cpBinderState != null) cpActive = cpBinderState
        if (aaBinderState != null) aaActive = aaBinderState
        // Evita ambos acesos ao mesmo tempo caso o MediaSession anterior ainda esteja em cache.
        if (cpActive && aaActive) {
            if (cpBinderState == true && aaBinderState != true) aaActive = false
            else if (aaBinderState == true && cpBinderState != true) cpActive = false
        }

        _media.value = MediaNowState(
            title = title,
            subtitle = sub,
            isPlaying = playing,
            carPlayActive = cpActive,
            androidAutoActive = aaActive,
        )
    }

    fun mediaPrev() = dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    fun mediaNext() = dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
    fun mediaPlayPause() {
        if (BuildConfig.DEMO) {
            val cur = _media.value
            _media.value = cur.copy(isPlaying = !cur.isPlaying)
            return
        }
        dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    }

    private fun dispatchMediaKey(keyCode: Int) {
        if (BuildConfig.DEMO) return
        val ctx = appCtx ?: return
        scope.launch {
            val msm = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            val ctrl = runCatching { msm?.getActiveSessions(null)?.firstOrNull() }.getOrNull()
            if (ctrl != null) {
                val handled = runCatching {
                    when (keyCode) {
                        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> ctrl.transportControls.skipToPrevious()
                        KeyEvent.KEYCODE_MEDIA_NEXT -> ctrl.transportControls.skipToNext()
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                            if (ctrl.playbackState?.state == PlaybackState.STATE_PLAYING) ctrl.transportControls.pause()
                            else ctrl.transportControls.play()
                        }
                    }
                    true
                }.getOrDefault(false)
                if (handled) return@launch
            }
            runCatching {
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@launch
                val now = SystemClock.uptimeMillis()
                am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
                am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
            }
        }
    }

    // ---------- Apps externos da central ----------

    fun launchCarPlay(ctx: Context): Boolean {
        val connected = queryProjectionConnected(cpConnBinder, IFACE_CP_CONN) ?: _media.value.carPlayActive
        if (connected) {
            runCatching { ctx.sendBroadcast(Intent(ACTION_CP_FOREGROUND)) }
            scope.launch { requestProjectionForeground(cpConnBinder, IFACE_CP_CONN) }
            val started = runCatching {
                ctx.startActivity(
                    Intent(Intent.ACTION_MAIN)
                        .setClassName(PKG_PROJECTION_ADAPTER, ACT_CARPLAY_MAIN)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                )
                true
            }.getOrDefault(false)
            if (started) return true
        }
        if (launchPkg(ctx, PKG_CARPLAY, "com.apple.carplay")) return true
        val fallbackAct = runCatching {
            ctx.startActivity(
                Intent(Intent.ACTION_MAIN)
                    .setClassName(PKG_PROJECTION_ADAPTER, ACT_CARPLAY_MAIN)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            )
            true
        }.getOrDefault(false)
        return fallbackAct || openConnectivitySettings(ctx)
    }

    fun launchAndroidAuto(ctx: Context): Boolean {
        val connected = queryProjectionConnected(aaConnBinder, IFACE_AA_CONN) ?: _media.value.androidAutoActive
        if (connected) {
            runCatching { ctx.sendBroadcast(Intent(ACTION_AA_FOREGROUND)) }
            scope.launch { requestProjectionForeground(aaConnBinder, IFACE_AA_CONN) }
            val started = runCatching {
                ctx.startActivity(
                    Intent(Intent.ACTION_MAIN)
                        .setClassName(PKG_PROJECTION_ADAPTER, ACT_AUTO_MAIN)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                )
                true
            }.getOrDefault(false)
            if (started) return true
        }
        if (launchPkg(ctx, PKG_ANDROID_AUTO, "com.google.android.projection.gearhead")) return true
        val fallbackAct = runCatching {
            ctx.startActivity(
                Intent(Intent.ACTION_MAIN)
                    .setClassName(PKG_PROJECTION_ADAPTER, ACT_AUTO_MAIN)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            )
            true
        }.getOrDefault(false)
        return fallbackAct || openConnectivitySettings(ctx)
    }

    private fun openConnectivitySettings(ctx: Context): Boolean = runCatching {
        val intent = Intent(ACTION_BT_CONNECT_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        ctx.startActivity(intent)
        true
    }.getOrDefault(false)
    fun launchFmRadio(ctx: Context): Boolean = launchPkg(ctx, PKG_FM_RADIO, "com.flyme.auto.radio", "com.ecarx.radio")
    fun launchGeelyEnergy(ctx: Context): Boolean = launchPkg(ctx, PKG_GEELY_ENERGY, "com.geely.energy")

    fun launchClimateApp(ctx: Context): Boolean {
        val direct = runCatching {
            val intent = Intent("com.flyme.auto.hvac.action.ACTION_CLIMATE_HOME")
                .setClassName(PKG_CLIMATE_APP, ACT_CLIMATE_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            ctx.startActivity(intent)
            true
        }.getOrDefault(false)
        if (direct) return true
        return launchPkg(ctx, PKG_CLIMATE_APP)
    }

    fun launchCamera360(ctx: Context): Boolean {
        CarRepository.triggerCamera360Vhal()
        return launchPkg(ctx, PKG_CAMERA_360)
    }

    private fun launchPkg(ctx: Context, vararg pkgs: String): Boolean {
        val pm = ctx.packageManager
        for (p in pkgs) {
            val intent = pm.getLaunchIntentForPackage(p)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                val ok = runCatching { ctx.startActivity(intent); true }.getOrDefault(false)
                if (ok) return true
            }
        }
        return false
    }

    // ---------- Tela inicial (Launcher) ----------

    fun isHomeAliasEnabled(ctx: Context): Boolean {
        val cn = ComponentName(ctx.packageName, HOME_ALIAS)
        val st = runCatching { ctx.packageManager.getComponentEnabledSetting(cn) }
            .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        return st == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }

    fun setHomeLauncherEnabled(ctx: Context, enable: Boolean): Boolean {
        val pm = ctx.packageManager
        val cn = ComponentName(ctx.packageName, HOME_ALIAS)
        val ok = runCatching {
            pm.setComponentEnabledSetting(
                cn,
                if (enable) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
            if (enable && !BuildConfig.DEMO) {
                trySetPreferredHome(pm, cn)
            } else if (!enable && !BuildConfig.DEMO) {
                runCatching { pm.clearPackagePreferredActivities(ctx.packageName) }
            }
            true
        }.getOrElse {
            Log.w(TAG, "Falha ao alterar launcher ($enable)", it)
            false
        }
        _homeEnabled.value = isHomeAliasEnabled(ctx)
        return ok
    }

    private fun trySetPreferredHome(pm: PackageManager, target: ComponentName) {
        runCatching {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolved = pm.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            val set = resolved.map { ComponentName(it.activityInfo.packageName, it.activityInfo.name) }.toTypedArray()
            val filter = IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addCategory(Intent.CATEGORY_DEFAULT)
            }
            for (r in resolved) {
                runCatching { pm.clearPackagePreferredActivities(r.activityInfo.packageName) }
            }
            val m = pm.javaClass.getMethod(
                "addPreferredActivity",
                IntentFilter::class.java,
                Integer.TYPE,
                Array<ComponentName>::class.java,
                ComponentName::class.java,
            )
            m.invoke(pm, filter, IntentFilter.MATCH_CATEGORY_EMPTY, set, target)
        }.onFailure {
            Log.w(TAG, "addPreferredActivity opcional não aplicado: ${it.message}")
        }
    }

    // ---------- Tela desligada (Backlight real + overlay touch-to-wake) ----------

    fun turnScreenOff() {
        _screenOff.value = true
        if (!BuildConfig.DEMO) {
            scope.launch { writeBacklight(false) }
        }
    }

    fun wakeScreen() {
        _screenOff.value = false
        if (!BuildConfig.DEMO) {
            scope.launch { writeBacklight(true) }
        }
    }

    private fun writeBacklight(on: Boolean) {
        runCatching {
            val f = File(BACKLIGHT_SYSFS)
            if (f.exists()) f.writeText(if (on) "1" else "0")
        }.onFailure {
            Log.d(TAG, "Sysfs backlight não gravável: ${it.message}")
        }
    }
}
