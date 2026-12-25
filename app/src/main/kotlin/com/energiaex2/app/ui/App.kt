package com.energiaex2.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.energiaex2.app.R
import com.energiaex2.app.car.CarRepository
import com.energiaex2.app.car.CarState
import com.energiaex2.app.car.Charge
import com.energiaex2.app.car.Plug
import com.energiaex2.app.car.Source
import com.energiaex2.app.data.AppUpdater
import com.energiaex2.app.data.Db
import com.energiaex2.app.data.Energy
import com.energiaex2.app.data.Recorder
import com.energiaex2.app.model.ConsSource
import com.energiaex2.app.model.Mode
import com.energiaex2.app.model.RangeModel
import com.energiaex2.app.model.Scenario
import com.energiaex2.app.ui.screens.AboutScreen
import com.energiaex2.app.ui.screens.CalcScreen
import com.energiaex2.app.ui.screens.CalendarScreen
import com.energiaex2.app.ui.screens.CanIReachScreen
import com.energiaex2.app.ui.screens.ChargeDetailScreen
import com.energiaex2.app.ui.screens.ChargeScreen
import com.energiaex2.app.ui.screens.DashScreen
import com.energiaex2.app.ui.screens.DiagLogsScreen
import com.energiaex2.app.ui.screens.EnergyScreen
import com.energiaex2.app.ui.screens.FieldTrackerScreen
import com.energiaex2.app.ui.screens.HistoryScreen
import com.energiaex2.app.ui.screens.LiveChargeScreen
import com.energiaex2.app.ui.screens.LiveTripScreen
import com.energiaex2.app.ui.screens.MaintenanceScreen
import com.energiaex2.app.ui.screens.RevisionsScreen
import com.energiaex2.app.ui.screens.SettingsScreen
import com.energiaex2.app.ui.screens.StationFormScreen
import com.energiaex2.app.ui.screens.BasePricePicker
import com.energiaex2.app.ui.screens.StationPicker
import com.energiaex2.app.ui.screens.StationsScreen
import com.energiaex2.app.ui.screens.TripPricePicker
import com.energiaex2.app.ui.screens.SupplyScreen
import com.energiaex2.app.ui.screens.TripsScreen
import com.energiaex2.app.ui.screens.UpdateNoticeDialog
import com.energiaex2.app.ui.screens.UpdatesScreen
import com.energiaex2.app.ui.screens.historyFactor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class View(val nav: View? = null, val wide: Boolean = false) {
    data object Dash : View(wide = true)
    data object Trips : View()
    data object EnergyMon : View()
    data object Cal : View(wide = true)
    data object Calc : View(wide = true)
    data object CanIReach : View(wide = true)
    data object ChargeV : View()
    data object History : View()
    data object Revisions : View(wide = true)
    data object Settings : View(wide = true)
    data object Supply : View(ChargeV)
    data object LiveTrip : View(Trips, wide = true)
    data object LiveCharge : View(ChargeV, wide = true)
    data class ChargeDetail(val id: Long) : View(History, wide = true)
    data object Stations : View(ChargeV)
    data class StationForm(val id: String?, val back: View, val assignTo: Long? = null) : View(ChargeV)
    data object Maint : View(Settings, wide = true)
    data object DiagLogs : View(Settings, wide = true)
    data object FieldTrackerV : View(Settings, wide = true)
    data object About : View(Settings)
    data object Updates : View(Settings)
}

/** Estado da tela compartilhado entre as abas. */
@Stable
class AppState(val db: Db, initialView: View = View.Trips) {
    var view by mutableStateOf<View>(initialView)
    var scenario by mutableStateOf(Scenario())
    var seeded by mutableStateOf(false)
    /** true quando o usuário mexeu à mão num campo que segue o carro (bateria ou temperatura). */
    var manualSoc by mutableStateOf(false)
    var manualTemp by mutableStateOf(false)
    /** Modo de autonomia do carro: Padrão ou Dinâmico (o chip embaixo do km). */
    var dynamicMode by mutableStateOf(db.setting("panel_mode") == "dinamico")
    fun toggleMode() { dynamicMode = !dynamicMode; db.setSetting("panel_mode", if (dynamicMode) "dinamico" else "padrao") }
    /** Recarga em que o usuário já fechou o popup "qual eletroposto?" (não volta a abrir nela). */
    var pickDismissedFor by mutableStateOf<Long?>(null)
    fun go(v: View) { view = v }
}

