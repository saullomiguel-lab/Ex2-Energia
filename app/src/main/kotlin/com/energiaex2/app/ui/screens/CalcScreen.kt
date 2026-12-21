package com.energiaex2.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.energiaex2.app.car.CarRepository
import com.energiaex2.app.data.Db
import com.energiaex2.app.data.Recorder
import com.energiaex2.app.model.ConsSource
import com.energiaex2.app.model.Mode
import com.energiaex2.app.model.RangeModel
import com.energiaex2.app.model.Scenario
import com.energiaex2.app.model.Terrain
import com.energiaex2.app.ui.AppState
import com.energiaex2.app.ui.Barlow
import com.energiaex2.app.ui.Card
import com.energiaex2.app.ui.CardHead
import com.energiaex2.app.ui.CDesc
import com.energiaex2.app.ui.Fl
import com.energiaex2.app.ui.Ghost
import com.energiaex2.app.ui.Expander
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.energiaex2.app.ui.Info
import com.energiaex2.app.ui.KV
import com.energiaex2.app.ui.Mini
import com.energiaex2.app.ui.Muted
import com.energiaex2.app.ui.NumIn
import com.energiaex2.app.ui.Num
import com.energiaex2.app.ui.Pill
import com.energiaex2.app.ui.PillKind
import com.energiaex2.app.ui.Res
import com.energiaex2.app.ui.SBar
import com.energiaex2.app.ui.Seek
import com.energiaex2.app.ui.Seg
import com.energiaex2.app.ui.SegGrid2
import com.energiaex2.app.ui.Stat
import com.energiaex2.app.ui.T
import com.energiaex2.app.ui.TlLeg
import com.energiaex2.app.ui.Txt
import com.energiaex2.app.ui.dur
import com.energiaex2.app.ui.n0
import com.energiaex2.app.ui.n1
import com.energiaex2.app.ui.parseBR
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.foundation.background as bg

/** Fator pessoal: quanto as viagens gravadas gastaram a mais (ou a menos) que o modelo. */
fun historyFactor(db: Db): Float? {
    val trips = db.trips(limit = 200).filter { !it.active && it.km >= 5f && it.cons != null }
    if (trips.size < 3) return null
    var real = 0.0; var model = 0.0
    trips.forEach { t ->
        val temp = t.ambientC?.roundToInt() ?: 25
        val sc = if (t.avgSpeed < 50f) Scenario(mode = Mode.CITY, temp = temp, ac = temp > 22)
        else Scenario(mode = Mode.ROAD, v = t.avgSpeed.roundToInt().coerceIn(60, 130), temp = temp, ac = temp > 22)
        real += t.kwh; model += RangeModel.model(sc).total * t.km / 100.0
    }
    return if (model > 0) (real / model).toFloat().coerceIn(0.6f, 1.6f) else null
}

