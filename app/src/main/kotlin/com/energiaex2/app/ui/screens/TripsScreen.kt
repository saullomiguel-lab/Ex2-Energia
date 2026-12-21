package com.energiaex2.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row as RowL
import androidx.compose.ui.window.Dialog
import com.energiaex2.app.car.CarRepository
import com.energiaex2.app.model.Mode
import com.energiaex2.app.model.RangeModel
import com.energiaex2.app.model.Scenario
import com.energiaex2.app.ui.PriceWheel
import com.energiaex2.app.ui.Wheel
import com.energiaex2.app.ui.Fl
import com.energiaex2.app.data.TripCounters
import kotlin.math.roundToInt
import com.energiaex2.app.ui.WheelDialog
import com.energiaex2.app.ui.Meter
import com.energiaex2.app.ui.CDesc
import com.energiaex2.app.ui.I18n
import com.energiaex2.app.ui.KV
import com.energiaex2.app.ui.money
import com.energiaex2.app.ui.n2
import com.energiaex2.app.ui.Card as CardX
import com.energiaex2.app.data.Trip
import com.energiaex2.app.ui.AppState
import com.energiaex2.app.ui.Barlow
import com.energiaex2.app.ui.Card
import com.energiaex2.app.ui.CardHead
import com.energiaex2.app.ui.Ghost
import com.energiaex2.app.ui.Info
import com.energiaex2.app.ui.Li
import com.energiaex2.app.ui.LineChart
import com.energiaex2.app.ui.Muted
import com.energiaex2.app.ui.Num
import com.energiaex2.app.ui.Pill
import com.energiaex2.app.ui.PillKind
import com.energiaex2.app.ui.SBar
import com.energiaex2.app.ui.Seg
import com.energiaex2.app.ui.SocBar
import com.energiaex2.app.ui.Stat
import com.energiaex2.app.ui.Stats
import com.energiaex2.app.ui.T
import com.energiaex2.app.ui.Tabs3
import com.energiaex2.app.ui.Txt
import com.energiaex2.app.ui.View
import com.energiaex2.app.ui.dur
import com.energiaex2.app.ui.n0
import com.energiaex2.app.ui.n1
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val BR = Locale.forLanguageTag("pt-BR")
private fun midnight(ms: Long) = Calendar.getInstance().apply {
    timeInMillis = ms; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

/** "Hoje", "Ontem" ou data por extenso. */
fun dayLabel(ms: Long): String {
    val diff = (midnight(System.currentTimeMillis()) - midnight(ms)) / 86_400_000L
    val lang = I18n.code.value
    return when (diff) {
        0L -> I18n.t("Hoje")
        1L -> I18n.t("Ontem")
        else -> {
            val pattern = when (lang) {
                "pt" -> "EEEE, d 'de' MMMM"
                "es" -> "EEEE, d 'de' MMMM"
                "zh" -> "M月d日 EEEE"
                "en" -> "EEE, MMM d"
                else -> "EEE, d MMM"
            }
            SimpleDateFormat(pattern, I18n.locale()).format(Date(ms))
                .replaceFirstChar { it.uppercase() }
                .replace("-feira", "")
        }
    }
}
fun hm(ms: Long): String = SimpleDateFormat("HH:mm", I18n.locale()).format(Date(ms))
fun dateTime(ms: Long): String = SimpleDateFormat("dd/MM/yyyy HH:mm", I18n.locale()).format(Date(ms))

@Composable
fun TripsScreen(state: AppState) {
    val db = state.db
    val car by CarRepository.state.collectAsState()
    val ver by db.version.collectAsState()
    val trips = remember(ver) { db.trips(limit = 400) }
    val lastCharge = remember(ver) { db.charges().firstOrNull { !it.active } }
    val base = remember(ver) { db.baseKwhPrice() }
    var t3 by rememberSaveable { mutableStateOf("curve") }
    var curveKm by rememberSaveable { mutableStateOf(50) }
    var tripMode by rememberSaveable { mutableStateOf("park") }
    var priceWheel by remember { mutableStateOf(false) }
    var kmConfig by remember { mutableStateOf(false) }
    val done = trips.filter { !it.active }

    Card {
        Tabs3(listOf("curve" to "Curva de consumo", "log" to "Registro de consumo", "diag" to "Diagnóstico de consumo"), t3, { t3 = it })
        when (t3) {
            "curve" -> Curve(done, curveKm) { curveKm = it }
            "log" -> TripLog(done.take(30), base)
            else -> Diagnosis(done)
        }
    }

    Card {
        CardHead("Viagem atual", Modifier.padding(bottom = 12.dp)) {
            Ghost("Ao vivo", leading = { Box(Modifier.size(7.dp).clip(CircleShape).background(T.c.batt)) }, textGreen = true) { state.go(View.LiveTrip) }
        }
        Seg(listOf("park" to "Após estacionar", "charge" to "Após recarga"), tripMode, { tripMode = it })
        val set: List<Trip> = if (tripMode == "park") listOfNotNull(trips.firstOrNull())
        else trips.filter { it.startMs >= (lastCharge?.endMs ?: 0L) }
        val km = set.sumOf { it.km.toDouble() }; val sec = set.sumOf { it.driveSec }; val kwh = set.sumOf { it.kwh.toDouble() }
        RowL(Modifier.fillMaxWidth().padding(top = 14.dp).height(IntrinsicSize.Min)) {
            StatCell(dur(sec / 3600.0), "Tempo de condução", Modifier.weight(1f))
            Divider()
            StatCell("${n1(km)} km", "Distância percorrida", Modifier.weight(1f))
            Divider()
            // Toque aqui para trocar o valor do kWh usado na conta (roleta).
            StatCell(money(kwh * base), "${n1(kwh)} kWh · ${n2(base)}/kWh ▾", Modifier.weight(1f)) { priceWheel = true }
        }
        Muted(
            if (km >= 1.0) "Custo por km nesta viagem: ${money(kwh * base / km)}" else "Custo por km aparece depois de rodar 1 km",
            12.5.sp, Modifier.padding(top = 10.dp)
        )
    }

    Card {
        val pMs = db.setting("partial_ms")?.toLongOrNull()
        CardHead("Parcial", tip = "partial") { Ghost("Zerar dados") { db.setSetting("partial_ms", System.currentTimeMillis().toString()) } }
        val set = trips.filter { it.startMs >= (pMs ?: 0L) }
        val km = set.sumOf { it.km.toDouble() }; val sec = set.sumOf { it.driveSec }; val kwh = set.sumOf { it.kwh.toDouble() }
        Stats(listOf(
            Stat(dur(sec / 3600.0), "Tempo de condução"),
            Stat("${n1(km)} km", "Distância percorrida"),
            Stat("${if (sec > 30) n0(km / (sec / 3600.0)) else "0"} km/h", "Velocidade média"),
            Stat(if (km >= 3) "${n1(kwh / km * 100)} kWh/100 km" else "-- kWh/100 km", "Consumo médio"),
        ), two = true)
        // .split — distribuição do consumo (sinais ED_*_ENERGY_FLOW do VHAL)
        Column(Modifier.padding(top = 18.dp)) {
            Txt("Distribuição do consumo", 13.5.sp, color = T.c.muted)
            val hasSplit = car.hasEnergySplit
            val pDrive = car.energyDrivePct ?: 0f
            val pClim = car.energyClimatePct ?: 0f
            val pBatt = car.energyBatteryPct ?: 0f
            val pOther = car.energyOtherPct ?: 0f
            SBar(
                if (hasSplit) listOf(pDrive to T.c.e1, pClim to T.c.e2, pBatt to T.c.e4, pOther to T.c.e3)
                else listOf(0f to T.c.e1)
            )
            val leg = listOf(
                Triple("Tração", T.c.e1, if (hasSplit) pDrive else null),
                Triple("Ar-condicionado", T.c.e2, if (hasSplit) pClim else null),
                Triple("Climatização da bateria", T.c.e4, if (hasSplit) pBatt else null),
                Triple("Baixa tensão / Outros", T.c.e3, if (hasSplit) pOther else null),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                leg.forEach { (n, c, pct) ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.Top) {
                            Box(Modifier.padding(top = 4.dp).size(7.dp).background(c)); Spacer(Modifier.width(5.dp)); Txt(n, 12.5.sp)
                        }
                        Txt(
                            pct?.let { "${n1(it)} %" } ?: "— %",
                            12.5.sp,
                            color = if (pct != null) T.c.ink else T.c.muted,
                            modifier = Modifier.padding(start = 12.dp)
                        )
                    }
                }
            }
        }
        Muted(if (pMs == null) "Desde o começo da gravação." else "Desde ${dateTime(pMs)}.", 12.sp, Modifier.padding(top = 8.dp))
    }

    // Quilometragem: compara o carro elétrico com um carro a combustão (toque para configurar).
    val fuel = remember(ver) { db.setting("fuel_price")?.toDoubleOrNull() ?: 6.20 }
    val kmpl = remember(ver) { db.setting("fuel_kmpl")?.toDoubleOrNull() ?: 12.0 }
    CardX(onClick = { kmConfig = true }) {
        CardHead("Quilometragem total percorrida", trailing = { Num(car.odometerKm?.let { "${n0(it)} km" } ?: "-- km", 18.sp) })
        val odo = car.odometerKm?.toDouble()
        // kWh por km: o que as suas viagens gravadas mediram; sem viagens, usa o modelo físico.
        val rec = trips.filter { !it.active && it.km >= 3f && it.cons != null }
        val kwhKm = if (rec.isNotEmpty()) rec.sumOf { it.kwh.toDouble() } / rec.sumOf { it.km.toDouble() }
        else RangeModel.model(Scenario(mode = Mode.MIX, v = 100, temp = 25, ac = false)).total / 100.0
        if (odo == null) Muted("Sem leitura do odômetro do carro.", modifier = Modifier.padding(top = 10.dp))
        else {
            val kwh = odo * kwhKm; val eCost = kwh * base
            val liters = odo / kmpl; val fCost = liters * fuel
            KV(listOf(
                Stat(money(fCost), "Gasolina · ${n0(liters)} L"),
                Stat(money(eCost), "Energia · ${n0(kwh)} kWh", color = T.c.batt),
                Stat(money(fCost - eCost), "Economia"),
            ), cols = 3, top = 12.dp)
            CDesc(
                "Um carro a combustão que faz ${n1(kmpl)} km/L, com gasolina a ${money(fuel)}/L, gastaria ${money(fCost)} nesses ${n0(odo)} km. " +
                    "Com o kWh a ${money(base)} e ${n1(kwhKm * 100)} kWh/100 km, a energia custa ${money(eCost)}. Toque para mudar."
            )
        }
    }

    if (priceWheel) BasePricePicker(state) { priceWheel = false }
    if (kmConfig) KmConfigDialog(state, fuel, kmpl) { kmConfig = false }
}