private data class NavItem(val view: View, val label: String, val icon: Icon)

@Immutable
data class DashReals(val city: Float?, val road: Float?, val mix: Float?)

@Immutable
private data class AppRootCarSlice(
    val socTenths: Int? = null,
    val ambInt: Int? = null,
    val driveModeDynamic: Boolean? = null,
    val isCharging: Boolean = false,
) {
    val soc: Float? get() = socTenths?.let { it / 10f }
}

/** Layout principal em 3 colunas: 262dp | 536dp | resto. */
@Composable
fun App(state: AppState) {
    // Frente 2: coleta apenas os campos que realmente afetam autonomia/popup na raiz,
    // evitando recompor DashScreen/LeftColumn/Center/RightColumn a cada amostra do VHAL!
    val rootCar by remember {
        CarRepository.state.map {
            AppRootCarSlice(
                socTenths = it.soc?.let { s -> kotlin.math.round(s * 10f).toInt() },
                ambInt = it.ambientC?.toInt()?.coerceIn(5, 42),
                driveModeDynamic = it.driveModeDynamic,
                isCharging = it.isCharging,
            )
        }.distinctUntilChanged()
    }.collectAsState(initial = AppRootCarSlice())
    val liveKwh100 by remember {
        Recorder.liveConsumption.map { it.kwhPer100?.let { v -> kotlin.math.round(v * 10f) / 10f } }.distinctUntilChanged()
    }.collectAsState(initial = null)
    val ver by state.db.version.collectAsState()
    val histF = remember(ver) { historyFactor(state.db) }

    LaunchedEffect(rootCar.socTenths, rootCar.ambInt, rootCar.driveModeDynamic) {
        val soc = rootCar.soc
        val amb = rootCar.ambInt
        rootCar.driveModeDynamic?.let { dyn ->
            if (state.dynamicMode != dyn) state.dynamicMode = dyn
        }
        if (!state.seeded && soc != null) {
            state.scenario = state.scenario.copy(soc = soc, temp = amb ?: state.scenario.temp)
            state.seeded = true
        } else {
            // Segue o carro, exceto o campo que o usuário digitou à mão.
            var sc = state.scenario
            if (soc != null && !state.manualSoc) sc = sc.copy(soc = soc)
            if (amb != null && !state.manualTemp) sc = sc.copy(temp = amb)
            state.scenario = sc
        }
    }
    // Autonomia real em cada cenário, lado a lado embaixo do km (só recalcula quando SOC/cenário mudam!).
    val reals = remember(rootCar.socTenths, state.scenario, histF, liveKwh100) {
        val soc = rootCar.soc
        fun realFor(m: Mode): Float? = soc?.let { s ->
            val k = RangeModel.Calc(state.scenario.copy(src = ConsSource.MODEL, mode = m, v = 110), histF, liveKwh100)
            k.rng(s, 0f, k.consAt())
        }
        listOf("Real cidade" to realFor(Mode.CITY), "Real estrada" to realFor(Mode.ROAD), "Real misto" to realFor(Mode.MIX))
    }
    val dashReals = remember(reals) {
        DashReals(reals.getOrNull(0)?.second, reals.getOrNull(1)?.second, reals.getOrNull(2)?.second)
    }

    Box(Modifier.fillMaxSize().background(T.c.scr)) {
        if (state.view == View.Dash) {
            DashScreen(state, dashReals)
        } else {
            Row(Modifier.fillMaxSize()) {
                LeftColumn(state, reals)
                val v = state.view
                Box((if (v.wide) Modifier.weight(1f) else Modifier.width(536.dp)).fillMaxHeight()) { Center(state) }
                if (!v.wide) RightColumn(state, Modifier.weight(1f))
            }
        }
        // Carregando e sem eletroposto escolhido: pergunta uma vez por recarga.
        val active = remember(ver) { state.db.activeCharge() }
        var tripOpen by remember { mutableStateOf(false) }
        if (rootCar.isCharging && active != null && active.stationId == null && active.tripPrice == null && state.pickDismissedFor != active.id) {
            StationPicker(
                state, "Carregamento detectado", "Qual o posto de recarga está usando?", current = null,
                onPick = { state.db.chooseChargeStation(active.id, it) },
                onDone = { state.pickDismissedFor = active.id }, newFor = active.id,
                onTrip = { tripOpen = true },
            )
        }
        if (tripOpen && active != null) TripPricePicker(state, active.id) { tripOpen = false }

        // Popup automático quando há nova versão disponível no GitHub.
        val upd by AppUpdater.state.collectAsState()
        val rel = upd.latest
        if (upd.showPopup && rel != null && state.view != View.Updates) {
            UpdateNoticeDialog(
                state = state,
                upd = upd,
                release = rel,
            )
        }

        // Popup inteligente de Limite de Carga atingido: pergunta se deseja manter o limite ou voltar para 100%.
        // Se não houver resposta em 30s (ou se nova recarga começar sem resposta), volta automaticamente para 100%.
        val ctrl by CarRepository.chargeControl.collectAsState()
        val pendingLimit = ctrl.pendingLimitConfirmPct
        if (pendingLimit != null) {
            ChargeLimitConfirmDialog(limitPct = pendingLimit)
        }

        // Aviso discreto quando o limite voltou para 100% automaticamente.
        val resetNotice = ctrl.autoResetNoticePct
        if (resetNotice != null) {
            LaunchedEffect(resetNotice) {
                delay(6_000L)
                CarRepository.clearAutoResetNotice()
            }
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 14.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(T.c.card.copy(alpha = 0.96f))
                    .border(1.2.dp, T.c.batt.copy(alpha = 0.6f), RoundedCornerShape(99.dp))
                    .clickable { CarRepository.clearAutoResetNotice() }
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            ) {
                Txt("⚡ Limite de ${resetNotice}% voltou para o padrão 100% automaticamente", 13.sp, FontWeight.SemiBold, T.c.batt)
            }
        }

        // Aviso discreto quando a auto-otimização AOT (speed) conclui na 1ª abertura após instalar/atualizar.
        val aotReady by com.energiaex2.app.MainActivity.aotReadyToRestart.collectAsState()
        if (aotReady) {
            val ctx = LocalContext.current
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 14.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(T.c.card.copy(alpha = 0.96f))
                    .border(1.2.dp, T.c.blue.copy(alpha = 0.65f), RoundedCornerShape(99.dp))
                    .clickable { com.energiaex2.app.MainActivity.restartAppNow(ctx) }
                    .padding(horizontal = 18.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Txt("⚡ Otimização 60 FPS concluída · Toque para aplicar agora", 13.sp, FontWeight.SemiBold, T.c.blue)
                Txt(
                    "×",
                    15.sp,
                    FontWeight.Bold,
                    T.c.muted,
                    modifier = Modifier.clickable { com.energiaex2.app.MainActivity.aotReadyToRestart.value = false },
                )
            }
        }
    }
}

