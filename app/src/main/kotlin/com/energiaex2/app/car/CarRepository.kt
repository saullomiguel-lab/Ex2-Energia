package com.energiaex2.app.car

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.energiaex2.app.BuildConfig
import com.energiaex2.app.car.VehicleProps as P
import com.energiaex2.app.data.Db
import com.energiaex2.app.data.DiagLogger
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.sin
import kotlin.random.Random

/** Janela dos gráficos ao vivo: últimos 30 s, só na memória. */
data class LiveBuffers(
    val speed: List<Float> = emptyList(),
    val motorPower: List<Float> = emptyList(),
    val chargePower: List<Float> = emptyList(),
    val chargeCurrent: List<Float> = emptyList(),
    val soc: List<Float> = emptyList(),
)

/**
 * Estado persistido e de sessão do controle automático de recarga (limite de carga + calibração LFP a 100%).
 * No EX2 o VHAL nativo CHARGING_CAP retorna 0, então o app acompanha o SOC durante a recarga e envia
 * parada (AC e DC) ao atingir o limite configurado.
 */
data class ChargeControlState(
    val limitPct: Int = 100,
    val fullPeriodicEnabled: Boolean = false,
    val fullPeriodicDays: Int = 14,
    val lastFullMs: Long = 0L,
    /** true quando a recarga atual está indo até 100% pela calibração periódica. */
    val fullChargeThisSession: Boolean = false,
    /** true quando o app já enviou parada automática ao atingir o limite nesta recarga. */
    val stopSentThisSession: Boolean = false,
    /**
     * Quando não-nulo, o limite configurado (ex: 80%) foi atingido e aguarda o motorista
     * escolher entre "Manter XX%" ou "Voltar para 100%". Persistido no banco para funcionar
     * mesmo quando o carro estava desligado carregando.
     */
    val pendingLimitConfirmPct: Int? = null,
    val pendingLimitHitMs: Long = 0L,
    /** Aviso transitório exibido quando o limite voltou automaticamente para 100%. */
    val autoResetNoticePct: Int? = null,
) {
    /** Limite efetivo para exibição e cálculos de projeção (carro ou configurado no app). */
    fun effectiveLimitPct(car: CarState): Int =
        car.chargeLimitPct ?: if (fullChargeThisSession) 100 else limitPct
}

enum class DemoScenario(val label: String) { CHARGING("Carregando"), DRIVING("Dirigindo"), PARKED("Estacionado") }

/**
 * Lê o carro uma vez por segundo, publica [state] e executa comandos de recarga, V2L e supereconômico.
 * Na variante "emu" (emulador) não existe VHAL: usa uma simulação, sempre marcada
 * como [Source.DEMO] para a tela avisar. A variante "car" nunca simula.
 */
object CarRepository {
    private const val TAG = "CarRepository"
    private const val KEY_CHARGE_LIMIT = "charge_limit_pct"
    private const val KEY_CHARGE_FULL = "charge_full_enabled"
    private const val KEY_CHARGE_FULL_DAYS = "charge_full_days"
    private const val KEY_CHARGE_LAST_FULL_MS = "charge_last_full_ms"
    private const val KEY_CHARGE_PENDING_PCT = "charge_limit_pending_pct"
    private const val KEY_CHARGE_PENDING_MS = "charge_limit_pending_ms"
    private const val KEY_DASH_AUTORESTORE = "dash_autorestore"
    private const val KEY_PREF_DRIVE = "dash_pref_drive"
    private const val KEY_PREF_REGEN = "dash_pref_regen"
    private const val KEY_PREF_AUTOHOLD = "dash_pref_autohold"
    private const val KEY_PREF_AEB = "dash_pref_aeb"
    private const val KEY_PREF_ESC = "dash_pref_esc"
    private const val KEY_PREF_WIRELESS = "dash_pref_wireless"
    private const val WRITE_COOLDOWN_MS = 3_000L
    private const val DRIVE_REGEN_COOLDOWN_MS = 1_250L
    private const val DAY_MS = 86_400_000L

    private val VALID_LIMITS = setOf(80, 85, 90, 95, 100)
    private val VALID_FULL_DAYS = setOf(7, 14, 30)
    private val VALID_V2L_PCTS = setOf(20, 30, 40, 50)

    private val _state = MutableStateFlow(CarState())
    val state: StateFlow<CarState> = _state
    private val _live = MutableStateFlow(LiveBuffers())
    val live: StateFlow<LiveBuffers> = _live
    private val _chargeControl = MutableStateFlow(ChargeControlState())
    val chargeControl: StateFlow<ChargeControlState> = _chargeControl
    val demoScenario = MutableStateFlow(DemoScenario.CHARGING)

    private val listeners = mutableListOf<(CarState) -> Unit>()
    private var job: Job? = null
    private var passiveRefreshJob: Job? = null
    private var appCtx: Context? = null
    private lateinit var reader: CarReader
    private var db: Db? = null
    private val errHandler = CoroutineExceptionHandler { _, t ->
        Log.e(TAG, "Erro não tratado no CarRepository", t)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + errHandler)

    // Cooldown otimista por campo escrito (3 s) para o polling de 1 Hz não sobrescrever antes da ECU atualizar.
    // É limpo imediatamente assim que o carro confirmar o valor ou disparar mudança passiva externa.
    private val overrideLock = Any()
    private var ovV2lSwitch: Pair<Boolean, Long>? = null
    private var ovV2lProtect: Pair<Int, Long>? = null
    private var ovSuperSaving: Pair<Boolean, Long>? = null
    private var ovDriveMode: Pair<Int, Long>? = null
    private var ovRegen: Pair<Int, Long>? = null
    private var ovEvdtMode: Pair<Int, Long>? = null
    private var ovAcOn: Pair<Boolean, Long>? = null
    private var ovAcCompOn: Pair<Boolean, Long>? = null
    private var ovHvacTempC: Pair<Float, Long>? = null
    private var ovHvacTemp: Pair<Int, Long>? = null
    private var ovHvacFan: Pair<Int, Long>? = null
    private var ovHvacDir: Pair<Int, Long>? = null
    private var ovHvacDefFront: Pair<Boolean, Long>? = null
    private var ovHvacDefRear: Pair<Boolean, Long>? = null
    private var ovHvacRecirc: Pair<Boolean, Long>? = null
    private var ovHvacMaxCool: Pair<Boolean, Long>? = null
    private var ovHvacQuickHeat: Pair<Boolean, Long>? = null
    private var ovAeb: Pair<Boolean, Long>? = null
    private var ovHdc: Pair<Boolean, Long>? = null
    private var ovEsc: Pair<Boolean, Long>? = null
    private var ovAutoHold: Pair<Boolean, Long>? = null
    private var ovWireless: Pair<Boolean, Long>? = null
    private var ovFrunkOpen: Pair<Boolean, Long>? = null
    private var ovTrunkOpen: Pair<Boolean, Long>? = null
    private var ovWindowOpen: Pair<Boolean, Long>? = null

    /** Remove o import não utilizado de savedBeforeQuick (a ECU gerencia/restaura Refrig. Rápida e Aquec. Rápido nativamente). */
    @Volatile private var lastDriveWriteMs: Long = 0L
    private var regenRetryJob: Job? = null
    private var autoRestoreJob: Job? = null
    private var lastIgnitionState: Int? = null
    private var autoRestoreDoneForBoot = false

    // Estado da sessão de recarga atual para corte automático no limite configurado.
    @Volatile private var sessionAllowFull: Boolean? = null
    @Volatile private var sessionStopSent: Boolean = false
    private var lastFullSavedMs: Long = 0L

    fun addListener(l: (CarState) -> Unit) = synchronized(listeners) { listeners += l }