@Composable
private fun KmConfigDialog(state: AppState, fuel: Double, kmpl: Double, onClose: () -> Unit) {
    val db = state.db
    val ver by db.version.collectAsState()
    val stationName = remember(ver) { db.baseStationId()?.let { db.station(it)?.name } ?: if (db.baseStationRaw() == "") "Sem eletroposto" else "Último usado" }
    val price = remember(ver) { db.baseKwhPrice() }
    var priceOpen by remember { mutableStateOf(false) }
    var fuelV by remember { mutableStateOf(fuel) }
    var kmplI by remember { mutableStateOf(((kmpl - 4) * 2).roundToInt().coerceIn(0, 52)) }
    com.energiaex2.app.ui.AppDialog(onDismissRequest = onClose) {
        Column(
            Modifier.width(340.dp).clip(RoundedCornerShape(14.dp)).background(T.c.card).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Txt("Comparar com um carro a combustão", 16.sp, FontWeight.Medium)
            Fl("Preço da gasolina, por litro")
            PriceWheel(fuelV, 15, rows = 3) { fuelV = it; db.setSetting("fuel_price", it.toString()) }
            Fl("Consumo do carro a combustão")
            Wheel(53, kmplI, { n1(4 + it * 0.5) + " km/L" }, { kmplI = it; db.setSetting("fuel_kmpl", (4 + it * 0.5).toString()) }, rows = 3)
            Fl("Eletroposto da conta (preço do kWh)")
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(T.c.track).clickable { priceOpen = true }
                .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt("$stationName · ${n2(price)}/kWh", 14.sp, modifier = Modifier.weight(1f))
                Txt("▾", 14.sp, color = T.c.muted)
            }
            Ghost("Pronto", pri = true, modifier = Modifier.fillMaxWidth(), onClick = onClose)
        }
        if (priceOpen) BasePricePicker(state) { priceOpen = false }
    }
}

