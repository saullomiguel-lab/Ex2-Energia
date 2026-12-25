package com.energiaex2.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.energiaex2.app.data.RevisionConfig
import com.energiaex2.app.data.VehicleExtrasStore
import com.energiaex2.app.ui.AppDialog
import com.energiaex2.app.ui.AppState
import com.energiaex2.app.ui.Card
import com.energiaex2.app.ui.CardHead
import com.energiaex2.app.ui.GeelyFont
import com.energiaex2.app.ui.Ghost
import com.energiaex2.app.ui.Lbl
import com.energiaex2.app.ui.Muted
import com.energiaex2.app.ui.Num
import com.energiaex2.app.ui.Pill
import com.energiaex2.app.ui.PillKind
import com.energiaex2.app.ui.Stat
import com.energiaex2.app.ui.Stats
import com.energiaex2.app.ui.T
import com.energiaex2.app.ui.Txt
import com.energiaex2.app.ui.money
import com.energiaex2.app.ui.n0
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun fmtDateBr(ms: Long): String =
    SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")).format(Date(ms))

private fun fmtMonthYear(ms: Long): String =
    SimpleDateFormat("MMM/yyyy", Locale("pt", "BR")).format(Date(ms))

@Composable
fun RevisionsScreen(state: AppState) {
    val db = state.db
    val car by CarRepository.state.collectAsState()
    val ver by db.version.collectAsState()
    val cfg = remember(ver) { VehicleExtrasStore.loadRevisions(db) }
    val status = remember(ver, car.odometerKm?.toInt()) {
        VehicleExtrasStore.computeNextRevision(db, cfg, car.odometerKm?.toDouble())
    }
    var showDatePicker by remember { mutableStateOf(false) }

    // Cabeçalho com selo oficial Brasil
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Txt("Revisões Programadas · Geely EX2", 18.sp, FontWeight.Bold, family = GeelyFont)
                Pill("🇧🇷 Brasil · Preço Fechado", PillKind.BLUE)
            }
            Muted("Regra oficial: a cada 20.000 km ou 12 meses, o que acontecer primeiro (válida até 31/12/2026).", 12.sp)
        }
        Ghost(if (cfg.purchaseDateMs > 0L) "Alterar data" else "Definir data de compra", pri = true) {
            showDatePicker = true
        }
    }

    // Card Hero da próxima revisão
    Card {
        val accent = when {
            status.isOverdue -> T.c.miss
            status.isUrgent -> T.c.test
            else -> T.c.batt
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Txt("PRÓXIMA REVISÃO", 11.sp, FontWeight.Bold, T.c.muted)
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Num("${n0(status.nextItem.km.toDouble())} km", 34.sp, T.c.ink, FontWeight.Bold)
                    Txt("ou ${status.nextItem.months} meses", 13.sp, FontWeight.Medium, T.c.muted, Modifier.padding(bottom = 5.dp))
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Txt("PREÇO FECHADO (BR)", 10.5.sp, FontWeight.Bold, T.c.muted)
                Num(money(status.nextItem.priceBrl), 30.sp, accent, FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(10.dp))

        // Barra dupla: Quilometragem + Prazo de 12 meses
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            // Progresso por KM
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(T.c.card2)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Txt("Por quilometragem", 12.5.sp, FontWeight.Bold, T.c.ink)
                    if (status.firstTrigger == "km") Pill("Vence primeiro", PillKind.LIVE)
                }
                Num(
                    if (status.kmRemaining > 0.0) "Faltam ${n0(status.kmRemaining)} km" else "Passou ${n0(-status.kmRemaining)} km",
                    20.sp,
                    if (status.kmRemaining <= 1000.0) T.c.test else T.c.blue,
                    FontWeight.Bold,
                )
                Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(T.c.track)) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(status.kmProgress.coerceIn(0.03f, 1f))
                            .clip(CircleShape)
                            .background(if (status.kmRemaining <= 1000.0) T.c.test else T.c.blue)
                    )
                }
                val projTxt = status.projectedKmDateMs?.let {
                    "Previsão pelo seu uso (${n0(status.avgKmPerDay ?: 0.0)} km/dia): ~${fmtMonthYear(it)}"
                } ?: "Odômetro atual: ${n0(status.currentOdoKm)} km"
                Muted(projTxt, 11.5.sp)
            }

            // Progresso por Tempo (12 meses)
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(T.c.card2)
                    .clickable { showDatePicker = true }
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Txt("Por tempo (12 meses)", 12.5.sp, FontWeight.Bold, T.c.ink)
                    if (status.firstTrigger == "time") Pill("Vence primeiro", PillKind.LIVE)
                }
                if (status.daysRemaining != null && status.dueDateMs != null) {
                    val d = status.daysRemaining
                    val timeTxt = when {
                        d <= 0L -> "Venceu há ${-d} dias"
                        d >= 45L -> "Faltam ~${(d / 30)} meses (${d}d)"
                        else -> "Faltam $d dias"
                    }
                    Num(timeTxt, 20.sp, if (d <= 30L) T.c.test else T.c.batt, FontWeight.Bold)
                    Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(T.c.track)) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth((status.timeProgress ?: 0f).coerceIn(0.03f, 1f))
                                .clip(CircleShape)
                                .background(if (d <= 30L) T.c.test else T.c.batt)
                        )
                    }
                    Muted("Prazo limite: ${fmtDateBr(status.dueDateMs)}", 11.5.sp)
                } else {
                    Txt("Toque para informar a data", 15.sp, FontWeight.Bold, T.c.blue)
                    Muted("Informe a data da entrega/compra do EX2 para acompanhar o prazo de 12 meses.", 11.5.sp)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Stats(
            listOf(
                Stat("${n0(status.currentOdoKm)} km", "Odômetro real"),
                Stat("${status.completedCount}/${status.totalCount}", "Revisões feitas", T.c.batt),
                Stat(
                    status.avgKmPerDay?.let { "${n0(it)} km/dia" } ?: "Calculando…",
                    "Sua média diária",
                    T.c.blue,
                ),
            )
        )
    }

    // Tabela oficial completa Geely EX2 Brasil
    Lbl("Tabela Oficial de Preço Fechado · Geely EX2 Brasil")
    Card {
        VehicleExtrasStore.GEELY_BR_REVISIONS.forEachIndexed { idx, item ->
            if (idx > 0) Box(Modifier.fillMaxWidth().padding(vertical = 7.dp).height(1.dp).background(T.c.line))
            val done = item.km in cfg.completedKms
            val isNext = item.km == status.nextItem.km && !done
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isNext) T.c.blue.copy(alpha = 0.08f) else Color.Transparent)
                    .clickable {
                        val nextDone = cfg.completedKms.toMutableSet()
                        if (done) nextDone.remove(item.km) else nextDone.add(item.km)
                        val updated = cfg.copy(
                            completedKms = nextDone,
                            lastRevisionDateMs = if (!done) System.currentTimeMillis() else cfg.lastRevisionDateMs,
                        )
                        VehicleExtrasStore.saveRevisions(db, updated)
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(if (done) T.c.batt else if (isNext) T.c.blue.copy(alpha = 0.18f) else T.c.card2)
                        .border(1.2.dp, if (done) T.c.batt else if (isNext) T.c.blue else T.c.line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (done) Txt("✓", 13.sp, FontWeight.Bold, Color.White)
                    else if (isNext) Box(Modifier.size(8.dp).clip(CircleShape).background(T.c.blue))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Txt("${n0(item.km.toDouble())} km", 14.5.sp, FontWeight.Bold, if (done) T.c.muted else T.c.ink)
                        Muted("· ${item.months / 12}º ano (${item.months}m)", 12.sp)
                        if (isNext) Pill("Próxima", PillKind.BLUE)
                        if (done) Pill("Feita", PillKind.LIVE)
                    }
                    Muted(item.highlights, 11.5.sp)
                }
                Num(money(item.priceBrl), 17.sp, if (done) T.c.muted else T.c.ink, FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(8.dp))
        Muted(
            "Valores oficiais Geely Brasil exclusivos para o modelo Geely EX2 nas Concessionárias Autorizadas em todo o território nacional (vigência até 31/12/2026). Toque em qualquer revisão para marcar como realizada.",
            11.sp,
        )
    }

    // Lembretes extras pelo odômetro (Rodízio de Pneus & Filtro de Cabine)
    Lbl("Cuidados extras pelo odômetro")
    Card {
        val odoInt = status.currentOdoKm.toInt()
        val nextTireKm = ((cfg.lastTireRotationKm / 10_000) + 1) * 10_000
        val remTire = nextTireKm - odoInt
        val nextFilterKm = ((cfg.lastCabinFilterKm / 20_000) + 1) * 20_000
        val remFilter = nextFilterKm - odoInt

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(T.c.card2).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Txt("Rodízio de Pneus (10.000 km)", 13.sp, FontWeight.Bold)
                Num(
                    if (remTire > 0) "Faltam ${n0(remTire.toDouble())} km" else "Recomendado agora!",
                    17.sp,
                    if (remTire <= 500) T.c.test else T.c.ink,
                    FontWeight.Bold,
                )
                Muted("Próximo em ${n0(nextTireKm.toDouble())} km", 11.5.sp)
                Ghost("Marcar feito agora", pri = false) {
                    VehicleExtrasStore.saveRevisions(db, cfg.copy(lastTireRotationKm = odoInt))
                }
            }
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(T.c.card2).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Txt("Filtro de Cabine (20.000 km)", 13.sp, FontWeight.Bold)
                Num(
                    if (remFilter > 0) "Faltam ${n0(remFilter.toDouble())} km" else "Recomendado agora!",
                    17.sp,
                    if (remFilter <= 500) T.c.test else T.c.ink,
                    FontWeight.Bold,
                )
                Muted("Próximo em ${n0(nextFilterKm.toDouble())} km", 11.5.sp)
                Ghost("Marcar trocado agora", pri = false) {
                    VehicleExtrasStore.saveRevisions(db, cfg.copy(lastCabinFilterKm = odoInt))
                }
            }
        }
    }

    if (showDatePicker) {
        RevisionDateDialog(
            initialMs = cfg.purchaseDateMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
            onSave = { ms ->
                VehicleExtrasStore.saveRevisions(db, cfg.copy(purchaseDateMs = ms))
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
        )
    }
}

