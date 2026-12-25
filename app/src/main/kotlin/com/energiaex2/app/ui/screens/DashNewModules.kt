package com.energiaex2.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.energiaex2.app.R
import com.energiaex2.app.car.CarRepository
import com.energiaex2.app.data.AppLauncherHelper
import com.energiaex2.app.data.Db
import com.energiaex2.app.data.Energy
import com.energiaex2.app.data.InstalledAppItem
import com.energiaex2.app.data.Recorder
import com.energiaex2.app.data.Trip
import com.energiaex2.app.data.VehicleExtrasStore
import com.energiaex2.app.ui.AppDialog
import com.energiaex2.app.ui.AppState
import com.energiaex2.app.ui.Barlow
import com.energiaex2.app.ui.DashReals
import com.energiaex2.app.ui.GeelyFont
import com.energiaex2.app.ui.Ghost
import com.energiaex2.app.ui.Muted
import com.energiaex2.app.ui.Num
import com.energiaex2.app.ui.T
import com.energiaex2.app.ui.Txt
import com.energiaex2.app.ui.View
import com.energiaex2.app.ui.money
import com.energiaex2.app.ui.n0
import com.energiaex2.app.ui.n1
import com.energiaex2.app.ui.n2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

// ============================================================================
// CONTROLADORES DAS AUTOMAÇÕES INTELIGENTES (Contador Parado + Resumo em P + 0–100)
// ============================================================================

@Immutable
internal data class SmartStopUiState(
    val isStoppedNow: Boolean = false,
    val liveStoppedSec: Int = 0,
    val lastStoppedSec: Int = 0,
    /** true quando o overlay inteligente deve aparecer temporariamente no menor card. */
    val overlayVisible: Boolean = false,
    /** true enquanto está parado contando ao vivo; false nos segundos pós-arranque ("Ficou parado Xs"). */
    val overlayCountingLive: Boolean = false,
)

internal object SmartStopTimerState {
    private val _ui = MutableStateFlow(SmartStopUiState())
    val ui: StateFlow<SmartStopUiState> = _ui

    private var wasMoving = false
    private var stopStartMs = 0L
    private var postMoveUntilMs = 0L
    private var dismissedForThisStop = false

    fun tick(speedKmh: Float?, gear: Char?, enabled: Boolean) {
        val now = System.currentTimeMillis()
        val spd = speedKmh ?: 0f
        val inPark = gear == 'P'

        if (spd >= 4.5f) {
            // Carro voltou a andar!
            if (stopStartMs > 0L) {
                val secs = ((now - stopStartMs) / 1000L).toInt()
                stopStartMs = 0L
                dismissedForThisStop = false
                if (secs >= 3) {
                    postMoveUntilMs = now + 7_000L
                    _ui.value = SmartStopUiState(
                        isStoppedNow = false,
                        liveStoppedSec = 0,
                        lastStoppedSec = secs,
                        overlayVisible = enabled,
                        overlayCountingLive = false,
                    )
                } else {
                    _ui.value = _ui.value.copy(isStoppedNow = false, liveStoppedSec = 0, overlayVisible = false)
                }
            } else if (postMoveUntilMs > 0L && now >= postMoveUntilMs) {
                postMoveUntilMs = 0L
                _ui.value = _ui.value.copy(overlayVisible = false, overlayCountingLive = false)
            }
            wasMoving = true
            return
        }

        // Velocidade baixa (< 1.5 km/h)
        if (spd < 1.5f) {
            if (inPark) {
                // Em P: encerra contagem de sinal vermelho
                if (stopStartMs > 0L) {
                    val secs = ((now - stopStartMs) / 1000L).toInt()
                    stopStartMs = 0L
                    _ui.value = _ui.value.copy(
                        isStoppedNow = false,
                        liveStoppedSec = 0,
                        lastStoppedSec = if (secs >= 3) secs else _ui.value.lastStoppedSec,
                        overlayVisible = false,
                        overlayCountingLive = false,
                    )
                } else if (postMoveUntilMs > 0L && now >= postMoveUntilMs) {
                    postMoveUntilMs = 0L
                    _ui.value = _ui.value.copy(overlayVisible = false)
                }
                wasMoving = false
                return
            }

            if (wasMoving && stopStartMs == 0L) {
                stopStartMs = now
                postMoveUntilMs = 0L
                dismissedForThisStop = false
            }
            if (stopStartMs > 0L) {
                val secs = ((now - stopStartMs) / 1000L).toInt()
                _ui.value = SmartStopUiState(
                    isStoppedNow = true,
                    liveStoppedSec = secs,
                    lastStoppedSec = _ui.value.lastStoppedSec,
                    overlayVisible = enabled && !dismissedForThisStop && secs >= 3,
                    overlayCountingLive = true,
                )
            }
        }
    }

    fun dismissOverlay() {
        dismissedForThisStop = true
        postMoveUntilMs = 0L
        _ui.value = _ui.value.copy(overlayVisible = false)
    }

    fun resetManual() {
        stopStartMs = 0L
        postMoveUntilMs = 0L
        _ui.value = SmartStopUiState()
    }
}

internal fun fmtMinSec(totalSec: Int): String {
    val s = totalSec.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val r = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, r) else "%02d:%02d".format(m, r)
}

/**
 * Overlay compacto que substitui temporariamente o menor card quando o "Contador parado inteligente"
 * está ativo (conta ao vivo no sinal vermelho e mostra o tempo total por 7s após arrancar).
 */
@Composable
internal fun SmartStopOverlayCard(
    stopState: SmartStopUiState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = if (stopState.overlayCountingLive) T.c.test else T.c.batt
    val sec = if (stopState.overlayCountingLive) stopState.liveStoppedSec else stopState.lastStoppedSec
    Box(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(T.c.card)
            .border(1.4.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
                    Txt(
                        if (stopState.overlayCountingLive) "PARADO AGORA" else "TEMPO PARADO",
                        10.sp,
                        FontWeight.Bold,
                        accent,
                        maxLines = 1,
                    )
                }
                Txt("×", 14.sp, FontWeight.Bold, T.c.muted)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Num(fmtMinSec(sec), 34.sp, T.c.ink, FontWeight.Bold)
                Txt(
                    if (stopState.overlayCountingLive) "Aguardando saída · toque p/ ocultar" else "Ficou parado ${sec}s · voltando…",
                    10.5.sp,
                    FontWeight.Medium,
                    T.c.muted,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(2.dp))
        }
    }
}

