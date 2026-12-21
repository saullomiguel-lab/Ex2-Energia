package com.energiaex2.app.data

import android.content.Context
import android.util.Log
import com.energiaex2.app.car.CarRepository
import com.energiaex2.app.car.CarState
import com.energiaex2.app.car.Charge
import com.energiaex2.app.car.Plug
import com.energiaex2.app.car.Source
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class FieldExpectation {
    /** Deveria ler sempre que o carro estiver ligado. */
    ALWAYS,
    /** Só aparece quando o carro está plugado ou carregando. */
    CHARGING,
    /** Campo já existe na interface como "—", mas o sinal VHAL ainda não foi mapeado no código. */
    UNMAPPED,
}

enum class FieldStatus {
    /** Recebeu valor válido do carro. */
    OK,
    /** Ainda não visto, mas depende de recarga/plugue. */
    WAITING,
    /** Deveria estar funcionando, mas não retornou leitura válida (ou sinal ainda não mapeado). */
    NOT_WORKING,
}

data class TrackedField(
    val id: String,
    val name: String,
    val screen: String,
    val propHint: String,
    val expectation: FieldExpectation,
    val status: FieldStatus,
    val liveNow: Boolean,
    val lastValue: String?,
    val seenCount: Long,
    val changedCount: Long,
    val lastSeenMs: Long,
    val note: String? = null,
)

data class FieldSummary(
    val fields: List<TrackedField> = emptyList(),
    val okCount: Int = 0,
    val brokenCount: Int = 0,
    val unmappedCount: Int = 0,
    val waitingCount: Int = 0,
    val carConnected: Boolean = false,
    val totalSamples: Long = 0L,
)

private data class FieldSpec(
    val id: String,
    val name: String,
    val screen: String,
    val propHint: String,
    val expectation: FieldExpectation,
    val extract: (CarState) -> String?,
)

private class FieldMutable(
    var lastValue: String? = null,
    var seenCount: Long = 0L,
    var changedCount: Long = 0L,
    var lastSeenMs: Long = 0L,
    var liveNow: Boolean = false,
)

/**
 * Rastreia automaticamente todos os campos que o app espera ler do carro
 * (e os campos de tela que ainda não têm sinal VHAL mapeado).
 *
 * Persiste o histórico em `filesDir/diag_logs/field_tracker.json` para não perder
 * o que já funcionou quando a central reinicia, e gera relatório para o backup USB.
 */
object FieldTracker {
    private const val TAG = "FieldTracker"
    private const val FILE_NAME = "field_tracker.json"