@Composable
private fun ChargeLimitConfirmDialog(limitPct: Int) {
    var secLeft by remember(limitPct) { mutableStateOf(30) }
    LaunchedEffect(limitPct) {
        while (secLeft > 0) {
            delay(1_000L)
            secLeft -= 1
        }
        CarRepository.resetChargeLimitTo100(auto = true)
    }
    AppDialog(onDismissRequest = { CarRepository.resetChargeLimitTo100(auto = true) }) {
        Column(
            Modifier
                .width(460.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(T.c.card)
                .border(1.2.dp, T.c.batt.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(T.c.batt.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    IconView(Icon.BoltFill, T.c.batt, 20.dp)
                }
                Column(Modifier.weight(1f)) {
                    Txt("Limite de carga de ${limitPct}% atingido", 17.sp, FontWeight.Bold, family = GeelyFont)
                    Txt("A recarga foi encerrada conforme configurado.", 12.5.sp, color = T.c.muted)
                }
            }

            Txt(
                "Deseja manter o limite de ${limitPct}% para a próxima recarga ou voltar para o padrão 100%?",
                14.sp,
                color = T.c.ink,
                lineHeight = 19.sp,
            )

            // Barra regressiva visual de 30s
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(T.c.track)) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth((secLeft / 30f).coerceIn(0f, 1f))
                            .clip(CircleShape)
                            .background(T.c.blue)
                    )
                }
                Txt(
                    "Sem resposta, voltará para 100% automaticamente em ${secLeft}s",
                    11.5.sp,
                    FontWeight.Medium,
                    T.c.muted,
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(T.c.card2)
                        .border(1.dp, T.c.line, RoundedCornerShape(12.dp))
                        .clickable { CarRepository.confirmKeepChargeLimit() },
                    contentAlignment = Alignment.Center,
                ) {
                    Txt("Manter ${limitPct}%", 14.sp, FontWeight.Bold, T.c.ink)
                }
                Box(
                    Modifier
                        .weight(1.2f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(T.c.batt)
                        .clickable { CarRepository.resetChargeLimitTo100(auto = false) },
                    contentAlignment = Alignment.Center,
                ) {
                    Txt("Voltar para 100%", 14.sp, FontWeight.Bold, Color.White)
                }
            }
        }
    }
}

