package com.energiaex2.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.energiaex2.app.car.CarRepository
import com.energiaex2.app.car.CarState
import com.energiaex2.app.car.Plug
import com.energiaex2.app.data.ChargeSession
import com.energiaex2.app.data.ChargeSlice
import com.energiaex2.app.data.ChargeSlices
import com.energiaex2.app.data.Energy
import com.energiaex2.app.data.Station
import com.energiaex2.app.ui.AppState
import com.energiaex2.app.ui.Barlow
import com.energiaex2.app.ui.Card
import com.energiaex2.app.ui.CardHead
import com.energiaex2.app.ui.CDesc
import com.energiaex2.app.ui.ChartCard
import com.energiaex2.app.ui.Fld
import com.energiaex2.app.ui.Fl
import com.energiaex2.app.ui.Wheel
import kotlin.math.roundToInt
import com.energiaex2.app.ui.Act
import com.energiaex2.app.ui.AppDialog
import com.energiaex2.app.ui.PriceWheel
import com.energiaex2.app.ui.PriceWheelDialog
import com.energiaex2.app.ui.Ghost
import com.energiaex2.app.ui.Icon
import com.energiaex2.app.ui.IconView
import com.energiaex2.app.ui.Info
import com.energiaex2.app.ui.KV
import com.energiaex2.app.ui.LineChart
import com.energiaex2.app.ui.Lbl
import com.energiaex2.app.ui.Li
import com.energiaex2.app.ui.Muted
import com.energiaex2.app.ui.Num
import com.energiaex2.app.ui.Pill
import com.energiaex2.app.ui.PillKind
import com.energiaex2.app.ui.Res
import com.energiaex2.app.ui.RowItem
import com.energiaex2.app.ui.SocBar
import com.energiaex2.app.ui.Seg
import com.energiaex2.app.ui.Sig
import com.energiaex2.app.ui.Stat
import com.energiaex2.app.ui.Stats
import com.energiaex2.app.ui.Stepper
import com.energiaex2.app.ui.Sub
import com.energiaex2.app.ui.T
import com.energiaex2.app.ui.Tot
import com.energiaex2.app.ui.Txt
import com.energiaex2.app.ui.Tog
import com.energiaex2.app.ui.View
import com.energiaex2.app.ui.brl
import com.energiaex2.app.ui.dur
import com.energiaex2.app.ui.fmtIn
import com.energiaex2.app.ui.money
import com.energiaex2.app.ui.n0
import com.energiaex2.app.ui.n1
import com.energiaex2.app.ui.n2
import com.energiaex2.app.ui.parseBR
import kotlin.math.ceil
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.text.font.FontWeight as FW
import androidx.compose.foundation.layout.Box as LBox

fun priceTxt(st: Station) =
    if (st.price == 0.0 && st.fee == 0.0) "Grátis" else "${money(st.price)}/kWh" + if (st.fee > 0) " + ${money(st.fee)} de ativação" else " · sem taxa de ativação"

/**
 * Lista de eletropostos cadastrados, usada em todo lugar que escolhe um eletroposto:
 * recarga em andamento (popup e tela ao vivo) e preço do kWh das contas.
 * [onPick] recebe o id, ou null para "sem eletroposto (preço padrão)".
 * Com [autoRow], mostra também "Último eletroposto usado" ([onAuto]).
 */
@Composable
fun StationPicker(
    state: AppState, title: String, sub: String, current: String?,
    onPick: (String?) -> Unit, onDone: () -> Unit,
    newFor: Long? = null, autoRow: Boolean = false, autoOn: Boolean = false, onAuto: (() -> Unit)? = null,
    closeLabel: String = "Agora não", onTrip: (() -> Unit)? = null, tripPrice: Double? = null,
) {
    val db = state.db
    val ver by db.version.collectAsState()
    val stations = remember(ver) { db.stations() }
    AppDialog(onDismissRequest = onDone) {
        Column(
            Modifier.width(340.dp).clip(RoundedCornerShape(14.dp)).background(T.c.card).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Txt(title, 16.sp, FontWeight.Medium)
            Muted(sub, 13.sp)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(T.c.track)) {
                if (autoRow) Row(
                    Modifier.fillMaxWidth().clickable { onAuto?.invoke(); onDone() }
                        .background(if (autoOn) T.c.card2 else Color.Transparent).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Txt("Último eletroposto usado", 14.sp, if (autoOn) FontWeight.SemiBold else FontWeight.Normal)
                        Muted("Automático: vale a recarga mais recente", 12.sp)
                    }
                    if (autoOn) Txt("✓", 14.sp, color = T.c.blue)
                }
                (listOf<Station?>(null) + stations).forEach { x ->
                    val on = !autoOn && tripPrice == null && x?.id == current
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(x?.id); onDone() }
                            .background(if (on) T.c.card2 else Color.Transparent).padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Txt(x?.name ?: "Sem eletroposto (preço padrão)", 14.sp, if (on) FontWeight.SemiBold else FontWeight.Normal)
                            if (x != null) Muted(priceTxt(x), 12.sp)
                        }
                        if (on) Txt("✓", 14.sp, color = T.c.blue)
                    }
                }
            }
            Ghost("+ Cadastrar um eletroposto", pri = true, modifier = Modifier.fillMaxWidth()) {
                onDone(); state.go(View.StationForm(null, state.view, assignTo = newFor))
            }
            if (onTrip != null) Ghost(
                tripPrice?.let { "Carga de viagem · ${money(it)}/kWh" } ?: "Carga de viagem",
                modifier = Modifier.fillMaxWidth(),
            ) { onTrip(); onDone() }
            Ghost(closeLabel, modifier = Modifier.fillMaxWidth(), onClick = onDone)
        }
    }
}

