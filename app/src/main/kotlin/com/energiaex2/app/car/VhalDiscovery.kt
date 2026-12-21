package com.energiaex2.app.car

import android.car.Car
import android.car.hardware.CarPropertyConfig
import android.car.hardware.property.CarPropertyManager
import android.content.Context
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.util.Log
import com.energiaex2.app.BuildConfig
import com.energiaex2.app.data.DiagLogger
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Scanner de descoberta de sinais do VHAL e serviços do carro (somente leitura).
 *
 * Objetivo:
 * 1) No boot (e sob demanda), inventaria TODAS as propriedades do CarPropertyManager +
 *    uma lista curada de sinais Geely/ECARX (tensão/corrente do pack, torque/potência
 *    do motor, pedal, regeneração, fluxo de energia, recarga, TPMS, temperaturas, V2L).
 * 2) Em segundo plano, monitora mudanças de valor com controle anti-ruído:
 *    só grava quando um sinal muda de verdade, junto com contexto (velocidade, marcha,
 *    SOC, estado de recarga), permitindo descobrir quais IDs correspondem a cada função.
 */
object VhalDiscovery {
    private const val TAG = "VhalDiscovery"
    private val errHandler = CoroutineExceptionHandler { _, t ->
        Log.e(TAG, "Erro não tratado no VhalDiscovery", t)
        DiagLogger.logErrorOnce("vhal_discovery_err", "${t.javaClass.simpleName}: ${t.message}")
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + errHandler)
    private var job: Job? = null
    private lateinit var app: Context

    private var car: Car? = null
    private var pm: CarPropertyManager? = null

    private data class PropTarget(val id: Int, val area: Int, val name: String?)

    private var allTargets: List<PropTarget> = emptyList()
    private val lastValues = HashMap<Long, String>()
    private val changedPropIds = HashSet<Int>()
    private val changeTimestamps = HashMap<Long, ArrayDeque<Long>>()
    private val lastLoggedAt = HashMap<Long, Long>()
    private var sweepCursor = 0

