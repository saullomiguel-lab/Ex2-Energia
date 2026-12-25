package com.energiaex2.app.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.energiaex2.app.R
import com.energiaex2.app.car.CarRepository
import com.energiaex2.app.car.CarState
import com.energiaex2.app.car.ChargeControlState
import com.energiaex2.app.car.DashSystemController
import com.energiaex2.app.car.Plug
import com.energiaex2.app.car.VehicleProps
import com.energiaex2.app.data.AppUpdater
import com.energiaex2.app.data.ChargeSample
import com.energiaex2.app.data.ChargeSession
import com.energiaex2.app.data.ChargeSlices
import com.energiaex2.app.data.ChargeSlicesSnapshot
import com.energiaex2.app.data.Energy
import com.energiaex2.app.data.HourlyForecast
import com.energiaex2.app.data.Recorder
import com.energiaex2.app.data.Trip
import com.energiaex2.app.data.WeatherLocationManager
import com.energiaex2.app.car.EmbeddedProjectionHost
import com.energiaex2.app.ui.AppDialog
import com.energiaex2.app.ui.AppState
import com.energiaex2.app.ui.Barlow
import com.energiaex2.app.ui.BaseText
import com.energiaex2.app.ui.DashReals
import com.energiaex2.app.ui.GeelyFont
import com.energiaex2.app.ui.Ghost
import com.energiaex2.app.ui.I18n
import com.energiaex2.app.ui.LocalAppLang
import com.energiaex2.app.ui.Muted
import com.energiaex2.app.ui.Num
import com.energiaex2.app.ui.Pill
import com.energiaex2.app.ui.PillKind
import com.energiaex2.app.ui.T
import com.energiaex2.app.ui.Tog
import com.energiaex2.app.ui.Txt
import com.energiaex2.app.ui.View
import com.energiaex2.app.ui.brl
import com.energiaex2.app.ui.money
import com.energiaex2.app.ui.n0
import com.energiaex2.app.ui.n1
import com.energiaex2.app.ui.n2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class ClimateSizeMode { COMPACT, NORMAL, WIDE, SLIM, BAR }
private enum class VerticalHeroVariant { FULL, TOP, SLIM }

@Immutable
private data class ShortcutDef(
    val id: String,
    val label: String,
    @param:DrawableRes val iconRes: Int,
)

@Immutable
private data class DashTripRow(
    val title: String,
    val subtitle: String,
    val consLabel: String,
    val whLabel: String,
)

@Immutable
private data class DashChargeRow(
    val id: Long,
    val type: String,
    val title: String,
    val subtitle: String,
    val costLabel: String,
)

@Immutable
private data class DashCalendarSnap(
    val todayDay: Int = 1,
    val daysInMonth: Int = 30,
    val firstDow: Int = 0,
    val monthName: String = "",
    val kmByDay: Map<Int, Double> = emptyMap(),
    val kwhByDay: Map<Int, Double> = emptyMap(),
)

/**
 * Snapshot imutável pré-carregado em Dispatchers.IO:
 * garante ZERO consultas SQLite e ZERO alocações de Calendar na thread de UI durante o arraste!
 */
@Immutable
private data class DashDbSnapshot(
    val loaded: Boolean = false,
    val activeTrip: Trip? = null,
    val lastTrip: Trip? = null,
    val activeCharge: ChargeSession? = null,
    val activeChargeSamples: List<ChargeSample> = emptyList(),
    val activeChargeStationName: String = "",
    val activeChargeUnitPrice: Double = 0.0,
    val activeChargeFee: Double = 0.0,
    val slicesSnap: ChargeSlicesSnapshot? = null,
    val basePrice: Double = 0.0,
    val costPerKm: Double? = null,
    val recentTrips: List<DashTripRow> = emptyList(),
    val monthChargeKwh: Double = 0.0,
    val monthChargeCost: Double = 0.0,
    val recentCharges: List<DashChargeRow> = emptyList(),
    val cal: DashCalendarSnap = DashCalendarSnap(),
)

@Immutable
private data class PagerPageMeta(
    val title: String,
    val titleColor: Color? = null,
    val accentDot: Color? = null,
    val onHeaderTap: (() -> Unit)? = null,
)

@Immutable
private data class PagerPages(val items: List<PagerPageMeta>)

private val CORE_SHORTCUTS = listOf(
    ShortcutDef("aeb", "AEB", R.drawable.ic_geely_aeb),
    ShortcutDef("autohold", "Auto Hold", R.drawable.ic_geely_autohold),
    ShortcutDef("esc", "ESC OFF", R.drawable.ic_geely_esc),
    ShortcutDef("wireless", "Sem fio", R.drawable.ic_geely_wireless),
    ShortcutDef("cam360", "360°", R.drawable.ic_geely_cam360),
    ShortcutDef("windows", "Vidros", R.drawable.ic_geely_windows),
    ShortcutDef("hdc", "Descida", R.drawable.ic_geely_hdc),
    ShortcutDef("screenoff", "Tela Off", R.drawable.ic_geely_screenoff),
)

private val QUICK_SHORTCUT_IDS = setOf("autohold", "cam360", "windows", "screenoff")

private val COLD_SEG_COLORS = listOf(
    Color(0xFF1565FF), Color(0xFF1E78FF), Color(0xFF288CFF), Color(0xFF33A1FF),
    Color(0xFF42B5FF), Color(0xFF56C6FF), Color(0xFF6DD4FF), Color(0xFF8BE0FF),
)
private val HOT_SEG_COLORS = listOf(
    Color(0xFFFFB84D), Color(0xFFFFA53B), Color(0xFFFF912C), Color(0xFFFF7D24),
    Color(0xFFFB6922), Color(0xFFF65624), Color(0xFFEF4429), Color(0xFFE6322E),
)

internal fun carPhotoRes(model: String, color: String): Int = when (model) {
    "pro" -> when (color) {
        "branco" -> R.drawable.ex2_pro_branco
        "cinza" -> R.drawable.ex2_pro_cinza
        "prata" -> R.drawable.ex2_pro_prata
        else -> R.drawable.ex2_pro_verde
    }
    else -> when (color) {
        "branco" -> R.drawable.ex2_max_branco
        "cinza" -> R.drawable.ex2_max_cinza
        "prata" -> R.drawable.ex2_max_prata
        else -> R.drawable.ex2_max_verde
    }
}

@Composable
private fun GeelyIcon(
    @DrawableRes resId: Int,
    tint: Color,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Icon(
        painter = painterResource(resId),
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(size),
    )
}

/** Superfície limpa estilo Flyme Auto + isolamento de RenderNode (graphicsLayer) para 60 FPS. */
@Composable
private fun dashSurface(radius: Dp = 18.dp, accentBorder: Color? = null): Modifier {
    val shape = RoundedCornerShape(radius)
    val base = Modifier.graphicsLayer().clip(shape).background(T.c.card)
    return if (accentBorder != null) {
        base.border(1.2.dp, accentBorder, shape)
    } else if (!T.c.dark) {
        base.border(1.dp, T.c.line.copy(alpha = 0.4f), shape)
    } else {
        base
    }
}

@Composable
private fun softTile(active: Boolean = false, activeColor: Color = T.c.blue, radius: Dp = 11.dp): Modifier {
    val shape = RoundedCornerShape(radius)
    val bg = if (active) activeColor else T.c.card2
    return Modifier.clip(shape).background(bg)
}

/**
 * Cabeçalho isolado do carrossel: só este pequeno Row recompõe quando a página muda,
 * nunca interferindo na animação do HorizontalPager!
 */
@Composable
private fun SwipePagerHeader(
    pages: PagerPages,
    pagerState: PagerState,
    compactChrome: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val currentPage by remember(pagerState) { derivedStateOf { pagerState.currentPage } }
    val cur = pages.items.getOrElse(currentPage) { pages.items.first() }

    Row(
        Modifier.fillMaxWidth().height(if (compactChrome) 18.dp else 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        val titleMod = if (cur.onHeaderTap != null) {
            Modifier.weight(1f).clickable { cur.onHeaderTap.invoke() }
        } else {
            Modifier.weight(1f)
        }
        Row(titleMod, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Txt(
                cur.title,
                if (compactChrome) 12.5.sp else 14.sp,
                FontWeight.Bold,
                cur.titleColor ?: T.c.ink,
                family = GeelyFont,
                maxLines = 1,
            )
            if (cur.onHeaderTap != null) {
                Txt("↗", if (compactChrome) 11.sp else 12.sp, FontWeight.Bold, T.c.blue, maxLines = 1)
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compactChrome) 4.dp else 5.dp),
        ) {
            pages.items.forEachIndexed { idx, meta ->
                val active = currentPage == idx
                val col = when {
                    active && meta.accentDot != null -> meta.accentDot
                    active -> T.c.ink
                    else -> T.c.muted.copy(alpha = 0.36f)
                }
                Box(
                    Modifier
                        .height(if (compactChrome) 5.dp else 6.dp)
                        .width(if (active) (if (compactChrome) 16.dp else 20.dp) else (if (compactChrome) 5.dp else 6.dp))
                        .clip(CircleShape)
                        .background(col)
                        .clickable { scope.launch { pagerState.animateScrollToPage(idx) } }
                )
            }
        }
    }
}

/**
 * Cartão deslizável fluido otimizado para 60 FPS na central Android 9:
 * - RenderNode isolado em cada página (graphicsLayer)
 * - Cabeçalho isolado via derivedStateOf
 * - Fling leve (22% da largura já muda de página com fluidez)
 * - Chrome adaptativo: encolhe padding/cabeçalho em slots baixos (Layouts D/E/F)
 */
@Composable
private fun SwipePagerCard(
    pages: PagerPages,
    pagerState: PagerState,
    modifier: Modifier = Modifier,
    zenMode: Boolean = false,
    zenTimeoutSec: Int = 8,
    zenGlance: (@Composable (onReveal: () -> Unit) -> Unit)? = null,
    content: @Composable (page: Int) -> Unit,
) {
    val fling = PagerDefaults.flingBehavior(
        state = pagerState,
        snapPositionalThreshold = 0.22f,
    )

    val cardBody: @Composable () -> Unit = {
        BoxWithConstraints(dashSurface(radius = 18.dp).fillMaxSize()) {
            val compactChrome = maxHeight < 185.dp
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = if (compactChrome) 10.dp else 13.dp,
                        vertical = if (compactChrome) 7.dp else 11.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(if (compactChrome) 5.dp else 8.dp),
            ) {
                SwipePagerHeader(pages = pages, pagerState = pagerState, compactChrome = compactChrome)

                HorizontalPager(
                    state = pagerState,
                    flingBehavior = fling,
                    beyondViewportPageCount = 1,
                    key = { it },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                ) { page ->
                    Box(Modifier.fillMaxSize().graphicsLayer()) {
                        content(page)
                    }
                }
            }
        }
    }

    if (zenGlance != null) {
        ZenRevealCard(
            zenMode = zenMode,
            timeoutSec = zenTimeoutSec,
            modifier = modifier,
            collapsedContent = zenGlance,
            expandedContent = cardBody,
        )
    } else {
        Box(modifier) { cardBody() }
    }
}

@Composable
fun DashScreen(
    state: AppState,
    reals: DashReals,
) {
    val screenOff by DashSystemController.screenOff.collectAsState()
    val ver by state.db.version.collectAsState()

    // Só observa isCharging + soc arredondado (1%) com distinctUntilChanged para ZERO recomposição durante o arraste!
    val chargeSocPair by remember {
        CarRepository.state.map { it.isCharging to it.soc?.roundToInt() }.distinctUntilChanged()
    }.collectAsState(initial = false to null)
    val isCharging = chargeSocPair.first
    val socRounded = chargeSocPair.second

    val model = remember(ver) { state.db.setting("dash_model") ?: "max" }
    val color = remember(ver) { state.db.setting("dash_color") ?: "verde" }
    val layoutConfig = remember(ver) { DashLayoutConfig.load(state.db) }
    val layoutMode = layoutConfig.skeleton.code
    val zenMode = remember(ver) { state.db.setting("dash_zen_mode") == "1" }
    val zenTimeoutSec = remember(ver) {
        state.db.setting("dash_zen_timeout_sec")?.toIntOrNull()?.coerceIn(3, 30) ?: 8
    }
    val smartStopEnabled = remember(ver) { state.db.setting("dash_smart_stop_timer") != "0" }
    val parkSummaryEnabled = remember(ver) { state.db.setting("dash_park_summary") != "0" }
    val onToggleZen: () -> Unit = {
        state.db.setSetting("dash_zen_mode", if (zenMode) "0" else "1")
    }

    // Automação: Contador parado inteligente (1 Hz sem recompor DashScreen!)
    LaunchedEffect(smartStopEnabled) {
        while (true) {
            val s = CarRepository.state.value
            SmartStopTimerState.tick(s.speedKmh, s.gear, smartStopEnabled)
            delay(1_000L)
        }
    }

    val appLang = LocalAppLang.current
    // Pré-carrega TODOS os dados de SQLite em background (Dispatchers.IO) — zero lag ao arrastar!
    var dbSnap by remember { mutableStateOf(DashDbSnapshot()) }
    LaunchedEffect(ver, socRounded, appLang) {
        val loaded = withContext(Dispatchers.IO) {
            buildDashDbSnapshot(state, socRounded?.toFloat())
        }
        dbSnap = loaded
    }

    var settingsOpen by remember { mutableStateOf(false) }
    var layoutEditorOpen by remember { mutableStateOf(false) }
    var stationPickerOpen by remember { mutableStateOf(false) }
    var tripPriceOpen by remember { mutableStateOf(false) }

    var preferChargeCard by remember { mutableStateOf(true) }
    var wasCharging by remember { mutableStateOf(isCharging) }
    LaunchedEffect(isCharging) {
        if (isCharging && !wasCharging) preferChargeCard = true
        wasCharging = isCharging
    }

    Box(Modifier.fillMaxSize().background(T.c.scr)) {
        if (layoutEditorOpen) {
            DashLayoutEditorScreen(
                initialConfig = layoutConfig,
                model = model,
                color = color,
                onCancel = { layoutEditorOpen = false },
                onSave = { newCfg ->
                    DashLayoutConfig.save(state.db, newCfg)
                    layoutEditorOpen = false
                },
            )
        } else when (layoutMode) {
            "D", "E", "F" -> {
                DashCarPlayRoot(
                    layoutConfig = layoutConfig,
                    state = state,
                    reals = reals,
                    dbSnap = dbSnap,
                    model = model,
                    color = color,
                    isCharging = isCharging,
                    zenMode = zenMode,
                    zenTimeoutSec = zenTimeoutSec,
                    parkSummaryEnabled = parkSummaryEnabled,
                    onToggleZen = onToggleZen,
                    onOpenSettings = { settingsOpen = true },
                    preferChargeCard = preferChargeCard,
                    onSetPreferCharge = { preferChargeCard = it },
                    onPickStation = { stationPickerOpen = true },
                )
            }
            else -> {
                val topSlotId = when (layoutMode) {
                    "A" -> "a_top_right"
                    "C" -> "c_top_right"
                    else -> "b_top_right"
                }
                val smallestSlotId = when (layoutMode) {
                    "A" -> "a_top_right"
                    "C" -> "c_bot_left"
                    else -> "b_bot_right"
                }
                val heroRow: @Composable (Modifier) -> Unit = { rowMod ->
                    Row(rowMod, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        val heroBlock: @Composable () -> Unit = {
                            VehicleHeroCard(
                                state = state,
                                reals = reals,
                                dbSnap = dbSnap,
                                model = model,
                                color = color,
                                zenMode = zenMode,
                                zenTimeoutSec = zenTimeoutSec,
                                parkSummaryEnabled = parkSummaryEnabled,
                                onToggleZen = onToggleZen,
                                onOpenSettings = { settingsOpen = true },
                                modifier = Modifier.weight(0.705f).fillMaxHeight(),
                            )
                        }
                        val sideSlot: @Composable () -> Unit = {
                            ModularSlotHost(
                                slotId = topSlotId,
                                modules = layoutConfig.modulesFor(topSlotId),
                                state = state,
                                reals = reals,
                                dbSnap = dbSnap,
                                isCharging = isCharging,
                                climateMode = ClimateSizeMode.COMPACT,
                                compact = true,
                                narrow = true,
                                isSmallestSlot = topSlotId == smallestSlotId,
                                zenMode = zenMode,
                                zenTimeoutSec = zenTimeoutSec,
                                preferChargeCard = preferChargeCard,
                                onSetPreferCharge = { preferChargeCard = it },
                                onPickStation = { stationPickerOpen = true },
                                modifier = Modifier.weight(0.295f).fillMaxHeight(),
                            )
                        }
                        if (!layoutConfig.heroOnRight) {
                            heroBlock(); sideSlot()
                        } else {
                            sideSlot(); heroBlock()
                        }
                    }
                }
                val modularRow: @Composable (Modifier) -> Unit = { rowMod ->
                    when (layoutMode) {
                        "A" -> Row(rowMod, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                            ModularSlotHost(
                                slotId = "a_bot_left",
                                modules = layoutConfig.modulesFor("a_bot_left"),
                                state = state,
                                reals = reals,
                                dbSnap = dbSnap,
                                isCharging = isCharging,
                                climateMode = ClimateSizeMode.NORMAL,
                                compact = false,
                                narrow = false,
                                isSmallestSlot = "a_bot_left" == smallestSlotId,
                                zenMode = zenMode,
                                zenTimeoutSec = zenTimeoutSec,
                                preferChargeCard = preferChargeCard,
                                onSetPreferCharge = { preferChargeCard = it },
                                onPickStation = { stationPickerOpen = true },
                                modifier = Modifier.weight(0.47f).fillMaxHeight(),
                            )
                            ModularSlotHost(
                                slotId = "a_bot_right",
                                modules = layoutConfig.modulesFor("a_bot_right"),
                                state = state,
                                reals = reals,
                                dbSnap = dbSnap,
                                isCharging = isCharging,
                                climateMode = ClimateSizeMode.NORMAL,
                                compact = false,
                                narrow = false,
                                isSmallestSlot = "a_bot_right" == smallestSlotId,
                                zenMode = zenMode,
                                zenTimeoutSec = zenTimeoutSec,
                                preferChargeCard = preferChargeCard,
                                onSetPreferCharge = { preferChargeCard = it },
                                onPickStation = { stationPickerOpen = true },
                                modifier = Modifier.weight(0.53f).fillMaxHeight(),
                            )
                        }
                        "C" -> Row(rowMod, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                            ModularSlotHost(
                                slotId = "c_bot_left",
                                modules = layoutConfig.modulesFor("c_bot_left"),
                                state = state,
                                reals = reals,
                                dbSnap = dbSnap,
                                isCharging = isCharging,
                                climateMode = ClimateSizeMode.COMPACT,
                                compact = true,
                                narrow = true,
                                isSmallestSlot = "c_bot_left" == smallestSlotId,
                                zenMode = zenMode,
                                zenTimeoutSec = zenTimeoutSec,
                                preferChargeCard = preferChargeCard,
                                onSetPreferCharge = { preferChargeCard = it },
                                onPickStation = { stationPickerOpen = true },
                                modifier = Modifier.weight(0.33f).fillMaxHeight(),
                            )
                            ModularSlotHost(
                                slotId = "c_bot_right",
                                modules = layoutConfig.modulesFor("c_bot_right"),
                                state = state,
                                reals = reals,
                                dbSnap = dbSnap,
                                isCharging = isCharging,
                                climateMode = ClimateSizeMode.WIDE,
                                compact = false,
                                narrow = false,
                                isSmallestSlot = "c_bot_right" == smallestSlotId,
                                zenMode = zenMode,
                                zenTimeoutSec = zenTimeoutSec,
                                preferChargeCard = preferChargeCard,
                                onSetPreferCharge = { preferChargeCard = it },
                                onPickStation = { stationPickerOpen = true },
                                modifier = Modifier.weight(0.67f).fillMaxHeight(),
                            )
                        }
                        else -> Row(rowMod, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                            ModularSlotHost(
                                slotId = "b_bot_left",
                                modules = layoutConfig.modulesFor("b_bot_left"),
                                state = state,
                                reals = reals,
                                dbSnap = dbSnap,
                                isCharging = isCharging,
                                climateMode = ClimateSizeMode.COMPACT,
                                compact = true,
                                narrow = true,
                                isSmallestSlot = "b_bot_left" == smallestSlotId,
                                zenMode = zenMode,
                                zenTimeoutSec = zenTimeoutSec,
                                preferChargeCard = preferChargeCard,
                                onSetPreferCharge = { preferChargeCard = it },
                                onPickStation = { stationPickerOpen = true },
                                modifier = Modifier.weight(0.28f).fillMaxHeight(),
                            )
                            ModularSlotHost(
                                slotId = "b_bot_center",
                                modules = layoutConfig.modulesFor("b_bot_center"),
                                state = state,
                                reals = reals,
                                dbSnap = dbSnap,
                                isCharging = isCharging,
                                climateMode = ClimateSizeMode.COMPACT,
                                compact = true,
                                narrow = false,
                                isSmallestSlot = "b_bot_center" == smallestSlotId,
                                zenMode = zenMode,
                                zenTimeoutSec = zenTimeoutSec,
                                preferChargeCard = preferChargeCard,
                                onSetPreferCharge = { preferChargeCard = it },
                                onPickStation = { stationPickerOpen = true },
                                modifier = Modifier.weight(0.425f).fillMaxHeight(),
                            )
                            ModularSlotHost(
                                slotId = "b_bot_right",
                                modules = layoutConfig.modulesFor("b_bot_right"),
                                state = state,
                                reals = reals,
                                dbSnap = dbSnap,
                                isCharging = isCharging,
                                climateMode = ClimateSizeMode.COMPACT,
                                compact = true,
                                narrow = true,
                                isSmallestSlot = "b_bot_right" == smallestSlotId,
                                zenMode = zenMode,
                                zenTimeoutSec = zenTimeoutSec,
                                preferChargeCard = preferChargeCard,
                                onSetPreferCharge = { preferChargeCard = it },
                                onPickStation = { stationPickerOpen = true },
                                modifier = Modifier.weight(0.295f).fillMaxHeight(),
                            )
                        }
                    }
                }
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    if (!layoutConfig.anchorsOnBottom) {
                        heroRow(Modifier.fillMaxWidth().weight(0.475f))
                        modularRow(Modifier.fillMaxWidth().weight(0.525f))
                    } else {
                        modularRow(Modifier.fillMaxWidth().weight(0.525f))
                        heroRow(Modifier.fillMaxWidth().weight(0.475f))
                    }
                }
            }
        }

        if (settingsOpen && !layoutEditorOpen) {
            DashSettingsDialog(
                state = state,
                model = model,
                color = color,
                layoutConfig = layoutConfig,
                zenMode = zenMode,
                zenTimeoutSec = zenTimeoutSec,
                onOpenLayoutEditor = {
                    settingsOpen = false
                    layoutEditorOpen = true
                },
                onDismiss = { settingsOpen = false },
            )
        }

        val activeCharge = dbSnap.activeCharge
        if (stationPickerOpen && activeCharge != null) {
            StationPicker(
                state = state,
                title = "Eletroposto da recarga",
                sub = "O valor em R$ sobe em tempo real conforme a tarifa escolhida.",
                current = activeCharge.stationId,
                onPick = { state.db.chooseChargeStation(activeCharge.id, it) },
                onDone = { stationPickerOpen = false },
                newFor = activeCharge.id,
                closeLabel = "Fechar",
                onTrip = { tripPriceOpen = true },
                tripPrice = activeCharge.tripPrice,
            )
        }
        if (tripPriceOpen && activeCharge != null) {
            TripPricePicker(state, activeCharge.id) { tripPriceOpen = false }
        }

        if (screenOff) {
            Box(
                Modifier.fillMaxSize().background(Color.Black).clickable { DashSystemController.wakeScreen() },
                contentAlignment = Alignment.Center,
            ) {
                Txt("Toque na tela para acordar", 14.sp, color = Color(0x33FFFFFF))
            }
        }
    }
}