/** Eletroposto das contas (linha sob a bateria, card de viagem e comparação com combustão). */
@Composable
fun BasePricePicker(state: AppState, onDone: () -> Unit) {
    val db = state.db
    val ver by db.version.collectAsState()
    val raw = remember(ver) { db.baseStationRaw() }
    StationPicker(
        state, "Eletroposto da conta",
        "O preço do kWh deste eletroposto vale para as contas do app. Ao escolher um eletroposto durante a recarga, ele vale também para ela.",
        current = raw?.takeIf { it.isNotEmpty() }, onPick = { db.setBaseStation(it) }, onDone = onDone,
        autoRow = true, autoOn = raw == null, onAuto = { db.clearBaseStation() }, closeLabel = "Fechar",
    )
}

/** Opção "Viagem" da recarga: o preço do kWh do posto usado na viagem, só para esta recarga. */
@Composable
fun TripPricePicker(state: AppState, chargeId: Long, onDone: () -> Unit) {
    val db = state.db
    val start = remember(chargeId) { db.charge(chargeId)?.tripPrice ?: db.baseKwhPrice() }
    PriceWheelDialog(
        "Preço do kWh desta viagem", start, 5,
        onPick = { db.setChargeTrip(chargeId, Math.round(it * 100) / 100.0); onDone() },
        onDismiss = onDone,
    )
}

