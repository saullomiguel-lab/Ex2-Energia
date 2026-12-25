package com.energiaex2.app

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Process
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import com.energiaex2.app.car.DashSystemController
import com.energiaex2.app.data.AppUpdater
import com.energiaex2.app.data.Db
import com.energiaex2.app.data.DiagLogger
import com.energiaex2.app.data.RecorderService
import com.energiaex2.app.data.WeatherLocationManager
import com.energiaex2.app.ui.App
import com.energiaex2.app.ui.AppState
import com.energiaex2.app.ui.EnergiaTheme
import com.energiaex2.app.ui.I18n
import com.energiaex2.app.ui.LocalAppLang
import com.energiaex2.app.ui.T
import com.energiaex2.app.ui.View

class MainActivity : ComponentActivity() {
    private lateinit var appState: AppState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { DiagLogger.installCrashHandler(this) }

        val db = Db.get(this)
        I18n.sync(this, db.setting("app_lang"))
        val launchedAsHome = intent?.hasCategory(Intent.CATEGORY_HOME) == true
        appState = AppState(db, initialView = if (launchedAsHome) View.Dash else View.Trips)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (DashSystemController.screenOff.value) {
                    DashSystemController.wakeScreen()
                    return
                }
                if (appState.view == View.Dash) {
                    if (!DashSystemController.isHomeAliasEnabled(this@MainActivity)) {
                        appState.go(View.Trips)
                    }
                } else if (appState.view != View.Trips) {
                    appState.go(View.Trips)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        setContent {
            val ver by db.version.collectAsState()
            val themePref = remember(ver) { db.setting("dash_theme") ?: "auto" }
            val langPref = remember(ver) { db.setting("app_lang") ?: "auto" }
            SideEffect { I18n.sync(this@MainActivity, langPref) }
            val appLang by I18n.code.collectAsState()
            val sysDark = isSystemInDarkTheme()
            val dark = when (themePref) {
                "dark" -> true
                "light" -> false
                else -> sysDark
            }
            EnergiaTheme(dark = dark) {
                SystemBarsColor(window)
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    // Escala tudo proporcionalmente à largura da janela (pensado em 1280 dp),
                    // para ficar idêntico na tela 1920x1080 do EX2 (1.5x) e em telas menores.
                    val wPx = constraints.maxWidth.toFloat()
                    val d = remember(wPx) { Density(wPx / DESIGN_WIDTH, 1f) }
                    CompositionLocalProvider(
                        LocalDensity provides d,
                        LocalAppLang provides appLang,
                    ) { App(appState) }
                }
            }
        }

        // Inicia os serviços de gravação, áudio/mídia, clima e atualizações após o primeiro frame para abrir instantaneamente.
        window.decorView.post {
            runCatching { RecorderService.ensure(this@MainActivity) }
            runCatching { DashSystemController.start(this@MainActivity) }
            runCatching { WeatherLocationManager.start(this@MainActivity) }
            runCatching { AppUpdater.start(this@MainActivity) }
            ensureAotSpeedCompile(db)
        }
    }

    /**
     * Frente 1 — Garante compilação nativa ARM64 (dex2oat -m speed) silenciosamente em qualquer EX2
     * (mesmo instalado via APK/pendrive/Sapo sem PC). Sempre verifica o status real via dumpsys
     * (não depende apenas de versionCode) e avisa a UI quando finalizar para ativar em 1 toque.
     */
    private fun ensureAotSpeedCompile(db: Db) {
        if (BuildConfig.DEMO) return
        val curVc = BuildConfig.VERSION_CODE.toString()
        Thread({
            runCatching {
                Thread.sleep(7_000L)
                val shell = com.energiaex2.app.car.LocalAdbShell()
                val statusOut = runCatching {
                    shell.execute("dumpsys package $packageName | grep -m1 'status='", ioTimeoutMs = 8_000)
                }.getOrNull().orEmpty()
                if (statusOut.contains("status=speed") && !statusOut.contains("speed-profile")) {
                    db.setSetting("aot_compiled_vc", curVc)
                    return@runCatching
                }
                val adbCompile = runCatching {
                    shell.execute("cmd package compile -m speed $packageName", ioTimeoutMs = 60_000)
                }
                if (adbCompile.isSuccess) {
                    val verify = runCatching {
                        shell.execute("dumpsys package $packageName | grep -m1 'status='", ioTimeoutMs = 8_000)
                    }.getOrNull().orEmpty()
                    if (verify.contains("status=speed") || adbCompile.getOrNull().orEmpty().contains("Success", ignoreCase = true)) {
                        db.setSetting("aot_compiled_vc", curVc)
                        aotReadyToRestart.value = true
                        return@runCatching
                    }
                }
                // Fallback direto (caso o ambiente permita exec sem ADB)
                val proc = Runtime.getRuntime().exec(arrayOf("cmd", "package", "compile", "-m", "speed", packageName))
                if (proc.waitFor() == 0) {
                    db.setSetting("aot_compiled_vc", curVc)
                    aotReadyToRestart.value = true
                }
            }
        }, "aot-compile").apply { isDaemon = true; start() }
    }

    companion object {
        private const val DESIGN_WIDTH = 1280f
        val aotReadyToRestart = kotlinx.coroutines.flow.MutableStateFlow(false)

        fun restartAppNow(context: android.content.Context) {
            aotReadyToRestart.value = false
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                context.startActivity(intent)
            }
            Process.killProcess(Process.myPid())
        }
    }

    override fun onResume() {
        super.onResume()
        val pref = runCatching { Db.get(this).setting("app_lang") }.getOrNull()
        I18n.sync(this, pref)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val pref = runCatching { Db.get(this).setting("app_lang") }.getOrNull()
        I18n.sync(this, pref, newConfig)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (DashSystemController.screenOff.value) {
            DashSystemController.wakeScreen()
        }
        if (::appState.isInitialized && intent.hasCategory(Intent.CATEGORY_HOME)) {
            appState.go(View.Dash)
        }
    }
}

/**
 * A barra de status e a de navegação ficam com a cor do fundo do app (como os apps do sistema),
 * e os ícones acompanham o modo claro ou escuro.
 */
@Composable
private fun SystemBarsColor(window: android.view.Window) {
    val view = LocalView.current
    val p = T.c
    SideEffect {
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
        window.statusBarColor = p.scr.toArgb()
        window.navigationBarColor = p.scr.toArgb()
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !p.dark
            isAppearanceLightNavigationBars = !p.dark
        }
    }
}
