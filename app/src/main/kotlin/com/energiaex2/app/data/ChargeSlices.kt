package com.energiaex2.app.data

import kotlin.math.abs

/**
 * Uma fatia de energia dentro da bateria (ordem FIFO: a carga mais antiga é consumida primeiro).
 */
data class ChargeSlice(
    val chargeId: Long?,
    val label: String,
    val type: String,          // "AC", "DC" ou "BASE"
    val startMs: Long,
    val soc0: Float,
    val soc1: Float,
    val initialPct: Float,
    val remainingPct: Float,
    val pricePerKwh: Double,
    val colorArgb: Long,
    val isActiveCharge: Boolean = false,
    val isResidual: Boolean = false,
    /** Quilômetros efetivamente rodados consumindo energia desta fatia. */
    val kmMade: Float = 0f,
    /** true quando esta fatia já foi 100% consumida. */
    val exhausted: Boolean = false,
) {
    val remainingKwh: Float get() = (remainingPct / 100f * Energy.CAPACITY_KWH).coerceAtLeast(0f)
    val initialKwh: Float get() = (initialPct / 100f * Energy.CAPACITY_KWH).coerceAtLeast(0f)
    val consumedKwh: Float get() = (initialKwh - remainingKwh).coerceAtLeast(0f)
    val remainingValueBrl: Double get() = remainingKwh.toDouble() * pricePerKwh
    val consumedValueBrl: Double get() = consumedKwh.toDouble() * pricePerKwh
    val totalValueBrl: Double get() = initialKwh.toDouble() * pricePerKwh
    val consumedFraction: Float get() = if (initialPct > 0.01f) ((initialPct - remainingPct) / initialPct).coerceIn(0f, 1f) else 1f
    /** Custo real por km desta fatia (R$/km) com base nos km já rodados com ela. */
    val realCostPerKm: Double? get() = if (kmMade >= 1f && consumedValueBrl > 0.0) consumedValueBrl / kmMade else null
    /** Rendimento real em km/kWh desta fatia. */
    val realKmPerKwh: Double? get() = if (kmMade >= 1f && consumedKwh >= 0.2f) kmMade / consumedKwh.toDouble() else null
}

/**
 * Retrato completo da bateria fatiada em um instante.
 */
data class ChargeSlicesSnapshot(
    /** Fatias ainda presentes na bateria, em ordem de consumo (índice 0 = sendo gasta agora). */
    val activeSlices: List<ChargeSlice>,
    /** Últimas fatias reais já 100% consumidas (mais recente primeiro). */
    val exhaustedSlices: List<ChargeSlice>,
    /** Mapa completo por chargeId (ativas + esgotadas) para Histórico e Detalhe da recarga. */
    val byChargeId: Map<Long, ChargeSlice>,
    val totalSocPct: Float,
    val totalKwh: Float,
    /** Valor total em reais (R$) da energia que está na bateria agora. */
    val totalValueBrl: Double,
    /** Tarifa do kWh da fatia que está sendo consumida neste momento. */
    val activePricePerKwh: Double,
    /** Preço médio ponderado do kWh atualmente na bateria. */
    val weightedPricePerKwh: Double,
    /** Nome da fonte/posto da fatia atualmente em consumo. */
    val activeSliceLabel: String,
    /** Cor ARGB da fatia atualmente em consumo. */
    val activeSliceColorArgb: Long,
    /** Consumo médio real (kWh/km) usado para estimar km restantes de cada fatia ativa. */
    val avgKwhPerKm: Double,
)

/**
 * Motor FIFO de fatiamento de carga da bateria + atribuição real de km por recarga/fatia.
 *
 * Reproduz em ordem cronológica todas as recargas e viagens:
 * - Cada recarga entra na fila FIFO com sua cor e tarifa exata.
 * - Cada viagem consome SOC da frente da fila (fatia mais antiga) e credita seus km
 *   proporcionalmente à(s) fatia(s) que forneceram aquela energia.
 * - Quando uma fatia acaba (100% usada), fica registrado exatamente quantos km ela rendeu.
 */
object ChargeSlices {
    private const val RESIDUAL_COLOR = 0xFF64748BL

    /** Paleta de 8 cores bem distintas para cada abastecimento. */
    val PALETTE: LongArray = longArrayOf(
        0xFF22C55EL, // Verde esmeralda
        0xFF3B82F6L, // Azul elétrico
        0xFFF59E0BL, // Âmbar
        0xFFA855F7L, // Roxo
        0xFF06B6D4L, // Ciano
        0xFFEF4444L, // Coral
        0xFFEC4899L, // Rosa
        0xFF84CC16L, // Lima
    )

    private sealed class TimelineEvent(val ts: Long, val order: Int) {
        class ChargeEv(val c: ChargeSession) : TimelineEvent(c.startMs, 0)
        class TripEv(val t: Trip) : TimelineEvent(t.startMs, 1)
    }

