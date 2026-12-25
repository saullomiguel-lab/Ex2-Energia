package com.energiaex2.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.energiaex2.app.BuildConfig
import com.energiaex2.app.car.CarRepository
import com.energiaex2.app.car.CarState
import com.energiaex2.app.car.DemoScenario
import com.energiaex2.app.car.Plug
import com.energiaex2.app.car.Source
import com.energiaex2.app.data.AppRelease
import com.energiaex2.app.data.AppUpdater
import com.energiaex2.app.data.ChargeSlices
import com.energiaex2.app.data.Energy
import com.energiaex2.app.data.Recorder
import com.energiaex2.app.data.UpdateUiState
import com.energiaex2.app.ui.Act
import com.energiaex2.app.ui.AppDialog
import com.energiaex2.app.ui.AppState
import com.energiaex2.app.ui.BaseText
import com.energiaex2.app.ui.Inter
import com.energiaex2.app.ui.LocalAppLang
import com.energiaex2.app.ui.Meter
import com.energiaex2.app.ui.Tog
import com.energiaex2.app.ui.Card
import com.energiaex2.app.ui.GeelyFont
import com.energiaex2.app.ui.Ghost
import com.energiaex2.app.ui.money
import com.energiaex2.app.ui.CardHead
import com.energiaex2.app.ui.CDesc
import com.energiaex2.app.ui.ChartCard
import com.energiaex2.app.ui.Hero
import com.energiaex2.app.ui.Info
import com.energiaex2.app.ui.KV
import com.energiaex2.app.ui.LineChart
import com.energiaex2.app.ui.Lbl
import com.energiaex2.app.ui.Meter
import com.energiaex2.app.ui.Muted
import com.energiaex2.app.ui.Num
import com.energiaex2.app.ui.Pill
import com.energiaex2.app.ui.PillKind
import com.energiaex2.app.ui.Seg
import com.energiaex2.app.ui.Sig
import com.energiaex2.app.ui.Stat
import com.energiaex2.app.ui.Sub
import com.energiaex2.app.ui.T
import com.energiaex2.app.ui.Txt
import com.energiaex2.app.ui.View
import com.energiaex2.app.ui.dur
import com.energiaex2.app.ui.n0
import com.energiaex2.app.ui.n1
import com.energiaex2.app.ui.n2
import kotlin.math.abs
import kotlin.math.ceil
import androidx.compose.foundation.layout.Box as LBox