@Composable
private fun RevisionDateDialog(
    initialMs: Long,
    onSave: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val initCal = remember(initialMs) { Calendar.getInstance().apply { timeInMillis = initialMs } }
    var day by remember { mutableIntStateOf(initCal.get(Calendar.DAY_OF_MONTH)) }
    var month by remember { mutableIntStateOf(initCal.get(Calendar.MONTH) + 1) }
    var year by remember { mutableIntStateOf(initCal.get(Calendar.YEAR)) }

    AppDialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(400.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(T.c.card)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Txt("Data de compra / entrega do EX2", 16.sp, FontWeight.Bold)
            Muted("Usada para contar o prazo oficial de 12 meses entre as revisões.", 12.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DateStepperBox("Dia", day, 1, 31, { day = it }, Modifier.weight(1f))
                DateStepperBox("Mês", month, 1, 12, { month = it }, Modifier.weight(1f))
                DateStepperBox("Ano", year, 2024, 2030, { year = it }, Modifier.weight(1.2f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Ghost("Cancelar", onClick = onDismiss)
                Spacer(Modifier.width(8.dp))
                Ghost("Salvar", pri = true) {
                    val cal = Calendar.getInstance().apply {
                        set(Calendar.YEAR, year)
                        set(Calendar.MONTH, (month - 1).coerceIn(0, 11))
                        val maxD = getActualMaximum(Calendar.DAY_OF_MONTH)
                        set(Calendar.DAY_OF_MONTH, day.coerceIn(1, maxD))
                        set(Calendar.HOUR_OF_DAY, 12)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                    }
                    onSave(cal.timeInMillis)
                }
            }
        }
    }
}

@Composable
private fun DateStepperBox(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(T.c.card2)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Txt(label, 11.5.sp, FontWeight.SemiBold, T.c.muted)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.size(30.dp).clip(CircleShape).background(T.c.track).clickable {
                    onChange(if (value <= min) max else value - 1)
                },
                contentAlignment = Alignment.Center,
            ) { Txt("−", 16.sp, FontWeight.Bold, T.c.ink) }
            Num(value.toString().padStart(2, '0'), 18.sp, T.c.ink, FontWeight.Bold)
            Box(
                Modifier.size(30.dp).clip(CircleShape).background(T.c.track).clickable {
                    onChange(if (value >= max) min else value + 1)
                },
                contentAlignment = Alignment.Center,
            ) { Txt("+", 16.sp, FontWeight.Bold, T.c.ink) }
        }
    }
}