/** .center — padding 4 8 30 22, gap 14; telas largas ocupam até a direita (padding 26). */
@Composable
private fun Center(state: AppState) {
    val v = state.view
    if (v == View.Cal) {
        Column(Modifier.fillMaxSize().padding(start = 22.dp, end = 26.dp, top = 8.dp, bottom = 10.dp)) { CalendarScreen(state) }
        return
    }
    val scroll = rememberScrollState()
    LaunchedEffect(v) { scroll.scrollTo(0) }
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(start = 22.dp, end = if (v.wide) 26.dp else 8.dp, top = 4.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        when (v) {
            View.Dash -> {}
            View.Trips -> TripsScreen(state)
            View.EnergyMon -> EnergyScreen(state)
            View.Cal -> {}
            View.Calc -> CalcScreen(state)
            View.CanIReach -> CanIReachScreen(state)
            View.ChargeV -> ChargeScreen(state)
            View.History -> HistoryScreen(state)
            View.Revisions -> RevisionsScreen(state)
            View.Settings -> SettingsScreen(state)
            View.Supply -> SupplyScreen(state)
            View.LiveTrip -> LiveTripScreen(state)
            View.LiveCharge -> LiveChargeScreen(state)
            is View.ChargeDetail -> ChargeDetailScreen(state, v.id)
            View.Stations -> StationsScreen(state)
            is View.StationForm -> StationFormScreen(state, v)
            View.Maint -> MaintenanceScreen(state)
            View.DiagLogs -> DiagLogsScreen(state)
            View.FieldTrackerV -> FieldTrackerScreen(state)
            View.About -> AboutScreen(state)
            View.Updates -> UpdatesScreen(state)
        }
    }
}