// ---------------- Carregamento ----------------
@Composable
fun ChargeScreen(state: AppState) {
    val db = state.db
    val car by CarRepository.state.collectAsState()
    val ctrl by CarRepository.chargeControl.collectAsState()
    val ver by db.version.collectAsState()
    var subTab by rememberSaveable { mutableStateOf("charge") }

    Seg(listOf("charge" to "Recarga", "slices" to "Fatia de carga"), subTab, { subTab = it })

    if (subTab == "slices") {
        ChargeSlicesTab(state, car, ver)
        return
    }

    val active = remember(ver) { db.activeCharge() }
    val stations = remember(ver) { db.stations() }
    val count = remember(ver) { db.charges().size }
    val effLimit = ctrl.effectiveLimitPct(car)

    Lbl("Configuração de carga")
    Card {
        CardHead("Limite de carga", tip = "chargeLimit") {
            Num("${ctrl.limitPct}%", 18.sp, T.c.blue, weight = FontWeight.SemiBold)
        }
        Seg(
            options = listOf(80 to "80%", 85 to "85%", 90 to "90%", 95 to "95%", 100 to "100%"),
            selected = ctrl.limitPct,
            onSelect = { CarRepository.setChargeLimit(it) },
            sm = true,
            fullw = true,
            modifier = Modifier.padding(top = 10.dp),
        )
        if (ctrl.fullChargeThisSession) {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Calibração 100%", PillKind.BLUE)
                Muted("Esta recarga vai até 100% para equilibrar a bateria", 12.sp)
            }
        }

        val periodicEnabled = ctrl.limitPct < 100
        Box(Modifier.fillMaxWidth().padding(vertical = 12.dp).height(1.dp).background(T.c.line))
        Row(
            Modifier.fillMaxWidth().alpha(if (periodicEnabled) 1f else 0.45f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Txt("Carga completa periódica", 14.5.sp, FontWeight.Medium)
                Muted("Às vezes carrega até 100% para equilibrar a bateria", 12.sp)
            }
            Tog(ctrl.fullPeriodicEnabled, enabled = periodicEnabled) { CarRepository.setChargeFullPeriodic(it) }
        }

        val daysEnabled = periodicEnabled && ctrl.fullPeriodicEnabled
        Column(Modifier.fillMaxWidth().padding(top = 10.dp).alpha(if (daysEnabled) 1f else 0.45f)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Txt("Carga completa a cada", 13.sp, color = T.c.muted, modifier = Modifier.weight(1f))
                if (ctrl.lastFullMs > 0L) {
                    val daysAgo = ((System.currentTimeMillis() - ctrl.lastFullMs) / 86_400_000L).coerceAtLeast(0L)
                    Muted(if (daysAgo == 0L) "Última 100%: hoje" else "Última 100%: há ${daysAgo}d", 11.5.sp)
                }
            }
            Seg(
                options = listOf(7 to "7 dias", 14 to "14 dias", 30 to "30 dias"),
                selected = ctrl.fullPeriodicDays,
                onSelect = { CarRepository.setChargeFullDays(it) },
                sm = true,
                fullw = true,
                enabled = daysEnabled,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        Box(Modifier.fillMaxWidth().padding(vertical = 12.dp).height(1.dp).background(T.c.line))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Txt("Supereconômico", 14.5.sp, FontWeight.Medium)
                    Info("superSaving")
                }
                Muted("Modo ECO, ar desligado, máx. 90 km/h", 12.sp)
            }
            Tog(car.superSavingOn == true) { CarRepository.setSuperSaving(it) }
        }

        val nowSoc = car.soc
        val toLimit = nowSoc?.let { ((effLimit - it).coerceAtLeast(0f) / 100f * Energy.CAPACITY_KWH) }
        Stats(listOf(
            Stat(car.acCurrentLimitA?.let { "$it A" } ?: "—", "Corrente AC configurada"),
            Stat(toLimit?.let { n1(it) + " kWh" } ?: "—", "Falta até o limite ($effLimit%)"),
        ), two = true)
    }

    Lbl("Recarga agora")
    if (car.isCharging) {
        Card(outline = T.c.batt) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Carregando", PillKind.LIVE)
                Pill(if (active?.type == "DC" || car.plug == Plug.DC) "DC" else "AC", PillKind.BLUE)
                active?.let { act ->
                    val stName = stations.firstOrNull { it.id == act.stationId }?.name
                        ?: if (act.tripPrice != null) "Viagem" else "Sem eletroposto"
                    Muted("$stName · há ${dur(act.hours())}", 13.sp)
                }
                Spacer(Modifier.weight(1f))
                Ghost("Parar carga", danger = true) { CarRepository.stopCharging() }
                Ghost("Ao vivo ›", pri = true) { state.go(View.LiveCharge) }
            }
            val soc = car.soc
            val need = soc?.let { (effLimit - it).coerceAtLeast(0f) / 100f * 39.4f }
            val mins = car.chargeEtaMin ?: car.chargePowerKw?.takeIf { it > 0 }?.let { p -> need?.let { it / p * 60 } }
            KV(listOf(
                Stat(car.chargePowerKw?.let { n2(it) + " kW" } ?: "—", "Potência da tomada", tip = "wallPower"),
                Stat(soc?.let { n1(it) + "%" } ?: "—", "Bateria"),
                Stat(active?.let { n2(it.kwh) + " kWh" } ?: "—", "Energia", tip = "energy"),
                Stat(car.chargeCurrentA?.let { n1(it) + " A" } ?: "—", "Corrente na bateria", tip = "battCurrent"),
                Stat(car.obcEfficiencyPct?.let { n0(it) + "%" } ?: "—", "Eficiência do carregador", tip = "obc"),
                Stat(mins?.let { dur(it / 60.0) } ?: "—", "Até $effLimit%"),
            ), cols = 3, top = 12.dp)
        }
    } else {
        Card {
            Txt(if (car.plugged) "Conectado, sem carregar" else "Sem recarga agora", 15.sp, FontWeight.Medium)
            CDesc("Quando você conectar o carro, a recarga aparece aqui e é gravada sozinha.")
        }
    }

    val v2lActive = car.isV2lActive
    val v2lReady = car.isV2lCableReady
    val v2lPct = car.v2lProtectPct
    val v2lStatus = when {
        v2lActive -> "Fornecendo energia"
        v2lReady -> "Cabo de descarga conectado"
        else -> "Cabo de descarga não conectado"
    }
    Lbl("Saída de energia (V2L)")
    Card(outline = if (v2lActive) T.c.batt else null) {
        CardHead("Fornecimento externo", tip = "v2l") {
            if (v2lActive) Pill("Ativo", PillKind.LIVE)
            Ghost("Detalhes ›") { state.go(View.Supply) }
        }
        Txt(
            v2lStatus,
            13.5.sp,
            weight = if (v2lActive || v2lReady) FontWeight.Medium else FontWeight.Normal,
            color = if (v2lActive) T.c.batt else if (v2lReady) T.c.ink else T.c.muted,
            modifier = Modifier.padding(top = 6.dp),
        )
        Act(
            text = if (v2lActive) "Parar saída de energia" else "Iniciar saída de energia",
            pri = !v2lActive,
            danger = v2lActive,
            enabled = v2lActive || v2lReady,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        ) {
            CarRepository.setV2lEnabled(!v2lActive)
        }

        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt("Parar com bateria em", 13.sp, color = T.c.muted, modifier = Modifier.weight(1f))
            Muted(v2lPct?.let { "$it%" } ?: "—", 12.5.sp)
        }
        Seg(
            options = listOf(20 to "20%", 30 to "30%", 40 to "40%", 50 to "50%"),
            selected = v2lPct ?: 20,
            onSelect = { CarRepository.setV2lProtectPct(it) },
            sm = true,
            fullw = true,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (v2lActive || (car.v2lPowerKw ?: 0f) > 0.01f) {
            KV(listOf(
                Stat(car.v2lPowerKw?.let { "${n2(it)} kW" } ?: "—", "Potência"),
                Stat(car.v2lVoltageV?.let { "${n0(it)} V" } ?: "—", "Tensão"),
                Stat(car.v2lCurrentA?.let { "${n1(it)} A" } ?: "—", "Corrente"),
            ), cols = 3, top = 12.dp)
        }
    }

    Lbl("Eletropostos")
    RowItem("Eletropostos", "${stations.size} cadastrado${if (stations.size == 1) "" else "s"} · preço por kWh e taxa de ativação",
        leading = { IconView(Icon.Station, T.c.ink, 22.dp) }, tip = "stations", chevron = true, onClick = { state.go(View.Stations) })
    RowItem("Histórico de recarga", "$count recarga${if (count == 1) "" else "s"} gravada${if (count == 1) "" else "s"}",
        leading = { IconView(Icon.History, T.c.ink, 22.dp) }, chevron = true, onClick = { state.go(View.History) })
    RowItem(
        "Fornecimento",
        "$v2lStatus${v2lPct?.let { " · proteção em $it%" } ?: ""}",
        leading = { IconView(Icon.Plug, T.c.ink, 22.dp) },
        chevron = true,
        onClick = { state.go(View.Supply) },
    )
}

