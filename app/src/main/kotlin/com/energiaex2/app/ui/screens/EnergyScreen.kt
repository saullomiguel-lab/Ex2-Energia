package com.energiaex2.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.energiaex2.app.car.CarRepository
import com.energiaex2.app.data.Recorder
import androidx.compose.ui.geometry.Size
import com.energiaex2.app.ui.AppState
import com.energiaex2.app.ui.Barlow
import com.energiaex2.app.ui.Card
import com.energiaex2.app.ui.CardHead
import com.energiaex2.app.ui.CTitle
import com.energiaex2.app.ui.Fl
import com.energiaex2.app.ui.Info
import com.energiaex2.app.ui.I18n
import com.energiaex2.app.ui.KV
import com.energiaex2.app.ui.Lbl
import com.energiaex2.app.ui.Mini
import com.energiaex2.app.ui.Muted
import com.energiaex2.app.ui.Num
import com.energiaex2.app.ui.Seg
import com.energiaex2.app.ui.Stat
import com.energiaex2.app.ui.Stats
import com.energiaex2.app.ui.T
import com.energiaex2.app.ui.TlLeg
import com.energiaex2.app.ui.Txt
import com.energiaex2.app.ui.n0
import com.energiaex2.app.ui.n1
import com.energiaex2.app.ui.n2
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val DAY = 86_400_000L

