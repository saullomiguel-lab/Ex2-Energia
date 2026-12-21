package com.energiaex2.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.energiaex2.app.data.ChargeSession
import com.energiaex2.app.data.Station
import com.energiaex2.app.ui.View
import com.energiaex2.app.data.Energy
import com.energiaex2.app.ui.AppState
import com.energiaex2.app.ui.Card
import com.energiaex2.app.ui.Ghost
import com.energiaex2.app.ui.I18n
import com.energiaex2.app.ui.Muted
import com.energiaex2.app.ui.Num
import com.energiaex2.app.ui.Pill
import com.energiaex2.app.ui.PillKind
import com.energiaex2.app.ui.T
import com.energiaex2.app.ui.Txt
import com.energiaex2.app.ui.brl
import com.energiaex2.app.ui.money
import com.energiaex2.app.ui.n0
import com.energiaex2.app.ui.n1
import java.util.Calendar

private val MES = listOf("Janeiro", "Fevereiro", "Março", "Abril", "Maio", "Junho", "Julho", "Agosto", "Setembro", "Outubro", "Novembro", "Dezembro")
private val DIASEM = listOf("Domingo", "Segunda-feira", "Terça-feira", "Quarta-feira", "Quinta-feira", "Sexta-feira", "Sábado")
private val DAB = listOf("Dom", "Seg", "Ter", "Qua", "Qui", "Sex", "Sáb")

private class UsoGeral(val costToday: Double, val costWeek: Double, val costAll: Double, val kwhAll: Double, val kmAll: Double)

private class DayInfo(val d: Int, val wd: Int, val future: Boolean, val today: Boolean, val km: Float, val kwh: Float, val charges: List<ChargeSession>, val cost: Double)

