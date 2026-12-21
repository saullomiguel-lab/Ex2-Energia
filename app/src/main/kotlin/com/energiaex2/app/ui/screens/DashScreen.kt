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
import com.energiaex2.app.data.ChargeSample
import com.energiaex2.app.data.ChargeSession
import com.energiaex2.app.data.ChargeSlices
import com.energiaex2.app.data.ChargeSlicesSnapshot
import com.energiaex2.app.data.Energy
import com.energiaex2.app.data.HourlyForecast
import com.energiaex2.app.data.Recorder
import com.energiaex2.app.data.Trip
import com.energiaex2.app.data.WeatherLocationManager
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class ClimateSizeMode { COMPACT, NORMAL, WIDE }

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
)

@Immutable
private data class PagerPages(val items: List<PagerPageMeta>)

private val CORE_SHORTCUTS = listOf(
    ShortcutDef("aeb", "Frenagem AEB", R.drawable.ic_geely_aeb),
    ShortcutDef("autohold", "Auto Hold", R.drawable.ic_geely_autohold),
    ShortcutDef("esc", "ESC OFF", R.drawable.ic_geely_esc),
    ShortcutDef("wireless", "Sem fio", R.drawable.ic_geely_wireless),
    ShortcutDef("cam360", "Câmera 360°", R.drawable.ic_geely_cam360),
    ShortcutDef("windows", "Abrir vidros", R.drawable.ic_geely_windows),
    ShortcutDef("hdc", "Contr. descida", R.drawable.ic_geely_hdc),
    ShortcutDef("screenoff", "Desligar tela", R.drawable.ic_geely_screenoff),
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

private fun carPhotoRes(model: String, color: String): Int = when (model) {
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
) {
    val scope = rememberCoroutineScope()
    val currentPage by remember(pagerState) { derivedStateOf { pagerState.currentPage } }
    val cur = pages.items.getOrElse(currentPage) { pages.items.first() }

    Row(
        Modifier.fillMaxWidth().height(22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Txt(
            cur.title,
            14.sp,
            FontWeight.Bold,
            cur.titleColor ?: T.c.ink,
            family = GeelyFont,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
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
                        .height(6.dp)
                        .width(if (active) 20.dp else 6.dp)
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
 */
@Composable
private fun SwipePagerCard(
    pages: PagerPages,
    pagerState: PagerState,
    modifier: Modifier = Modifier,
    content: @Composable (page: Int) -> Unit,
) {
    val fling = PagerDefaults.flingBehavior(
        state = pagerState,
        snapPositionalThreshold = 0.22f,
    )

    Column(
        dashSurface(radius = 18.dp)
            .then(modifier)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SwipePagerHeader(pages = pages, pagerState = pagerState)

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

@Composable
fun DashScreen(
    state: AppState,
    reals: DashReals,
) {
    val screenOff by DashSystemController.screenOff.collectAsState()
    val ver by state.db.version.collectAsState()

    // Só observa isCharging + soc arredondado (1%) no topo para evitar recompor o Dash inteiro em cada tick de telemetria!
    val carTop by CarRepository.state.collectAsState()
    val isCharging = carTop.isCharging
    val socRounded = carTop.soc?.roundToInt()

    val model = remember(ver) { state.db.setting("dash_model") ?: "max" }
    val color = remember(ver) { state.db.setting("dash_color") ?: "verde" }
    val layoutMode = remember(ver) {
        when (val v = state.db.setting("dash_layout")) {
            "A", "B", "C" -> v
            else -> "B"
        }
    }
    val autoRestore = remember(ver) { state.db.setting("dash_autorestore") == "1" }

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
    var stationPickerOpen by remember { mutableStateOf(false) }
    var tripPriceOpen by remember { mutableStateOf(false) }

    var preferChargeCard by remember { mutableStateOf(true) }
    var wasCharging by remember { mutableStateOf(isCharging) }
    LaunchedEffect(isCharging) {
        if (isCharging && !wasCharging) preferChargeCard = true
        wasCharging = isCharging
    }

    Box(Modifier.fillMaxSize().background(T.c.scr)) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            // 1. FAIXA SUPERIOR (~47.5%): Hero EX2 + Clima & GPS / Energia ao Vivo
            Row(
                Modifier.fillMaxWidth().weight(0.475f),
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                VehicleHeroCard(
                    state = state,
                    reals = reals,
                    dbSnap = dbSnap,
                    model = model,
                    color = color,
                    onOpenSettings = { settingsOpen = true },
                    modifier = Modifier.weight(0.705f).fillMaxHeight(),
                )
                UpperRightSwipeCard(
                    state = state,
                    dbSnap = dbSnap,
                    modifier = Modifier.weight(0.295f).fillMaxHeight(),
                )
            }

            // 2. FAIXA INFERIOR (~52.5%): 3 Layouts Configuráveis (A / B / C)
            when (layoutMode) {
                "A" -> DashBottomLayoutA(
                    state = state,
                    dbSnap = dbSnap,
                    isCharging = isCharging,
                    preferChargeCard = preferChargeCard,
                    onSetPreferCharge = { preferChargeCard = it },
                    onPickStation = { stationPickerOpen = true },
                    modifier = Modifier.fillMaxWidth().weight(0.525f),
                )
                "C" -> DashBottomLayoutC(
                    state = state,
                    dbSnap = dbSnap,
                    isCharging = isCharging,
                    autoRestore = autoRestore,
                    preferChargeCard = preferChargeCard,
                    onSetPreferCharge = { preferChargeCard = it },
                    onPickStation = { stationPickerOpen = true },
                    modifier = Modifier.fillMaxWidth().weight(0.525f),
                )
                else -> DashBottomLayoutB(
                    state = state,
                    dbSnap = dbSnap,
                    isCharging = isCharging,
                    preferChargeCard = preferChargeCard,
                    onSetPreferCharge = { preferChargeCard = it },
                    onPickStation = { stationPickerOpen = true },
                    modifier = Modifier.fillMaxWidth().weight(0.525f),
                )
            }
        }

        if (settingsOpen) {
            DashSettingsDialog(
                state = state,
                model = model,
                color = color,
                layoutMode = layoutMode,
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
// LAYOUTS INFERIORES CONFIGURÁVEIS (A = 4 Blocos · B = 3 Colunas · C = Palco Amplo)
// ============================================================================

@Composable
private fun DashBottomLayoutA(
    state: AppState,
    dbSnap: DashDbSnapshot,
    isCharging: Boolean,
    preferChargeCard: Boolean,
    onSetPreferCharge: (Boolean) -> Unit,
    onPickStation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val leftPager = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val rightPager = rememberPagerState(initialPage = 0, pageCount = { 5 })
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
                2 -> DashConsumptionPage(state, dbSnap)
                3 -> DashChargesPage(state, dbSnap)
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
    preferChargeCard: Boolean,
    onSetPreferCharge: (Boolean) -> Unit,
    onPickStation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val centerPager = rememberPagerState(initialPage = 0, pageCount = { 3 })
    val rightPager = rememberPagerState(initialPage = 0, pageCount = { 4 })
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
                PagerPageMeta("Últimos consumos"),
                PagerPageMeta("Histórico de recargas"),
                PagerPageMeta("Calendário de uso"),
            )
        )
    }

    Row(modifier, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        // Coluna 1 (28%): Mídia & Apps
        Column(
            dashSurface(radius = 18.dp)
                .weight(0.28f)
                .fillMaxHeight()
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

        // Coluna 2 (42.5%): Clima/Carga ↔ Condução & 12V ↔ Atalhos
        SwipePagerCard(
            pages = centerPages,
            pagerState = centerPager,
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

        // Coluna 3 (29.5%): Energia EX2 sempre visível!
        SwipePagerCard(
            pages = rightPages,
            pagerState = rightPager,
            modifier = Modifier.weight(0.295f).fillMaxHeight(),
        ) { page ->
            when (page) {
                0 -> DashSlicesPage(state, dbSnap)
                1 -> DashConsumptionPage(state, dbSnap)
                2 -> DashChargesPage(state, dbSnap)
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
    preferChargeCard: Boolean,
    onSetPreferCharge: (Boolean) -> Unit,
    onPickStation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stagePager = rememberPagerState(initialPage = 0, pageCount = { 6 })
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
                PagerPageMeta("Fatia na bateria"),
                PagerPageMeta("Últimos consumos"),
                PagerPageMeta("Histórico de recargas"),
                PagerPageMeta("Calendário de uso"),
            )
        )
    }

    Row(modifier, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Column(
            dashSurface(radius = 18.dp)
                .weight(0.33f)
                .fillMaxHeight()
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

        SwipePagerCard(
            pages = stagePages,
            pagerState = stagePager,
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
                2 -> DashSlicesPage(state, dbSnap)
                3 -> DashConsumptionPage(state, dbSnap)
                4 -> DashChargesPage(state, dbSnap)
                else -> DashCalendarPage(state, dbSnap.cal)
            }
        }
    }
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

    Row(
        dashSurface(radius = 18.dp)
            .then(modifier)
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
                TopActionButtons(state = state, onOpenSettings = onOpenSettings)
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

            // Viagem Atual / Última Viagem abaixo da barra de autonomias
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(11.dp))
                    .background(T.c.card2.copy(alpha = if (T.c.dark) 0.62f else 0.88f))
                    .clickable { state.go(View.LiveTrip) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (isLiveTrip) T.c.batt else T.c.muted.copy(alpha = 0.5f))
                    )
                    Txt(
                        if (isLiveTrip) "VIAGEM ATUAL" else "ÚLTIMA VIAGEM",
                        10.5.sp,
                        FontWeight.Bold,
                        T.c.muted,
                        maxLines = 1,
                    )
                }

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
                val openStatus = when {
                    car.frunkOpen == true -> "Frunk aberto"
                    car.trunkOpen == true -> "Mala aberta"
                    car.anyDoorOpen == true -> "Porta aberta"
                    car.anyWindowOpen == true -> "Vidros abertos"
                    else -> null
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (openStatus != null) T.c.test else T.c.batt))
                    Txt(openStatus ?: "Fechado", 12.sp, FontWeight.SemiBold, if (openStatus != null) T.c.test else T.c.muted)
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
private fun TopActionButtons(state: AppState, onOpenSettings: () -> Unit) {
    val ctx = LocalContext.current
    val homeEnabled by DashSystemController.homeEnabled.collectAsState()
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .height(32.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(T.c.blue.copy(alpha = 0.18f))
                .clickable { state.go(View.Trips) }
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            GeelyIcon(R.drawable.ic_geely_energia, T.c.blue, 14.dp)
            Txt("Energia EX2", 11.5.sp, FontWeight.Bold, T.c.blue, maxLines = 1)
        }
        Row(
            softTile(radius = 9.dp)
                .height(32.dp)
                .clickable { DashSystemController.launchGeelyEnergy(ctx) }
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            GeelyIcon(R.drawable.ic_geely_energia, T.c.ink, 14.dp)
            Txt("Geely", 11.5.sp, FontWeight.SemiBold, T.c.ink, maxLines = 1)
        }
        Row(
            Modifier
                .height(32.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(if (homeEnabled) T.c.batt.copy(alpha = 0.22f) else T.c.card2)
                .clickable { DashSystemController.setHomeLauncherEnabled(ctx, !homeEnabled) }
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            GeelyIcon(R.drawable.ic_geely_home, if (homeEnabled) T.c.batt else T.c.ink, 14.dp)
            Txt(if (homeEnabled) "Início ✓" else "Tela Inicial", 11.5.sp, FontWeight.Bold, if (homeEnabled) T.c.batt else T.c.ink, maxLines = 1)
        }
        Box(
            softTile(radius = 9.dp)
                .size(32.dp)
                .clickable(onClick = onOpenSettings),
            contentAlignment = Alignment.Center,
        ) {
            GeelyIcon(R.drawable.ic_geely_settings, T.c.ink, 17.dp)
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
            Text(
                kwh?.let { "${n1(it)} / ${n1(Energy.CAPACITY_KWH)} kWh" } ?: "-- / 39,4 kWh",
                style = BaseText.copy(
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xF0FFFFFF),
                ),
            )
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
    modifier: Modifier = Modifier,
) {
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val pages = remember {
        PagerPages(listOf(PagerPageMeta("Clima & GPS"), PagerPageMeta("Energia ao vivo")))
    }

    SwipePagerCard(
        pages = pages,
        pagerState = pagerState,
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
private fun UpperRightWeatherPage() {
    val ctx = LocalContext.current
    val weather by WeatherLocationManager.weather.collectAsState()
    val car by CarRepository.state.collectAsState()

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(
            Modifier.fillMaxWidth().clickable { WeatherLocationManager.forceRefresh(ctx) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GeelyIcon(R.drawable.ic_geely_gps, T.c.blue, 15.dp)
            Txt(weather.cityArea, 13.5.sp, FontWeight.Bold, T.c.ink, maxLines = 1, modifier = Modifier.weight(1f))
            if (weather.rainPct != null) {
                Txt("${weather.rainPct}% chuva", 12.sp, FontWeight.SemiBold, T.c.e2, maxLines = 1)
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Txt("PREVISÃO", 10.5.sp, FontWeight.Bold, T.c.muted)
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Num(weather.tempC?.let { "${it}°" } ?: "--°", 44.sp, T.c.ink, FontWeight.Bold)
                    Column(Modifier.padding(bottom = 5.dp)) {
                        Txt(weather.condition, 13.sp, FontWeight.SemiBold, T.c.ink, maxLines = 1)
                        val mm = if (weather.minC != null && weather.maxC != null) "${weather.minC}° / ${weather.maxC}°" else "Toque p/ atualizar"
                        Txt(mm, 11.5.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
                    }
                }
            }
            Box(Modifier.width(1.dp).height(48.dp).background(T.c.line.copy(alpha = 0.5f)))
            Column(horizontalAlignment = Alignment.End) {
                Txt("EXTERNA", 10.5.sp, FontWeight.Bold, T.c.muted)
                Num(car.ambientC?.let { "${n0(it)}°" } ?: "--°", 36.sp, T.c.ink, FontWeight.Bold)
                Txt("Sensor carro", 11.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(11.dp))
                .background(T.c.card2.copy(alpha = if (T.c.dark) 0.65f else 0.9f))
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val hours = weather.hourly.ifEmpty {
                listOf("--", "--", "--", "--").map { HourlyForecast(it, 0, 0) }
            }
            hours.take(4).forEach { h ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Txt(h.hourLabel, 11.5.sp, FontWeight.SemiBold, T.c.muted)
                    Num(if (h.hourLabel == "--") "--" else "${h.tempC}°", 17.sp, T.c.ink, FontWeight.Bold)
                    Txt(if (h.hourLabel == "--") "" else "${h.rainPct}%", 10.5.sp, FontWeight.SemiBold, T.c.e2)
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
    val acOn = (car.acOn ?: (fan > 0)) && fan > 0
    val tempC = (car.hvacTempC?.roundToInt() ?: car.hvacTempRaw?.let { 17 + (it / 2) } ?: 20).coerceIn(17, 32)
    val isHot = tempC >= 25
    val modeMin = if (isHot) 25 else 17
    val modeMax = if (isHot) 32 else 24
    val stepIdx = (tempC - modeMin).coerceIn(0, 7)
    val windDir = car.hvacWindDir ?: 0
    val defRear = car.hvacDefrostRear == true
    val autoOn = car.hvacAutoOn == true
    val recircIn = car.hvacRecircOn ?: true
    val maxCool = car.hvacMaxCoolOn == true

    val coldAccent = if (dark) Color(0xFF38BDF8) else Color(0xFF0284C7)
    val hotAccent = if (dark) Color(0xFFFB923C) else Color(0xFFEA580C)
    val tempAccent = if (isHot) hotAccent else coldAccent

    val panelGlassBg = if (dark) Color(0x780F141E) else Color(0x94F7F9FC)
    val tileGlassBg = if (dark) Color(0x8E141B27) else Color(0xADF8FAFD)
    val glassBorder = if (dark) Color(0x28FFFFFF) else Color(0x240F172A)

    val isWide = mode == ClimateSizeMode.WIDE
    val isCompact = mode == ClimateSizeMode.COMPACT
    val stepW = when (mode) { ClimateSizeMode.WIDE -> 48.dp; ClimateSizeMode.NORMAL -> 46.dp; ClimateSizeMode.COMPACT -> 40.dp }
    val stepH = when (mode) { ClimateSizeMode.WIDE -> 44.dp; ClimateSizeMode.NORMAL -> 42.dp; ClimateSizeMode.COMPACT -> 38.dp }
    val numSp = when (mode) { ClimateSizeMode.WIDE -> 36.sp; ClimateSizeMode.NORMAL -> 33.sp; ClimateSizeMode.COMPACT -> 29.sp }
    val bottomBtnH = when (mode) { ClimateSizeMode.WIDE -> 46.dp; ClimateSizeMode.NORMAL -> 44.dp; ClimateSizeMode.COMPACT -> 42.dp }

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
            Modifier.fillMaxSize().padding(horizontal = if (isWide) 14.dp else 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Linha 1: [Frio | Quente]  ...  [App ↗] [Carga] [Max] [On/Off]
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(panelGlassBg)
                        .border(1.dp, glassBorder, RoundedCornerShape(10.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        Modifier
                            .height(29.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (!isHot && acOn) coldAccent else Color.Transparent)
                            .clickable { if (isHot || !acOn) CarRepository.setHvacTempC(if (isHot) 24 else tempC) }
                            .padding(horizontal = if (isCompact) 9.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        GeelyIcon(R.drawable.ic_geely_cold, if (!isHot && acOn) Color.White else T.c.ink.copy(alpha = 0.78f), 13.dp)
                        Txt("Frio", 12.sp, FontWeight.Bold, if (!isHot && acOn) Color.White else T.c.ink.copy(alpha = 0.78f))
                    }
                    Row(
                        Modifier
                            .height(29.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (isHot && acOn) hotAccent else Color.Transparent)
                            .clickable { if (!isHot || !acOn) CarRepository.setHvacTempC(if (!isHot) 25 else tempC) }
                            .padding(horizontal = if (isCompact) 9.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        GeelyIcon(R.drawable.ic_geely_hot, if (isHot && acOn) Color.White else T.c.ink.copy(alpha = 0.78f), 13.dp)
                        Txt("Quente", 12.sp, FontWeight.Bold, if (isHot && acOn) Color.White else T.c.ink.copy(alpha = 0.78f))
                    }
                }

                Spacer(Modifier.weight(1f))

                Row(
                    Modifier
                        .height(33.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(tileGlassBg)
                        .border(1.dp, glassBorder, RoundedCornerShape(9.dp))
                        .clickable { DashSystemController.launchClimateApp(ctx) }
                        .padding(horizontal = if (isCompact) 8.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Txt(if (isCompact) "App ↗" else "App Clima ↗", 11.5.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                }

                if (showReturnToCharge) {
                    Box(
                        Modifier
                            .height(33.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(T.c.batt)
                            .clickable(onClick = onReturnToCharge)
                            .padding(horizontal = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Txt("⚡ Carga", 11.5.sp, FontWeight.Bold, Color.White, maxLines = 1)
                    }
                }

                Row(
                    Modifier
                        .height(33.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (maxCool) coldAccent else tileGlassBg)
                        .border(1.dp, if (maxCool) Color.Transparent else glassBorder, RoundedCornerShape(9.dp))
                        .clickable { CarRepository.toggleHvacMaxCool() }
                        .padding(horizontal = if (isCompact) 8.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    GeelyIcon(R.drawable.ic_geely_cold, if (maxCool) Color.White else T.c.ink, 13.dp)
                    Txt("Max", 11.5.sp, FontWeight.Bold, if (maxCool) Color.White else T.c.ink)
                }

                Row(
                    Modifier
                        .height(33.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (acOn) T.c.blue else tileGlassBg)
                        .border(1.dp, if (acOn) Color.Transparent else glassBorder, RoundedCornerShape(9.dp))
                        .clickable { CarRepository.setAcPower(!acOn) }
                        .padding(horizontal = if (isCompact) 9.dp else 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    GeelyIcon(R.drawable.ic_geely_ac_power, if (acOn) Color.White else T.c.ink, 14.dp)
                    Txt(if (acOn) "On" else "Off", 11.5.sp, FontWeight.Bold, if (acOn) Color.White else T.c.ink)
                }
            }

            // Linha 2: Painéis translúcidos laterais + cabine visível no centro
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isWide) 68.dp else if (isCompact) 10.dp else 22.dp),
            ) {
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(panelGlassBg)
                        .border(1.dp, glassBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Num(if (acOn) "${tempC}°" else "OFF", numSp, if (acOn) tempAccent else T.c.muted, FontWeight.Bold)
                            Txt(if (isHot) "Quente · 25–32°" else "Frio · 17–24°", 10.sp, FontWeight.SemiBold, T.c.ink.copy(alpha = 0.80f), maxLines = 1)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StepGlassBtn("−", Modifier.size(stepW, stepH), bg = tileGlassBg, border = glassBorder) {
                                CarRepository.setHvacTempC((tempC - 1).coerceAtLeast(modeMin))
                            }
                            StepGlassBtn("+", Modifier.size(stepW, stepH), bg = tileGlassBg, border = glassBorder) {
                                CarRepository.setHvacTempC((tempC + 1).coerceAtMost(modeMax))
                            }
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth().height(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (idx in 0..7) {
                            val sel = acOn && idx == stepIdx
                            val filled = acOn && idx <= stepIdx
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(if (sel) 13.dp else 9.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        when {
                                            sel -> segColors[idx]
                                            filled -> segColors[idx].copy(alpha = 0.72f)
                                            else -> if (dark) Color(0x36FFFFFF) else Color(0x280F172A)
                                        }
                                    )
                                    .then(if (sel) Modifier.border(1.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(4.dp)) else Modifier)
                                    .clickable { CarRepository.setHvacTempC(modeMin + idx) },
                            )
                        }
                    }
                }

                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(panelGlassBg)
                        .border(1.dp, glassBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                GeelyIcon(R.drawable.ic_geely_fan, T.c.ink, if (isCompact) 17.dp else 20.dp)
                                Num(fan.toString(), numSp, T.c.ink, FontWeight.Bold)
                            }
                            Txt(if (fan == 0) "Desligado" else "Ventilador $fan/8", 10.sp, FontWeight.SemiBold, T.c.ink.copy(alpha = 0.80f), maxLines = 1)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StepGlassBtn("−", Modifier.size(stepW, stepH), bg = tileGlassBg, border = glassBorder) {
                                CarRepository.setHvacFanSpeed((fan - 1).coerceAtLeast(0))
                            }
                            StepGlassBtn("+", Modifier.size(stepW, stepH), bg = tileGlassBg, border = glassBorder) {
                                CarRepository.setHvacFanSpeed((fan + 1).coerceAtMost(8))
                            }
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth().height(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (lv in 1..8) {
                            val on = acOn && lv <= fan
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(9.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (on) T.c.blue else if (dark) Color(0x36FFFFFF) else Color(0x280F172A))
                                    .clickable { CarRepository.setHvacFanSpeed(lv) },
                            )
                        }
                    }
                }
            }

            // Linha 3: 7 botões uniformes
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                ClimateModeTile(R.drawable.ic_geely_wind_face, "Rosto", windDir == 0 && !autoOn, tileGlassBg, glassBorder, bottomBtnH, Modifier.weight(1f)) {
                    CarRepository.setHvacWindDir(0)
                }
                ClimateModeTile(R.drawable.ic_geely_wind_face_leg, "Rosto+Pés", windDir == 1 && !autoOn, tileGlassBg, glassBorder, bottomBtnH, Modifier.weight(1f)) {
                    CarRepository.setHvacWindDir(1)
                }
                ClimateModeTile(R.drawable.ic_geely_wind_leg, "Pés", windDir == 2 && !autoOn, tileGlassBg, glassBorder, bottomBtnH, Modifier.weight(1f)) {
                    CarRepository.setHvacWindDir(2)
                }
                ClimateModeTile(R.drawable.ic_geely_wind_leg_win, "Vidro+Pés", windDir == 3 && !autoOn, tileGlassBg, glassBorder, bottomBtnH, Modifier.weight(1f)) {
                    CarRepository.setHvacWindDir(3)
                }
                ClimateModeTile(R.drawable.ic_geely_defrost_rear, "Desemb.", defRear, tileGlassBg, glassBorder, bottomBtnH, Modifier.weight(1f)) {
                    CarRepository.toggleHvacDefrostRear()
                }
                Box(
                    Modifier
                        .weight(1f)
                        .height(bottomBtnH)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (autoOn) T.c.blue else tileGlassBg)
                        .border(1.dp, if (autoOn) Color.Transparent else glassBorder, RoundedCornerShape(10.dp))
                        .clickable { CarRepository.toggleHvacAuto() },
                    contentAlignment = Alignment.Center,
                ) {
                    Txt("AUTO", 13.sp, FontWeight.ExtraBold, if (autoOn) Color.White else T.c.ink, family = Barlow, maxLines = 1)
                }
                ClimateModeTile(
                    if (recircIn) R.drawable.ic_geely_recirc_in else R.drawable.ic_geely_recirc_out,
                    if (recircIn) "Interno" else "Externo",
                    recircIn,
                    tileGlassBg,
                    glassBorder,
                    bottomBtnH,
                    Modifier.weight(1f),
                ) {
                    CarRepository.toggleHvacRecirc()
                }
            }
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

@Composable
private fun ClimateModeTile(
    @DrawableRes iconRes: Int,
    label: String,
    active: Boolean,
    glassBg: Color,
    glassBorder: Color,
    height: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg = if (active) T.c.blue else glassBg
    val fg = if (active) Color.White else T.c.ink
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier
            .height(height)
            .clip(shape)
            .background(bg)
            .border(1.dp, if (active) Color.Transparent else glassBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        GeelyIcon(iconRes, fg, 18.dp)
        Spacer(Modifier.height(2.dp))
        Txt(label, 9.5.sp, FontWeight.Bold, fg, maxLines = 1)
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
            Txt("· $elapsedTxt", 11.5.sp, FontWeight.SemiBold, T.c.muted, maxLines = 1)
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

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(cols).forEach { rowItems ->
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowItems.forEach { sc ->
                    val active = isShortcutActive(sc.id)
                    val label = if (sc.id == "windows") {
                        if (active) "Fechar vidros" else "Abrir vidros"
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
                            .clip(RoundedCornerShape(13.dp))
                            .background(bg)
                            .clickable { triggerShortcut(sc.id) }
                            .padding(horizontal = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        GeelyIcon(iconRes, fg, 23.dp)
                        Spacer(Modifier.height(6.dp))
                        Txt(label, 11.5.sp, FontWeight.Bold, fg, maxLines = 1, align = TextAlign.Center)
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
private fun DashSlicesPage(state: AppState, dbSnap: DashDbSnapshot) {
    val snap = dbSnap.slicesSnap
    if (snap == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Muted("Carregando fatias...", 12.5.sp)
        }
        return
    }

    Column(
        Modifier.fillMaxSize().clickable { state.go(View.ChargeV) },
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Txt("VALOR NA BATERIA AGORA", 10.5.sp, FontWeight.Bold, T.c.muted)
                Num(money(snap.totalValueBrl), 34.sp, T.c.batt, FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.End) {
                Txt("${money(snap.activePricePerKwh)}/kWh", 13.sp, FontWeight.Bold, T.c.ink)
                Txt("${snap.activeSlices.size} fatia(s) · ${n1(snap.totalKwh)} kWh", 11.5.sp, FontWeight.Medium, T.c.muted)
            }
        }

        Row(
            Modifier.fillMaxWidth().height(15.dp).clip(RoundedCornerShape(8.dp)).background(T.c.track),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val tot = snap.totalSocPct.coerceAtLeast(1f)
            snap.activeSlices.forEach { sl ->
                val w = (sl.remainingPct / tot).coerceAtLeast(0.03f)
                Box(Modifier.weight(w).fillMaxHeight().background(Color(sl.colorArgb)))
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            snap.activeSlices.take(3).forEachIndexed { idx, sl ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(T.c.card2.copy(alpha = if (T.c.dark) 0.68f else 0.92f))
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Color(sl.colorArgb)))
                    Txt(
                        if (idx == 0) "${sl.label} (em uso)" else sl.label,
                        12.5.sp,
                        FontWeight.Bold,
                        T.c.ink,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    Txt("${n0(sl.remainingPct)}% · ${n1(sl.remainingKwh)} kWh", 11.5.sp, FontWeight.Medium, T.c.muted)
                    Txt(money(sl.remainingValueBrl), 12.5.sp, FontWeight.Bold, T.c.ink)
                }
            }
        }
    }
}

@Composable
private fun DashConsumptionPage(state: AppState, dbSnap: DashDbSnapshot) {
    val trips = dbSnap.recentTrips
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        if (trips.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Muted("Nenhuma viagem registrada ainda.", 13.sp)
            }
        } else {
            trips.forEach { t ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(T.c.card2.copy(alpha = if (T.c.dark) 0.68f else 0.92f))
                        .clickable { state.go(View.Trips) }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Txt(t.title, 13.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                        Txt(t.subtitle, 11.5.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Num(t.consLabel, 15.5.sp, T.c.blue, FontWeight.Bold)
                        Txt(t.whLabel, 11.sp, FontWeight.Medium, T.c.muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun DashChargesPage(state: AppState, dbSnap: DashDbSnapshot) {
    val charges = dbSnap.recentCharges
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Txt("Últimos 30 dias: ${n1(dbSnap.monthChargeKwh)} kWh", 12.sp, FontWeight.SemiBold, T.c.muted)
            Txt(money(dbSnap.monthChargeCost), 13.5.sp, FontWeight.Bold, T.c.batt)
        }
        if (charges.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Muted("Nenhuma recarga registrada ainda.", 13.sp)
            }
        } else {
            charges.forEach { c ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(T.c.card2.copy(alpha = if (T.c.dark) 0.68f else 0.92f))
                        .clickable { state.go(View.ChargeDetail(c.id)) }
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Pill(c.type, if (c.type == "DC") PillKind.DC else PillKind.BLUE)
                    Column(Modifier.weight(1f)) {
                        Txt(c.title, 12.5.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                        Txt(c.subtitle, 11.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
                    }
                    Txt(c.costLabel, 13.sp, FontWeight.Bold, T.c.ink)
                }
            }
        }
    }
}

@Composable
private fun DashCalendarPage(state: AppState, cal: DashCalendarSnap) {
    var selectedDay by remember(cal.todayDay) { mutableStateOf(cal.todayDay) }
    val selKm = cal.kmByDay[selectedDay] ?: 0.0
    val selKwh = cal.kwhByDay[selectedDay] ?: 0.0

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Column(Modifier.weight(1.35f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("Dom", "Seg", "Ter", "Qua", "Qui", "Sex", "Sáb").forEach { d ->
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
                .padding(10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Txt("Dia $selectedDay · ${cal.monthName}", 12.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                Txt("Rodado: ${n1(selKm)} km", 12.5.sp, FontWeight.Bold, T.c.blue)
                Txt("Recarga: ${if (selKwh > 0.05) "+${n1(selKwh)} kWh" else "Nenhuma"}", 11.5.sp, FontWeight.SemiBold, T.c.batt)
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(T.c.blue.copy(alpha = 0.18f))
                    .clickable { state.go(View.Cal) },
                contentAlignment = Alignment.Center,
            ) {
                Txt("Abrir completo ›", 11.5.sp, FontWeight.Bold, T.c.blue)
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
    layoutMode: String,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val ver by state.db.version.collectAsState()
    val homeEnabled by DashSystemController.homeEnabled.collectAsState()
    val themeMode = remember(ver) { state.db.setting("dash_theme") ?: "auto" }
    val langMode = remember(ver) { state.db.setting("app_lang") ?: "auto" }
    val autoRestore = remember(ver) { state.db.setting("dash_autorestore") == "1" }

    val layoutDesc = when (layoutMode) {
        "A" -> "4 Blocos Clean: Esquerda alterna Mídia ↔ Condução/Atalhos; Direita alterna Clima ↔ Energia EX2."
        "C" -> "Palco Amplo à Direita: Mídia fixa à esquerda e palco widescreen à direita longe do volante."
        else -> "3 Colunas Cockpit: Mídia, Clima no centro e Energia EX2 na direita sempre visíveis juntos."
    }

    AppDialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(500.dp)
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

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Txt("Layout do Dash", 12.sp, FontWeight.Bold, T.c.muted)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "A" to "A · 4 Blocos",
                        "B" to "B · 3 Colunas",
                        "C" to "C · Palco Amplo",
                    ).forEach { (k, lbl) ->
                        val on = layoutMode == k
                        Box(
                            softTile(active = on, radius = 10.dp)
                                .weight(1f)
                                .height(40.dp)
                                .clickable { state.db.setSetting("dash_layout", k) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Txt(lbl, 12.5.sp, FontWeight.Bold, if (on) Color.White else T.c.ink, maxLines = 1)
                        }
                    }
                }
                Muted(layoutDesc, 11.5.sp)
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