    @Synchronized
    fun start(context: Context) {
        if (job != null) return
        val app = context.applicationContext
        appCtx = app
        reader = CarReader(app)
        db = runCatching { Db.get(app) }.getOrNull()
        loadChargeControlFromDb()
        if (!BuildConfig.DEMO) RoadcastManager.start(app)
        job = scope.launch {
            var t = 0
            while (isActive) {
                if (!BuildConfig.DEMO) {
                    runCatching { reader.registerPassiveListener(::onPassiveVhalChange) }
                }
                val raw = if (BuildConfig.DEMO) demo(t++) else runCatching { reader.read() }.getOrElse { CarState(Source.NONE) }
                publishSample(raw)
                delay(1000)
            }
        }
    }

    private fun publishSample(raw: CarState) {
        val s = applyOptimisticOverrides(raw)
        // Zera timeMs no StateFlow da UI para o StateFlow deduplicar por equals():
        // se nenhum valor real do carro mudou, ZERO recomposições disparam na tela!
        // Listeners internos (Recorder, FieldTracker) continuam recebendo o timeMs real.
        _state.value = s.copy(timeMs = 0L)
        pushLive(s)
        evaluateChargeControl(s)
        evaluateAutoRestore(s)
        synchronized(listeners) { listeners.toList() }.forEach { runCatching { it(s) } }
    }

    /**
     * Chamado pelo callback passivo do VHAL quando o carro muda algum parâmetro externamente
     * (volante, painel rápido, app nativo de clima ou modos de condução).
     */
    private fun onPassiveVhalChange(propId: Int) {
        val now = SystemClock.uptimeMillis()
        // Se a mudança veio de fora (não foi um eco nos últimos 450 ms de escrita nossa), limpa o override.
        synchronized(overrideLock) {
            fun clearIfExternal(cur: Pair<*, Long>?): Boolean = cur != null && (now - cur.second) > 450L
            when (propId) {
                P.PHEV_DRV_MODE, P.PHEV_DRV_MODE_SET, P.AP_DRIVE_MODE_SET_STATUS ->
                    if (clearIfExternal(ovDriveMode)) ovDriveMode = null
                P.ENERGY_REGEN_LEVEL, P.REGENCY_LEVEL ->
                    if (clearIfExternal(ovRegen)) ovRegen = null
                P.EVDT_MODE ->
                    if (clearIfExternal(ovEvdtMode)) ovEvdtMode = null
                P.HVAC_POWER_ON_AOSP, P.AC_POWER ->
                    if (clearIfExternal(ovAcOn)) ovAcOn = null
                P.HVAC_AC_ON_AOSP, P.HVAC_AC_ON, P.ACON ->
                    if (clearIfExternal(ovAcCompOn)) ovAcCompOn = null
                P.HVAC_FAN_SPEED_AOSP, P.HVAC_FAN_SPEED_ADJUST ->
                    if (clearIfExternal(ovHvacFan)) ovHvacFan = null
                P.HVAC_FAN_DIRECTION_AOSP, P.HVAC_FAN_DIRECTION ->
                    if (clearIfExternal(ovHvacDir)) ovHvacDir = null
                P.HVAC_TEMPERATURE_SET_AOSP, P.HVAC_TEMPERATURE_ADJUST -> {
                    if (clearIfExternal(ovHvacTempC)) ovHvacTempC = null
                    if (clearIfExternal(ovHvacTemp)) ovHvacTemp = null
                }
                P.HVAC_RECIRC_ON_AOSP, P.HVAC_RECIRC_ON ->
                    if (clearIfExternal(ovHvacRecirc)) ovHvacRecirc = null
                P.HVAC_MAX_DEFROST_ON ->
                    if (clearIfExternal(ovHvacDefFront)) ovHvacDefFront = null
                P.HVAC_ELECTRIC_DEFROSTER_ON_AOSP, P.HVAC_ELECTRIC_DEFROSTER_ON, P.HVAC_DEFROSTER -> {
                    if (clearIfExternal(ovHvacDefFront)) ovHvacDefFront = null
                    if (clearIfExternal(ovHvacDefRear)) ovHvacDefRear = null
                }
                P.HVAC_MAX_AC_ON_AOSP, P.HVAC_MAX_AC_ON ->
                    if (clearIfExternal(ovHvacMaxCool)) ovHvacMaxCool = null
                P.MAX_HEAT_KEY_STATE ->
                    if (clearIfExternal(ovHvacQuickHeat)) ovHvacQuickHeat = null
                else -> {
                    val rapidWarmPid = runCatching { reader.resolveLogicalPropertyId(P.LOGICAL_HVAC_RAPID_WARMING) }.getOrNull()
                    if (rapidWarmPid != null && propId == rapidWarmPid) {
                        if (clearIfExternal(ovHvacQuickHeat)) ovHvacQuickHeat = null
                    }
                }
            }
        }
        if (BuildConfig.DEMO || !::reader.isInitialized) return
        passiveRefreshJob?.cancel()
        passiveRefreshJob = scope.launch {
            delay(60L)
            val raw = runCatching { reader.read() }.getOrNull() ?: return@launch
            publishSample(raw)
        }
    }

    // ---------- Controles de carregamento ----------

    fun setChargeLimit(pct: Int) {
        val clean = if (pct in VALID_LIMITS) pct else 100
        val cur = _chargeControl.value
        if (cur.limitPct == clean && cur.pendingLimitConfirmPct == null) return
        val updated = cur.copy(
            limitPct = clean,
            fullChargeThisSession = if (clean >= 100) false else cur.fullChargeThisSession,
            stopSentThisSession = if (clean > (_state.value.soc?.toInt() ?: 0)) false else cur.stopSentThisSession,
            pendingLimitConfirmPct = null,
            pendingLimitHitMs = 0L,
            autoResetNoticePct = null,
        )
        if (clean >= 100) sessionAllowFull = false
        if (clean > (_state.value.soc?.toInt() ?: 0)) sessionStopSent = false
        _chargeControl.value = updated
        persistSetting(KEY_CHARGE_LIMIT, clean.toString())
        persistSetting(KEY_CHARGE_PENDING_PCT, "")
        persistSetting(KEY_CHARGE_PENDING_MS, "0")
        DiagLogger.logEvent("CAR_CTRL", "charge_limit_set", JSONObject().put("limitPct", clean))
    }

    /** Motorista confirmou no popup que deseja MANTER o limite atual (ex: 80%) para as próximas recargas. */
    fun confirmKeepChargeLimit() {
        val cur = _chargeControl.value
        val pct = cur.pendingLimitConfirmPct ?: cur.limitPct
        _chargeControl.value = cur.copy(
            pendingLimitConfirmPct = null,
            pendingLimitHitMs = 0L,
            autoResetNoticePct = null,
        )
        persistSetting(KEY_CHARGE_PENDING_PCT, "")
        persistSetting(KEY_CHARGE_PENDING_MS, "0")
        DiagLogger.logEvent("CAR_CTRL", "charge_limit_kept_confirmed", JSONObject().put("limitPct", pct))
    }

    /** Motorista escolheu voltar para 100% ou o popup expirou/nova carga iniciou sem resposta. */
    fun resetChargeLimitTo100(auto: Boolean = false) {
        val cur = _chargeControl.value
        val oldPct = cur.pendingLimitConfirmPct ?: cur.limitPct
        sessionAllowFull = false
        sessionStopSent = false
        _chargeControl.value = cur.copy(
            limitPct = 100,
            fullChargeThisSession = false,
            stopSentThisSession = false,
            pendingLimitConfirmPct = null,
            pendingLimitHitMs = 0L,
            autoResetNoticePct = if (auto && oldPct < 100) oldPct else null,
        )
        persistSetting(KEY_CHARGE_LIMIT, "100")
        persistSetting(KEY_CHARGE_PENDING_PCT, "")
        persistSetting(KEY_CHARGE_PENDING_MS, "0")
        DiagLogger.logEvent(
            "CAR_CTRL",
            if (auto) "charge_limit_auto_reset_100" else "charge_limit_reset_100",
            JSONObject().put("previousLimitPct", oldPct),
        )
    }