@Composable
fun CalendarScreen(state: AppState) {
    val db = state.db
    val ver by db.version.collectAsState()
    val now = Calendar.getInstance()
    var ym by rememberSaveable { mutableStateOf(now.get(Calendar.YEAR) * 12 + now.get(Calendar.MONTH)) }
    var sel by remember(ym) { mutableStateOf(setOf<Int>()) }
    val y = ym / 12; val m = ym % 12
    val isCur = y == now.get(Calendar.YEAR) && m == now.get(Calendar.MONTH)

    val days = remember(ym, ver) {
        val c0 = Calendar.getInstance().apply { clear(); set(y, m, 1) }
        val start = c0.timeInMillis
        val nd = c0.getActualMaximum(Calendar.DAY_OF_MONTH)
        val end = (c0.clone() as Calendar).apply { add(Calendar.MONTH, 1) }.timeInMillis
        val trips = db.trips(start).filter { it.startMs < end }
        val charges = db.charges(start).filter { it.startMs < end }
        val stations = db.stations(); val dp = db.defaultPrice
        (1..nd).map { d ->
            val cd = Calendar.getInstance().apply { clear(); set(y, m, d) }
            val a = cd.timeInMillis; val z = a + 86_400_000L
            val tr = trips.filter { it.startMs in a until z }; val ch = charges.filter { it.startMs in a until z }
            DayInfo(
                d, cd.get(Calendar.DAY_OF_WEEK) - 1, isCur && d > now.get(Calendar.DAY_OF_MONTH), isCur && d == now.get(Calendar.DAY_OF_MONTH),
                tr.sumOf { it.km.toDouble() }.toFloat(), tr.sumOf { it.kwh.toDouble() }.toFloat(), ch, ch.sumOf { db.costOf(it, stations, dp) }
            )
        }
    }
    val past = days.filter { !it.future }
    val tKm = past.sumOf { it.km.toDouble() }; val tCost = past.sumOf { it.cost }
    val stations = remember(ver) { db.stations() }
    val dp = remember(ver) { db.defaultPrice }
    var pickFor by remember { mutableStateOf<Long?>(null) }
    val tCh = past.sumOf { it.charges.size }; val tKwhC = past.sumOf { d -> d.charges.sumOf { it.kwh } }

    // Uso geral: gasto de hoje e da semana (domingo a hoje) e totais de todo o histórico.
    val uso = remember(ver) {
        val dayMs = 86_400_000L
        val t0 = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        val todayMs = t0.timeInMillis
        val weekMs = todayMs - (t0.get(Calendar.DAY_OF_WEEK) - 1) * dayMs
        val all = db.charges(0); val stAll = db.stations(); val dpAll = db.defaultPrice
        val cost = { c: ChargeSession -> db.costOf(c, stAll, dpAll) }
        UsoGeral(
            costToday = all.filter { it.startMs >= todayMs }.sumOf(cost),
            costWeek = all.filter { it.startMs >= weekMs }.sumOf(cost),
            costAll = all.sumOf(cost),
            kwhAll = all.sumOf { it.kwh },
            kmAll = db.trips(0).filter { !it.active }.sumOf { it.km.toDouble() },
        )
    }

    // .calhd
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Txt("Calendário de uso", 17.sp, FontWeight.SemiBold)
            Muted("Toque nos dias, ou no Σ para somar a semana", 12.sp)
        }
        Row(Modifier.padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NavBtn("‹", enabled = true) { ym -= 1 }
            Txt("${MES[m]} $y", 16.sp, FontWeight.SemiBold, modifier = Modifier.width(150.dp), align = androidx.compose.ui.text.style.TextAlign.Center)
            NavBtn("›", enabled = !isCur) { if (!isCur) ym += 1 }
        }
        Spacer(Modifier.weight(1f))
        Pill("${I18n.t(MES[m]).take(3)}: ${n0(tKm)} km", PillKind.LIVE)
    }

    Row(Modifier.fillMaxWidth().height(640.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // .calcard — grade
        Card(Modifier.weight(1f).fillMaxHeight(), padding = androidx.compose.foundation.layout.PaddingValues(12.dp)) {
            val maxKm = maxOf(40f, days.maxOf { it.km })
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.width(26.dp))
                DAB.forEach { d ->
                    val wd = I18n.t(d)
                    val ch = if (I18n.code.value in setOf("zh", "ar", "th")) wd.take(2) else wd.take(1)
                    Txt(ch, 11.sp, FontWeight.SemiBold, T.c.muted, Modifier.weight(1f), align = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            val cells: List<DayInfo?> = List(days.first().wd) { null } + days
            cells.chunked(7).forEach { w0 ->
                val w = w0 + List(7 - w0.size) { null }
                Row(Modifier.fillMaxWidth().padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    val wd = w.filterNotNull().filter { !it.future }.map { it.d }
                    Box(Modifier.width(26.dp).height(76.dp), contentAlignment = Alignment.Center) {
                        if (wd.isNotEmpty()) Box(Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).background(T.c.card2).clickable {
                            sel = if (wd.all { it in sel }) sel - wd.toSet() else sel + wd
                        }, contentAlignment = Alignment.Center) { Txt("Σ", 12.sp, FontWeight.Bold, T.c.muted) }
                    }
                    w.forEach { x -> DayCell(x, maxKm, x != null && x.d in sel, Modifier.weight(1f)) { d -> sel = if (d in sel) sel - d else sel + d } }
                }
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Muted("▬ Km (barra)", 11.sp, color = T.c.blue); Muted("⚡ Recarga", 11.sp, color = T.c.batt); Muted("Parado", 11.sp)
            }
        }
        // .calrail
        Column(Modifier.width(326.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Card(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(12.dp)) {
                Txt("Uso geral", 14.sp, FontWeight.SemiBold)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    SumBox(money(uso.costToday), "Gasto hoje", T.c.batt, Modifier.weight(1f))
                    SumBox(money(uso.costWeek), "Gasto nesta semana", T.c.batt, Modifier.weight(1f))
                }
                Row(Modifier.padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    SumBox(money(uso.costAll), "Gasto total", T.c.batt, Modifier.weight(1f))
                    SumBox("${n0(uso.kmAll)} km", "Km total", T.c.ink, Modifier.weight(1f))
                }
                Row(Modifier.padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    SumBox("${n1(uso.kwhAll)} kWh", "Energia carregada no total", T.c.ink, Modifier.weight(1f))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Ghost("Dias úteis", modifier = Modifier.weight(1f)) { sel = past.filter { it.wd in 1..5 }.map { it.d }.toSet() }
                Ghost("Fins de semana", modifier = Modifier.weight(1f)) { sel = past.filter { it.wd == 0 || it.wd == 6 }.map { it.d }.toSet() }
            }
            Ghost("Mês todo", modifier = Modifier.fillMaxWidth()) { sel = past.map { it.d }.toSet() }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                SumBox(money(tCost), "Gasto no mês", T.c.batt, Modifier.weight(1f))
                SumBox("$tCh", "Recargas", T.c.ink, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                SumBox("${n1(tKwhC)} kWh", "Carregado", T.c.ink, Modifier.weight(1f))
                SumBox("${n0(tKm)} km", "Rodados", T.c.ink, Modifier.weight(1f))
            }
            val today = now.get(Calendar.DAY_OF_MONTH)
            if (isCur && today in 5 until days.size) {
                val f = days.size.toDouble() / today
                Muted("No ritmo dos $today primeiros dias, o mês deve fechar em ~${money(tCost * f)} · ~${n0(tKm * f)} km · ~${n1(tKwhC * f)} kWh carregados.", 11.sp)
            }
            SelectionPanel(state, days.filter { it.d in sel && !it.future }, m, stations, dp, pickFor, { pickFor = it }) { sel = emptySet() }
        }
    }
}

@Composable
private fun NavBtn(t: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).border(1.dp, T.c.line, RoundedCornerShape(9.dp)).background(T.c.card2)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Txt(t, 16.sp, color = if (enabled) T.c.ink else T.c.muted) }
}