    // Propriedades Geely / ECARX de alto interesse (catálogo IHU629G)
    val KNOWN_PROPS: Map<Int, String> = linkedMapOf(
        // Bateria / SOC / Autonomia
        0x2140A6ED to "ED_EV_BATTERY_PERCENTAGE",
        0x11600309 to "EV_BATTERY_LEVEL",
        0x11400308 to "RANGE_REMAINING",
        0x1160030C to "EV_BATTERY_INSTANTANEOUS_CHARGE_RATE",
        0x1160030D to "EV_CURRENT_BATTERY_CAPACITY",
        0x11600106 to "INFO_EV_BATTERY_CAPACITY",
        0x2140A868 to "BMSH_BAT_SOH",
        0x2140A82B to "BMSH_BAT_SOE",
        0x2140A836 to "BMSH_BAT_CURRENT",
        0x2140A837 to "BMSH_PACK_VOLT",
        0x2140B014 to "BMSH_BUS_VOLT",
        0x2140A166 to "BATTERY_CURR",

        // Condução / Motor / Potência / Pedal / Fluxo de energia
        0x11600207 to "PERF_VEHICLE_SPEED",
        0x11600204 to "PERF_ODOMETER_FLOAT",
        0x11400204 to "PERF_ODOMETER_INT",
        0x11400400 to "GEAR_SELECTION",
        0x11400401 to "CURRENT_GEAR",
        0x21402006 to "DRIVE_POWER_OUT_PUT",
        0x2140B013 to "VCU_AC_VCU_POWER_ACTUAL",
        0x2140B015 to "GCU_ACT_INPUT_VOLT",
        0x2140B016 to "GCU_ACT_INPUT_CURRENT",
        0x2140A856 to "IPU_MOTOR_TQ",
        0x2140A857 to "IPU_MOTOR_SPD",
        0x2140A85A to "VCU_ACC_PEDAL_POSITION",
        0x2140A6AA to "IPK_AVERAGE_POWER_CONSUMPTION",
        0x2160A6E9 to "ED_DRIVING_ENERGY_FLOW_RUNTIME",
        0x24804100 to "TRIP_ED_DRIVING_ENERGY_FLOW_DIRECT",
        0x216074E9 to "TRIP_ED_DRIVING_ENERGY_FLOW_VENDOR",
        0x21407173 to "HYBRID_POWER_FLOW",
        0x2140A6CE to "EVDT_MODE",

        // Recarga / Plugue / Limite / V2L
        557871998 to "CHARGING_DISCHARGING_STATE",
        557871753 to "CHARGING_PLUG_STATE",
        606098432 to "BATTERY_CHARGING_CURRENT_POWER",
        606105856 to "DC_CHARGING_POWER",
        605291008 to "CHARGING_WORK_CURRENT",
        605290752 to "CHARGING_WORK_VOLTAGE",
        605291264 to "CHARGING_ESTIMATED_TIME",
        606098688 to "CHARGING_WORK_TIME",
        0x2140A6E2 to "CHARGING_CAP",
        0x2140A6D8 to "CHARGING_ALTERNATING_CURRENT_VAL",
        0x2140A6D9 to "CHARGING_ALTERNATING_CURRENT_MAX",
        0x2140A6DA to "CHARGING_ALTERNATING_CURRENT_MIN",
        0x2140A6B3 to "CHARGING_ALTERNATING_CURRENT_PWR",
        0x2140A6B4 to "CHARGING_DIRECT_CURRENT_PWR",
        0x2160B056 to "DCHA_CHARGE_ACDC_VOLT",
        0x2160B055 to "DCHA_CHARGE_ACDC_CURRENT",
        0x2140A143 to "CHARGE_CONNECTOR_STS",
        0x2140A6DC to "DISCHARGING_SOC_SET",
        0x2140A6BB to "DISCHARGING_CURRENT_PWR",

        // Ambiente / Conforto / ADAS
        0x2140A377 to "AC_AMBIENT_TEMP",
        0x11600703 to "ENV_OUTSIDE_TEMPERATURE",
        0x2140B092 to "CRUISE_SWITCH_STATUS",
        0x2140400E to "ADAS_ACC_CRUISE_MODE",
        0x21404018 to "ADAS_ACC_SPEED_VALUE",
    )

    private val ECARX_LOGICAL_PROBES = listOf(
        606100480 to "LOGICAL_CHARGE_STATE",
        605225472 to "LOGICAL_PLUG_STATE",
        606098432 to "LOGICAL_AC_POWER",
        606105856 to "LOGICAL_DC_POWER",
        605291008 to "LOGICAL_WORK_CURRENT",
        605290752 to "LOGICAL_WORK_VOLTAGE",
        605291264 to "LOGICAL_ESTIMATED_TIME",
    )

    /** Apenas guarda o contexto sem abrir conexão VHAL no boot (varredura roda sob demanda). */
    fun bind(context: Context) {
        app = context.applicationContext
    }

    @Synchronized
    fun start(context: Context) {
        if (job != null) return
        app = context.applicationContext
        job = scope.launch {
            delay(10_000) // espera UI e CarRepository estabilizarem antes de sondar o VHAL
            runCatching { runFullInventory(trigger = "boot", readAllProperties = false) }
                .onFailure { t ->
                    Log.e(TAG, "runFullInventory(boot) falhou", t)
                    DiagLogger.logErrorOnce("vhal_inv_boot", "${t.javaClass.simpleName}: ${t.message}")
                }
            while (isActive) {
                val st = CarRepository.state.value
                val active = st.isDriving || st.isCharging || st.plugged
                delay(if (active) 10_000L else 60_000L)
                if (!BuildConfig.DEMO) {
                    runCatching { scanChanges(st) }
                        .onFailure { t ->
                            DiagLogger.logErrorOnce("vhal_scan_err", "${t.javaClass.simpleName}: ${t.message}")
                        }
                }
            }
        }
    }

