package com.energiaex2.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.energiaex2.app.car.CarRepository
import com.energiaex2.app.data.Energy
import com.energiaex2.app.data.ReachDestination
import com.energiaex2.app.data.Recorder
import com.energiaex2.app.data.VehicleExtrasStore
import com.energiaex2.app.model.ConsSource
import com.energiaex2.app.model.Mode
import com.energiaex2.app.model.RangeModel
import com.energiaex2.app.ui.AppDialog
import com.energiaex2.app.ui.AppState
import com.energiaex2.app.ui.Card
import com.energiaex2.app.ui.CardHead
import com.energiaex2.app.ui.DashReals
import com.energiaex2.app.ui.Fl
import com.energiaex2.app.ui.Fld
import com.energiaex2.app.ui.Ghost
import com.energiaex2.app.ui.Lbl
import com.energiaex2.app.ui.Muted
import com.energiaex2.app.ui.Num
import com.energiaex2.app.ui.Pill
import com.energiaex2.app.ui.PillKind
import com.energiaex2.app.ui.Seg
import com.energiaex2.app.ui.Stat
import com.energiaex2.app.ui.Stats
import com.energiaex2.app.ui.T
import com.energiaex2.app.ui.Txt
import com.energiaex2.app.ui.money
import com.energiaex2.app.ui.n0
import com.energiaex2.app.ui.n1
import com.energiaex2.app.ui.parseBR
import java.util.UUID
import kotlin.math.roundToInt

@Immutable
internal data class ReachResult(
    val arrivalSocPct: Float,
    val roundTripSocPct: Float,
    val neededKwh: Double,
    val estimatedCostBrl: Double,
    val canReachOneWay: Boolean,
    val canReachRoundTrip: Boolean,
)

/** Calcula se o EX2 chega ao destino com base na autonomia real (cidade/misto/estrada) e SOC atual. */
internal fun evaluateReach(
    socPct: Float,
    rangeKmForMode: Float,
    distanceKm: Double,
    pricePerKwh: Double,
): ReachResult {
    val safeRange = rangeKmForMode.coerceAtLeast(10f)
    val safeSoc = socPct.coerceIn(0f, 100f)
    val pctUsedOneWay = if (safeRange > 0f && safeSoc > 0f) {
        (distanceKm.toFloat() / safeRange) * safeSoc
    } else 100f
    val arrival = (safeSoc - pctUsedOneWay)
    val roundTrip = (safeSoc - pctUsedOneWay * 2f)
    val kwhUsed = (pctUsedOneWay.coerceAtLeast(0f) / 100f) * Energy.CAPACITY_KWH
    return ReachResult(
        arrivalSocPct = arrival,
        roundTripSocPct = roundTrip,
        neededKwh = kwhUsed.toDouble(),
        estimatedCostBrl = kwhUsed * pricePerKwh,
        canReachOneWay = arrival >= 5f,
        canReachRoundTrip = roundTrip >= 5f,
    )
}

internal fun modeRangeFromReals(reals: DashReals, mode: String, fallbackSoc: Float): Float {
    val byMode = when (mode) {
        "city" -> reals.city
        "road" -> reals.road
        else -> reals.mix
    }
    return byMode ?: (fallbackSoc * 3.1f)
}