// ---------------- .left ----------------
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LeftColumn(state: AppState, reals: List<Pair<String, Float?>>) {
    val panelRangeKm by remember {
        CarRepository.state.map { it.panelRangeKm }.distinctUntilChanged()
    }.collectAsState(initial = null)
    val sections = remember {
        listOf(
            "CONDUÇÃO" to listOf(
                NavItem(View.Trips, "Percursos e consumo", Icon.Trips),
                NavItem(View.EnergyMon, "Monitor de energia", Icon.Energy),
                NavItem(View.Cal, "Calendário de uso", Icon.Cal),
            ),
            "AUTONOMIA & RECARGA" to listOf(
                NavItem(View.Calc, "Autonomia real", Icon.Gauge),
                NavItem(View.CanIReach, "Chego lá?", Icon.Route),
                NavItem(View.ChargeV, "Carregamento", Icon.Bolt),
                NavItem(View.History, "Histórico de recarga", Icon.History),
            ),
            "VEÍCULO & APP" to listOf(
                NavItem(View.Revisions, "Revisões (BR)", Icon.Wrench),
                NavItem(View.Settings, "Ajustes & Sobre", Icon.Settings),
            ),
        )
    }
    val cur = state.view.nav ?: state.view
    // Cabeçalho (km, chip, real) fica fixo; só o menu rola abaixo dele.
    Column(Modifier.width(262.dp).fillMaxHeight().padding(start = 24.dp, top = 6.dp)) {
        // Botão em destaque para voltar/abrir o Dash (mesma linguagem visual do botão de volta do Dash)
        Row(
            Modifier
                .padding(end = 24.dp, bottom = 6.dp)
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(T.c.blue)
                .clickable { state.go(View.Dash) }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconView(Icon.Dash, Color.White, 17.dp)
            Txt("Abrir Dash", 14.5.sp, FontWeight.Bold, Color.White, modifier = Modifier.weight(1f))
            Txt("›", 20.sp, FontWeight.Bold, Color.White)
        }
        // .range: 64px Barlow + "km" 20px. 5 toques seguidos abre Logs/Backup; toque longo abre Manutenção.
        var kmTaps by remember { mutableStateOf(0) }
        var kmLastTapMs by remember { mutableStateOf(0L) }
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontFamily = Barlow, fontSize = 62.sp, letterSpacing = (-1).sp, color = T.c.ink)) { append(panelRangeKm?.toString() ?: "--") }
                withStyle(SpanStyle(fontFamily = Inter, fontSize = 20.sp, color = T.c.ink)) { append(" km") }
            },
            Modifier.combinedClickable(
                onClick = {
                    val now = System.currentTimeMillis()
                    kmTaps = if (now - kmLastTapMs <= 2500L) kmTaps + 1 else 1
                    kmLastTapMs = now
                    if (kmTaps >= 5) {
                        kmTaps = 0
                        state.go(View.DiagLogs)
                    }
                },
                onLongClick = { kmTaps = 0; state.go(View.Maint) }
            ),
            style = BaseText.copy(lineHeight = 62.sp), maxLines = 1
        )
        // .chip: toque alterna entre Padrão e Dinâmico
        Box(Modifier.padding(top = 6.dp).clip(RoundedCornerShape(6.dp)).background(T.c.batt.copy(alpha = .16f))
            .clickable {
                val nextDyn = !state.dynamicMode
                state.toggleMode()
                CarRepository.setRangeModeDynamic(nextDyn)
            }.padding(horizontal = 10.dp, vertical = 2.dp)) {
            Txt(if (state.dynamicMode) "⇄ Dinâmico" else "⇄ Padrão", 12.sp, color = T.c.batt)
        }
        // .realr: as três autonomias reais lado a lado; toque abre a calculadora
        Row(Modifier.padding(top = 7.dp).fillMaxWidth().clickable { state.go(View.Calc) }, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            reals.forEach { (label, km) ->
                Column(Modifier.weight(1f)) {
                    val trLabel = I18n.t(label)
                    Txt(trLabel.replace(" ", "\n"), 11.5.sp, FontWeight.Medium, T.c.muted, lineHeight = 13.sp, maxLines = 2)
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(fontFamily = Barlow, fontSize = 17.5.sp, fontWeight = FontWeight.Medium, color = T.c.ink)) { append(km?.let { n0(it) } ?: "—") }
                            withStyle(SpanStyle(fontFamily = Inter, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = T.c.muted)) { append(" km") }
                        }, style = BaseText.copy(lineHeight = 19.sp), maxLines = 1
                    )
                }
            }
        }
        Txt("ver cálculo ›", 12.5.sp, FontWeight.Medium, T.c.blue, Modifier.padding(top = 2.dp).clickable { state.go(View.Calc) }, lineHeight = 16.sp)
        // .nav organizado em seções sutis aproveitando toda a altura com botões confortáveis ao toque
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 3.dp, end = 22.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(1.5.dp)
        ) {
            sections.forEachIndexed { sIdx, (secTitle, secItems) ->
                if (sIdx > 0) Spacer(Modifier.height(4.dp))
                Txt(
                    secTitle,
                    9.5.sp,
                    FontWeight.Bold,
                    T.c.muted.copy(alpha = 0.72f),
                    modifier = Modifier.padding(start = 13.dp, top = 1.dp, bottom = 1.dp),
                )
                secItems.forEach { it ->
                    val on = it.view == cur
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (on) T.c.card2 else Color.Transparent)
                            .then(if (on) Modifier.border(1.dp, T.c.line.copy(alpha = 0.45f), RoundedCornerShape(11.dp)) else Modifier)
                            .clickable { state.go(it.view) }
                            .padding(horizontal = 13.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        IconView(it.icon, if (on) T.c.blue else T.c.ink, 18.dp)
                        Txt(it.label, 14.5.sp, if (on) FontWeight.SemiBold else FontWeight.Medium, if (on) T.c.blue else T.c.ink, lineHeight = 18.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

// ---------------- .right (cartão de carga do app Geely) ----------------
@Composable
private fun RightColumn(state: AppState, modifier: Modifier) {
    val car by CarRepository.state.collectAsState()
    Box(modifier.fillMaxHeight()) {
        when (car.source) {
            Source.DEMO -> Box(Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 24.dp)) { Pill("Demonstração · sem carro", PillKind.TESTING) }
            Source.NONE -> Box(Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 24.dp)) { Pill("Sem dados do carro", PillKind.TESTING) }
            Source.CAR -> {}
        }
        Column(
            Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 124.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            NeonCell(car)
            FillLine(state, car)
            // Carro + status formam um bloco só. O bloco ocupa o espaço que sobra,
            // então acompanha a altura da tela do carro.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val painter = painterResource(if (T.c.dark) R.drawable.car_ex2_night else R.drawable.car_ex2)
                val ar = painter.intrinsicSize.let { if (it != Size.Unspecified && it.height > 0f) it.width / it.height else 2f }
                // Tamanho do carro como antes (até 440 de largura e 284 de altura), reduzido só se a tela for baixa.
                val carH = minOf(284.dp, maxWidth.coerceAtMost(440.dp) / ar, (maxHeight - 40.dp).coerceAtLeast(0.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        painter, "Carro EX2 transparente, visto de lado",
                        Modifier.size(carH * ar, carH),
                        contentScale = ContentScale.Fit
                    )
                    CcStat(car)
                }
            }
            CcInfo(car, Modifier.fillMaxWidth().padding(top = 8.dp))
        }
        // .badges
        val ver by state.db.version.collectAsState()
        val cpk = remember(ver, car.soc) { state.db.costPerKm(currentSocPct = car.soc) }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Txt(cpk?.let { "Custo médio do km: ${money(it)}" } ?: "Custo médio do km aparece depois das primeiras viagens", 13.sp, color = T.c.muted)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Badge("Viagem ao vivo", if (car.isDriving) "${n0(car.speedKmh ?: 0f)} km/h" else "Aguardando você sair", Icon.Car, T.c.e2, Modifier.weight(1f)) { state.go(View.LiveTrip) }
            Badge(
                "Recarga ao vivo",
                when {
                    car.isCharging -> "Carregando · ${car.soc?.let { n1(it) } ?: "--"}%"
                    car.charge == Charge.COMPLETE -> "Carregamento concluído"
                    car.plugged -> "Conectado"
                    else -> "Carregador desconectado"
                }, Icon.BoltFill, T.c.batt, Modifier.weight(1f)
            ) { state.go(View.LiveCharge) }
            }
        }
    }
}

