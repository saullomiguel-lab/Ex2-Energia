package com.energiaex2.app.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.energiaex2.app.BuildConfig
import com.energiaex2.app.R
import com.energiaex2.app.car.ActiveProjection
import com.energiaex2.app.car.CarRepository
import com.energiaex2.app.car.DashSystemController
import com.energiaex2.app.car.EmbeddedProjectionHost
import com.energiaex2.app.data.WeatherLocationManager
import com.energiaex2.app.ui.Barlow
import com.energiaex2.app.ui.GeelyFont
import com.energiaex2.app.ui.Num
import com.energiaex2.app.ui.T
import com.energiaex2.app.ui.Txt
import com.energiaex2.app.ui.money
import com.energiaex2.app.ui.n0
import com.energiaex2.app.ui.n1
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.roundToInt

// ============================================================================
// MODO CLEAN (OLHINHO) — Auto-ocultação inteligente com timer resetável ao toque
// ============================================================================

/**
 * Envolve qualquer card do Dash para suportar o Modo Clean (Olhinho fechado):
 * - Olhinho aberto (`zenMode == false`): exibe [expandedContent] diretamente sem custo extra.
 * - Olhinho fechado (`zenMode == true`): exibe [collapsedContent] (capa silenciosa minimalista).
 *   Ao tocar no card, revela [expandedContent] e reinicia automaticamente o timer de
 *   [timeoutSec] segundos a cada novo toque em qualquer controle interno, voltando suavemente
 *   ao modo limpo quando o motorista para de interagir.
 */
@Composable
internal fun ZenRevealCard(
    zenMode: Boolean,
    timeoutSec: Int,
    modifier: Modifier = Modifier,
    forceExpanded: Boolean = false,
    collapsedContent: @Composable (onReveal: () -> Unit) -> Unit,
    expandedContent: @Composable () -> Unit,
) {
    // Fast-path com ZERO overhead quando o Modo Clean (Olhinho) está desativado!
    if (!zenMode) {
        Box(modifier) { expandedContent() }
        return
    }

    var revealed by remember { mutableStateOf(false) }
    var touchNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(revealed, touchNonce, timeoutSec, forceExpanded) {
        if (revealed && !forceExpanded) {
            delay(timeoutSec.coerceIn(3, 30) * 1000L)
            revealed = false
        }
    }

    val showFull = revealed || forceExpanded

    Box(
        modifier.then(
            if (revealed) {
                Modifier.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            if (ev.changes.any { it.changedToDownIgnoreConsumed() }) {
                                touchNonce++
                            }
                        }
                    }
                }
            } else {
                Modifier
            }
        )
    ) {
        if (showFull) {
            expandedContent()
        } else {
            collapsedContent {
                revealed = true
                touchNonce++
            }
        }
    }
}

/** Capa silenciosa elegante para cards secundários quando o Olhinho está fechado. */
@Composable
internal fun ZenGlanceTile(
    @DrawableRes iconRes: Int,
    title: String,
    summary: String,
    onReveal: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = T.c.ink,
    alertDot: Color? = null,
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer()
            .clip(shape)
            .background(T.c.card)
            .then(if (!T.c.dark) Modifier.border(1.dp, T.c.line.copy(alpha = 0.4f), shape) else Modifier)
            .clickable(onClick = onReveal)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (alertDot != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(alertDot)
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(T.c.card2),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(24.dp),
                )
            }
            Txt(title, 13.sp, FontWeight.Bold, T.c.muted, family = GeelyFont, maxLines = 1, align = TextAlign.Center)
            if (summary.isNotBlank()) {
                Txt(summary, 15.5.sp, FontWeight.Bold, T.c.ink, maxLines = 1, align = TextAlign.Center)
            }
        }
    }
}

// ============================================================================
// CARTÃO DE CARPLAY / ANDROID AUTO EMBUTIDO (PROPORÇÃO NATIVA 1920:896 = 15:7)
// ============================================================================