@Composable
fun CanIReachScreen(state: AppState) {
    val db = state.db
    val car by CarRepository.state.collectAsState()
    val live by Recorder.liveConsumption.collectAsState()
    val ver by db.version.collectAsState()
    val histF = remember(ver) { historyFactor(db) }
    val pricePerKwh = remember(ver) { db.baseKwhPrice() }
    val destinations = remember(ver) { VehicleExtrasStore.loadDestinations(db) }

    val soc = (car.soc ?: state.scenario.soc).coerceIn(1f, 100f)
    fun realFor(m: Mode): Float {
        val k = RangeModel.Calc(state.scenario.copy(soc = soc, src = ConsSource.MODEL, mode = m, v = 110), histF, live.kwhPer100)
        return k.rng(soc, 0f, k.consAt())
    }
    val reals = remember(soc, state.scenario, histF, live.kwhPer100) {
        DashReals(realFor(Mode.CITY), realFor(Mode.ROAD), realFor(Mode.MIX))
    }

    var simDist by remember { mutableDoubleStateOf(60.0) }
    var simMode by remember { mutableStateOf("mix") }
    var editingDest by remember { mutableStateOf<ReachDestination?>(null) }
    var addingNew by remember { mutableStateOf(false) }

    val simRange = modeRangeFromReals(reals, simMode, soc)
    val simRes = evaluateReach(soc, simRange, simDist, pricePerKwh)

    Lbl("Simulador rápido · \"Chego lá?\"")
    Card {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Txt("Simular distância agora", 15.5.sp, FontWeight.SemiBold)
                Muted("Calcula usando sua autonomia real atual (${n0(soc)}% de bateria)", 12.sp)
            }
            val (badgeTxt, badgeKind) = when {
                simRes.canReachRoundTrip -> "Vai e volta ✓" to PillKind.LIVE
                simRes.canReachOneWay -> "Só ida (${n0(simRes.arrivalSocPct)}%)" to PillKind.BLUE
                else -> "Precisa recarregar" to PillKind.TESTING
            }
            Pill(badgeTxt, badgeKind)
        }

        Spacer(Modifier.height(10.dp))
        Seg(
            options = listOf("city" to "Cidade (${n0(reals.city ?: 0f)} km)", "mix" to "Misto (${n0(reals.mix ?: 0f)} km)", "road" to "Estrada (${n0(reals.road ?: 0f)} km)"),
            selected = simMode,
            onSelect = { simMode = it },
            sm = true,
            fullw = true,
        )

        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Num(n0(simDist), 36.sp, T.c.blue, FontWeight.Bold)
                Txt("km (só ida)", 13.sp, FontWeight.Medium, T.c.muted, Modifier.padding(bottom = 5.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(-25.0 to "-25", -5.0 to "-5", 5.0 to "+5", 25.0 to "+25").forEach { (delta, lbl) ->
                    Box(
                        Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(T.c.card2)
                            .clickable { simDist = (simDist + delta).coerceIn(5.0, 420.0) }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Txt(lbl, 13.sp, FontWeight.Bold, T.c.ink)
                    }
                }
            }
        }

        // Presets rápidos de distância
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(20.0, 50.0, 100.0, 150.0, 220.0, 300.0).forEach { km ->
                val on = simDist.roundToInt() == km.roundToInt()
                Box(
                    Modifier
                        .weight(1f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (on) T.c.blue else T.c.track)
                        .clickable { simDist = km },
                    contentAlignment = Alignment.Center,
                ) {
                    Txt("${km.toInt()} km", 11.5.sp, FontWeight.Bold, if (on) Color.White else T.c.ink, maxLines = 1)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Stats(
            listOf(
                Stat(
                    if (simRes.arrivalSocPct >= 0f) "${n0(simRes.arrivalSocPct)}%" else "Falta ${n0(-simRes.arrivalSocPct)}%",
                    "Chegada (só ida)",
                    when {
                        simRes.arrivalSocPct >= 20f -> T.c.batt
                        simRes.arrivalSocPct >= 8f -> T.c.test
                        else -> T.c.miss
                    }
                ),
                Stat(
                    if (simRes.roundTripSocPct >= 0f) "${n0(simRes.roundTripSocPct)}%" else "Não fecha",
                    "Ida e volta",
                    if (simRes.canReachRoundTrip) T.c.batt else T.c.muted
                ),
                Stat("${n1(simRes.neededKwh)} kWh", "Energia (ida)", T.c.blue),
                Stat(money(simRes.estimatedCostBrl), "Custo estimado (ida)", T.c.ink),
            )
        )
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Lbl("Meus destinos frequentes")
        Ghost("+ Novo destino", pri = true) { addingNew = true }
    }

    if (destinations.isEmpty()) {
        Card {
            Muted("Nenhum destino salvo ainda. Adicione destinos como Trabalho, Casa ou Viagem para acompanhar direto no Dash.", 13.sp)
        }
    } else {
        Card {
            destinations.forEachIndexed { idx, dest ->
                if (idx > 0) Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(1.dp).background(T.c.line))
                val rKm = modeRangeFromReals(reals, dest.mode, soc)
                val res = evaluateReach(soc, rKm, dest.distanceKm, pricePerKwh)
                val modeLbl = when (dest.mode) {
                    "city" -> "Cidade"
                    "road" -> "Estrada"
                    else -> "Misto"
                }
                val dotCol = when {
                    res.canReachRoundTrip -> T.c.batt
                    res.canReachOneWay -> T.c.blue
                    else -> T.c.miss
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            simDist = dest.distanceKm
                            simMode = dest.mode
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(dotCol))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Txt(dest.name, 14.5.sp, FontWeight.SemiBold, maxLines = 1)
                        Muted("${n0(dest.distanceKm)} km · $modeLbl · ${money(res.estimatedCostBrl)} (ida)", 12.sp)
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Num(
                            if (res.arrivalSocPct >= 0f) "Chega ${n0(res.arrivalSocPct)}%" else "Falta ${n0(-res.arrivalSocPct)}%",
                            15.sp,
                            dotCol,
                            FontWeight.Bold,
                        )
                        Txt(
                            if (res.canReachRoundTrip) "Ida e volta (${n0(res.roundTripSocPct)}%)" else if (res.canReachOneWay) "Só ida" else "Recarregar antes",
                            11.sp,
                            FontWeight.SemiBold,
                            if (res.canReachRoundTrip) T.c.batt else T.c.muted,
                        )
                    }
                    Ghost("Editar") { editingDest = dest }
                }
            }
        }
    }

    if (addingNew || editingDest != null) {
        DestinationDialog(
            initial = editingDest,
            onSave = { dest ->
                VehicleExtrasStore.upsertDestination(db, dest)
                addingNew = false
                editingDest = null
            },
            onDelete = editingDest?.let { d ->
                {
                    VehicleExtrasStore.deleteDestination(db, d.id)
                    editingDest = null
                }
            },
            onDismiss = {
                addingNew = false
                editingDest = null
            },
        )
    }
}

