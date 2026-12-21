package com.energiaex2.app.data

import android.content.Context
import com.energiaex2.app.car.CarRepository
import com.energiaex2.app.car.CarState
import com.energiaex2.app.car.Charge
import com.energiaex2.app.car.Plug
import com.energiaex2.app.car.Source
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/** Consumo medido agora (últimos ~10 km), para a calculadora. */
data class LiveConsumption(val kwhPer100: Float?, val overKm: Float)

/** Regeneração acumulada na viagem ao vivo atual (em memória). */
data class LiveTripStats(
    val tripId: Long? = null,
    val regenKwh: Float = 0f,
    val regenEvents: Int = 0,
    val viaRoadcast: Boolean = false,
)

/** Energia de um intervalo, pela potência real (Roadcast CAN) ou variação da bateria. */
data class EnergyWindow(
    val driveKwh: Float, val parkKwh: Float, val regenKwh: Float,
    val km: Float, val hours: Float, val socFrom: Float?, val socTo: Float?,
)

/**
 * Detecta viagens e recargas a partir da leitura do carro (1 vez por segundo)
 * e grava no banco local. Roda dentro do [RecorderService], com ou sem a tela aberta.
 */
object Recorder {
    private lateinit var db: Db
    private var started = false

    // recarga em andamento
    private var chargeId: Long? = null
    private var chargeKwh = 0.0
    private var chargePeak = 0f
    private var chargeType = "AC"
    private var chargeLastMs = 0L
    private var chargeLastSampleMs = 0L
    private var notChargingSince = 0L
    private var lastChargeState: CarState? = null

    // viagem em andamento
    private var tripId: Long? = null
    private var tripDriveSec = 0L
    private var stillSince = 0L
    private var lastTripWriteMs = 0L
    private var tripLastSoc: Float? = null
    private var tripRegenKwh = 0.0
    private var tripRegenEvents = 0
    private var tripRegenLastMs = 0L
    private var tripRegenViaRoadcast = false
    private val _liveTrip = MutableStateFlow(LiveTripStats())
    val liveTrip: StateFlow<LiveTripStats> = _liveTrip

    // diagnóstico de condução da viagem em andamento
    private var hardAcc = 0
    private var hardBrk = 0
    private var launches = 0
    private var launchSum = 0.0
    private var maxKmh = 0f
    private var inAcc = false
    private var inBrk = false
    private var launchOn = false
    private var launchT0 = 0L
    private var prevV = 0f
    private var prevMs = 0L

    // energia persistida em buckets de 1 min (integrada a 1 Hz via Roadcast CAN ou fallback por SOC)
    private val energyLock = Any()
    private var lastEnergyTickMs = 0L
    private var prevEnergySoc: Float? = null
    private var prevEnergyOdo: Float? = null
    private var curBucketMs = 0L
    private var bDriveKwh = 0.0
    private var bParkKwh = 0.0
    private var bRegenKwh = 0.0
    private var bKm = 0f
    private var bSec = 0
    private var bSocFirst: Float? = null
    private var bSocLast: Float? = null
    private var lastBucketFlushMs = 0L
    private var lastBucketPruneMs = 0L
    private var bootMs = System.currentTimeMillis()

    // consumo dos últimos km: pontos (odômetro, %)
    private val trail = ArrayDeque<Pair<Float, Float>>()
    private val _live = MutableStateFlow(LiveConsumption(null, 0f))
    val liveConsumption: StateFlow<LiveConsumption> = _live
    private var lastMetricsSnapMs = 0L