@Composable
private fun StatCell(value: String, label: String, modifier: Modifier, onClick: (() -> Unit)? = null) {
    Column(
        modifier.then(if (onClick != null) Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Num(value, 19.sp); Txt(label, 12.5.sp, color = T.c.muted, align = TextAlign.Center)
    }
}

@Composable
private fun Divider() = Box(Modifier.width(1.dp).fillMaxHeight().background(T.c.line))

@Composable
private fun Ghost(text: String, leading: @Composable () -> Unit, textGreen: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).background(T.c.card2).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) { leading(); Txt(text, 12.sp, FontWeight.Medium, if (textGreen) T.c.batt else T.c.ink) }
}

@Composable
private fun Curve(trips: List<Trip>, km: Int, onKm: (Int) -> Unit) {
    Seg(listOf(50 to "Últimos 50 km", 100 to "Últimos 100 km"), km, onKm, sm = true)
    // Seleciona as viagens mais recentes até atingir a janela de 50 km ou 100 km (inclui viagens curtas).
    val windowTrips = mutableListOf<Trip>()
    var accKm = 0.0
    var accKwh = 0.0
    for (t in trips) {
        if (t.km < 0.3f) continue
        windowTrips.add(0, t) // ordem cronológica (mais antiga → agora)
        accKm += t.km.toDouble()
        accKwh += t.kwh.toDouble()
        if (accKm >= km) break
    }
    // Média real ponderada pela distância (total kWh ÷ total km × 100), nunca média simples de viagens.
    val avg = if (accKm >= 1.0 && accKwh > 0.05) (accKwh / accKm * 100.0).toFloat() else null

    // Agrupa viagens curtas consecutivas em blocos de distância para evitar ruído de arredondamento do SOC.
    val bucketTargetKm = if (km <= 50) 4.0 else 8.0
    val pts = mutableListOf<Float>()
    var bKm = 0.0
    var bKwh = 0.0
    for (t in windowTrips) {
        bKm += t.km.toDouble()
        bKwh += t.kwh.toDouble()
        if (bKm >= bucketTargetKm) {
            pts.add(((bKwh / bKm) * 100.0).toFloat().coerceIn(0f, 40f))
            bKm = 0.0
            bKwh = 0.0
        }
    }
    if (bKm >= 1.5 && bKwh > 0.0) {
        pts.add(((bKwh / bKm) * 100.0).toFloat().coerceIn(0f, 40f))
    }

    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp)) {
        Txt("■ ", 12.5.sp, color = T.c.batt); Txt("kWh/100 km", 12.5.sp)
        Spacer(Modifier.weight(1f))
        Txt("Consumo médio: ${avg?.let { n1(it) } ?: "--"} kWh/100 km", 12.5.sp)
    }
    val xs = if (km == 50) listOf("-50km", "-40km", "-30km", "-20km", "-10km", "agora") else listOf("-100km", "-80km", "-60km", "-40km", "-20km", "agora")
    val hi = maxOf(25f, kotlin.math.ceil(((pts.maxOrNull() ?: 15f) + 4f) / 5f) * 5f)
    LineChart(pts, 0f, hi, T.c.batt, w = 470f, h = 200f, xLabels = xs, zero = false)
    if (pts.size < 2) Muted("A curva aparece depois de rodar pelo menos ${(bucketTargetKm * 2).toInt()} km.", 12.sp)
    else Muted("Baseado em ${n1(accKm)} km rodados (${windowTrips.size} viagens · ${n1(accKwh)} kWh).", 11.5.sp)
}

