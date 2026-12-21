package com.energiaex2.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.energiaex2.app.car.VhalDiscovery
import com.energiaex2.app.data.DiagLogger
import com.energiaex2.app.data.ExportResult
import com.energiaex2.app.data.FieldTracker
import com.energiaex2.app.data.UsbBackup
import com.energiaex2.app.data.UsbTarget
import com.energiaex2.app.ui.AppState
import com.energiaex2.app.ui.CDesc
import com.energiaex2.app.ui.Card
import com.energiaex2.app.ui.CardHead
import com.energiaex2.app.ui.Ghost
import com.energiaex2.app.ui.KV
import com.energiaex2.app.ui.Meter
import com.energiaex2.app.ui.Muted
import com.energiaex2.app.ui.Pill
import com.energiaex2.app.ui.PillKind
import com.energiaex2.app.ui.Sig
import com.energiaex2.app.ui.Stat
import com.energiaex2.app.ui.Sub
import com.energiaex2.app.ui.T
import com.energiaex2.app.ui.Txt
import com.energiaex2.app.ui.View
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Menu oculto de diagnóstico e backup (abre com 5 toques seguidos no km grande da esquerda).
 * Permite acompanhar a captura de logs/sinais do carro, detectar pendrive USB e exportar
 * todos os logs + o banco de dados do carro (energia_ex2.db) para o pendrive.
 */