    private val specs: List<FieldSpec> = listOf(
        // ---------- Campos que deveriam funcionar sempre ----------
        FieldSpec("soc", "Bateria (%)", "Barra esquerda / Todas", "ED_EV_BATTERY_PERCENTAGE / EV_BATTERY_LEVEL", FieldExpectation.ALWAYS) { s ->
            s.soc?.let { "%.1f%%".format(Locale.US, it) }
        },
        FieldSpec("panel_range", "Autonomia do painel (km)", "Barra esquerda", "RANGE_REMAINING", FieldExpectation.ALWAYS) { s ->
            s.panelRangeKm?.let { "$it km" }
        },
        FieldSpec("speed", "Velocidade (km/h)", "Viagem ao vivo / Gravação", "PERF_VEHICLE_SPEED", FieldExpectation.ALWAYS) { s ->
            s.speedKmh?.let { "%.1f km/h".format(Locale.US, it) }
        },
        FieldSpec("odometer", "Odômetro (km)", "Viagens / Quilometragem total", "PERF_ODOMETER", FieldExpectation.ALWAYS) { s ->
            s.odometerKm?.let { "%.1f km".format(Locale.US, it) }
        },
        FieldSpec("gear", "Marcha (P/R/N/D)", "Fim automático de viagem", "GEAR_SELECTION / CURRENT_GEAR", FieldExpectation.ALWAYS) { s ->
            s.gear?.toString()
        },
        FieldSpec("ambient", "Temperatura externa (°C)", "Calculadora de autonomia", "AC_AMBIENT_TEMP / ENV_OUTSIDE_TEMPERATURE", FieldExpectation.ALWAYS) { s ->
            s.ambientC?.let { "%.1f °C".format(Locale.US, it) }
        },
        FieldSpec("plug", "Estado do plugue", "Carregamento / V2L", "LOGICAL_PLUG_STATE / CHARGING_PLUG_STATE", FieldExpectation.ALWAYS) { s ->
            if (s.plug != Plug.UNKNOWN) s.plug.name else null
        },
        FieldSpec("charge_state", "Estado da recarga", "Detecção automática de recarga", "LOGICAL_CHARGE_STATE / CHARGING_DISCHARGING_STATE", FieldExpectation.ALWAYS) { s ->
            if (s.charge != Charge.UNKNOWN) s.charge.name else null
        },
        FieldSpec("ac_current_limit", "Corrente AC configurada (A)", "Carregamento / Manutenção", "CHARGING_ALTERNATING_CURRENT_VAL", FieldExpectation.ALWAYS) { s ->
            s.acCurrentLimitA?.let { "$it A" }
        },
        FieldSpec("v2l_protect", "Proteção V2L (%)", "Fornecimento (V2L)", "DISCHARGING_SOC_SET", FieldExpectation.ALWAYS) { s ->
            s.v2lProtectPct?.let { "$it%" }
        },
        FieldSpec("v2l_switch", "Estado V2L (Fornecendo/Parado)", "Carregamento / Fornecimento", "DISCHARGING_SWITCH_V2L (16=ativo)", FieldExpectation.ALWAYS) { s ->
            s.v2lSwitchOn?.let { if (it) "Fornecendo" else "Parado" }
        },
        FieldSpec("v2l_cable", "Cabo de descarga V2L", "Carregamento / Fornecimento", "OBC_STS_CC (3=conectado)", FieldExpectation.ALWAYS) { s ->
            s.v2lCablePlugged?.let { if (it) "Conectado" else "Desconectado" }
        },
        FieldSpec("v2l_live", "V2L ao vivo (Potência / V / A)", "Fornecimento (V2L)", "DISCHARGING_CURRENT_PWR / VOLT / CURR", FieldExpectation.ALWAYS) { s ->
            if (s.v2lPowerKw != null || s.v2lVoltageV != null || s.v2lCurrentA != null) {
                "%.2f kW · %.0f V · %.1f A".format(Locale.US, s.v2lPowerKw ?: 0f, s.v2lVoltageV ?: 0f, s.v2lCurrentA ?: 0f)
            } else null
        },
        FieldSpec("super_saving", "Modo Supereconômico", "Carregamento", "SUPER_ENERGY_SAVING_MODE_SWT (0x2140A6D2)", FieldExpectation.ALWAYS) { s ->
            s.superSavingOn?.let { if (it) "Ligado" else "Desligado" }
        },
        FieldSpec("drive_mode", "Modo de autonomia (Padrão/Dinâmico)", "Barra esquerda", "EVDT_MODE", FieldExpectation.ALWAYS) { s ->
            s.driveModeDynamic?.let { if (it) "Dinâmico" else "Padrão" }
        },
        FieldSpec("energy_split", "Distribuição do consumo (Tração/AC/Bat/12V)", "Viagens → Parcial", "ED_*_ENERGY_FLOW (0x2160A6E9..EC)", FieldExpectation.ALWAYS) { s ->
            if (s.hasEnergySplit) {
                "T %.0f%% · AC %.0f%% · B %.0f%% · O %.0f%%".format(
                    Locale.US,
                    s.energyDrivePct ?: 0f,
                    s.energyClimatePct ?: 0f,
                    s.energyBatteryPct ?: 0f,
                    s.energyOtherPct ?: 0f
                )
            } else null
        },
        FieldSpec("regen_level", "Nível de regeneração", "Viagem ao vivo → Mais detalhes", "ENERGY_ePTRegeyLevPerCyclent (0x2140A6F3)", FieldExpectation.ALWAYS) { s ->
            s.regenLevel
        },
        FieldSpec("battery_12v", "Bateria 12V (V)", "Viagem ao vivo → Mais detalhes", "BODY_BATTERY_U_BATT_INFO (0x21408006)", FieldExpectation.ALWAYS) { s ->
            s.battery12vV?.let { "%.1f V".format(Locale.US, it) }
        },
        FieldSpec("ac_power", "Ar-condicionado (Ligado/Desligado)", "Viagem ao vivo → Mais detalhes", "AC_POWER (0x2140A625)", FieldExpectation.ALWAYS) { s ->
            s.acOn?.let { if (it) "Ligado" else "Desligado" }
        },

        // ---------- Campos que só aparecem durante recarga ----------
        FieldSpec("charge_power", "Potência da tomada (kW)", "Recarga ao vivo / Histórico", "BATTERY_CHARGING_CURRENT_POWER / DC_CHARGING_POWER", FieldExpectation.CHARGING) { s ->
            s.chargePowerKw?.let { "%.2f kW".format(Locale.US, it) }
        },
        FieldSpec("charge_current", "Corrente (A)", "Recarga ao vivo / Viagem ao vivo", "CHARGING_WORK_CURRENT", FieldExpectation.CHARGING) { s ->
            s.chargeCurrentA?.let { "%.1f A".format(Locale.US, it) }
        },
        FieldSpec("charge_voltage", "Tensão da tomada (V)", "Recarga ao vivo", "CHARGING_WORK_VOLTAGE", FieldExpectation.CHARGING) { s ->
            s.chargeVoltageV?.let { "%.0f V".format(Locale.US, it) }
        },
        FieldSpec("charge_eta", "Tempo restante de carga (min)", "Recarga ao vivo", "CHARGING_ESTIMATED_TIME", FieldExpectation.CHARGING) { s ->
            s.chargeEtaMin?.let { "%.0f min".format(Locale.US, it) }
        },

        // ---------- Sinais CAN via Roadcast (@roadcast) ----------
        FieldSpec("motor_power", "Potência no motor (kW)", "Viagem ao vivo", "Roadcast: VCU_DrvPwrAct / TotDrvPwrAct", FieldExpectation.ALWAYS) { s ->
            s.motorPowerKw?.let { "%.1f kW".format(Locale.US, it) }
        },
        FieldSpec("pedal_coach", "Pedais (acelerador e freio)", "Viagem ao vivo", "Roadcast: VCU_AccelPedalPosition / ESC_BrakePedalSwitchStatus", FieldExpectation.ALWAYS) { s ->
            s.accelPedalPct?.let { pct ->
                val brk = if (s.brakePressed == true) " · Freio" else ""
                "%.0f%%%s".format(Locale.US, pct, brk)
            }
        },
        FieldSpec("incline", "Inclinação da via", "Viagem ao vivo → Mais detalhes", "Roadcast: ESC_RoadInclnRoadIncln", FieldExpectation.ALWAYS) { s ->
            s.roadInclinePct?.let { "%.1f%%".format(Locale.US, it) }
        },
        FieldSpec("batt_voltage_drive", "Tensão HV do pack em condução", "Viagem ao vivo → Mais detalhes", "Roadcast: BMSH_BattVolt / BMSH_BattCurr", FieldExpectation.ALWAYS) { s ->
            s.packVoltageV?.let { v ->
                val c = s.packCurrentA?.let { " · %.1f A".format(Locale.US, it) } ?: ""
                "%.1f V%s".format(Locale.US, v, c)
            }
        },
        FieldSpec("obc_efficiency", "Eficiência do carregador (OBC %)", "Recarga ao vivo", "Roadcast: (BMSH_V×I) ÷ tomada", FieldExpectation.CHARGING) { s ->
            s.obcEfficiencyPct?.let { "%.0f%%".format(Locale.US, it) }
        },
    )