    @Synchronized
    fun start(context: Context) {
        if (started) return
        started = true
        db = Db.get(context)
        db.activeCharge()?.let { chargeId = it.id; chargeKwh = it.kwh; chargePeak = it.peakKw; chargeType = it.type }
        db.activeTrip()?.let {
            tripId = it.id; tripDriveSec = it.driveSec
            hardAcc = it.hardAcc; hardBrk = it.hardBrk; launches = it.launches; launchSum = it.launchSum; maxKmh = it.maxKmh
            tripLastSoc = it.soc1; tripRegenKwh = it.regenKwh.toDouble(); tripRegenEvents = 0
            _liveTrip.value = LiveTripStats(it.id, it.regenKwh, 0)
        } ?: db.trips(limit = 1).firstOrNull()?.let { last ->
            // Mantém a última viagem concluída visível na tela "Viagem ao vivo" enquanto estacionado.
            _liveTrip.value = LiveTripStats(last.id, last.regenKwh, 0)
        }
        CarRepository.addListener { onState(it) }
    }

    private fun onState(s: CarState) {
        if (s.source == Source.NONE) return
        val now = s.timeMs
        trackCharge(s, now)
        trackTrip(s, now)
        trackConsumption(s)
        sampleEnergy(s, now)
        if (now - lastMetricsSnapMs >= 15 * 60_000L) {
            lastMetricsSnapMs = now
            DiagLogger.logUiMetricsSnapshot(db, "periodic_15m")
        }
    }

    // ---------------- recarga ----------------
    private fun trackCharge(s: CarState, now: Long) {
        val soc = s.soc ?: run {
            DiagLogger.logErrorOnce("rec_charge_no_soc", "trackCharge ignorado: soc=null")
            return
        }
        val id = chargeId
        if (s.isCharging) {
            notChargingSince = 0L
            lastChargeState = s
            val type = if (s.plug == Plug.DC || (s.chargePowerKw ?: 0f) > 11.5f) "DC" else "AC"
            if (id == null) {
                val newId = db.insertCharge(now, type, soc)
                chargeId = newId
                chargeKwh = 0.0; chargePeak = 0f; chargeType = type; chargeLastMs = now; chargeLastSampleMs = 0L
                DiagLogger.logEvent("RECORDER", "charge_start", JSONObject().apply {
                    put("id", newId); put("type", type); put("soc0", soc); put("plug", s.plug.name)
                    s.chargePowerKw?.let { put("kw", it) }
                })
                return
            }
            val p = s.chargePowerKw
            if (p != null && chargeLastMs > 0) {
                val dtH = ((now - chargeLastMs).coerceIn(0, 10_000)) / 3_600_000.0
                chargeKwh += p * dtH
            }
            chargeLastMs = now
            if (p != null && p > chargePeak) chargePeak = p
            if (type == "DC") chargeType = "DC"
            if (now - chargeLastSampleMs >= SAMPLE_EVERY_MS) {
                chargeLastSampleMs = now
                db.addSample(id, com.energiaex2.app.data.ChargeSample(now, p, soc, s.chargeCurrentA, s.chargeVoltageV))
                // Se o carro não informou potência, usa a variação da bateria.
                val cur = db.charge(id)
                val bySoc = cur?.let { ((soc - it.soc0) / 100f * Energy.CAPACITY_KWH).toDouble() } ?: 0.0
                db.updateCharge(id, soc, if (chargeKwh > 0.01) chargeKwh else bySoc, chargePeak, chargeType)
            }
        } else if (id != null) {
            if (notChargingSince == 0L) notChargingSince = now
            // Espera 60 s: o carro às vezes pausa a recarga por instantes.
            if (now - notChargingSince >= END_AFTER_MS || s.plug == Plug.NONE) {
                val cur = db.charge(id)
                val bySoc = cur?.let { ((soc - it.soc0) / 100f * Energy.CAPACITY_KWH).toDouble() } ?: 0.0
                val finalKwh = if (chargeKwh > 0.01) chargeKwh else bySoc
                db.updateCharge(id, soc, finalKwh, chargePeak, chargeType)
                val reason = when {
                    (s.chargeLimitPct != null && soc >= s.chargeLimitPct - 0.5f) ||
                        (s.charge == Charge.COMPLETE && soc >= 98f) -> "Chegou ao limite"
                    s.plug == Plug.NONE -> "Plugue retirado"
                    else -> "Encerrada no carregador"
                }
                // Recarga de menos de 0,2 kWh é ruído (conectou e tirou): descarta.
                val keep = (cur?.let { finalKwh } ?: 0.0) >= 0.2
                if (!keep) db.deleteCharge(id)
                else db.endCharge(id, now, reason)
                DiagLogger.logEvent("RECORDER", "charge_end", JSONObject().apply {
                    put("id", id); put("keep", keep); put("reason", reason)
                    put("kwh", finalKwh); put("chargeKwh", chargeKwh); put("bySoc", bySoc)
                    put("soc0", cur?.soc0 ?: -1f); put("soc1", soc); put("peakKw", chargePeak)
                    put("plug", s.plug.name); put("chg", s.charge.name)
                })
                DiagLogger.logUiMetricsSnapshot(db, "charge_end")
                chargeId = null; notChargingSince = 0L
            }
        }
    }