/** Largura da coluna do meio/direita em telas largas: .wgrid = 270 | 1fr | 250. */
@Composable
private fun WideRow(left: @Composable () -> Unit, middle: @Composable () -> Unit, right: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.width(270.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { left() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) { middle() }
        Column(Modifier.width(250.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { right() }
    }
}

// ---------------- Viagem ao vivo ----------------
@Composable
fun LiveTripScreen(state: AppState) {
    val car by CarRepository.state.collectAsState()
    val live by CarRepository.live.collectAsState()
    val tripStats by Recorder.liveTrip.collectAsState()
    val ver by state.db.version.collectAsState()
    val activeTrip = remember(ver) { state.db.activeTrip() }
    val lastTrip = remember(ver) { state.db.trips(limit = 1).firstOrNull() }
    val trip = activeTrip ?: lastTrip
    val isLive = activeTrip != null
    val sliceSnap = remember(ver, car.soc) { ChargeSlices.compute(state.db, car.soc) }
    val activePrice = sliceSnap.activePricePerKwh
    val activePriceLabel = sliceSnap.activeSliceLabel
    val avgKwhPerKm = sliceSnap.avgKwhPerKm

    val secs = when {
        activeTrip != null -> ((System.currentTimeMillis() - activeTrip.startMs) / 1000).coerceAtLeast(0L)
        trip != null -> (((trip.endMs ?: trip.startMs) - trip.startMs) / 1000).coerceAtLeast(trip.driveSec)
        else -> 0L
    }
    val km = when {
        activeTrip != null -> ((car.odometerKm ?: activeTrip.odo1) - activeTrip.odo0).coerceAtLeast(0f)
        trip != null -> trip.km
        else -> 0f
    }
    val socNow = if (isLive) (car.soc ?: trip?.soc1) else trip?.soc1
    val usedPct = trip?.let { (it.soc0 - (socNow ?: it.soc0)).coerceAtLeast(0f) } ?: 0f
    val kwhUsed = usedPct / 100f * Energy.CAPACITY_KWH
    val tripCost = kwhUsed * activePrice
    val tripCpk = if (km >= 0.5f && tripCost > 0.0) tripCost / km else null

    // Nunca zera ao parar o carro: usa a memória ao vivo se for a mesma viagem, ou o valor persistido no banco.
    val regenKwh = when {
        trip != null && tripStats.tripId == trip.id -> maxOf(tripStats.regenKwh, trip.regenKwh)
        trip != null -> trip.regenKwh
        else -> 0f
    }
    val regenMoney = regenKwh * activePrice
    val regenKm = regenKwh / avgKwhPerKm

    Sub(
        "Viagem ao vivo",
        { state.go(View.Trips) },
        small = when {
            activeTrip != null -> "Iniciada às ${hm(activeTrip.startMs)}"
            trip != null -> "Última viagem · ${dayLabel(trip.startMs)} ${hm(trip.startMs)} – ${trip.endMs?.let(::hm) ?: ""}"
            else -> "Aguardando você sair"
        },
        extras = {
            Pill(if (isLive) "Ao vivo" else "Última viagem", if (isLive) PillKind.LIVE else PillKind.BLUE)
            Info("live")
        }
    )

    WideRow(
        left = {
            Card {
                Hero("Distância", n1(km), "km", T.c.e2, vSize = 40.sp, below = {
                    Muted("Duração %02d:%02d".format(secs / 60, secs % 60), 12.sp)
                })
                Hero("Custo da viagem", money(tripCost), color = T.c.batt, vSize = 32.sp, below = {
                    Muted(
                        "${n2(kwhUsed)} kWh · ${money(activePrice)}/kWh" +
                            (tripCpk?.let { " · ${money(it)}/km" } ?: ""),
                        12.sp
                    )
                })
                Hero("Velocidade", car.speedKmh?.let { n0(it) } ?: "--", "km/h")
                Hero("Bateria", car.soc?.let { n1(it) } ?: "--", "%", last = false, below = {
                    trip?.let { Muted("Saiu com ${n1(it.soc0)}% · usou ${n1(usedPct)}%", 12.sp) }
                    Meter(car.soc ?: 0f)
                })
                val liveScore = if (trip != null && km >= 0.5f) {
                    (10.0 - (trip.hardAcc + trip.hardBrk) / km.toDouble() * 10.0).coerceIn(0.0, 10.0)
                } else null
                Hero(
                    "Nota de condução",
                    liveScore?.let { n1(it) } ?: "—",
                    color = liveScore?.let { if (it >= 8.0) T.c.ok else if (it >= 6.0) T.c.test else T.c.miss } ?: T.c.ink,
                    tip = "coach", last = true, vSize = 30.sp,
                    below = {
                        if (liveScore != null && trip != null) {
                            Muted("${trip.hardAcc} acel. · ${trip.hardBrk} freadas fortes", 12.sp)
                        } else {
                            Muted("aparece após rodar 0,5 km na viagem", 12.sp)
                        }
                    }
                )
            }
        },
        middle = {
            Card {
                CardHead("Regeneração na viagem", trailing = {
                    Pill(
                        if (regenKm >= 0.05) "+${n1(regenKm)} km grátis" else "0,0 km grátis",
                        if (regenKm >= 0.05) PillKind.LIVE else PillKind.BLUE
                    )
                })
                KV(listOf(
                    Stat("${n2(regenKwh)} kWh", "Regenerado", T.c.batt),
                    Stat("+${n1(regenKm)} km", "Km a custo zero", T.c.batt),
                    Stat(money(regenMoney), "Economia ($activePriceLabel)", T.c.batt),
                ), cols = 3, top = 10.dp)
                CDesc(
                    if (regenKm >= 0.05) {
                        "Com a regeneração ${if (isLive) "até agora" else "nessa viagem"} você ganhou +${n1(regenKm)} km a mais a custo zero " +
                            "(economizou ${money(regenMoney)} a ${money(activePrice)}/kWh · média ${n1(avgKwhPerKm * 100)} kWh/100 km)."
                    } else {
                        "Quando você frear ou descer ladeiras, os km ganhos a custo zero e a economia em reais aparecem aqui."
                    }
                )
            }
            ChartCard("Velocidade", "últimos 30 s · km/h") { LineChart(live.speed, 0f, 80f, T.c.e2, 560f, 118f) }
            ChartCard("Potência no motor", "kW · abaixo de 0 = regenerando", tip = "tractionPower") {
                val mp = live.motorPower
                val hi = maxOf(30f, ceil(((mp.maxOrNull() ?: 0f) + 5f) / 10f) * 10f)
                val lo = minOf(-10f, -ceil((-(mp.minOrNull() ?: 0f) + 5f) / 10f) * 10f)
                LineChart(mp, lo, hi, T.c.e1, 560f, 118f, zero = true)
                if (mp.isEmpty()) Muted("Roadcast: ${car.roadcastStatus ?: "conectando…"}", 12.sp)
            }
            ChartCard("Corrente na bateria", "A") { LineChart(live.chargeCurrent, -30f, 80f, T.c.e4, 560f, 118f, zero = true) }
        },
        right = {
            Card {
                Txt("Mais detalhes", 16.sp)
                Sig("Eficiência da viagem", if (km >= 1f && kwhUsed >= 0.1f) "${n0(kwhUsed / km * 1000)} Wh/km" else "—", "Energia por km nesta viagem")
                Sig("Potência no motor", car.motorPowerKw?.let { "${if (it > 0) "+" else ""}${n1(it)} kW" } ?: "—", tip = null)
                Sig("Inclinação da via", car.roadInclinePct?.let { "${if (it > 0) "+" else ""}${n1(it)}%" } ?: "—", tip = "incline")
                Sig("Tensão da bateria (HV)", car.packVoltageV?.let { "${n1(it)} V" } ?: "—")
                Sig("Pedal acelerador / freio", car.accelPedalPct?.let { "${n0(it)}%" + if (car.brakePressed == true) " · Freio" else "" } ?: "—")
                Sig("Nível de regeneração", car.regenLevel ?: "—", tip = "regenLevel")
                Sig("Bateria 12V", car.battery12vV?.let { n1(it) + " V" } ?: "—")
                Sig("Ar-condicionado", car.acOn?.let { if (it) "Ligado" else "Desligado" } ?: "—")
                Sig("Corrente na bateria", (car.packCurrentA ?: car.chargeCurrentA)?.let { n1(it) + " A" } ?: "—", last = true)
            }
        }
    )
}

// ---------------- Recarga ao vivo ----------------
@Composable
fun LiveChargeScreen(state: AppState) {
    val car by CarRepository.state.collectAsState()
    val ctrl by CarRepository.chargeControl.collectAsState()
    val live by CarRepository.live.collectAsState()
    val ver by state.db.version.collectAsState()
    val s = remember(ver) { state.db.activeCharge() }
    val stations = remember(ver) { state.db.stations() }
    val dp = remember(ver) { state.db.defaultPrice }
    var pick by remember { mutableStateOf(false) }
    var trip by remember { mutableStateOf(false) }
    val soc = car.soc
    val station = stations.firstOrNull { it.id == s?.stationId }
    val effLimit = ctrl.effectiveLimitPct(car)
    val toLimit = soc?.let { (effLimit - it).coerceAtLeast(0f) / 100f * Energy.CAPACITY_KWH }
    Sub(
        "Recarga ao vivo", { state.go(View.ChargeV) },
        small = s?.let { "Começou às ${hm(it.startMs)} · há ${dur(it.hours())}" } ?: if (car.plugged) "Conectado, sem carregar" else "Desconectado",
        extras = {
            if (car.isCharging) Pill("Carregando", PillKind.LIVE)
            Pill(if (car.plug == Plug.DC) "DC" else "AC", PillKind.BLUE)
            Info("live")
        },
        trailing = {
            if (car.isCharging) Ghost("Parar carga", danger = true) { CarRepository.stopCharging() }
        },
    )
    WideRow(
        left = {
            Card {
                Hero("Potência da tomada", car.chargePowerKw?.let { n2(it) } ?: "--", "kW", T.c.batt, tip = "wallPower")
                Hero("Bateria", soc?.let { n1(it) } ?: "--", "%", below = {
                    s?.let { Muted("Começou em ${n1(it.soc0)}% · limite $effLimit%", 12.sp) }
                    Meter(soc ?: 0f)
                })
                Hero("Corrente na bateria", (car.packCurrentA ?: car.chargeCurrentA)?.let { n1(abs(it)) } ?: "--", "A", T.c.e4, tip = "battCurrent")
                Hero(
                    "Eficiência do carregador",
                    car.obcEfficiencyPct?.let { n0(it) } ?: "—",
                    "%",
                    tip = "obc",
                    last = true,
                    below = {
                        Muted(
                            if (car.obcEfficiencyPct != null) "energia na bateria ÷ tomada (via Roadcast)"
                            else if (car.roadcastConnected) "aparece durante a recarga"
                            else "Roadcast: ${car.roadcastStatus ?: "conectando…"}",
                            12.sp
                        )
                    }
                )
            }
            ChartCard("Bateria", "últimos 30 s · %") {
                val b = live.soc
                if (b.size > 1) LineChart(b, b.min() - .3f, b.max() + .3f, T.c.e2, 560f, 80f, fmt = { n1(it) }) else Muted("Sem leitura.")
            }
        },
        middle = {
            Card {
                Txt("Esta recarga", 16.sp)
                KV(listOf(
                    Stat(s?.let { "${n2(it.kwh)} kWh" } ?: "—", "Entrou", T.c.batt),
                    Stat(toLimit?.let { "${n2(it)} kWh" } ?: "—", "Falta para o limite"),
                    Stat(s?.let { money(state.db.costOf(it, stations, dp)) } ?: "—", "Custo até agora"),
                ), cols = 3, top = 10.dp)
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Muted("Eletroposto desta recarga", 12.sp)
                        Txt(station?.name ?: (if (s?.tripPrice != null) "Viagem" else if (s == null) "—" else "Não escolhido"), 15.sp, FontWeight.Medium)
                        if (station != null) Muted(priceTxt(station), 12.sp)
                        else if (s?.tripPrice != null) Muted("${money(s.tripPrice)}/kWh só nesta recarga", 12.sp)
                    }
                    if (s != null) Ghost(if (station == null && s.tripPrice == null) "Escolher" else "Trocar") { pick = true }
                }
                // Projeção: o que já entrou + o que falta, pelo mesmo preço e taxa do eletroposto.
                if (s != null && toLimit != null) {
                    val price = station?.price ?: s.tripPrice ?: dp
                    val fee = station?.fee ?: 0.0
                    val remainCost = toLimit * price
                    val total = s.kwh * price + remainCost + fee
                    Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Muted("Projeção até $effLimit%", 12.sp)
                            Txt("${money(total)} no total", 15.sp, FontWeight.SemiBold)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Txt("+ ${money(remainCost)}", 15.sp, FontWeight.Medium, T.c.batt)
                            Muted("pelos ${n2(toLimit)} kWh que faltam", 12.sp)
                        }
                    }
                }
            }
            if (pick && s != null) StationPicker(
                state, "Eletroposto desta recarga", "Escolha o posto para o custo sair certo.", current = s.stationId,
                onPick = { state.db.chooseChargeStation(s.id, it) }, onDone = { pick = false }, newFor = s.id,
                onTrip = { trip = true }, tripPrice = s.tripPrice,
            )
            if (trip && s != null) TripPricePicker(state, s.id) { trip = false }
            ChartCard("Potência da tomada", "últimos 30 s · kW") {
                val p = live.chargePower
                LineChart(p, 0f, maxOf(8f, ceil((p.maxOrNull() ?: 0f) / 10f) * 10f), T.c.batt, 560f, 104f)
            }
            ChartCard("Corrente na bateria", "últimos 30 s · A") {
                val c = live.chargeCurrent.map { abs(it) }
                LineChart(c, 0f, maxOf(20f, ceil((c.maxOrNull() ?: 0f) / 10f) * 10f), T.c.e4, 560f, 104f)
            }
        },
        right = {
            Card {
                Txt("Mais detalhes", 16.sp)
                Sig("Duração", s?.let { dur(it.hours()) } ?: "—")
                Sig("Bateria na recarga", s?.let { "${n1(it.soc0)} → ${soc?.let(::n1) ?: "--"}%" } ?: "—")
                Sig("Ganhou", s?.let { "+${n1((soc ?: it.soc0) - it.soc0)}%" } ?: "—")
                Sig("Tensão da tomada", car.chargeVoltageV?.let { n0(it) + " V" } ?: "—")
                Sig("Corrente da tomada", car.chargeCurrentA?.let { n1(abs(it)) + " A" } ?: "—")
                Sig("Velocidade da carga", s?.let { "${n0(((soc ?: it.soc0) - it.soc0) / it.hours().coerceAtLeast(.05))} %/h" } ?: "—", tip = "socRate")
                Sig("Potência de pico", s?.let { "${n1(it.peakKw)} kW" } ?: "—")
                val etaMin = car.chargeEtaMin?.toInt()?.takeIf { it > 0 }
                    ?: run {
                        val p = car.chargePowerKw ?: 0f
                        val remKwh = ((effLimit - (soc ?: 0f)).coerceAtLeast(0f) / 100f * Energy.CAPACITY_KWH)
                        if (p > 0.3f) (remKwh / p * 60f).toInt() else 0
                    }
                val finishTxt = if (etaMin > 0) {
                    val fmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                    fmt.format(java.util.Date(System.currentTimeMillis() + etaMin * 60_000L))
                } else "—"
                Sig("Tempo restante (carro)", car.chargeEtaMin?.let { dur(it / 60.0) } ?: "—")
                Sig("Termina às", finishTxt)
                Sig(
                    "Limite de carga",
                    if (ctrl.fullChargeThisSession) "100% (calibração)" else "$effLimit%",
                    last = true,
                )
            }
        }
    )
}