// ---------------- Fatia de carga (FIFO por abastecimento) ----------------
@Composable
private fun ChargeSlicesTab(state: AppState, car: CarState, ver: Int) {
    val db = state.db
    val snap = remember(ver, car.soc) { ChargeSlices.compute(db, car.soc) }
    val cpk = remember(ver, car.soc) { db.costPerKm(currentSocPct = car.soc) }
    val activeColor = Color(snap.activeSliceColorArgb)

    Lbl("Fatia de carga")
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Txt("Valor na bateria agora", 16.sp, FontWeight.Medium)
            Info("chargeSlices")
            Spacer(Modifier.weight(1f))
            if (snap.activeSlices.isNotEmpty()) {
                Row(
                    Modifier.clip(RoundedCornerShape(6.dp)).background(activeColor.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(Modifier.size(7.dp).clip(RoundedCornerShape(4.dp)).background(activeColor))
                    Txt("Em uso: ${snap.activeSliceLabel}", 11.5.sp, FontWeight.Medium, activeColor, maxLines = 1)
                }
            }
        }

        // Valor em dinheiro da energia que está na bateria do carro atualmente
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Num(brl(snap.totalValueBrl), 36.sp, T.c.batt)
            Column(Modifier.padding(bottom = 5.dp)) {
                Txt("${n1(snap.totalKwh)} kWh na bateria (${n1(snap.totalSocPct)}%)", 13.sp, FontWeight.Medium)
                Muted("Soma exata do saldo restante de cada fatia", 11.5.sp)
            }
        }

        // Barra visual fatiada (0% a 100%) com uma cor por abastecimento
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier.fillMaxWidth().height(28.dp).clip(RoundedCornerShape(9.dp)).background(T.c.track)
        ) {
            Row(Modifier.fillMaxWidth().fillMaxHeight()) {
                snap.activeSlices.forEach { sl ->
                    val frac = (sl.remainingPct / 100f).coerceIn(0.005f, 1f)
                    val segColor = Color(sl.colorArgb)
                    Box(
                        Modifier.weight(frac).fillMaxHeight().background(segColor)
                            .padding(horizontal = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (sl.remainingPct >= 9f) {
                            Txt("${n0(sl.remainingPct)}%", 11.sp, FontWeight.Bold, Color.White, maxLines = 1)
                        }
                    }
                }
                val emptyPct = (100f - snap.totalSocPct).coerceAtLeast(0f)
                if (emptyPct > 0.2f) {
                    Spacer(Modifier.weight(emptyPct / 100f))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("0%", "25%", "50%", "75%", "100%").forEach { Muted(it, 11.sp) }
        }

        KV(
            listOf(
                Stat("${money(snap.activePricePerKwh)}/kWh", "Tarifa em uso agora", color = activeColor),
                Stat(cpk?.let { "${money(it)}/km" } ?: "—", "Custo real do km"),
                Stat("${money(snap.weightedPricePerKwh)}/kWh", "Média na bateria"),
            ),
            cols = 3,
            top = 14.dp,
        )
        CDesc(
            "As fatias são consumidas por ordem de chegada: quando acabar a 1ª fatia, o custo do km passa automaticamente para a tarifa da próxima.",
            Modifier.padding(top = 8.dp),
        )
    }

    Lbl("Fatias ativas na bateria", trailing = { Muted("${snap.activeSlices.size} ${if (snap.activeSlices.size == 1) "fatia" else "fatias"}", 12.sp) })
    if (snap.activeSlices.isEmpty()) {
        Card {
            Muted("Bateria zerada ou sem leitura no momento. Assim que houver energia ou uma recarga gravada, as fatias aparecem aqui.")
        }
    } else {
        Card(padding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
            snap.activeSlices.forEachIndexed { idx, sl ->
                SliceRow(
                    sl = sl,
                    inUseNow = idx == 0,
                    exhausted = false,
                    avgKwhPerKm = snap.avgKwhPerKm,
                    last = idx == snap.activeSlices.lastIndex,
                    onClick = sl.chargeId?.let { cid -> { state.go(View.ChargeDetail(cid)) } },
                )
            }
        }
    }

    if (snap.exhaustedSlices.isNotEmpty()) {
        Lbl("Últimas fatias esgotadas")
        Card(padding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
            snap.exhaustedSlices.forEachIndexed { idx, sl ->
                SliceRow(
                    sl = sl,
                    inUseNow = false,
                    exhausted = true,
                    avgKwhPerKm = snap.avgKwhPerKm,
                    last = idx == snap.exhaustedSlices.lastIndex,
                    onClick = sl.chargeId?.let { cid -> { state.go(View.ChargeDetail(cid)) } },
                )
            }
        }
    }
}

@Composable
private fun SliceRow(
    sl: ChargeSlice,
    inUseNow: Boolean,
    exhausted: Boolean,
    avgKwhPerKm: Double,
    last: Boolean,
    onClick: (() -> Unit)?,
) {
    val c = Color(sl.colorArgb)
    val estRemKm = if (!exhausted && avgKwhPerKm > 0.01) (sl.remainingKwh / avgKwhPerKm).toFloat() else 0f
    Column {
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(vertical = 11.dp, horizontal = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(12.dp, 32.dp).clip(RoundedCornerShape(4.dp)).background(if (exhausted) c.copy(alpha = 0.35f) else c))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Txt(sl.label, 14.5.sp, FontWeight.SemiBold, if (exhausted) T.c.muted else T.c.ink, maxLines = 1)
                        if (sl.type == "AC" || sl.type == "DC") Pill(sl.type, if (sl.type == "DC") PillKind.DC else PillKind.BLUE)
                        if (inUseNow) Pill("Em uso", PillKind.LIVE)
                        if (exhausted) Pill("Esgotada", PillKind.TESTING)
                    }
                    val detail = buildString {
                        append("${money(sl.pricePerKwh)}/kWh")
                        if (!sl.isResidual) {
                            append(" · ${n0(sl.soc0)}% → ${n0(sl.soc1)}%")
                            append(" · ${dayLabel(sl.startMs)}")
                        } else {
                            append(" · saldo anterior às recargas gravadas")
                        }
                        if (!exhausted) {
                            if (sl.kmMade >= 0.5f) append(" · ${n1(sl.kmMade)} km feitos")
                            if (estRemKm >= 1f) append(" · ~${n0(estRemKm)} km restantes")
                        } else {
                            sl.realCostPerKm?.let { append(" · ${money(it)}/km") }
                        }
                    }
                    Muted(detail, 12.sp, Modifier.padding(top = 2.dp))
                }
                Column(horizontalAlignment = Alignment.End) {
                    if (exhausted) {
                        Num(if (sl.kmMade >= 0.5f) "${n1(sl.kmMade)} km" else "0 km", 16.sp, T.c.ink, weight = FontWeight.SemiBold)
                        Muted("100% usada", 11.5.sp)
                    } else {
                        Num(brl(sl.remainingValueBrl), 17.sp, weight = FontWeight.SemiBold)
                        Muted("${n1(sl.remainingPct)}% · ${n1(sl.remainingKwh)} kWh", 11.5.sp)
                    }
                }
            }
            if (!exhausted) {
                val remainFrac = (1f - sl.consumedFraction).coerceIn(0f, 1f)
                Spacer(Modifier.height(7.dp))
                Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(T.c.track)) {
                    Box(Modifier.fillMaxWidth(remainFrac).fillMaxHeight().background(c))
                }
            }
        }
        if (!last) Box(Modifier.fillMaxWidth().height(1.dp).background(T.c.line))
    }
}