    // ---------------- viagem ----------------
    private fun trackTrip(s: CarState, now: Long) {
        val odo = s.odometerKm ?: run {
            DiagLogger.logErrorOnce("rec_trip_no_odo", "trackTrip ignorado: odometerKm=null")
            return
        }
        val soc = s.soc ?: run {
            DiagLogger.logErrorOnce("rec_trip_no_soc", "trackTrip ignorado: soc=null")
            return
        }
        val v = s.speedKmh ?: 0f
        val moving = v > 2f
        val id = tripId
        if (id == null) {
            if (moving && !s.isCharging) {
                val newId = db.insertTrip(now, odo, soc, s.panelRangeKm, s.ambientC)
                tripId = newId
                tripDriveSec = 0L; stillSince = 0L; lastTripWriteMs = now
                tripLastSoc = soc; tripRegenKwh = 0.0; tripRegenEvents = 0; tripRegenLastMs = now; tripRegenViaRoadcast = false
                _liveTrip.value = LiveTripStats(newId, 0f, 0, false)
                hardAcc = 0; hardBrk = 0; launches = 0; launchSum = 0.0; maxKmh = 0f
                inAcc = false; inBrk = false; launchOn = false; prevMs = 0L
                drive(v, now)
                DiagLogger.logEvent("RECORDER", "trip_start", JSONObject().apply {
                    put("id", newId); put("odo0", odo); put("soc0", soc); put("spd", v)
                    s.gear?.let { put("gear", it.toString()) }
                    s.panelRangeKm?.let { put("range0", it) }
                })
            }
            return
        }
        drive(v, now)
        if (!s.isCharging) {
            // Prefere potência líquida do pack HV (BMSH_V × BMSH_I / 1000) quando negativa = energia que realmente voltou à bateria.
            val packKw = if (s.packVoltageV != null && s.packCurrentA != null) {
                (s.packVoltageV * s.packCurrentA / 1000f).takeIf { it.isFinite() && it in -120f..200f }
            } else null
            val regenSrcKw = packKw ?: s.motorPowerKw?.takeIf { it.isFinite() && it in -120f..200f }
            if (regenSrcKw != null) {
                if (tripRegenLastMs > 0L && (moving || prevV > 1f) && regenSrcKw < -0.15f) {
                    val dtH = ((now - tripRegenLastMs).coerceIn(0, 5_000)) / 3_600_000.0
                    tripRegenKwh += (-regenSrcKw).toDouble() * dtH
                    tripRegenEvents++
                }
                tripRegenLastMs = now
                tripRegenViaRoadcast = true
                tripLastSoc = soc
                _liveTrip.value = LiveTripStats(id, tripRegenKwh.toFloat(), tripRegenEvents, viaRoadcast = true)
            } else {
                tripRegenLastMs = now
                val floorSoc = tripLastSoc
                if (floorSoc == null) {
                    tripLastSoc = soc
                } else if (soc < floorSoc) {
                    tripLastSoc = soc
                } else {
                    // Fallback sem Roadcast: histerese de 0,15% evita oscilação de borda do SOC.
                    val dSoc = soc - floorSoc
                    if ((moving || prevV > 2f) && dSoc >= 0.15f && dSoc <= 15f) {
                        tripRegenKwh += (dSoc / 100.0) * Energy.CAPACITY_KWH
                        tripRegenEvents++
                        tripLastSoc = soc
                        _liveTrip.value = LiveTripStats(id, tripRegenKwh.toFloat(), tripRegenEvents, viaRoadcast = tripRegenViaRoadcast)
                    }
                }
            }
        }
        if (moving) { tripDriveSec++; stillSince = 0L } else if (stillSince == 0L) stillSince = now
        if (now - lastTripWriteMs >= 5_000) {
            lastTripWriteMs = now
            db.updateTrip(id, odo, soc, s.panelRangeKm, tripDriveSec, counters(), tripRegenKwh.toFloat())
        }
        // Fim: engatou P, ou ficou parado 5 min, ou começou a carregar.
        val parked = s.gear == 'P' && !moving
        val stillTooLong = stillSince > 0 && now - stillSince >= 300_000
        if (parked || s.isCharging || stillTooLong) {
            db.updateTrip(id, odo, soc, s.panelRangeKm, tripDriveSec, counters(), tripRegenKwh.toFloat())
            val t = db.activeTrip()
            val keep = (t?.km ?: 0f) >= 0.3f
            db.endTrip(id, now, keep = keep)
            val endWhy = when {
                parked -> "parked_gear_P"
                s.isCharging -> "started_charging"
                else -> "still_5min"
            }
            DiagLogger.logEvent("RECORDER", "trip_end", JSONObject().apply {
                put("id", id); put("keep", keep); put("why", endWhy)
                put("km", t?.km ?: 0f); put("odo0", t?.odo0 ?: -1f); put("odo1", odo)
                put("soc0", t?.soc0 ?: -1f); put("soc1", soc); put("kwh", t?.kwh ?: 0f)
                put("driveSec", tripDriveSec); put("hardAcc", hardAcc); put("hardBrk", hardBrk)
                put("launches", launches); put("maxKmh", maxKmh); put("regenKwh", tripRegenKwh)
            })
            DiagLogger.logUiMetricsSnapshot(db, "trip_end")
            if (keep) {
                // Mantém os dados da viagem recém-encerrada na tela "Viagem ao vivo" até começar a próxima.
                _liveTrip.value = LiveTripStats(id, tripRegenKwh.toFloat(), tripRegenEvents, viaRoadcast = tripRegenViaRoadcast)
            }
            tripId = null
            tripLastSoc = null; tripRegenKwh = 0.0; tripRegenEvents = 0; tripRegenLastMs = 0L; tripRegenViaRoadcast = false
        }
    }