@Composable
private fun SumBox(v: String, l: String, c: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(11.dp)).background(T.c.card2).border(1.dp, T.c.line, RoundedCornerShape(11.dp)).padding(horizontal = 11.dp, vertical = 8.dp)) {
        Num(v, 17.sp, c); Txt(l, 10.5.sp, color = T.c.muted)
    }
}

@Composable
private fun DayCell(x: DayInfo?, maxKm: Float, selected: Boolean, modifier: Modifier, onTap: (Int) -> Unit) {
    if (x == null) { Box(modifier.height(76.dp)); return }
    val empty = x.km < 0.05f && x.charges.isEmpty()
    var mod = modifier.height(76.dp).clip(RoundedCornerShape(11.dp))
        .background(if (x.future) T.c.card else T.c.card2)
        .border(1.dp, if (x.today) T.c.blue else T.c.line, RoundedCornerShape(11.dp))
    if (selected) mod = mod.border(1.5.dp, T.c.batt, RoundedCornerShape(11.dp))
    if (!x.future) mod = mod.clickable { onTap(x.d) }
    Box(mod.padding(horizontal = 7.dp, vertical = 5.dp)) {
        Column {
            Row(Modifier.fillMaxWidth()) {
                Txt("${x.d}", 12.sp, FontWeight.SemiBold, if (x.today) T.c.blue else if (x.future) T.c.muted.copy(alpha = .4f) else T.c.muted)
                Spacer(Modifier.weight(1f))
                if (x.charges.isNotEmpty()) Txt("⚡" + if (x.charges.size > 1) "${x.charges.size}" else "", 11.sp, FontWeight.Bold, T.c.e4)
            }
            if (x.future) return@Column
            if (x.km >= 0.05f) {
                Row(verticalAlignment = Alignment.Bottom) { Num(n0(x.km), 15.sp, weight = FontWeight.SemiBold); Txt(" km", 9.sp, color = T.c.muted) }
                Txt("${n1(x.kwh)} kWh", 10.5.sp, color = T.c.muted)
            } else if (empty) Txt("parado", 10.5.sp, color = T.c.muted)
            if (x.charges.isNotEmpty()) Txt(if (x.cost > 0.005) money(x.cost) else "grátis", 10.sp, FontWeight.SemiBold, T.c.batt)
        }
        if (x.km >= 0.05f) Box(Modifier.align(androidx.compose.ui.Alignment.BottomStart).fillMaxWidth((x.km / maxKm).coerceIn(.05f, 1f)).height(3.dp).background(T.c.blue))
    }
}