// ---------------- Fornecimento (V2L) ----------------
@Composable
fun SupplyScreen(state: AppState) {
    val car by CarRepository.state.collectAsState()
    val v2lActive = car.isV2lActive
    val v2lReady = car.isV2lCableReady
    val p = car.v2lProtectPct
    val selectedPct = p ?: 20
    val statusTxt = when {
        v2lActive -> "Fornecendo energia pela tomada externa."
        v2lReady -> "Cabo de descarga conectado. Pronto para iniciar."
        else -> "Cabo de descarga não conectado."
    }

    Sub("Fornecimento (V2L)", { state.go(View.ChargeV) }, extras = {
        if (v2lActive) Pill("Ativo", PillKind.LIVE)
        Info("v2l")
    })

    Lbl("Saída de energia")
    Card(outline = if (v2lActive) T.c.batt else null) {
        CardHead("V2L agora", size = 16.sp, weight = FontWeight.Medium) {
            if (v2lActive) Pill("Fornecendo", PillKind.LIVE)
            else if (v2lReady) Pill("Cabo conectado", PillKind.BLUE)
            else Pill("Sem cabo", PillKind.MUTED)
        }
        CDesc(statusTxt)
        Act(
            text = if (v2lActive) "Parar saída de energia" else "Iniciar saída de energia",
            pri = !v2lActive,
            danger = v2lActive,
            enabled = v2lActive || v2lReady,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        ) {
            CarRepository.setV2lEnabled(!v2lActive)
        }
        KV(listOf(
            Stat(car.v2lPowerKw?.let { "${n2(it)} kW" } ?: "—", "Potência"),
            Stat(car.v2lVoltageV?.let { "${n0(it)} V" } ?: "—", "Tensão"),
            Stat(car.v2lCurrentA?.let { "${n1(it)} A" } ?: "—", "Corrente"),
        ), cols = 3, top = 12.dp)
    }

    Lbl("Proteção de carga no fornecimento")
    Card {
        CardHead("Parar com bateria em", tip = "v2l", size = 16.sp, weight = FontWeight.Medium) {
            val estKm = car.soc?.let { ((it - selectedPct).coerceAtLeast(0f) / 100f * Energy.CAPACITY_KWH) * 6.5f }
            Muted("Disponível ~${estKm?.let(::n0) ?: "—"} km", 13.sp)
        }
        Box(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Num("${p ?: selectedPct}", 40.sp, weight = FontWeight.Light)
                Txt(" %", 16.sp, color = T.c.muted, modifier = Modifier.padding(bottom = 6.dp))
            }
        }
        Meter((p ?: selectedPct).toFloat(), T.c.e4)
        Seg(
            options = listOf(20 to "20%", 30 to "30%", 40 to "40%", 50 to "50%"),
            selected = selectedPct,
            onSelect = { CarRepository.setV2lProtectPct(it) },
            sm = true,
            fullw = true,
            modifier = Modifier.padding(top = 14.dp),
        )
        CDesc("Quando a bateria atingir o valor escolhido, o carro encerra a saída de energia automaticamente.")
    }
}