// ---------------- Histórico de recarga ----------------
@Composable
fun HistoryScreen(state: AppState) {
    val db = state.db
    val ver by db.version.collectAsState()
    val car by CarRepository.state.collectAsState()
    var range by rememberSaveable { mutableStateOf("30d") }
    val all = remember(ver) { db.charges() }
    val stations = remember(ver) { db.stations() }
    val dp = remember(ver) { db.defaultPrice }
    val sliceSnap = remember(ver, car.soc) { ChargeSlices.compute(db, car.soc) }
    val now = System.currentTimeMillis()
    val since = when (range) {
        "today" -> java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0) }.timeInMillis
        "7d" -> now - 7 * 86_400_000L
        "30d" -> now - 30 * 86_400_000L
        else -> 0L
    }
    val list = all.filter { it.startMs >= since }
    val kmPeriod = db.trips(since).filter { !it.active }.sumOf { it.km.toDouble() }
    val none = list.count { s -> stations.none { it.id == s.stationId } && s.paid == null }

    Lbl("Resumo do período", trailing = { Muted("banco: ${all.size} recargas", 12.sp) })
    Card {
        Seg(listOf("today" to "Hoje", "7d" to "7 dias", "30d" to "30 dias", "all" to "Tudo"), range, { range = it })
        Tot(listOf(
            Stat("${list.size}", "Recargas"),
            Stat("${n1(list.sumOf { it.kwh })} kWh", "Energia"),
            Stat(money(list.sumOf { db.costOf(it, stations, dp) }), "Custo"),
            Stat(kmPeriod.let { km -> if (km >= 1.0) "${n0(km)} km" else "—" }, "Rodados"),
        ))
    }
    if (none > 0) Card(outline = T.c.test) {
        Txt("$none recarga${if (none > 1) "s" else ""} sem eletroposto", 15.sp, FontWeight.Medium)
        CDesc("Toque na recarga e escolha o eletroposto para o custo sair certo")
    }
    Lbl("Recargas", trailing = { Muted("${list.size} no período", 12.sp) })
    if (list.isEmpty()) Card { Muted(if (all.isEmpty()) "Nenhuma recarga gravada ainda. Na próxima vez que você carregar, ela aparece aqui." else "Nenhuma recarga neste período.") }
    else Card(padding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
        list.forEachIndexed { i, s ->
            SessionRow(
                s = s,
                st = stations.firstOrNull { it.id == s.stationId },
                cost = db.costOf(s, stations, dp),
                slice = sliceSnap.byChargeId[s.id],
                last = i == list.lastIndex,
            ) { state.go(View.ChargeDetail(s.id)) }
        }
    }
    all.firstOrNull { it.type == "DC" && !it.active }?.let { dc ->
        RowItem("Relatório de recarga rápida", "Última recarga DC: ${dayLabel(dc.startMs).lowercase()} · ${n0(dc.soc0)}% → ${n0(dc.soc1)}%", chevron = true, onClick = { state.go(View.ChargeDetail(dc.id)) })
    }
}