    private val lock = Any()
    private val stateMap = LinkedHashMap<String, FieldMutable>().apply {
        specs.forEach { put(it.id, FieldMutable()) }
    }
    private var file: File? = null
    private var started = false
    private var totalSamples = 0L
    private var carConnected = false
    private var lastSaveMs = 0L
    private var dirty = false

    private val _summary = MutableStateFlow(FieldSummary())
    val summary: StateFlow<FieldSummary> = _summary

    @Synchronized
    fun start(context: Context) {
        if (started) return
        started = true
        runCatching {
            val dir = File(context.applicationContext.filesDir, "diag_logs").apply { mkdirs() }
            file = File(dir, FILE_NAME)
            load()
            publishLocked()
        }.onFailure { Log.w(TAG, "Falha ao carregar estado do FieldTracker", it) }
        CarRepository.addListener { onState(it) }
    }

    private fun onState(s: CarState) {
        synchronized(lock) {
            carConnected = s.source != Source.NONE
            if (s.source == Source.NONE) {
                stateMap.values.forEach { it.liveNow = false }
                publishLocked()
                return
            }
            totalSamples++
            val now = s.timeMs
            var anyImportantChange = false
            for (spec in specs) {
                val m = stateMap[spec.id] ?: continue
                if (spec.expectation == FieldExpectation.UNMAPPED) {
                    m.liveNow = false
                    continue
                }
                val v = spec.extract(s)
                if (v != null) {
                    val wasUnseen = m.seenCount == 0L
                    if (m.lastValue != null && m.lastValue != v) {
                        m.changedCount++
                        anyImportantChange = true
                    }
                    if (wasUnseen) anyImportantChange = true
                    m.lastValue = v
                    m.seenCount++
                    m.lastSeenMs = now
                    m.liveNow = true
                } else {
                    m.liveNow = false
                }
            }
            if (anyImportantChange) dirty = true
            publishLocked()
            if (dirty && (anyImportantChange || now - lastSaveMs >= 30_000L)) {
                saveLocked()
                lastSaveMs = now
                dirty = false
            }
        }
    }