// ---------------- Manutenção (toque longo na autonomia) ----------------
@Composable
fun MaintenanceScreen(state: AppState) {
    val car by CarRepository.state.collectAsState()
    val ver by state.db.version.collectAsState()
    val counts = remember(ver) { Triple(state.db.trips().size, state.db.charges().size, state.db.stations().size) }
    Sub("Manutenção", { state.go(View.Trips) }, small = "Só para nós. Abre com toque longo na autonomia.",
        extras = {
            Ghost("Rastreador de campos", pri = true) { state.go(View.FieldTrackerV) }
            Ghost("Logs e Backup USB") { state.go(View.DiagLogs) }
        })
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Card(Modifier.weight(1f)) {
            Txt("Leitura do carro", 16.sp)
            Raw(car)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Card {
                Txt("Banco de dados", 16.sp)
                KV(listOf(Stat("${counts.first}", "Viagens"), Stat("${counts.second}", "Recargas"), Stat("${counts.third}", "Eletropostos")), cols = 3, top = 10.dp)
            }
            Card {
                Txt("Versão", 16.sp)
                CDesc("${BuildConfig.VERSION_NAME} · ${if (BuildConfig.DEMO) "emulador (demonstração)" else "carro"}")
            }
            if (BuildConfig.DEMO) Card {
                Txt("Simulação do emulador", 16.sp)
                val sc by CarRepository.demoScenario.collectAsState()
                Seg(DemoScenario.entries.map { it to it.label }, sc, { CarRepository.demoScenario.value = it }, fullw = true, modifier = Modifier.padding(top = 10.dp))
            }
        }
    }
}