@Composable
fun CalcScreen(state: AppState) {
    val car by CarRepository.state.collectAsState()
    val live by Recorder.liveConsumption.collectAsState()
    val ver by state.db.version.collectAsState()
    val histF = remember(ver) { historyFactor(state.db) }
    val c = state.scenario
    fun set(f: (Scenario) -> Scenario) { state.scenario = f(state.scenario) }
    val calc = RangeModel.Calc(c, histF, live.kwhPer100)
    var more by rememberSaveable { mutableStateOf(false) }
    var parts by rememberSaveable { mutableStateOf(false) }

    // .sub
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Txt("Autonomia real", 17.sp, FontWeight.Medium)
            Muted("Quanto o carro anda de verdade, do seu jeito de dirigir", 13.sp)
        }
        car.soc?.let { Pill("Carro: ${n0(it)}% · painel ${car.panelRangeKm ?: n0(it * RangeModel.PKM)} km", PillKind.LIVE) }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        // ---------- coluna 1 (292px): só o essencial do cenário; o resto fica em "Mais condições" ----------
        Column(Modifier.width(292.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Card {
                Txt("Cenário", 16.sp)
                Seg(listOf(Mode.CITY to "Cidade", Mode.ROAD to "Estrada", Mode.MIX to "Misto"), c.mode, { m -> set { it.copy(mode = m) } }, sm = true, fullw = true, modifier = Modifier.padding(top = 10.dp))
                if (c.mode != Mode.CITY) {
                    Fl("Velocidade na estrada")
                    Seek(c.v, 60, 130, " km/h", { v -> set { it.copy(v = v) } }, sm = true)
                }
                Fl("Bateria agora")
                Seek(c.soc.roundToInt(), 5, 100, "%", { v -> state.manualSoc = true; set { it.copy(soc = v.toFloat()) } }, sm = true)
                CDesc(car.soc?.let { "Lida do carro: ${n1(it)}% · bateria de ${n1(RangeModel.E)} kWh" } ?: "Sem leitura do carro · bateria de ${n1(RangeModel.E)} kWh")
                Fl("Temperatura lá fora", tip = "ambTemp")
                Seek(c.temp, 5, 42, " °C", { v -> state.manualTemp = true; set { it.copy(temp = v) } }, sm = true)
                car.ambientC?.let { CDesc("Sensor do carro: ${n1(it)} °C") }
                if (state.manualSoc || state.manualTemp) {
                    val what = listOfNotNull(if (state.manualSoc) "a bateria" else null, if (state.manualTemp) "a temperatura" else null)
                    CDesc("Você mudou ${what.joinToString(" e ")}. O resto segue o carro.")
                    Ghost("Voltar ao sinal do carro", modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        val soc = car.soc; val amb = car.ambientC?.toInt()?.coerceIn(5, 42)
                        set { it.copy(soc = if (state.manualSoc && soc != null) soc else it.soc, temp = if (state.manualTemp && amb != null) amb else it.temp) }
                        state.manualSoc = false; state.manualTemp = false
                    }
                }
                Mini("Ar-condicionado ligado", c.ac) { v -> set { it.copy(ac = v) } }
            }
            Card {
                Expander("Mais condições e consumo", more, { more = !more }) {
                    Mini("Chuva ou pista molhada", c.rain) { v -> set { it.copy(rain = v) } }
                    Mini("Porta-malas cheio", c.bag) { v -> set { it.copy(bag = v) } }
                    Fl("Pessoas no carro")
                    Seg((1..5).map { it to "$it" }, c.people, { v -> set { it.copy(people = v) } }, sm = true, fullw = true, modifier = Modifier.padding(top = 8.dp))
                    Fl("Relevo")
                    Seg(listOf(Terrain.FLAT to "Plano", Terrain.ROLLING to "Ondulado", Terrain.MOUNTAIN to "Serra"), c.terrain, { v -> set { it.copy(terrain = v) } }, sm = true, fullw = true, modifier = Modifier.padding(top = 8.dp))
                    Fl("Consumo usado", tip = "consSrc")
                    SegGrid2(listOf(ConsSource.MODEL to "Modelo", ConsSource.HISTORY to "Meu histórico", ConsSource.LIVE to "Carro agora", ConsSource.MANUAL to "Digitar"), c.src, { v -> set { it.copy(src = v) } })
                    if (c.src == ConsSource.MANUAL) {
                        NumIn(n1(c.manual), "kWh/100 km", { set { it.copy(manual = (it.manual - .1f).coerceAtLeast(4f)) } }, { set { it.copy(manual = (it.manual + .1f).coerceAtMost(40f)) } },
                            { t -> parseBR(t)?.let { v -> if (v > 3 && v < 40) set { it.copy(manual = v.toFloat()) } } })
                    }
                    CDesc(when (c.src) {
                        ConsSource.MODEL -> "Modelo calibrado com testes do EX2 publicados no Brasil."
                        ConsSource.HISTORY -> histF?.let {
                            val p = ((it - 1) * 100).roundToInt()
                            "Seu histórico (medido nas suas viagens): ${if (p >= 0) "$p% a mais" else "${-p}% a menos"} que o modelo."
                        } ?: "Ainda não há viagens gravadas suficientes (3 com mais de 5 km). Usando o modelo."
                        ConsSource.LIVE -> live.kwhPer100?.let { "Consumo real dos últimos ${n1(live.overKm)} km: ${n1(it)} kWh/100 km." }
                            ?: "Precisa rodar pelo menos 3 km para medir. Usando o modelo."
                        ConsSource.MANUAL -> "Valor digitado por você."
                    })
                }
            }
        }

        // ---------- coluna 2 (1fr) ----------
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Hero(calc)
            Card {
                CardHead("Vou chegar?", size = 16.sp, weight = FontWeight.Normal)
                CDesc("Distância até o destino ou o próximo eletroposto")
                NumIn("${c.dist}", "km", { set { it.copy(dist = (it.dist - 10).coerceAtLeast(5)) } }, { set { it.copy(dist = it.dist + 10) } },
                    { t -> parseBR(t)?.takeIf { it > 0 }?.let { v -> set { it.copy(dist = v.roundToInt()) } } })
                Fl("Reserva na chegada", tip = "reserve")
                Seek(c.reserve, 0, 25, "%", { v -> set { it.copy(reserve = v) } }, sm = true)
                TripResult(calc)
            }
            Card(padding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 10.dp)) { ArrivalChart(calc) }
            Card {
                val m = RangeModel.model(c)
                Expander("Para onde vai a energia · ${n1(m.total * calc.factor())} kWh/100 km", parts, { parts = !parts }) { Parts(calc) }
            }
        }

        // ---------- coluna 3 (300px) ----------
        Column(Modifier.width(300.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Card { KmTable(calc) }
            Card {
                CTitleRow("Conversor do painel", "panelConv")
                CDesc("Digite o que o painel está mostrando")
                NumIn("${c.panel}", "km", { set { it.copy(panel = (it.panel - 10).coerceAtLeast(0)) } }, { set { it.copy(panel = it.panel + 10) } },
                    { t -> parseBR(t)?.takeIf { it >= 0 }?.let { v -> set { it.copy(panel = v.roundToInt()) } } })
                val cu = calc.consAt(); val sp = (c.panel / RangeModel.PKM).coerceAtMost(100f); val real = calc.rng(sp, 0f, cu)
                Res(T.c.ok) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Num("${n0(real)} km", 28.sp, weight = FontWeight.Medium); Txt(" reais", 14.sp, color = T.c.muted, modifier = Modifier.padding(start = 6.dp, bottom = 4.dp))
                    }
                    CDesc("${c.panel} km no painel ≈ ${n0(sp)}% de bateria. Neste cenário cada 1% rende ${n1(RangeModel.E / cu)} km; o painel conta ${n1(RangeModel.PKM)}.")
                }
            }
        }
    }
}