    /** Executa um inventário completo sob demanda (ex.: botão na tela oculta). */
    fun scanNow(onDone: ((Int, Int) -> Unit)? = null) {
        scope.launch {
            val (total, readable) = runCatching {
                runFullInventory(trigger = "manual", readAllProperties = true)
            }.getOrElse { t ->
                Log.e(TAG, "runFullInventory(manual) falhou", t)
                DiagLogger.logErrorOnce("vhal_inv_manual", "${t.javaClass.simpleName}: ${t.message}")
                0 to 0
            }
            onDone?.invoke(total, readable)
        }
    }

    private fun runFullInventory(trigger: String, readAllProperties: Boolean): Pair<Int, Int> {
        val env = probeEnvironment()
        DiagLogger.writeDeviceMeta(env)

        if (BuildConfig.DEMO) {
            val lines = listOf(
                JSONObject().apply {
                    put("note", "DEMO build (emulador) - sem VHAL real")
                    put("trigger", trigger)
                    put("knownPropsCount", KNOWN_PROPS.size)
                }.toString()
            )
            DiagLogger.writeInventory(lines, KNOWN_PROPS.size)
            DiagLogger.logDiscovery("inventory_demo", JSONObject().put("trigger", trigger))
            return KNOWN_PROPS.size to 0
        }

        val m = manager()
        if (m == null) {
            DiagLogger.logErrorOnce("vhal_discovery_no_mgr", "CarPropertyManager indisponível no VhalDiscovery")
            return 0 to 0
        }

        val lines = ArrayList<String>(2048)
        val targets = ArrayList<PropTarget>(2048)
        val seenIds = HashSet<Int>()
        var readableCount = 0

        // 1) Lista oficial do CarPropertyManager.getPropertyList()
        val configs: List<CarPropertyConfig<*>> = runCatching { m.propertyList }.getOrElse { t ->
            DiagLogger.logErrorOnce("vhal_prop_list", "${t.javaClass.simpleName}: ${t.message}")
            emptyList()
        }

        for (cfg in configs) {
            runCatching {
                val id = cfg.propertyId
                seenIds.add(id)
                val areas = runCatching { cfg.areaIds.toList() }.getOrElse { listOf(0) }.ifEmpty { listOf(0) }
                val area = areas.first()
                val canRead = (cfg.access and CarPropertyConfig.VEHICLE_PROPERTY_ACCESS_READ) != 0
                val name = KNOWN_PROPS[id]
                // No boot lê só os sinais conhecidos para não sobrecarregar o VHAL; varredura manual lê todos.
                val shouldReadNow = canRead && (readAllProperties || name != null)
                val readRes = if (shouldReadNow) readRaw(m, id, area) else null
                if (readRes != null) {
                    readableCount++
                    targets.add(PropTarget(id, area, name))
                    lastValues[keyOf(id, area)] = readRes.first
                } else if (canRead && !readAllProperties) {
                    targets.add(PropTarget(id, area, name))
                }
                lines.add(JSONObject().apply {
                    put("id", id)
                    put("hex", hex(id))
                    if (name != null) put("name", name)
                    put("type", runCatching { cfg.propertyType?.simpleName }.getOrNull() ?: "?")
                    put("access", cfg.access)
                    put("changeMode", cfg.changeMode)
                    put("areas", JSONArray(areas))
                    if (readRes != null) {
                        put("val", readRes.first)
                        put("tsNs", readRes.second)
                    }
                }.toString())
            }
        }

        // 2) Sondagem extra de propriedades conhecidas que não apareceram em getPropertyList()
        for ((id, name) in KNOWN_PROPS) {
            if (id in seenIds) continue
            val readRes = readRaw(m, id, 0)
            if (readRes != null) {
                readableCount++
                targets.add(PropTarget(id, 0, name))
                lastValues[keyOf(id, 0)] = readRes.first
                lines.add(JSONObject().apply {
                    put("id", id)
                    put("hex", hex(id))
                    put("name", name)
                    put("extraProbe", true)
                    put("val", readRes.first)
                    put("tsNs", readRes.second)
                }.toString())
            }
        }

        // 3) Sondagem do wrapper ECARX para IDs lógicos
        val ecarxReport = probeEcarxWrapper(m)
        lines.add(JSONObject().apply {
            put("ecarxWrapperProbe", ecarxReport)
        }.toString())

        allTargets = targets
        DiagLogger.writeInventory(lines, configs.size.coerceAtLeast(targets.size))
        DiagLogger.logDiscovery("inventory_done", JSONObject().apply {
            put("trigger", trigger)
            put("configs", configs.size)
            put("readable", readableCount)
            put("ecarxOk", ecarxReport.optBoolean("wrapperAvailable", false))
            put("roadcastSocket", env.optBoolean("roadcastSocket", false))
            put("adbLocal5555", env.optBoolean("adbLocal5555", false))
        })
        return configs.size to readableCount
    }

