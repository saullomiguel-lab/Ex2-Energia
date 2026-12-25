package com.energiaex2.app.data

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Destino salvo para o simulador "Chego lá?" (app + módulo Dash). */
@Immutable
data class ReachDestination(
    val id: String,
    val name: String,
    val distanceKm: Double,
    val mode: String = "mix", // "city" | "mix" | "road"
)

/** Item oficial da Tabela de Revisões Programadas Geely Brasil (EX2). */
@Immutable
data class GeelyRevisionItem(
    val km: Int,
    val months: Int,
    val priceBrl: Double,
    val highlights: String,
)

@Immutable
data class RevisionConfig(
    /** Data de compra/entrega do carro (ou referência inicial) em epoch millis. 0 = não informada. */
    val purchaseDateMs: Long = 0L,
    /** Revisões já realizadas (por km: 20000, 40000, ...). */
    val completedKms: Set<Int> = emptySet(),
    /** Data da última revisão realizada (se houver) para contar os próximos 12 meses. */
    val lastRevisionDateMs: Long = 0L,
    /** Último km em que fez rodízio de pneus (opcional). */
    val lastTireRotationKm: Int = 0,
    /** Último km em que trocou o filtro de cabine (opcional). */
    val lastCabinFilterKm: Int = 0,
)

@Immutable
data class NextRevisionStatus(
    val nextItem: GeelyRevisionItem,
    val currentOdoKm: Double,
    val kmRemaining: Double,
    val kmProgress: Float,
    val daysRemaining: Long?,
    val timeProgress: Float?,
    val dueDateMs: Long?,
    val projectedKmDateMs: Long?,
    val avgKmPerDay: Double?,
    /** "km" | "time" | "unknown" — qual critério deve vencer primeiro (regra: 20.000 km ou 12 meses). */
    val firstTrigger: String,
    val isUrgent: Boolean,
    val isOverdue: Boolean,
    val completedCount: Int,
    val totalCount: Int,
)

@Immutable
data class PerfRecords(
    val best0to50Sec: Double? = null,
    val best0to60Sec: Double? = null,
    val best0to100Sec: Double? = null,
    val bestPeakKw: Double? = null,
)

/**
 * Armazena e calcula dados dos novos recursos da v1.3.0 no SQLite (tabela settings):
 * - Destinos salvos do "Chego lá?"
 * - Tabela oficial de Revisões Programadas Geely EX2 Brasil (Preço Fechado até 31/12/2026)
 * - Recordes do Cronômetro Esportivo 0–60 / 0–100 km/h
 */
object VehicleExtrasStore {
    const val KEY_DESTINATIONS = "ex2_reach_destinations"
    const val KEY_REVISIONS = "ex2_revisions_br_v1"
    const val KEY_PERF_RECORDS = "ex2_perf_records"

    /**
     * Tabela oficial de Revisões Programadas — Geely EX2 Brasil.
     * Regra: a cada 20.000 km ou 12 meses, o que acontecer primeiro.
     * Preço Fechado válido em todo o território nacional até 31/12/2026 nas Concessionárias Autorizadas Geely Brasil.
     */
    val GEELY_BR_REVISIONS: List<GeelyRevisionItem> = listOf(
        GeelyRevisionItem(20_000, 12, 315.0, "Inspeção geral EV, filtro de cabine e diagnóstico HV"),
        GeelyRevisionItem(40_000, 24, 680.0, "Inspeção EV completa, fluido de freio e arrefecimento"),
        GeelyRevisionItem(60_000, 36, 315.0, "Inspeção geral EV, filtro de cabine e diagnóstico HV"),
        GeelyRevisionItem(80_000, 48, 1_639.0, "Revisão maior: fluidos HV/redutor, freios e suspensão"),
        GeelyRevisionItem(100_000, 60, 315.0, "Inspeção geral EV, filtro de cabine e diagnóstico HV"),
        GeelyRevisionItem(120_000, 72, 680.0, "Inspeção EV completa, fluido de freio e arrefecimento"),
        GeelyRevisionItem(140_000, 84, 315.0, "Inspeção geral EV, filtro de cabine e diagnóstico HV"),
    )

    private val DEFAULT_DESTINATIONS = listOf(
        ReachDestination("def_work", "Trabalho", 18.0, "city"),
        ReachDestination("def_airport", "Aeroporto", 45.0, "mix"),
        ReachDestination("def_trip", "Viagem / Litoral", 120.0, "road"),
    )

    // ---------------- Destinos "Chego lá?" ----------------