@Composable
private fun Badge(title: String, sub: String, icon: Icon, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(10.dp)).background(T.c.card2).clickable(onClick = onClick)
            .padding(start = 12.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        IconView(icon, color, 20.dp)
        Column(Modifier.weight(1f, fill = false)) {
            Txt(title, 13.sp, FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(bottom = 2.dp))
            Txt(sub, 11.sp, color = T.c.muted, maxLines = 1)
        }
    }
}

/** .cell — barra néon: kWh atual | trilho 196×40 | kWh total. */
@Composable
fun NeonCell(car: CarState) {
    val ctrl by CarRepository.chargeControl.collectAsState()
    val soc = car.soc?.coerceIn(0f, 100f)
    val s = soc ?: 0f
    val low = s < 20f
    val charging = car.isCharging
    val target = ctrl.effectiveLimitPct(car).toFloat()
    Row(Modifier.padding(top = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Txt(soc?.let { n1(it / 100f * Energy.CAPACITY_KWH) + " kWh" } ?: "-- kWh", 14.sp, FontWeight.SemiBold, T.c.batt, Modifier.widthIn(min = 66.dp), align = TextAlign.End, maxLines = 1)
        Box(
            Modifier.size(196.dp, 40.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF0D1511)).border(1.dp, Color(0xFF1D3326), RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val k = size.width / 196f
                if (charging) drawRect(
                    Brush.verticalGradient(listOf(Color(0x3864E182), Color(0x3D28AA46))), size = Size(size.width * target / 100f, size.height)
                )
                val w = size.width * s / 100f
                if (w > 0) {
                    val g = if (low) listOf(Color(0xFFE07A1F), Color(0xFFFFB24D)) else listOf(Color(0xFF1AA64F), Color(0xFF44E27A))
                    drawRoundRect(Brush.horizontalGradient(g, 0f, w), size = Size(w, size.height), cornerRadius = CornerRadius(15f * k))
                    drawRoundRect(
                        Brush.verticalGradient(listOf(Color(0x447BFF9F), Color.Transparent, Color(0x337BFF9F))),
                        size = Size(w, size.height), cornerRadius = CornerRadius(15f * k)
                    )
                }
                if (charging && target < 100f) {
                    val lx = size.width * target / 100f - 1f * k
                    drawRoundRect(Color(0xCCFFFFFF), Offset(lx, 4f * k), Size(2f * k, size.height - 8f * k), CornerRadius(2f * k))
                }
            }
            // Só roda animação de brilho quando REALMENTE carregando (0% CPU parado!)
            if (charging && s > 0f) {
                val sweepState = rememberInfiniteTransition(label = "nsw").animateFloat(
                    -58f, 224f, infiniteRepeatable(tween(1900, easing = LinearEasing)), label = "x"
                )
                Canvas(Modifier.fillMaxSize()) {
                    val k = size.width / 196f
                    val w = size.width * s / 100f
                    val x = sweepState.value * k
                    val sw = 52f * k
                    val l = x.coerceAtLeast(0f); val r = (x + sw).coerceAtMost(w)
                    if (r > l) drawRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, Color(0x8CFFFFFF), Color.Transparent), x, x + sw),
                        topLeft = Offset(l, 0f), size = Size(r - l, size.height)
                    )
                }
            }
            Text(
                soc?.let { "${n0(it)}%" } ?: "--%",
                style = BaseText.copy(
                    fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFFEAFFF0),
                    shadow = Shadow(Color(0x73000000), Offset(0f, 1.5f), 3f)
                )
            )
        }
        Txt(n1(Energy.CAPACITY_KWH) + " kWh", 14.sp, FontWeight.SemiBold, T.c.muted, Modifier.widthIn(min = 66.dp), maxLines = 1)
    }
}