@Composable
private fun Raw(c: CarState) {
    listOf(
        "Fonte" to when (c.source) { Source.CAR -> "VHAL do carro"; Source.DEMO -> "simulação"; Source.NONE -> "sem acesso ao carro" },
        "Bateria (ED_EV_BATTERY_PERCENTAGE)" to (c.soc?.let { n1(it) + "%" } ?: "—"),
        "Autonomia do painel (RANGE_REMAINING)" to (c.panelRangeKm?.let { "$it km" } ?: "—"),
        "Velocidade (PERF_VEHICLE_SPEED)" to (c.speedKmh?.let { n1(it) + " km/h" } ?: "—"),
        "Odômetro (PERF_ODOMETER)" to (c.odometerKm?.let { n1(it) + " km" } ?: "—"),
        "Marcha" to (c.gear?.toString() ?: "—"),
        "Temperatura (AC_AMBIENT_TEMP)" to (c.ambientC?.let { n1(it) + " °C" } ?: "—"),
        "Plugue" to c.plug.name,
        "Estado da recarga" to c.charge.name,
        "Potência de recarga" to (c.chargePowerKw?.let { n2(it) + " kW" } ?: "—"),
        "Tempo restante (carro)" to (c.chargeEtaMin?.let { n0(it) + " min" } ?: "—"),
        "Limite de carga (CHARGING_CAP)" to (c.chargeLimitPct?.let { "$it%" } ?: "—"),
        "Limite de carga (app)" to "${CarRepository.chargeControl.value.limitPct}%",
        "Corrente AC configurada" to (c.acCurrentLimitA?.let { "$it A" } ?: "—"),
        "Supereconômico (0x2140A6D2)" to (c.superSavingOn?.let { if (it) "Ligado" else "Desligado" } ?: "—"),
        "Proteção V2L (DISCHARGING_SOC_SET)" to (c.v2lProtectPct?.let { "$it%" } ?: "—"),
        "V2L ativo (DISCHARGING_SWITCH_V2L)" to (c.v2lSwitchOn?.let { if (it) "Fornecendo (16)" else "Parado" } ?: "—"),
        "Cabo V2L (OBC_STS_CC)" to (c.v2lCablePlugged?.let { if (it) "Conectado (3)" else "Desconectado" } ?: "—"),
        "V2L (Potência / V / A)" to (if (c.v2lPowerKw != null || c.v2lVoltageV != null) "${c.v2lPowerKw?.let(::n2) ?: "—"} kW · ${c.v2lVoltageV?.let(::n0) ?: "—"} V · ${c.v2lCurrentA?.let(::n1) ?: "—"} A" else "—"),
        "Modo de autonomia (EVDT_MODE)" to (c.driveModeDynamic?.let { if (it) "Dinâmico (0)" else "Padrão (1)" } ?: "—"),
        "Nível de regeneração" to (c.regenLevel ?: "—"),
        "Distribuição de consumo" to (if (c.hasEnergySplit) "Tração ${n0(c.energyDrivePct ?: 0f)}% · AC ${n0(c.energyClimatePct ?: 0f)}% · Bat ${n0(c.energyBatteryPct ?: 0f)}% · Out ${n0(c.energyOtherPct ?: 0f)}%" else "—"),
        "Bateria 12V" to (c.battery12vV?.let { n1(it) + " V" } ?: "—"),
        "Ar-condicionado" to (c.acOn?.let { if (it) "Ligado" else "Desligado" } ?: "—"),
        "Roadcast (@roadcast)" to (c.roadcastStatus ?: if (c.roadcastConnected) "conectado" else "inativo"),
        "Potência no motor (CAN)" to (c.motorPowerKw?.let { n1(it) + " kW" } ?: "—"),
        "Pack HV (CAN)" to (if (c.packVoltageV != null || c.packCurrentA != null) "${c.packVoltageV?.let(::n1) ?: "—"} V · ${c.packCurrentA?.let(::n1) ?: "—"} A" else "—"),
        "Pedais (CAN)" to (c.accelPedalPct?.let { "${n0(it)}%" + if (c.brakePressed == true) " · Freio" else "" } ?: "—"),
        "Inclinação da via (CAN)" to (c.roadInclinePct?.let { n1(it) + "%" } ?: "—"),
        "Eficiência OBC (CAN)" to (c.obcEfficiencyPct?.let { n0(it) + "%" } ?: "—"),
    ).let { rows -> rows.forEachIndexed { i, (k, v) -> Sig(k, v, last = i == rows.lastIndex) } }
}