    fun loadDestinations(db: Db): List<ReachDestination> {
        val raw = db.setting(KEY_DESTINATIONS) ?: return DEFAULT_DESTINATIONS
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<ReachDestination>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { UUID.randomUUID().toString() }
                val name = o.optString("name").trim()
                val km = o.optDouble("km", 0.0)
                val mode = o.optString("mode", "mix").takeIf { it in setOf("city", "mix", "road") } ?: "mix"
                if (name.isNotBlank() && km > 0.0) list += ReachDestination(id, name, km, mode)
            }
            list
        }.getOrDefault(DEFAULT_DESTINATIONS)
    }

    fun saveDestinations(db: Db, list: List<ReachDestination>) {
        val arr = JSONArray()
        list.forEach { d ->
            arr.put(
                JSONObject()
                    .put("id", d.id)
                    .put("name", d.name)
                    .put("km", d.distanceKm)
                    .put("mode", d.mode)
            )
        }
        db.setSetting(KEY_DESTINATIONS, arr.toString())
    }

    fun upsertDestination(db: Db, dest: ReachDestination) {
        val cur = loadDestinations(db).toMutableList()
        val idx = cur.indexOfFirst { it.id == dest.id }
        if (idx >= 0) cur[idx] = dest else cur.add(dest)
        saveDestinations(db, cur)
    }

    fun deleteDestination(db: Db, id: String) {
        val cur = loadDestinations(db).filter { it.id != id }
        saveDestinations(db, cur)
    }

    // ---------------- Revisões Programadas (Geely Brasil) ----------------

    fun loadRevisions(db: Db): RevisionConfig {
        val raw = db.setting(KEY_REVISIONS) ?: return RevisionConfig()
        return runCatching {
            val o = JSONObject(raw)
            val arr = o.optJSONArray("completed")
            val done = mutableSetOf<Int>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val v = arr.optInt(i, 0)
                    if (v > 0) done += v
                }
            }
            RevisionConfig(
                purchaseDateMs = o.optLong("purchaseMs", 0L),
                completedKms = done,
                lastRevisionDateMs = o.optLong("lastRevMs", 0L),
                lastTireRotationKm = o.optInt("lastTireKm", 0),
                lastCabinFilterKm = o.optInt("lastFilterKm", 0),
            )
        }.getOrDefault(RevisionConfig())
    }

    fun saveRevisions(db: Db, cfg: RevisionConfig) {
        val arr = JSONArray()
        cfg.completedKms.sorted().forEach { arr.put(it) }
        val o = JSONObject()
            .put("purchaseMs", cfg.purchaseDateMs)
            .put("completed", arr)
            .put("lastRevMs", cfg.lastRevisionDateMs)
            .put("lastTireKm", cfg.lastTireRotationKm)
            .put("lastFilterKm", cfg.lastCabinFilterKm)
        db.setSetting(KEY_REVISIONS, o.toString())
    }

    /** Calcula média diária real (km/dia) baseada nas viagens registradas no banco (mín. 3 dias). */
    fun estimateAvgKmPerDay(db: Db): Double? {
        val trips = db.trips(limit = 500)
        if (trips.size < 2) return null
        val minTs = trips.minOf { it.startMs }
        val maxTs = trips.maxOf { it.endMs ?: it.startMs }
        val spanDays = ((maxTs - minTs) / 86_400_000.0).coerceAtLeast(1.0)
        if (spanDays < 2.0) return null
        val totalKm = trips.sumOf { it.km.toDouble() }
        if (totalKm < 20.0) return null
        return (totalKm / spanDays).coerceIn(3.0, 400.0)
    }

    fun computeNextRevision(
        db: Db,
        cfg: RevisionConfig,
        currentOdoKm: Double?,
        nowMs: Long = System.currentTimeMillis(),
    ): NextRevisionStatus {
        val odo = (currentOdoKm ?: 0.0).coerceAtLeast(0.0)
        // Próxima revisão = primeira ainda não concluída; se todas marcadas, usa a última + ciclo.
        val next = GEELY_BR_REVISIONS.firstOrNull { it.km !in cfg.completedKms }
            ?: GEELY_BR_REVISIONS.last()
        val prevKm = (next.km - 20_000).coerceAtLeast(0)
        val kmRemaining = (next.km - odo)
        val kmProgress = ((odo - prevKm) / 20_000.0).toFloat().coerceIn(0f, 1f)

        // Prazo de 12 meses a partir da última revisão (ou data de compra se ainda na 1ª revisão)
        val baseDateMs = when {
            cfg.lastRevisionDateMs > 0L -> cfg.lastRevisionDateMs
            cfg.purchaseDateMs > 0L -> {
                val c = Calendar.getInstance().apply {
                    timeInMillis = cfg.purchaseDateMs
                    add(Calendar.MONTH, (next.months - 12).coerceAtLeast(0))
                }
                c.timeInMillis
            }
            else -> 0L
        }
        val dueDateMs = if (baseDateMs > 0L) {
            Calendar.getInstance().apply {
                timeInMillis = baseDateMs
                add(Calendar.MONTH, 12)
            }.timeInMillis
        } else null

        val daysRemaining = dueDateMs?.let { ceil((it - nowMs) / 86_400_000.0).toLong() }
        val timeProgress = if (baseDateMs > 0L && dueDateMs != null && dueDateMs > baseDateMs) {
            ((nowMs - baseDateMs).toDouble() / (dueDateMs - baseDateMs).toDouble()).toFloat().coerceIn(0f, 1f)
        } else null

        val avgKmDay = estimateAvgKmPerDay(db)
        val projectedKmDateMs = if (avgKmDay != null && avgKmDay > 0.5 && kmRemaining > 0.0) {
            nowMs + (kmRemaining / avgKmDay * 86_400_000.0).toLong()
        } else null

        val firstTrigger = when {
            kmRemaining <= 0.0 -> "km"
            daysRemaining != null && daysRemaining <= 0L -> "time"
            projectedKmDateMs != null && dueDateMs != null ->
                if (projectedKmDateMs <= dueDateMs) "km" else "time"
            daysRemaining != null && timeProgress != null ->
                if (kmProgress >= timeProgress) "km" else "time"
            else -> "km"
        }

        val isOverdue = kmRemaining <= 0.0 || (daysRemaining != null && daysRemaining <= 0L)
        val isUrgent = isOverdue || kmRemaining <= 1_000.0 || (daysRemaining != null && daysRemaining <= 30L)

        return NextRevisionStatus(
            nextItem = next,
            currentOdoKm = odo,
            kmRemaining = kmRemaining,
            kmProgress = kmProgress,
            daysRemaining = daysRemaining,
            timeProgress = timeProgress,
            dueDateMs = dueDateMs,
            projectedKmDateMs = projectedKmDateMs,
            avgKmPerDay = avgKmDay,
            firstTrigger = firstTrigger,
            isUrgent = isUrgent,
            isOverdue = isOverdue,
            completedCount = cfg.completedKms.size,
            totalCount = GEELY_BR_REVISIONS.size,
        )
    }

    // ---------------- Recordes 0–60 / 0–100 km/h ----------------

    fun loadPerfRecords(db: Db): PerfRecords {
        val raw = db.setting(KEY_PERF_RECORDS) ?: return PerfRecords()
        return runCatching {
            val o = JSONObject(raw)
            PerfRecords(
                best0to50Sec = o.optDouble("b50").takeIf { !it.isNaN() && it > 0.5 },
                best0to60Sec = o.optDouble("b60").takeIf { !it.isNaN() && it > 0.5 },
                best0to100Sec = o.optDouble("b100").takeIf { !it.isNaN() && it > 1.0 },
                bestPeakKw = o.optDouble("pkw").takeIf { !it.isNaN() && it > 1.0 },
            )
        }.getOrDefault(PerfRecords())
    }

    fun updatePerfRecords(
        db: Db,
        t50: Double? = null,
        t60: Double? = null,
        t100: Double? = null,
        peakKw: Double? = null,
    ): PerfRecords {
        val cur = loadPerfRecords(db)
        val next = PerfRecords(
            best0to50Sec = minBest(cur.best0to50Sec, t50),
            best0to60Sec = minBest(cur.best0to60Sec, t60),
            best0to100Sec = minBest(cur.best0to100Sec, t100),
            bestPeakKw = maxBest(cur.bestPeakKw, peakKw),
        )
        if (next != cur) {
            val o = JSONObject()
            next.best0to50Sec?.let { o.put("b50", (it * 100).roundToInt() / 100.0) }
            next.best0to60Sec?.let { o.put("b60", (it * 100).roundToInt() / 100.0) }
            next.best0to100Sec?.let { o.put("b100", (it * 100).roundToInt() / 100.0) }
            next.bestPeakKw?.let { o.put("pkw", (it * 10).roundToInt() / 10.0) }
            db.setSetting(KEY_PERF_RECORDS, o.toString())
        }
        return next
    }

    fun clearPerfRecords(db: Db) {
        db.setSetting(KEY_PERF_RECORDS, "{}")
    }

    private fun minBest(old: Double?, candidate: Double?): Double? = when {
        candidate == null -> old
        old == null -> candidate
        else -> minOf(old, candidate)
    }

    private fun maxBest(old: Double?, candidate: Double?): Double? = when {
        candidate == null -> old
        old == null -> candidate
        else -> maxOf(old, candidate)
    }
}