/** .sess — linha de recarga com AC/DC, energia, barra, km rodados com a carga e custo. */
@Composable
private fun SessionRow(s: ChargeSession, st: Station?, cost: Double, slice: ChargeSlice?, last: Boolean, onClick: () -> Unit) {
    Column {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(s.type, if (s.type == "DC") PillKind.DC else PillKind.BLUE)
                Txt(dayLabel(s.startMs), 14.sp)
                Txt("${hm(s.startMs)} – ${s.endMs?.let(::hm) ?: "agora"}", 12.5.sp, color = T.c.muted)
                if (s.active) Pill("Agora", PillKind.LIVE)
                Spacer(Modifier.weight(1f))
                slice?.let { sl ->
                    val kmTxt = when {
                        sl.kmMade >= 0.5f && sl.exhausted -> "${n1(sl.kmMade)} km feitos"
                        sl.kmMade >= 0.5f -> "${n1(sl.kmMade)} km · em uso"
                        !sl.exhausted -> "em uso"
                        else -> null
                    }
                    if (kmTxt != null) Txt(kmTxt, 12.sp, FontWeight.SemiBold, if (sl.exhausted) T.c.e2 else T.c.batt)
                }
            }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.width(110.dp), verticalAlignment = Alignment.Bottom) { Num(n1(s.kwh), 24.sp); Txt(" kWh", 12.sp, color = T.c.muted, modifier = Modifier.padding(bottom = 3.dp)) }
                Column(Modifier.weight(1f)) {
                    Row {
                        Txt("Bateria ${n0(s.soc0)}% → ${n0(s.soc1)}%", 12.sp, color = T.c.muted, modifier = Modifier.weight(1f))
                        Txt(dur(s.hours()), 12.sp, color = T.c.muted)
                    }
                    SocBar(s.soc0, s.soc1, T.c.batt)
                    Row(Modifier.padding(top = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (st != null) Pill(st.name, PillKind.ST) else Pill("Sem eletroposto", PillKind.TESTING)
                        Spacer(Modifier.width(6.dp)); Txt(s.place, 12.sp, color = T.c.muted, maxLines = 1, modifier = Modifier.weight(1f))
                        Txt(s.endReason ?: "", 12.sp, color = T.c.muted, maxLines = 1)
                    }
                }
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(106.dp)) {
                    Num(brl(cost), 18.sp, weight = FontWeight.Medium)
                    val cpkTxt = slice?.realCostPerKm?.let { "${money(it)}/km" }
                        ?: if (s.paid != null) "valor pago" else "custo"
                    Muted(cpkTxt, 11.5.sp)
                }
            }
        }
        if (!last) Box(Modifier.fillMaxWidth().height(1.dp).background(T.c.line))
    }
}

// ---------------- Detalhe da recarga ----------------
@Composable
fun ChargeDetailScreen(state: AppState, id: Long) = key(id) { ChargeDetail(state, id) }