// ---------------- Sobre ----------------
@Composable
fun AboutScreen(state: AppState) {
    val ctx = LocalContext.current
    var verTaps by remember { mutableStateOf(0) }
    var copied by remember { mutableStateOf(false) }
    val pixEmail = "saullomigueldev@gmail.com"

    Card(padding = PaddingValues(horizontal = 22.dp, vertical = 20.dp)) {
        Txt("Energia EX2", 24.sp, FontWeight.Bold, family = GeelyFont)
        Txt(
            "versão ${BuildConfig.VERSION_NAME}",
            14.sp,
            color = T.c.muted,
            modifier = Modifier.padding(top = 2.dp).clickable {
                verTaps++
                if (verTaps >= 3) {
                    verTaps = 0
                    state.go(View.DiagLogs)
                }
            },
        )

        Spacer(Modifier.height(14.dp))
        Txt("Desenvolvido por Saullo Miguel.", 17.sp, FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Txt(
            "Aplicativo de distribuição gratuita, feito para os donos do Geely EX2. Se você pagou por ele, foi enganado.",
            14.5.sp,
            lineHeight = 20.sp,
        )

        Spacer(Modifier.height(18.dp))
        Txt("CONTATO", 12.sp, FontWeight.Bold, T.c.muted, family = GeelyFont)
        Spacer(Modifier.height(4.dp))
        Txt(
            "Encontrou um bug ou tem alguma pergunta? Escreva para $pixEmail.",
            14.5.sp,
            lineHeight = 20.sp,
        )

        Spacer(Modifier.height(18.dp))
        Txt("APOIE O DESENVOLVEDOR", 12.sp, FontWeight.Bold, T.c.muted, family = GeelyFont)
        Spacer(Modifier.height(4.dp))
        Txt(
            "Caso queira pagar um café para o desenvolvedor, a chave Pix é o e-mail abaixo:",
            14.5.sp,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(T.c.batt.copy(alpha = 0.14f))
                .border(1.dp, T.c.batt.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Txt("Chave Pix (e-mail)", 11.5.sp, FontWeight.SemiBold, T.c.batt)
                Txt(pixEmail, 15.5.sp, FontWeight.Bold, T.c.ink)
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(T.c.batt)
                    .clickable {
                        runCatching {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Chave Pix", pixEmail))
                        }
                        copied = true
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Txt(if (copied) "Copiado ✓" else "Copiar Pix", 12.5.sp, FontWeight.Bold, androidx.compose.ui.graphics.Color.White)
            }
        }

        Spacer(Modifier.height(18.dp))
        Txt("COMO FOI FEITO", 12.sp, FontWeight.Bold, T.c.muted, family = GeelyFont)
        Spacer(Modifier.height(4.dp))
        Txt(
            "Aplicativo desenvolvido com o Antigravity, usando Gemini Neon.",
            14.5.sp,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(6.dp))
        Txt(
            "Lembre-se: IA é uma ferramenta, como uma furadeira. Sem você, ela não fura parede nenhuma.",
            14.5.sp,
            lineHeight = 20.sp,
        )

        Spacer(Modifier.height(18.dp))
        Txt("AGRADECIMENTOS", 12.sp, FontWeight.Bold, T.c.muted, family = GeelyFont)
        Spacer(Modifier.height(4.dp))
        Txt(
            "Agradecimento especial ao Timóteo pelo projeto base que tornou este aplicativo possível:",
            14.5.sp,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(4.dp))
        Txt(
            "https://github.com/Timoteohss/geelybattery_releases",
            13.5.sp,
            FontWeight.SemiBold,
            T.c.blue,
        )

        Spacer(Modifier.height(18.dp))
        val upd by AppUpdater.state.collectAsState()
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(T.c.card2)
                .border(1.dp, if (upd.hasUpdate) T.c.batt.copy(alpha = 0.5f) else T.c.line, RoundedCornerShape(12.dp))
                .clickable { state.go(View.Updates) }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Txt("Atualizações pelo GitHub", 14.5.sp, FontWeight.SemiBold)
                Muted(
                    if (upd.hasUpdate && upd.latest != null) "Nova versão v${upd.latest!!.version} disponível"
                    else "Verificar e instalar atualizações do Energia EX2",
                    12.5.sp,
                )
            }
            if (upd.hasUpdate && upd.latest != null) {
                Pill("v${upd.latest!!.version}", PillKind.LIVE)
            } else {
                Txt("›", 20.sp, FontWeight.Bold, T.c.blue)
            }
        }

        Spacer(Modifier.height(18.dp))
        Muted("Este é um projeto independente, sem vínculo com a Geely.", 13.5.sp)
    }
}

// ============================================================================
// Tela de Atualizações pelo GitHub + Popup de Notificação
// ============================================================================