// ============================================================================
// 1. MÓDULO APPS (FAVORITOS EM CIMA + RECENTES EMBAIXO, ZERO REPETIÇÃO)
// ============================================================================

@Composable
internal fun DashAppsModuleCard(
    state: AppState,
    metrics: SlotMetrics,
) {
    val ctx = LocalContext.current
    val snap by AppLauncherHelper.snapshot.collectAsState()
    var showEditor by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        AppLauncherHelper.ensureLoaded(ctx, state.db)
    }

    val cols = when {
        metrics.w >= 460.dp -> 5
        metrics.w >= 330.dp -> 4
        else -> 3
    }
    val favs = snap.favorites.take(cols)
    val recents = snap.recentsDeduplicated.take(cols)
    val showLabels = !metrics.isUltraShort
    val iconSize = when {
        metrics.isUltraShort -> 26.dp
        metrics.isShort -> 30.dp
        else -> 36.dp
    }

    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Linha superior: Favoritos
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = if (metrics.isShort) 2.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Txt("FAVORITOS", 9.5.sp, FontWeight.Bold, T.c.blue, maxLines = 1)
                Box(
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(T.c.blue.copy(alpha = 0.14f))
                        .clickable { showEditor = true }
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Txt("✎ Editar", 9.5.sp, FontWeight.Bold, T.c.blue, maxLines = 1)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (favs.isEmpty()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(iconSize + 10.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(T.c.card2)
                            .clickable { showEditor = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Txt("Toque para escolher seus apps favoritos", 11.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
                    }
                } else {
                    favs.forEach { app ->
                        AppTileItem(
                            app = app,
                            iconSize = iconSize,
                            showLabel = showLabels,
                            onClick = { AppLauncherHelper.launchApp(ctx, state.db, app.packageName) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat((cols - favs.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        Box(Modifier.fillMaxWidth().padding(vertical = if (metrics.isShort) 3.dp else 5.dp).height(1.dp).background(T.c.line.copy(alpha = 0.45f)))

        // Linha inferior: Recentes (estritamente sem repetir favoritos!)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = if (metrics.isShort) 2.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Txt("RECENTES", 9.5.sp, FontWeight.Bold, T.c.muted, maxLines = 1)
                Txt("sem repetição", 8.5.sp, FontWeight.Medium, T.c.muted.copy(alpha = 0.7f), maxLines = 1)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                recents.forEach { app ->
                    AppTileItem(
                        app = app,
                        iconSize = iconSize,
                        showLabel = showLabels,
                        onClick = { AppLauncherHelper.launchApp(ctx, state.db, app.packageName) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat((cols - recents.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
            }
        }
    }

    if (showEditor) {
        FavAppsPickerDialog(
            db = state.db,
            allApps = snap.allApps,
            selectedPkgs = snap.favoritePkgs,
            onDismiss = { showEditor = false },
        )
    }
}

@Composable
private fun AppTileItem(
    app: InstalledAppItem,
    iconSize: androidx.compose.ui.unit.Dp,
    showLabel: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    var bmp by remember(app.packageName) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(app.packageName) {
        bmp = withContext(Dispatchers.IO) { AppLauncherHelper.getIcon(ctx, app.packageName) }
    }
    Column(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(T.c.card2.copy(alpha = if (T.c.dark) 0.65f else 0.90f))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = if (showLabel) 4.dp else 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp!!,
                contentDescription = app.label,
                modifier = Modifier.size(iconSize).clip(RoundedCornerShape(8.dp)),
            )
        } else {
            Box(
                Modifier.size(iconSize).clip(RoundedCornerShape(8.dp)).background(T.c.track),
                contentAlignment = Alignment.Center,
            ) {
                Txt(app.label.take(1).uppercase(), 13.sp, FontWeight.Bold, T.c.ink)
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(2.dp))
            Txt(app.label, 9.5.sp, FontWeight.Medium, T.c.ink, maxLines = 1, align = TextAlign.Center)
        }
    }
}

@Composable
private fun FavAppsPickerDialog(
    db: Db,
    allApps: List<InstalledAppItem>,
    selectedPkgs: List<String>,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    AppDialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(580.dp)
                .height(440.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(T.c.card)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Txt("Escolher Apps Favoritos", 16.sp, FontWeight.Bold, family = GeelyFont)
                    Muted("Selecione até 8 favoritos (${selectedPkgs.size}/8). Eles nunca se repetem nos Recentes.", 11.5.sp)
                }
                Ghost("Concluir", pri = true, onClick = onDismiss)
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(allApps, key = { it.packageName }) { app ->
                    val on = app.packageName in selectedPkgs
                    var bmp by remember(app.packageName) { mutableStateOf<ImageBitmap?>(null) }
                    LaunchedEffect(app.packageName) {
                        bmp = withContext(Dispatchers.IO) { AppLauncherHelper.getIcon(ctx, app.packageName) }
                    }
                    Column(
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (on) T.c.blue.copy(alpha = 0.16f) else T.c.card2)
                            .border(
                                if (on) 1.5.dp else 1.dp,
                                if (on) T.c.blue else T.c.line.copy(alpha = 0.4f),
                                RoundedCornerShape(12.dp),
                            )
                            .clickable { AppLauncherHelper.toggleFavorite(db, app.packageName) }
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (bmp != null) {
                            Image(bmp!!, app.label, Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)))
                        }
                        Txt(app.label, 10.5.sp, if (on) FontWeight.Bold else FontWeight.Medium, if (on) T.c.blue else T.c.ink, maxLines = 1)
                    }
                }
            }
        }
    }
}

// ============================================================================
// 2. MÓDULO POTÊNCIA & PEDAL AO VIVO (#1)
// ============================================================================

@Immutable
private data class PowerPedalSlice(
    val kw: Float? = null,
    val pedal: Float? = null,
    val brake: Boolean = false,
    val thermalKw: Float? = null,
)

@Composable
internal fun DashPowerPedalModuleCard(metrics: SlotMetrics) {
    val slice by remember {
        CarRepository.state.map {
            PowerPedalSlice(
                kw = it.motorPowerKw,
                pedal = it.accelPedalPct,
                brake = it.brakePressed == true,
                thermalKw = it.thermalPowerKw,
            )
        }.distinctUntilChanged()
    }.collectAsState(initial = PowerPedalSlice())

    val kw = slice.kw ?: 0f
    val isRegen = kw < -0.3f
    val animKw by animateFloatAsState(kw.coerceIn(-45f, 85f), tween(220), label = "kw")
    val animPedal by animateFloatAsState((slice.pedal ?: 0f).coerceIn(0f, 100f), tween(180), label = "ped")

    val kwCol = when {
        isRegen -> T.c.blue
        kw > 45f -> T.c.test
        kw > 0.3f -> T.c.batt
        else -> T.c.muted
    }
    val trackCol = T.c.track
    val blueCol = T.c.blue
    val battCol = T.c.batt
    val testCol = T.c.test

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val prefix = if (kw > 0.2f) "+" else ""
                Num(
                    if (slice.kw != null) "$prefix${n1(kw)}" else "—",
                    if (metrics.isShort) 26.sp else 34.sp,
                    kwCol,
                    FontWeight.Bold,
                )
                Txt("kW", 12.sp, FontWeight.SemiBold, T.c.muted, Modifier.padding(bottom = 4.dp))
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(kwCol.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Txt(
                    when {
                        slice.brake -> "FREIO"
                        isRegen -> "REGEN"
                        kw > 0.3f -> "TRAÇÃO"
                        else -> "NEUTRO"
                    },
                    10.sp,
                    FontWeight.Bold,
                    kwCol,
                )
            }
        }

        // Barra bipolar centralizada: Regen (esquerda) ← 0 → Tração (direita)
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Canvas(Modifier.fillMaxWidth().height(if (metrics.isShort) 12.dp else 16.dp)) {
                val h = size.height
                val w = size.width
                val zeroX = w * 0.35f
                drawRoundRect(trackCol, Offset.Zero, Size(w, h), CornerRadius(h / 2f))
                if (animKw < -0.1f) {
                    val frac = (abs(animKw) / 45f).coerceIn(0f, 1f)
                    val bw = zeroX * frac
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(blueCol, blueCol.copy(alpha = 0.65f)), zeroX - bw, zeroX),
                        Offset(zeroX - bw, 0f),
                        Size(bw, h),
                        CornerRadius(h / 2f),
                    )
                } else if (animKw > 0.1f) {
                    val frac = (animKw / 85f).coerceIn(0f, 1f)
                    val bw = (w - zeroX) * frac
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(battCol, testCol), zeroX, w),
                        Offset(zeroX, 0f),
                        Size(bw, h),
                        CornerRadius(h / 2f),
                    )
                }
                drawLine(Color.White.copy(alpha = 0.7f), Offset(zeroX, 1f), Offset(zeroX, h - 1f), strokeWidth = 2.dp.toPx())
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Txt("−45 kW Regen", 9.5.sp, FontWeight.SemiBold, T.c.blue)
                Txt("0", 9.5.sp, FontWeight.Bold, T.c.muted)
                Txt("+85 kW Tração", 9.5.sp, FontWeight.SemiBold, T.c.batt)
            }
        }

        // Rodapé: Acelerador + Freio + Térmico/AC
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1.3f).clip(RoundedCornerShape(9.dp)).background(T.c.card2).padding(horizontal = 8.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Txt("Acelerador", 9.5.sp, FontWeight.SemiBold, T.c.muted)
                    Num("${n0(animPedal)}%", 10.5.sp, T.c.ink, FontWeight.Bold)
                }
                Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(T.c.track)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth((animPedal / 100f).coerceIn(0f, 1f)).clip(CircleShape).background(T.c.batt))
                }
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (slice.brake) T.c.miss.copy(alpha = 0.22f) else T.c.card2)
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Txt("Freio", 10.sp, FontWeight.Bold, if (slice.brake) T.c.miss else T.c.muted)
            }
            if (!metrics.isNarrow || metrics.w >= 260.dp) {
                Column(
                    Modifier.clip(RoundedCornerShape(9.dp)).background(T.c.card2).padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.End,
                ) {
                    Txt("Clima", 9.sp, FontWeight.SemiBold, T.c.muted)
                    Num(slice.thermalKw?.let { "${n1(it)} kW" } ?: "—", 11.sp, T.c.ink, FontWeight.Bold)
                }
            }
        }
    }
}