    private fun scanChanges(carState: CarState) {
        val m = manager() ?: return
        val now = System.currentTimeMillis()
        val batch = ArrayList<PropTarget>(220)

        // Sempre monitora as propriedades conhecidas de alto interesse
        for (t in allTargets) {
            if (t.name != null) batch.add(t)
        }
        // E varre em fatias (150 por ciclo) o restante do VHAL para descobrir sinais novos!
        val unknown = allTargets.filter { it.name == null }
        if (unknown.isNotEmpty()) {
            val chunk = 150
            val start = sweepCursor % unknown.size
            for (i in 0 until minOf(chunk, unknown.size)) {
                batch.add(unknown[(start + i) % unknown.size])
            }
            sweepCursor = (start + chunk) % unknown.size
        }

        var changesThisCycle = 0
        for (t in batch) {
            val res = readRaw(m, t.id, t.area) ?: continue
            val k = keyOf(t.id, t.area)
            val prev = lastValues[k]
            if (prev == res.first) continue
            lastValues[k] = res.first

            // Controle anti-ruído: se muda demais (>20x em 10 min), limita a 1 amostra/60s
            val q = changeTimestamps.getOrPut(k) { ArrayDeque() }
            while (q.isNotEmpty() && now - q.first() > 600_000L) q.removeFirst()
            val noisy = q.size >= 20
            val lastLog = lastLoggedAt[k] ?: 0L
            if (noisy && now - lastLog < 60_000L) continue

            q.addLast(now)
            lastLoggedAt[k] = now
            changedPropIds.add(t.id)
            changesThisCycle++

            DiagLogger.logDiscovery("prop_change", JSONObject().apply {
                put("id", t.id)
                put("hex", hex(t.id))
                if (t.name != null) put("name", t.name)
                if (t.area != 0) put("area", t.area)
                put("prev", prev ?: JSONObject.NULL)
                put("val", res.first)
                if (noisy) put("throttled", true)
                // Contexto do carro no instante da mudança
                put("ctx", JSONObject().apply {
                    carState.speedKmh?.let { put("spd", it) }
                    carState.gear?.let { put("gear", it.toString()) }
                    carState.soc?.let { put("soc", it) }
                    put("chg", carState.charge.name)
                    put("plug", carState.plug.name)
                })
            })
        }

        if (changesThisCycle > 0) {
            DiagLogger.updateDiscoveryCounters(
                uniqueChanged = changedPropIds.size,
                lastScanMs = now,
            )
            DiagLogger.refreshStats()
        }
    }

    private fun readRaw(m: CarPropertyManager, id: Int, area: Int): Pair<String, Long>? {
        val pv = runCatching { m.getProperty<Any>(id, area) }.getOrNull()
        if (pv != null) {
            val v = formatValue(pv.value)
            val ts = runCatching { pv.timestamp }.getOrDefault(0L)
            return v to ts
        }
        val iv = runCatching { m.getIntProperty(id, area) }.getOrNull()
        if (iv != null) return iv.toString() to 0L
        val fv = runCatching { m.getFloatProperty(id, area) }.getOrNull()
        if (fv != null && fv.isFinite()) return fv.toString() to 0L
        return null
    }