@Composable
private fun ChargeDetail(state: AppState, id: Long) {
    val db = state.db
    val ver by db.version.collectAsState()
    val car by CarRepository.state.collectAsState()
    val s = remember(ver, id) { db.charge(id) } ?: run { Sub("Recarga não encontrada", { state.go(View.History) }); return }
    val stations = remember(ver) { db.stations() }
    val samples = remember(id, ver) { db.samples(id) }
    val slice = remember(ver, car.soc, id) { ChargeSlices.compute(db, car.soc).byChargeId[id] }
    val st = stations.firstOrNull { it.id == s.stationId }
    val dp = db.defaultPrice
    val price = st?.price ?: dp; val fee = st?.fee ?: 0.0
    val h = s.hours().coerceAtLeast(1 / 60.0)

    Sub(
        st?.name ?: "Sem eletroposto", { state.go(View.History) },
        small = "${s.type} · ${dayLabel(s.startMs)} · ${hm(s.startMs)} – ${s.endMs?.let(::hm) ?: "agora"}${if (s.place.isNotBlank()) " · " + s.place else ""}${s.endReason?.let { " · $it" } ?: ""}",
        extras = { Pill(s.type, if (s.type == "DC") PillKind.DC else PillKind.BLUE) }
    )

    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        // coluna 1 (270px)
        Column(Modifier.width(270.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Card {
                CTitleRow("Energia", "energy")
                Row(verticalAlignment = Alignment.Bottom) { Num(n2(s.kwh), 40.sp, T.c.batt); Txt(" kWh", 14.sp, color = T.c.muted, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)) }
                KV(listOf(
                    Stat("${n0(s.soc0)}% → ${n0(s.soc1)}%", "Bateria"),
                    Stat("+${n0(s.soc1 - s.soc0)}%", "Ganhou", T.c.batt),
                ), cols = 2, top = 10.dp)
                KV(listOf(Stat(dur(h), "Duração")), cols = 1, top = 10.dp)
            }
            Card {
                CTitleRow("Custo", "cost")
                Num(brl(db.costOf(s, stations, dp)), 30.sp, modifier = Modifier.padding(top = 6.dp))
                CostLine("${n1(s.kwh)} kWh × ${money(price)}${if (st == null) " (padrão)" else ""}", money(s.kwh * price))
                CostLine("Taxa de ativação", if (fee > 0) money(fee) else "—")
                if (s.paid != null) CostLine("Valor pago (vale este)", money(s.paid), true) else CostLine("Total", money(s.kwh * price + fee), true)
            }
            if (slice != null) {
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Txt("Rendimento desta recarga", 15.5.sp)
                        Spacer(Modifier.weight(1f))
                        Pill(if (slice.exhausted) "Esgotada" else "Em uso", if (slice.exhausted) PillKind.TESTING else PillKind.LIVE)
                    }
                    KV(listOf(
                        Stat("${n1(slice.kmMade)} km", if (slice.exhausted) "Total rodado" else "Rodados até agora", T.c.e2),
                        Stat(slice.realCostPerKm?.let { "${money(it)}/km" } ?: "—", "Custo real/km"),
                        Stat(slice.realKmPerKwh?.let { "${n1(it)} km/kWh" } ?: "—", "Rendimento"),
                        Stat(if (slice.exhausted) "0%" else "${n1(slice.remainingPct)}%", "Resta na bateria"),
                    ), cols = 2, top = 10.dp)
                }
            }
            Card {
                Txt("Potência e velocidade", 16.sp)
                KV(listOf(
                    Stat("${n1(s.kwh / h)} kW", "Média"), Stat("${n1(s.peakKw)} kW", "Pico", T.c.batt),
                    Stat("${n1(s.kwh / h)} kWh/h", "Energia por hora"), Stat("+${n1((s.soc1 - s.soc0) / h)} %/h", "Bateria por hora", tip = "socRate"),
                ), cols = 2, top = 12.dp)
            }
            Card {
                Txt("Quando", 16.sp)
                Li("Início", right = dateTime(s.startMs), last = false)
                Li("Fim", right = s.endMs?.let(::dateTime) ?: "em andamento", last = true)
            }
        }
        // coluna 2 (1fr): gráficos
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (samples.size < 2) Card { Muted("Os gráficos aparecem com as amostras gravadas a cada 10 s durante a recarga.") }
            else {
                val x = listOf("início", dur(h / 3), dur(h * 2 / 3), dur(h))
                val p = samples.map { it.powerKw ?: 0f }; val so = samples.mapNotNull { it.soc }
                val cur = samples.map { it.currentA ?: 0f }; val u = samples.mapNotNull { it.voltageV }
                ChartCard("Potência da recarga", "kW") { LineChart(p, 0f, if (s.type == "DC") ceil(p.max() / 10f) * 10f else 8f, T.c.batt, 470f, 110f, x) }
                if (so.size > 1) ChartCard("Bateria", "%") { LineChart(so, (so.min() / 10).toInt() * 10f, 100f, T.c.e2, 470f, 110f, x) }
                ChartCard("Corrente na bateria", "A") { LineChart(cur, 0f, ceil(maxOf(1f, cur.max()) / 10f) * 10f, T.c.e4, 470f, 110f, x) }
                if (u.size > 1) ChartCard("Tensão da bateria", "V") { LineChart(u, (u.min() / 10).toInt() * 10f, (u.max() / 10 + 1).toInt() * 10f, T.c.e3, 470f, 110f, x) }
            }
        }
        // coluna 3 (250px): eletroposto e local
        Column(Modifier.width(250.dp)) {
            Card {
                CTitleRow("Eletroposto e local", "stations")
                Spacer(Modifier.height(4.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(T.c.track)) {
                    (listOf<Station?>(null) + stations).forEach { x ->
                        val on = x?.id == s.stationId
                        Row(Modifier.fillMaxWidth().clickable { db.setChargeStation(s.id, x?.id) }
                            .background(if (on) T.c.card2 else Color.Transparent).padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Txt(x?.name ?: "Sem eletroposto (preço padrão)", 13.5.sp, if (on) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.weight(1f))
                            if (on) Txt("✓", 14.sp, color = T.c.blue)
                        }
                    }
                }
                CDesc(st?.let(::priceTxt) ?: "Usa o preço padrão de ${money(dp)}/kWh")
                Ghost("+ Cadastrar eletroposto", modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) { state.go(View.StationForm(null, View.ChargeDetail(s.id), assignTo = s.id)) }
                Fld("Local da recarga", s.place, "Ex.: subsolo, vaga 12", top = 12.dp) { db.setChargePlace(s.id, it) }
                Fld("Valor pago (opcional)", s.paid?.let(::fmtIn) ?: "", "Vazio = calcular", androidx.compose.ui.text.input.KeyboardType.Decimal, top = 10.dp) {
                    val v = parseBR(it); db.setChargePaid(s.id, if (v == null || v < 0) null else v)
                }
                CDesc("Se digitar o valor pago, ele vale no lugar do cálculo.", Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun CTitleRow(t: String, tip: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Txt(t, 16.sp); Info(tip) }
}

@Composable
private fun CostLine(a: String, b: String, total: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Txt(a, 13.5.sp, if (total) FontWeight.SemiBold else FontWeight.Normal, if (total) T.c.ink else T.c.muted, Modifier.weight(1f))
        Txt(b, 13.5.sp, if (total) FontWeight.SemiBold else FontWeight.Normal)
    }
}

// ---------------- Eletropostos ----------------
@Composable
fun StationsScreen(state: AppState) {
    val db = state.db
    val ver by db.version.collectAsState()
    val stations = remember(ver) { db.stations() }
    val charges = remember(ver) { db.charges() }
    var defOpen by remember { mutableStateOf(false) }
    Sub("Eletropostos", { state.go(View.ChargeV) }, extras = { Info("stations") }, trailing = {
        Ghost("+ Cadastrar eletroposto", pri = true) { state.go(View.StationForm(null, View.Stations)) }
    })
    Card(padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
        if (stations.isEmpty()) Muted("Nenhum eletroposto ainda. Cadastre o primeiro no botão acima.", modifier = Modifier.padding(vertical = 14.dp))
        stations.forEachIndexed { i, x ->
            val n = charges.count { it.stationId == x.id }
            Li(x.name, "${priceTxt(x)} · $n recarga${if (n == 1) "" else "s"}", last = i == stations.lastIndex,
                onClick = { state.go(View.StationForm(x.id, View.Stations)) }, trailing = { com.energiaex2.app.ui.Chev() })
        }
    }
    // Comparação: quanto custaria a mesma recarga em cada eletroposto, contra a última recarga.
    val last = charges.firstOrNull { !it.active && it.kwh > 0.05 }
    val kwh = last?.kwh ?: 20.0
    val defP = remember(ver) { db.defaultPrice }
    fun costAt(st: Station?) = if (st == null) kwh * defP else kwh * st.price + st.fee
    val usedSt = stations.firstOrNull { it.id == last?.stationId }
    val baseline = last?.paid ?: costAt(usedSt)
    val options = (listOf<Station?>(null) + stations).map { it to costAt(it) }.sortedBy { it.second }
    Card(padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Txt("Comparar eletropostos", 16.sp)
        CDesc(
            if (last != null) "Quanto custaria uma recarga de ${n1(kwh)} kWh (a sua última) em cada eletroposto."
            else "Ainda não há recarga gravada: a conta usa 20 kWh."
        )
        options.forEachIndexed { i, (st, c) ->
            val isBase = last != null && st?.id == last.stationId
            val d = baseline - c
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Txt(st?.name ?: "Sem eletroposto (padrão)", 14.sp, if (isBase) FontWeight.SemiBold else FontWeight.Normal)
                    Muted(if (isBase) "usado na última recarga" else if (st != null) priceTxt(st) else "${money(defP)}/kWh", 12.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Num(money(c), 17.sp, weight = FontWeight.Medium)
                    when {
                        isBase -> {}
                        d > 0.005 -> Txt("economiza ${money(d)}", 12.sp, color = T.c.batt)
                        d < -0.005 -> Txt("custa ${money(-d)} a mais", 12.sp, color = T.c.miss)
                        else -> Muted("mesmo valor", 12.sp)
                    }
                }
            }
            if (i < options.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(T.c.line))
        }
    }

    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt("Sem eletroposto", 16.sp)
                CDesc("Preço por kWh usado quando a recarga não tem eletroposto escolhido")
            }
            val dp = remember(ver) { db.defaultPrice }
            Txt(money(dp) + "/kWh ▾", 15.sp, FontWeight.Medium, modifier = Modifier.clickable { defOpen = true })
        }
    }
    if (defOpen) PriceWheelDialog("Preço sem eletroposto", defP, 5, onPick = { db.defaultPrice = Math.round(it * 100) / 100.0; defOpen = false }, onDismiss = { defOpen = false })
}