// ============================================================================
// 3. MÓDULO FLUXO / DISTRIBUIÇÃO DE ENERGIA (#2)
// ============================================================================

@Immutable
private data class EnergyFlowSlice(
    val drive: Float? = null,
    val climate: Float? = null,
    val batt: Float? = null,
    val other: Float? = null,
    val packV: Float? = null,
    val packA: Float? = null,
)

@Composable
internal fun DashEnergyFlowModuleCard(state: AppState, metrics: SlotMetrics) {
    val s by remember {
        CarRepository.state.map {
            EnergyFlowSlice(
                drive = it.energyDrivePct,
                climate = it.energyClimatePct,
                batt = it.energyBatteryPct,
                other = it.energyOtherPct,
                packV = it.packVoltageV,
                packA = it.packCurrentA,
            )
        }.distinctUntilChanged()
    }.collectAsState(initial = EnergyFlowSlice())

    val items = listOf(
        Triple("Tração", s.drive ?: 0f, T.c.e2),
        Triple("Clima", s.climate ?: 0f, T.c.blue),
        Triple("Bateria", s.batt ?: 0f, T.c.batt),
        Triple("Outros", s.other ?: 0f, T.c.test),
    )
    val sum = items.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(1f)
    val hasData = s.drive != null || s.climate != null || s.batt != null || s.other != null

    Column(
        Modifier.fillMaxSize().clickable { state.go(View.EnergyMon) },
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Barra empilhada proporcional
        Row(
            Modifier
                .fillMaxWidth()
                .height(if (metrics.isShort) 12.dp else 16.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(T.c.track),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (hasData) {
                items.forEach { (_, pct, col) ->
                    val w = (pct / sum).coerceAtLeast(0f)
                    if (w > 0.01f) Box(Modifier.weight(w).fillMaxHeight().background(col))
                }
            }
        }

        // Grade 2x2 limpa (funciona em qualquer tamanho sem cortar texto)
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf(items.take(2), items.drop(2)).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { (lbl, pct, col) ->
                        Row(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(T.c.card2)
                                .padding(horizontal = 8.dp, vertical = if (metrics.isShort) 5.dp else 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(col))
                                Txt(lbl, 10.5.sp, FontWeight.SemiBold, T.c.muted, maxLines = 1)
                            }
                            Num(if (hasData) "${n0(pct)}%" else "—", 13.sp, T.c.ink, FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (!metrics.isUltraShort) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                val hv = if (s.packV != null) "HV ${n0(s.packV!!)} V · ${n1(abs(s.packA ?: 0f))} A" else "Monitor de energia"
                Txt(hv, 10.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
                Txt("Abrir ›", 10.5.sp, FontWeight.Bold, T.c.blue)
            }
        }
    }
}

// ============================================================================
// 4. MÓDULO COMPUTADOR DE BORDO / VIAGEM ATUAL (#3)
// ============================================================================

@Composable
internal fun DashTripComputerModuleCard(
    state: AppState,
    activeTrip: Trip?,
    lastTrip: Trip?,
    activePricePerKwh: Double,
    metrics: SlotMetrics,
) {
    val car by CarRepository.state.collectAsState()
    val liveTrip by Recorder.liveTrip.collectAsState()
    val liveCons by Recorder.liveConsumption.collectAsState()

    val trip = activeTrip ?: lastTrip
    val isLive = activeTrip != null
    val km = when {
        activeTrip != null -> ((car.odometerKm ?: activeTrip.odo1) - activeTrip.odo0).coerceAtLeast(0f)
        trip != null -> trip.km
        else -> 0f
    }
    val secs = when {
        activeTrip != null -> ((System.currentTimeMillis() - activeTrip.startMs) / 1000L).coerceAtLeast(0L)
        trip != null -> (((trip.endMs ?: trip.startMs) - trip.startMs) / 1000L).coerceAtLeast(trip.driveSec)
        else -> 0L
    }
    val socNow = if (isLive) (car.soc ?: trip?.soc1) else trip?.soc1
    val usedPct = trip?.let { (it.soc0 - (socNow ?: it.soc0)).coerceAtLeast(0f) } ?: 0f
    val kwhUsed = usedPct / 100f * Energy.CAPACITY_KWH
    val costBrl = kwhUsed * activePricePerKwh
    val avgKwh100 = when {
        km >= 0.5f && kwhUsed > 0.05f -> (kwhUsed / km * 100f)
        liveCons.kwhPer100 != null -> liveCons.kwhPer100!!
        else -> null
    }
    val regenKwh = if (trip != null && liveTrip.tripId == trip.id) maxOf(liveTrip.regenKwh, trip.regenKwh) else (trip?.regenKwh ?: 0f)
    val avgSpeed = if (secs >= 30L && km > 0.1f) km / (secs / 3600f) else 0f

    Column(
        Modifier.fillMaxSize().clickable { state.go(View.LiveTrip) },
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (isLive) T.c.batt else T.c.muted))
                Txt(if (isLive) "AO VIVO" else "ÚLTIMA VIAGEM", 9.5.sp, FontWeight.Bold, if (isLive) T.c.batt else T.c.muted)
            }
            Num(money(costBrl), if (metrics.isShort) 15.sp else 18.sp, T.c.batt, FontWeight.Bold)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MiniStatTile("Distância", "${n1(km)} km", T.c.ink, Modifier.weight(1f), metrics.isShort)
            MiniStatTile("Duração", fmtMinSec(secs.toInt()), T.c.ink, Modifier.weight(1f), metrics.isShort)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MiniStatTile("Consumo", avgKwh100?.let { "${n1(it)} kWh/100" } ?: "—", T.c.blue, Modifier.weight(1f), metrics.isShort)
            MiniStatTile(
                if (regenKwh > 0.05f) "Regen" else "Vel. média",
                if (regenKwh > 0.05f) "+${n2(regenKwh)} kWh" else "${n0(avgSpeed)} km/h",
                T.c.batt,
                Modifier.weight(1f),
                metrics.isShort,
            )
        }
    }
}