    private class MutableSlice(
        val chargeId: Long?,
        val label: String,
        val type: String,
        val startMs: Long,
        val soc0: Float,
        val soc1: Float,
        val initialPct: Float,
        var remainingPct: Float,
        val pricePerKwh: Double,
        val colorArgb: Long,
        val isActiveCharge: Boolean = false,
        val isResidual: Boolean = false,
        var kmMade: Double = 0.0,
    ) {
        fun freeze(exhausted: Boolean): ChargeSlice = ChargeSlice(
            chargeId = chargeId,
            label = label,
            type = type,
            startMs = startMs,
            soc0 = soc0,
            soc1 = soc1,
            initialPct = initialPct,
            remainingPct = if (exhausted) 0f else remainingPct.coerceAtLeast(0f),
            pricePerKwh = pricePerKwh,
            colorArgb = colorArgb,
            isActiveCharge = isActiveCharge,
            isResidual = isResidual,
            kmMade = kmMade.toFloat().coerceAtLeast(0f),
            exhausted = exhausted,
        )
    }

    fun effectivePricePerKwh(c: ChargeSession, stations: List<Station>, defaultPrice: Double): Double {
        val kwh = c.kwh.takeIf { it > 0.05 }
            ?: ((c.soc1 - c.soc0).coerceAtLeast(0.1f) / 100.0 * Energy.CAPACITY_KWH)
        c.paid?.let { paid -> if (kwh > 0.05) return (paid / kwh).coerceAtLeast(0.0) }
        c.tripPrice?.let { return it.coerceAtLeast(0.0) }
        val st = stations.firstOrNull { it.id == c.stationId }
        return if (st != null) {
            (st.price + if (st.fee > 0.0 && kwh > 0.05) st.fee / kwh else 0.0).coerceAtLeast(0.0)
        } else {
            defaultPrice.coerceAtLeast(0.0)
        }
    }