@Composable
private fun DestinationDialog(
    initial: ReachDestination?,
    onSave: (ReachDestination) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var kmTxt by remember { mutableStateOf(initial?.distanceKm?.let { n0(it) } ?: "30") }
    var mode by remember { mutableStateOf(initial?.mode ?: "mix") }

    AppDialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(420.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(T.c.card)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Txt(if (initial == null) "Novo destino" else "Editar destino", 16.sp, FontWeight.Bold)
            Fld("Nome do destino", name, "Ex: Trabalho, Sítio, Aeroporto", top = 4.dp) { name = it }
            Fld("Distância só ida (km)", kmTxt, "Ex: 45", top = 4.dp) { kmTxt = it }
            Fl("Perfil de trajeto")
            Seg(
                options = listOf("city" to "Cidade", "mix" to "Misto", "road" to "Estrada"),
                selected = mode,
                onSelect = { mode = it },
                sm = true,
                fullw = true,
            )
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onDelete != null) {
                    Ghost("Excluir", danger = true, onClick = onDelete)
                }
                Spacer(Modifier.weight(1f))
                Ghost("Cancelar", onClick = onDismiss)
                Ghost("Salvar", pri = true) {
                    val km = parseBR(kmTxt) ?: kmTxt.toDoubleOrNull()
                    if (name.isNotBlank() && km != null && km > 0.5) {
                        onSave(
                            ReachDestination(
                                id = initial?.id ?: UUID.randomUUID().toString(),
                                name = name.trim(),
                                distanceKm = km,
                                mode = mode,
                            )
                        )
                    }
                }
            }
        }
    }
}