/** Linha .sess do registro de viagens: quanto foi gasto em cada trajeto. */
@Composable
private fun TripLog(trips: List<Trip>, price: Double) {
    if (trips.isEmpty()) { Muted("Nenhuma viagem gravada ainda. O app grava cada viagem sozinho, sem você apertar nada."); return }
    Column {
        trips.forEachIndexed { i, t ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt(dayLabel(t.startMs), 14.sp); Spacer(Modifier.width(8.dp)); Txt("${hm(t.startMs)} – ${hm(t.endMs ?: t.startMs)}", 12.5.sp, color = T.c.muted)
                }
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(Modifier.width(96.dp), verticalAlignment = Alignment.Bottom) { Num(n1(t.km), 24.sp); Txt(" km", 12.sp, color = T.c.muted) }
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Txt("Bateria ${n1(t.soc0)}% → ${n1(t.soc1)}%", 12.sp, color = T.c.muted); Spacer(Modifier.width(4.dp)); Info("socRange")
                            Spacer(Modifier.weight(1f)); Txt("${n1(t.soc1 - t.soc0)}%", 12.sp, color = T.c.muted)
                        }
                        SocBar(t.soc1, t.soc0, T.c.e4)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Num(money(t.kwh * price), 18.sp, weight = FontWeight.Medium)
                        Txt("${n1(t.kwh)} kWh gastos", 11.5.sp, color = T.c.muted)
                    }
                }
            }
            if (i < trips.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(T.c.line))
        }
    }
}