    fun clearAutoResetNotice() {
        val cur = _chargeControl.value
        if (cur.autoResetNoticePct != null) {
            _chargeControl.value = cur.copy(autoResetNoticePct = null)
        }
    }

    fun setChargeFullPeriodic(enabled: Boolean) {
        val cur = _chargeControl.value
        if (cur.fullPeriodicEnabled == enabled) return
        _chargeControl.value = cur.copy(
            fullPeriodicEnabled = enabled,
            fullChargeThisSession = if (!enabled) false else cur.fullChargeThisSession,
        )
        if (!enabled) sessionAllowFull = false
        persistSetting(KEY_CHARGE_FULL, if (enabled) "1" else "0")
        DiagLogger.logEvent("CAR_CTRL", "charge_full_periodic_set", JSONObject().put("enabled", enabled))
    }

    fun setChargeFullDays(days: Int) {
        val clean = if (days in VALID_FULL_DAYS) days else 14
        val cur = _chargeControl.value
        if (cur.fullPeriodicDays == clean) return
        _chargeControl.value = cur.copy(fullPeriodicDays = clean)
        persistSetting(KEY_CHARGE_FULL_DAYS, clean.toString())
        DiagLogger.logEvent("CAR_CTRL", "charge_full_days_set", JSONObject().put("days", clean))
    }

    /** Para a recarga em andamento (envia STOP para AC e DC no VHAL). */
    fun stopCharging(reason: String = "manual") {
        if (BuildConfig.DEMO) {
            dChargeStopped = true
            _state.value = _state.value.copy(charge = Charge.ENDED, chargePowerKw = null, chargeCurrentA = null)
            return
        }
        if (!::reader.isInitialized) return
        scope.launch {
            sendStopChargingVhal(reason)
        }
    }