@Composable
private fun MiniStatTile(
    label: String,
    value: String,
    valueCol: Color,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(9.dp))
            .background(T.c.card2)
            .padding(horizontal = 8.dp, vertical = if (compact) 4.dp else 6.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Txt(label, 9.sp, FontWeight.SemiBold, T.c.muted, maxLines = 1)
        Num(value, if (compact) 12.5.sp else 14.5.sp, valueCol, FontWeight.Bold)
    }
}

// ============================================================================
// 5. MÓDULO RAIO-X DE PORTAS & VIDROS (#5)
// ============================================================================

@Immutable
private data class DoorsWindowsSlice(
    val frunk: Boolean = false,
    val trunk: Boolean = false,
    val dFl: Boolean = false,
    val dFr: Boolean = false,
    val dRl: Boolean = false,
    val dRr: Boolean = false,
    val wFl: Int? = null,
    val wFr: Int? = null,
    val wRl: Int? = null,
    val wRr: Int? = null,
    val anyWinOpen: Boolean = false,
)

@Composable
internal fun DashDoorsWindowsModuleCard(metrics: SlotMetrics) {
    val s by remember {
        CarRepository.state.map {
            DoorsWindowsSlice(
                frunk = it.frunkOpen == true,
                trunk = it.trunkOpen == true,
                dFl = it.doorFlOpen == true,
                dFr = it.doorFrOpen == true,
                dRl = it.doorRlOpen == true,
                dRr = it.doorRrOpen == true,
                wFl = it.winFlPct,
                wFr = it.winFrPct,
                wRl = it.winRlPct,
                wRr = it.winRrPct,
                anyWinOpen = it.anyWindowOpen == true,
            )
        }.distinctUntilChanged()
    }.collectAsState(initial = DoorsWindowsSlice())

    val anyOpen = s.frunk || s.trunk || s.dFl || s.dFr || s.dRl || s.dRr
    val openCol = T.c.test
    val okCol = T.c.batt
    val bodyStroke = T.c.muted.copy(alpha = 0.65f)

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        // Silhueta top-down em Canvas destacando portas, frunk e porta-malas
        Box(
            Modifier
                .width(if (metrics.isNarrow) 76.dp else 94.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(T.c.card2.copy(alpha = 0.7f))
                .padding(6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cw = (size.width * 0.56f).coerceAtLeast(24f)
                val ch = (size.height * 0.78f).coerceAtLeast(48f)
                val left = cx - cw / 2f
                val top = (size.height - ch) / 2f
                // Corpo do EX2
                drawRoundRect(
                    color = bodyStroke,
                    topLeft = Offset(left, top),
                    size = Size(cw, ch),
                    cornerRadius = CornerRadius(cw * 0.36f),
                    style = Stroke(width = 2.dp.toPx()),
                )
                // Frunk (topo)
                drawLine(
                    color = if (s.frunk) openCol else okCol.copy(alpha = 0.55f),
                    start = Offset(left + cw * 0.2f, top - 3.dp.toPx()),
                    end = Offset(left + cw * 0.8f, top - 3.dp.toPx()),
                    strokeWidth = (if (s.frunk) 4.dp else 2.dp).toPx(),
                )
                // Porta-malas (base)
                drawLine(
                    color = if (s.trunk) openCol else okCol.copy(alpha = 0.55f),
                    start = Offset(left + cw * 0.2f, top + ch + 3.dp.toPx()),
                    end = Offset(left + cw * 0.8f, top + ch + 3.dp.toPx()),
                    strokeWidth = (if (s.trunk) 4.dp else 2.dp).toPx(),
                )
                // 4 Portas (FL, FR, RL, RR)
                fun drawDoor(isLeft: Boolean, isFront: Boolean, isOpen: Boolean) {
                    val y0 = if (isFront) top + ch * 0.22f else top + ch * 0.54f
                    val y1 = if (isFront) top + ch * 0.48f else top + ch * 0.78f
                    val x = if (isLeft) left else left + cw
                    val dx = if (isOpen) (if (isLeft) -10.dp.toPx() else 10.dp.toPx()) else 0f
                    drawLine(
                        color = if (isOpen) openCol else okCol.copy(alpha = 0.65f),
                        start = Offset(x, y0),
                        end = Offset(x + dx, y1),
                        strokeWidth = (if (isOpen) 3.5.dp else 2.5.dp).toPx(),
                    )
                }
                drawDoor(true, true, s.dFl)
                drawDoor(false, true, s.dFr)
                drawDoor(true, false, s.dRl)
                drawDoor(false, false, s.dRr)
            }
        }

        // Coluna direita: Status + 4 vidros + botão rápido fechar/abrir
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (anyOpen) openCol else okCol))
                    Txt(
                        if (anyOpen) "Aberto detectado" else "Tudo fechado",
                        11.sp,
                        FontWeight.Bold,
                        if (anyOpen) openCol else okCol,
                        maxLines = 1,
                    )
                }
            }

            // 4 vidros em grade 2x2
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    WindowMiniPill("Vidro DE", s.wFl, Modifier.weight(1f))
                    WindowMiniPill("Vidro DD", s.wFr, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    WindowMiniPill("Vidro TE", s.wRl, Modifier.weight(1f))
                    WindowMiniPill("Vidro TD", s.wRr, Modifier.weight(1f))
                }
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(if (metrics.isShort) 28.dp else 32.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (s.anyWinOpen) T.c.blue else T.c.card2)
                    .clickable { CarRepository.toggleAllWindows() },
                contentAlignment = Alignment.Center,
            ) {
                Txt(
                    if (s.anyWinOpen) "Fechar todos os vidros" else "Abrir vidros",
                    11.sp,
                    FontWeight.Bold,
                    if (s.anyWinOpen) Color.White else T.c.ink,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun WindowMiniPill(label: String, pct: Int?, modifier: Modifier = Modifier) {
    val open = (pct ?: 0) > 3
    Row(
        modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (open) T.c.blue.copy(alpha = 0.16f) else T.c.card2)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Txt(label, 9.sp, FontWeight.SemiBold, T.c.muted, maxLines = 1)
        Num(
            when {
                pct == null -> "—"
                pct <= 3 -> "0%"
                else -> "$pct%"
            },
            10.5.sp,
            if (open) T.c.blue else T.c.ink,
            FontWeight.Bold,
        )
    }
}

// ============================================================================
// 6. MÓDULO RELÓGIO DIGITAL & CRONÔMETRO DE PARADA (#8)
// ============================================================================

@Composable
internal fun DashClockStopModuleCard(metrics: SlotMetrics) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var parkTimerStartMs by remember { mutableLongStateOf(0L) }
    val stopUi by SmartStopTimerState.ui.collectAsState()

    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val timeStr = remember(nowMs / 1000L) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(nowMs))
    }
    val dateStr = remember(nowMs / 60_000L) {
        SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(Date(nowMs))
            .replaceFirstChar { it.uppercase() }
    }
    val parkElapsedSec = if (parkTimerStartMs > 0L) ((nowMs - parkTimerStartMs) / 1000L).toInt() else 0

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
            Num(timeStr, if (metrics.isShort) 32.sp else 44.sp, T.c.ink, FontWeight.Bold)
            Txt(dateStr, if (metrics.isShort) 11.sp else 12.5.sp, FontWeight.SemiBold, T.c.muted, Modifier.padding(bottom = 6.dp), maxLines = 1)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // Contador automático de carro parado (sinal / trânsito)
            val stopSec = if (stopUi.isStoppedNow) stopUi.liveStoppedSec else stopUi.lastStoppedSec
            val stopCol = if (stopUi.isStoppedNow) T.c.test else T.c.ink
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (stopUi.isStoppedNow) T.c.test.copy(alpha = 0.14f) else T.c.card2)
                    .clickable { SmartStopTimerState.resetManual() }
                    .padding(horizontal = 8.dp, vertical = if (metrics.isShort) 5.dp else 7.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Txt(
                    if (stopUi.isStoppedNow) "PARADO AGORA" else "ÚLTIMA PARADA",
                    8.5.sp,
                    FontWeight.Bold,
                    if (stopUi.isStoppedNow) T.c.test else T.c.muted,
                    maxLines = 1,
                )
                Num(if (stopSec > 0) fmtMinSec(stopSec) else "00:00", if (metrics.isShort) 14.sp else 17.sp, stopCol, FontWeight.Bold)
            }

            // Cronômetro de estacionamento em 1 toque (Zona Azul / Shopping)
            val parkActive = parkTimerStartMs > 0L
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (parkActive) T.c.blue.copy(alpha = 0.16f) else T.c.card2)
                    .clickable {
                        parkTimerStartMs = if (parkActive) 0L else System.currentTimeMillis()
                    }
                    .padding(horizontal = 8.dp, vertical = if (metrics.isShort) 5.dp else 7.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Txt(
                    if (parkActive) "ESTACIONADO ✕" else "TIMER PARADA ▶",
                    8.5.sp,
                    FontWeight.Bold,
                    if (parkActive) T.c.blue else T.c.muted,
                    maxLines = 1,
                )
                Num(
                    if (parkActive) fmtMinSec(parkElapsedSec) else "Iniciar",
                    if (metrics.isShort) 14.sp else 17.sp,
                    if (parkActive) T.c.blue else T.c.ink,
                    FontWeight.Bold,
                )
            }
        }
    }
}