@Composable
fun StationFormScreen(state: AppState, v: View.StationForm) {
    val db = state.db
    val st = remember(v.id) { db.station(v.id) }
    var name by remember(v.id) { mutableStateOf(st?.name ?: "") }
    // Roletas: preço de centavo em centavo (R$ 0,00 a R$ 5,00) e taxa de 50 em 50 centavos (até R$ 30,00).
    var priceI by remember(v.id) { mutableStateOf(((st?.price ?: db.defaultPrice) * 100).roundToInt().coerceIn(0, 500)) }
    var hasFee by remember(v.id) { mutableStateOf((st?.fee ?: 0.0) > 0) }
    var feeI by remember(v.id) { mutableStateOf(((st?.fee ?: 0.0) * 100).roundToInt().coerceIn(0, 3000)) }
    var err by remember { mutableStateOf<String?>(null) }
    var armed by remember { mutableStateOf(false) }
    val p = priceI / 100.0
    val f = if (hasFee) feeI / 100.0 else 0.0

    Sub(if (st != null) "Editar eletroposto" else "Cadastrar eletroposto", { state.go(v.back) })
    Card {
        Fld("Nome", name, "Ex.: Eletroposto Centro", top = 0.dp) { name = it; err = null }
        Fl("Preço por kWh", tip = null)
        PriceWheel(p, 5, rows = 3) { priceI = Math.round(it * 100).toInt(); err = null }
        CDesc("Gire a roleta. Use R$ 0,00 se for grátis.", Modifier.padding(top = 4.dp))
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tog(hasFee) { hasFee = it; err = null }
            Column(Modifier.weight(1f)) { Txt("Tem taxa de ativação", 14.sp); CDesc("Valor fixo cobrado a cada recarga, além do kWh") }
        }
        if (hasFee) {
            Fl("Taxa de ativação")
            PriceWheel(f, 30, rows = 3) { feeI = Math.round(it * 100).toInt(); err = null }
        }
        err?.let { Txt(it, 13.sp, color = T.c.miss, modifier = Modifier.padding(top = 10.dp)) }
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Ghost("Salvar", pri = true) {
                when {
                    name.isBlank() -> err = "Digite o nome do eletroposto."
                    hasFee && feeI == 0 -> err = "Gire a roleta da taxa para o valor, ou desligue a opção."
                    else -> {
                        val id = st?.id ?: ("st" + System.currentTimeMillis().toString(36))
                        db.saveStation(Station(id, name.trim(), p, f))
                        if (st == null && v.assignTo != null) db.setChargeStation(v.assignTo, id)
                        state.go(v.back)
                    }
                }
            }
            if (st != null) Ghost(if (armed) "Toque de novo para excluir" else "Excluir") {
                if (armed) { db.deleteStation(st.id); state.go(v.back) } else armed = true
            }
        }
    }
    Card {
        Txt("Exemplo", 16.sp)
        CDesc(
            "Uma recarga de 20 kWh sai por ${money(20 * p + f)}" + if (f > 0) " (${money(20 * p)} de energia + ${money(f)} de taxa de ativação)." else "."
        )
    }
}