@Composable
fun UpdatesScreen(state: AppState) {
    val ctx = LocalContext.current
    val upd by AppUpdater.state.collectAsState()
    val rel = upd.latest

    Sub("Atualizações", onBack = { state.go(View.About) })

    Card(padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Txt("Energia EX2", 20.sp, FontWeight.Bold, family = GeelyFont)
                Muted("Versão instalada: v${BuildConfig.VERSION_NAME}", 13.5.sp)
            }
            Pill(
                if (upd.hasUpdate && rel != null) "Nova: v${rel.version}" else "Atualizado",
                if (upd.hasUpdate) PillKind.LIVE else PillKind.BLUE,
            )
        }

        Spacer(Modifier.height(12.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(T.c.card2)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Txt("Verificar atualizações automaticamente", 14.sp, FontWeight.SemiBold)
                Muted("Avisa com um popup quando sair versão nova no GitHub.", 12.sp)
            }
            Tog(on = upd.autoCheck, onChange = { AppUpdater.setAutoCheck(ctx, it) })
        }

        if (upd.statusText.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Txt(upd.statusText, 13.5.sp, FontWeight.Medium, T.c.ink)
        }
        if (upd.errorText != null) {
            Spacer(Modifier.height(8.dp))
            Txt(upd.errorText!!, 13.sp, FontWeight.SemiBold, T.c.miss)
        }
        if (upd.downloading || upd.installing) {
            Spacer(Modifier.height(10.dp))
            Meter((upd.progress * 100f).coerceIn(0f, 100f), color = T.c.batt)
            Spacer(Modifier.height(4.dp))
            Muted("${(upd.progress * 100).toInt()}%", 12.sp)
        }

        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Ghost(
                text = if (upd.checking) "Verificando…" else "Buscar atualização",
                enabled = !upd.busy,
                modifier = Modifier.weight(1f),
                onClick = { AppUpdater.check(ctx, manual = true) },
            )
            if (rel != null && upd.hasUpdate) {
                Act(
                    text = if (upd.downloading) "Baixando…" else if (upd.installing) "Instalando…" else "Baixar e instalar",
                    pri = true,
                    enabled = !upd.busy,
                    modifier = Modifier.weight(1f),
                    onClick = { AppUpdater.downloadAndInstall(ctx, rel) },
                )
            }
        }
    }

    if (rel != null) {
        Card(padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Txt(rel.title.ifBlank { "Versão ${rel.version}" }, 16.sp, FontWeight.Bold, family = GeelyFont)
                if (rel.sizeBytes > 0L) {
                    val mb = rel.sizeBytes / (1024.0 * 1024.0)
                    Muted(String.format("%.1f MB", mb), 12.5.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            FormattedChangelog(
                rawNotes = rel.notes,
                compact = false,
            )
            Spacer(Modifier.height(12.dp))
            Muted("github.com/saullomiguel-lab/Ex2-Energia", 12.sp)
        }
    }
}

@Composable
fun UpdateNoticeDialog(
    state: AppState,
    upd: UpdateUiState,
    release: AppRelease,
) {
    val ctx = LocalContext.current
    AppDialog(onDismissRequest = { if (!upd.downloading && !upd.installing) AppUpdater.dismissPopup(ctx) }) {
        Column(
            Modifier
                .width(560.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(T.c.card)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Txt("Nova atualização disponível", 17.sp, FontWeight.Bold, family = GeelyFont)
                Pill("v${release.version}", PillKind.LIVE)
            }
            Muted(
                "Versão instalada: v${BuildConfig.VERSION_NAME} → Nova versão: v${release.version}",
                13.sp,
            )
            if (release.notes.isNotBlank()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(168.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(T.c.card2)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    FormattedChangelog(
                        rawNotes = release.notes,
                        compact = true,
                    )
                }
            }
            if (upd.downloading || upd.installing) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Txt(upd.statusText, 13.sp, FontWeight.Medium)
                    Meter((upd.progress * 100f).coerceIn(0f, 100f), color = T.c.batt)
                }
            }
            if (upd.errorText != null) {
                Txt(upd.errorText, 12.5.sp, FontWeight.SemiBold, T.c.miss)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Ghost(
                    text = "Agora não",
                    enabled = !upd.downloading && !upd.installing,
                    modifier = Modifier.weight(1f),
                    onClick = { AppUpdater.dismissPopup(ctx) },
                )
                Ghost(
                    text = "Ver detalhes",
                    enabled = !upd.downloading && !upd.installing,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        AppUpdater.dismissPopup(ctx)
                        state.go(View.Updates)
                    },
                )
                Act(
                    text = if (upd.downloading) "Baixando…" else if (upd.installing) "Instalando…" else "Atualizar",
                    pri = true,
                    enabled = !upd.busy,
                    modifier = Modifier.weight(1f),
                    onClick = { AppUpdater.downloadAndInstall(ctx, release) },
                )
            }
        }
    }
}

// ============================================================================
// RENDERIZADOR BILÍNGUE DE CHANGELOG (PT para multimídias em PT · EN para demais)
// ============================================================================

private sealed interface ChangelogBlock {
    data class Heading(val text: String) : ChangelogBlock
    data class Bullet(val text: String, val indent: Boolean = false) : ChangelogBlock
    data class Paragraph(val text: String) : ChangelogBlock
}