// ============================================================================
// 7. MÓDULO ECONOMIA VS GASOLINA (#9 — extensão direta do cálculo de TripsScreen)
// ============================================================================

@Composable
internal fun DashFuelSavingsModuleCard(state: AppState, metrics: SlotMetrics) {
    val db = state.db
    val ver by db.version.collectAsState()
    val odo by remember { CarRepository.state.map { it.odometerKm }.distinctUntilChanged() }.collectAsState(initial = null)

    val fuelPrice = remember(ver) { db.setting("fuel_price")?.toDoubleOrNull() ?: 6.20 }
    val kmpl = remember(ver) { db.setting("fuel_kmpl")?.toDoubleOrNull() ?: 12.0 }
    val basePrice = remember(ver) { db.baseKwhPrice() }
    val avgKwhPer100 = remember(ver) {
        val trips = db.trips(limit = 200)
        val totalKm = trips.sumOf { it.km.toDouble() }
        val totalKwh = trips.sumOf { it.kwh.toDouble() }
        if (totalKm >= 10.0 && totalKwh > 0.5) (totalKwh / totalKm * 100.0) else 14.5
    }

    val kmTotal = (odo?.toDouble() ?: 0.0).coerceAtLeast(0.0)
    val liters = if (kmpl > 0.1) kmTotal / kmpl else 0.0
    val gasCost = liters * fuelPrice
    val elecCost = (kmTotal / 100.0) * avgKwhPer100 * basePrice
    val saved = (gasCost - elecCost).coerceAtLeast(0.0)
    val elecFrac = if (gasCost > 1.0) (elecCost / gasCost).toFloat().coerceIn(0.05f, 1f) else 0.25f

    Column(
        Modifier.fillMaxSize().clickable { state.go(View.Trips) },
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Txt("ECONOMIA ACUMULADA", 9.sp, FontWeight.Bold, T.c.muted)
                Num(if (kmTotal > 1.0) money(saved) else "—", if (metrics.isShort) 24.sp else 30.sp, T.c.batt, FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.End) {
                Txt("${n0(kmTotal)} km", 10.5.sp, FontWeight.Bold, T.c.ink)
                Txt("${n0(liters)} L evitados", 9.5.sp, FontWeight.SemiBold, T.c.muted)
            }
        }

        // Barras comparativas Elétrico vs Gasolina
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Txt("EX2", 9.5.sp, FontWeight.Bold, T.c.batt, Modifier.width(34.dp))
                Box(Modifier.weight(1f).height(7.dp).clip(CircleShape).background(T.c.track)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(elecFrac).clip(CircleShape).background(T.c.batt))
                }
                Num(money(elecCost), 10.5.sp, T.c.ink, FontWeight.Bold)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Txt("Gas.", 9.5.sp, FontWeight.Bold, T.c.test, Modifier.width(34.dp))
                Box(Modifier.weight(1f).height(7.dp).clip(CircleShape).background(T.c.test.copy(alpha = 0.78f)))
                Num(money(gasCost), 10.5.sp, T.c.muted, FontWeight.SemiBold)
            }
        }

        if (!metrics.isUltraShort) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Txt("Base: ${n1(kmpl)} km/L · ${money(fuelPrice)}/L", 9.5.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
                Txt("Config ›", 10.sp, FontWeight.Bold, T.c.blue)
            }
        }
    }
}