@Composable
private fun CTitleRow(t: String, tip: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Txt(t, 16.sp); Info(tip) }
}

@Composable
private fun Hero(calc: RangeModel.Calc) {
    val c = calc.c
    val cu = calc.consAt(); val real = calc.rng(c.soc, c.reserve.toFloat(), cu); val r0 = calc.rng(c.soc, 0f, cu)
    val pan = c.soc * RangeModel.PKM; val diff = pan - r0
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Txt("Autonomia real agora", 16.sp); Info("calcWhy")
            }
            Pill("${n0(c.soc)}% de bateria", PillKind.BLUE)
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Num(n0(real), 58.sp, weight = FontWeight.Normal)
                Txt(" km", 18.sp, color = T.c.muted, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
            }
            Muted("até ${c.reserve}% de reserva\n${n0(r0)} km até zerar", 13.sp, Modifier.padding(bottom = 6.dp))
        }
        KV(listOf(
            Stat("${n0(pan)} km", "O painel mostra", tip = null),
            Stat(if (diff >= 0) "−${n0(diff)} km" else "+${n0(-diff)} km", if (diff >= 0) "${(diff / pan * 100).roundToInt()}% a menos que o painel" else "a mais que o painel",
                color = if (diff >= 0) T.c.miss else T.c.ok),
            Stat(n1(cu), "kWh/100 km · ${n1(100 / cu)} km/kWh"),
        ), cols = 3, top = 12.dp)
    }
}