private fun buildDashDbSnapshot(state: AppState, socPct: Float?): DashDbSnapshot {
    val db = state.db
    val activeTrip = db.activeTrip()
    val allTrips = db.trips(limit = 12)
    val lastTrip = allTrips.firstOrNull()
    val activeCharge = db.activeCharge()
    val stations = db.stations()
    val defPrice = db.defaultPrice
    val basePrice = db.baseKwhPrice()
    val cpk = db.costPerKm(currentSocPct = socPct)
    val slicesSnap = ChargeSlices.compute(db, socPct)

    val fmtTrip = SimpleDateFormat("dd/MM HH:mm", I18n.locale())
    val recentTrips = allTrips.filter { !it.active && it.km >= 0.3f }.take(3).map { t ->
        val cons100 = t.cons ?: if (t.km > 0.2f && t.kwh > 0.01f) t.kwh / t.km * 100f else null
        val whKm = cons100?.times(10f)
        val cost = t.kwh.toDouble() * basePrice
        val regTxt = if (t.regenKwh > 0.05f) "Regen +${n1(t.regenKwh / 0.135f)} km · " else ""
        DashTripRow(
            title = "${n1(t.km)} km · ${fmtTrip.format(Date(t.startMs))}",
            subtitle = "${regTxt}${n1(t.kwh)} kWh · ${brl(cost)}",
            consLabel = cons100?.let { "${n1(it)} kWh/100" } ?: "--",
            whLabel = whKm?.let { "${n0(it)} Wh/km" } ?: "Trecho curto",
        )
    }

    val charges = db.charges()
    val fmtChg = SimpleDateFormat("dd/MM", I18n.locale())
    val monthAgo = System.currentTimeMillis() - 30L * 86_400_000L
    val monthCharges = charges.filter { it.startMs >= monthAgo }
    val monthChargeKwh = monthCharges.sumOf { it.kwh }
    val monthChargeCost = monthCharges.sumOf { db.costOf(it, stations, defPrice) }
    val recentCharges = charges.take(3).map { c ->
        val stName = stations.firstOrNull { it.id == c.stationId }?.name
            ?: if (c.tripPrice != null) "Viagem" else "Sem posto"
        val cost = db.costOf(c, stations, defPrice)
        DashChargeRow(
            id = c.id,
            type = c.type,
            title = "$stName · ${fmtChg.format(Date(c.startMs))}",
            subtitle = "${n0(c.soc0)}% → ${n0(c.soc1)}% · +${n1(c.kwh)} kWh",
            costLabel = brl(cost),
        )
    }

    val activeStation = activeCharge?.stationId?.let { id -> stations.firstOrNull { it.id == id } }
    val activeChargeSamples = activeCharge?.let { db.samples(it.id) }.orEmpty()
    val activeChargeUnitPrice = activeCharge?.tripPrice ?: activeStation?.price ?: defPrice
    val activeChargeFee = if (activeCharge?.tripPrice == null) activeStation?.fee ?: 0.0 else 0.0
    val activeChargeStationName = when {
        activeCharge?.tripPrice != null -> "Viagem (${money(activeCharge.tripPrice)}/kWh)"
        activeStation != null -> activeStation.name
        else -> "Tarifa ${money(defPrice)}/kWh"
    }

    // Calendário pré-agrupado por dia em background!
    val calNow = Calendar.getInstance()
    val year = calNow.get(Calendar.YEAR)
    val month = calNow.get(Calendar.MONTH)
    val todayDay = calNow.get(Calendar.DAY_OF_MONTH)
    val calStart = Calendar.getInstance().apply {
        set(year, month, 1, 0, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val monthStartMs = calStart.timeInMillis
    val daysInMonth = calStart.getActualMaximum(Calendar.DAY_OF_MONTH)
    val firstDow = calStart.get(Calendar.DAY_OF_WEEK) - 1
    val monthName = SimpleDateFormat("MMM yyyy", I18n.locale())
        .format(Date(monthStartMs))
        .replaceFirstChar { it.uppercase() }

    val tmpCal = Calendar.getInstance()
    val kmByDay = HashMap<Int, Double>()
    db.trips(sinceMs = monthStartMs).forEach { t ->
        tmpCal.timeInMillis = t.startMs
        val d = tmpCal.get(Calendar.DAY_OF_MONTH)
        kmByDay[d] = (kmByDay[d] ?: 0.0) + t.km.toDouble()
    }
    val kwhByDay = HashMap<Int, Double>()
    db.charges(sinceMs = monthStartMs).forEach { c ->
        tmpCal.timeInMillis = c.startMs
        val d = tmpCal.get(Calendar.DAY_OF_MONTH)
        kwhByDay[d] = (kwhByDay[d] ?: 0.0) + c.kwh
    }

    return DashDbSnapshot(
        loaded = true,
        activeTrip = activeTrip,
        lastTrip = lastTrip,
        activeCharge = activeCharge,
        activeChargeSamples = activeChargeSamples,
        activeChargeStationName = activeChargeStationName,
        activeChargeUnitPrice = activeChargeUnitPrice,
        activeChargeFee = activeChargeFee,
        slicesSnap = slicesSnap,
        basePrice = basePrice,
        costPerKm = cpk,
        recentTrips = recentTrips,
        monthChargeKwh = monthChargeKwh,
        monthChargeCost = monthChargeCost,
        recentCharges = recentCharges,
        cal = DashCalendarSnap(
            todayDay = todayDay,
            daysInMonth = daysInMonth,
            firstDow = firstDow,
            monthName = monthName,
            kmByDay = kmByDay,
            kwhByDay = kwhByDay,
        ),
    )
}

// ============================================================================
// LAYOUTS COM CARPLAY / ANDROID AUTO EMBUTIDO (D / E / F · PROPORÇÃO 15:7)
// ============================================================================

@Composable
private fun DashCarPlayRoot(
    layoutConfig: DashLayoutConfig,
    state: AppState,
    reals: DashReals,
    dbSnap: DashDbSnapshot,
    model: String,
    color: String,
    isCharging: Boolean,
    zenMode: Boolean,
    zenTimeoutSec: Int,
    parkSummaryEnabled: Boolean,
    onToggleZen: () -> Unit,
    onOpenSettings: () -> Unit,
    preferChargeCard: Boolean,
    onSetPreferCharge: (Boolean) -> Unit,
    onPickStation: () -> Unit,
) {
    val layoutMode = layoutConfig.skeleton.code
    val weather by WeatherLocationManager.weather.collectAsState()
    val weatherLine = remember(weather.tempC, weather.cityArea) {
        val t = weather.tempC?.let { "${it}°" } ?: "--°"
        "$t · ${weather.cityArea}"
    }
    val battVal = dbSnap.slicesSnap?.totalValueBrl

    // Mantém a MESMA instância do TextureView / Surface viva ao alternar D ↔ E ↔ F (zero tela preta, zero popup tela cheia!)
    val projectionSlot = remember {
        androidx.compose.runtime.movableContentOf<Modifier, Boolean, Int, Triple<String, Double?, Double?>> { mod, zen, timeout, meta ->
            EmbeddedProjectionCard(
                zenMode = zen,
                zenTimeoutSec = timeout,
                weatherSummary = meta.first,
                batteryValueBrl = meta.second,
                costPerKm = meta.third,
                modifier = mod,
            )
        }
    }
    val projMeta = remember(weatherLine, battVal, dbSnap.costPerKm) {
        Triple(weatherLine, battVal, dbSnap.costPerKm)
    }

    val heroRight = layoutConfig.heroOnRight
    val ancBottom = layoutConfig.anchorsOnBottom

    when (layoutMode) {
        "E" -> {
            // Opção E: Hero 35.2% + CarPlay 15:7 exato 64.8% (66.8%) + 3 Slots Modulares (33.2%) — inversível em Lados e Topo/Base!
            val anchorRow: @Composable (Modifier) -> Unit = { rowMod ->
                Row(rowMod, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val heroBox: @Composable () -> Unit = {
                        VerticalVehicleHeroCard(
                            variant = VerticalHeroVariant.TOP,
                            state = state,
                            reals = reals,
                            dbSnap = dbSnap,
                            model = model,
                            color = color,
                            zenMode = zenMode,
                            zenTimeoutSec = zenTimeoutSec,
                            parkSummaryEnabled = parkSummaryEnabled,
                            onToggleZen = onToggleZen,
                            onOpenSettings = onOpenSettings,
                            modifier = Modifier.weight(0.352f).fillMaxHeight(),
                        )
                    }
                    val cpBox: @Composable () -> Unit = {
                        projectionSlot(
                            Modifier.weight(0.648f).fillMaxHeight(),
                            zenMode,
                            zenTimeoutSec,
                            projMeta,
                        )
                    }
                    if (!heroRight) {
                        heroBox(); cpBox()
                    } else {
                        cpBox(); heroBox()
                    }
                }
            }
            val cardsRow: @Composable (Modifier) -> Unit = { rowMod ->
                Row(rowMod, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val s1: @Composable () -> Unit = {
                        ModularSlotHost(
                            slotId = "e_bot_1",
                            modules = layoutConfig.modulesFor("e_bot_1"),
                            state = state,
                            reals = reals,
                            dbSnap = dbSnap,
                            isCharging = isCharging,
                            climateMode = ClimateSizeMode.SLIM,
                            compact = true,
                            narrow = false,
                            isSmallestSlot = false,
                            zenMode = zenMode,
                            zenTimeoutSec = zenTimeoutSec,
                            preferChargeCard = preferChargeCard,
                            onSetPreferCharge = onSetPreferCharge,
                            onPickStation = onPickStation,
                            modifier = Modifier.weight(0.352f).fillMaxHeight(),
                        )
                    }
                    val s2: @Composable () -> Unit = {
                        ModularSlotHost(
                            slotId = "e_bot_2",
                            modules = layoutConfig.modulesFor("e_bot_2"),
                            state = state,
                            reals = reals,
                            dbSnap = dbSnap,
                            isCharging = isCharging,
                            climateMode = ClimateSizeMode.SLIM,
                            compact = true,
                            narrow = false,
                            isSmallestSlot = false,
                            zenMode = zenMode,
                            zenTimeoutSec = zenTimeoutSec,
                            preferChargeCard = preferChargeCard,
                            onSetPreferCharge = onSetPreferCharge,
                            onPickStation = onPickStation,
                            modifier = Modifier.weight(0.398f).fillMaxHeight(),
                        )
                    }
                    val s3: @Composable () -> Unit = {
                        ModularSlotHost(
                            slotId = "e_bot_3",
                            modules = layoutConfig.modulesFor("e_bot_3"),
                            state = state,
                            reals = reals,
                            dbSnap = dbSnap,
                            isCharging = isCharging,
                            climateMode = ClimateSizeMode.SLIM,
                            compact = true,
                            narrow = true,
                            isSmallestSlot = true,
                            zenMode = zenMode,
                            zenTimeoutSec = zenTimeoutSec,
                            preferChargeCard = preferChargeCard,
                            onSetPreferCharge = onSetPreferCharge,
                            onPickStation = onPickStation,
                            modifier = Modifier.weight(0.250f).fillMaxHeight(),
                        )
                    }
                    if (!heroRight) {
                        s1(); s2(); s3()
                    } else {
                        s2(); s3(); s1()
                    }
                }
            }
            Column(
                Modifier.fillMaxSize().padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!ancBottom) {
                    anchorRow(Modifier.fillMaxWidth().weight(0.668f))
                    cardsRow(Modifier.fillMaxWidth().weight(0.332f))
                } else {
                    cardsRow(Modifier.fillMaxWidth().weight(0.332f))
                    anchorRow(Modifier.fillMaxWidth().weight(0.668f))
                }
            }
        }

        "F" -> {
            // Opção F: Sidebar Vertical Enxuta (27.8%) + CarPlay Máximo 15:7 exato (72.2% × 74.4%) + 2 Slots Modulares (25.6%)
            val heroCol: @Composable (Modifier) -> Unit = { m ->
                VerticalVehicleHeroCard(
                    variant = VerticalHeroVariant.SLIM,
                    state = state,
                    reals = reals,
                    dbSnap = dbSnap,
                    model = model,
                    color = color,
                    zenMode = zenMode,
                    zenTimeoutSec = zenTimeoutSec,
                    parkSummaryEnabled = parkSummaryEnabled,
                    onToggleZen = onToggleZen,
                    onOpenSettings = onOpenSettings,
                    modifier = m,
                )
            }
            val cpCol: @Composable (Modifier) -> Unit = { m ->
                Column(
                    m,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val cardsStrip: @Composable (Modifier) -> Unit = { sm ->
                        Row(
                            sm,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ModularSlotHost(
                                slotId = "f_bot_left",
                                modules = layoutConfig.modulesFor("f_bot_left"),
                                state = state,
                                reals = reals,
                                dbSnap = dbSnap,
                                isCharging = isCharging,
                                climateMode = ClimateSizeMode.BAR,
                                compact = true,
                                narrow = false,
                                isSmallestSlot = false,
                                zenMode = zenMode,
                                zenTimeoutSec = zenTimeoutSec,
                                preferChargeCard = preferChargeCard,
                                onSetPreferCharge = onSetPreferCharge,
                                onPickStation = onPickStation,
                                modifier = Modifier.weight(0.615f).fillMaxHeight(),
                            )
                            ModularSlotHost(
                                slotId = "f_bot_right",
                                modules = layoutConfig.modulesFor("f_bot_right"),
                                state = state,
                                reals = reals,
                                dbSnap = dbSnap,
                                isCharging = isCharging,
                                climateMode = ClimateSizeMode.BAR,
                                compact = true,
                                narrow = true,
                                isSmallestSlot = true,
                                zenMode = zenMode,
                                zenTimeoutSec = zenTimeoutSec,
                                preferChargeCard = preferChargeCard,
                                onSetPreferCharge = onSetPreferCharge,
                                onPickStation = onPickStation,
                                modifier = Modifier.weight(0.385f).fillMaxHeight(),
                            )
                        }
                    }
                    if (!ancBottom) {
                        projectionSlot(Modifier.fillMaxWidth().weight(0.744f), zenMode, zenTimeoutSec, projMeta)
                        cardsStrip(Modifier.fillMaxWidth().weight(0.256f))
                    } else {
                        cardsStrip(Modifier.fillMaxWidth().weight(0.256f))
                        projectionSlot(Modifier.fillMaxWidth().weight(0.744f), zenMode, zenTimeoutSec, projMeta)
                    }
                }
            }
            Row(
                Modifier.fillMaxSize().padding(11.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!heroRight) {
                    heroCol(Modifier.weight(0.278f).fillMaxHeight())
                    cpCol(Modifier.weight(0.722f).fillMaxHeight())
                } else {
                    cpCol(Modifier.weight(0.722f).fillMaxHeight())
                    heroCol(Modifier.weight(0.278f).fillMaxHeight())
                }
            }
        }

        else -> {
            // Opção D: Cockpit Integrado (Coluna Vertical 33.4% + CarPlay 15:7 exato 66.6% × 68.7% + 2 Slots Modulares 31.3%)
            val heroCol: @Composable (Modifier) -> Unit = { m ->
                VerticalVehicleHeroCard(
                    variant = VerticalHeroVariant.FULL,
                    state = state,
                    reals = reals,
                    dbSnap = dbSnap,
                    model = model,
                    color = color,
                    zenMode = zenMode,
                    zenTimeoutSec = zenTimeoutSec,
                    parkSummaryEnabled = parkSummaryEnabled,
                    onToggleZen = onToggleZen,
                    onOpenSettings = onOpenSettings,
                    modifier = m,
                )
            }
            val cpCol: @Composable (Modifier) -> Unit = { m ->
                Column(
                    m,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val cardsStrip: @Composable (Modifier) -> Unit = { sm ->
                        Row(
                            sm,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ModularSlotHost(
                                slotId = "d_bot_left",
                                modules = layoutConfig.modulesFor("d_bot_left"),
                                state = state,
                                reals = reals,
                                dbSnap = dbSnap,
                                isCharging = isCharging,
                                climateMode = ClimateSizeMode.SLIM,
                                compact = true,
                                narrow = false,
                                isSmallestSlot = false,
                                zenMode = zenMode,
                                zenTimeoutSec = zenTimeoutSec,
                                preferChargeCard = preferChargeCard,
                                onSetPreferCharge = onSetPreferCharge,
                                onPickStation = onPickStation,
                                modifier = Modifier.weight(0.610f).fillMaxHeight(),
                            )
                            ModularSlotHost(
                                slotId = "d_bot_right",
                                modules = layoutConfig.modulesFor("d_bot_right"),
                                state = state,
                                reals = reals,
                                dbSnap = dbSnap,
                                isCharging = isCharging,
                                climateMode = ClimateSizeMode.SLIM,
                                compact = true,
                                narrow = true,
                                isSmallestSlot = true,
                                zenMode = zenMode,
                                zenTimeoutSec = zenTimeoutSec,
                                preferChargeCard = preferChargeCard,
                                onSetPreferCharge = onSetPreferCharge,
                                onPickStation = onPickStation,
                                modifier = Modifier.weight(0.390f).fillMaxHeight(),
                            )
                        }
                    }
                    if (!ancBottom) {
                        projectionSlot(Modifier.fillMaxWidth().weight(0.687f), zenMode, zenTimeoutSec, projMeta)
                        cardsStrip(Modifier.fillMaxWidth().weight(0.313f))
                    } else {
                        cardsStrip(Modifier.fillMaxWidth().weight(0.313f))
                        projectionSlot(Modifier.fillMaxWidth().weight(0.687f), zenMode, zenTimeoutSec, projMeta)
                    }
                }
            }
            Row(
                Modifier.fillMaxSize().padding(11.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!heroRight) {
                    heroCol(Modifier.weight(0.334f).fillMaxHeight())
                    cpCol(Modifier.weight(0.666f).fillMaxHeight())
                } else {
                    cpCol(Modifier.weight(0.666f).fillMaxHeight())
                    heroCol(Modifier.weight(0.334f).fillMaxHeight())
                }
            }
        }
    }
}

/**
 * Renderizador modular universal de qualquer espaço (slot) do Dash.
 * - Se o usuário colocou 1 módulo: renderiza direto sem pager (máxima performance e visual limpo).
 * - Se o usuário empilhou 2+ módulos: cria automaticamente um SwipePagerCard fluido a 60 FPS!
 */
/**
 * Métricas reais do espaço (em dp) medidas via BoxWithConstraints:
 * permite que cada módulo modular se reorganize automaticamente conforme
 * a largura e altura reais do slot escolhido pelo usuário — zero texto cortado!
 */
private fun moduleDeepLinkView(m: DashModuleId): View? = when (m) {
    DashModuleId.ENERGY_FLOW -> View.EnergyMon
    DashModuleId.TRIP_COMPUTER -> View.LiveTrip
    DashModuleId.SLICES -> View.ChargeV
    DashModuleId.CONSUMPTION, DashModuleId.FUEL_SAVINGS -> View.Trips
    DashModuleId.CHARGES -> View.History
    DashModuleId.CALENDAR -> View.Cal
    DashModuleId.CAN_I_REACH -> View.CanIReach
    DashModuleId.REVISIONS -> View.Revisions
    else -> null
}

@Composable
private fun ModularSlotHost(
    slotId: String,
    modules: List<DashModuleId>,
    state: AppState,
    reals: DashReals,
    dbSnap: DashDbSnapshot,
    isCharging: Boolean,
    climateMode: ClimateSizeMode,
    compact: Boolean,
    narrow: Boolean,
    isSmallestSlot: Boolean = false,
    zenMode: Boolean,
    zenTimeoutSec: Int,
    preferChargeCard: Boolean,
    onSetPreferCharge: (Boolean) -> Unit,
    onPickStation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Automação: Contador parado inteligente assume temporariamente o menor card!
    if (isSmallestSlot) {
        val stopUi by SmartStopTimerState.ui.collectAsState()
        if (stopUi.overlayVisible) {
            SmartStopOverlayCard(
                stopState = stopUi,
                onDismiss = { SmartStopTimerState.dismissOverlay() },
                modifier = modifier,
            )
            return
        }
    }

    val safeModules = if (modules.isNotEmpty()) modules else listOf(DashModuleId.WEATHER)
    if (safeModules.size == 1) {
        val only = safeModules[0]
        if (only == DashModuleId.CLIMATE) {
            BoxWithConstraints(modifier) {
                val autoClimate = when {
                    maxHeight < 165.dp && maxWidth >= 420.dp -> ClimateSizeMode.BAR
                    maxHeight < 210.dp -> ClimateSizeMode.SLIM
                    maxWidth < 400.dp -> ClimateSizeMode.COMPACT
                    else -> climateMode
                }
                ClimateOrChargeZenCard(
                    dbSnap = dbSnap,
                    preferChargeCard = preferChargeCard,
                    onSetPreferCharge = onSetPreferCharge,
                    onPickStation = onPickStation,
                    mode = autoClimate,
                    zenMode = zenMode,
                    zenTimeoutSec = zenTimeoutSec,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            val deepLink = moduleDeepLinkView(only)
            ZenRevealCard(
                zenMode = zenMode,
                timeoutSec = zenTimeoutSec,
                modifier = modifier,
                collapsedContent = { onReveal -> ModularModuleZenGlance(only, dbSnap, onReveal) },
                expandedContent = {
                    BoxWithConstraints(dashSurface(radius = 18.dp).fillMaxSize()) {
                        val compactChrome = maxHeight < 185.dp
                        Column(
                            Modifier
                                .fillMaxSize()
                                .padding(
                                    horizontal = if (compactChrome) 10.dp else 13.dp,
                                    vertical = if (compactChrome) 7.dp else 11.dp,
                                ),
                            verticalArrangement = Arrangement.spacedBy(if (compactChrome) 5.dp else 8.dp),
                        ) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .height(if (compactChrome) 18.dp else 22.dp)
                                    .then(if (deepLink != null) Modifier.clickable { state.go(deepLink) } else Modifier),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Txt(
                                    only.title,
                                    if (compactChrome) 12.5.sp else 14.sp,
                                    FontWeight.Bold,
                                    T.c.ink,
                                    family = GeelyFont,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f),
                                )
                                if (deepLink != null) {
                                    Txt("↗", if (compactChrome) 11.5.sp else 13.sp, FontWeight.Bold, T.c.blue)
                                }
                            }
                            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                                val metrics = SlotMetrics(maxWidth, maxHeight)
                                ModularModuleContent(
                                    module = only,
                                    state = state,
                                    reals = reals,
                                    dbSnap = dbSnap,
                                    climateMode = climateMode,
                                    metrics = metrics,
                                    preferChargeCard = preferChargeCard,
                                    onSetPreferCharge = onSetPreferCharge,
                                    onPickStation = onPickStation,
                                )
                            }
                        }
                    }
                },
            )
        }
        return
    }

    val battCol = T.c.batt
    val pages = remember(safeModules, isCharging, preferChargeCard, battCol) {
        val showingCharge = isCharging && preferChargeCard
        PagerPages(
            safeModules.map { m ->
                val dl = moduleDeepLinkView(m)
                val tapAction: (() -> Unit)? = dl?.let { target -> { state.go(target) } }
                if (m == DashModuleId.CLIMATE) {
                    if (showingCharge) PagerPageMeta("⚡ Carga ao vivo", titleColor = battCol, accentDot = battCol)
                    else PagerPageMeta("Climatização", accentDot = if (isCharging) battCol else null)
                } else {
                    PagerPageMeta(m.title, onHeaderTap = tapAction)
                }
            }
        )
    }

    key(slotId, safeModules) {
        val pagerState = rememberPagerState(initialPage = 0, pageCount = { safeModules.size })
        val scope = rememberCoroutineScope()
        val climateIdx = remember(safeModules) { safeModules.indexOf(DashModuleId.CLIMATE) }
        LaunchedEffect(isCharging, climateIdx) {
            if (isCharging && preferChargeCard && climateIdx >= 0 && pagerState.currentPage != climateIdx) {
                scope.launch { pagerState.animateScrollToPage(climateIdx) }
            }
        }
        SwipePagerCard(
            pages = pages,
            pagerState = pagerState,
            zenMode = zenMode,
            zenTimeoutSec = zenTimeoutSec,
            zenGlance = { onReveal ->
                val cur = safeModules.getOrElse(pagerState.currentPage) { safeModules[0] }
                ModularModuleZenGlance(cur, dbSnap, onReveal)
            },
            modifier = modifier,
        ) { page ->
            val mod = safeModules.getOrElse(page) { safeModules[0] }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val metrics = SlotMetrics(maxWidth, maxHeight)
                ModularModuleContent(
                    module = mod,
                    state = state,
                    reals = reals,
                    dbSnap = dbSnap,
                    climateMode = climateMode,
                    metrics = metrics,
                    preferChargeCard = preferChargeCard,
                    onSetPreferCharge = onSetPreferCharge,
                    onPickStation = onPickStation,
                )
            }
        }
    }
}