// ============================================================================
// 8. MÓDULO "CHEGO LÁ?" (#10 — destinos salvos no Dash)
// ============================================================================

@Composable
internal fun DashCanIReachModuleCard(
    state: AppState,
    reals: DashReals,
    metrics: SlotMetrics,
) {
    val db = state.db
    val ver by db.version.collectAsState()
    val soc by remember { CarRepository.state.map { it.soc }.distinctUntilChanged() }.collectAsState(initial = null)
    val destinations = remember(ver) { VehicleExtrasStore.loadDestinations(db) }
    val pricePerKwh = remember(ver) { db.baseKwhPrice() }
    val effSoc = (soc ?: 70f).coerceIn(1f, 100f)
    val maxRows = when {
        metrics.isUltraShort -> 2
        metrics.isShort -> 2
        else -> 3
    }

    Column(
        Modifier.fillMaxSize().clickable { state.go(View.CanIReach) },
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            destinations.take(maxRows).forEach { dest ->
                val rKm = modeRangeFromReals(reals, dest.mode, effSoc)
                val res = evaluateReach(effSoc, rKm, dest.distanceKm, pricePerKwh)
                val col = when {
                    res.canReachRoundTrip -> T.c.batt
                    res.canReachOneWay -> T.c.blue
                    else -> T.c.miss
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(T.c.card2)
                        .padding(horizontal = 8.dp, vertical = if (metrics.isShort) 4.dp else 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(col))
                    Column(Modifier.weight(1f)) {
                        Txt(dest.name, 11.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                        Txt("${n0(dest.distanceKm)} km · ${money(res.estimatedCostBrl)}", 9.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Num(
                            if (res.arrivalSocPct >= 0f) "${n0(res.arrivalSocPct)}%" else "Não",
                            13.sp,
                            col,
                            FontWeight.Bold,
                        )
                        Txt(
                            if (res.canReachRoundTrip) "Ida/Volta ✓" else if (res.canReachOneWay) "Só ida" else "Carregar",
                            8.5.sp,
                            FontWeight.Bold,
                            if (res.canReachRoundTrip) T.c.batt else T.c.muted,
                        )
                    }
                }
            }
        }
        if (!metrics.isUltraShort) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Txt("Simulador rápido · SOC ${n0(effSoc)}%", 9.5.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
                Txt("Abrir ›", 10.sp, FontWeight.Bold, T.c.blue)
            }
        }
    }
}

