package com.energiaex2.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.energiaex2.app.data.FieldExpectation
import com.energiaex2.app.data.FieldStatus
import com.energiaex2.app.data.FieldTracker
import com.energiaex2.app.data.TrackedField
import com.energiaex2.app.ui.AppState
import com.energiaex2.app.ui.CDesc
import com.energiaex2.app.ui.Card
import com.energiaex2.app.ui.Ghost
import com.energiaex2.app.ui.KV
import com.energiaex2.app.ui.Muted
import com.energiaex2.app.ui.Pill
import com.energiaex2.app.ui.PillKind
import com.energiaex2.app.ui.Seg
import com.energiaex2.app.ui.Stat
import com.energiaex2.app.ui.Sub
import com.energiaex2.app.ui.T
import com.energiaex2.app.ui.Txt
import com.energiaex2.app.ui.View

@Composable
fun FieldTrackerScreen(state: AppState) {
    val sum by FieldTracker.summary.collectAsState()
    var filter by rememberSaveable { mutableStateOf("broken") }
    var confirmReset by remember { mutableStateOf(false) }

    val filtered = remember(sum, filter) {
        when (filter) {
            "broken" -> sum.fields.filter { it.status == FieldStatus.NOT_WORKING }
            "waiting" -> sum.fields.filter { it.status == FieldStatus.WAITING }
            "ok" -> sum.fields.filter { it.status == FieldStatus.OK }
            else -> sum.fields
        }
    }

    Sub(
        "Rastreador de campos",
        { state.go(View.DiagLogs) },
        small = "Mostra automaticamente cada campo do app que está funcionando ou sem leitura do carro (${sum.totalSamples} leituras).",
        extras = {
            Pill(
                if (sum.carConnected) "Carro conectado" else "Sem carro",
                if (sum.carConnected) PillKind.LIVE else PillKind.TESTING
            )
            Ghost("Logs e USB") { state.go(View.DiagLogs) }
        }
    )

    Card {
        KV(
            listOf(
                Stat("${sum.okCount}", "Funcionando", T.c.batt),
                Stat("${sum.brokenCount}", "Sem leitura", if (sum.brokenCount > 0) T.c.miss else T.c.ink),
                Stat("${sum.waitingCount}", "Aguardando recarga", T.c.blue),
                Stat("${sum.unmappedCount}", "Sinais não mapeados", T.c.muted),
            ),
            cols = 4,
            top = 2.dp
        )
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(Modifier.weight(1f)) {
                Seg(
                    listOf(
                        "broken" to "Não funcionam (${sum.brokenCount + sum.unmappedCount})",
                        "waiting" to "Recarga (${sum.waitingCount})",
                        "ok" to "OK (${sum.okCount})",
                        "all" to "Todos (${sum.fields.size})",
                    ),
                    filter,
                    { filter = it },
                    fullw = true
                )
            }
            if (!confirmReset) {
                Ghost("Zerar") { confirmReset = true }
            } else {
                Ghost("Confirmar", pri = true) {
                    confirmReset = false
                    FieldTracker.reset()
                }
                Ghost("Cancelar") { confirmReset = false }
            }
        }
        CDesc("Este relatório também é salvo automaticamente no pendrive (field_tracker_resumo.txt) quando você exporta os logs.")
    }

    Card {
        if (filtered.isEmpty()) {
            Muted(
                when (filter) {
                    "broken" -> "Nenhum campo com problema nesta lista!"
                    "waiting" -> "Todos os campos de recarga já foram vistos."
                    "ok" -> "Nenhum campo recebeu leitura válida ainda."
                    else -> "Nenhum campo cadastrado."
                },
                13.sp
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                filtered.forEach { f -> FieldRow(f) }
            }
        }
    }
}

@Composable
private fun FieldRow(f: TrackedField) {
    val badgeText: String
    val badgeKind: PillKind
    val borderColor = when {
        f.status == FieldStatus.OK -> T.c.batt.copy(alpha = 0.35f)
        f.status == FieldStatus.WAITING -> T.c.blue.copy(alpha = 0.35f)
        f.expectation == FieldExpectation.UNMAPPED -> T.c.line
        else -> T.c.miss.copy(alpha = 0.45f)
    }
    when {
        f.status == FieldStatus.OK && f.liveNow -> {
            badgeText = "AO VIVO"; badgeKind = PillKind.LIVE
        }
        f.status == FieldStatus.OK -> {
            badgeText = "JÁ LEU"; badgeKind = PillKind.BLUE
        }
        f.status == FieldStatus.WAITING -> {
            badgeText = "RECARGA"; badgeKind = PillKind.BLUE
        }
        f.expectation == FieldExpectation.UNMAPPED -> {
            badgeText = "NÃO MAPEADO"; badgeKind = PillKind.TESTING
        }
        else -> {
            badgeText = "SEM LEITURA"; badgeKind = PillKind.TESTING
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(T.c.card2)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Txt(f.name, 14.5.sp, FontWeight.SemiBold)
                Muted("Tela: ${f.screen} · ${f.propHint}", 11.5.sp)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Pill(badgeText, badgeKind)
                Txt(
                    f.lastValue ?: "—",
                    14.sp,
                    FontWeight.Medium,
                    color = when {
                        f.status == FieldStatus.OK -> T.c.batt
                        f.status == FieldStatus.WAITING -> T.c.blue
                        else -> T.c.muted
                    }
                )
            }
        }
        val detail = buildString {
            if (f.seenCount > 0) {
                append("Visto ${f.seenCount}x · mudou ${f.changedCount}x")
                if (f.lastSeenMs > 0L) append(" · último às ${hm(f.lastSeenMs)}")
            }
            f.note?.let {
                if (isNotEmpty()) append(" · ")
                append(it)
            }
        }
        if (detail.isNotEmpty()) {
            Muted(
                detail,
                11.5.sp,
                color = if (f.status == FieldStatus.NOT_WORKING && f.expectation != FieldExpectation.UNMAPPED) T.c.miss else T.c.muted
            )
        }
    }
}