    fun compute(db: Db, currentSocPct: Float?): ChargeSlicesSnapshot {
        val stations = db.stations()
        val defaultPrice = db.defaultPrice
        val basePrice = db.baseKwhPrice()
        val chargesAsc = db.charges().sortedBy { it.startMs }
        val tripsAsc = db.trips().sortedBy { it.startMs }

        // Consumo médio real ponderado (kWh/km) para estimativa de km restantes
        val validTrips = tripsAsc.filter { !it.active && it.km >= 1f && it.kwh > 0.05f }
        val avgKwhPerKm = if (validTrips.isNotEmpty()) {
            val totKm = validTrips.sumOf { it.km.toDouble() }
            val totKwh = validTrips.sumOf { it.kwh.toDouble() }
            if (totKm > 1.0 && totKwh > 0.1) (totKwh / totKm).coerceIn(0.08, 0.30) else 0.135
        } else 0.135

        val events = (chargesAsc.map { TimelineEvent.ChargeEv(it) } + tripsAsc.map { TimelineEvent.TripEv(it) })
            .sortedWith(compareBy<TimelineEvent> { it.ts }.thenBy { it.order })

        val queue = ArrayDeque<MutableSlice>()
        val exhausted = mutableListOf<ChargeSlice>()
        val byCharge = HashMap<Long, ChargeSlice>()

        fun queueSoc(): Float = queue.sumOf { it.remainingPct.toDouble() }.toFloat()

        fun drainFifo(amountPct: Float, kmToAttribute: Double = 0.0) {
            if (amountPct <= 0.01f) {
                if (kmToAttribute > 0.0 && queue.isNotEmpty()) {
                    queue.first().kmMade += kmToAttribute
                }
                return
            }
            var rem = amountPct
            while (rem > 0.01f && queue.isNotEmpty()) {
                val head = queue.first()
                if (head.remainingPct <= rem + 0.02f) {
                    val taken = head.remainingPct
                    if (kmToAttribute > 0.0) {
                        head.kmMade += kmToAttribute * (taken / amountPct).coerceIn(0f, 1f)
                    }
                    rem -= taken
                    head.remainingPct = 0f
                    queue.removeFirst()
                    val frozen = head.freeze(exhausted = true)
                    if (!head.isResidual) exhausted.add(frozen)
                    head.chargeId?.let { byCharge[it] = frozen }
                } else {
                    if (kmToAttribute > 0.0) {
                        head.kmMade += kmToAttribute * (rem / amountPct).coerceIn(0f, 1f)
                    }
                    head.remainingPct -= rem
                    rem = 0f
                }
            }
        }

        var colorIdx = 0
        for (ev in events) {
            when (ev) {
                is TimelineEvent.TripEv -> {
                    val t = ev.t
                    if (queue.isEmpty()) continue
                    val dSoc = (t.soc0 - t.soc1).coerceAtLeast(0f)
                    if (dSoc > 0.01f || t.km > 0.05f) {
                        drainFifo(dSoc, t.km.toDouble().coerceAtLeast(0.0))
                    }
                }
                is TimelineEvent.ChargeEv -> {
                    val c = ev.c
                    val addedPct = (c.soc1 - c.soc0).coerceAtLeast(0f)
                    if (addedPct < 0.2f && !c.active) continue

                    val curSoc = queueSoc()
                    if (queue.isEmpty() && c.soc0 > 0.5f) {
                        queue.addLast(
                            MutableSlice(
                                chargeId = null,
                                label = "Carga anterior",
                                type = "BASE",
                                startMs = c.startMs,
                                soc0 = 0f,
                                soc1 = c.soc0,
                                initialPct = c.soc0,
                                remainingPct = c.soc0,
                                pricePerKwh = basePrice,
                                colorArgb = RESIDUAL_COLOR,
                                isResidual = true,
                            )
                        )
                    } else if (curSoc > c.soc0 + 0.1f) {
                        // Diferença de SOC gasta fora de viagens gravadas (ex.: parado com ar / entre sessões)
                        drainFifo(curSoc - c.soc0, 0.0)
                    } else if (c.soc0 > curSoc + 0.5f) {
                        val gap = c.soc0 - curSoc
                        queue.addLast(
                            MutableSlice(
                                chargeId = null,
                                label = "Carga não registrada",
                                type = "BASE",
                                startMs = c.startMs,
                                soc0 = curSoc,
                                soc1 = c.soc0,
                                initialPct = gap,
                                remainingPct = gap,
                                pricePerKwh = basePrice,
                                colorArgb = RESIDUAL_COLOR,
                                isResidual = true,
                            )
                        )
                    }

                    if (addedPct >= 0.1f) {
                        val st = stations.firstOrNull { it.id == c.stationId }
                        val label = st?.name ?: if (c.tripPrice != null) "Carga de viagem" else "Sem eletroposto"
                        val price = effectivePricePerKwh(c, stations, defaultPrice)
                        val color = PALETTE[colorIdx % PALETTE.size]
                        colorIdx++
                        queue.addLast(
                            MutableSlice(
                                chargeId = c.id,
                                label = label,
                                type = c.type,
                                startMs = c.startMs,
                                soc0 = c.soc0,
                                soc1 = c.soc1,
                                initialPct = addedPct,
                                remainingPct = addedPct,
                                pricePerKwh = price,
                                colorArgb = color,
                                isActiveCharge = c.active,
                            )
                        )
                        val over = queueSoc() - 100f
                        if (over > 0.1f) drainFifo(over, 0.0)
                    }
                }
            }
        }

        // Reconcilia com o SOC atual do carro (ou último SOC conhecido no banco se fora do carro).
        val fallbackSoc = tripsAsc.lastOrNull()?.soc1
            ?: chargesAsc.lastOrNull()?.soc1
            ?: 0f
        val targetSoc = (currentSocPct ?: fallbackSoc).coerceIn(0f, 100f)
        val curSoc = queueSoc()

        if (queue.isEmpty() && targetSoc > 0.1f) {
            queue.addLast(
                MutableSlice(
                    chargeId = null,
                    label = "Carga atual",
                    type = "BASE",
                    startMs = System.currentTimeMillis(),
                    soc0 = 0f,
                    soc1 = targetSoc,
                    initialPct = targetSoc,
                    remainingPct = targetSoc,
                    pricePerKwh = basePrice,
                    colorArgb = PALETTE[0],
                    isResidual = true,
                )
            )
        } else if (curSoc > targetSoc + 0.05f) {
            drainFifo(curSoc - targetSoc, 0.0)
        } else if (targetSoc > curSoc + 0.5f) {
            val extra = targetSoc - curSoc
            queue.addLast(
                MutableSlice(
                    chargeId = null,
                    label = "Carga não registrada",
                    type = "BASE",
                    startMs = System.currentTimeMillis(),
                    soc0 = curSoc,
                    soc1 = targetSoc,
                    initialPct = extra,
                    remainingPct = extra,
                    pricePerKwh = basePrice,
                    colorArgb = RESIDUAL_COLOR,
                    isResidual = true,
                )
            )
        } else if (queue.isNotEmpty() && abs(curSoc - targetSoc) > 0.01f) {
            val last = queue.last()
            last.remainingPct = (last.remainingPct + (targetSoc - curSoc)).coerceAtLeast(0f)
        }

        val active = queue.map { it.freeze(exhausted = false) }.filter { it.remainingPct > 0.02f }
        for (sl in active) {
            sl.chargeId?.let { byCharge[it] = sl }
        }

        val totalSoc = active.sumOf { it.remainingPct.toDouble() }.toFloat().coerceIn(0f, 100f)
        val totalKwh = totalSoc / 100f * Energy.CAPACITY_KWH
        val totalVal = active.sumOf { it.remainingValueBrl }
        val front = active.firstOrNull()
        val activePrice = front?.pricePerKwh ?: basePrice
        val weightedPrice = if (totalKwh > 0.01f) totalVal / totalKwh else activePrice

        return ChargeSlicesSnapshot(
            activeSlices = active,
            exhaustedSlices = exhausted.asReversed().take(8),
            byChargeId = byCharge,
            totalSocPct = totalSoc,
            totalKwh = totalKwh,
            totalValueBrl = totalVal,
            activePricePerKwh = activePrice,
            weightedPricePerKwh = weightedPrice,
            activeSliceLabel = front?.label ?: "Tarifa padrão",
            activeSliceColorArgb = front?.colorArgb ?: PALETTE[0],
            avgKwhPerKm = avgKwhPerKm,
        )
    }
}