// ============================================================================
// 9. MÓDULO REVISÕES PROGRAMADAS GEELY BRASIL (#11)
// ============================================================================

@Composable
internal fun DashRevisionsModuleCard(state: AppState, metrics: SlotMetrics) {
    val db = state.db
    val ver by db.version.collectAsState()
    val odo by remember { CarRepository.state.map { it.odometerKm }.distinctUntilChanged() }.collectAsState(initial = null)
    val cfg = remember(ver) { VehicleExtrasStore.loadRevisions(db) }
    val status = remember(ver, odo?.toInt()) {
        VehicleExtrasStore.computeNextRevision(db, cfg, odo?.toDouble())
    }
    val accent = when {
        status.isOverdue -> T.c.miss
        status.isUrgent -> T.c.test
        else -> T.c.batt
    }

    Column(
        Modifier.fillMaxSize().clickable { state.go(View.Revisions) },
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Txt("PRÓXIMA · GEELY BR", 8.5.sp, FontWeight.Bold, T.c.blue)
                Num("${n0(status.nextItem.km.toDouble())} km", if (metrics.isShort) 19.sp else 23.sp, T.c.ink, FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.End) {
                Txt("Preço fechado", 8.5.sp, FontWeight.SemiBold, T.c.muted)
                Num(money(status.nextItem.priceBrl), if (metrics.isShort) 17.sp else 20.sp, accent, FontWeight.Bold)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(T.c.track)) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(status.kmProgress.coerceIn(0.04f, 1f))
                        .clip(CircleShape)
                        .background(accent)
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Txt(
                    if (status.kmRemaining > 0) "Faltam ${n0(status.kmRemaining)} km" else "Revisão vencida!",
                    10.5.sp,
                    FontWeight.Bold,
                    if (status.isUrgent) accent else T.c.ink,
                    maxLines = 1,
                )
                val timeStr = status.daysRemaining?.let { d ->
                    when {
                        d <= 0L -> "Prazo vencido"
                        d >= 45L -> "~${d / 30} meses"
                        else -> "${d} dias"
                    }
                } ?: "Defina data ›"
                Txt(timeStr, 10.sp, FontWeight.SemiBold, T.c.blue, maxLines = 1)
            }
        }
    }
}

// ============================================================================
// 10. MÓDULO CRONÔMETRO ESPORTIVO 0–60 / 0–100 km/h (#13)
// ============================================================================

private enum class PerfPhase { WAIT_STOP, READY, RUNNING, FINISHED }

@Immutable
private data class PerfRunState(
    val phase: PerfPhase = PerfPhase.WAIT_STOP,
    val startMs: Long = 0L,
    val elapsedSec: Double = 0.0,
    val t50: Double? = null,
    val t60: Double? = null,
    val t100: Double? = null,
    val peakKw: Double = 0.0,
)

private object PerfTimerEngine {
    val state = MutableStateFlow(PerfRunState())