@Composable
private fun ModularModuleContent(
    module: DashModuleId,
    state: AppState,
    reals: DashReals,
    dbSnap: DashDbSnapshot,
    climateMode: ClimateSizeMode,
    metrics: SlotMetrics,
    preferChargeCard: Boolean,
    onSetPreferCharge: (Boolean) -> Unit,
    onPickStation: () -> Unit,
) {
    val autoClimate = when {
        metrics.h < 140.dp && metrics.w >= 400.dp -> ClimateSizeMode.BAR
        metrics.h < 185.dp -> ClimateSizeMode.SLIM
        metrics.w < 380.dp -> ClimateSizeMode.COMPACT
        else -> climateMode
    }
    val activePrice = dbSnap.slicesSnap?.activePricePerKwh ?: dbSnap.basePrice
    when (module) {
        DashModuleId.CLIMATE -> ClimateOrChargeSlot(
            dbSnap = dbSnap,
            preferChargeCard = preferChargeCard,
            onSetPreferCharge = onSetPreferCharge,
            onPickStation = onPickStation,
            mode = autoClimate,
        )
        DashModuleId.MEDIA -> MediaAppsContent(compact = metrics.isCompact)
        DashModuleId.APPS -> DashAppsModuleCard(state = state, metrics = metrics)
        DashModuleId.DRIVE_VOL -> DriveAndVolumeComboContentSlim(showPrevNext = !metrics.isNarrow)
        DashModuleId.SHORTCUTS -> ShortcutsGridContent(cols = 4, compact = metrics.isCompact, modifier = Modifier.fillMaxSize())
        DashModuleId.POWER_PEDAL -> DashPowerPedalModuleCard(metrics = metrics)
        DashModuleId.ENERGY_FLOW -> DashEnergyFlowModuleCard(state = state, metrics = metrics)
        DashModuleId.TRIP_COMPUTER -> DashTripComputerModuleCard(
            state = state,
            activeTrip = dbSnap.activeTrip,
            lastTrip = dbSnap.lastTrip,
            activePricePerKwh = activePrice,
            metrics = metrics,
        )
        DashModuleId.DOORS_WINDOWS -> DashDoorsWindowsModuleCard(metrics = metrics)
        DashModuleId.CLOCK_STOP -> DashClockStopModuleCard(metrics = metrics)
        DashModuleId.WEATHER -> UpperRightWeatherPage(compact = metrics.isCompact, ultraShort = metrics.isUltraShort)
        DashModuleId.INCLINE_COMPASS -> DashInclineCompassPage(compact = metrics.isShort)
        DashModuleId.SLICES -> DashSlicesPage(state, dbSnap, metrics)
        DashModuleId.CONSUMPTION -> DashConsumptionPage(state, dbSnap, metrics)
        DashModuleId.CHARGES -> DashChargesPage(state, dbSnap, metrics)
        DashModuleId.CALENDAR -> DashCalendarPage(state, dbSnap.cal, metrics)
        DashModuleId.FUEL_SAVINGS -> DashFuelSavingsModuleCard(state = state, metrics = metrics)
        DashModuleId.CAN_I_REACH -> DashCanIReachModuleCard(state = state, reals = reals, metrics = metrics)
        DashModuleId.REVISIONS -> DashRevisionsModuleCard(state = state, metrics = metrics)
        DashModuleId.PERF_TIMER -> DashPerfTimerModuleCard(state = state, metrics = metrics)
    }
}

@Composable
private fun ModularModuleZenGlance(
    module: DashModuleId,
    dbSnap: DashDbSnapshot,
    onReveal: () -> Unit,
) {
    when (module) {
        DashModuleId.CLIMATE -> ClimateZenGlance(dbSnap = dbSnap, onReveal = onReveal)
        DashModuleId.MEDIA -> MediaZenGlance(onReveal = onReveal)
        DashModuleId.APPS -> ZenGlanceTile(R.drawable.ic_geely_apps, "Apps", "Favoritos & Recentes", onReveal)
        DashModuleId.DRIVE_VOL -> DriveVolZenGlance(onReveal = onReveal)
        DashModuleId.SHORTCUTS -> MultiToolsZenGlance(page = 0, dbSnap = dbSnap, onReveal = onReveal)
        DashModuleId.POWER_PEDAL -> ZenGlanceTile(R.drawable.ic_geely_speed, "Potência & Pedal", "Tração · Regen kW", onReveal)
        DashModuleId.ENERGY_FLOW -> ZenGlanceTile(R.drawable.ic_geely_energia, "Fluxo de Energia", "Tração · Clima · 12V", onReveal, accent = T.c.batt)
        DashModuleId.TRIP_COMPUTER -> ZenGlanceTile(R.drawable.ic_geely_incline, "Computador de Bordo", "Viagem ao vivo", onReveal)
        DashModuleId.DOORS_WINDOWS -> ZenGlanceTile(R.drawable.ic_geely_windows, "Portas & Vidros", "Raio-X do EX2", onReveal)
        DashModuleId.CLOCK_STOP -> ZenGlanceTile(R.drawable.ic_geely_clock, "Relógio & Parada", "Hora & Cronômetro", onReveal)
        DashModuleId.WEATHER -> WeatherEnergyZenGlance(page = 0, dbSnap = dbSnap, onReveal = onReveal)
        DashModuleId.INCLINE_COMPASS -> ZenGlanceTile(
            iconRes = R.drawable.ic_geely_compass,
            title = "Inclinação & Bússola",
            summary = inclineCompassSummary(),
            onReveal = onReveal,
        )
        DashModuleId.SLICES, DashModuleId.CONSUMPTION, DashModuleId.CHARGES, DashModuleId.CALENDAR ->
            EnergyZenGlance(dbSnap = dbSnap, onReveal = onReveal)
        DashModuleId.FUEL_SAVINGS -> ZenGlanceTile(R.drawable.ic_geely_energia, "Economia vs Gasolina", "Toque para ver R$", onReveal, accent = T.c.batt)
        DashModuleId.CAN_I_REACH -> ZenGlanceTile(R.drawable.ic_geely_route, "Chego lá?", "Destinos salvos", onReveal, accent = T.c.blue)
        DashModuleId.REVISIONS -> ZenGlanceTile(R.drawable.ic_geely_wrench, "Revisões (BR)", "Tabela Geely Brasil", onReveal)
        DashModuleId.PERF_TIMER -> ZenGlanceTile(R.drawable.ic_geely_speed, "Cronômetro 0–100", "Toque para medir", onReveal, accent = T.c.test)
    }
}

// ============================================================================
// LAYOUTS INFERIORES CONFIGURÁVEIS (A = 4 Blocos · B = 3 Colunas · C = Palco Amplo)
// ============================================================================

@Composable
private fun DashBottomLayoutA(
    state: AppState,
    dbSnap: DashDbSnapshot,
    isCharging: Boolean,
    zenMode: Boolean,
    zenTimeoutSec: Int,
    preferChargeCard: Boolean,
    onSetPreferCharge: (Boolean) -> Unit,
    onPickStation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val leftPager = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val rightPager = rememberPagerState(initialPage = 0, pageCount = { 6 })
    val scope = rememberCoroutineScope()

    LaunchedEffect(isCharging) {
        if (isCharging && preferChargeCard && rightPager.currentPage != 0) {
            scope.launch { rightPager.animateScrollToPage(0) }
        }
    }

    val battCol = T.c.batt
    val leftPages = remember {
        PagerPages(listOf(PagerPageMeta("Mídia & Apps"), PagerPageMeta("Condução & Atalhos")))
    }
    val rightPages = remember(isCharging, preferChargeCard, battCol) {
        val showingCharge = isCharging && preferChargeCard
        val climateMeta = if (showingCharge) {
            PagerPageMeta("⚡ Carga ao vivo", titleColor = battCol, accentDot = battCol)
        } else {
            PagerPageMeta("Climatização", accentDot = if (isCharging) battCol else null)
        }
        PagerPages(
            listOf(
                climateMeta,
                PagerPageMeta("Fatia na bateria"),
                PagerPageMeta("Inclinação & Bússola"),
                PagerPageMeta("Últimos consumos"),
                PagerPageMeta("Histórico de recargas"),
                PagerPageMeta("Calendário de uso"),
            )
        )
    }

    Row(modifier, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        SwipePagerCard(
            pages = leftPages,
            pagerState = leftPager,
            zenMode = zenMode,
            zenTimeoutSec = zenTimeoutSec,
            zenGlance = { onReveal ->
                if (leftPager.currentPage == 0) MediaZenGlance(onReveal) else DriveVolZenGlance(onReveal)
            },
            modifier = Modifier.weight(0.47f).fillMaxHeight(),
        ) { page ->
            if (page == 0) {
                MediaAppsContent(compact = false)
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DriveRegen12vRow(stacked = false)
                    ShortcutsGridContent(cols = 4, modifier = Modifier.fillMaxWidth().weight(1f))
                }
            }
        }

        SwipePagerCard(
            pages = rightPages,
            pagerState = rightPager,
            zenMode = zenMode,
            zenTimeoutSec = zenTimeoutSec,
            zenGlance = { onReveal ->
                when (rightPager.currentPage) {
                    0 -> ClimateZenGlance(dbSnap = dbSnap, onReveal = onReveal)
                    2 -> ZenGlanceTile(R.drawable.ic_geely_compass, "Inclinação & Bússola", inclineCompassSummary(), onReveal)
                    else -> EnergyZenGlance(dbSnap = dbSnap, onReveal = onReveal)
                }
            },
            modifier = Modifier.weight(0.53f).fillMaxHeight(),
        ) { page ->
            when (page) {
                0 -> ClimateOrChargeSlot(
                    dbSnap = dbSnap,
                    preferChargeCard = preferChargeCard,
                    onSetPreferCharge = onSetPreferCharge,
                    onPickStation = onPickStation,
                    mode = ClimateSizeMode.NORMAL,
                )
                1 -> DashSlicesPage(state, dbSnap)
                2 -> DashInclineCompassPage()
                3 -> DashConsumptionPage(state, dbSnap)
                4 -> DashChargesPage(state, dbSnap)
                else -> DashCalendarPage(state, dbSnap.cal)
            }
        }
    }
}

@Composable
private fun DashBottomLayoutB(
    state: AppState,
    dbSnap: DashDbSnapshot,
    isCharging: Boolean,
    zenMode: Boolean,
    zenTimeoutSec: Int,
    preferChargeCard: Boolean,
    onSetPreferCharge: (Boolean) -> Unit,
    onPickStation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val centerPager = rememberPagerState(initialPage = 0, pageCount = { 3 })
    val rightPager = rememberPagerState(initialPage = 0, pageCount = { 5 })
    val scope = rememberCoroutineScope()

    LaunchedEffect(isCharging) {
        if (isCharging && preferChargeCard && centerPager.currentPage != 0) {
            scope.launch { centerPager.animateScrollToPage(0) }
        }
    }

    val battCol = T.c.batt
    val centerPages = remember(isCharging, preferChargeCard, battCol) {
        val showingCharge = isCharging && preferChargeCard
        val climateMeta = if (showingCharge) {
            PagerPageMeta("⚡ Carga ao vivo", titleColor = battCol, accentDot = battCol)
        } else {
            PagerPageMeta("Climatização", accentDot = if (isCharging) battCol else null)
        }
        PagerPages(
            listOf(
                climateMeta,
                PagerPageMeta("Condução & 12V"),
                PagerPageMeta("Atalhos do veículo"),
            )
        )
    }
    val rightPages = remember {
        PagerPages(
            listOf(
                PagerPageMeta("Fatia na bateria"),
                PagerPageMeta("Inclinação & Bússola"),
                PagerPageMeta("Últimos consumos"),
                PagerPageMeta("Histórico de recargas"),
                PagerPageMeta("Calendário de uso"),
            )
        )
    }

    Row(modifier, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        // Coluna 1 (28%): Mídia & Apps
        ZenRevealCard(
            zenMode = zenMode,
            timeoutSec = zenTimeoutSec,
            modifier = Modifier.weight(0.28f).fillMaxHeight(),
            collapsedContent = { onReveal -> MediaZenGlance(onReveal) },
            expandedContent = {
                Column(
                    dashSurface(radius = 18.dp)
                        .fillMaxSize()
                        .padding(horizontal = 13.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.height(22.dp), contentAlignment = Alignment.CenterStart) {
                        Txt("Mídia & Apps", 14.sp, FontWeight.Bold, T.c.ink, family = GeelyFont)
                    }
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        MediaAppsContent(compact = true)
                    }
                }
            },
        )

        // Coluna 2 (42.5%): Clima/Carga ↔ Condução & 12V ↔ Atalhos
        SwipePagerCard(
            pages = centerPages,
            pagerState = centerPager,
            zenMode = zenMode,
            zenTimeoutSec = zenTimeoutSec,
            zenGlance = { onReveal ->
                when (centerPager.currentPage) {
                    0 -> ClimateZenGlance(dbSnap = dbSnap, onReveal = onReveal)
                    1 -> DriveVolZenGlance(onReveal)
                    else -> ZenGlanceTile(R.drawable.ic_geely_shortcuts, "Atalhos do veículo", "8 controles", onReveal)
                }
            },
            modifier = Modifier.weight(0.425f).fillMaxHeight(),
        ) { page ->
            when (page) {
                0 -> ClimateOrChargeSlot(
                    dbSnap = dbSnap,
                    preferChargeCard = preferChargeCard,
                    onSetPreferCharge = onSetPreferCharge,
                    onPickStation = onPickStation,
                    mode = ClimateSizeMode.COMPACT,
                )
                1 -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DriveRegen12vRow(stacked = true)
                    ShortcutsGridContent(
                        cols = 4,
                        subsetIds = QUICK_SHORTCUT_IDS,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                }
                else -> ShortcutsGridContent(cols = 4, modifier = Modifier.fillMaxSize())
            }
        }

        // Coluna 3 (29.5%): Energia EX2 + Inclinação & Bússola
        SwipePagerCard(
            pages = rightPages,
            pagerState = rightPager,
            zenMode = zenMode,
            zenTimeoutSec = zenTimeoutSec,
            zenGlance = { onReveal ->
                if (rightPager.currentPage == 1) {
                    ZenGlanceTile(R.drawable.ic_geely_compass, "Inclinação & Bússola", inclineCompassSummary(), onReveal)
                } else {
                    EnergyZenGlance(dbSnap = dbSnap, onReveal = onReveal)
                }
            },
            modifier = Modifier.weight(0.295f).fillMaxHeight(),
        ) { page ->
            when (page) {
                0 -> DashSlicesPage(state, dbSnap)
                1 -> DashInclineCompassPage()
                2 -> DashConsumptionPage(state, dbSnap)
                3 -> DashChargesPage(state, dbSnap)
                else -> DashCalendarPage(state, dbSnap.cal)
            }
        }
    }
}

@Composable
private fun DashBottomLayoutC(
    state: AppState,
    dbSnap: DashDbSnapshot,
    isCharging: Boolean,
    autoRestore: Boolean,
    zenMode: Boolean,
    zenTimeoutSec: Int,
    preferChargeCard: Boolean,
    onSetPreferCharge: (Boolean) -> Unit,
    onPickStation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stagePager = rememberPagerState(initialPage = 0, pageCount = { 7 })
    val scope = rememberCoroutineScope()

    LaunchedEffect(isCharging) {
        if (isCharging && preferChargeCard && stagePager.currentPage != 0) {
            scope.launch { stagePager.animateScrollToPage(0) }
        }
    }

    val battCol = T.c.batt
    val stagePages = remember(isCharging, preferChargeCard, battCol) {
        val showingCharge = isCharging && preferChargeCard
        val climateMeta = if (showingCharge) {
            PagerPageMeta("⚡ Carga ao vivo", titleColor = battCol, accentDot = battCol)
        } else {
            PagerPageMeta("Climatização", accentDot = if (isCharging) battCol else null)
        }
        PagerPages(
            listOf(
                climateMeta,
                PagerPageMeta("Condução, 12V & Atalhos"),
                PagerPageMeta("Inclinação & Bússola"),
                PagerPageMeta("Fatia na bateria"),
                PagerPageMeta("Últimos consumos"),
                PagerPageMeta("Histórico de recargas"),
                PagerPageMeta("Calendário de uso"),
            )
        )
    }

    Row(modifier, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        ZenRevealCard(
            zenMode = zenMode,
            timeoutSec = zenTimeoutSec,
            modifier = Modifier.weight(0.33f).fillMaxHeight(),
            collapsedContent = { onReveal -> MediaZenGlance(onReveal) },
            expandedContent = {
                Column(
                    dashSurface(radius = 18.dp)
                        .fillMaxSize()
                        .padding(horizontal = 13.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.height(22.dp), contentAlignment = Alignment.CenterStart) {
                        Txt("Mídia & Apps", 14.sp, FontWeight.Bold, T.c.ink, family = GeelyFont)
                    }
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        MediaAppsContent(compact = true)
                    }
                }
            },
        )

        SwipePagerCard(
            pages = stagePages,
            pagerState = stagePager,
            zenMode = zenMode,
            zenTimeoutSec = zenTimeoutSec,
            zenGlance = { onReveal ->
                when (stagePager.currentPage) {
                    0 -> ClimateZenGlance(dbSnap = dbSnap, onReveal = onReveal)
                    1 -> DriveVolZenGlance(onReveal)
                    2 -> ZenGlanceTile(R.drawable.ic_geely_compass, "Inclinação & Bússola", inclineCompassSummary(), onReveal)
                    else -> EnergyZenGlance(dbSnap = dbSnap, onReveal = onReveal)
                }
            },
            modifier = Modifier.weight(0.67f).fillMaxHeight(),
        ) { page ->
            when (page) {
                0 -> ClimateOrChargeSlot(
                    dbSnap = dbSnap,
                    preferChargeCard = preferChargeCard,
                    onSetPreferCharge = onSetPreferCharge,
                    onPickStation = onPickStation,
                    mode = ClimateSizeMode.WIDE,
                )
                1 -> Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(
                        Modifier.weight(0.44f).fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        DriveRegen12vRow(stacked = true)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(11.dp))
                                .background(T.c.card2.copy(alpha = if (T.c.dark) 0.65f else 0.9f))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Txt("Ao ligar o carro", 11.5.sp, FontWeight.Medium, T.c.muted)
                            Txt(if (autoRestore) "Restaurar automático" else "Padrão do carro", 11.5.sp, FontWeight.SemiBold, T.c.ink)
                        }
                    }
                    ShortcutsGridContent(cols = 4, modifier = Modifier.weight(0.56f).fillMaxHeight())
                }
                2 -> DashInclineCompassPage()
                3 -> DashSlicesPage(state, dbSnap)
                4 -> DashConsumptionPage(state, dbSnap)
                5 -> DashChargesPage(state, dbSnap)
                else -> DashCalendarPage(state, dbSnap.cal)
            }
        }
    }
}

// ============================================================================
// CAPAS SILENCIOSAS (MODO CLEAN / OLHINHO) & COMBO CONDUÇÃO+VOLUME
// ============================================================================

@Composable
private fun EyeToggleButton(
    zenMode: Boolean,
    onToggle: () -> Unit,
    size: Dp = 32.dp,
) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(9.dp))
            .background(if (zenMode) T.c.blue.copy(alpha = 0.22f) else T.c.card2)
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        GeelyIcon(
            if (zenMode) R.drawable.ic_geely_eye_closed else R.drawable.ic_geely_eye_open,
            if (zenMode) T.c.blue else T.c.ink,
            17.dp,
        )
    }
}

@Composable
private fun MediaZenGlance(onReveal: () -> Unit) {
    val vol by DashSystemController.volume.collectAsState()
    val media by DashSystemController.media.collectAsState()
    val summary = when {
        media.carPlayActive -> "Vol ${vol.current} · CarPlay"
        media.androidAutoActive -> "Vol ${vol.current} · Android Auto"
        media.isPlaying -> "Vol ${vol.current} · ${media.title}"
        else -> "Vol ${vol.current} · FM"
    }
    ZenGlanceTile(R.drawable.ic_geely_volume, "Mídia & Volume", summary, onReveal)
}

@Composable
private fun DriveVolZenGlance(onReveal: () -> Unit) {
    val car by CarRepository.state.collectAsState()
    val drv = when (car.driveModeSet) {
        VehicleProps.DRV_MODE_COMFORT -> "Conforto"
        VehicleProps.DRV_MODE_SPORT -> "Sport"
        else -> "Eco"
    }
    val reg = car.regenLevel ?: "Alta"
    val v12Val = car.battery12vV
    val v12 = v12Val?.let { " · ${n1(it)}V" } ?: ""
    val low12 = v12Val != null && v12Val < 12.1f
    ZenGlanceTile(
        iconRes = R.drawable.ic_geely_drive,
        title = "Condução",
        summary = "$drv · $reg$v12",
        onReveal = onReveal,
        alertDot = if (low12) T.c.miss else null,
    )
}

@Composable
private fun EnergyZenGlance(dbSnap: DashDbSnapshot, onReveal: () -> Unit) {
    val valBrl = dbSnap.slicesSnap?.totalValueBrl?.let { money(it) } ?: "--"
    ZenGlanceTile(R.drawable.ic_geely_energia, "Energia EX2", valBrl, onReveal, accent = T.c.batt)
}

@Composable
private fun WeatherEnergyZenGlance(page: Int, dbSnap: DashDbSnapshot, onReveal: () -> Unit) {
    val weather by WeatherLocationManager.weather.collectAsState()
    when (page) {
        0 -> {
            val t = weather.tempC?.let { "${it}°" } ?: "--°"
            ZenGlanceTile(R.drawable.ic_geely_gps, "Clima & GPS", "$t · ${weather.cityArea}", onReveal, accent = T.c.blue)
        }
        1 -> ZenGlanceTile(R.drawable.ic_geely_compass, "Inclinação & Bússola", inclineCompassSummary(), onReveal)
        else -> EnergyZenGlance(dbSnap, onReveal)
    }
}

@Composable
private fun MultiToolsZenGlance(page: Int, dbSnap: DashDbSnapshot, onReveal: () -> Unit) {
    val car by CarRepository.state.collectAsState()
    val weather by WeatherLocationManager.weather.collectAsState()
    when (page) {
        0 -> {
            val winAlert = if (car.anyWindowOpen == true) T.c.test else null
            val sub = if (car.anyWindowOpen == true) "Vidros abertos" else "8 controles"
            ZenGlanceTile(R.drawable.ic_geely_shortcuts, "Atalhos do veículo", sub, onReveal, alertDot = winAlert)
        }
        1 -> {
            val t = weather.tempC?.let { "${it}°" } ?: "--°"
            ZenGlanceTile(R.drawable.ic_geely_gps, "Clima & GPS", "$t · ${weather.cityArea}", onReveal, accent = T.c.blue)
        }
        2 -> ZenGlanceTile(R.drawable.ic_geely_compass, "Inclinação & Bússola", inclineCompassSummary(), onReveal)
        else -> EnergyZenGlance(dbSnap, onReveal)
    }
}