/** Abaixo da barra: quanto falta para encher, quanto custa e o preço do kWh (toque para trocar). */
@Composable
fun FillLine(state: AppState, car: CarState) {
    val ver by state.db.version.collectAsState()
    val price = remember(ver) { state.db.baseKwhPrice() }
    var pick by remember { mutableStateOf(false) }
    val soc = car.soc?.coerceIn(0f, 100f)
    val need = soc?.let { ((100f - it) / 100f * Energy.CAPACITY_KWH).toDouble() }
    Column(Modifier.padding(top = 12.dp, bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            need == null -> Txt("Sem leitura da bateria", 13.sp, color = T.c.muted)
            need < .05 -> Txt("Bateria cheia", 13.sp, color = T.c.muted)
            else -> {
                Txt("Precisa de ${n1(need)} kWh pra ficar cheia", 13.sp, color = T.c.muted, maxLines = 1)
                Txt("custa ${money(need * price)} a R$ ${n2(price)}/kWh ▾", 13.sp, FontWeight.SemiBold, T.c.ink,
                    Modifier.clickable { pick = true }, maxLines = 1)
            }
        }
    }
    if (pick) BasePricePicker(state) { pick = false }
}

/** .ccStat — textos oficiais do app Geely (values-pt-rBR). */
@Composable
fun CcStat(car: CarState) {
    val green = Color(0xFF34C759); val grey = Color(0x4D000000).takeIf { !T.c.dark } ?: Color(0x4DFFFFFF); val red = Color(0xFFFF383C)
    val (plugTxt, plugC) = when (car.plug) {
        Plug.AC -> "Conectado (AC)" to green
        Plug.DC -> "Conectado (DC)" to green
        Plug.DISCHARGE -> "Fornecendo (V2L)" to green
        Plug.NONE -> "Carregador desconectado" to grey
        Plug.UNKNOWN -> "Carregador desconectado" to grey
    }
    val st: Pair<String, Color>? = when (car.charge) {
        Charge.CHARGING -> "Carregando" to green
        Charge.COMPLETE -> "Carregamento concluído" to green
        Charge.FAILED -> "Falha no carregamento rápido" to red
        Charge.SUSPENDED -> "Recarga pausada" to grey
        else -> null
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Dot(plugC); Txt(plugTxt, 16.sp)
        if (st != null && car.plug != Plug.NONE) { Spacer(Modifier.width(10.dp)); Dot(st.second); Txt(st.first, 16.sp) }
    }
}