@Composable
private fun TripResult(calc: RangeModel.Calc) {
    val c = calc.c
    val cu = calc.consAt(); val arr = calc.arrAt(); val left = calc.rng(arr, 0f, cu)
    val color = when { arr >= c.reserve -> T.c.ok; arr >= 0 -> T.c.test; else -> T.c.miss }
    Res(color) {
        when {
            arr >= 0 -> {
                Txt("${arr.roundToInt()}% na chegada", 28.sp, FontWeight.Medium, family = Barlow)
                Muted(
                    if (arr >= c.reserve) "Sobram ≈ ${n0(left)} km reais · viagem de ${dur(calc.hours().toDouble())}"
                    else "Chega, mas abaixo da reserva de ${c.reserve}%. Sobram só ≈ ${n0(left)} km.", 13.sp
                )
            }
            else -> {
                Txt("Não chega", 22.sp, FontWeight.Medium, family = Barlow)
                Muted(
                    "Faltam ${(-arr).roundToInt()}% de bateria (≈ ${n1(-arr / 100 * RangeModel.E)} kWh). Com o que tem, anda ≈ ${n0(calc.rng(c.soc, 0f, cu))} km. " +
                        "Pare para carregar antes de ${n0(calc.rng(c.soc, c.reserve.toFloat(), cu))} km.", 13.sp
                )
            }
        }
    }
    if (c.mode != Mode.CITY) {
        val best = calc.bestSpeed()
        val adv = when {
            best == null -> "Nem a 60 km/h você chega com a reserva. Planeje uma parada para carregar."
            best >= c.v -> {
                val v2 = minOf(130, c.v + 10)
                if (v2 > c.v) "Dá para manter ${c.v} km/h. A $v2 km/h chegaria com ${calc.arrAt(c.copy(v = v2)).roundToInt()}%." else "Dá para manter ${c.v} km/h."
            }
            else -> {
                val dt = (calc.hours(best) - calc.hours()) * 60
                "Para chegar com ${c.reserve}%, ande no máximo a $best km/h. Chega com ${calc.arrAt(c.copy(v = best)).roundToInt()}% e leva só ${maxOf(1, dt.roundToInt())} min a mais."
            }
        }
        CDesc(adv, Modifier.padding(top = 10.dp))
    }
    CDesc("No painel, estes ${c.dist} km vão descontar ≈ ${n0((c.soc - arr.coerceAtLeast(0f)) * RangeModel.PKM)} km.", Modifier.padding(top = 8.dp))
}

@Composable
private fun ArrivalChart(calc: RangeModel.Calc) {
    val c = calc.c
    Row(verticalAlignment = Alignment.CenterVertically) {
        Txt("Chegada conforme a velocidade", 16.sp, modifier = Modifier.weight(1f)); Muted("km/h", 13.sp)
    }
    if (c.mode == Mode.CITY) {
        CDesc("Na cidade a velocidade quase não muda o consumo. Escolha Estrada ou Misto para ver o efeito da velocidade.")
        return
    }
    val pts = (60..130 step 5).map { it to calc.arrAt(c.copy(v = it)) }
    val ymax = ceil(maxOf(c.soc, 10f) / 10f) * 10f
    val ymin = minOf(0f, floor(pts.minOf { it.second } / 10f) * 10f)
    val w = 352f; val h = 150f
    val muted = T.c.muted; val miss = T.c.miss; val test = T.c.test; val blue = T.c.blue; val ok = T.c.ok; val ink = T.c.ink; val card = T.c.card
    val textM = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        val s = maxWidth.value / w
        Canvas(Modifier.fillMaxWidth().height((h * s).dp)) {
            val k = size.width / w
            val l = 30f; val r = 8f; val t = 10f
            val pw = w - l - r; val ph = h - t - 22f
            fun x(v: Int) = (l + pw * (v - 60) / 70f) * k
            fun y(v: Float) = (t + ph * (ymax - v) / (ymax - ymin)) * k
            val st = TextStyle(fontSize = (10.5f * s).sp, color = muted)
            listOf(ymax, c.reserve.toFloat(), ymin).forEach { v ->
                val lay = textM.measure("${v.roundToInt()}%", st)
                drawText(lay, topLeft = Offset((l - 5f) * k - lay.size.width, y(v) - lay.size.height / 2f))
            }
            listOf(60, 80, 100, 120, 130).forEach { v ->
                val lay = textM.measure("$v", st)
                drawText(lay, topLeft = Offset(x(v) - lay.size.width / 2f, (h - 4f) * k - lay.size.height))
            }
            drawLine(miss.copy(alpha = .6f), Offset(l * k, y(0f)), Offset((w - r) * k, y(0f)), 1f * k)
            drawLine(test, Offset(l * k, y(c.reserve.toFloat())), Offset((w - r) * k, y(c.reserve.toFloat())), 1f * k, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f * k, 4f * k)))
            val p = Path().apply { pts.forEachIndexed { i, (v, sv) -> if (i == 0) moveTo(x(v), y(sv)) else lineTo(x(v), y(sv)) } }
            drawPath(p, blue, style = Stroke(2.5f * k))
            pts.filter { it.first % 10 == 0 }.forEach { (v, sv) -> drawCircle(if (sv >= c.reserve) ok else if (sv >= 0) test else miss, 3f * k, Offset(x(v), y(sv))) }
            val cur = calc.arrAt()
            drawLine(ink.copy(alpha = .25f), Offset(x(c.v), t * k), Offset(x(c.v), y(ymin)), 1f * k)
            drawCircle(blue, 6f * k, Offset(x(c.v), y(cur)))
            drawCircle(card, 2f * k, Offset(x(c.v), y(cur)))
        }
    }
    TlLeg(listOf("reserva ${c.reserve}%" to T.c.test, "bateria zerada" to T.c.miss, "você: ${c.v} km/h" to T.c.blue))
}