@Composable
private fun ClimateZenGlance(
    dbSnap: DashDbSnapshot,
    onReveal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val car by CarRepository.state.collectAsState()
    val dark = T.c.dark
    val fan = (car.hvacFanSpeed ?: 0).coerceIn(0, 8)
    val acOn = (car.acOn ?: (fan > 0)) && fan > 0
    val tempC = (car.hvacTempC?.roundToInt() ?: car.hvacTempRaw?.let { 17 + (it / 2) } ?: 20).coerceIn(17, 32)
    val isHot = tempC >= 25
    val accent = if (!acOn) T.c.muted else if (isHot) (if (dark) Color(0xFFFB923C) else Color(0xFFEA580C)) else (if (dark) Color(0xFF38BDF8) else Color(0xFF0284C7))

    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer()
            .clip(shape)
            .background(T.c.card)
            .clickable(onClick = onReveal),
    ) {
        if (car.isCharging) {
            val kw = (car.chargePowerKw ?: 0f).coerceAtLeast(0f)
            val soc = car.soc?.let { "${n0(it)}%" } ?: "--%"
            Box(
                Modifier
                    .fillMaxSize()
                    .background(if (dark) Color(0xFF101C18) else Color(0xFFEAF7EF))
                    .border(1.2.dp, T.c.batt.copy(alpha = 0.4f), shape),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Txt("⚡ CARREGANDO", 11.5.sp, FontWeight.Bold, T.c.batt, family = GeelyFont)
                    Num("${n1(kw)} kW · $soc", 28.sp, T.c.batt, FontWeight.Bold)
                    Txt("Toque para ver detalhes", 11.5.sp, FontWeight.Medium, T.c.muted)
                }
            }
        } else {
            Image(
                painter = painterResource(if (dark) R.drawable.ex2_cabin_dark else R.drawable.ex2_cabin_light),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().alpha(if (dark) 0.45f else 0.55f),
            )
            Box(Modifier.fillMaxSize().background(if (dark) Color(0x880B0F17) else Color(0x88EEF2F8)))
            Row(
                Modifier.fillMaxSize().padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Txt("CLIMATIZAÇÃO", 11.5.sp, FontWeight.Bold, T.c.muted, family = GeelyFont)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Num(if (acOn) "${tempC}°" else "OFF", 42.sp, accent, FontWeight.Bold)
                        Box(Modifier.width(1.dp).height(30.dp).background(T.c.line))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            GeelyIcon(R.drawable.ic_geely_fan, T.c.ink, 20.dp)
                            Num(fan.toString(), 28.sp, T.c.ink, FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClimateOrChargeZenCard(
    dbSnap: DashDbSnapshot,
    preferChargeCard: Boolean,
    onSetPreferCharge: (Boolean) -> Unit,
    onPickStation: () -> Unit,
    mode: ClimateSizeMode,
    zenMode: Boolean,
    zenTimeoutSec: Int,
    modifier: Modifier = Modifier,
) {
    ZenRevealCard(
        zenMode = zenMode,
        timeoutSec = zenTimeoutSec,
        modifier = modifier,
        collapsedContent = { onReveal -> ClimateZenGlance(dbSnap = dbSnap, onReveal = onReveal) },
        expandedContent = {
            Box(dashSurface(radius = 18.dp).fillMaxSize().padding(4.dp)) {
                ClimateOrChargeSlot(
                    dbSnap = dbSnap,
                    preferChargeCard = preferChargeCard,
                    onSetPreferCharge = onSetPreferCharge,
                    onPickStation = onPickStation,
                    mode = mode,
                )
            }
        },
    )
}

@Composable
private fun DriveAndVolumeComboContent() {
    DriveAndVolumeComboContentSlim(showPrevNext = true)
}

@Composable
private fun DriveAndVolumeComboContentSlim(showPrevNext: Boolean) {
    val ctx = LocalContext.current
    val car by CarRepository.state.collectAsState()
    val vol by DashSystemController.volume.collectAsState()
    val media by DashSystemController.media.collectAsState()
    val drv = car.driveModeSet ?: VehicleProps.DRV_MODE_ECO
    val reg = car.regenLevelInt ?: VehicleProps.REGEN_CMD_HIGH
    val v12 = car.battery12vV
    val low12 = v12 != null && v12 < 12.1f
    val statusColor = when {
        v12 == null -> T.c.muted
        low12 -> T.c.miss
        v12 >= 13.0f -> T.c.batt
        else -> T.c.blue
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Bloco compacto Condução + Regeneração usando ícones SVG mono (libera espaço para nomes inteiros sem "...")
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(T.c.card2.copy(alpha = if (T.c.dark) 0.72f else 0.92f))
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                    GeelyIcon(R.drawable.ic_geely_drive, T.c.muted, 17.dp)
                }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(
                        VehicleProps.DRV_MODE_ECO to "Eco",
                        VehicleProps.DRV_MODE_COMFORT to "Conforto",
                        VehicleProps.DRV_MODE_SPORT to "Sport",
                    ).forEach { (code, lbl) ->
                        val on = drv == code
                        val col = when (code) {
                            VehicleProps.DRV_MODE_SPORT -> T.c.test
                            VehicleProps.DRV_MODE_ECO -> T.c.batt
                            else -> T.c.blue
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .height(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (on) col else T.c.track)
                                .clickable { CarRepository.setDriveMode(code) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Txt(lbl, 11.5.sp, FontWeight.Bold, if (on) Color.White else T.c.ink, maxLines = 1)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                    GeelyIcon(R.drawable.ic_geely_regen, T.c.muted, 17.dp)
                }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(
                        VehicleProps.REGEN_CMD_LOW to "Baixa",
                        VehicleProps.REGEN_CMD_MID to "Média",
                        VehicleProps.REGEN_CMD_HIGH to "Alta",
                    ).forEach { (code, lbl) ->
                        val on = reg == code
                        Box(
                            Modifier
                                .weight(1f)
                                .height(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (on) T.c.blue else T.c.track)
                                .clickable { CarRepository.setRegenLevel(code) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Txt(lbl, 11.5.sp, FontWeight.Bold, if (on) Color.White else T.c.ink, maxLines = 1)
                        }
                    }
                }
            }
        }

        // Barra inferior limpa: [● 13,8V] | [🔊 10 − +] | [⏮ ▶ ⏭] | [FM] — sem quebra de linha nem "..."
        Row(
            Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(T.c.card2.copy(alpha = if (T.c.dark) 0.72f else 0.92f))
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(statusColor))
                Num(v12?.let { "${n1(it)}V" } ?: "--V", 13.5.sp, T.c.ink, FontWeight.Bold)
            }
            Box(Modifier.width(1.dp).height(18.dp).background(T.c.line))
            GeelyIcon(R.drawable.ic_geely_volume, T.c.ink, 16.dp)
            Num(vol.current.toString(), 16.sp, T.c.ink, FontWeight.Bold, Modifier.width(22.dp))
            StepGlassBtn("−", Modifier.size(29.dp), bg = T.c.track) { DashSystemController.stepVolume(-1) }
            StepGlassBtn("+", Modifier.size(29.dp), bg = T.c.track) { DashSystemController.stepVolume(+1) }
            Spacer(Modifier.weight(1f))
            if (showPrevNext) {
                MediaIconBtn(R.drawable.ic_geely_media_prev, primary = false, 28.dp, 29.dp) { DashSystemController.mediaPrev() }
            }
            MediaIconBtn(
                if (media.isPlaying) R.drawable.ic_geely_media_pause else R.drawable.ic_geely_media_play,
                primary = true,
                32.dp,
                29.dp,
            ) { DashSystemController.mediaPlayPause() }
            if (showPrevNext) {
                MediaIconBtn(R.drawable.ic_geely_media_next, primary = false, 28.dp, 29.dp) { DashSystemController.mediaNext() }
            }
            Row(
                Modifier
                    .height(29.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(T.c.track)
                    .clickable { DashSystemController.launchFmRadio(ctx) }
                    .padding(horizontal = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                GeelyIcon(R.drawable.ic_geely_radio_fm, T.c.ink, 14.dp)
                Txt("FM", 11.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
            }
        }
    }
}

// ============================================================================
// 1B. CARD PRINCIPAL VERTICAL (Para os 3 novos layouts com CarPlay D / E / F)
// ============================================================================

@Composable
private fun VerticalVehicleHeroCard(
    variant: VerticalHeroVariant,
    state: AppState,
    reals: DashReals,
    dbSnap: DashDbSnapshot,
    model: String,
    color: String,
    zenMode: Boolean,
    zenTimeoutSec: Int,
    parkSummaryEnabled: Boolean,
    onToggleZen: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val car by CarRepository.state.collectAsState()
    val ctrl by CarRepository.chargeControl.collectAsState()
    val upd by AppUpdater.state.collectAsState()
    val inPark = car.inPark
    val isSlim = variant == VerticalHeroVariant.SLIM

    val openStatus = when {
        car.frunkOpen == true -> "Frunk aberto"
        car.trunkOpen == true -> "Mala aberta"
        car.anyDoorOpen == true -> "Porta aberta"
        car.anyWindowOpen == true -> "Vidros abertos"
        else -> null
    }

    val activeTrip = dbSnap.activeTrip
    val trip = activeTrip ?: dbSnap.lastTrip
    val isLiveTrip = activeTrip != null
    val activePrice = dbSnap.slicesSnap?.activePricePerKwh ?: dbSnap.basePrice
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isLiveTrip) {
        if (!isLiveTrip) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(15_000L)
        }
    }
    val tripSecs = when {
        activeTrip != null -> ((nowMs - activeTrip.startMs) / 1000L).coerceAtLeast(0L)
        trip != null -> (((trip.endMs ?: trip.startMs) - trip.startMs) / 1000L).coerceAtLeast(trip.driveSec)
        else -> 0L
    }
    val tripKm = when {
        activeTrip != null -> ((car.odometerKm ?: activeTrip.odo1) - activeTrip.odo0).coerceAtLeast(0f)
        trip != null -> trip.km
        else -> 0f
    }
    val tripSocNow = if (isLiveTrip) (car.soc ?: trip?.soc1) else trip?.soc1
    val tripUsedPct = trip?.let { (it.soc0 - (tripSocNow ?: it.soc0)).coerceAtLeast(0f) } ?: 0f
    val tripCostBrl = (tripUsedPct / 100f * Energy.CAPACITY_KWH) * activePrice
    val tripTimeTxt = remember(tripSecs) {
        val totalMin = (tripSecs / 60L).coerceAtLeast(0L)
        if (totalMin < 60L) "${totalMin} min"
        else "${totalMin / 60L}h ${(totalMin % 60L).toString().padStart(2, '0')}m"
    }

    ZenRevealCard(
        zenMode = zenMode,
        timeoutSec = zenTimeoutSec,
        modifier = modifier,
        collapsedContent = { onReveal ->
            val isTop = variant == VerticalHeroVariant.TOP
            // Modo Clean (Olhinho fechado): foto limpa do carro + P/R/N/D + Velocidade + painel km + Cidade/Estrada + bateria
            Column(
                dashSurface(radius = 18.dp)
                    .fillMaxSize()
                    .clickable(onClick = onReveal)
                    .padding(horizontal = if (isSlim) 12.dp else 15.dp, vertical = if (isTop) 10.dp else 13.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    GearStrip(car.gear ?: 'P')
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (openStatus != null && !isSlim) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(T.c.test))
                                Txt(openStatus, 11.sp, FontWeight.Bold, T.c.test, maxLines = 1)
                            }
                        }
                        EyeToggleButton(zenMode = true, onToggle = onToggleZen)
                    }
                }

                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Image(
                        painter = painterResource(carPhotoRes(model, color)),
                        contentDescription = "Geely EX2",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(vertical = if (isTop) 2.dp else 6.dp),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(if (isTop) 6.dp else 8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Num(car.panelRangeKm?.toString() ?: "--", if (isTop) 36.sp else 44.sp, T.c.ink, FontWeight.Bold)
                            Txt("km", if (isTop) 13.sp else 15.sp, FontWeight.SemiBold, T.c.muted, Modifier.padding(bottom = if (isTop) 5.dp else 7.dp))
                        }
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Num(n0(car.speedKmh ?: 0f), if (isTop) 26.sp else 30.sp, T.c.ink, FontWeight.Bold)
                            Txt("km/h", 11.5.sp, FontWeight.SemiBold, T.c.muted, Modifier.padding(bottom = 3.dp))
                        }
                    }

                    // Autonomia real Cidade & Estrada preservada no Modo Clean
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(T.c.card2.copy(alpha = if (T.c.dark) 0.72f else 0.90f))
                            .padding(horizontal = 10.dp, vertical = if (isTop) 5.dp else 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            Modifier.weight(1f),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Txt("Cidade", 10.5.sp, FontWeight.SemiBold, T.c.muted, Modifier.padding(bottom = 2.dp, end = 5.dp), maxLines = 1)
                            Num(reals.city?.let { n0(it) } ?: "—", if (isTop) 18.sp else 20.sp, T.c.ink, FontWeight.Bold)
                            Txt("km", 10.sp, FontWeight.Medium, T.c.muted, Modifier.padding(bottom = 2.dp, start = 2.dp))
                        }
                        Box(Modifier.width(1.dp).height(18.dp).background(T.c.line.copy(alpha = 0.55f)))
                        Row(
                            Modifier.weight(1f),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Txt("Estrada", 10.5.sp, FontWeight.SemiBold, T.c.muted, Modifier.padding(bottom = 2.dp, end = 5.dp), maxLines = 1)
                            Num(reals.road?.let { n0(it) } ?: "—", if (isTop) 18.sp else 20.sp, T.c.ink, FontWeight.Bold)
                            Txt("km", 10.sp, FontWeight.Medium, T.c.muted, Modifier.padding(bottom = 2.dp, start = 2.dp))
                        }
                    }

                    DashNeonBatteryBar(
                        car = car,
                        ctrl = ctrl,
                        modifier = Modifier.fillMaxWidth().height(if (isTop) 34.dp else 40.dp),
                    )
                }
            }
        },
        expandedContent = {
            val isTop = variant == VerticalHeroVariant.TOP
            Column(
                dashSurface(radius = 18.dp)
                    .fillMaxSize()
                    .padding(horizontal = if (isSlim) 9.dp else 11.dp, vertical = if (isTop) 7.dp else 9.dp),
                verticalArrangement = Arrangement.spacedBy(if (isTop) 4.dp else 6.dp),
            ) {
                // Linha 1: Barra de navegação redesenhada (App Energia EX2 em destaque + Geely + Engrenagem)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        Modifier
                            .weight(1.35f)
                            .height(32.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(T.c.blue)
                            .clickable { state.go(View.Trips) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        GeelyIcon(R.drawable.ic_geely_dashboard, Color.White, 13.dp)
                        Spacer(Modifier.width(5.dp))
                        Txt(if (isSlim) "App EX2 ↗" else "Energia EX2 ↗", 11.5.sp, FontWeight.Bold, Color.White, maxLines = 1)
                    }
                    Row(
                        softTile(radius = 10.dp)
                            .weight(0.75f)
                            .height(32.dp)
                            .clickable { DashSystemController.launchGeelyEnergy(ctx) }
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        GeelyIcon(R.drawable.ic_geely_energia, T.c.ink, 13.dp)
                        Spacer(Modifier.width(4.dp))
                        Txt("Geely", 11.5.sp, FontWeight.SemiBold, T.c.ink, maxLines = 1)
                    }
                    Box(
                        softTile(radius = 10.dp)
                            .size(32.dp)
                            .clickable(onClick = onOpenSettings),
                        contentAlignment = Alignment.Center,
                    ) {
                        GeelyIcon(R.drawable.ic_geely_settings, T.c.ink, 16.dp)
                        if (upd.hasUpdate) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 4.dp, end = 4.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(T.c.batt)
                            )
                        }
                    }
                }

                // Linha 2: Marchas + Velocímetro com folga garantida para 3 dígitos (ex: 140 km/h) + Olhinho
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    GearStrip(car.gear ?: 'P')
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Num(n0(car.speedKmh ?: 0f), 26.sp, T.c.ink, FontWeight.Bold)
                        Txt("km/h", 11.sp, FontWeight.SemiBold, T.c.muted, Modifier.padding(bottom = 3.dp))
                    }
                    EyeToggleButton(zenMode = zenMode, onToggle = onToggleZen, size = 30.dp)
                }

                // Linha 3: Palco do carro + Status das portas + Frunk/Porta-malas
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(13.dp))
                        .background(T.c.card2.copy(alpha = if (T.c.dark) 0.65f else 0.90f))
                        .padding(horizontal = 9.dp, vertical = if (isTop) 5.dp else 7.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(painterResource(R.drawable.ic_geely_logo), "Geely", tint = T.c.ink, modifier = Modifier.height(12.dp))
                            Txt(if (model == "pro") "EX2 PRO" else "EX2 MAX", 10.5.sp, FontWeight.Bold, T.c.muted, family = Barlow)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(if (openStatus != null) T.c.test else T.c.batt))
                            Txt(openStatus ?: "Fechado", 10.5.sp, FontWeight.Bold, if (openStatus != null) T.c.test else T.c.muted, maxLines = 1)
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(carPhotoRes(model, color)),
                            contentDescription = "Geely EX2",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(vertical = 1.dp),
                        )
                    }
                    val trunkBtnH = if (isTop) 26.dp else 30.dp
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        TrunkActionButton(
                            label = if (car.frunkOpen == true) "Frunk aberto" else "Frunk",
                            iconRes = if (car.frunkOpen == true) R.drawable.ic_geely_frunk_open else R.drawable.ic_geely_frunk,
                            active = car.frunkOpen == true,
                            enabled = inPark,
                            onClick = { CarRepository.openFrunk() },
                            modifier = Modifier.weight(1f).height(trunkBtnH),
                        )
                        TrunkActionButton(
                            label = if (car.trunkOpen == true) "Fechar mala" else "Porta-malas",
                            iconRes = if (car.trunkOpen == true) R.drawable.ic_geely_trunk_open else R.drawable.ic_geely_trunk,
                            active = car.trunkOpen == true,
                            enabled = inPark,
                            onClick = { CarRepository.toggleRearTrunk() },
                            modifier = Modifier.weight(1f).height(trunkBtnH),
                        )
                    }
                }

                // Linha 4: Autonomia principal + 3 autonomias reais (Barlow condensado — 3 dígitos cabem sempre com folga!)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier
                            .clip(RoundedCornerShape(11.dp))
                            .background(T.c.card2.copy(alpha = if (T.c.dark) 0.72f else 0.92f))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            Num(car.panelRangeKm?.toString() ?: "--", if (isSlim) 29.sp else 32.sp, T.c.ink, FontWeight.Bold)
                            Txt("km", 10.5.sp, FontWeight.SemiBold, T.c.muted, Modifier.padding(bottom = 4.dp))
                        }
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(T.c.batt.copy(alpha = 0.18f))
                                .clickable {
                                    val nextDyn = !state.dynamicMode
                                    state.toggleMode()
                                    CarRepository.setRangeModeDynamic(nextDyn)
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Txt(if (state.dynamicMode) "⇄ Dinâmica" else "⇄ Padrão", 9.5.sp, FontWeight.Bold, T.c.batt, maxLines = 1)
                        }
                    }

                    Row(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(11.dp))
                            .background(T.c.card2.copy(alpha = if (T.c.dark) 0.72f else 0.92f))
                            .clickable { state.go(View.Calc) }
                            .padding(horizontal = 5.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val items = listOf("Cidade" to reals.city, "Estrada" to reals.road, "Misto" to reals.mix)
                        items.forEachIndexed { idx, (name, km) ->
                            if (idx > 0) {
                                Box(Modifier.padding(horizontal = 2.dp).width(1.dp).height(26.dp).background(T.c.line.copy(alpha = 0.55f)))
                            }
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Txt(name, 9.5.sp, FontWeight.SemiBold, T.c.muted, maxLines = 1)
                                Num(km?.let { n0(it) } ?: "—", if (isSlim) 17.sp else 18.5.sp, T.c.ink, FontWeight.Bold)
                                Txt("km", 9.sp, FontWeight.SemiBold, T.c.muted)
                            }
                        }
                    }
                }

                // Automação A: Ao engatar P depois de rodar >= 0.5 km, expande temporariamente a seção de viagem
                var wasDrivingVert by remember { mutableStateOf(false) }
                var parkSummaryVert by remember { mutableStateOf(false) }
                LaunchedEffect(car.gear, tripKm, parkSummaryEnabled) {
                    if (car.gear == 'D' || car.gear == 'R') {
                        if (tripKm >= 0.5f) wasDrivingVert = true
                        parkSummaryVert = false
                    } else if (car.gear == 'P' && wasDrivingVert && parkSummaryEnabled) {
                        wasDrivingVert = false
                        parkSummaryVert = true
                    }
                }
                LaunchedEffect(parkSummaryVert) {
                    if (parkSummaryVert) {
                        delay(12_000L)
                        parkSummaryVert = false
                    }
                }

                // Linha 5: Viagem atual (expande temporariamente em P com resumo completo!)
                val tripKwhUsedV = tripUsedPct / 100f * Energy.CAPACITY_KWH
                val tripAvgKwh100V = if (tripKm >= 0.5f && tripKwhUsedV > 0.05f) tripKwhUsedV / tripKm * 100f else null
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (parkSummaryVert) T.c.batt.copy(alpha = 0.14f) else T.c.card2.copy(alpha = if (T.c.dark) 0.65f else 0.90f))
                        .then(if (parkSummaryVert) Modifier.border(1.dp, T.c.batt.copy(alpha = 0.55f), RoundedCornerShape(10.dp)) else Modifier)
                        .clickable { state.go(View.LiveTrip) }
                        .padding(horizontal = 9.dp, vertical = if (parkSummaryVert) 7.dp else 5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(if (parkSummaryVert || isLiveTrip) T.c.batt else T.c.muted.copy(alpha = 0.5f)))
                            Txt(
                                if (parkSummaryVert) "RESUMO · ESTACIONADO" else if (isLiveTrip) "VIAGEM" else "ÚLTIMA",
                                9.5.sp,
                                FontWeight.Bold,
                                if (parkSummaryVert) T.c.batt else T.c.muted,
                            )
                        }
                        if (parkSummaryVert) {
                            Txt("×", 13.sp, FontWeight.Bold, T.c.muted, Modifier.clickable { parkSummaryVert = false })
                        } else {
                            Num(money(tripCostBrl), 13.5.sp, T.c.batt, FontWeight.Bold)
                            Box(Modifier.width(1.dp).height(12.dp).background(T.c.line.copy(alpha = 0.55f)))
                            Num(tripTimeTxt, 13.sp, T.c.ink, FontWeight.Bold)
                            Box(Modifier.width(1.dp).height(12.dp).background(T.c.line.copy(alpha = 0.55f)))
                            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                Num(n1(tripKm), 13.5.sp, T.c.ink, FontWeight.Bold)
                                Txt("km", 9.5.sp, FontWeight.SemiBold, T.c.muted)
                            }
                        }
                    }
                    if (parkSummaryVert) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Num("${n1(tripKm)} km", 14.sp, T.c.ink, FontWeight.Bold)
                            Num(tripTimeTxt, 13.5.sp, T.c.ink, FontWeight.Bold)
                            Num(money(tripCostBrl), 14.sp, T.c.batt, FontWeight.Bold)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Txt(
                                tripAvgKwh100V?.let { "Média ${n1(it)} kWh/100km" } ?: "Energia ${n2(tripKwhUsedV)} kWh",
                                10.sp,
                                FontWeight.SemiBold,
                                T.c.blue,
                            )
                            Txt("Ver detalhes ›", 10.sp, FontWeight.Bold, T.c.batt)
                        }
                    }
                }

                // Linha 6: Barra Neon da Bateria
                val battH = if (isTop) 31.dp else 35.dp
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DashNeonBatteryBar(
                        car = car,
                        ctrl = ctrl,
                        modifier = Modifier
                            .weight(1f)
                            .height(battH)
                            .clickable { state.go(if (car.isCharging) View.LiveCharge else View.ChargeV) },
                    )
                    if (car.isCharging) {
                        Box(
                            Modifier
                                .height(battH)
                                .clip(RoundedCornerShape(10.dp))
                                .background(T.c.miss.copy(alpha = 0.20f))
                                .clickable { CarRepository.stopCharging("dash_vert") }
                                .padding(horizontal = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Txt("Parar", 11.5.sp, FontWeight.Bold, T.c.miss)
                        }
                    }
                }

                // Extras exclusivos das colunas verticais inteiras (D e F)
                if (variant == VerticalHeroVariant.FULL) {
                    DriveAndVolumeComboContentSlim(showPrevNext = true)
                } else if (variant == VerticalHeroVariant.SLIM) {
                    DriveAndVolumeComboContentSlim(showPrevNext = false)
                }
            }
        },
    )
}

// ============================================================================
// 1. CARD PRINCIPAL DO VEÍCULO (Isolado com CarRepository próprio)
// ============================================================================