@Composable
private fun SelectionPanel(
    state: AppState, sel: List<DayInfo>, m: Int, stations: List<Station>, dp: Double,
    pickFor: Long?, onPickFor: (Long?) -> Unit, onClear: () -> Unit,
) {
    val db = state.db
    if (sel.isEmpty()) {
        Card(Modifier.fillMaxWidth()) {
            Muted("Toque em um dia para ver o detalhe — ou em vários dias, ou no Σ de uma semana, para somar o consumo.", 13.sp, align = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Muted("Mostramos km rodados, energia gasta e quanto custou de recarga.", 13.sp, align = androidx.compose.ui.text.style.TextAlign.Center)
        }
        return
    }
    // Escolha do eletroposto da recarga selecionada: o mesmo seletor da recarga ao vivo, em popup.
    var tripFor by remember { mutableStateOf<Long?>(null) }
    val pc = pickFor?.let { id -> sel.flatMap { it.charges }.firstOrNull { it.id == id } }
    if (pc != null) StationPicker(
        state, "Eletroposto desta recarga", "Escolha o posto para o custo sair certo.", current = pc.stationId,
        onPick = { id -> db.setChargeStation(pc.id, id) }, onDone = { onPickFor(null) }, newFor = pc.id,
        onTrip = { tripFor = pc.id }, tripPrice = pc.tripPrice,
    )
    tripFor?.let { id -> TripPricePicker(state, id) { tripFor = null } }
    val sk = sel.sumOf { it.km.toDouble() }; val skw = sel.sumOf { it.kwh.toDouble() }
    val sc = sel.sumOf { it.cost }; val sn = sel.sumOf { it.charges.size }
    val pct = skw / Energy.CAPACITY_KWH * 100
    Card(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(if (sel.size == 1) "${DIASEM[sel[0].wd]}, ${sel[0].d} de ${MES[m].lowercase()}" else "${sel.size} dias somados", 14.sp, FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Txt("Limpar", 12.5.sp, FontWeight.Medium, T.c.blue, Modifier.clickable(onClick = onClear))
        }
        Column(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Num(money(sc), 30.sp, T.c.batt)
            Muted("Gasto em recarga${if (sn == 1) "" else "s"}${if (sn > 0) " · $sn" else ""}", 12.sp)
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SumBox("${n1(sk)} km", "Rodados", T.c.ink, Modifier.weight(1f))
            SumBox("${n1(skw)} kWh", if (pct <= 100) "${n0(pct)}% da bateria" else "${n1(skw / Energy.CAPACITY_KWH)}× a bateria", T.c.ink, Modifier.weight(1f))
        }
        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (sel.size == 1 && sel[0].charges.isEmpty()) {
                val x = sel[0]
                Muted(if (x.km > 0.05f) "Sem recargas neste dia" else "Carro parado · 0 km rodados", 12.sp)
            }
            // Toque no nome de qualquer recarga da seleção para trocar o eletroposto dela.
            sel.flatMap { it.charges }.forEach { s ->
                val st = stations.firstOrNull { it.id == s.stationId }
                val name = st?.name ?: if (s.tripPrice != null) "Carga de viagem" else "Sem eletroposto"
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Pill(s.type, if (s.type == "DC") PillKind.DC else PillKind.LIVE); Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Txt("$name ▾", 13.sp, FontWeight.Medium, if (st != null || s.tripPrice != null) T.c.ink else T.c.muted,
                            Modifier.clickable { onPickFor(s.id) }, maxLines = 1)
                        Muted("${hm(s.startMs)} · ${n0(s.soc0)}% → ${n0(s.soc1)}% · ${n1(s.kwh)} kWh", 11.sp)
                    }
                    Txt(brl(db.costOf(s, stations, dp)), 13.sp, FontWeight.SemiBold)
                }
            }
            if (sel.size > 1) sel.forEach { x ->
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Txt("${DAB[x.wd]}, dia ${x.d}", 13.sp)
                        Muted("${n0(x.km)} km" + if (x.charges.isNotEmpty()) " · ⚡ ${brl(x.cost)}" else if (x.km < .05f) " · parado" else "", 11.sp)
                    }
                    Txt("${n1(x.kwh)} kWh", 13.sp, FontWeight.SemiBold)
                }
            }
        }
    }
}