@Composable
private fun Parts(calc: RangeModel.Calc) {
    val m = RangeModel.model(calc.c); val f = calc.factor()
    SBar(m.parts.map { it.kwh to Color(it.color) })
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        m.parts.filter { it.kwh > .05f }.forEach { p ->
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).background(Color(p.color))); Spacer(Modifier.width(5.dp)); Txt(p.label, 12.5.sp)
                }
                Txt(n1(p.kwh * f), 13.sp, FontWeight.SemiBold, modifier = Modifier.padding(start = 12.dp))
                Muted("${(p.kwh / m.total * 100).roundToInt()}%", 12.sp, modifier = Modifier.padding(start = 12.dp))
            }
        }
    }
    if (abs(f - 1f) > 0.005f) CDesc("Ajustado ${if (f > 1) "+" else ""}${((f - 1) * 100).roundToInt()}% pelo consumo ${
        when (calc.c.src) { ConsSource.HISTORY -> "do seu histórico"; ConsSource.LIVE -> "medido agora"; else -> "digitado" }
    }.")
}

@Composable
private fun KmTable(calc: RangeModel.Calc) {
    val c = calc.c
    val cu = calc.consAt(); val cc = calc.consAt(c.copy(mode = Mode.CITY))
    val c100 = calc.consAt(c.copy(mode = Mode.ROAD, v = 100)); val c120 = calc.consAt(c.copy(mode = Mode.ROAD, v = 120))
    Txt("Quanto anda com cada %", 16.sp)
    CDesc("km até zerar, nas condições escolhidas")
    @Composable fun RowT(cells: List<String>, header: Boolean = false, near: Boolean = false) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).background(if (near) T.c.blue.copy(alpha = .08f) else Color.Transparent)) {
            cells.forEachIndexed { i, s ->
                val color = when {
                    header -> T.c.muted
                    i == 5 -> T.c.muted
                    i == 1 -> T.c.blue
                    else -> T.c.ink
                }
                Txt(s, if (header) 11.sp else 13.sp, if (i == 1 && !header) FontWeight.SemiBold else FontWeight.Normal, color,
                    Modifier.weight(1f), align = TextAlign.End, maxLines = 1, strike = !header && i == 5)
            }
        }
    }
    RowT(listOf("Bateria", "Agora", "Cidade", "100", "120", "Painel"), header = true)
    for (p in 100 downTo 10 step 10) {
        val pf = p.toFloat()
        RowT(listOf("$p%", n0(calc.rng(pf, 0f, cu)), n0(calc.rng(pf, 0f, cc)), n0(calc.rng(pf, 0f, c100)), n0(calc.rng(pf, 0f, c120)), n0(pf * RangeModel.PKM)), near = abs(p - c.soc) < 5)
    }
    CDesc("\"Agora\" usa ${n1(cu)} kWh/100 km. Cidade ${n1(cc)}, 100 km/h ${n1(c100)}, 120 km/h ${n1(c120)}.", Modifier.padding(top = 6.dp))
}