@Composable
fun DiagLogsScreen(state: AppState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val stats by DiagLogger.stats.collectAsState()
    val fieldSum by FieldTracker.summary.collectAsState()
    val ver by state.db.version.collectAsState()
    val counts = remember(ver) { Triple(state.db.trips().size, state.db.charges().size, state.db.stations().size) }

    var targets by remember { mutableStateOf<List<UsbTarget>>(emptyList()) }
    var selectedPath by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var lastExport by remember { mutableStateOf<ExportResult?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    fun refreshUsb() {
        scope.launch {
            val found = withContext(Dispatchers.IO) { UsbBackup.detectTargets(ctx) }
            targets = found
            // Seleciona automaticamente o primeiro pendrive USB gravável, se houver
            val best = found.firstOrNull { it.isUsb && it.writable }
                ?: found.firstOrNull { it.isUsb }
                ?: found.firstOrNull { it.writable }
            if (selectedPath == null || found.none { it.path == selectedPath }) {
                selectedPath = best?.path
            }
            DiagLogger.refreshStats()
        }
    }

    LaunchedEffect(Unit) { refreshUsb() }

    val usbList = targets.filter { it.isUsb }
    val fallbackList = targets.filter { !it.isUsb }
    val chosen = targets.firstOrNull { it.path == selectedPath }

    Sub(
        "Logs e Backup do Carro",
        { state.go(View.Trips) },
        small = "Menu oculto (5 toques no km). Gravação automática de sinais e backup para pendrive.",
        extras = {
            Pill(if (stats.recording) "Gravando" else "Parado", if (stats.recording) PillKind.LIVE else PillKind.TESTING)
            Ghost("Rastreador (${fieldSum.brokenCount + fieldSum.unmappedCount} pend.)", pri = true) { state.go(View.FieldTrackerV) }
            Ghost("Manutenção") { state.go(View.Maint) }
        }
    )

    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        // ---------------- Coluna Esquerda: Pendrive e Ações ----------------
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Card {
                CardHead("Pendrive USB", trailing = {
                    Ghost(if (busy) "Aguarde..." else "Procurar pendrive") { if (!busy) refreshUsb() }
                })
                if (usbList.isEmpty()) {
                    CDesc("Nenhum pendrive USB detectado agora. Conecte o pendrive na porta USB da central e toque em \"Procurar pendrive\".")
                } else {
                    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        usbList.forEach { t ->
                            TargetRow(t, selected = t.path == selectedPath) { selectedPath = t.path }
                        }
                    }
                }
                if (fallbackList.isNotEmpty()) {
                    Muted("Alternativa local (se precisar copiar sem pendrive):", 11.5.sp, Modifier.padding(top = 12.dp, bottom = 6.dp))
                    fallbackList.forEach { t ->
                        TargetRow(t, selected = t.path == selectedPath) { selectedPath = t.path }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Ghost(
                    text = when {
                        busy -> "Copiando logs e banco do carro..."
                        chosen == null -> "Selecione um destino acima"
                        chosen.isUsb -> "Copiar logs + dados do carro para o pendrive"
                        else -> "Salvar backup na pasta Downloads"
                    },
                    pri = chosen != null && chosen.writable && !busy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val dest = chosen ?: return@Ghost
                        if (busy) return@Ghost
                        busy = true
                        statusMsg = "Preparando backup (logs + energia_ex2.db)..."
                        lastExport = null
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { UsbBackup.exportTo(ctx, state.db, dest) }
                            lastExport = res
                            statusMsg = null
                            busy = false
                            DiagLogger.refreshStats()
                        }
                    }
                )
                CDesc("Inclui todos os logs de diagnóstico, descoberta de sinais VHAL, o banco do carro (energia_ex2.db) pronto para o emulador e um resumo legível (db_dump.json).")

                statusMsg?.let {
                    Muted(it, 12.5.sp, Modifier.padding(top = 10.dp), color = T.c.blue)
                }
                lastExport?.let { res ->
                    Box(
                        Modifier.padding(top = 10.dp).fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (res.ok) T.c.batt.copy(alpha = 0.14f) else T.c.miss.copy(alpha = 0.14f))
                            .padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Txt(res.message, 13.sp, FontWeight.SemiBold, if (res.ok) T.c.batt else T.c.miss)
                            Muted("Pasta: ${res.destPath}", 11.5.sp)
                            if (res.ok && res.dbCopied) {
                                Muted("Banco do carro (energia_ex2.db) incluído para uso no emulador.", 11.5.sp)
                            }
                        }
                    }
                }
            }

            Card {
                Txt("Ferramentas de captura", 16.sp)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Ghost("Escanear sinais VHAL agora", modifier = Modifier.weight(1f)) {
                        if (busy) return@Ghost
                        busy = true
                        statusMsg = "Escaneando todas as propriedades VHAL do carro..."
                        VhalDiscovery.bind(ctx)
                        VhalDiscovery.scanNow { total, readable ->
                            scope.launch {
                                busy = false
                                statusMsg = "Varredura concluída: $total propriedades no VHAL ($readable legíveis)."
                                DiagLogger.refreshStats()
                            }
                        }
                    }
                    Ghost("Compactar logs", modifier = Modifier.weight(1f)) {
                        if (busy) return@Ghost
                        scope.launch {
                            val (count, freed) = withContext(Dispatchers.IO) { DiagLogger.enforceQuota(force = true) }
                            statusMsg = "Compactação concluída: $count arquivo(s) compactado(s), ${UsbBackup.fmtBytes(freed)} economizados."
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (!confirmClear) {
                    Ghost("Limpar logs já salvos", modifier = Modifier.fillMaxWidth()) { confirmClear = true }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Ghost("Confirmar limpeza", modifier = Modifier.weight(1f)) {
                            confirmClear = false
                            scope.launch {
                                withContext(Dispatchers.IO) { DiagLogger.clearLogs() }
                                statusMsg = "Logs antigos limpos. A gravação continua ativa."
                            }
                        }
                        Ghost("Cancelar", modifier = Modifier.weight(1f)) { confirmClear = false }
                    }
                }
            }
        }

        // ---------------- Coluna Direita: Status, Cota e Eventos Recentes ----------------
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Card {
                Txt("Gerenciamento automático de log", 16.sp)
                val pct = (stats.totalBytes.toFloat() / stats.maxBytes.coerceAtLeast(1L) * 100f).coerceIn(0f, 100f)
                KV(listOf(
                    Stat(UsbBackup.fmtBytes(stats.totalBytes), "Tamanho atual"),
                    Stat(UsbBackup.fmtBytes(stats.maxBytes), "Limite automático"),
                    Stat("${stats.fileCount}", "Arquivos"),
                ), cols = 3, top = 10.dp)
                Spacer(Modifier.height(8.dp))
                Meter(pct, if (pct > 85f) T.c.test else T.c.batt)
                CDesc("Deduplicação ativa: só grava mudanças reais e eventos importantes. Dias antigos são compactados em .gz automaticamente.")

                Spacer(Modifier.height(10.dp))
                Sig("Eventos do app/carro gravados", "${stats.eventsLogged}")
                Sig("Mudanças de sinais descobertas", "${stats.discoveryLogged}")
                Sig("Propriedades VHAL catalogadas", "${stats.vhalPropCount}")
                Sig("Sinais únicos que mudaram", "${stats.uniqueChangedProps}")
                Sig("Dados no banco (para emulador)", "${counts.first} viagens · ${counts.second} recargas · ${counts.third} postos", last = true)
            }

            Card {
                Txt("Últimos eventos captados", 16.sp)
                Spacer(Modifier.height(8.dp))
                if (stats.recentLines.isEmpty()) {
                    Muted("Aguardando os primeiros eventos...", 12.sp)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        stats.recentLines.take(14).forEach { line ->
                            Txt(line, 11.5.sp, color = T.c.muted, maxLines = 2)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TargetRow(t: UsbTarget, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) T.c.card2 else T.c.track)
            .border(1.dp, if (selected) T.c.batt else T.c.line, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Txt(t.label, 14.sp, if (selected) FontWeight.SemiBold else FontWeight.Medium)
            Muted("${t.path} · livre: ${UsbBackup.fmtBytes(t.freeBytes)}", 11.5.sp)
        }
        Pill(
            if (t.writable) (if (t.isUsb) "USB OK" else "Local") else "Somente leitura",
            if (t.writable) PillKind.LIVE else PillKind.TESTING
        )
    }
}