@Composable
internal fun EmbeddedProjectionCard(
    zenMode: Boolean,
    zenTimeoutSec: Int,
    weatherSummary: String,
    batteryValueBrl: Double?,
    costPerKm: Double?,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activeKind by remember {
        DashSystemController.media
            .map { m ->
                when {
                    m.carPlayActive -> ActiveProjection.CARPLAY
                    m.androidAutoActive -> ActiveProjection.ANDROID_AUTO
                    else -> ActiveProjection.NONE
                }
            }
            .distinctUntilChanged()
    }.collectAsState(initial = ActiveProjection.NONE)

    LaunchedEffect(activeKind) {
        EmbeddedProjectionHost.updateDesired(ctx, activeKind)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    val m = DashSystemController.media.value
                    val cur = when {
                        m.carPlayActive -> ActiveProjection.CARPLAY
                        m.androidAutoActive -> ActiveProjection.ANDROID_AUTO
                        else -> ActiveProjection.NONE
                    }
                    EmbeddedProjectionHost.onHostResume(ctx, cur)
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> EmbeddedProjectionHost.onHostPause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val shape = RoundedCornerShape(20.dp)
    val borderCol = if (activeKind != ActiveProjection.NONE) T.c.batt.copy(alpha = 0.42f) else T.c.line.copy(alpha = 0.45f)

    Box(
        modifier
            .graphicsLayer()
            .clip(shape)
            .background(if (activeKind != ActiveProjection.NONE) Color.Black else T.c.card)
            .border(1.2.dp, borderCol, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (activeKind != ActiveProjection.NONE) {
            // Projeção ao vivo na proporção nativa exata 1920:896 (15:7) sem faixas pretas
            BoxWithConstraints(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val boxRatio = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else EmbeddedProjectionHost.NATIVE_ASPECT
                val nearExact = abs(boxRatio - EmbeddedProjectionHost.NATIVE_ASPECT) / EmbeddedProjectionHost.NATIVE_ASPECT < 0.03f
                val matchHeight = boxRatio > EmbeddedProjectionHost.NATIVE_ASPECT
                val fitMod = when {
                    nearExact -> Modifier.fillMaxSize()
                    matchHeight -> Modifier.fillMaxHeight().aspectRatio(EmbeddedProjectionHost.NATIVE_ASPECT, matchHeightConstraintsFirst = true)
                    else -> Modifier.fillMaxWidth().aspectRatio(EmbeddedProjectionHost.NATIVE_ASPECT, matchHeightConstraintsFirst = false)
                }
                Box(fitMod) {
                    if (BuildConfig.DEMO) {
                        DemoEmbeddedProjectionPreview(activeKind)
                    } else {
                        AndroidView(
                            factory = { c ->
                                EmbeddedProjectionHost.createProjectionView(c) {
                                    val m = DashSystemController.media.value
                                    when {
                                        m.carPlayActive -> ActiveProjection.CARPLAY
                                        m.androidAutoActive -> ActiveProjection.ANDROID_AUTO
                                        else -> ActiveProjection.NONE
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    // Botão discreto no topo central (não cobre nenhum botão do CarPlay/Google Maps/Waze; oculto no Modo Clean)
                    if (!zenMode) {
                        Box(
                            Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 5.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(Color(0x9C0A0E16))
                                .border(1.dp, Color(0x28FFFFFF), RoundedCornerShape(99.dp))
                                .clickable {
                                    EmbeddedProjectionHost.detachAndThen {
                                        if (activeKind == ActiveProjection.CARPLAY) DashSystemController.launchCarPlay(ctx)
                                        else DashSystemController.launchAndroidAuto(ctx)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        ) {
                            Txt("⤢ Tela cheia", 10.5.sp, FontWeight.Bold, Color(0xE6FFFFFF))
                        }
                    }
                }
            }
        } else {
            // Desconectado: "Aguardando conexão"
            ZenRevealCard(
                zenMode = zenMode,
                timeoutSec = zenTimeoutSec,
                modifier = Modifier.fillMaxSize(),
                collapsedContent = { onReveal ->
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clickable(onClick = onReveal)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(T.c.card2)
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Icon(painterResource(R.drawable.ic_geely_carplay), null, tint = T.c.ink, modifier = Modifier.size(26.dp))
                                Box(Modifier.width(1.dp).height(20.dp).background(T.c.line))
                                Icon(painterResource(R.drawable.ic_geely_android_auto), null, tint = T.c.ink, modifier = Modifier.size(24.dp))
                            }
                            Txt("Aguardando conexão", 20.sp, FontWeight.Bold, T.c.ink, family = GeelyFont)
                            Txt(weatherSummary, 13.sp, FontWeight.SemiBold, T.c.muted)
                        }
                    }
                },
                expandedContent = {
                    val weather by WeatherLocationManager.weather.collectAsState()
                    val ambientC by remember {
                        CarRepository.state.map { it.ambientC?.roundToInt()?.toFloat() }.distinctUntilChanged()
                    }.collectAsState(initial = null)
                    WaitingProjectionStage(
                        weather = weather,
                        ambientC = ambientC,
                        batteryValueBrl = batteryValueBrl,
                        costPerKm = costPerKm,
                        onOpenCarPlay = { DashSystemController.launchCarPlay(ctx) },
                        onOpenAndroidAuto = { DashSystemController.launchAndroidAuto(ctx) },
                    )
                },
            )
        }
    }
}

@Composable
private fun WaitingProjectionStage(
    weather: com.energiaex2.app.data.WeatherState,
    ambientC: Float?,
    batteryValueBrl: Double?,
    costPerKm: Double?,
    onOpenCarPlay: () -> Unit,
    onOpenAndroidAuto: () -> Unit,
) {
    val dark = T.c.dark
    val bgBrush = remember(dark) {
        Brush.linearGradient(
            listOf(
                if (dark) Color(0xFF121A28) else Color(0xFFFFFFFF),
                if (dark) Color(0xFF101824) else Color(0xFFF3F7FC),
            )
        )
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(bgBrush)
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(T.c.test))
                Txt("AGUARDANDO CONEXÃO", 13.sp, FontWeight.Bold, T.c.ink, family = GeelyFont)
            }
            Txt("Bluetooth e USB prontos", 12.sp, FontWeight.SemiBold, T.c.muted)
        }

        Row(
            Modifier.fillMaxWidth().weight(1f).padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Esquerda: Título + instrução + botões rápidos
            Column(
                Modifier.weight(1.1f),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(T.c.card2)
                            .border(1.dp, T.c.line.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_geely_carplay), null, tint = T.c.ink, modifier = Modifier.size(24.dp))
                        Box(Modifier.width(1.dp).height(18.dp).background(T.c.line))
                        Icon(painterResource(R.drawable.ic_geely_android_auto), null, tint = T.c.ink, modifier = Modifier.size(22.dp))
                    }
                    Column {
                        Txt("Apple CarPlay &", 22.sp, FontWeight.Bold, T.c.ink, family = GeelyFont)
                        Txt("Android Auto", 22.sp, FontWeight.Bold, T.c.ink, family = GeelyFont)
                    }
                }

                Txt(
                    "Conecte seu iPhone ou Android por Bluetooth ou cabo USB. A tela aparece automaticamente aqui.",
                    13.5.sp,
                    FontWeight.Medium,
                    T.c.muted,
                    lineHeight = 19.sp,
                )

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(T.c.card2)
                            .border(1.dp, T.c.line.copy(alpha = 0.5f), RoundedCornerShape(13.dp))
                            .clickable(onClick = onOpenCarPlay)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(painterResource(R.drawable.ic_geely_carplay), null, tint = T.c.ink, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Txt("Abrir CarPlay", 13.5.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                    }
                    Row(
                        Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(T.c.card2)
                            .border(1.dp, T.c.line.copy(alpha = 0.5f), RoundedCornerShape(13.dp))
                            .clickable(onClick = onOpenAndroidAuto)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(painterResource(R.drawable.ic_geely_android_auto), null, tint = T.c.ink, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(8.dp))
                        Txt("Abrir Android Auto", 13.5.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                    }
                }
            }

            // Direita: Clima + GPS + resumo Energia EX2 enquanto desconectado
            Column(
                Modifier.weight(0.9f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(15.dp))
                        .background(T.c.card2)
                        .border(1.dp, T.c.line.copy(alpha = 0.45f), RoundedCornerShape(15.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                            Icon(painterResource(R.drawable.ic_geely_gps), null, tint = T.c.blue, modifier = Modifier.size(15.dp))
                            Txt(weather.cityArea, 13.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                        }
                        if (weather.rainPct != null) {
                            Txt("${weather.rainPct}% chuva", 11.5.sp, FontWeight.Bold, T.c.e2)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Num(weather.tempC?.let { "${it}°" } ?: "--°", 42.sp, T.c.ink, FontWeight.Bold)
                            Column(Modifier.padding(bottom = 4.dp)) {
                                Txt(weather.condition, 13.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                                val mm = if (weather.minC != null && weather.maxC != null) "${weather.minC}° / ${weather.maxC}°" else "--"
                                Txt(mm, 11.5.sp, FontWeight.Medium, T.c.muted)
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Txt("EXTERNA", 10.sp, FontWeight.Bold, T.c.muted)
                            Num(ambientC?.let { "${n0(it)}°" } ?: "--°", 30.sp, T.c.ink, FontWeight.Bold)
                        }
                    }
                }

                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(15.dp))
                        .background(T.c.card2)
                        .border(1.dp, T.c.line.copy(alpha = 0.45f), RoundedCornerShape(15.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Txt("VALOR NA BATERIA", 10.sp, FontWeight.Bold, T.c.muted)
                        Num(batteryValueBrl?.let { money(it) } ?: "--", 20.sp, T.c.batt, FontWeight.Bold)
                    }
                    Box(Modifier.width(1.dp).height(34.dp).background(T.c.line.copy(alpha = 0.5f)))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Txt("CUSTO REAL / KM", 10.sp, FontWeight.Bold, T.c.muted)
                        Num(costPerKm?.let { money(it) } ?: "--", 20.sp, T.c.ink, FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DemoEmbeddedProjectionPreview(kind: ActiveProjection) {
    Box(
        Modifier
            .fillMaxSize()
            .background(if (kind == ActiveProjection.CARPLAY) Color(0xFF101929) else Color(0xFF0E1821))
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                painterResource(if (kind == ActiveProjection.CARPLAY) R.drawable.ic_geely_carplay else R.drawable.ic_geely_android_auto),
                null,
                tint = Color.White,
                modifier = Modifier.size(40.dp),
            )
            Txt(
                if (kind == ActiveProjection.CARPLAY) "Apple CarPlay (Demo 15:7)" else "Android Auto (Demo 15:7)",
                18.sp,
                FontWeight.Bold,
                Color.White,
                family = GeelyFont,
            )
            Txt("No carro exibe a projeção ao vivo a 60 FPS nesta área.", 13.sp, FontWeight.Medium, Color(0xAAFFFFFF))
        }
    }
}

// ============================================================================
// NOVO CARD UNIFICADO: INCLINAÇÃO + BÚSSOLA
// ============================================================================

@Composable
internal fun DashInclineCompassPage(compact: Boolean = false) {
    val inclinePct by remember {
        CarRepository.state.map { it.roadInclinePct?.let { p -> (p * 2f).roundToInt() / 2f } }.distinctUntilChanged()
    }.collectAsState(initial = null)
    val compass by WeatherLocationManager.compass.collectAsState()

    val inclineDeg = remember(inclinePct) {
        inclinePct?.let { Math.toDegrees(atan((it / 100.0))).toFloat() }
    }
    val animPitch by animateFloatAsState(
        targetValue = (inclineDeg ?: 0f).coerceIn(-25f, 25f),
        animationSpec = tween(220),
        label = "pitch",
    )
    val animHeading by animateFloatAsState(
        targetValue = compass.headingDeg ?: 0f,
        animationSpec = tween(280),
        label = "heading",
    )
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) }
    val bodyPath = remember { Path() }
    val northPath = remember { Path() }
    val southPath = remember { Path() }

    val ink = T.c.ink
    val muted = T.c.muted
    val blue = T.c.blue
    val batt = T.c.batt
    val accentPitch = when {
        inclineDeg == null -> muted
        abs(inclineDeg) >= 8f -> T.c.test
        abs(inclineDeg) >= 2f -> blue
        else -> batt
    }

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Esquerda: Inclinação da via (CAN ESC_RoadInclnRoadIncln)
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(13.dp))
                .background(T.c.card2.copy(alpha = if (T.c.dark) 0.72f else 0.92f))
                .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 5.dp else 8.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Txt("Inclinação", if (compact) 10.sp else 11.sp, FontWeight.Bold, T.c.muted, maxLines = 1)
                val degTxt = inclineDeg?.let {
                    val r = it.roundToInt()
                    if (r > 0) "+${r}°" else "${r}°"
                } ?: "--°"
                Num(degTxt, if (compact) 15.5.sp else 19.sp, accentPitch, FontWeight.Bold)
            }

            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height * 0.58f
                    val lineLen = size.width * 0.78f
                    // Linha de referência horizontal (0°)
                    drawLine(
                        color = muted.copy(alpha = 0.35f),
                        start = Offset(cx - lineLen / 2f, cy),
                        end = Offset(cx + lineLen / 2f, cy),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = dashEffect,
                    )
                    // Carro inclinando conforme o ângulo da via (positivo = subida para direita -> rotaciona CCW)
                    rotate(degrees = -animPitch, pivot = Offset(cx, cy)) {
                        val cw = (size.width * 0.56f).coerceAtMost(130.dp.toPx())
                        val ch = cw * 0.36f
                        val wheelR = ch * 0.28f
                        val left = cx - cw / 2f
                        val right = cx + cw / 2f
                        val baseY = cy - wheelR * 0.55f

                        // Piso inclinado
                        drawLine(
                            color = accentPitch.copy(alpha = 0.75f),
                            start = Offset(cx - lineLen * 0.44f, cy),
                            end = Offset(cx + lineLen * 0.44f, cy),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        // Silhueta minimalista hatchback EV
                        bodyPath.reset()
                        bodyPath.moveTo(left + cw * 0.05f, baseY)
                        bodyPath.lineTo(left + cw * 0.05f, baseY - ch * 0.45f)
                        bodyPath.lineTo(left + cw * 0.22f, baseY - ch * 0.92f)
                        bodyPath.lineTo(left + cw * 0.65f, baseY - ch * 0.95f)
                        bodyPath.lineTo(left + cw * 0.84f, baseY - ch * 0.52f)
                        bodyPath.lineTo(right - cw * 0.04f, baseY - ch * 0.38f)
                        bodyPath.lineTo(right - cw * 0.04f, baseY)
                        bodyPath.close()
                        drawPath(bodyPath, color = ink.copy(alpha = 0.14f))
                        drawPath(bodyPath, color = ink, style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round))
                        // Rodas
                        val w1 = Offset(left + cw * 0.24f, baseY)
                        val w2 = Offset(right - cw * 0.22f, baseY)
                        drawCircle(color = ink, radius = wheelR, center = w1, style = Stroke(width = 2.dp.toPx()))
                        drawCircle(color = ink, radius = wheelR, center = w2, style = Stroke(width = 2.dp.toPx()))
                    }
                }
            }

            val pct = inclinePct
            val pitchSub = when {
                pct == null -> "Aguardando sensor CAN"
                pct > 1.5f -> "Subida · +${n1(pct)}%"
                pct < -1.5f -> "Descida · ${n1(pct)}%"
                else -> "Plano · ${n1(abs(pct))}%"
            }
            Txt(pitchSub, if (compact) 9.5.sp else 11.sp, FontWeight.SemiBold, T.c.muted, maxLines = 1)
        }

        // Direita: Bússola GPS
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(13.dp))
                .background(T.c.card2.copy(alpha = if (T.c.dark) 0.72f else 0.92f))
                .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 5.dp else 8.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Txt("Bússola", if (compact) 10.sp else 11.sp, FontWeight.Bold, T.c.muted, maxLines = 1)
                Num(
                    if (compass.headingDeg != null) "${compass.headingDeg!!.roundToInt()}°" else "--°",
                    if (compact) 15.sp else 18.sp,
                    if (compass.headingDeg != null) T.c.ink else T.c.muted,
                    FontWeight.Bold,
                )
            }

            Box(Modifier.fillMaxWidth().weight(1f).padding(vertical = 2.dp), contentAlignment = Alignment.Center) {
                val hasHeading = compass.headingDeg != null
                Canvas(Modifier.fillMaxHeight().aspectRatio(1f)) {
                    val r = size.minDimension / 2f - 4.dp.toPx()
                    val c = Offset(size.width / 2f, size.height / 2f)
                    drawCircle(color = muted.copy(alpha = 0.28f), radius = r, center = c, style = Stroke(width = 2.dp.toPx()))
                    // 8 marcações de rosa dos ventos
                    for (i in 0 until 8) {
                        val a = i * 45f
                        rotate(a, pivot = c) {
                            val len = if (i % 2 == 0) 8.dp.toPx() else 4.dp.toPx()
                            val col = if (i == 0) Color(0xFFEF4444) else muted.copy(alpha = 0.55f)
                            drawLine(col, Offset(c.x, c.y - r), Offset(c.x, c.y - r + len), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                        }
                    }
                    // Agulha apontando o rumo
                    rotate(if (hasHeading) animHeading else 0f, pivot = c) {
                        northPath.reset()
                        northPath.moveTo(c.x, c.y - r * 0.68f)
                        northPath.lineTo(c.x + 5.dp.toPx(), c.y)
                        northPath.lineTo(c.x - 5.dp.toPx(), c.y)
                        northPath.close()
                        southPath.reset()
                        southPath.moveTo(c.x, c.y + r * 0.62f)
                        southPath.lineTo(c.x + 4.dp.toPx(), c.y)
                        southPath.lineTo(c.x - 4.dp.toPx(), c.y)
                        southPath.close()
                        drawPath(northPath, color = if (hasHeading) blue else muted.copy(alpha = 0.35f))
                        drawPath(southPath, color = muted.copy(alpha = 0.4f))
                        drawCircle(color = ink, radius = 3.5.dp.toPx(), center = c)
                    }
                }
            }

            val compSub = when {
                !compass.gpsEnabled -> "GPS desligado"
                compass.headingDeg != null -> "Rumo GPS · ${compass.cardinal}"
                compass.hasFix -> "Em movimento p/ calibrar"
                else -> "Aguardando sinal GPS"
            }
            Txt(compSub, if (compact) 9.5.sp else 11.sp, FontWeight.SemiBold, T.c.muted, maxLines = 1)
        }
    }
}

@Composable
internal fun inclineCompassSummary(): String {
    val car by CarRepository.state.collectAsState()
    val compass by WeatherLocationManager.compass.collectAsState()
    val deg = car.roadInclinePct?.let { "${Math.toDegrees(atan((it / 100.0))).roundToInt()}°" } ?: "--°"
    val dir = if (compass.headingDeg != null) compass.cardinal else "GPS"
    return "$deg · $dir"
}