    fun update(db: Db, speedKmh: Float, motorPowerKw: Float?) {
        val now = System.currentTimeMillis()
        val cur = state.value
        val pwr = (motorPowerKw ?: 0f).toDouble().coerceAtLeast(0.0)

        when (cur.phase) {
            PerfPhase.WAIT_STOP -> {
                if (speedKmh <= 1.0f) {
                    state.value = PerfRunState(phase = PerfPhase.READY)
                }
            }
            PerfPhase.READY -> {
                if (speedKmh >= 1.8f) {
                    state.value = PerfRunState(
                        phase = PerfPhase.RUNNING,
                        startMs = now,
                        elapsedSec = 0.0,
                        peakKw = pwr,
                    )
                }
            }
            PerfPhase.RUNNING -> {
                val sec = ((now - cur.startMs) / 1000.0).coerceAtLeast(0.0)
                val nextPeak = maxOf(cur.peakKw, pwr)
                val n50 = cur.t50 ?: if (speedKmh >= 50f) sec else null
                val n60 = cur.t60 ?: if (speedKmh >= 60f) sec else null
                val n100 = cur.t100 ?: if (speedKmh >= 100f) sec else null

                if (n100 != null || sec >= 30.0 || (sec >= 2.0 && speedKmh <= 1.0f)) {
                    state.value = cur.copy(
                        phase = PerfPhase.FINISHED,
                        elapsedSec = n100 ?: sec,
                        t50 = n50,
                        t60 = n60,
                        t100 = n100,
                        peakKw = nextPeak,
                    )
                    VehicleExtrasStore.updatePerfRecords(db, n50, n60, n100, nextPeak.takeIf { it > 1.0 })
                } else {
                    state.value = cur.copy(
                        elapsedSec = sec,
                        t50 = n50,
                        t60 = n60,
                        peakKw = nextPeak,
                    )
                }
            }
            PerfPhase.FINISHED -> {
                // Fica segurando o resultado até o motorista zerar ou parar e arrancar novamente
            }
        }
    }

    fun reset(currentSpeed: Float) {
        state.value = PerfRunState(phase = if (currentSpeed <= 1.0f) PerfPhase.READY else PerfPhase.WAIT_STOP)
    }
}

@Composable
internal fun DashPerfTimerModuleCard(state: AppState, metrics: SlotMetrics) {
    val db = state.db
    val ver by db.version.collectAsState()
    val spdAndKw by remember {
        CarRepository.state.map { (it.speedKmh ?: 0f) to it.motorPowerKw }.distinctUntilChanged()
    }.collectAsState(initial = 0f to null)
    val run by PerfTimerEngine.state.collectAsState()
    val records = remember(ver) { VehicleExtrasStore.loadPerfRecords(db) }

    LaunchedEffect(spdAndKw) {
        PerfTimerEngine.update(db, spdAndKw.first, spdAndKw.second)
    }
    // Atualiza o cronômetro suavemente a 10 Hz enquanto RUNNING
    LaunchedEffect(run.phase, run.startMs) {
        while (run.phase == PerfPhase.RUNNING) {
            val sec = ((System.currentTimeMillis() - run.startMs) / 1000.0).coerceAtLeast(0.0)
            PerfTimerEngine.state.value = PerfTimerEngine.state.value.copy(elapsedSec = sec)
            delay(100L)
        }
    }

    val phaseCol = when (run.phase) {
        PerfPhase.READY -> T.c.batt
        PerfPhase.RUNNING -> T.c.test
        PerfPhase.FINISHED -> T.c.blue
        PerfPhase.WAIT_STOP -> T.c.muted
    }
    val phaseLbl = when (run.phase) {
        PerfPhase.READY -> "PRONTO · PISE FUNDO"
        PerfPhase.RUNNING -> "CRONOMETRANDO"
        PerfPhase.FINISHED -> "RESULTADO"
        PerfPhase.WAIT_STOP -> "PARE A 0 KM/H"
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(phaseCol))
                Txt(phaseLbl, 9.5.sp, FontWeight.Bold, phaseCol, maxLines = 1)
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(T.c.card2)
                    .clickable { PerfTimerEngine.reset(spdAndKw.first) }
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Txt("↻ Zerar", 9.5.sp, FontWeight.Bold, T.c.ink)
            }
        }

        // Cronômetro principal + Velocidade ao vivo + Pico kW
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Num("${n2(run.elapsedSec)}", if (metrics.isShort) 26.sp else 34.sp, T.c.ink, FontWeight.Bold)
                Txt("s", 13.sp, FontWeight.SemiBold, T.c.muted, Modifier.padding(bottom = 5.dp))
            }
            Column(horizontalAlignment = Alignment.End) {
                Num("${n0(spdAndKw.first)} km/h", if (metrics.isShort) 15.sp else 18.sp, phaseCol, FontWeight.Bold)
                if (run.peakKw > 0.5 || records.bestPeakKw != null) {
                    Txt(
                        "Pico ${n1(if (run.peakKw > 0.5) run.peakKw else (records.bestPeakKw ?: 0.0))} kW",
                        9.5.sp,
                        FontWeight.SemiBold,
                        T.c.muted,
                    )
                }
            }
        }

        // 3 Parciais: 0–50 · 0–60 · 0–100 (mostra da puxada atual ou recorde pessoal!)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            PerfSplitBox("0–50", run.t50, records.best0to50Sec, Modifier.weight(1f), metrics.isShort)
            PerfSplitBox("0–60", run.t60, records.best0to60Sec, Modifier.weight(1f), metrics.isShort)
            PerfSplitBox("0–100", run.t100, records.best0to100Sec, Modifier.weight(1f), metrics.isShort)
        }
    }
}

@Composable
private fun PerfSplitBox(
    label: String,
    currentSec: Double?,
    bestSec: Double?,
    modifier: Modifier = Modifier,
    compact: Boolean,
) {
    val shown = currentSec ?: bestSec
    val isCurrent = currentSec != null
    Column(
        modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (isCurrent) T.c.blue.copy(alpha = 0.14f) else T.c.card2)
            .padding(horizontal = 6.dp, vertical = if (compact) 4.dp else 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Txt(label, 8.5.sp, FontWeight.Bold, if (isCurrent) T.c.blue else T.c.muted, maxLines = 1)
        Num(
            shown?.let { "${n1(it)}s" } ?: "—",
            if (compact) 12.5.sp else 14.sp,
            if (isCurrent) T.c.blue else T.c.ink,
            FontWeight.Bold,
        )
        if (!compact && bestSec != null && !isCurrent) {
            Txt("recorde", 7.5.sp, FontWeight.Medium, T.c.batt)
        }
    }
}
