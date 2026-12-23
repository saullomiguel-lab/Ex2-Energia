package com.energiaex2.app

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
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
     * Garante compilação nativa ARM64 (dex2oat -m speed) uma única vez após instalar ou atualizar
     * o APK, para transições de cards a 60 FPS em qualquer EX2 sem precisar rodar comandos manuais.
     */
    private fun ensureAotSpeedCompile(db: Db) {
        if (BuildConfig.DEMO) return
        val curVc = BuildConfig.VERSION_CODE.toString()
        if (db.setting("aot_compiled_vc") == curVc) return
        Thread({
            runCatching {
                Thread.sleep(6_000L)
                val proc = Runtime.getRuntime().exec(arrayOf("cmd", "package", "compile", "-m", "speed", packageName))
                val code = proc.waitFor()
                if (code == 0) db.setSetting("aot_compiled_vc", curVc)
            }
        }, "aot-compile").apply { isDaemon = true; start() }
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

    companion object { const val DESIGN_WIDTH = 1280f }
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