    /** Liga ou desliga o Modo Supereconômico (ECO, ar desligado, máx. 90 km/h). */
    fun setSuperSaving(on: Boolean) {
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) { ovSuperSaving = on to now }
        _state.value = _state.value.copy(superSavingOn = on)
        if (BuildConfig.DEMO) {
            dSuperSaving = on
            return
        }
        if (!::reader.isInitialized) return
        scope.launch {
            reader.writeInt(
                P.SUPER_ENERGY_SAVING_MODE_SWT,
                if (on) P.SUPER_SAVING_ON else P.SUPER_SAVING_OFF,
                tag = "super_saving",
            )
        }
    }

    // ---------- Controles de Saída de Energia (V2L) ----------

    /** Inicia (1) ou para (2) a saída de energia V2L. */
    fun setV2lEnabled(on: Boolean) {
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) { ovV2lSwitch = on to now }
        _state.value = _state.value.copy(v2lSwitchOn = on)
        if (BuildConfig.DEMO) {
            dV2lOn = on
            return
        }
        if (!::reader.isInitialized) return
        scope.launch {
            reader.writeInt(
                P.DISCHARGING_SWITCH_V2L,
                if (on) P.V2L_CMD_START else P.V2L_CMD_STOP,
                tag = if (on) "v2l_start" else "v2l_stop",
            )
        }
    }

    /** Define a proteção de carga da bateria no V2L (20%, 30%, 40% ou 50%). */
    fun setV2lProtectPct(pct: Int) {
        val clean = if (pct in VALID_V2L_PCTS) pct else 20
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) { ovV2lProtect = clean to now }
        _state.value = _state.value.copy(v2lProtectPct = clean)
        if (BuildConfig.DEMO) {
            dV2lProtect = clean
            return
        }
        if (!::reader.isInitialized) return
        scope.launch {
            reader.writeInt(P.DISCHARGING_SOC_SET, clean, tag = "v2l_protect")
        }
    }

    // ---------- Controles do Dash (Condução, Clima, Portas, Atalhos) ----------

    /** Modo de condução: 2=Eco, 1=Conforto, 3=Sport. */
    fun setDriveMode(mode: Int, savePref: Boolean = true) {
        if (mode !in 1..3) return
        val now = SystemClock.uptimeMillis()
        lastDriveWriteMs = now
        synchronized(overrideLock) { ovDriveMode = mode to now }
        _state.value = _state.value.copy(driveModeSet = mode)
        if (savePref) persistSetting(KEY_PREF_DRIVE, mode.toString())
        if (BuildConfig.DEMO) { dDriveMode = mode; return }
        if (!::reader.isInitialized) return
        scope.launch { reader.writeInt(P.PHEV_DRV_MODE_SET, mode, tag = "drive_mode") }
    }

    /** Regeneração: 1=Baixa, 2=Média, 3=Alta. Respeita cooldown de 1,25 s após troca de modo de condução. */
    fun setRegenLevel(level: Int, savePref: Boolean = true) {
        if (level !in 1..3) return
        val now = SystemClock.uptimeMillis()
        val label = when (level) { 1 -> "Baixa"; 2 -> "Média"; else -> "Alta" }
        synchronized(overrideLock) { ovRegen = level to now }
        _state.value = _state.value.copy(regenLevelInt = level, regenLevel = label)
        if (savePref) persistSetting(KEY_PREF_REGEN, level.toString())
        if (BuildConfig.DEMO) { dRegen = level; return }
        if (!::reader.isInitialized) return
        regenRetryJob?.cancel()
        regenRetryJob = scope.launch {
            val wait = DRIVE_REGEN_COOLDOWN_MS - (SystemClock.uptimeMillis() - lastDriveWriteMs)
            if (wait > 0L) delay(wait)
            reader.writeInt(P.ENERGY_REGEN_LEVEL, level, tag = "regen_level")
        }
    }

    /** Modo de autonomia do painel: true = Dinâmico (2), false = Padrão (1). */
    fun setRangeModeDynamic(dynamic: Boolean) {
        val raw = if (dynamic) P.EVDT_CMD_DYNAMIC else P.EVDT_CMD_STANDARD
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) { ovEvdtMode = raw to now }
        _state.value = _state.value.copy(driveModeRaw = raw)
        if (BuildConfig.DEMO) { dEvdtMode = raw; return }
        if (!::reader.isInitialized) return
        scope.launch { reader.writeInt(P.EVDT_MODE, raw, tag = "evdt_mode") }
    }

    /** Liga/desliga o ar-condicionado completo (exatamente igual ao botão Power do app de clima do carro). */
    fun setAcPower(on: Boolean) {
        val cur = _state.value
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) {
            ovAcOn = on to now
            if (!on) {
                ovHvacFan = 0 to now
                ovHvacMaxCool = false to now
                ovHvacQuickHeat = false to now
            }
        }
        _state.value = cur.copy(
            acOn = on,
            hvacFanSpeed = if (!on) 0 else cur.hvacFanSpeed,
            hvacMaxCoolOn = if (!on) false else cur.hvacMaxCoolOn,
            hvacQuickHeatOn = if (!on) false else cur.hvacQuickHeatOn,
        )
        if (BuildConfig.DEMO) {
            dAcOn = on
            if (!on) { dHvacFan = 0; dHvacMaxCool = false; dHvacQuickHeat = false } else if (dHvacFan == 0) dHvacFan = 2
            return
        }
        if (!::reader.isInitialized) return
        scope.launch {
            val ok = reader.writeBool(P.HVAC_POWER_ON_AOSP, on, area = P.AREA_HVAC_POWER, tag = "hvac_power")
            if (!ok) {
                reader.writeInt(P.AC_POWER, if (on) 1 else 2, tag = "hvac_power_fb")
            }
        }
    }

    /** Liga/desliga o compressor A/C (exatamente igual ao botão "A/C" do app de clima do carro). */
    fun toggleHvacAcCompressor() {
        val cur = _state.value
        val next = !(cur.hvacAcCompressorOn ?: false)
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) {
            ovAcCompOn = next to now
            if (next) ovAcOn = true to now
        }
        _state.value = cur.copy(
            hvacAcCompressorOn = next,
            acOn = if (next) true else cur.acOn,
        )
        if (BuildConfig.DEMO) {
            dAcCompOn = next
            if (next) dAcOn = true
            return
        }
        if (!::reader.isInitialized) return
        scope.launch {
            val ok = reader.writeBool(P.HVAC_AC_ON_AOSP, next, area = P.AREA_HVAC_ALL, tag = "hvac_ac_comp")
            if (!ok) {
                reader.writeInt(P.HVAC_AC_ON, if (next) 1 else 2, tag = "hvac_ac_comp_fb")
            }
        }
    }

    /**
     * Define a temperatura do ar-condicionado em °C (17..32°C inteiros):
     * - Frio (Gelo): 17°C a 24°C (8 estágios: 17=mais frio .. 24=menos frio)
     * - Quente (Calor): 25°C a 32°C (8 estágios: 25=menos quente .. 32=mais quente)
     * Usa a propriedade oficial HVAC_TEMPERATURE_SET (358614275, float, área 1), igual ao app nativo.
     */
    fun setHvacTempC(tempC: Int) {
        val clean = tempC.coerceIn(17, 32)
        val raw = ((clean - 17) * 2).coerceIn(0, 30)
        val cur = _state.value
        val wasOff = cur.acOn != true
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) {
            ovHvacTempC = clean.toFloat() to now
            ovHvacTemp = raw to now
            ovAcOn = true to now
            ovHvacMaxCool = false to now
            ovHvacQuickHeat = false to now
        }
        _state.value = cur.copy(
            hvacTempC = clean.toFloat(),
            hvacTempRaw = raw,
            acOn = true,
            hvacMaxCoolOn = false,
            hvacQuickHeatOn = false,
        )
        if (BuildConfig.DEMO) { dHvacTempRaw = raw; dAcOn = true; dHvacMaxCool = false; dHvacQuickHeat = false; return }
        if (!::reader.isInitialized) return
        scope.launch {
            if (wasOff) {
                reader.writeBool(P.HVAC_POWER_ON_AOSP, true, area = P.AREA_HVAC_POWER, tag = "hvac_temp_wake_power")
            }
            val ok = reader.writeFloat(P.HVAC_TEMPERATURE_SET_AOSP, clean.toFloat(), area = P.AREA_HVAC_DRIVER, tag = "hvac_temp_c")
            if (!ok) {
                reader.writeInt(P.HVAC_TEMPERATURE_ADJUST, raw, area = P.AREA_HVAC_DRIVER, tag = "hvac_temp_raw")
            }
        }
    }

    /** Velocidade do ventilador (0..8), usando HVAC_FAN_SPEED (356517120, área 5) igual ao app nativo. */
    fun setHvacFanSpeed(speed: Int) {
        val clean = speed.coerceIn(0, 8)
        val cur = _state.value
        val wasOff = cur.acOn != true && (cur.hvacFanSpeed ?: 0) == 0
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) {
            ovHvacFan = clean to now
            ovAcOn = (clean > 0) to now
            ovHvacMaxCool = false to now
            ovHvacQuickHeat = false to now
        }
        _state.value = cur.copy(
            hvacFanSpeed = clean,
            acOn = clean > 0,
            hvacMaxCoolOn = false,
            hvacQuickHeatOn = false,
        )
        if (BuildConfig.DEMO) {
            dHvacFan = clean
            dAcOn = clean > 0
            dHvacMaxCool = false
            dHvacQuickHeat = false
            return
        }
        if (!::reader.isInitialized) return
        scope.launch {
            if (clean == 0) {
                val ok = reader.writeBool(P.HVAC_POWER_ON_AOSP, false, area = P.AREA_HVAC_POWER, tag = "hvac_fan0_power_off")
                if (!ok) reader.writeInt(P.HVAC_FAN_SPEED_ADJUST, 0, tag = "hvac_fan0_fb")
            } else if (wasOff && clean == 1) {
                // Igual ao app nativo: ao pressionar '+' com ar desligado, liga o ar (que restaura a velocidade).
                val ok = reader.writeBool(P.HVAC_POWER_ON_AOSP, true, area = P.AREA_HVAC_POWER, tag = "hvac_fan_wake_power")
                if (!ok) reader.writeInt(P.HVAC_FAN_SPEED_AOSP, clean, area = P.AREA_HVAC_FAN, tag = "hvac_fan")
            } else {
                val ok = reader.writeInt(P.HVAC_FAN_SPEED_AOSP, clean, area = P.AREA_HVAC_FAN, tag = "hvac_fan")
                if (!ok) reader.writeInt(P.HVAC_FAN_SPEED_ADJUST, clean, tag = "hvac_fan_fb")
            }
        }
    }

    /** Direção do vento no bitmask AOSP oficial: 1=Rosto, 2=Pés, 3=Rosto+Pés, 4=Para-brisa, 6=Pés+Para-brisa. */
    fun setHvacWindDir(dir: Int) {
        val clean = if (dir in setOf(1, 2, 3, 4, 6)) dir else 1
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) {
            ovHvacDir = clean to now
        }
        _state.value = _state.value.copy(hvacWindDir = clean)
        if (BuildConfig.DEMO) { dHvacDir = clean; return }
        if (!::reader.isInitialized) return
        scope.launch {
            val ok = reader.writeInt(P.HVAC_FAN_DIRECTION_AOSP, clean, area = P.AREA_HVAC_DRIVER, tag = "hvac_dir")
            if (!ok) {
                val vendor = when (clean) { 1 -> 0; 3 -> 1; 2 -> 2; 6 -> 3; else -> 4 }
                reader.writeInt(P.HVAC_FAN_DIRECTION, vendor, tag = "hvac_dir_fb")
            }
        }
    }

    /** Botão independente Rosto — mesma tabela de transições do app nativo de clima do carro. */
    fun toggleHvacBlowFace() {
        val cur = _state.value.hvacWindDir ?: 1
        val next = when (cur) {
            2 -> 3       // pés -> rosto+pés
            3 -> 2       // rosto+pés -> pés
            4 -> 1       // para-brisa -> rosto
            6 -> 3       // pés+para-brisa -> rosto+pés
            1 -> return  // já é somente rosto (não permite ficar sem saída)
            else -> 1
        }
        setHvacWindDir(next)
    }

    /** Botão independente Pés — mesma tabela de transições do app nativo de clima do carro. */
    fun toggleHvacBlowFeet() {
        val cur = _state.value.hvacWindDir ?: 1
        val next = when (cur) {
            1 -> 3       // rosto -> rosto+pés
            3 -> 1       // rosto+pés -> rosto
            4 -> 6       // para-brisa -> pés+para-brisa
            6 -> 4       // pés+para-brisa -> para-brisa
            2 -> return  // já é somente pés
            else -> 2
        }
        setHvacWindDir(next)
    }

    /** Botão independente Para-brisa — mesma tabela de transições do app nativo de clima do carro. */
    fun toggleHvacBlowWindow() {
        val cur = _state.value.hvacWindDir ?: 1
        val next = when (cur) {
            1 -> 4       // rosto -> para-brisa
            2 -> 6       // pés -> pés+para-brisa
            3 -> 6       // rosto+pés -> pés+para-brisa
            6 -> 2       // pés+para-brisa -> pés
            4 -> return  // já é somente para-brisa
            else -> 4
        }
        setHvacWindDir(next)
    }

    /** Desembaçador dianteiro (exatamente igual ao app nativo: HVAC_MAX_DEFROST_ON, bool, área 1). */
    fun toggleHvacDefrostFront() {
        val next = !(_state.value.hvacDefrostFront ?: false)
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) { ovHvacDefFront = next to now }
        _state.value = _state.value.copy(hvacDefrostFront = next)
        if (BuildConfig.DEMO) { dHvacDefFront = next; return }
        if (!::reader.isInitialized) return
        scope.launch {
            val ok = reader.writeBool(P.HVAC_MAX_DEFROST_ON, next, area = P.AREA_HVAC_MAX_DEFROST, tag = "hvac_defrost_front")
            if (!ok) {
                reader.writeInt(P.HVAC_DEFROSTER, if (next) 1 else 2, area = 1, tag = "hvac_defrost_front_fb")
            }
        }
    }

    /** Desembaçador traseiro (exatamente igual ao app nativo: HVAC_ELECTRIC_DEFROSTER_ON_AOSP, bool, área 2). */
    fun toggleHvacDefrostRear() {
        val next = !(_state.value.hvacDefrostRear ?: false)
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) { ovHvacDefRear = next to now }
        _state.value = _state.value.copy(hvacDefrostRear = next)
        if (BuildConfig.DEMO) { dHvacDefRear = next; return }
        if (!::reader.isInitialized) return
        scope.launch {
            val ok = reader.writeBool(P.HVAC_ELECTRIC_DEFROSTER_ON_AOSP, next, area = P.AREA_HVAC_REAR_DEFROST, tag = "hvac_defrost_rear")
            if (!ok) {
                val ok2 = reader.writeBool(P.HVAC_ELECTRIC_DEFROSTER_ON, next, area = P.AREA_HVAC_REAR_DEFROST, tag = "hvac_defrost_rear_fb1")
                if (!ok2) reader.writeInt(P.HVAC_DEFROSTER, if (next) 1 else 0, area = 2, tag = "hvac_defrost_rear_fb2")
            }
        }
    }

    /** Recirculação interna/externa (exatamente igual ao app nativo: HVAC_RECIRC_ON_AOSP, bool, área 117). */
    fun toggleHvacRecirc() {
        val next = !(_state.value.hvacRecircOn ?: false)
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) { ovHvacRecirc = next to now }
        _state.value = _state.value.copy(hvacRecircOn = next)
        if (BuildConfig.DEMO) { dHvacRecirc = next; return }
        if (!::reader.isInitialized) return
        scope.launch {
            val ok = reader.writeBool(P.HVAC_RECIRC_ON_AOSP, next, area = P.AREA_HVAC_ALL, tag = "hvac_recirc")
            if (!ok) reader.writeInt(P.HVAC_RECIRC_ON, if (next) 1 else 0, area = 0, tag = "hvac_recirc_fb")
        }
    }

    /** Refrigeração Rápida nativa da ECU (HVAC_MAX_AC_ON_AOSP 354419974, bool, área 117 — a ECU ajusta e restaura tudo). */
    fun toggleHvacQuickCool() {
        val cur = _state.value
        val next = !(cur.hvacMaxCoolOn ?: false)
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) {
            ovHvacMaxCool = next to now
            if (next) ovHvacQuickHeat = false to now
        }
        _state.value = cur.copy(
            hvacMaxCoolOn = next,
            hvacQuickHeatOn = if (next) false else cur.hvacQuickHeatOn,
        )
        if (BuildConfig.DEMO) {
            dHvacMaxCool = next
            if (next) { dHvacQuickHeat = false; dAcOn = true; dAcCompOn = true; dHvacTempRaw = 0; dHvacFan = 8; dHvacDir = 1; dHvacRecirc = true }
            return
        }
        if (!::reader.isInitialized) return
        scope.launch {
            val ok = reader.writeBool(P.HVAC_MAX_AC_ON_AOSP, next, area = P.AREA_HVAC_ALL, tag = "hvac_max_cool")
            if (!ok) reader.writeInt(P.HVAC_MAX_AC_ON, if (next) 1 else 2, tag = "hvac_max_cool_fb")
        }
    }

    /** Aquecimento Rápido nativo da ECU (IHvac.HVAC_FUNC_RAPID_WARMING 269750528, bool, área 117 — a ECU ajusta e restaura tudo). */
    fun toggleHvacQuickHeat() {
        val cur = _state.value
        val next = !(cur.hvacQuickHeatOn ?: false)
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) {
            ovHvacQuickHeat = next to now
            if (next) ovHvacMaxCool = false to now
        }
        _state.value = cur.copy(
            hvacQuickHeatOn = next,
            hvacMaxCoolOn = if (next) false else cur.hvacMaxCoolOn,
        )
        if (BuildConfig.DEMO) {
            dHvacQuickHeat = next
            if (next) { dHvacMaxCool = false; dAcOn = true; dHvacTempRaw = 30; dHvacFan = 8; dHvacDir = 2 }
            return
        }
        if (!::reader.isInitialized) return
        scope.launch {
            val pid = reader.resolveLogicalPropertyId(P.LOGICAL_HVAC_RAPID_WARMING)
            val ok = if (pid != null) {
                reader.writeBool(pid, next, area = P.AREA_HVAC_ALL, tag = "hvac_quick_heat")
            } else false
            if (!ok) {
                reader.writeInt(P.MAX_HEAT_KEY_STATE, if (next) 1 else 2, tag = "hvac_quick_heat_fb")
            }
        }
    }

    /** Abre o porta-malas dianteiro (Frunk) — só permitido em P. */
    fun openFrunk(): Boolean {
        if (!_state.value.inPark) return false
        val now = SystemClock.uptimeMillis()
        val next = if (BuildConfig.DEMO) !dFrunkOpen else true
        synchronized(overrideLock) { ovFrunkOpen = next to now }
        _state.value = _state.value.copy(frunkOpen = next)
        if (BuildConfig.DEMO) { dFrunkOpen = next; return true }
        if (!::reader.isInitialized) return false
        scope.launch { reader.writeInt(P.FRONT_TRUNK_SWT, 1, tag = "frunk_open") }
        return true
    }

    /** Abre ou fecha o porta-malas traseiro — só permitido em P. */
    fun toggleRearTrunk(): Boolean {
        if (!_state.value.inPark) return false
        val now = SystemClock.uptimeMillis()
        val next = !(_state.value.trunkOpen ?: false)
        synchronized(overrideLock) { ovTrunkOpen = next to now }
        _state.value = _state.value.copy(trunkOpen = next)
        if (BuildConfig.DEMO) { dTrunkOpen = next; return true }
        if (!::reader.isInitialized) return false
        scope.launch { reader.writeInt(P.DOOR_MOVE, 1, area = P.AREA_TRUNK_REAR, tag = "trunk_toggle") }
        return true
    }

    fun setAeb(on: Boolean, savePref: Boolean = true) {
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) { ovAeb = on to now }
        _state.value = _state.value.copy(aebOn = on)
        if (savePref) persistSetting(KEY_PREF_AEB, if (on) "1" else "0")
        if (BuildConfig.DEMO) { dAeb = on; return }
        if (!::reader.isInitialized) return
        scope.launch { reader.writeInt(P.ADAS_ACC_AUTOBRAKE_ON, if (on) 1 else 2, tag = "aeb") }
    }

    fun setHdc(on: Boolean) {
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) { ovHdc = on to now }
        _state.value = _state.value.copy(hdcOn = on)
        if (BuildConfig.DEMO) { dHdc = on; return }
        if (!::reader.isInitialized) return
        scope.launch { reader.writeInt(P.ADAS_HDC_CONTROL_ON, if (on) 1 else 2, tag = "hdc") }
    }

    fun toggleEsc(savePref: Boolean = true) {
        val next = !(_state.value.escOn ?: true)
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) { ovEsc = next to now }
        _state.value = _state.value.copy(escOn = next)
        if (savePref) persistSetting(KEY_PREF_ESC, if (next) "1" else "0")
        if (BuildConfig.DEMO) { dEsc = next; return }
        if (!::reader.isInitialized) return
        scope.launch { reader.writeInt(P.DRIVE_ESC_ON, 1, tag = "esc_toggle") }
    }

    fun setAutoHold(on: Boolean, savePref: Boolean = true) {
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) { ovAutoHold = on to now }
        _state.value = _state.value.copy(autoHoldOn = on)
        if (savePref) persistSetting(KEY_PREF_AUTOHOLD, if (on) "1" else "0")
        if (BuildConfig.DEMO) { dAutoHold = on; return }
        if (!::reader.isInitialized) return
        scope.launch { reader.writeInt(P.DRIVE_AUTO_HOLD, if (on) 1 else 0, tag = "auto_hold") }
    }

    fun setWirelessCharge(on: Boolean, savePref: Boolean = true) {
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) { ovWireless = on to now }
        _state.value = _state.value.copy(wirelessChargeOn = on)
        if (savePref) persistSetting(KEY_PREF_WIRELESS, if (on) "1" else "0")
        if (BuildConfig.DEMO) { dWireless = on; return }
        if (!::reader.isInitialized) return
        // No EX2, BODY_WIRELESS_CHARGING_ON (área 5) é invertido: 0 = ligado, 1 = desligado.
        scope.launch { reader.writeInt(P.BODY_WIRELESS_CHARGING_ON, if (on) 0 else 1, area = 5, tag = "wireless_chg") }
    }

    fun toggleAllWindows() {
        val open = !(_state.value.anyWindowOpen ?: false)
        val target = if (open) 100 else 0
        val now = SystemClock.uptimeMillis()
        synchronized(overrideLock) { ovWindowOpen = open to now }
        _state.value = _state.value.copy(anyWindowOpen = open)
        if (BuildConfig.DEMO) { dWindowOpen = open; return }
        if (!::reader.isInitialized) return
        scope.launch {
            for (area in intArrayOf(16, 64, 256, 1024)) {
                reader.writeInt(P.WINDOW_POS_WRITE, target, area = area, tag = if (open) "win_open" else "win_close")
            }
        }
    }

    fun triggerCamera360Vhal() {
        if (BuildConfig.DEMO || !::reader.isInitialized) return
        scope.launch { reader.writeInt(P.AVM_DISPLAY_SWITCH_FROM, 4, tag = "cam_360") }
    }

    private fun evaluateAutoRestore(s: CarState) {
        if (BuildConfig.DEMO || s.source != Source.CAR) return
        val ign = s.ignitionState
        val prev = lastIgnitionState
        lastIgnitionState = ign
        val turnedOn = (ign == 2 && prev != null && prev != 2) || (ign == 2 && !autoRestoreDoneForBoot)
        if (!turnedOn) return
        autoRestoreDoneForBoot = true
        val d = db ?: return
        if (d.setting(KEY_DASH_AUTORESTORE) != "1") return

        autoRestoreJob?.cancel()
        autoRestoreJob = scope.launch {
            delay(2_000L)
            val prefDrive = runCatching { d.setting(KEY_PREF_DRIVE)?.toIntOrNull() }.getOrNull()
            val prefRegen = runCatching { d.setting(KEY_PREF_REGEN)?.toIntOrNull() }.getOrNull()
            val prefAutoHold = runCatching { d.setting(KEY_PREF_AUTOHOLD) }.getOrNull()
            val prefAeb = runCatching { d.setting(KEY_PREF_AEB) }.getOrNull()
            val prefWireless = runCatching { d.setting(KEY_PREF_WIRELESS) }.getOrNull()
            val cur = _state.value
            if (prefDrive != null && prefDrive in 1..3 && cur.driveModeSet != prefDrive) {
                setDriveMode(prefDrive, savePref = false)
                delay(DRIVE_REGEN_COOLDOWN_MS)
            }
            if (prefRegen != null && prefRegen in 1..3 && _state.value.regenLevelInt != prefRegen) {
                setRegenLevel(prefRegen, savePref = false)
            }
            if (prefAutoHold != null) {
                val want = prefAutoHold == "1"
                if (cur.autoHoldOn != want) setAutoHold(want, savePref = false)
            }
            if (prefAeb != null) {
                val want = prefAeb == "1"
                if (cur.aebOn != want) setAeb(want, savePref = false)
            }
            if (prefWireless != null) {
                val want = prefWireless == "1"
                if (cur.wirelessChargeOn != want) setWirelessCharge(want, savePref = false)
            }
            DiagLogger.logEvent("DASH", "auto_restore_applied", JSONObject().put("drive", prefDrive).put("regen", prefRegen))
        }
    }

    // ---------- Lógica interna de corte automático e calibração 100% ----------

    private fun loadChargeControlFromDb() {
        val d = db ?: return
        runCatching {
            val limit = d.setting(KEY_CHARGE_LIMIT)?.toIntOrNull()?.takeIf { it in VALID_LIMITS } ?: 100
            val fullEn = d.setting(KEY_CHARGE_FULL) == "1"
            val fullDays = d.setting(KEY_CHARGE_FULL_DAYS)?.toIntOrNull()?.takeIf { it in VALID_FULL_DAYS } ?: 14
            val lastFull = d.setting(KEY_CHARGE_LAST_FULL_MS)?.toLongOrNull() ?: 0L
            val pendPct = d.setting(KEY_CHARGE_PENDING_PCT)?.toIntOrNull()?.takeIf { it in VALID_LIMITS && it < 100 }
            val pendMs = d.setting(KEY_CHARGE_PENDING_MS)?.toLongOrNull() ?: 0L
            lastFullSavedMs = lastFull
            _chargeControl.value = ChargeControlState(
                limitPct = limit,
                fullPeriodicEnabled = fullEn,
                fullPeriodicDays = fullDays,
                lastFullMs = lastFull,
                pendingLimitConfirmPct = if (limit < 100) pendPct else null,
                pendingLimitHitMs = if (limit < 100 && pendPct != null) pendMs else 0L,
            )
        }.onFailure { Log.w(TAG, "Falha ao carregar configurações de carga do banco", it) }
    }

    private fun persistSetting(key: String, value: String) {
        val d = db ?: return
        scope.launch {
            runCatching { d.setSetting(key, value) }
                .onFailure { Log.w(TAG, "Falha ao salvar setting $key=$value", it) }
        }
    }

    private fun evaluateChargeControl(s: CarState) {
        val now = System.currentTimeMillis()
        val soc = s.soc
        var ctrl = _chargeControl.value

        // Registra quando a bateria chegou a 100% (>= 99,5%), com throttle de 60 s.
        if (soc != null && soc >= 99.5f && now - lastFullSavedMs > 60_000L) {
            lastFullSavedMs = now
            ctrl = ctrl.copy(lastFullMs = now)
            _chargeControl.value = ctrl
            persistSetting(KEY_CHARGE_LAST_FULL_MS, now.toString())
        }

        if (s.isCharging) {
            // Proteção para recarga com o carro desligado: se uma recarga anterior parou no limite
            // e o motorista nunca confirmou "Manter", ao iniciar uma NOVA sessão de carga o limite
            // volta automaticamente para 100% antes de interromper, evitando confusão.
            val pend = ctrl.pendingLimitConfirmPct
            if (sessionAllowFull == null && pend != null && ctrl.limitPct < 100) {
                val elapsedSinceHit = now - ctrl.pendingLimitHitMs
                val socDropped = soc != null && soc < (pend - 1f)
                if (elapsedSinceHit >= 45_000L || socDropped) {
                    Log.i(TAG, "Nova recarga iniciada sem confirmação do limite ${pend}% — restaurando padrão 100%")
                    resetChargeLimitTo100(auto = true)
                    ctrl = _chargeControl.value
                }
            }

            val allowFull = sessionAllowFull ?: run {
                val due = ctrl.fullPeriodicEnabled &&
                    ctrl.limitPct < 100 &&
                    (now - ctrl.lastFullMs >= ctrl.fullPeriodicDays * DAY_MS)
                sessionAllowFull = due
                if (ctrl.fullChargeThisSession != due) {
                    ctrl = ctrl.copy(fullChargeThisSession = due)
                    _chargeControl.value = ctrl
                }
                if (due) {
                    DiagLogger.logEvent(
                        "CAR_CTRL",
                        "charge_periodic_full_active",
                        JSONObject().put("days", ctrl.fullPeriodicDays).put("lastFullMs", ctrl.lastFullMs),
                    )
                }
                due
            }

            if (!allowFull && ctrl.limitPct < 100 && !sessionStopSent && soc != null && soc.toInt() >= ctrl.limitPct) {
                sessionStopSent = true
                val hitLimit = ctrl.limitPct
                _chargeControl.value = ctrl.copy(
                    stopSentThisSession = true,
                    pendingLimitConfirmPct = hitLimit,
                    pendingLimitHitMs = now,
                    autoResetNoticePct = null,
                )
                persistSetting(KEY_CHARGE_PENDING_PCT, hitLimit.toString())
                persistSetting(KEY_CHARGE_PENDING_MS, now.toString())
                Log.i(TAG, "Limite de carga ${hitLimit}% atingido em ${soc}% — enviando parada e agendando confirmação")
                DiagLogger.logEvent(
                    "CAR_CTRL",
                    "charge_limit_reached",
                    JSONObject().put("limitPct", hitLimit).put("soc", soc),
                )
                if (BuildConfig.DEMO) {
                    dChargeStopped = true
                } else {
                    sendStopChargingVhal("limit_${hitLimit}")
                }
            }
        } else {
            if (sessionAllowFull != null || sessionStopSent) {
                sessionAllowFull = null
                sessionStopSent = false
                if (ctrl.fullChargeThisSession || ctrl.stopSentThisSession) {
                    _chargeControl.value = ctrl.copy(fullChargeThisSession = false, stopSentThisSession = false)
                }
            }
        }
    }

    private fun sendStopChargingVhal(reason: String) {
        if (!::reader.isInitialized) return
        reader.writeInt(P.CHARGING_AC_SWT, P.CHG_CMD_STOP, tag = "charge_stop_ac_$reason")
        reader.writeInt(P.CHARGING_DC_SWT, P.CHG_CMD_STOP, tag = "charge_stop_dc_$reason")
    }

    private fun applyOptimisticOverrides(s: CarState): CarState {
        val now = SystemClock.uptimeMillis()
        var out = s
        synchronized(overrideLock) {
            ovV2lSwitch?.let { (v, ts) -> if (s.v2lSwitchOn == v || now - ts >= WRITE_COOLDOWN_MS) ovV2lSwitch = null else out = out.copy(v2lSwitchOn = v) }
            ovV2lProtect?.let { (v, ts) -> if (s.v2lProtectPct == v || now - ts >= WRITE_COOLDOWN_MS) ovV2lProtect = null else out = out.copy(v2lProtectPct = v) }
            ovSuperSaving?.let { (v, ts) -> if (s.superSavingOn == v || now - ts >= WRITE_COOLDOWN_MS) ovSuperSaving = null else out = out.copy(superSavingOn = v) }
            ovDriveMode?.let { (v, ts) -> if (s.driveModeSet == v || now - ts >= WRITE_COOLDOWN_MS) ovDriveMode = null else out = out.copy(driveModeSet = v) }
            ovRegen?.let { (v, ts) ->
                if (s.regenLevelInt == v || now - ts >= WRITE_COOLDOWN_MS) {
                    ovRegen = null
                } else {
                    val lbl = when (v) { 1 -> "Baixa"; 2 -> "Média"; else -> "Alta" }
                    out = out.copy(regenLevelInt = v, regenLevel = lbl)
                }
            }
            ovEvdtMode?.let { (v, ts) -> if (s.driveModeRaw == v || now - ts >= WRITE_COOLDOWN_MS) ovEvdtMode = null else out = out.copy(driveModeRaw = v) }
            ovAcOn?.let { (v, ts) -> if (s.acOn == v || now - ts >= WRITE_COOLDOWN_MS) ovAcOn = null else out = out.copy(acOn = v) }
            ovAcCompOn?.let { (v, ts) -> if (s.hvacAcCompressorOn == v || now - ts >= WRITE_COOLDOWN_MS) ovAcCompOn = null else out = out.copy(hvacAcCompressorOn = v) }
            ovHvacTempC?.let { (v, ts) -> if (s.hvacTempC == v || now - ts >= WRITE_COOLDOWN_MS) ovHvacTempC = null else out = out.copy(hvacTempC = v) }
            ovHvacTemp?.let { (v, ts) -> if (s.hvacTempRaw == v || now - ts >= WRITE_COOLDOWN_MS) ovHvacTemp = null else out = out.copy(hvacTempRaw = v) }
            ovHvacFan?.let { (v, ts) -> if (s.hvacFanSpeed == v || now - ts >= WRITE_COOLDOWN_MS) ovHvacFan = null else out = out.copy(hvacFanSpeed = v) }
            ovHvacDir?.let { (v, ts) -> if (s.hvacWindDir == v || now - ts >= WRITE_COOLDOWN_MS) ovHvacDir = null else out = out.copy(hvacWindDir = v) }
            ovHvacDefFront?.let { (v, ts) -> if (s.hvacDefrostFront == v || now - ts >= WRITE_COOLDOWN_MS) ovHvacDefFront = null else out = out.copy(hvacDefrostFront = v) }
            ovHvacDefRear?.let { (v, ts) -> if (s.hvacDefrostRear == v || now - ts >= WRITE_COOLDOWN_MS) ovHvacDefRear = null else out = out.copy(hvacDefrostRear = v) }
            ovHvacRecirc?.let { (v, ts) -> if (s.hvacRecircOn == v || now - ts >= WRITE_COOLDOWN_MS) ovHvacRecirc = null else out = out.copy(hvacRecircOn = v) }
            ovHvacMaxCool?.let { (v, ts) -> if (s.hvacMaxCoolOn == v || now - ts >= WRITE_COOLDOWN_MS) ovHvacMaxCool = null else out = out.copy(hvacMaxCoolOn = v) }
            ovHvacQuickHeat?.let { (v, ts) -> if (s.hvacQuickHeatOn == v || now - ts >= WRITE_COOLDOWN_MS) ovHvacQuickHeat = null else out = out.copy(hvacQuickHeatOn = v) }
            ovAeb?.let { (v, ts) -> if (s.aebOn == v || now - ts >= WRITE_COOLDOWN_MS) ovAeb = null else out = out.copy(aebOn = v) }
            ovHdc?.let { (v, ts) -> if (s.hdcOn == v || now - ts >= WRITE_COOLDOWN_MS) ovHdc = null else out = out.copy(hdcOn = v) }
            ovEsc?.let { (v, ts) -> if (s.escOn == v || now - ts >= WRITE_COOLDOWN_MS) ovEsc = null else out = out.copy(escOn = v) }
            ovAutoHold?.let { (v, ts) -> if (s.autoHoldOn == v || now - ts >= WRITE_COOLDOWN_MS) ovAutoHold = null else out = out.copy(autoHoldOn = v) }
            ovWireless?.let { (v, ts) -> if (s.wirelessChargeOn == v || now - ts >= WRITE_COOLDOWN_MS) ovWireless = null else out = out.copy(wirelessChargeOn = v) }
            ovFrunkOpen?.let { (v, ts) -> if (s.frunkOpen == v || now - ts >= WRITE_COOLDOWN_MS) ovFrunkOpen = null else out = out.copy(frunkOpen = v) }
            ovTrunkOpen?.let { (v, ts) -> if (s.trunkOpen == v || now - ts >= WRITE_COOLDOWN_MS) ovTrunkOpen = null else out = out.copy(trunkOpen = v) }
            // Vidros elétricos demoram ~5–7 s para abrir/fechar completamente; segura override por 8 s.
            ovWindowOpen?.let { (v, ts) -> if (s.anyWindowOpen == v || now - ts >= 8_000L) ovWindowOpen = null else out = out.copy(anyWindowOpen = v) }
        }
        return out
    }

    private fun pushLive(s: CarState) {
        fun List<Float>.add(v: Float?) = (if (v == null) this else this + v).takeLast(30)
        val b = _live.value
        _live.value = LiveBuffers(
            speed = b.speed.add(s.speedKmh),
            motorPower = b.motorPower.add(s.motorPowerKw),
            chargePower = b.chargePower.add(s.chargePowerKw),
            chargeCurrent = b.chargeCurrent.add((s.packCurrentA ?: s.chargeCurrentA)?.let { kotlin.math.abs(it) }),
            soc = b.soc.add(s.soc),
        )
    }

    // ---------- simulação (só emulador) ----------
    private var dSoc = 71.3f
    private var dOdo = 2270.0f
    private var dChargeStopped = false
    private var dV2lOn = false
    private var dV2lProtect = 20
    private var dSuperSaving = false
    private var dDriveMode = P.DRV_MODE_ECO
    private var dRegen = P.REGEN_CMD_HIGH
    private var dEvdtMode = P.EVDT_CMD_DYNAMIC
    private var dAcOn = true
    private var dAcCompOn = true
    private var dHvacTempRaw = 6 // Frio 5 (20°C)
    private var dHvacFan = 4
    private var dHvacDir = 1
    private var dHvacDefFront = false
    private var dHvacDefRear = false
    private var dHvacRecirc = true
    private var dHvacMaxCool = false
    private var dHvacQuickHeat = false
    private var dFrunkOpen = false
    private var dTrunkOpen = false
    private var dAeb = true
    private var dHdc = false
    private var dEsc = true
    private var dAutoHold = true
    private var dWireless = true
    private var dWindowOpen = false

    private fun demoBase(s: CarState): CarState = s.copy(
        driveModeRaw = dEvdtMode,
        driveModeSet = dDriveMode,
        regenLevelInt = dRegen,
        regenLevel = when (dRegen) { 1 -> "Baixa"; 2 -> "Média"; else -> "Alta" },
        ignitionState = 2,
        battery12vV = 13.8f,
        acOn = dAcOn,
        hvacAcCompressorOn = dAcCompOn,
        hvacTempC = 17f + dHvacTempRaw * 0.5f,
        hvacTempRaw = dHvacTempRaw,
        hvacFanSpeed = dHvacFan,
        hvacWindDir = dHvacDir,
        hvacDefrostFront = dHvacDefFront,
        hvacDefrostRear = dHvacDefRear,
        hvacRecircOn = dHvacRecirc,
        hvacMaxCoolOn = dHvacMaxCool,
        hvacQuickHeatOn = dHvacQuickHeat,
        frunkOpen = dFrunkOpen,
        trunkOpen = dTrunkOpen,
        anyDoorOpen = dFrunkOpen || dTrunkOpen,
        anyWindowOpen = dWindowOpen,
        doorFlOpen = false,
        doorFrOpen = false,
        doorRlOpen = false,
        doorRrOpen = false,
        winFlPct = if (dWindowOpen) 45 else 0,
        winFrPct = if (dWindowOpen) 30 else 0,
        winRlPct = 0,
        winRrPct = 0,
        aebOn = dAeb,
        hdcOn = dHdc,
        escOn = dEsc,
        autoHoldOn = dAutoHold,
        wirelessChargeOn = dWireless,
        roadInclinePct = 1.8f,
    )

    private fun demo(t: Int): CarState {
        val sc = demoScenario.value
        val r = Random(t)
        val effLimit = _chargeControl.value.limitPct
        if (sc != DemoScenario.CHARGING) dChargeStopped = false
        val base = when (sc) {
            DemoScenario.CHARGING -> {
                val p = 6.6f + sin(t / 3f) * 0.05f + (r.nextFloat() - .5f) * .04f
                if (!dChargeStopped) {
                    dSoc = (dSoc + p / 39.4f / 36f).coerceAtMost(effLimit.toFloat())
                }
                val done = dChargeStopped || dSoc >= effLimit.toFloat()
                CarState(
                    source = Source.DEMO, soc = dSoc, panelRangeKm = (dSoc * 4.1f).toInt(), speedKmh = 0f,
                    odometerKm = dOdo, gear = 'P', ambientC = 30f, plug = Plug.AC,
                    charge = if (dChargeStopped) Charge.ENDED else if (done) Charge.COMPLETE else Charge.CHARGING,
                    chargePowerKw = if (done) null else p, chargeCurrentA = if (done) null else p * 1000f / 228f,
                    chargeVoltageV = 228f, chargeEtaMin = ((effLimit - dSoc).coerceAtLeast(0f) / 100f * 39.4f / 6.6f * 60f),
                    chargeLimitPct = null, acCurrentLimitA = 32,
                    v2lProtectPct = dV2lProtect, v2lSwitchOn = false, v2lCablePlugged = false,
                    superSavingOn = dSuperSaving,
                )
            }
            DemoScenario.DRIVING -> {
                val v = (95f + sin(t / 6f) * 18f + (r.nextFloat() - .5f) * 4f).coerceAtLeast(0f)
                dOdo += v / 3600f
                dSoc = (dSoc - v / 3600f * 0.15f / 39.4f * 100f).coerceAtLeast(3f)
                CarState(
                    source = Source.DEMO, soc = dSoc, panelRangeKm = (dSoc * 4.1f).toInt(), speedKmh = v,
                    odometerKm = dOdo, gear = 'D', ambientC = 30f, plug = Plug.NONE, charge = Charge.IDLE,
                    motorPowerKw = 14.2f + sin(t / 4f) * 8f,
                    chargeLimitPct = null, acCurrentLimitA = 32,
                    v2lProtectPct = dV2lProtect, v2lSwitchOn = false, v2lCablePlugged = false,
                    superSavingOn = dSuperSaving,
                )
            }
            DemoScenario.PARKED -> CarState(
                source = Source.DEMO, soc = dSoc, panelRangeKm = (dSoc * 4.1f).toInt(), speedKmh = 0f,
                odometerKm = dOdo, gear = 'P', ambientC = 30f,
                plug = if (dV2lOn) Plug.DISCHARGE else Plug.NONE,
                charge = if (dV2lOn) Charge.DISCHARGING else Charge.IDLE,
                chargeLimitPct = null, acCurrentLimitA = 32,
                v2lProtectPct = dV2lProtect, v2lSwitchOn = dV2lOn, v2lCablePlugged = true,
                v2lPowerKw = if (dV2lOn) 1.45f else 0f, v2lVoltageV = if (dV2lOn) 220f else 0f,
                v2lCurrentA = if (dV2lOn) 6.6f else 0f,
                superSavingOn = dSuperSaving,
            )
        }
        return demoBase(base)
    }
}