    private fun counters() = TripCounters(hardAcc, hardBrk, launches, launchSum, maxKmh)

    /** Conta acelerações e freadas fortes, e as arrancadas (de 0 a 20 km/h). Uma leitura por segundo. */
    private fun drive(v: Float, now: Long) {
        if (prevMs > 0L) {
            val dt = (now - prevMs) / 1000.0
            if (dt in 0.5..3.0) {
                val a = ((v - prevV) / dt).toFloat() // km/h por segundo
                if (a >= 7f) { if (!inAcc) { hardAcc++; inAcc = true } } else if (a < 4f) inAcc = false
                if (a <= -9f) { if (!inBrk) { hardBrk++; inBrk = true } } else if (a > -5f) inBrk = false
            }
        }
        if (!launchOn && prevV <= 2f && v > 2f) { launchOn = true; launchT0 = now }
        else if (launchOn) {
            if (v <= 2f || now - launchT0 > 15_000) launchOn = false
            else if (v >= 20f) {
                val dt = (now - launchT0) / 1000.0
                if (dt >= 1.0) { launches++; launchSum += 20.0 / dt }
                launchOn = false
            }
        }
        if (v > maxKmh) maxKmh = v
        prevV = v; prevMs = now
    }

    // ---------------- energia (Monitor) ----------------
    private fun flushBucketLocked(now: Long) {
        if (!started || curBucketMs <= 0L) return
        if (bSec > 0 || bDriveKwh > 0.0 || bParkKwh > 0.0 || bRegenKwh > 0.0 || bKm > 0f) {
            val delta = EnergyBucket(curBucketMs, bDriveKwh, bParkKwh, bRegenKwh, bKm, bSec, bSocFirst, bSocLast)
            bDriveKwh = 0.0; bParkKwh = 0.0; bRegenKwh = 0.0; bKm = 0f; bSec = 0; bSocFirst = null; bSocLast = null
            runCatching { db.addEnergyBucketDelta(delta) }
        }
        lastBucketFlushMs = now
        if (now - lastBucketPruneMs > 3_600_000L) {
            lastBucketPruneMs = now
            runCatching { db.pruneEnergyBuckets(now - 7 * 86_400_000L) }
        }
    }