    private fun formatValue(v: Any?): String = when (v) {
        null -> "null"
        is IntArray -> v.joinToString(",", "[", "]")
        is FloatArray -> v.joinToString(",", "[", "]")
        is ByteArray -> v.joinToString(",", "[", "]") { (it.toInt() and 0xFF).toString() }
        is Array<*> -> v.joinToString(",", "[", "]")
        else -> v.toString()
    }

    private fun probeEcarxWrapper(m: CarPropertyManager): JSONObject {
        val out = JSONObject()
        try {
            val carCls = Class.forName("com.ecarx.xui.adaptapi.car.Car")
            val wrapper = carCls.getMethod("createWrapper", Context::class.java).invoke(null, app)
            val iWrapper = Class.forName("com.ecarx.xui.adaptapi.car.IWrapper")
            val iface = Class.forName("com.ecarx.xui.adaptapi.car.IWrapper\$IPropertyId")
            val getWrapped = iWrapper.getMethod("getWrappedPropertyId", Integer.TYPE, Integer.TYPE)
            val getPid = iface.getMethod("getPropertyId")
            val getAdapt = iface.getMethod("getPropertyAdaptValue", Integer.TYPE)
            out.put("wrapperAvailable", wrapper != null)
            val arr = JSONArray()
            for ((logicalId, name) in ECARX_LOGICAL_PROBES) {
                val item = JSONObject().put("logicalId", logicalId).put("name", name)
                runCatching {
                    val idObj = getWrapped.invoke(wrapper, 2, logicalId)
                    val pid = idObj?.let { getPid.invoke(it) as? Int }
                    item.put("resolvedPid", pid ?: JSONObject.NULL)
                    if (pid != null && pid != 0) {
                        item.put("resolvedHex", hex(pid))
                        val rawInt = runCatching { m.getIntProperty(pid, 0) }.getOrNull()
                        val rawFloat = runCatching { m.getFloatProperty(pid, 0) }.getOrNull()
                        if (rawInt != null) {
                            item.put("rawInt", rawInt)
                            val adapted = runCatching { getAdapt.invoke(idObj, rawInt) as? Int }.getOrNull()
                            item.put("adaptedInt", adapted ?: JSONObject.NULL)
                        }
                        if (rawFloat != null && rawFloat.isFinite()) item.put("rawFloat", rawFloat)
                    }
                }.onFailure { t ->
                    item.put("err", "${t.javaClass.simpleName}: ${t.message}")
                }
                arr.put(item)
            }
            out.put("probes", arr)
        } catch (t: Throwable) {
            out.put("wrapperAvailable", false)
            out.put("error", "${t.javaClass.simpleName}: ${t.message}")
        }
        return out
    }

    /** Checagem somente leitura de recursos do ambiente (socket @roadcast e adbd local). */
    private fun probeEnvironment(): JSONObject = JSONObject().apply {
        val roadcastOk = runCatching {
            LocalSocket().use { s ->
                s.connect(LocalSocketAddress("roadcast", LocalSocketAddress.Namespace.ABSTRACT))
                true
            }
        }.getOrDefault(false)
        val adbOk = runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", 5555), 300)
                true
            }
        }.getOrDefault(false)
        put("roadcastSocket", roadcastOk)
        put("adbLocal5555", adbOk)
    }

    private fun manager(): CarPropertyManager? {
        pm?.let { return it }
        return runCatching {
            val c = car ?: Car.createCar(app).also { car = it }
            (c.getCarManager(Car.PROPERTY_SERVICE) as? CarPropertyManager).also { pm = it }
        }.getOrNull()
    }

    private fun keyOf(id: Int, area: Int): Long = (id.toLong() shl 32) or (area.toLong() and 0xFFFFFFFFL)
    private fun hex(id: Int): String = "0x" + Integer.toHexString(id).uppercase()
}