@Composable private fun Dot(c: Color) = Box(Modifier.size(7.dp).clip(CircleShape).background(c))

/** .ccInfo — Potência | Corrente | Tempo restante (só carregando). */
@Composable
fun CcInfo(car: CarState, modifier: Modifier = Modifier) {
    val ctrl by CarRepository.chargeControl.collectAsState()
    val p = car.chargePowerKw ?: 0f
    val show = car.isCharging && p > 0f
    val soc = car.soc ?: 0f
    val need = (ctrl.effectiveLimitPct(car) - soc).coerceAtLeast(0f) / 100f * Energy.CAPACITY_KWH
    val mins = car.chargeEtaMin?.toInt() ?: if (p > 0) (need / p * 60).toInt() else 0
    val cur = kotlin.math.abs(car.chargeCurrentA ?: car.packCurrentA ?: 0f)
    val etaFinishTxt = if (mins > 0) {
        val finishMs = System.currentTimeMillis() + mins * 60_000L
        "Termina às ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(finishMs))}"
    } else "Tempo restante"
    Row(modifier.alpha(if (show) 1f else 0f).height(IntrinsicSize.Min)) {
        listOf(
            Triple(n1(p) + " kW", "Potência", Icon.Power),
            Triple(n1(cur) + " A", "Corrente", Icon.Wave),
            Triple(if (mins <= 0) "Quase lá" else if (mins < 60) "$mins min" else "${mins / 60} h ${(mins % 60).toString().padStart(2, '0')} min", etaFinishTxt, Icon.Clock),
        ).forEachIndexed { i, (v, l, ic) ->
            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(T.c.line))
            Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                IconView(ic, T.c.muted, 20.dp)
                Num(v, 23.sp, weight = FontWeight.Medium); Txt(l, 13.sp, color = T.c.muted)
            }
        }
    }
}