private fun extractLocalizedChangelog(raw: String, lang: String): String {
    val cleanRaw = raw.replace("\r\n", "\n").trim()
    if (cleanRaw.isEmpty()) return ""
    val wantPt = lang.equals("pt", ignoreCase = true)
    fun blockFor(code: String): String? {
        val rx = Regex("<!--\\s*lang:$code\\s*-->([\\s\\S]*?)<!--\\s*/lang:$code\\s*-->", RegexOption.IGNORE_CASE)
        return rx.find(cleanRaw)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }
    if (wantPt) {
        blockFor("pt")?.let { return it }
        blockFor("en")?.let { return it }
    } else {
        blockFor("en")?.let { return it }
        blockFor("pt")?.let { return it }
    }
    return cleanRaw
}

private fun parseChangelogBlocks(src: String): List<ChangelogBlock> {
    if (src.isBlank()) return emptyList()
    // Remove blocos de código (```...```) e comentários HTML
    val noCode = src
        .replace(Regex("```[\\s\\S]*?```"), "")
        .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")

    val out = mutableListOf<ChangelogBlock>()
    for (rawLine in noCode.lines()) {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty() || trimmed == "---" || trimmed == "***") continue

        when {
            trimmed.startsWith("#") -> {
                val h = trimmed.trimStart('#').trim()
                // Ignora títulos redundantes que apenas repetem "Energia EX2 v1.x" ou seção técnica de instalação
                val low = h.lowercase()
                if (low.startsWith("energia ex2") || low == "installation" || low == "instalação") continue
                if (h.isNotEmpty()) out += ChangelogBlock.Heading(cleanInlineMd(h))
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ") -> {
                val leadingSpaces = rawLine.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
                val body = trimmed.drop(2).trim()
                if (body.isNotEmpty()) out += ChangelogBlock.Bullet(body, indent = leadingSpaces >= 2)
            }
            else -> {
                out += ChangelogBlock.Paragraph(trimmed)
            }
        }
    }
    return out
}

private fun cleanInlineMd(s: String): String = s
    .replace("**", "")
    .replace("__", "")
    .replace("`", "")
    .trim()

private fun buildFormattedLine(
    raw: String,
    inkColor: androidx.compose.ui.graphics.Color,
    bodyColor: androidx.compose.ui.graphics.Color,
): AnnotatedString = buildAnnotatedString {
    val cleaned = raw.replace("`", "")
    var i = 0
    while (i < cleaned.length) {
        val startBold = cleaned.indexOf("**", i)
        if (startBold < 0) {
            withStyle(SpanStyle(color = bodyColor, fontWeight = FontWeight.Normal)) {
                append(cleaned.substring(i).replace("*", ""))
            }
            break
        }
        if (startBold > i) {
            withStyle(SpanStyle(color = bodyColor, fontWeight = FontWeight.Normal)) {
                append(cleaned.substring(i, startBold).replace("*", ""))
            }
        }
        val endBold = cleaned.indexOf("**", startBold + 2)
        if (endBold < 0) {
            withStyle(SpanStyle(color = bodyColor, fontWeight = FontWeight.Normal)) {
                append(cleaned.substring(startBold + 2).replace("*", ""))
            }
            break
        }
        withStyle(SpanStyle(color = inkColor, fontWeight = FontWeight.Bold)) {
            append(cleaned.substring(startBold + 2, endBold))
        }
        i = endBold + 2
    }
}

@Composable
private fun FormattedChangelog(
    rawNotes: String,
    compact: Boolean,
) {
    val lang = LocalAppLang.current
    val blocks = remember(rawNotes, lang) {
        val localized = extractLocalizedChangelog(rawNotes, lang)
        parseChangelogBlocks(localized)
    }

    if (blocks.isEmpty()) {
        Txt(
            "Melhorias gerais de desempenho e estabilidade.",
            if (compact) 12.5.sp else 13.5.sp,
            color = T.c.muted,
        )
        return
    }

    val ink = T.c.ink
    val bodyCol = T.c.ink.copy(alpha = 0.84f)
    val fontSize = if (compact) 12.5.sp else 13.5.sp
    val lineH = if (compact) 17.5.sp else 19.5.sp

    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 9.dp),
    ) {
        blocks.forEachIndexed { idx, block ->
            when (block) {
                is ChangelogBlock.Heading -> {
                    if (idx > 0) Spacer(Modifier.height(if (compact) 2.dp else 4.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(T.c.blue.copy(alpha = 0.13f))
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = block.text.uppercase(),
                            color = T.c.blue,
                            fontSize = if (compact) 10.sp else 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = GeelyFont,
                            style = BaseText,
                        )
                    }
                }
                is ChangelogBlock.Bullet -> {
                    val annotated = remember(block.text, ink, bodyCol) {
                        buildFormattedLine(block.text, ink, bodyCol)
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = if (block.indent) 14.dp else 0.dp),
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            Modifier
                                .padding(top = if (compact) 6.dp else 7.dp)
                                .size(if (block.indent) 4.dp else 6.dp)
                                .clip(CircleShape)
                                .background(if (block.indent) T.c.muted else T.c.blue),
                        )
                        Text(
                            text = annotated,
                            fontSize = fontSize,
                            lineHeight = lineH,
                            fontFamily = Inter,
                            style = BaseText,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                is ChangelogBlock.Paragraph -> {
                    val annotated = remember(block.text, ink, bodyCol) {
                        buildFormattedLine(block.text, ink, bodyCol)
                    }
                    Text(
                        text = annotated,
                        fontSize = fontSize,
                        lineHeight = lineH,
                        fontFamily = Inter,
                        style = BaseText,
                    )
                }
            }
        }
    }
}