    fun reset() {
        synchronized(lock) {
            totalSamples = 0L
            stateMap.values.forEach {
                it.lastValue = null
                it.seenCount = 0L
                it.changedCount = 0L
                it.lastSeenMs = 0L
                it.liveNow = false
            }
            dirty = true
            saveLocked()
            publishLocked()
        }
    }

    private fun publishLocked() {
        val list = specs.map { spec ->
            val m = stateMap[spec.id] ?: FieldMutable()
            val status = when {
                spec.expectation == FieldExpectation.UNMAPPED -> FieldStatus.NOT_WORKING
                m.seenCount > 0L -> FieldStatus.OK
                spec.expectation == FieldExpectation.CHARGING -> FieldStatus.WAITING
                else -> FieldStatus.NOT_WORKING
            }
            val note = when {
                spec.expectation == FieldExpectation.UNMAPPED -> "Ainda sem sinal VHAL mapeado (precisa da varredura VHAL)"
                status == FieldStatus.WAITING -> "Só preenche quando o carro estiver carregando"
                status == FieldStatus.NOT_WORKING && !carConnected -> "Sem conexão com o serviço do carro agora"
                status == FieldStatus.NOT_WORKING -> "Nunca retornou valor válido (${totalSamples} leituras)"
                !m.liveNow && spec.expectation == FieldExpectation.ALWAYS -> "Já funcionou antes, mas está nulo agora"
                m.changedCount == 0L && m.seenCount >= 10L && spec.id in setOf("speed", "soc", "odometer") ->
                    "Lendo valor fixo até agora (${m.lastValue})"
                else -> null
            }
            TrackedField(
                id = spec.id,
                name = spec.name,
                screen = spec.screen,
                propHint = spec.propHint,
                expectation = spec.expectation,
                status = status,
                liveNow = m.liveNow,
                lastValue = m.lastValue,
                seenCount = m.seenCount,
                changedCount = m.changedCount,
                lastSeenMs = m.lastSeenMs,
                note = note,
            )
        }
        val ok = list.count { it.status == FieldStatus.OK }
        val unmapped = list.count { it.expectation == FieldExpectation.UNMAPPED }
        val broken = list.count { it.status == FieldStatus.NOT_WORKING && it.expectation != FieldExpectation.UNMAPPED }
        val waiting = list.count { it.status == FieldStatus.WAITING }
        _summary.value = FieldSummary(
            fields = list,
            okCount = ok,
            brokenCount = broken,
            unmappedCount = unmapped,
            waitingCount = waiting,
            carConnected = carConnected,
            totalSamples = totalSamples,
        )
    }