@Composable
private fun VehicleHeroCard(
    state: AppState,
    reals: DashReals,
    dbSnap: DashDbSnapshot,
    model: String,
    color: String,
    zenMode: Boolean,
    zenTimeoutSec: Int,
    parkSummaryEnabled: Boolean,
    onToggleZen: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val car by CarRepository.state.collectAsState()
    val ctrl by CarRepository.chargeControl.collectAsState()
    val inPark = car.inPark

    val activeTrip = dbSnap.activeTrip
    val trip = activeTrip ?: dbSnap.lastTrip
    val isLiveTrip = activeTrip != null
    val activePrice = dbSnap.slicesSnap?.activePricePerKwh ?: dbSnap.basePrice

    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isLiveTrip) {
        if (!isLiveTrip) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(15_000L)
        }
    }

    val tripSecs = when {
        activeTrip != null -> ((nowMs - activeTrip.startMs) / 1000L).coerceAtLeast(0L)
        trip != null -> (((trip.endMs ?: trip.startMs) - trip.startMs) / 1000L).coerceAtLeast(trip.driveSec)
        else -> 0L
    }
    val tripKm = when {
        activeTrip != null -> ((car.odometerKm ?: activeTrip.odo1) - activeTrip.odo0).coerceAtLeast(0f)
        trip != null -> trip.km
        else -> 0f
    }
    val tripSocNow = if (isLiveTrip) (car.soc ?: trip?.soc1) else trip?.soc1
    val tripUsedPct = trip?.let { (it.soc0 - (tripSocNow ?: it.soc0)).coerceAtLeast(0f) } ?: 0f
    val tripCostBrl = (tripUsedPct / 100f * Energy.CAPACITY_KWH) * activePrice
    val tripTimeTxt = remember(tripSecs) {
        val totalMin = (tripSecs / 60L).coerceAtLeast(0L)
        if (totalMin < 60L) "${totalMin} min"
        else "${totalMin / 60L}h ${(totalMin % 60L).toString().padStart(2, '0')}m"
    }
    val openStatus = when {
        car.frunkOpen == true -> "Frunk aberto"
        car.trunkOpen == true -> "Mala aberta"
        car.anyDoorOpen == true -> "Porta aberta"
        car.anyWindowOpen == true -> "Vidros abertos"
        else -> null
    }

    ZenRevealCard(
        zenMode = zenMode,
        timeoutSec = zenTimeoutSec,
        modifier = modifier,
        collapsedContent = { onReveal ->
            Row(
                dashSurface(radius = 18.dp)
                    .fillMaxSize()
                    .clickable(onClick = onReveal)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    Modifier.weight(0.54f).fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GearStrip(car.gear ?: 'P')
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Num(n0(car.speedKmh ?: 0f), 30.sp, T.c.ink, FontWeight.Bold)
                            Txt("km/h", 12.sp, FontWeight.SemiBold, T.c.muted, Modifier.padding(bottom = 4.dp))
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Num(car.panelRangeKm?.toString() ?: "--", 54.sp, T.c.ink, FontWeight.Bold)
                            Txt("km", 16.sp, FontWeight.SemiBold, T.c.muted, Modifier.padding(bottom = 9.dp))
                        }
                        Row(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(13.dp))
                                .background(T.c.card2.copy(alpha = if (T.c.dark) 0.72f else 0.90f))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Txt("Cidade", 11.sp, FontWeight.SemiBold, T.c.muted, maxLines = 1)
                                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Num(reals.city?.let { n0(it) } ?: "—", 24.sp, T.c.ink, FontWeight.Bold)
                                    Txt("km", 10.5.sp, FontWeight.Medium, T.c.muted, Modifier.padding(bottom = 3.dp))
                                }
                            }
                            Box(Modifier.width(1.dp).height(30.dp).background(T.c.line.copy(alpha = 0.55f)))
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Txt("Estrada", 11.sp, FontWeight.SemiBold, T.c.muted, maxLines = 1)
                                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Num(reals.road?.let { n0(it) } ?: "—", 24.sp, T.c.ink, FontWeight.Bold)
                                    Txt("km", 10.5.sp, FontWeight.Medium, T.c.muted, Modifier.padding(bottom = 3.dp))
                                }
                            }
                        }
                    }

                    DashNeonBatteryBar(
                        car = car,
                        ctrl = ctrl,
                        modifier = Modifier.fillMaxWidth().height(42.dp),
                    )
                }

                Column(
                    Modifier.weight(0.46f).fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        if (openStatus != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(T.c.test))
                                Txt(openStatus, 12.sp, FontWeight.Bold, T.c.test)
                            }
                        } else {
                            Icon(painterResource(R.drawable.ic_geely_logo), "Geely", tint = T.c.ink, modifier = Modifier.height(14.dp))
                        }
                        EyeToggleButton(zenMode = true, onToggle = onToggleZen)
                    }
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(carPhotoRes(model, color)),
                            contentDescription = "Geely EX2",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(vertical = 4.dp),
                        )
                    }
                }
            }
        },
        expandedContent = {
            Row(
                dashSurface(radius = 18.dp)
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(
                    Modifier.weight(0.585f).fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GearStrip(car.gear ?: 'P')
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Num(n0(car.speedKmh ?: 0f), 26.sp, T.c.ink, FontWeight.Bold)
                            Txt("km/h", 11.5.sp, FontWeight.SemiBold, T.c.muted, Modifier.padding(bottom = 3.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        TopActionButtons(
                            state = state,
                            onOpenSettings = onOpenSettings,
                        )
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Num(car.panelRangeKm?.toString() ?: "--", 50.sp, T.c.ink, FontWeight.Bold)
                                Txt("km", 16.sp, FontWeight.SemiBold, T.c.muted, Modifier.padding(bottom = 8.dp))
                            }
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(T.c.batt.copy(alpha = 0.18f))
                                    .clickable {
                                        val nextDyn = !state.dynamicMode
                                        state.toggleMode()
                                        CarRepository.setRangeModeDynamic(nextDyn)
                                    }
                                    .padding(horizontal = 9.dp, vertical = 3.dp),
                            ) {
                                Txt(
                                    if (state.dynamicMode) "⇄ Dinâmica" else "⇄ Padrão",
                                    11.5.sp,
                                    FontWeight.Bold,
                                    T.c.batt,
                                )
                            }
                        }

                        Row(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(13.dp))
                                .background(T.c.card2.copy(alpha = if (T.c.dark) 0.72f else 0.92f))
                                .clickable { state.go(View.Calc) }
                                .padding(horizontal = 13.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val items = listOf("Cidade" to reals.city, "Estrada" to reals.road, "Misto" to reals.mix)
                            items.forEachIndexed { idx, (name, km) ->
                                if (idx > 0) {
                                    Box(
                                        Modifier
                                            .padding(horizontal = 8.dp)
                                            .width(1.dp)
                                            .height(34.dp)
                                            .background(T.c.line.copy(alpha = 0.55f))
                                    )
                                }
                                Column(Modifier.weight(1f)) {
                                    Txt(name, 11.5.sp, FontWeight.SemiBold, T.c.muted, maxLines = 1)
                                    Spacer(Modifier.height(1.dp))
                                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Num(km?.let { n0(it) } ?: "—", 25.sp, T.c.ink, FontWeight.Bold)
                                        Txt("km", 11.5.sp, FontWeight.SemiBold, T.c.muted, Modifier.padding(bottom = 3.dp))
                                    }
                                }
                            }
                        }
                    }

                    // Automação A: Ao engatar P após rodar >= 0.5 km, expande temporariamente a faixa de viagem com resumo completo!
                    var wasDrivingHero by remember { mutableStateOf(false) }
                    var parkSummaryHero by remember { mutableStateOf(false) }
                    LaunchedEffect(car.gear, tripKm, parkSummaryEnabled) {
                        if (car.gear == 'D' || car.gear == 'R') {
                            if (tripKm >= 0.5f) wasDrivingHero = true
                            parkSummaryHero = false
                        } else if (car.gear == 'P' && wasDrivingHero && parkSummaryEnabled) {
                            wasDrivingHero = false
                            parkSummaryHero = true
                        }
                    }
                    LaunchedEffect(parkSummaryHero) {
                        if (parkSummaryHero) {
                            delay(12_000L)
                            parkSummaryHero = false
                        }
                    }

                    val heroKwhUsed = tripUsedPct / 100f * Energy.CAPACITY_KWH
                    val heroAvgKwh100 = if (tripKm >= 0.5f && heroKwhUsed > 0.05f) heroKwhUsed / tripKm * 100f else null

                    // Viagem Atual / Última Viagem abaixo da barra de autonomias
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (parkSummaryHero) T.c.batt.copy(alpha = 0.14f) else T.c.card2.copy(alpha = if (T.c.dark) 0.62f else 0.88f))
                            .then(if (parkSummaryHero) Modifier.border(1.2.dp, T.c.batt.copy(alpha = 0.55f), RoundedCornerShape(11.dp)) else Modifier)
                            .clickable { state.go(View.LiveTrip) }
                            .padding(horizontal = 12.dp, vertical = if (parkSummaryHero) 9.dp else 7.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (parkSummaryHero || isLiveTrip) T.c.batt else T.c.muted.copy(alpha = 0.5f))
                                )
                                Txt(
                                    if (parkSummaryHero) "RESUMO DA VIAGEM · ESTACIONADO" else if (isLiveTrip) "VIAGEM ATUAL" else "ÚLTIMA VIAGEM",
                                    10.5.sp,
                                    FontWeight.Bold,
                                    if (parkSummaryHero) T.c.batt else T.c.muted,
                                    maxLines = 1,
                                )
                            }

                            if (parkSummaryHero) {
                                Txt("Fechar ×", 11.sp, FontWeight.Bold, T.c.muted, Modifier.clickable { parkSummaryHero = false })
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Txt("Custo", 10.5.sp, FontWeight.Medium, T.c.muted, Modifier.padding(bottom = 1.dp))
                                        Num(money(tripCostBrl), 15.5.sp, T.c.batt, FontWeight.Bold)
                                    }
                                    Box(Modifier.width(1.dp).height(14.dp).background(T.c.line.copy(alpha = 0.55f)))
                                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Txt("Tempo", 10.5.sp, FontWeight.Medium, T.c.muted, Modifier.padding(bottom = 1.dp))
                                        Num(tripTimeTxt, 15.sp, T.c.ink, FontWeight.Bold)
                                    }
                                    Box(Modifier.width(1.dp).height(14.dp).background(T.c.line.copy(alpha = 0.55f)))
                                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Num(n1(tripKm), 15.5.sp, T.c.ink, FontWeight.Bold)
                                        Txt("km", 11.sp, FontWeight.SemiBold, T.c.muted, Modifier.padding(bottom = 1.dp))
                                    }
                                }
                            }
                        }
                        if (parkSummaryHero) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column {
                                    Txt("Distância", 9.5.sp, FontWeight.SemiBold, T.c.muted)
                                    Num("${n1(tripKm)} km", 16.sp, T.c.ink, FontWeight.Bold)
                                }
                                Column {
                                    Txt("Duração", 9.5.sp, FontWeight.SemiBold, T.c.muted)
                                    Num(tripTimeTxt, 16.sp, T.c.ink, FontWeight.Bold)
                                }
                                Column {
                                    Txt("Consumo", 9.5.sp, FontWeight.SemiBold, T.c.muted)
                                    Num(heroAvgKwh100?.let { "${n1(it)} kWh/100" } ?: "${n2(heroKwhUsed)} kWh", 15.5.sp, T.c.blue, FontWeight.Bold)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Txt("Custo total", 9.5.sp, FontWeight.SemiBold, T.c.muted)
                                    Num(money(tripCostBrl), 16.sp, T.c.batt, FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // Barra da Bateria (ZERO animação infinita quando não está carregando!)
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DashNeonBatteryBar(
                            car = car,
                            ctrl = ctrl,
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clickable { state.go(if (car.isCharging) View.LiveCharge else View.ChargeV) },
                        )
                        if (car.isCharging) {
                            Box(
                                Modifier
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(T.c.miss.copy(alpha = 0.20f))
                                    .clickable { CarRepository.stopCharging("dash_hero") }
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Txt("Parar carga", 12.5.sp, FontWeight.Bold, T.c.miss, maxLines = 1)
                            }
                        }
                    }
                }

                Column(
                    Modifier.weight(0.415f).fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                painter = painterResource(R.drawable.ic_geely_logo),
                                contentDescription = "Geely",
                                tint = T.c.ink,
                                modifier = Modifier.height(15.dp),
                            )
                            Txt(
                                if (model == "pro") "EX2 PRO" else "EX2 MAX",
                                12.sp,
                                FontWeight.Bold,
                                T.c.muted,
                                family = Barlow,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(if (openStatus != null) T.c.test else T.c.batt))
                                Txt(openStatus ?: "Fechado", 12.sp, FontWeight.SemiBold, if (openStatus != null) T.c.test else T.c.muted)
                            }
                            EyeToggleButton(zenMode = zenMode, onToggle = onToggleZen)
                        }
                    }

                    Box(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painter = painterResource(carPhotoRes(model, color)),
                            contentDescription = "Geely EX2",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(vertical = 1.dp),
                        )
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        TrunkActionButton(
                            label = if (car.frunkOpen == true) "Frunk aberto" else "Abrir Frunk",
                            iconRes = if (car.frunkOpen == true) R.drawable.ic_geely_frunk_open else R.drawable.ic_geely_frunk,
                            active = car.frunkOpen == true,
                            enabled = inPark,
                            onClick = { CarRepository.openFrunk() },
                            modifier = Modifier.weight(1f).height(40.dp),
                        )
                        TrunkActionButton(
                            label = if (car.trunkOpen == true) "Fechar mala" else "Porta-malas",
                            iconRes = if (car.trunkOpen == true) R.drawable.ic_geely_trunk_open else R.drawable.ic_geely_trunk,
                            active = car.trunkOpen == true,
                            enabled = inPark,
                            onClick = { CarRepository.toggleRearTrunk() },
                            modifier = Modifier.weight(1f).height(40.dp),
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun GearStrip(activeGear: Char) {
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).background(T.c.track).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        listOf('P', 'R', 'N', 'D').forEach { g ->
            val on = activeGear == g
            Box(
                Modifier
                    .size(28.dp, 27.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (on) T.c.blue else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) {
                Txt(
                    g.toString(),
                    13.5.sp,
                    if (on) FontWeight.Bold else FontWeight.Medium,
                    if (on) Color.White else T.c.muted,
                    family = Barlow,
                )
            }
        }
    }
}

@Composable
private fun TopActionButtons(
    state: AppState,
    onOpenSettings: () -> Unit,
) {
    val ctx = LocalContext.current
    val upd by AppUpdater.state.collectAsState()
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        // Botão principal claro e inconfundível para voltar/abrir o App Energia EX2 completo
        Row(
            Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(T.c.blue)
                .clickable { state.go(View.Trips) }
                .padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            GeelyIcon(R.drawable.ic_geely_dashboard, Color.White, 14.dp)
            Txt("Energia EX2 ↗", 12.sp, FontWeight.Bold, Color.White, maxLines = 1)
        }
        Row(
            softTile(radius = 10.dp)
                .height(34.dp)
                .clickable { DashSystemController.launchGeelyEnergy(ctx) }
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            GeelyIcon(R.drawable.ic_geely_energia, T.c.ink, 14.dp)
            Txt("Geely", 11.5.sp, FontWeight.SemiBold, T.c.ink, maxLines = 1)
        }
        Box(
            softTile(radius = 10.dp)
                .size(34.dp)
                .clickable(onClick = onOpenSettings),
            contentAlignment = Alignment.Center,
        ) {
            GeelyIcon(R.drawable.ic_geely_settings, T.c.ink, 17.dp)
            if (upd.hasUpdate) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp, end = 4.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(T.c.batt)
                )
            }
        }
    }
}

@Composable
private fun TrunkActionButton(
    label: String,
    @DrawableRes iconRes: Int,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (active) T.c.test.copy(alpha = 0.24f) else T.c.card2
    val fg = if (active) T.c.test else T.c.ink
    Row(
        modifier
            .alpha(if (enabled) 1f else 0.42f)
            .clip(RoundedCornerShape(11.dp))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        GeelyIcon(iconRes, fg, 18.dp)
        Spacer(Modifier.width(7.dp))
        Txt(label, 13.sp, FontWeight.Bold, fg, maxLines = 1)
    }
}

/**
 * Barra da bateria otimizada:
 * - ZERO InfiniteTransition ativa quando NÃO está carregando (elimina o redraw constante de 60 FPS!)
 * - Sem Shadow blur por texto (Skia software blur lento no Android 9)
 */
@Composable
private fun DashNeonBatteryBar(
    car: CarState,
    ctrl: ChargeControlState,
    modifier: Modifier = Modifier,
) {
    val soc = car.soc?.coerceIn(0f, 100f)
    val s = soc ?: 0f
    val low = s < 20f
    val charging = car.isCharging
    val target = ctrl.effectiveLimitPct(car).toFloat()
    val kwh = soc?.let { it / 100f * Energy.CAPACITY_KWH }
    val shape = RoundedCornerShape(13.dp)

    Box(
        modifier
            .clip(shape)
            .background(Color(0xFF0E1712)),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (charging) {
                drawRect(
                    Brush.verticalGradient(listOf(Color(0x3664E182), Color(0x3B28AA46))),
                    size = Size(size.width * target / 100f, size.height),
                )
            }
            val w = size.width * s / 100f
            if (w > 0f) {
                val g = if (low) listOf(Color(0xFFE07A1F), Color(0xFFFFB24D)) else listOf(Color(0xFF1AA64F), Color(0xFF44E27A))
                drawRoundRect(
                    Brush.horizontalGradient(g, 0f, w),
                    size = Size(w, size.height),
                    cornerRadius = CornerRadius(12.dp.toPx()),
                )
            }
            if (target < 100f) {
                val lx = size.width * target / 100f
                drawRoundRect(
                    Color(0xCCFFFFFF),
                    Offset(lx - 1.dp.toPx(), 5.dp.toPx()),
                    Size(2.dp.toPx(), size.height - 10.dp.toPx()),
                    CornerRadius(2.dp.toPx()),
                )
            }
        }

        // Só cria a animação de brilho quando o carro está REALMENTE carregando!
        if (charging && s > 0f) {
            ChargingSweepOverlay(socPct = s)
        }

        Row(
            Modifier.fillMaxSize().padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                soc?.let { "${n0(it)}%" } ?: "--%",
                style = BaseText.copy(
                    fontFamily = Barlow,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFFFFFF),
                ),
            )
            Box(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0x780A0E16))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    kwh?.let { "${n1(it)} / ${n1(Energy.CAPACITY_KWH)} kWh" } ?: "-- / 39,4 kWh",
                    style = BaseText.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xF5FFFFFF),
                    ),
                )
            }
        }
    }
}

@Composable
private fun ChargingSweepOverlay(socPct: Float) {
    val sweepState = rememberInfiniteTransition(label = "dsw").animateFloat(
        initialValue = -0.25f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing)),
        label = "x",
    )
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width * socPct / 100f
        val sw = size.width * 0.22f
        val x = sweepState.value * size.width
        val l = x.coerceAtLeast(0f)
        val r = (x + sw).coerceAtMost(w)
        if (r > l) {
            drawRect(
                Brush.horizontalGradient(listOf(Color.Transparent, Color(0x88FFFFFF), Color.Transparent), x, x + sw),
                topLeft = Offset(l, 0f),
                size = Size(r - l, size.height),
            )
        }
    }
}

// ============================================================================
// 2. CARD SUPERIOR DIREITO DESLIZÁVEL (Clima & GPS  ↔  Energia ao vivo)
// ============================================================================

@Composable
private fun UpperRightSwipeCard(
    state: AppState,
    dbSnap: DashDbSnapshot,
    zenMode: Boolean,
    zenTimeoutSec: Int,
    modifier: Modifier = Modifier,
) {
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val pages = remember {
        PagerPages(listOf(PagerPageMeta("Clima & GPS"), PagerPageMeta("Energia ao vivo")))
    }

    SwipePagerCard(
        pages = pages,
        pagerState = pagerState,
        zenMode = zenMode,
        zenTimeoutSec = zenTimeoutSec,
        zenGlance = { onReveal ->
            val weather by WeatherLocationManager.weather.collectAsState()
            val t = weather.tempC?.let { "${it}°" } ?: "--°"
            ZenGlanceTile(R.drawable.ic_geely_gps, "Clima & GPS", "$t · ${weather.cityArea}", onReveal, accent = T.c.blue)
        },
        modifier = modifier,
    ) { page ->
        if (page == 0) {
            UpperRightWeatherPage()
        } else {
            UpperRightEnergyPage(state = state, dbSnap = dbSnap)
        }
    }
}

@Composable
private fun UpperRightWeatherPage(compact: Boolean = false, ultraShort: Boolean = false) {
    val ctx = LocalContext.current
    val weather by WeatherLocationManager.weather.collectAsState()
    val car by CarRepository.state.collectAsState()

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(
            Modifier.fillMaxWidth().clickable { WeatherLocationManager.forceRefresh(ctx) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            GeelyIcon(R.drawable.ic_geely_gps, T.c.blue, if (ultraShort) 12.dp else if (compact) 13.dp else 15.dp)
            Txt(weather.cityArea, if (ultraShort) 11.sp else if (compact) 12.sp else 13.5.sp, FontWeight.Bold, T.c.ink, maxLines = 1, modifier = Modifier.weight(1f))
            if (weather.rainPct != null) {
                Txt("${weather.rainPct}% chuva", if (ultraShort) 10.sp else if (compact) 10.5.sp else 12.sp, FontWeight.SemiBold, T.c.e2, maxLines = 1)
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                if (!compact) Txt("PREVISÃO", 10.5.sp, FontWeight.Bold, T.c.muted)
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Num(weather.tempC?.let { "${it}°" } ?: "--°", if (ultraShort) 25.sp else if (compact) 30.sp else 44.sp, T.c.ink, FontWeight.Bold)
                    Column(Modifier.padding(bottom = if (ultraShort) 1.dp else if (compact) 2.dp else 5.dp)) {
                        Txt(weather.condition, if (ultraShort) 10.5.sp else if (compact) 11.5.sp else 13.sp, FontWeight.SemiBold, T.c.ink, maxLines = 1)
                        val mm = if (weather.minC != null && weather.maxC != null) "${weather.minC}° / ${weather.maxC}°" else "Toque p/ atualizar"
                        Txt(mm, if (ultraShort) 9.5.sp else if (compact) 10.sp else 11.5.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
                    }
                }
            }
            Box(Modifier.width(1.dp).height(if (ultraShort) 26.dp else if (compact) 32.dp else 48.dp).background(T.c.line.copy(alpha = 0.5f)))
            Column(horizontalAlignment = Alignment.End) {
                Txt("EXTERNA", if (compact) 8.5.sp else 10.5.sp, FontWeight.Bold, T.c.muted)
                Num(car.ambientC?.let { "${n0(it)}°" } ?: "--°", if (ultraShort) 20.sp else if (compact) 24.sp else 36.sp, T.c.ink, FontWeight.Bold)
                if (!compact) Txt("Sensor carro", 11.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(T.c.card2.copy(alpha = if (T.c.dark) 0.65f else 0.9f))
                .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = if (ultraShort) 3.dp else if (compact) 5.dp else 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val hours = weather.hourly.ifEmpty {
                listOf("--", "--", "--", "--").map { HourlyForecast(it, 0, 0) }
            }
            hours.take(4).forEach { h ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Txt(h.hourLabel, if (ultraShort) 9.sp else if (compact) 10.sp else 11.5.sp, FontWeight.SemiBold, T.c.muted)
                    Num(if (h.hourLabel == "--") "--" else "${h.tempC}°", if (ultraShort) 12.sp else if (compact) 13.5.sp else 17.sp, T.c.ink, FontWeight.Bold)
                    if (!compact) Txt(if (h.hourLabel == "--") "" else "${h.rainPct}%", 10.5.sp, FontWeight.SemiBold, T.c.e2)
                }
            }
        }
    }
}

@Composable
private fun UpperRightEnergyPage(state: AppState, dbSnap: DashDbSnapshot) {
    val car by CarRepository.state.collectAsState()
    val liveCons by Recorder.liveConsumption.collectAsState()
    val liveTrip by Recorder.liveTrip.collectAsState()
    val regenKm = liveTrip.regenKwh / 0.135f
    val regenBrl = liveTrip.regenKwh * dbSnap.basePrice

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            MiniKpi(
                label = "Potência motor",
                value = car.motorPowerKw?.let { "${n1(it)} kW" } ?: "-- kW",
                sub = if ((car.motorPowerKw ?: 0f) < -0.5f) "Regenerando" else "Tração",
                accent = if ((car.motorPowerKw ?: 0f) < -0.5f) T.c.batt else T.c.ink,
                modifier = Modifier.weight(1f),
            )
            MiniKpi(
                label = "Consumo recente",
                value = liveCons.kwhPer100?.let { "${n1(it)}" } ?: "--",
                sub = "kWh/100 km",
                accent = T.c.blue,
                modifier = Modifier.weight(1f),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            MiniKpi(
                label = "Regen na viagem",
                value = "+${n1(regenKm)} km",
                sub = brl(regenBrl),
                accent = T.c.batt,
                modifier = Modifier.weight(1f),
            )
            MiniKpi(
                label = "Custo real / km",
                value = dbSnap.costPerKm?.let { money(it) } ?: "--",
                sub = "Média EX2",
                accent = T.c.ink,
                modifier = Modifier.weight(1f),
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(T.c.blue.copy(alpha = 0.16f))
                .clickable { state.go(View.LiveTrip) },
            contentAlignment = Alignment.Center,
        ) {
            Txt("Abrir Viagem ao Vivo ›", 12.5.sp, FontWeight.Bold, T.c.blue)
        }
    }
}

@Composable
private fun MiniKpi(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(11.dp))
            .background(T.c.card2.copy(alpha = if (T.c.dark) 0.65f else 0.9f))
            .padding(horizontal = 11.dp, vertical = 8.dp),
    ) {
        Txt(label, 11.sp, FontWeight.SemiBold, T.c.muted, maxLines = 1)
        Num(value, 20.sp, accent, FontWeight.Bold)
        Txt(sub, 11.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
    }
}