/** Diagnóstico de condução, a partir das leituras de velocidade gravadas a cada segundo. */
@Composable
private fun Diagnosis(trips: List<Trip>) {
    CardHead("Nota de condução", tip = "coach", size = 16.sp, weight = FontWeight.Normal)
    val rec = trips.filter { it.hasDiag && it.km >= 1f }
    if (rec.isEmpty()) {
        Muted("Aparece depois de uma viagem de 1 km ou mais gravada pelo app.", modifier = Modifier.padding(top = 8.dp))
    } else {
        val km = rec.sumOf { it.km.toDouble() }
        val acc = rec.sumOf { it.hardAcc.toDouble() }; val brk = rec.sumOf { it.hardBrk.toDouble() }
        val nota = (10 - (acc + brk) / km * 10).coerceIn(0.0, 10.0)
        val nL = rec.sumOf { it.launches }
        val lAvg = if (nL > 0) rec.sumOf { it.launchSum } / nL else null
        val peak = rec.maxOf { it.maxKmh }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Txt(n1(nota), 44.sp, family = Barlow, maxLines = 1)
            Muted(
                (if (nota >= 8) "Muito suave" else if (nota >= 6) "Razoável" else "Brusco") + " · ${n1(km)} km em ${rec.size} viagens",
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        Meter(nota.toFloat() * 10, if (nota >= 8) T.c.ok else if (nota >= 6) T.c.test else T.c.miss)
        Muted("Cada aceleração ou freada forte tira pontos. Sem nenhuma, a nota é 10.", 12.sp, Modifier.padding(top = 8.dp, bottom = 4.dp))
        Li(
            "Arrancada", lAvg?.let { "De 0 a 20 km/h · " + if (it < 3) "suave" else if (it < 6) "normal" else "forte" } ?: "Sem arrancadas gravadas",
            lAvg?.let { "${n1(it)} km/h/s" } ?: "—"
        )
        Li("Acelerações fortes", "por 10 km rodados", n1(acc / km * 10))
        Li("Freadas fortes", "por 10 km rodados", n1(brk / km * 10))
        Li("Pico de velocidade", "maior velocidade nas viagens", "${n0(peak)} km/h", last = true)
    }
    val withCons = trips.filter { it.cons != null }
    fun avgCons(l: List<Trip>) = if (l.isEmpty()) null else (l.sumOf { it.kwh.toDouble() } / l.sumOf { it.km.toDouble() } * 100)
    if (withCons.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        Li("Consumo na cidade", "Viagens com média abaixo de 50 km/h", avgCons(withCons.filter { it.avgSpeed < 50 })?.let { n1(it) + " kWh/100 km" } ?: "—")
        Li("Consumo na estrada", "Viagens com média de 50 km/h ou mais", avgCons(withCons.filter { it.avgSpeed >= 50 })?.let { n1(it) + " kWh/100 km" } ?: "—", last = true)
    }
}

@Suppress("unused") private val keepImports = listOf(TextAlign.Center, Brush.horizontalGradient(listOf(Color.Red, Color.Red)), Modifier.fillMaxHeight())