    fun toJson(): JSONObject = synchronized(lock) {
        val sum = _summary.value
        val arr = JSONArray()
        sum.fields.forEach { f ->
            arr.put(JSONObject().apply {
                put("id", f.id)
                put("name", f.name)
                put("screen", f.screen)
                put("propHint", f.propHint)
                put("expectation", f.expectation.name)
                put("status", f.status.name)
                put("liveNow", f.liveNow)
                put("lastValue", f.lastValue ?: JSONObject.NULL)
                put("seenCount", f.seenCount)
                put("changedCount", f.changedCount)
                put("lastSeenMs", f.lastSeenMs)
                f.note?.let { put("note", it) }
            })
        }
        JSONObject().apply {
            put("totalSamples", sum.totalSamples)
            put("carConnected", sum.carConnected)
            put("okCount", sum.okCount)
            put("brokenCount", sum.brokenCount)
            put("unmappedCount", sum.unmappedCount)
            put("waitingCount", sum.waitingCount)
            put("fields", arr)
        }
    }

    /** Resumo legível para o backup USB (`field_tracker_resumo.txt`). */
    fun exportReportText(): String = synchronized(lock) {
        val sum = _summary.value
        val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US)
        buildString {
            appendLine("=== RASTREADOR DE CAMPOS - ENERGIA EX2 ===")
            appendLine("Gerado em: ${fmt.format(Date())}")
            appendLine("Amostras lidas do carro: ${sum.totalSamples} | Conectado agora: ${sum.carConnected}")
            appendLine("Resumo: ${sum.okCount} OK | ${sum.brokenCount} SEM LEITURA | ${sum.waitingCount} AGUARDANDO RECARGA | ${sum.unmappedCount} NÃO MAPEADOS")
            appendLine()

            fun section(title: String, items: List<TrackedField>) {
                appendLine("--- $title (${items.size}) ---")
                if (items.isEmpty()) {
                    appendLine("  (nenhum)")
                } else {
                    items.forEach { f ->
                        val valTxt = f.lastValue ?: "—"
                        val seenTxt = if (f.seenCount > 0) "visto ${f.seenCount}x (mudou ${f.changedCount}x)" else "nunca visto"
                        appendLine("  [${f.id}] ${f.name} | Tela: ${f.screen}")
                        appendLine("     Valor: $valTxt | $seenTxt | Prop: ${f.propHint}")
                        f.note?.let { appendLine("     Obs: $it") }
                    }
                }
                appendLine()
            }

            section("NÃO FUNCIONAM / SEM LEITURA", sum.fields.filter { it.status == FieldStatus.NOT_WORKING && it.expectation != FieldExpectation.UNMAPPED })
            section("AGUARDANDO RECARGA PARA TESTAR", sum.fields.filter { it.status == FieldStatus.WAITING })
            section("CAMPOS NA TELA SEM SINAL VHAL MAPEADO", sum.fields.filter { it.expectation == FieldExpectation.UNMAPPED })
            section("FUNCIONANDO", sum.fields.filter { it.status == FieldStatus.OK })
        }
    }

    private fun saveLocked() {
        val target = file ?: return
        runCatching {
            val root = JSONObject().apply {
                put("totalSamples", totalSamples)
                val map = JSONObject()
                stateMap.forEach { (id, m) ->
                    map.put(id, JSONObject().apply {
                        if (m.lastValue != null) put("lastValue", m.lastValue)
                        put("seenCount", m.seenCount)
                        put("changedCount", m.changedCount)
                        put("lastSeenMs", m.lastSeenMs)
                    })
                }
                put("state", map)
            }
            target.writeText(root.toString())
        }.onFailure { Log.w(TAG, "Erro ao salvar field_tracker.json", it) }
    }

    private fun load() {
        val target = file ?: return
        if (!target.exists()) return
        val root = JSONObject(target.readText())
        totalSamples = root.optLong("totalSamples", 0L)
        val map = root.optJSONObject("state") ?: return
        stateMap.forEach { (id, m) ->
            val obj = map.optJSONObject(id) ?: return@forEach
            m.lastValue = if (obj.has("lastValue") && !obj.isNull("lastValue")) obj.optString("lastValue") else null
            m.seenCount = obj.optLong("seenCount", 0L)
            m.changedCount = obj.optLong("changedCount", 0L)
            m.lastSeenMs = obj.optLong("lastSeenMs", 0L)
        }
    }
}