// ============================================================================
// 3. CLIMATIZAÇÃO TRANSLÚCIDA + APP CLIMA + CARGA AO VIVO
// ============================================================================

@Composable
private fun ClimateOrChargeSlot(
    dbSnap: DashDbSnapshot,
    preferChargeCard: Boolean,
    onSetPreferCharge: (Boolean) -> Unit,
    onPickStation: () -> Unit,
    mode: ClimateSizeMode,
) {
    val car by CarRepository.state.collectAsState()
    if (car.isCharging && preferChargeCard) {
        val ctrl by CarRepository.chargeControl.collectAsState()
        LiveChargingContent(
            car = car,
            ctrl = ctrl,
            dbSnap = dbSnap,
            compact = mode == ClimateSizeMode.COMPACT,
            onShowClimate = { onSetPreferCharge(false) },
            onPickStation = onPickStation,
        )
    } else {
        ClimateContent(
            car = car,
            mode = mode,
            showReturnToCharge = car.isCharging,
            onReturnToCharge = { onSetPreferCharge(true) },
        )
    }
}

@Composable
private fun ClimateContent(
    car: CarState,
    mode: ClimateSizeMode,
    showReturnToCharge: Boolean,
    onReturnToCharge: () -> Unit,
) {
    val ctx = LocalContext.current
    val dark = T.c.dark
    val fan = (car.hvacFanSpeed ?: 0).coerceIn(0, 8)
    val acOn = car.acOn ?: (fan > 0)
    val acCompOn = car.hvacAcCompressorOn == true
    val tempC = (car.hvacTempC?.roundToInt() ?: car.hvacTempRaw?.let { 17 + (it / 2) } ?: 20).coerceIn(17, 32)
    val isHot = tempC >= 25
    val modeMin = if (isHot) 25 else 17
    val modeMax = if (isHot) 32 else 24
    val stepIdx = (tempC - modeMin).coerceIn(0, 7)
    // Bitmask AOSP idêntico ao app nativo (1=Rosto, 2=Pés, 3=Rosto+Pés, 4=Para-brisa, 6=Pés+Para-brisa),
    // exibido sempre sincronizado com o módulo de clima (mesmo com o ventilador em OFF).
    val windDir = car.hvacWindDir ?: 0
    val blowFace = windDir == 1 || windDir == 3 || windDir == 5 || windDir == 7
    val blowFeet = windDir == 2 || windDir == 3 || windDir == 6 || windDir == 7
    val blowWindow = windDir == 4 || windDir == 5 || windDir == 6 || windDir == 7
    val defFront = car.hvacDefrostFront == true
    val defRear = car.hvacDefrostRear == true
    val recircIn = car.hvacRecircOn == true
    val maxCool = car.hvacMaxCoolOn == true
    val quickHeat = car.hvacQuickHeatOn == true

    val coldAccent = if (dark) Color(0xFF38BDF8) else Color(0xFF0284C7)
    val hotAccent = if (dark) Color(0xFFFB923C) else Color(0xFFEA580C)
    val tempAccent = if (isHot) hotAccent else coldAccent

    val panelGlassBg = if (dark) Color(0x780F141E) else Color(0x94F7F9FC)
    val tileGlassBg = if (dark) Color(0x8E141B27) else Color(0xADF8FAFD)
    val glassBorder = if (dark) Color(0x28FFFFFF) else Color(0x240F172A)

    val isWide = mode == ClimateSizeMode.WIDE || mode == ClimateSizeMode.SLIM || mode == ClimateSizeMode.BAR
    val isCompact = mode == ClimateSizeMode.COMPACT
    val isSlim = mode == ClimateSizeMode.SLIM
    val isBar = mode == ClimateSizeMode.BAR
    val stepW = when (mode) { ClimateSizeMode.WIDE -> 44.dp; ClimateSizeMode.NORMAL -> 44.dp; ClimateSizeMode.COMPACT -> 38.dp; ClimateSizeMode.SLIM -> 32.dp; ClimateSizeMode.BAR -> 32.dp }
    val stepH = when (mode) { ClimateSizeMode.WIDE -> 38.dp; ClimateSizeMode.NORMAL -> 40.dp; ClimateSizeMode.COMPACT -> 34.dp; ClimateSizeMode.SLIM -> 28.dp; ClimateSizeMode.BAR -> 32.dp }
    val numSp = when (mode) { ClimateSizeMode.WIDE -> 32.sp; ClimateSizeMode.NORMAL -> 33.sp; ClimateSizeMode.COMPACT -> 26.sp; ClimateSizeMode.SLIM -> 21.sp; ClimateSizeMode.BAR -> 19.sp }
    val barH = when (mode) { ClimateSizeMode.WIDE -> 42.dp; ClimateSizeMode.NORMAL -> 44.dp; ClimateSizeMode.COMPACT -> 36.dp; ClimateSizeMode.SLIM -> 34.dp; ClimateSizeMode.BAR -> 38.dp }
    val iconSz = when (mode) { ClimateSizeMode.WIDE -> 21.dp; ClimateSizeMode.NORMAL -> 20.dp; ClimateSizeMode.COMPACT -> 19.dp; ClimateSizeMode.SLIM -> 16.dp; ClimateSizeMode.BAR -> 17.dp }

    val segColors = if (isHot) HOT_SEG_COLORS else COLD_SEG_COLORS
    val scrimBrush = remember(dark) {
        Brush.verticalGradient(
            0.0f to (if (dark) Color(0x6E0E131B) else Color(0x6AEEF2F8)),
            0.42f to (if (dark) Color(0x0D0E131B) else Color(0x0AEEF2F8)),
            1.0f to (if (dark) Color(0x9C0E131B) else Color(0x96EEF2F8)),
        )
    }

    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))) {
        Image(
            painter = painterResource(if (dark) R.drawable.ex2_cabin_dark else R.drawable.ex2_cabin_light),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().background(scrimBrush))

        Column(
            Modifier.fillMaxSize().padding(horizontal = if (isBar || isSlim) 9.dp else if (isWide) 12.dp else 10.dp, vertical = if (isBar) 8.dp else if (isCompact || isSlim) 6.dp else 9.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (isBar) {
                // Layout F (BAR): 2 linhas limpas e espaçosas com muita visibilidade da foto da cabine
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // Frio | Quente compacto
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(panelGlassBg)
                            .border(1.dp, glassBorder, RoundedCornerShape(10.dp))
                            .padding(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            Modifier
                                .height(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (!isHot && acOn) coldAccent else Color.Transparent)
                                .clickable { if (isHot || !acOn) CarRepository.setHvacTempC(if (isHot) 24 else tempC) }
                                .padding(horizontal = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            GeelyIcon(R.drawable.ic_geely_cold, if (!isHot && acOn) Color.White else T.c.ink.copy(alpha = 0.80f), 12.dp)
                            Txt("Frio", 11.sp, FontWeight.Bold, if (!isHot && acOn) Color.White else T.c.ink.copy(alpha = 0.80f))
                        }
                        Row(
                            Modifier
                                .height(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isHot && acOn) hotAccent else Color.Transparent)
                                .clickable { if (!isHot || !acOn) CarRepository.setHvacTempC(if (!isHot) 25 else tempC) }
                                .padding(horizontal = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            GeelyIcon(R.drawable.ic_geely_hot, if (isHot && acOn) Color.White else T.c.ink.copy(alpha = 0.80f), 12.dp)
                            Txt("Quente", 11.sp, FontWeight.Bold, if (isHot && acOn) Color.White else T.c.ink.copy(alpha = 0.80f))
                        }
                    }

                    // Temperatura [− OFF/22° +]
                    Row(
                        Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(panelGlassBg)
                            .border(1.dp, glassBorder, RoundedCornerShape(10.dp))
                            .padding(horizontal = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        StepGlassBtn("−", Modifier.size(30.dp), bg = tileGlassBg) {
                            if (!acOn) CarRepository.setHvacTempC(24) else CarRepository.setHvacTempC((tempC - 1).coerceAtLeast(17))
                        }
                        Num(if (acOn) "${tempC}°" else "OFF", 19.sp, if (acOn) tempAccent else T.c.muted, FontWeight.Bold)
                        StepGlassBtn("+", Modifier.size(30.dp), bg = tileGlassBg) {
                            if (!acOn) CarRepository.setHvacTempC(25) else CarRepository.setHvacTempC((tempC + 1).coerceAtMost(32))
                        }
                    }

                    // Ventilador [− 🌀 0 +]
                    Row(
                        Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(panelGlassBg)
                            .border(1.dp, glassBorder, RoundedCornerShape(10.dp))
                            .padding(horizontal = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        StepGlassBtn("−", Modifier.size(30.dp), bg = tileGlassBg) {
                            if (fan <= 1) CarRepository.setAcPower(false) else CarRepository.setHvacFanSpeed(fan - 1)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            GeelyIcon(R.drawable.ic_geely_fan, T.c.ink, 14.dp)
                            Num(if (acOn) fan.toString() else "0", 19.sp, if (acOn) T.c.ink else T.c.muted, FontWeight.Bold)
                        }
                        StepGlassBtn("+", Modifier.size(30.dp), bg = tileGlassBg) {
                            CarRepository.setHvacFanSpeed((fan + 1).coerceAtMost(8))
                        }
                    }

                    if (showReturnToCharge) {
                        Box(
                            Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(T.c.batt)
                                .clickable(onClick = onReturnToCharge)
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Txt("⚡", 13.sp, FontWeight.Bold, Color.White)
                        }
                    }

                    Box(
                        Modifier
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(tileGlassBg)
                            .border(1.dp, glassBorder, RoundedCornerShape(10.dp))
                            .clickable { DashSystemController.launchClimateApp(ctx) }
                            .padding(horizontal = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Txt("App ↗", 11.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                    }
                }
            } else {
            // Linha 1: [Frio | Quente]  ...  [⚡ Carga] [App Clima ↗]
            val topBtnH = if (isSlim) 24.dp else 28.dp
            val topPillH = if (isSlim) 27.dp else 32.dp
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(panelGlassBg)
                        .border(1.dp, glassBorder, RoundedCornerShape(9.dp))
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        Modifier
                            .height(topBtnH)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (!isHot && acOn) coldAccent else Color.Transparent)
                            .clickable { if (isHot || !acOn) CarRepository.setHvacTempC(if (isHot) 24 else tempC) }
                            .padding(horizontal = if (isCompact || isSlim) 8.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        GeelyIcon(R.drawable.ic_geely_cold, if (!isHot && acOn) Color.White else T.c.ink.copy(alpha = 0.78f), 12.dp)
                        Txt("Frio", if (isSlim) 11.sp else 12.sp, FontWeight.Bold, if (!isHot && acOn) Color.White else T.c.ink.copy(alpha = 0.78f))
                    }
                    Row(
                        Modifier
                            .height(topBtnH)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (isHot && acOn) hotAccent else Color.Transparent)
                            .clickable { if (!isHot || !acOn) CarRepository.setHvacTempC(if (!isHot) 25 else tempC) }
                            .padding(horizontal = if (isCompact || isSlim) 8.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        GeelyIcon(R.drawable.ic_geely_hot, if (isHot && acOn) Color.White else T.c.ink.copy(alpha = 0.78f), 12.dp)
                        Txt("Quente", if (isSlim) 11.sp else 12.sp, FontWeight.Bold, if (isHot && acOn) Color.White else T.c.ink.copy(alpha = 0.78f))
                    }
                }

                Spacer(Modifier.weight(1f))

                if (showReturnToCharge) {
                    Box(
                        Modifier
                            .height(topPillH)
                            .clip(RoundedCornerShape(8.dp))
                            .background(T.c.batt)
                            .clickable(onClick = onReturnToCharge)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Txt("⚡ Carga", 11.sp, FontWeight.Bold, Color.White, maxLines = 1)
                    }
                }

                Row(
                    Modifier
                        .height(topPillH)
                        .clip(RoundedCornerShape(8.dp))
                        .background(tileGlassBg)
                        .border(1.dp, glassBorder, RoundedCornerShape(8.dp))
                        .clickable { DashSystemController.launchClimateApp(ctx) }
                        .padding(horizontal = if (isCompact || isSlim) 8.dp else 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Txt(if (isCompact) "App ↗" else "App Clima ↗", if (isSlim) 10.5.sp else 11.5.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                }
            }

            // Linha 2: Painéis translúcidos laterais (+ / − Temperatura e Ventilador) + cabine visível no centro
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (mode == ClimateSizeMode.WIDE) 68.dp else if (isSlim) 8.dp else if (isCompact) 8.dp else 22.dp),
            ) {
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(panelGlassBg)
                        .border(1.dp, glassBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = if (isCompact || isSlim) 8.dp else 11.dp, vertical = if (isSlim) 5.dp else if (isCompact) 7.dp else 9.dp),
                    verticalArrangement = Arrangement.spacedBy(if (isSlim) 4.dp else if (isCompact) 5.dp else 7.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Num(if (acOn) "${tempC}°" else "OFF", numSp, if (acOn) tempAccent else T.c.muted, FontWeight.Bold)
                            Txt(if (isHot) "Quente · 25–32°" else "Frio · 17–24°", if (isSlim) 9.sp else 10.sp, FontWeight.SemiBold, T.c.ink.copy(alpha = 0.80f), maxLines = 1)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            StepGlassBtn("−", Modifier.size(stepW, stepH), bg = tileGlassBg, border = glassBorder) {
                                CarRepository.setHvacTempC((tempC - 1).coerceAtLeast(modeMin))
                            }
                            StepGlassBtn("+", Modifier.size(stepW, stepH), bg = tileGlassBg, border = glassBorder) {
                                CarRepository.setHvacTempC((tempC + 1).coerceAtMost(modeMax))
                            }
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth().height(if (isSlim) 10.dp else if (isCompact) 14.dp else 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (idx in 0..7) {
                            val sel = acOn && idx == stepIdx
                            val filled = acOn && idx <= stepIdx
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(if (sel) (if (isSlim) 9.dp else 12.dp) else (if (isSlim) 6.dp else 8.dp))
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(
                                        when {
                                            sel -> segColors[idx]
                                            filled -> segColors[idx].copy(alpha = 0.72f)
                                            else -> if (dark) Color(0x36FFFFFF) else Color(0x280F172A)
                                        }
                                    )
                                    .then(if (sel) Modifier.border(1.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(3.dp)) else Modifier)
                                    .clickable { CarRepository.setHvacTempC(modeMin + idx) },
                            )
                        }
                    }
                }

                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(panelGlassBg)
                        .border(1.dp, glassBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = if (isCompact || isSlim) 8.dp else 11.dp, vertical = if (isSlim) 5.dp else if (isCompact) 7.dp else 9.dp),
                    verticalArrangement = Arrangement.spacedBy(if (isSlim) 4.dp else if (isCompact) 5.dp else 7.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                GeelyIcon(R.drawable.ic_geely_fan, T.c.ink, if (isSlim) 14.dp else if (isCompact) 16.dp else 20.dp)
                                Num(fan.toString(), numSp, T.c.ink, FontWeight.Bold)
                            }
                            Txt(if (fan == 0) "Desligado" else "Ventilador $fan/8", if (isSlim) 9.sp else 10.sp, FontWeight.SemiBold, T.c.ink.copy(alpha = 0.80f), maxLines = 1)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            StepGlassBtn("−", Modifier.size(stepW, stepH), bg = tileGlassBg, border = glassBorder) {
                                CarRepository.setHvacFanSpeed((fan - 1).coerceAtLeast(0))
                            }
                            StepGlassBtn("+", Modifier.size(stepW, stepH), bg = tileGlassBg, border = glassBorder) {
                                CarRepository.setHvacFanSpeed((fan + 1).coerceAtMost(8))
                            }
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth().height(if (isSlim) 10.dp else if (isCompact) 14.dp else 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (lv in 1..8) {
                            val on = acOn && lv <= fan
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(if (isSlim) 6.dp else 8.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(if (on) T.c.blue else if (dark) Color(0x36FFFFFF) else Color(0x280F172A))
                                    .clickable { CarRepository.setHvacFanSpeed(lv) },
                            )
                        }
                    }
                }
            }
            }

            // Linha 3: Barra inferior idêntica ao app de climatização original da Geely (4 grupos, 10 botões, sem AUTO)
            // Grupo 1: [Rosto | Pés | Para-brisa]
            // Grupo 2: [Recirculação | Power | A/C]
            // Grupo 3: [Desemb. Diant. | Desemb. Tras.]
            // Grupo 4: [Refrig. Rápida | Aquec. Rápido]
            val group1: @Composable (Modifier) -> Unit = { mod ->
                ClimatePillGroup(tileGlassBg, glassBorder, barH, mod) {
                    ClimateIconBtn(R.drawable.ic_geely_blow_head, blowFace, iconSz, T.c.blue, Modifier.weight(1f)) {
                        CarRepository.toggleHvacBlowFace()
                    }
                    ClimateIconBtn(R.drawable.ic_geely_blow_footer, blowFeet, iconSz, T.c.blue, Modifier.weight(1f)) {
                        CarRepository.toggleHvacBlowFeet()
                    }
                    ClimateIconBtn(R.drawable.ic_geely_blow_window, blowWindow, iconSz, T.c.blue, Modifier.weight(1f)) {
                        CarRepository.toggleHvacBlowWindow()
                    }
                }
            }
            val group2: @Composable (Modifier) -> Unit = { mod ->
                ClimatePillGroup(tileGlassBg, glassBorder, barH, mod) {
                    ClimateIconBtn(
                        if (recircIn) R.drawable.ic_geely_recirc_in else R.drawable.ic_geely_recirc_out,
                        recircIn,
                        iconSz,
                        T.c.blue,
                        Modifier.weight(1f),
                    ) { CarRepository.toggleHvacRecirc() }
                    ClimateIconBtn(R.drawable.ic_geely_ac_power, acOn, iconSz, T.c.blue, Modifier.weight(1f)) {
                        CarRepository.setAcPower(!acOn)
                    }
                    ClimateTextBtn("A/C", acCompOn, T.c.blue, Modifier.weight(1f), fontSp = if (isSlim) 10.5.sp else if (isCompact) 12.5.sp else 13.5.sp) {
                        CarRepository.toggleHvacAcCompressor()
                    }
                }
            }
            val group3: @Composable (Modifier) -> Unit = { mod ->
                ClimatePillGroup(tileGlassBg, glassBorder, barH, mod) {
                    ClimateIconBtn(R.drawable.ic_geely_defrost_front, defFront, iconSz, hotAccent, Modifier.weight(1f)) {
                        CarRepository.toggleHvacDefrostFront()
                    }
                    ClimateIconBtn(R.drawable.ic_geely_defrost_rear, defRear, iconSz, hotAccent, Modifier.weight(1f)) {
                        CarRepository.toggleHvacDefrostRear()
                    }
                }
            }
            val group4: @Composable (Modifier) -> Unit = { mod ->
                ClimatePillGroup(tileGlassBg, glassBorder, barH, mod) {
                    ClimateTextBtn(
                        label = when (mode) {
                            ClimateSizeMode.WIDE -> "Refrig. Rápida"
                            ClimateSizeMode.BAR -> "Frio Máx"
                            ClimateSizeMode.SLIM -> "Frio\nMáx"
                            else -> "Refrig.\nRápida"
                        },
                        active = maxCool,
                        activeColor = coldAccent,
                        modifier = Modifier.weight(1f),
                        fontSp = when (mode) {
                            ClimateSizeMode.WIDE -> 11.5.sp
                            ClimateSizeMode.BAR -> 9.8.sp
                            ClimateSizeMode.SLIM -> 9.sp
                            else -> 10.sp
                        },
                        maxLines = if (mode == ClimateSizeMode.WIDE || mode == ClimateSizeMode.BAR) 1 else 2,
                    ) { CarRepository.toggleHvacQuickCool() }
                    ClimateTextBtn(
                        label = when (mode) {
                            ClimateSizeMode.WIDE -> "Aquec. Rápido"
                            ClimateSizeMode.BAR -> "Calor Máx"
                            ClimateSizeMode.SLIM -> "Calor\nMáx"
                            else -> "Aquec.\nRápido"
                        },
                        active = quickHeat,
                        activeColor = hotAccent,
                        modifier = Modifier.weight(1f),
                        fontSp = when (mode) {
                            ClimateSizeMode.WIDE -> 11.5.sp
                            ClimateSizeMode.BAR -> 9.8.sp
                            ClimateSizeMode.SLIM -> 9.sp
                            else -> 10.sp
                        },
                        maxLines = if (mode == ClimateSizeMode.WIDE || mode == ClimateSizeMode.BAR) 1 else 2,
                    ) { CarRepository.toggleHvacQuickHeat() }
                }
            }

            if (isCompact) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        group1(Modifier.weight(1f))
                        group2(Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        group3(Modifier.weight(0.82f))
                        group4(Modifier.weight(1.18f))
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (isSlim || isBar) 4.dp else 6.dp)) {
                    group1(Modifier.weight(3f))
                    group2(Modifier.weight(3f))
                    group3(Modifier.weight(2f))
                    group4(Modifier.weight(if (isWide) 3.2f else 2.8f))
                }
            }
        }
    }
}

@Composable
private fun ClimatePillGroup(
    glassBg: Color,
    glassBorder: Color,
    height: Dp,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .height(height)
            .clip(shape)
            .background(glassBg)
            .border(1.dp, glassBorder, shape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun ClimateIconBtn(
    @DrawableRes iconRes: Int,
    active: Boolean,
    iconSize: Dp,
    activeColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) activeColor else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        GeelyIcon(iconRes, if (active) Color.White else T.c.ink, iconSize)
    }
}

@Composable
private fun ClimateTextBtn(
    label: String,
    active: Boolean,
    activeColor: Color,
    modifier: Modifier = Modifier,
    fontSp: androidx.compose.ui.unit.TextUnit = 12.sp,
    maxLines: Int = 1,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) activeColor else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (label == "A/C") {
            Txt(
                text = label,
                size = fontSp,
                weight = FontWeight.Bold,
                color = if (active) Color.White else T.c.ink,
                maxLines = maxLines,
                align = TextAlign.Center,
                lineHeight = fontSp * 1.15f,
                family = Barlow,
            )
        } else {
            Txt(
                text = label,
                size = fontSp,
                weight = FontWeight.Bold,
                color = if (active) Color.White else T.c.ink,
                maxLines = maxLines,
                align = TextAlign.Center,
                lineHeight = fontSp * 1.15f,
            )
        }
    }
}