@Composable
fun EnergyScreen(state: AppState) {
    val db = state.db
    val ver by db.version.collectAsState()
    val car by CarRepository.state.collectAsState() // recalcula o monitor a cada leitura do carro
    val live by Recorder.liveConsumption.collectAsState()
    val now = System.currentTimeMillis()
    val trips = remember(ver) { db.trips(now - 31 * DAY) }
    val charges = remember(ver) { db.charges(now - 31 * DAY) }
    val tripNow = remember(ver) { db.activeTrip() }
    var win by rememberSaveable { mutableStateOf("trip") }
    var period by rememberSaveable { mutableStateOf("7d") }

    Lbl("Uso de energia")
    Card {
        val lastTrip = trips.firstOrNull()
        val lastCharge = charges.firstOrNull { !it.active } ?: charges.firstOrNull()
        val tripTabLabel = if (tripNow != null) "Viagem" else "Últ. viagem"
        Row(verticalAlignment = Alignment.CenterVertically) {
            Seg(
                listOf(
                    "trip" to tripTabLabel,
                    "charge" to "Últ. carga",
                    "on" to "Ligado",
                    "m15" to "15m",
                    "h1" to "1h",
                    "h8" to "8h",
                ),
                win,
                { win = it },
                sm = true,
            )
            Spacer(Modifier.width(8.dp)); Info("euse")
        }
        // Período escolhido: integra potência real (CAN 1 Hz via Roadcast) ou variação de SOC, persistido no banco.
        val activeTripOrLast = tripNow ?: lastTrip
        val rangeBounds: Pair<Long, Long>? = when (win) {
            "trip" -> activeTripOrLast?.let { it.startMs to (it.endMs ?: Long.MAX_VALUE) }
            "charge" -> lastCharge?.let { (it.endMs ?: it.startMs) to Long.MAX_VALUE }
            "on" -> Recorder.sessionStartMs() to Long.MAX_VALUE
            "m15" -> (now - 15 * 60_000L) to Long.MAX_VALUE
            "h1" -> (now - 3_600_000L) to Long.MAX_VALUE
            else -> (now - 8 * 3_600_000L) to Long.MAX_VALUE
        }
        val w = rangeBounds?.let { (a, b) -> Recorder.energyWindow(a, b) }
        if (w == null) {
            Muted(
                if (win == "charge") "Nenhuma recarga gravada ainda. Assim que você carregar, o uso desde a última carga aparece aqui."
                else "Nenhuma viagem gravada ainda. Escolha outro período, ou espere o carro sair.",
                modifier = Modifier.padding(top = 14.dp)
            )
        } else {
            val used = w.driveKwh + w.parkKwh
            val frac = if (used > 0f) w.driveKwh / used else 0f
            val trackC = T.c.track; val blue = T.c.e2; val amber = T.c.e4
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Box(Modifier.size(150.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(150.dp)) {
                        val k = size.width / 150f
                        drawCircle(trackC, 58f * k, Offset(75f * k, 75f * k), style = Stroke(14f * k))
                        if (used > 0f) {
                            val tl = Offset(17f * k, 17f * k); val sz = Size(116f * k, 116f * k)
                            drawArc(blue, -90f, 360f * frac, false, topLeft = tl, size = sz, style = Stroke(14f * k))
                            drawArc(amber, -90f + 360f * frac, 360f * (1f - frac), false, topLeft = tl, size = sz, style = Stroke(14f * k))
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Num(n2(used), 24.sp); Txt("kWh usados", 11.sp, color = T.c.muted)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EnergyLeg("Dirigindo", T.c.e2, w.driveKwh, if (used > 0f) "${n0(frac * 100)}%" else null)
                    EnergyLeg("Parado (ar e sistemas)", T.c.e4, w.parkKwh, if (used > 0f) "${n0((1 - frac) * 100)}%" else null)
                    EnergyLeg("Recuperado na frenagem", T.c.batt, w.regenKwh, null)
                }
            }
            val km = w.km
            KV(listOf(
                Stat("${n1(km)} km", "Rodados"),
                Stat(if (km >= .5f) "${n1(used / km * 100)} kWh/100" else "—", "Consumo"),
                Stat(if (w.hours >= .02f) "${n1(used / w.hours)} kW" else "—", "Potência média"),
            ), cols = 3, top = 14.dp)
            val s0 = w.socFrom; val s1 = w.socTo
            val srcNote = if (car.roadcastConnected) "Medição em tempo real (CAN 1 Hz)." else "Medição pela variação de bateria (SOC)."
            val tripNote = when {
                win == "trip" && tripNow == null && lastTrip != null ->
                    "Mostrando última viagem (${hm(lastTrip.startMs)} – ${lastTrip.endMs?.let(::hm) ?: ""}). "
                win == "charge" && lastCharge != null -> {
                    val cMs = lastCharge.endMs ?: lastCharge.startMs
                    "Desde a última carga (${dayLabel(cMs)}, ${hm(cMs)} · ${n0(lastCharge.soc1)}%). "
                }
                else -> ""
            }
            Muted(
                if (s0 == null || s1 == null) "${tripNote}Aguardando leitura neste período. $srcNote"
                else "${tripNote}Bateria de ${n1(s0)}% para ${n1(s1)}%. $srcNote",
                modifier = Modifier.padding(top = 10.dp)
            )
        }
    }

    Lbl("Eficiência")
    Card {
        val withCons = trips.filter { it.cons != null }
        val avg = if (withCons.isEmpty()) null else withCons.sumOf { it.kwh.toDouble() } / withCons.sumOf { it.km.toDouble() } * 1000
        val now2 = live.kwhPer100?.let { it * 10.0 }
        CardHead("Eficiência", trailing = { Muted(if (now2 != null) "Últimos ${n0(live.overKm)} km" else "Rode 3 km para medir", 13.sp) })
        val diff = if (now2 != null && avg != null) ((now2 / avg - 1) * 100).toInt() else null
        KV(listOf(
            Stat(now2?.let { "${n0(it)} Wh/km" } ?: "—", "Agora"),
            Stat(avg?.let { "${n0(it)} Wh/km" } ?: "—", "Sua média"),
            Stat(diff?.let { (if (it >= 0) "+" else "") + "$it%" } ?: "—", if ((diff ?: 0) >= 0) "Acima da média" else "Abaixo da média",
                color = diff?.let { if (it > 5) T.c.test else T.c.ink }),
        ), cols = 3, top = 12.dp)
    }

    Card {
        val t = trips.firstOrNull()
        CardHead("Queda de autonomia", tip = "rangeDrop", trailing = {
            t?.let { Muted("${if (it.active) "Medindo desde" else "Última viagem,"} ${hm(it.startMs)}", 13.sp) }
        })
        if (t == null || t.range0 == null || t.range1 == null) {
            Muted("Aparece depois da primeira viagem gravada.", modifier = Modifier.padding(top = 12.dp))
        } else {
            val drop = (t.range0 - t.range1).toFloat()
            KV(listOf(
                Stat("${n1(t.km)} km", "Você rodou"),
                Stat("${n0(drop)} km", "Painel descontou"),
                Stat("${n1(t.soc0 - t.soc1)}%", "Bateria usada"),
            ), cols = 3, top = 12.dp)
            val extra = drop - t.km
            Muted(
                if (extra > 0.5f) "O painel descontou ${n0(extra)} km a mais do que você rodou (${n1(drop / t.km.coerceAtLeast(.1f))} km de painel por km rodado)."
                else "O painel descontou o mesmo que você rodou, ou menos.", modifier = Modifier.padding(top = 10.dp)
            )
        }
    }

    Lbl("Histórico")
    Card {
        val since = when (period) {
            "today" -> midnight(now)
            "24h" -> now - DAY
            "7d" -> now - 7 * DAY
            else -> now - 30 * DAY
        }
        Seg(listOf("today" to "Hoje", "24h" to "24 h", "7d" to "7 dias", "30d" to "30 dias"), period, { period = it }, sm = true)
        val tr = trips.filter { it.startMs >= since }; val ch = charges.filter { it.startMs >= since }
        val km = tr.sumOf { it.km.toDouble() }; val used = tr.sumOf { it.kwh.toDouble() }
        val gained = ch.sumOf { (it.soc1 - it.soc0).toDouble() }; val spent = tr.sumOf { (it.soc0 - it.soc1).toDouble() }
        KV(listOf(
            Stat("${tr.size}", "Viagens"),
            Stat("${ch.size}", "Recargas"),
            Stat("${n1(km)} km", "Distância"),
            Stat(if (km > 1) "${n0(used / km * 1000)} Wh/km" else "—", "Eficiência", tip = "effPeriod"),
            Stat((if (gained - spent >= 0) "+" else "−") + n1(kotlin.math.abs(gained - spent)) + "%", "Bateria no período"),
            Stat("${n1(ch.sumOf { it.kwh })} kWh", "Recuperado", color = T.c.e4),
        ), cols = 3, top = 12.dp)
    }

    Card {
        CardHead("Linha do tempo", tip = "timeline") { TlLeg(listOf("Viagem" to T.c.e2, "Recarga" to T.c.batt)) }
        Spacer(Modifier.height(12.dp))
        val dayFmt = SimpleDateFormat("EEE", I18n.locale())
        val d0today = midnight(now)
        for (i in 6 downTo 0) {
            val d0 = d0today - i * DAY; val d1 = d0 + DAY
            val segs = trips.filter { (it.endMs ?: now) > d0 && it.startMs < d1 }.map { Triple(it.startMs, it.endMs ?: now, T.c.e2) } +
                charges.filter { (it.endMs ?: now) > d0 && it.startMs < d1 }.map { Triple(it.startMs, it.endMs ?: now, T.c.batt) }
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt(dayFmt.format(Date(d0)).uppercase().take(3), 11.5.sp, color = T.c.muted, modifier = Modifier.width(34.dp))
                BoxWithConstraints(Modifier.weight(1f).height(14.dp).clip(RoundedCornerShape(3.dp)).background(T.c.idle)) {
                    segs.forEach { (a, z, c) ->
                        val fa = (a.coerceAtLeast(d0) - d0).toFloat() / DAY; val fz = (z.coerceAtMost(d1) - d0).toFloat() / DAY
                        Box(Modifier.offset(x = maxWidth * fa).width(maxWidth * (fz - fa).coerceAtLeast(.005f)).fillMaxHeight().background(c))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 34.dp, top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("0 h", "6 h", "12 h", "18 h", "24 h").forEach { Muted(it, 11.5.sp) }
        }
    }

    Lbl("Atalhos")
    Card(padding = androidx.compose.foundation.layout.PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt("Modo temperatura", 16.sp); Muted("Use os botões de mídia do volante para ajustar a temperatura e o ventilador do ar", 13.sp, Modifier.padding(top = 5.dp))
            }
            Info("tempMode")
        }
    }
}

@Composable
private fun EnergyLeg(label: String, color: androidx.compose.ui.graphics.Color, kwh: Float, share: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color)); Spacer(Modifier.width(10.dp))
        Txt(label, 14.sp, modifier = Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Num(n2(kwh) + " kWh", 16.sp, weight = FontWeight.Medium)
            if (share != null) Muted(share, 11.sp)
        }
    }
}

private fun midnight(ms: Long) = Calendar.getInstance().apply {
    timeInMillis = ms; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