    private fun sampleEnergy(s: CarState, now: Long) {
        val soc = s.soc
        val odo = s.odometerKm
        synchronized(energyLock) {
            if (s.isCharging) {
                flushBucketLocked(now)
                lastEnergyTickMs = now
                prevEnergySoc = soc
                prevEnergyOdo = odo
                return
            }
            val bucketMs = (now / 60_000L) * 60_000L
            if (curBucketMs > 0L && curBucketMs != bucketMs) {
                flushBucketLocked(now)
            }
            curBucketMs = bucketMs
            if (soc != null) {
                if (bSocFirst == null) bSocFirst = soc
                bSocLast = soc
            }
            val prevMs = lastEnergyTickMs
            lastEnergyTickMs = now
            if (prevMs > 0L) {
                val dtMs = (now - prevMs).coerceIn(0L, 5_000L)
                val dtH = dtMs / 3_600_000.0
                val moving = (s.speedKmh ?: 0f) > 2f
                bSec += ((dtMs + 500L) / 1000L).toInt().coerceAtLeast(1)
                if (odo != null && prevEnergyOdo != null) {
                    val dKm = odo - prevEnergyOdo!!
                    if (dKm in 0f..2f) bKm += dKm
                }

                // Preferência 1: potência instantânea real via Roadcast CAN (1 Hz)
                val packKw = if (s.packVoltageV != null && s.packCurrentA != null) {
                    (s.packVoltageV * s.packCurrentA / 1000f).takeIf { it.isFinite() && it in -120f..200f }
                } else null
                val motorKw = s.motorPowerKw?.takeIf { it.isFinite() && it in -120f..200f }
                val hasCanPower = packKw != null || motorKw != null

                if (hasCanPower) {
                    if (moving) {
                        val regKw = when {
                            motorKw != null && motorKw < -0.15f -> -motorKw
                            packKw != null && packKw < -0.15f -> -packKw
                            else -> 0f
                        }
                        if (regKw > 0f) bRegenKwh += regKw.toDouble() * dtH
                        val drvKw = (packKw ?: motorKw ?: 0f).coerceAtLeast(0f)
                        if (drvKw > 0.05f) bDriveKwh += drvKw.toDouble() * dtH
                    } else {
                        val idleKw = (packKw ?: s.thermalPowerKw ?: 0f).coerceAtLeast(0f)
                        if (idleKw > 0.05f) bParkKwh += idleKw.toDouble() * dtH
                    }
                    prevEnergySoc = soc
                } else if (soc != null && prevEnergySoc != null) {
                    // Fallback sem Roadcast: variação real de SOC (resolução 0,1% = 0,0394 kWh)
                    val dSoc = prevEnergySoc!! - soc
                    if (dSoc >= 0.05f && dSoc <= 5f) {
                        val kwh = dSoc / 100.0 * Energy.CAPACITY_KWH
                        if (moving) bDriveKwh += kwh else bParkKwh += kwh
                        prevEnergySoc = soc
                    } else if (dSoc <= -0.05f && dSoc >= -5f) {
                        if (moving) bRegenKwh += (-dSoc / 100.0) * Energy.CAPACITY_KWH
                        prevEnergySoc = soc
                    }
                } else if (soc != null) {
                    prevEnergySoc = soc
                }
            } else {
                prevEnergySoc = soc
            }
            if (odo != null) prevEnergyOdo = odo
            if (now - lastBucketFlushMs >= SAMPLE_EVERY_MS) {
                flushBucketLocked(now)
            }
        }
    }