@Composable
private fun StepGlassBtn(
    label: String,
    modifier: Modifier = Modifier,
    bg: Color = T.c.card2,
    border: Color? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(11.dp)
    Box(
        modifier
            .clip(shape)
            .background(bg)
            .then(if (border != null) Modifier.border(1.dp, border, shape) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Txt(label, 24.sp, FontWeight.Bold, T.c.ink)
    }
}

// ============================================================================
// 3B. CONTEÚDO DE CARREGAMENTO AO VIVO
// ============================================================================

@Composable
private fun LiveChargingContent(
    car: CarState,
    ctrl: ChargeControlState,
    dbSnap: DashDbSnapshot,
    compact: Boolean,
    onShowClimate: () -> Unit,
    onPickStation: () -> Unit,
) {
    val activeCharge = dbSnap.activeCharge
    val isDc = car.plug == Plug.DC || activeCharge?.type == "DC" || (car.chargePowerKw ?: 0f) > 11.5f
    val socNow = (car.soc ?: activeCharge?.soc1 ?: 0f).coerceIn(0f, 100f)
    val socStart = (activeCharge?.soc0 ?: socNow).coerceIn(0f, socNow.coerceAtLeast(0f))
    val limitPct = ctrl.effectiveLimitPct(car)
    val kwNow = (car.chargePowerKw ?: 0f).coerceAtLeast(0f)

    val kwhBySoc = ((socNow - socStart).coerceAtLeast(0f) / 100.0 * Energy.CAPACITY_KWH)
    val liveKwh = maxOf(activeCharge?.kwh ?: 0.0, kwhBySoc)
    val liveCostBrl = activeCharge?.paid ?: (liveKwh * dbSnap.activeChargeUnitPrice + dbSnap.activeChargeFee)

    val elapsedMin = activeCharge?.let { ((System.currentTimeMillis() - it.startMs) / 60_000L).coerceAtLeast(0L) } ?: 0L
    val elapsedTxt = if (elapsedMin < 60) "$elapsedMin min" else "${elapsedMin / 60}h ${(elapsedMin % 60).toString().padStart(2, '0')}m"
    val remNeedKwh = ((limitPct - socNow).coerceAtLeast(0f) / 100f * Energy.CAPACITY_KWH)
    val remMin = car.chargeEtaMin?.toInt()?.takeIf { it > 0 }
        ?: if (kwNow > 0.3f) (remNeedKwh / kwNow * 60f).toInt() else 0
    val finishClockTxt = if (remMin > 0) {
        val finishMs = System.currentTimeMillis() + remMin * 60_000L
        "Termina às ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(finishMs))}"
    } else null

    Column(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(14.dp))
            .background(if (T.c.dark) Color(0xFF101C18) else Color(0xFFEAF7EF))
            .border(1.2.dp, T.c.batt.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Pill(if (isDc) "DC" else "AC", if (isDc) PillKind.DC else PillKind.BLUE)
            Num("${n1(kwNow)} kW", 16.sp, T.c.batt, FontWeight.Bold)
            Txt(
                if (finishClockTxt != null) "· $finishClockTxt" else "· $elapsedTxt",
                11.5.sp,
                FontWeight.SemiBold,
                if (finishClockTxt != null) T.c.ink else T.c.muted,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            Box(
                softTile(radius = 8.dp)
                    .height(29.dp)
                    .clickable(onClick = onShowClimate)
                    .padding(horizontal = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Txt("❄ Clima", 11.5.sp, FontWeight.Bold, T.c.ink)
            }
            Box(
                Modifier
                    .height(29.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(T.c.miss.copy(alpha = 0.20f))
                    .clickable { CarRepository.stopCharging("dash_live_card") }
                    .padding(horizontal = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Txt("Parar", 11.5.sp, FontWeight.Bold, T.c.miss)
            }
        }

        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(
                Modifier
                    .weight(0.57f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp))
                    .background(T.c.card2.copy(alpha = if (T.c.dark) 0.7f else 0.9f))
                    .padding(horizontal = 9.dp, vertical = 7.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Txt("Potência (${n0(socStart)}%→100%)", 10.5.sp, FontWeight.SemiBold, T.c.muted)
                    Txt("Lim $limitPct%", 10.5.sp, FontWeight.Bold, T.c.batt)
                }
                Spacer(Modifier.height(4.dp))
                LiveChargePowerChart(
                    samples = dbSnap.activeChargeSamples,
                    socStart = socStart,
                    socNow = socNow,
                    kwNow = kwNow,
                    limitPct = limitPct,
                    isDc = isDc,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            }

            Column(
                Modifier.weight(0.43f).fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(T.c.batt.copy(alpha = 0.16f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Txt("VALOR AO VIVO", 9.5.sp, FontWeight.Bold, T.c.batt)
                    Num(money(liveCostBrl), if (compact) 23.sp else 27.sp, T.c.batt, FontWeight.Bold)
                    Txt("+${n2(liveKwh)} kWh", 11.sp, FontWeight.SemiBold, T.c.ink)
                }

                Row(
                    softTile(radius = 10.dp)
                        .fillMaxWidth()
                        .height(34.dp)
                        .clickable(enabled = activeCharge != null, onClick = onPickStation)
                        .padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Txt(dbSnap.activeChargeStationName, 11.sp, FontWeight.SemiBold, T.c.ink, maxLines = 1, modifier = Modifier.weight(1f))
                    Txt("Trocar", 11.sp, FontWeight.Bold, T.c.blue)
                }
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Txt("Limite:", 11.sp, FontWeight.SemiBold, T.c.muted)
            listOf(80, 85, 90, 95, 100).forEach { pct ->
                val on = ctrl.limitPct == pct
                Box(
                    softTile(active = on, activeColor = T.c.batt, radius = 8.dp)
                        .weight(1f)
                        .height(29.dp)
                        .clickable { CarRepository.setChargeLimit(pct) },
                    contentAlignment = Alignment.Center,
                ) {
                    Txt("$pct%", 11.5.sp, FontWeight.Bold, if (on) Color.White else T.c.ink, family = Barlow)
                }
            }
        }
    }
}

@Composable
private fun LiveChargePowerChart(
    samples: List<ChargeSample>,
    socStart: Float,
    socNow: Float,
    kwNow: Float,
    limitPct: Int,
    isDc: Boolean,
    modifier: Modifier = Modifier,
) {
    val lineColor = if (isDc) T.c.e4 else T.c.batt
    val gridColor = T.c.line.copy(alpha = 0.4f)
    val limitColor = T.c.blue.copy(alpha = 0.85f)
    val minSoc = socStart.coerceIn(0f, 95f)
    val spanSoc = (100f - minSoc).coerceAtLeast(5f)

    val pts = remember(samples, socStart, socNow, kwNow) {
        val list = mutableListOf<Pair<Float, Float>>()
        samples.forEach { s ->
            val p = s.powerKw
            val sc = s.soc
            if (p != null && sc != null && p >= 0f) {
                list += sc.coerceIn(minSoc, 100f) to p
            }
        }
        if (list.isEmpty() && kwNow > 0f) list += minSoc to kwNow
        if (kwNow > 0f) list += socNow.coerceIn(minSoc, 100f) to kwNow
        list.sortedBy { it.first }
    }
    val maxKw = maxOf(
        if (isDc) 40f else 8f,
        (pts.maxOfOrNull { it.second } ?: kwNow) * 1.25f,
    )

    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val w = size.width
            val h = size.height
            for (i in 1..3) {
                val y = h * i / 4f
                drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
            }
            if (limitPct in (minSoc.toInt() + 1)..99) {
                val lx = ((limitPct - minSoc) / spanSoc).coerceIn(0f, 1f) * w
                drawLine(
                    color = limitColor,
                    start = Offset(lx, 0f),
                    end = Offset(lx, h),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f)),
                )
            }
            if (pts.isNotEmpty()) {
                val linePath = Path()
                val fillPath = Path()
                pts.forEachIndexed { idx, (sc, kw) ->
                    val x = ((sc - minSoc) / spanSoc).coerceIn(0f, 1f) * w
                    val y = h - (kw / maxKw).coerceIn(0f, 1f) * (h - 6.dp.toPx()) - 3.dp.toPx()
                    if (idx == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, h)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                }
                val last = pts.last()
                val lastX = ((last.first - minSoc) / spanSoc).coerceIn(0f, 1f) * w
                val lastY = h - (last.second / maxKw).coerceIn(0f, 1f) * (h - 6.dp.toPx()) - 3.dp.toPx()
                fillPath.lineTo(lastX, h)
                fillPath.close()

                drawPath(fillPath, Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.34f), lineColor.copy(alpha = 0.02f))))
                drawPath(linePath, lineColor, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
                drawCircle(lineColor.copy(alpha = 0.28f), radius = 7.dp.toPx(), center = Offset(lastX, lastY))
                drawCircle(lineColor, radius = 3.5.dp.toPx(), center = Offset(lastX, lastY))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Txt("${n0(minSoc)}%", 9.5.sp, FontWeight.SemiBold, T.c.muted)
            val mid = ((minSoc + 100f) / 2f).roundToInt()
            Txt("$mid%", 9.5.sp, color = T.c.muted)
            Txt("100%", 9.5.sp, FontWeight.SemiBold, T.c.muted)
        }
    }
}

// ============================================================================
// 4. MÍDIA, VOLUME + CARPLAY & ANDROID AUTO (Nunca recompõe em ticks do carro!)
// ============================================================================

