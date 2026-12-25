package com.energiaex2.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.energiaex2.app.car.DashSystemController
import com.energiaex2.app.data.AppUpdater
import com.energiaex2.app.ui.AppState
import com.energiaex2.app.ui.Card
import com.energiaex2.app.ui.GeelyFont
import com.energiaex2.app.ui.Ghost
import com.energiaex2.app.ui.I18n
import com.energiaex2.app.ui.Lbl
import com.energiaex2.app.ui.Muted
import com.energiaex2.app.ui.Pill
import com.energiaex2.app.ui.PillKind
import com.energiaex2.app.ui.Seg
import com.energiaex2.app.ui.T
import com.energiaex2.app.ui.Tog
import com.energiaex2.app.ui.Txt
import com.energiaex2.app.ui.View

/**
 * Tela unificada de Ajustes dentro do Energia EX2:
 * reúne tema, idioma, modelo/cor do carro, automações inteligentes, launcher, atualizações e logs
 * para que tudo fique fácil de encontrar sem depender apenas da engrenagem do Dash.
 */
@Composable
fun SettingsScreen(state: AppState) {
    val ctx = LocalContext.current
    val db = state.db
    val ver by db.version.collectAsState()
    val homeEnabled by DashSystemController.homeEnabled.collectAsState()
    val upd by AppUpdater.state.collectAsState()

    val model = remember(ver) { db.setting("dash_model") ?: "max" }
    val color = remember(ver) { db.setting("dash_color") ?: "verde" }
    val themeMode = remember(ver) { db.setting("dash_theme") ?: "auto" }
    val langMode = remember(ver) { db.setting("app_lang") ?: "auto" }
    val zenMode = remember(ver) { db.setting("dash_zen_mode") == "1" }
    val zenTimeoutSec = remember(ver) { db.setting("dash_zen_timeout_sec")?.toIntOrNull()?.coerceIn(3, 30) ?: 8 }
    val autoRestore = remember(ver) { db.setting("dash_autorestore") == "1" }
    val smartStopTimer = remember(ver) { db.setting("dash_smart_stop_timer") != "0" }
    val parkSummary = remember(ver) { db.setting("dash_park_summary") != "0" }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Txt("Ajustes do Energia EX2 & Dash", 18.sp, FontWeight.Bold, family = GeelyFont)
        Ghost("Ir para o Dash ›", pri = true) { state.go(View.Dash) }
    }

    Lbl("Veículo & Aparência")
    Card {
        Txt("Versão do Geely EX2", 12.5.sp, FontWeight.Bold, T.c.muted)
        Spacer(Modifier.height(6.dp))
        Seg(
            options = listOf("max" to "EX2 Max", "pro" to "EX2 Pro"),
            selected = model,
            onSelect = { db.setSetting("dash_model", it) },
            sm = true,
            fullw = true,
        )

        Spacer(Modifier.height(12.dp))
        Txt("Cor do carro", 12.5.sp, FontWeight.Bold, T.c.muted)
        Spacer(Modifier.height(6.dp))
        Seg(
            options = listOf("verde" to "Verde", "branco" to "Branco", "prata" to "Prata", "cinza" to "Cinza"),
            selected = color,
            onSelect = { db.setSetting("dash_color", it) },
            sm = true,
            fullw = true,
        )

        Spacer(Modifier.height(12.dp))
        Txt("Aparência (Tema)", 12.5.sp, FontWeight.Bold, T.c.muted)
        Spacer(Modifier.height(6.dp))
        Seg(
            options = listOf("auto" to "Automático", "dark" to "Escuro", "light" to "Claro"),
            selected = themeMode,
            onSelect = { db.setSetting("dash_theme", it) },
            sm = true,
            fullw = true,
        )

        Spacer(Modifier.height(12.dp))
        val activeLang = I18n.LANGUAGES.firstOrNull { it.code == I18n.code.value }?.nativeName ?: "Português"
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Txt("Idioma", 12.5.sp, FontWeight.Bold, T.c.muted)
            Txt(if (langMode == "auto") "Automático ($activeLang)" else activeLang, 12.sp, FontWeight.SemiBold, T.c.blue)
        }
        Spacer(Modifier.height(6.dp))
        val langItems = listOf("auto" to "Auto") + I18n.LANGUAGES.map { it.code to it.shortLabel }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            langItems.chunked(6).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { (k, lbl) ->
                        val on = langMode == k
                        Box(
                            Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (on) T.c.blue else T.c.card2)
                                .clickable {
                                    db.setSetting("app_lang", k)
                                    I18n.sync(ctx, k)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Txt(lbl, 11.5.sp, FontWeight.Bold, if (on) Color.White else T.c.ink, maxLines = 1)
                        }
                    }
                    repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    Lbl("Automações Inteligentes & Dash")
    Card {
        SettingToggleRow(
            title = "Usar Dash como Tela Inicial (Launcher)",
            subtitle = "Substitui a tela inicial mantendo a barra superior e dock originais do carro.",
            checked = homeEnabled,
            onChange = { DashSystemController.setHomeLauncherEnabled(ctx, it) },
        )
        Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(T.c.line))
        SettingToggleRow(
            title = "Contador parado inteligente",
            subtitle = "Mostra automaticamente no menor card quanto tempo o carro ficou parado (sinal/trânsito).",
            checked = smartStopTimer,
            onChange = { db.setSetting("dash_smart_stop_timer", if (it) "1" else "0") },
        )
        Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(T.c.line))
        SettingToggleRow(
            title = "Resumo de viagem ao engatar P",
            subtitle = "Expande temporariamente o resumo completo da corrida no card principal ao estacionar.",
            checked = parkSummary,
            onChange = { db.setSetting("dash_park_summary", if (it) "1" else "0") },
        )
        Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(T.c.line))
        SettingToggleRow(
            title = "Modo Clean (Olhinho)",
            subtitle = "Deixa os cards minimalistas ao dirigir. Oculta após ${zenTimeoutSec}s de inatividade.",
            checked = zenMode,
            onChange = { db.setSetting("dash_zen_mode", if (it) "1" else "0") },
        )
        Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(T.c.line))
        SettingToggleRow(
            title = "Auto-restaurar ao ligar o carro",
            subtitle = "Reaplica condução, regeneração, Auto Hold, AEB e carregador sem fio na ignição.",
            checked = autoRestore,
            onChange = { db.setSetting("dash_autorestore", if (it) "1" else "0") },
        )
    }

    Lbl("Sistema, Atualizações & Diagnóstico")
    Card {
        SettingLinkRow(
            title = "Atualizações pelo GitHub",
            subtitle = if (upd.hasUpdate && upd.latest != null) "Nova versão v${upd.latest!!.version} disponível" else "Verificar nova versão do APK",
            badge = if (upd.hasUpdate && upd.latest != null) "v${upd.latest!!.version}" else null,
            onClick = { state.go(View.Updates) },
        )
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(1.dp).background(T.c.line))
        SettingLinkRow(
            title = "Logs & Backup USB",
            subtitle = "Exportar ou restaurar histórico de viagens e recargas via pendrive",
            onClick = { state.go(View.DiagLogs) },
        )
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(1.dp).background(T.c.line))
        SettingLinkRow(
            title = "Sinais & Manutenção técnica (VHAL / CAN)",
            subtitle = "Inspecionar leituras em tempo real do carro",
            onClick = { state.go(View.Maint) },
        )
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(1.dp).background(T.c.line))
        SettingLinkRow(
            title = "Sobre o Energia EX2 & Pix do desenvolvedor",
            subtitle = "Créditos, projeto open-source e apoio ao projeto",
            onClick = { state.go(View.About) },
        )
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Txt(title, 14.sp, FontWeight.SemiBold)
            Muted(subtitle, 11.5.sp)
        }
        Tog(checked, onChange = onChange)
    }
}

@Composable
private fun SettingLinkRow(
    title: String,
    subtitle: String,
    badge: String? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Txt(title, 14.sp, FontWeight.SemiBold)
            Muted(subtitle, 11.5.sp)
        }
        if (badge != null) Pill(badge, PillKind.LIVE)
        Txt("›", 20.sp, FontWeight.Bold, T.c.blue)
    }
}