    /** Timestamp de início desta sessão do serviço ("Desde ligado"). */
    fun sessionStartMs(): Long = bootMs

    /** Energia gasta e recuperada no intervalo [sinceMs..untilMs], combinando buckets persistidos + delta em memória + fallback de viagens. */
    fun energyWindow(sinceMs: Long, untilMs: Long = Long.MAX_VALUE): EnergyWindow {
        val bucketSince = if (sinceMs <= 0L) 0L else (sinceMs / 60_000L) * 60_000L
        val persisted = if (started) runCatching { db.energyBuckets(bucketSince, untilMs) }.getOrDefault(emptyList()) else emptyList()
        var drive = 0.0
        var park = 0.0
        var regen = 0.0
        var km = 0f
        var sec = 0L
        var socFrom: Float? = null
        var socTo: Float? = null

        for (b in persisted) {
            drive += b.driveKwh
            park += b.parkKwh
            regen += b.regenKwh
            km += b.km
            sec += b.sec
            if (socFrom == null && b.socFirst != null) socFrom = b.socFirst
            if (b.socLast != null) socTo = b.socLast
        }
        synchronized(energyLock) {
            if (curBucketMs in bucketSince..untilMs) {
                drive += bDriveKwh
                park += bParkKwh
                regen += bRegenKwh
                km += bKm
                sec += bSec
                if (socFrom == null && bSocFirst != null) socFrom = bSocFirst
                if (bSocLast != null) socTo = bSocLast
            }
        }

        // Fallback histórico: se ainda não há buckets gravados nessa janela (ex.: logo após atualizar o app),
        // aproveita as viagens já salvas no banco para o período não aparecer zerado.
        if (started && drive < 0.001 && park < 0.001 && regen < 0.001 && sec < 15L) {
            val histTrips = db.trips(sinceMs).filter { it.startMs <= untilMs }
            if (histTrips.isNotEmpty()) {
                val ordered = histTrips.sortedBy { it.startMs }
                drive = ordered.sumOf { it.kwh.toDouble() }
                km = ordered.sumOf { it.km.toDouble() }.toFloat()
                sec = ordered.sumOf { it.driveSec }
                socFrom = ordered.first().soc0
                socTo = ordered.last().soc1
            }
        }

        return EnergyWindow(
            driveKwh = drive.toFloat(),
            parkKwh = park.toFloat(),
            regenKwh = regen.toFloat(),
            km = km.coerceAtLeast(0f),
            hours = sec / 3600f,
            socFrom = socFrom,
            socTo = socTo,
        )
    }

    // ---------------- consumo agora ----------------
    private fun trackConsumption(s: CarState) {
        val odo = s.odometerKm ?: return
        val soc = s.soc ?: return
        if (s.isCharging) { trail.clear(); _live.value = LiveConsumption(null, 0f); return }
        val last = trail.lastOrNull()
        if (last == null || odo - last.first >= 0.2f) trail.addLast(odo to soc)
        while (trail.size > 2 && odo - trail.first().first > 10f) trail.removeFirst()
        val first = trail.first()
        val km = odo - first.first
        val used = first.second - soc
        _live.value = if (km >= 3f && used > 0.4f) LiveConsumption(used / 100f * Energy.CAPACITY_KWH / km * 100f, km)
        else LiveConsumption(null, km)
    }

    private const val SAMPLE_EVERY_MS = 10_000L
    private const val END_AFTER_MS = 60_000L
}