@Composable
private fun MediaAppsContent(compact: Boolean) {
    val ctx = LocalContext.current
    val vol by DashSystemController.volume.collectAsState()
    val media by DashSystemController.media.collectAsState()
    var barWidthPx by remember { mutableStateOf(1f) }

    val stepSz = if (compact) 42.dp else 46.dp
    val playH = if (compact) 42.dp else 46.dp

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(T.c.card2.copy(alpha = if (T.c.dark) 0.72f else 0.92f))
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            val frac = (vol.current.toFloat() / vol.max.coerceAtLeast(1)).coerceIn(0f, 1f)

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GeelyIcon(R.drawable.ic_geely_volume, T.c.ink, 21.dp)
                Num(vol.current.toString(), 24.sp, T.c.ink, FontWeight.Bold, Modifier.width(30.dp))

                if (!compact) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(28.dp)
                            .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                            .pointerInput(vol.max) {
                                detectTapGestures { pos ->
                                    DashSystemController.setVolume((pos.x / barWidthPx * vol.max).roundToInt())
                                }
                            }
                            .pointerInput(vol.max) {
                                detectHorizontalDragGestures { change, _ ->
                                    change.consume()
                                    DashSystemController.setVolume((change.position.x / barWidthPx * vol.max).roundToInt())
                                }
                            },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Box(Modifier.fillMaxWidth().height(11.dp).clip(RoundedCornerShape(6.dp)).background(T.c.track)) {
                            Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(T.c.blue))
                        }
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StepGlassBtn("−", Modifier.size(stepSz, stepSz), bg = T.c.track) { DashSystemController.stepVolume(-1) }
                    StepGlassBtn("+", Modifier.size(stepSz, stepSz), bg = T.c.track) { DashSystemController.stepVolume(+1) }
                }

                Row(
                    Modifier
                        .height(stepSz)
                        .clip(RoundedCornerShape(11.dp))
                        .background(T.c.track)
                        .clickable { DashSystemController.launchFmRadio(ctx) }
                        .padding(horizontal = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GeelyIcon(R.drawable.ic_geely_radio_fm, T.c.ink, 21.dp)
                    Txt("FM", 14.sp, FontWeight.Bold, T.c.ink)
                }
            }

            if (compact) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                        .pointerInput(vol.max) {
                            detectTapGestures { pos ->
                                DashSystemController.setVolume((pos.x / barWidthPx * vol.max).roundToInt())
                            }
                        }
                        .pointerInput(vol.max) {
                            detectHorizontalDragGestures { change, _ ->
                                change.consume()
                                DashSystemController.setVolume((change.position.x / barWidthPx * vol.max).roundToInt())
                            }
                        },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Box(Modifier.fillMaxWidth().height(11.dp).clip(RoundedCornerShape(6.dp)).background(T.c.track)) {
                        Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(T.c.blue))
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Txt(media.title, 15.5.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                    Txt(media.subtitle, 12.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MediaIconBtn(R.drawable.ic_geely_media_prev, primary = false, stepSz, playH) { DashSystemController.mediaPrev() }
                    MediaIconBtn(
                        if (media.isPlaying) R.drawable.ic_geely_media_pause else R.drawable.ic_geely_media_play,
                        primary = true,
                        stepSz + 4.dp,
                        playH,
                    ) { DashSystemController.mediaPlayPause() }
                    MediaIconBtn(R.drawable.ic_geely_media_next, primary = false, stepSz, playH) { DashSystemController.mediaNext() }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().height(if (compact) 76.dp else 78.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            val onlyCarPlay = media.carPlayActive && !media.androidAutoActive
            val onlyAndroidAuto = media.androidAutoActive && !media.carPlayActive
            when {
                onlyCarPlay -> {
                    AppConnectTile(
                        label = "Apple CarPlay",
                        subtitle = "Conectado · Toque para abrir",
                        iconRes = R.drawable.ic_geely_carplay,
                        iconSize = 30.dp,
                        vertical = false,
                        connected = true,
                        expanded = true,
                        onClick = { DashSystemController.launchCarPlay(ctx) },
                        modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                    )
                }
                onlyAndroidAuto -> {
                    AppConnectTile(
                        label = "Android Auto",
                        subtitle = "Conectado · Toque para abrir",
                        iconRes = R.drawable.ic_geely_android_auto,
                        iconSize = 28.dp,
                        vertical = false,
                        connected = true,
                        expanded = true,
                        onClick = { DashSystemController.launchAndroidAuto(ctx) },
                        modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                    )
                }
                else -> {
                    AppConnectTile(
                        label = if (compact) "CarPlay" else "Apple CarPlay",
                        iconRes = R.drawable.ic_geely_carplay,
                        iconSize = if (compact) 28.dp else 30.dp,
                        vertical = compact,
                        connected = media.carPlayActive,
                        onClick = { DashSystemController.launchCarPlay(ctx) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    AppConnectTile(
                        label = "Android Auto",
                        iconRes = R.drawable.ic_geely_android_auto,
                        iconSize = if (compact) 26.dp else 28.dp,
                        vertical = compact,
                        connected = media.androidAutoActive,
                        onClick = { DashSystemController.launchAndroidAuto(ctx) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaIconBtn(@DrawableRes iconRes: Int, primary: Boolean, w: Dp, h: Dp, onClick: () -> Unit) {
    Box(
        Modifier
            .size(w, h)
            .clip(RoundedCornerShape(11.dp))
            .background(if (primary) T.c.blue else T.c.track)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        GeelyIcon(iconRes, if (primary) Color.White else T.c.ink, 20.dp)
    }
}

@Composable
private fun AppConnectTile(
    label: String,
    @DrawableRes iconRes: Int,
    iconSize: Dp,
    vertical: Boolean,
    connected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    expanded: Boolean = false,
) {
    val bg = if (connected) T.c.batt.copy(alpha = if (T.c.dark) 0.22f else 0.16f) else T.c.card2
    val borderMod = if (connected) {
        Modifier.border(1.2.dp, T.c.batt.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
    } else {
        Modifier
    }
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .then(borderMod)
            .clickable(onClick = onClick)
            .padding(horizontal = if (expanded) 16.dp else 10.dp),
    ) {
        if (connected && !expanded) {
            Box(Modifier.align(Alignment.TopEnd).padding(top = 8.dp).size(8.dp).clip(CircleShape).background(T.c.batt))
        }
        when {
            expanded -> {
                Row(
                    Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(T.c.batt.copy(alpha = 0.20f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        GeelyIcon(iconRes, T.c.batt, iconSize)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Txt(label, 16.sp, FontWeight.Bold, T.c.ink, maxLines = 1, family = GeelyFont)
                            Box(Modifier.size(8.dp).clip(CircleShape).background(T.c.batt))
                        }
                        if (subtitle != null) {
                            Txt(subtitle, 12.sp, FontWeight.SemiBold, T.c.batt, maxLines = 1)
                        }
                    }
                    Txt("›", 24.sp, FontWeight.Bold, T.c.batt)
                }
            }
            vertical -> {
                Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    GeelyIcon(iconRes, if (connected) T.c.batt else T.c.ink, iconSize)
                    Spacer(Modifier.height(5.dp))
                    Txt(label, 13.5.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                }
            }
            else -> {
                Row(
                    Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    GeelyIcon(iconRes, if (connected) T.c.batt else T.c.ink, iconSize)
                    Spacer(Modifier.width(10.dp))
                    Txt(label, 15.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                }
            }
        }
    }
}

// ============================================================================
// 5. CONDUÇÃO + REGENERAÇÃO + 12V  &  GRADE DE ATALHOS (Isolados com CarState próprio)
// ============================================================================

@Composable
private fun DriveRegen12vRow(stacked: Boolean) {
    val car by CarRepository.state.collectAsState()
    val drv = car.driveModeSet ?: VehicleProps.DRV_MODE_ECO
    val reg = car.regenLevelInt ?: VehicleProps.REGEN_CMD_HIGH
    val v = car.battery12vV
    val low = v != null && v < 12.1f
    val statusColor = when {
        v == null -> T.c.muted
        low -> T.c.miss
        v >= 13.0f -> T.c.batt
        else -> T.c.blue
    }
    val statusTxt = when {
        v == null -> "Sem leitura"
        low -> "Tensão baixa"
        v >= 13.0f -> "Carregando"
        else -> "Normal"
    }

    val driveBox: @Composable (Modifier) -> Unit = { mod ->
        Column(
            mod
                .clip(RoundedCornerShape(13.dp))
                .background(T.c.card2.copy(alpha = if (T.c.dark) 0.72f else 0.92f))
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Txt("Condução", 11.5.sp, FontWeight.Bold, T.c.muted, Modifier.width(64.dp), maxLines = 1)
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(
                        VehicleProps.DRV_MODE_ECO to "Eco",
                        VehicleProps.DRV_MODE_COMFORT to "Conforto",
                        VehicleProps.DRV_MODE_SPORT to "Sport",
                    ).forEach { (code, lbl) ->
                        val on = drv == code
                        val actCol = when (code) {
                            VehicleProps.DRV_MODE_SPORT -> T.c.test
                            VehicleProps.DRV_MODE_ECO -> T.c.batt
                            else -> T.c.blue
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (on) actCol else T.c.track)
                                .clickable { CarRepository.setDriveMode(code) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Txt(lbl, 12.5.sp, FontWeight.Bold, if (on) Color.White else T.c.ink, maxLines = 1)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Txt("Regener.", 11.5.sp, FontWeight.Bold, T.c.muted, Modifier.width(64.dp), maxLines = 1)
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(
                        VehicleProps.REGEN_CMD_LOW to "Baixa",
                        VehicleProps.REGEN_CMD_MID to "Média",
                        VehicleProps.REGEN_CMD_HIGH to "Alta",
                    ).forEach { (code, lbl) ->
                        val on = reg == code
                        Box(
                            Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (on) T.c.blue else T.c.track)
                                .clickable { CarRepository.setRegenLevel(code) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Txt(lbl, 12.5.sp, FontWeight.Bold, if (on) Color.White else T.c.ink, maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    if (stacked) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            driveBox(Modifier.fillMaxWidth())
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(T.c.card2.copy(alpha = if (T.c.dark) 0.72f else 0.92f))
                    .padding(horizontal = 13.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Txt("Bateria 12V auxiliar", 11.5.sp, FontWeight.Bold, T.c.muted)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(statusColor))
                        Txt(statusTxt, 11.5.sp, FontWeight.Bold, statusColor)
                    }
                }
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Num(v?.let { n1(it) } ?: "--", 26.sp, T.c.ink, FontWeight.Bold)
                    Txt("V", 13.sp, FontWeight.Bold, T.c.muted, Modifier.padding(bottom = 3.dp))
                }
            }
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            driveBox(Modifier.weight(1f))
            Column(
                Modifier
                    .width(114.dp)
                    .height(93.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(T.c.card2.copy(alpha = if (T.c.dark) 0.72f else 0.92f))
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Txt("12V", 11.5.sp, FontWeight.Bold, T.c.muted)
                    Box(Modifier.size(7.dp).clip(CircleShape).background(statusColor))
                }
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Num(v?.let { n1(it) } ?: "--", 24.sp, T.c.ink, FontWeight.Bold)
                    Txt("V", 12.sp, FontWeight.Bold, T.c.muted, Modifier.padding(bottom = 3.dp))
                }
                Txt(statusTxt, 10.5.sp, FontWeight.Bold, statusColor, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ShortcutsGridContent(
    cols: Int,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    subsetIds: Set<String>? = null,
) {
    val ctx = LocalContext.current
    val car by CarRepository.state.collectAsState()
    val items = remember(subsetIds) {
        if (subsetIds == null) CORE_SHORTCUTS else CORE_SHORTCUTS.filter { it.id in subsetIds }
    }

    fun isShortcutActive(id: String): Boolean = when (id) {
        "aeb" -> car.aebOn == true
        "autohold" -> car.autoHoldOn == true
        "esc" -> car.escOn == false
        "wireless" -> car.wirelessChargeOn == true
        "windows" -> car.anyWindowOpen == true
        "hdc" -> car.hdcOn == true
        else -> false
    }

    fun triggerShortcut(id: String) {
        when (id) {
            "aeb" -> CarRepository.setAeb(!(car.aebOn ?: true))
            "autohold" -> CarRepository.setAutoHold(!(car.autoHoldOn ?: false))
            "esc" -> CarRepository.toggleEsc()
            "wireless" -> CarRepository.setWirelessCharge(!(car.wirelessChargeOn ?: false))
            "cam360" -> DashSystemController.launchCamera360(ctx)
            "windows" -> CarRepository.toggleAllWindows()
            "hdc" -> CarRepository.setHdc(!(car.hdcOn ?: false))
            "screenoff" -> DashSystemController.turnScreenOff()
        }
    }

    val gap = if (compact) 6.dp else 8.dp
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        items.chunked(cols).forEach { rowItems ->
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(gap)) {
                rowItems.forEach { sc ->
                    val active = isShortcutActive(sc.id)
                    val label = if (sc.id == "windows") {
                        if (active) "Fechar" else "Vidros"
                    } else sc.label
                    val iconRes = if (sc.id == "windows") {
                        if (active) R.drawable.ic_geely_windows_close else R.drawable.ic_geely_windows
                    } else sc.iconRes

                    val hi = if (sc.id == "esc") T.c.test else T.c.blue
                    val bg = if (active) hi.copy(alpha = 0.24f) else T.c.card2
                    val fg = if (active) hi else T.c.ink
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(if (compact) 11.dp else 13.dp))
                            .background(bg)
                            .clickable { triggerShortcut(sc.id) }
                            .padding(horizontal = 3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        GeelyIcon(iconRes, fg, if (compact) 19.dp else 23.dp)
                        Spacer(Modifier.height(if (compact) 3.dp else 6.dp))
                        Txt(label, if (compact) 10.sp else 11.5.sp, FontWeight.Bold, fg, maxLines = 1, align = TextAlign.Center)
                    }
                }
            }
        }
    }
}

// ============================================================================
// 6. PÁGINAS ENERGIA EX2 (100% em RAM — ZERO SQLite na thread de UI!)
// ============================================================================

@Composable
private fun DashSlicesPage(state: AppState, dbSnap: DashDbSnapshot, metrics: SlotMetrics = SlotMetrics()) {
    val snap = dbSnap.slicesSnap
    if (snap == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Muted("Carregando fatias...", 12.sp)
        }
        return
    }

    val short = metrics.isShort
    val narrow = metrics.isNarrow

    Column(
        Modifier.fillMaxSize().clickable { state.go(View.ChargeV) },
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = if (short) Alignment.CenterVertically else Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                if (!short) Txt("VALOR NA BATERIA AGORA", 10.5.sp, FontWeight.Bold, T.c.muted, maxLines = 1)
                Num(money(snap.totalValueBrl), if (metrics.isUltraShort) 23.sp else if (short) 26.sp else 34.sp, T.c.batt, FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.End) {
                Txt("${money(snap.activePricePerKwh)}/kWh", if (short) 11.5.sp else 13.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                Txt(
                    "${snap.activeSlices.size} fatia(s) · ${n1(snap.totalKwh)} kWh",
                    if (short) 10.sp else 11.5.sp,
                    FontWeight.Medium,
                    T.c.muted,
                    maxLines = 1,
                )
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .height(if (short) 10.dp else 15.dp)
                .clip(RoundedCornerShape(if (short) 5.dp else 8.dp))
                .background(T.c.track),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val tot = snap.totalSocPct.coerceAtLeast(1f)
            snap.activeSlices.forEach { sl ->
                val w = (sl.remainingPct / tot).coerceAtLeast(0.03f)
                Box(Modifier.weight(w).fillMaxHeight().background(Color(sl.colorArgb)))
            }
        }

        if (short && metrics.isWide && snap.activeSlices.size >= 2) {
            // Slot baixo e largo: exibe as 2 principais fatias lado a lado sem apertar verticalmente
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                snap.activeSlices.take(2).forEachIndexed { idx, sl ->
                    Row(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(T.c.card2.copy(alpha = if (T.c.dark) 0.68f else 0.92f))
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(Color(sl.colorArgb)))
                        Txt(
                            if (idx == 0) "${sl.label} (em uso)" else sl.label,
                            11.sp,
                            FontWeight.Bold,
                            T.c.ink,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        Txt("${n0(sl.remainingPct)}%", 10.5.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
                        Txt(money(sl.remainingValueBrl), 11.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                    }
                }
            }
        } else if (short) {
            // Slot baixo e estreito (Layouts D/E/F): 1 linha nítida da fatia ativa + contador das demais
            val active = snap.activeSlices.firstOrNull()
            if (active != null) {
                val extra = (snap.activeSlices.size - 1).coerceAtLeast(0)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(T.c.card2.copy(alpha = if (T.c.dark) 0.68f else 0.92f))
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(Color(active.colorArgb)))
                    Txt(
                        active.label,
                        11.5.sp,
                        FontWeight.Bold,
                        T.c.ink,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    Txt("${n0(active.remainingPct)}%", 10.5.sp, FontWeight.SemiBold, T.c.muted, maxLines = 1)
                    Txt(money(active.remainingValueBrl), 11.5.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                    if (extra > 0) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(T.c.blue.copy(alpha = 0.16f))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        ) {
                            Txt("+$extra", 9.5.sp, FontWeight.Bold, T.c.blue, maxLines = 1)
                        }
                    }
                }
            }
        } else {
            // Slot alto (Layouts A/B/C): até 3 fatias com tipografia adaptada à largura
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                snap.activeSlices.take(3).forEachIndexed { idx, sl ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(T.c.card2.copy(alpha = if (T.c.dark) 0.68f else 0.92f))
                            .padding(horizontal = if (narrow) 9.dp else 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(Color(sl.colorArgb)))
                        Txt(
                            if (idx == 0 && !narrow) "${sl.label} (em uso)" else sl.label,
                            if (narrow) 11.5.sp else 12.5.sp,
                            FontWeight.Bold,
                            T.c.ink,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        Txt(
                            if (narrow) "${n0(sl.remainingPct)}%" else "${n0(sl.remainingPct)}% · ${n1(sl.remainingKwh)} kWh",
                            if (narrow) 10.5.sp else 11.5.sp,
                            FontWeight.Medium,
                            T.c.muted,
                            maxLines = 1,
                        )
                        Txt(money(sl.remainingValueBrl), if (narrow) 11.5.sp else 12.5.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun DashConsumptionPage(state: AppState, dbSnap: DashDbSnapshot, metrics: SlotMetrics = SlotMetrics()) {
    val trips = dbSnap.recentTrips
    if (trips.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Muted("Nenhuma viagem registrada ainda.", if (metrics.isShort) 11.5.sp else 13.sp)
        }
        return
    }

    if (metrics.isShort && metrics.isWide) {
        // Slot baixo e largo: 3 mini-cards lado a lado — todas as 3 viagens 100% legíveis!
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            trips.take(3).forEach { t ->
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(11.dp))
                        .background(T.c.card2.copy(alpha = if (T.c.dark) 0.68f else 0.92f))
                        .clickable { state.go(View.Trips) }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Txt(t.title, 11.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                    Column {
                        Num(t.consLabel, 17.sp, T.c.blue, FontWeight.Bold)
                        Txt(t.whLabel, 9.5.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
                    }
                    Txt(t.subtitle, 10.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
                }
            }
        }
        return
    }

    // Slot baixo e estreito: mostra as 2 viagens mais recentes com folga real; slot alto: 3 viagens completas
    val maxRows = if (metrics.isShort) 2 else 3
    val tight = metrics.isUltraShort
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (metrics.isShort) 5.dp else 7.dp)) {
        trips.take(maxRows).forEach { t ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(T.c.card2.copy(alpha = if (T.c.dark) 0.68f else 0.92f))
                    .clickable { state.go(View.Trips) }
                    .padding(horizontal = if (metrics.isNarrow) 9.dp else 12.dp, vertical = if (tight) 3.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                    Txt(t.title, if (tight) 11.5.sp else if (metrics.isCompact) 12.sp else 13.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                    Txt(t.subtitle, if (tight) 10.sp else if (metrics.isCompact) 10.5.sp else 11.5.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.Center) {
                    Num(t.consLabel, if (tight) 13.5.sp else if (metrics.isCompact) 14.5.sp else 15.5.sp, T.c.blue, FontWeight.Bold)
                    Txt(t.whLabel, if (tight) 9.5.sp else 10.5.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun DashChargesPage(state: AppState, dbSnap: DashDbSnapshot, metrics: SlotMetrics = SlotMetrics()) {
    val charges = dbSnap.recentCharges
    val short = metrics.isShort
    val tight = metrics.isUltraShort

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (short) 4.dp else 7.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(
                if (metrics.isNarrow && short) "30d: ${n1(dbSnap.monthChargeKwh)} kWh" else "Últimos 30 dias: ${n1(dbSnap.monthChargeKwh)} kWh",
                if (short) 10.5.sp else 12.sp,
                FontWeight.SemiBold,
                T.c.muted,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Txt(money(dbSnap.monthChargeCost), if (short) 12.sp else 13.5.sp, FontWeight.Bold, T.c.batt, maxLines = 1)
        }

        if (charges.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Muted("Nenhuma recarga registrada ainda.", if (short) 11.5.sp else 13.sp)
            }
        } else if (short && metrics.isWide) {
            // Slot baixo e largo: até 3 recargas lado a lado
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                charges.take(3).forEach { c ->
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(10.dp))
                            .background(T.c.card2.copy(alpha = if (T.c.dark) 0.68f else 0.92f))
                            .clickable { state.go(View.ChargeDetail(c.id)) }
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background((if (c.type == "DC") T.c.test else T.c.blue).copy(alpha = 0.18f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Txt(c.type, 9.5.sp, FontWeight.Bold, if (c.type == "DC") T.c.test else T.c.blue, maxLines = 1)
                            }
                            Txt(c.costLabel, 12.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                        }
                        Column {
                            Txt(c.title, 11.5.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                            Txt(c.subtitle, 10.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
                        }
                    }
                }
            }
        } else {
            val maxRows = if (short) 2 else 3
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (short) 4.dp else 7.dp)) {
                charges.take(maxRows).forEach { c ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(T.c.card2.copy(alpha = if (T.c.dark) 0.68f else 0.92f))
                            .clickable { state.go(View.ChargeDetail(c.id)) }
                            .padding(horizontal = if (metrics.isNarrow) 8.dp else 11.dp, vertical = if (tight) 3.dp else 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        if (short) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background((if (c.type == "DC") T.c.test else T.c.blue).copy(alpha = 0.18f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp),
                            ) {
                                Txt(c.type, 9.5.sp, FontWeight.Bold, if (c.type == "DC") T.c.test else T.c.blue, maxLines = 1)
                            }
                        } else {
                            Pill(c.type, if (c.type == "DC") PillKind.DC else PillKind.BLUE)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                            Txt(c.title, if (tight) 11.sp else if (short) 11.5.sp else 12.5.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                            Txt(c.subtitle, if (tight) 9.5.sp else if (short) 10.sp else 11.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
                        }
                        Txt(c.costLabel, if (tight) 11.5.sp else if (short) 12.sp else 13.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun DashCalendarPage(state: AppState, cal: DashCalendarSnap, metrics: SlotMetrics = SlotMetrics()) {
    var selectedDay by remember(cal.todayDay) { mutableStateOf(cal.todayDay) }
    val selKm = cal.kmByDay[selectedDay] ?: 0.0
    val selKwh = cal.kwhByDay[selectedDay] ?: 0.0
    val dayNames = remember { listOf("Dom", "Seg", "Ter", "Qua", "Qui", "Sex", "Sáb") }

    // Modo Faixa Semanal Inteligente para slots baixos (Layouts D, E, F):
    // 7 dias grandes e tocáveis em 1 linha limpa + navegação de semana + resumo do dia — ZERO texto espremido!
    if (metrics.h < 165.dp) {
        val totalWeeks = ((cal.firstDow + cal.daysInMonth + 6) / 7).coerceAtLeast(1)
        val curWeek = ((cal.firstDow + selectedDay - 1) / 7).coerceIn(0, totalWeeks - 1)
        var weekIdx by remember(cal.todayDay) { mutableStateOf(curWeek) }

        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            // Linha 1: Mês + setas de semana + Abrir ›
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(T.c.card2)
                            .alpha(if (weekIdx > 0) 1f else 0.35f)
                            .clickable(enabled = weekIdx > 0) {
                                weekIdx = (weekIdx - 1).coerceAtLeast(0)
                                val firstValid = (0 until 7).map { weekIdx * 7 + it - cal.firstDow + 1 }.firstOrNull { it in 1..cal.daysInMonth }
                                if (firstValid != null) selectedDay = firstValid
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Txt("‹", 13.sp, FontWeight.Bold, T.c.ink)
                    }
                    Txt(cal.monthName, 11.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(T.c.card2)
                            .alpha(if (weekIdx < totalWeeks - 1) 1f else 0.35f)
                            .clickable(enabled = weekIdx < totalWeeks - 1) {
                                weekIdx = (weekIdx + 1).coerceAtMost(totalWeeks - 1)
                                val firstValid = (0 until 7).map { weekIdx * 7 + it - cal.firstDow + 1 }.firstOrNull { it in 1..cal.daysInMonth }
                                if (firstValid != null) selectedDay = firstValid
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Txt("›", 13.sp, FontWeight.Bold, T.c.ink)
                    }
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(T.c.blue.copy(alpha = 0.16f))
                        .clickable { state.go(View.Cal) }
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Txt("Abrir ›", 10.5.sp, FontWeight.Bold, T.c.blue, maxLines = 1)
                }
            }

            // Linha 2: 7 pílulas grandes da semana selecionada
            Row(
                Modifier.fillMaxWidth().weight(1f).padding(vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (c in 0 until 7) {
                    val day = weekIdx * 7 + c - cal.firstDow + 1
                    val wd = I18n.t(dayNames[c])
                    val wdShort = if (I18n.code.value in setOf("zh", "ar", "th")) wd.take(2) else wd.take(1)
                    if (day in 1..cal.daysInMonth) {
                        val hasT = cal.kmByDay.containsKey(day)
                        val hasC = cal.kwhByDay.containsKey(day)
                        val isSel = day == selectedDay
                        val isToday = day == cal.todayDay
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(9.dp))
                                .background(
                                    when {
                                        isSel -> T.c.blue
                                        isToday -> T.c.blue.copy(alpha = 0.14f)
                                        else -> T.c.card2.copy(alpha = if (T.c.dark) 0.65f else 0.88f)
                                    }
                                )
                                .clickable { selectedDay = day }
                                .padding(vertical = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            Txt(
                                wdShort,
                                9.sp,
                                FontWeight.Bold,
                                if (isSel) Color.White.copy(alpha = 0.82f) else T.c.muted,
                                maxLines = 1,
                            )
                            Num(
                                day.toString(),
                                13.5.sp,
                                if (isSel) Color.White else T.c.ink,
                                FontWeight.Bold,
                            )
                            Row(
                                Modifier.height(5.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (hasT) Box(Modifier.size(4.dp).clip(CircleShape).background(if (isSel) Color.White else T.c.blue))
                                if (hasC) Box(Modifier.size(4.dp).clip(CircleShape).background(if (isSel) Color.White else T.c.batt))
                            }
                        }
                    } else {
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(9.dp))
                                .background(T.c.card2.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Txt(wdShort, 9.sp, FontWeight.Medium, T.c.muted.copy(alpha = 0.35f), maxLines = 1)
                        }
                    }
                }
            }

            // Linha 3: Barra de resumo do dia selecionado (clicável para abrir o calendário completo)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(T.c.card2.copy(alpha = if (T.c.dark) 0.68f else 0.92f))
                    .clickable { state.go(View.Cal) }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Txt("Dia $selectedDay", 10.5.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                Txt("${n1(selKm)} km", 11.sp, FontWeight.Bold, T.c.blue, maxLines = 1)
                Txt(
                    if (selKwh > 0.05) "+${n1(selKwh)} kWh" else "Sem recarga",
                    10.5.sp,
                    FontWeight.SemiBold,
                    if (selKwh > 0.05) T.c.batt else T.c.muted,
                    maxLines = 1,
                )
            }
        }
        return
    }

    // Modo Grade Mensal Completa (slots altos: Layouts A, B, C)
    val narrow = metrics.isNarrow
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(if (narrow) 7.dp else 9.dp)) {
        Column(Modifier.weight(1.35f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                dayNames.forEach { d ->
                    val wd = I18n.t(d)
                    val ch = if (I18n.code.value in setOf("zh", "ar", "th")) wd.take(2) else wd.take(1)
                    Txt(ch, 10.5.sp, FontWeight.Bold, T.c.muted, Modifier.weight(1f), align = TextAlign.Center)
                }
            }
            val totalCells = cal.firstDow + cal.daysInMonth
            val rows = ((totalCells + 6) / 7).coerceAtMost(6)
            for (r in 0 until rows) {
                Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    for (c in 0 until 7) {
                        val day = r * 7 + c - cal.firstDow + 1
                        if (day in 1..cal.daysInMonth) {
                            val hasT = cal.kmByDay.containsKey(day)
                            val hasC = cal.kwhByDay.containsKey(day)
                            val isSel = day == selectedDay
                            Column(
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isSel) T.c.blue else Color.Transparent)
                                    .clickable { selectedDay = day },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Txt(
                                    day.toString(),
                                    11.5.sp,
                                    if (isSel || day == cal.todayDay) FontWeight.Bold else FontWeight.Medium,
                                    if (isSel) Color.White else T.c.ink,
                                )
                                if (hasT || hasC) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        if (hasT) Box(Modifier.size(4.dp).clip(CircleShape).background(if (isSel) Color.White else T.c.blue))
                                        if (hasC) Box(Modifier.size(4.dp).clip(CircleShape).background(if (isSel) Color.White else T.c.batt))
                                    }
                                }
                            }
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        Column(
            Modifier
                .weight(0.9f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(T.c.card2.copy(alpha = if (T.c.dark) 0.68f else 0.92f))
                .padding(horizontal = if (narrow) 7.dp else 9.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Txt("$selectedDay ${cal.monthName}", if (narrow) 10.5.sp else 11.5.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                Txt("Rodado: ${n1(selKm)} km", if (narrow) 11.sp else 12.sp, FontWeight.Bold, T.c.blue, maxLines = 1)
                Txt(
                    "Recarga: ${if (selKwh > 0.05) "+${n1(selKwh)} kWh" else "Nenhuma"}",
                    if (narrow) 10.sp else 11.sp,
                    FontWeight.SemiBold,
                    T.c.batt,
                    maxLines = 1,
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(T.c.blue.copy(alpha = 0.18f))
                    .clickable { state.go(View.Cal) },
                contentAlignment = Alignment.Center,
            ) {
                Txt(if (narrow) "Abrir ›" else "Abrir completo ›", 11.sp, FontWeight.Bold, T.c.blue, maxLines = 1)
            }
        }
    }
}

// ============================================================================
// 7. MODAL DE CONFIGURAÇÕES DO DASH
// ============================================================================

@Composable
private fun DashSettingsDialog(
    state: AppState,
    model: String,
    color: String,
    layoutConfig: DashLayoutConfig,
    zenMode: Boolean,
    zenTimeoutSec: Int,
    onOpenLayoutEditor: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val ver by state.db.version.collectAsState()
    val homeEnabled by DashSystemController.homeEnabled.collectAsState()
    val themeMode = remember(ver) { state.db.setting("dash_theme") ?: "auto" }
    val langMode = remember(ver) { state.db.setting("app_lang") ?: "auto" }
    val autoRestore = remember(ver) { state.db.setting("dash_autorestore") == "1" }
    val activeAccent = if (layoutConfig.skeleton.hasCarPlay) T.c.batt else T.c.blue

    AppDialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(T.c.card)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Txt("Configurações do Dash EX2", 17.sp, FontWeight.Bold, family = GeelyFont)
                Ghost("Fechar", onClick = onDismiss)
            }

            // Botão único para o Construtor Modular de Layout (substitui os 6 botões antigos)
            Row(
                softTile(radius = 13.dp)
                    .fillMaxWidth()
                    .clickable(onClick = onOpenLayoutEditor)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(activeAccent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    SkeletonMiniWireframe(
                        sk = layoutConfig.skeleton,
                        color = activeAccent,
                        heroOnRight = layoutConfig.heroOnRight,
                        anchorsOnBottom = layoutConfig.anchorsOnBottom,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Txt("Layout do Dash", 13.5.sp, FontWeight.Bold, T.c.ink)
                    Muted(
                        "${layoutConfig.skeleton.code} · ${layoutConfig.skeleton.title} · ${layoutConfig.placedModules().size} módulos ativos",
                        11.5.sp,
                    )
                }
                Box(
                    Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(T.c.blue)
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Txt("✎ Editar layout", 12.5.sp, FontWeight.Bold, Color.White, maxLines = 1)
                }
            }

            Column(
                softTile(radius = 12.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Txt("Modo Clean (Olhinho)", 13.5.sp, FontWeight.Bold)
                        Muted("Reduz a poluição visual. Toque em qualquer card para revelar temporariamente.", 11.5.sp)
                    }
                    Tog(on = zenMode, onChange = { state.db.setSetting("dash_zen_mode", if (it) "1" else "0") })
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Txt("Ocultar após:", 11.5.sp, FontWeight.SemiBold, T.c.muted)
                    Spacer(Modifier.weight(1f))
                    listOf(5, 8, 12, 15).forEach { sec ->
                        val on = zenTimeoutSec == sec
                        Box(
                            Modifier
                                .height(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (on) T.c.blue else T.c.track)
                                .clickable { state.db.setSetting("dash_zen_timeout_sec", sec.toString()) }
                                .padding(horizontal = 11.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Txt("${sec} s", 11.5.sp, FontWeight.Bold, if (on) Color.White else T.c.ink)
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Txt("Versão do Geely EX2", 12.sp, FontWeight.Bold, T.c.muted)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("max" to "EX2 Max", "pro" to "EX2 Pro").forEach { (k, lbl) ->
                        val on = model == k
                        Box(
                            softTile(active = on, radius = 10.dp)
                                .weight(1f)
                                .height(38.dp)
                                .clickable { state.db.setSetting("dash_model", k) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Txt(lbl, 13.sp, FontWeight.Bold, if (on) Color.White else T.c.ink)
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Txt("Cor do carro", 12.sp, FontWeight.Bold, T.c.muted)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("verde" to "Verde", "branco" to "Branco", "prata" to "Prata", "cinza" to "Cinza").forEach { (k, lbl) ->
                        val on = color == k
                        Box(
                            softTile(active = on, radius = 10.dp)
                                .weight(1f)
                                .height(38.dp)
                                .clickable { state.db.setSetting("dash_color", k) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Txt(lbl, 12.5.sp, FontWeight.Bold, if (on) Color.White else T.c.ink)
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Txt("Aparência (Tema)", 12.sp, FontWeight.Bold, T.c.muted)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("auto" to "Automático", "dark" to "Escuro", "light" to "Claro").forEach { (k, lbl) ->
                        val on = themeMode == k
                        Box(
                            softTile(active = on, radius = 10.dp)
                                .weight(1f)
                                .height(38.dp)
                                .clickable { state.db.setSetting("dash_theme", k) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Txt(lbl, 12.5.sp, FontWeight.Bold, if (on) Color.White else T.c.ink)
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val activeLang = I18n.LANGUAGES.firstOrNull { it.code == I18n.code.value }?.nativeName ?: "English"
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Txt("Idioma", 12.sp, FontWeight.Bold, T.c.muted)
                    Txt(if (langMode == "auto") "Automático ($activeLang)" else activeLang, 11.5.sp, FontWeight.SemiBold, T.c.blue)
                }
                val langItems = listOf("auto" to "Auto") + I18n.LANGUAGES.map { it.code to it.shortLabel }
                langItems.chunked(6).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { (k, lbl) ->
                            val on = langMode == k
                            Box(
                                softTile(active = on, radius = 9.dp)
                                    .weight(1f)
                                    .height(34.dp)
                                    .clickable {
                                        state.db.setSetting("app_lang", k)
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

            Row(
                softTile(radius = 12.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Txt("Usar Dash como Tela Inicial", 13.5.sp, FontWeight.Bold)
                    Muted("Mantém a barra superior e a dock original do carro intactas.", 11.5.sp)
                }
                Tog(on = homeEnabled, onChange = { DashSystemController.setHomeLauncherEnabled(ctx, it) })
            }

            val smartStopTimer = remember(ver) { state.db.setting("dash_smart_stop_timer") != "0" }
            val parkSummary = remember(ver) { state.db.setting("dash_park_summary") != "0" }
            Row(
                softTile(radius = 12.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Txt("Contador parado inteligente", 13.5.sp, FontWeight.Bold)
                    Muted("Exibe no menor card o tempo parado no sinal/trânsito e volta sozinho.", 11.5.sp)
                }
                Tog(on = smartStopTimer, onChange = { state.db.setSetting("dash_smart_stop_timer", if (it) "1" else "0") })
            }

            Row(
                softTile(radius = 12.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Txt("Resumo de viagem ao engatar P", 13.5.sp, FontWeight.Bold)
                    Muted("Expande o card principal por alguns segundos com o resumo da corrida.", 11.5.sp)
                }
                Tog(on = parkSummary, onChange = { state.db.setSetting("dash_park_summary", if (it) "1" else "0") })
            }

            Row(
                softTile(radius = 12.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Txt("Auto-restaurar ao ligar o carro", 13.5.sp, FontWeight.Bold)
                    Muted("Reaplica condução, regeneração, Auto Hold, AEB e sem fio na ignição.", 11.5.sp)
                }
                Tog(on = autoRestore, onChange = { state.db.setSetting("dash_autorestore", if (it) "1" else "0") })
            }

            Row(
                softTile(radius = 12.dp)
                    .fillMaxWidth()
                    .clickable {
                        onDismiss()
                        state.go(View.Settings)
                    }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Txt("Ajustes completos, Revisões (BR) & Logs", 13.sp, FontWeight.SemiBold, T.c.ink)
                Txt("›", 18.sp, FontWeight.Bold, T.c.blue)
            }

            val upd by AppUpdater.state.collectAsState()
            Row(
                softTile(radius = 12.dp)
                    .fillMaxWidth()
                    .clickable {
                        onDismiss()
                        state.go(View.Updates)
                    }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Txt("Atualizações pelo GitHub", 13.sp, FontWeight.SemiBold, T.c.ink)
                if (upd.hasUpdate && upd.latest != null) {
                    Pill("v${upd.latest!!.version}", PillKind.LIVE)
                } else {
                    Txt("›", 18.sp, FontWeight.Bold, T.c.blue)
                }
            }

            Row(
                softTile(radius = 12.dp)
                    .fillMaxWidth()
                    .clickable {
                        onDismiss()
                        state.go(View.About)
                    }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Txt("Sobre o Energia EX2 & Pix do desenvolvedor", 13.sp, FontWeight.SemiBold, T.c.ink)
                Txt("›", 18.sp, FontWeight.Bold, T.c.blue)
            }
        }
    }
}
