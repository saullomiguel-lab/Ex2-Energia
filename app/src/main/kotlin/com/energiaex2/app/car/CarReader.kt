package com.energiaex2.app.car

import android.car.Car
import android.car.hardware.CarPropertyValue
import android.car.hardware.property.CarPropertyManager
import android.content.Context
import android.os.IBinder
import android.util.Log
import com.energiaex2.app.car.VehicleProps as P
import com.energiaex2.app.data.DiagLogger
import org.json.JSONObject
import java.lang.reflect.Method
import kotlin.math.abs

/**
 * Lê o VHAL do carro pelo CarPropertyManager.
 *
 * O jeito de conectar, ler int/float com fallback e resolver os IDs "lógicos" de
 * recarga pelo wrapper da ECARX segue o projeto base do Timóteo
 * (https://github.com/Timoteohss/geelybattery_releases, Apache-2.0).
 * Só funciona como app de sistema (variante "car").
 */
class CarReader(context: Context) {
    private val app = context.applicationContext
    private var car: Car? = null
    private var pm: CarPropertyManager? = null
    private var iCarProperty: Any? = null
    private var setPropMethod: Method? = null
    private val wrapped = HashMap<Int, Wrapped?>()
    private var lastSig: String? = null
    private var lastLogMs: Long = 0L
    private var passiveRegistered = false

    private class Wrapped(val propertyId: Int, val idObject: Any, val idIface: Class<*>)

    /** true se o serviço de carro existe e respondeu. */
    fun available(): Boolean = manager() != null

    /**
     * Registra callbacks passivos no CarPropertyManager para detectar imediatamente mudanças
     * feitas em qualquer outro lugar do carro (volante, painel rápido ou app de fábrica).
     */
    fun registerPassiveListener(onChanged: (propId: Int) -> Unit) {
        if (passiveRegistered) return
        val m = manager() ?: return
        passiveRegistered = true
        val cb = object : CarPropertyManager.CarPropertyEventCallback {
            override fun onChangeEvent(value: CarPropertyValue<*>?) {
                val pid = value?.propertyId ?: return
                onChanged(pid)
            }
            override fun onErrorEvent(propId: Int, zone: Int) {}
        }
        val rapidWarmPid = resolveLogicalPropertyId(P.LOGICAL_HVAC_RAPID_WARMING)
        val props = buildList {
            add(P.PHEV_DRV_MODE_SET)
            add(P.PHEV_DRV_MODE)
            add(P.AP_DRIVE_MODE_SET_STATUS)
            add(P.ENERGY_REGEN_LEVEL)
            add(P.REGENCY_LEVEL)
            add(P.EVDT_MODE)
            // IDs oficiais AOSP/ECARX do HVAC (idênticos ao app nativo de climatização)
            add(P.HVAC_POWER_ON_AOSP)
            add(P.HVAC_AC_ON_AOSP)
            add(P.HVAC_FAN_SPEED_AOSP)
            add(P.HVAC_FAN_DIRECTION_AOSP)
            add(P.HVAC_TEMPERATURE_SET_AOSP)
            add(P.HVAC_RECIRC_ON_AOSP)
            add(P.HVAC_MAX_DEFROST_ON)
            add(P.HVAC_ELECTRIC_DEFROSTER_ON_AOSP)
            add(P.HVAC_MAX_AC_ON_AOSP)
            if (rapidWarmPid != null) add(rapidWarmPid)
            // Fallbacks vendor diretos
            add(P.AC_POWER)
            add(P.HVAC_AC_ON)
            add(P.HVAC_FAN_SPEED_ADJUST)
            add(P.HVAC_FAN_DIRECTION)
            add(P.HVAC_TEMPERATURE_ADJUST)
            add(P.HVAC_RECIRC_ON)
            add(P.HVAC_DEFROSTER)
            add(P.HVAC_MAX_AC_ON)
            add(P.MAX_HEAT_KEY_STATE)
        }
        for (pid in props) {
            runCatching { m.registerCallback(cb, pid, 0f) }
        }
    }

    fun read(): CarState {
        val m = manager() ?: return CarState(source = Source.NONE)
        val socRaw = float(m, P.ED_EV_BATTERY_PERCENTAGE)
        val socOem = socRaw?.takeIf { it.isFinite() }?.let { if (it > 100f) it / 10f else it }
        val socLevel = float(m, P.EV_BATTERY_LEVEL)
        val soc = socOem?.takeIf { it in 0f..100f }
            ?: socLevel?.takeIf { it.isFinite() && it in 0f..100f }
        val range = int(m, P.RANGE_REMAINING)?.takeIf { it in 0..1000 }
        val ipkSpeedRaw = int(m, P.IPKFUEL_VEHICLE_SPEED)?.takeIf { it in 0..4000 }
        val speedRaw = float(m, P.PERF_VEHICLE_SPEED)
        val speed = ipkSpeedRaw?.let { (it * 0.05625f).coerceIn(0f, 160f) }
            ?: speedRaw?.let(::decodeSpeed)
        val odo = float(m, P.PERF_ODOMETER)?.takeIf { it.isFinite() && it >= 0f }
        val gear = readGear(m)
        val ambRaw = int(m, P.AC_AMBIENT_TEMP)
        val amb = ambRaw?.let { (it - 80f) / 2f }?.takeIf { it in -40f..70f }
            ?: float(m, P.ENV_OUTSIDE_TEMPERATURE)?.takeIf { it in -40f..70f }

        val stateWrapped = wrappedInt(m, P.LOGICAL_CHARGE_STATE)
        val stateDirect = int(m, P.CHARGING_DISCHARGING_STATE)
        val stateRaw = stateWrapped ?: stateDirect
        val plugWrapped = wrappedInt(m, P.LOGICAL_PLUG_STATE)
        val plugDirect = int(m, P.CHARGING_PLUG_STATE)
        val plugRaw = plugWrapped ?: plugDirect
        val acPrimary = float(m, P.BATTERY_CHARGING_CURRENT_POWER)?.takeIf { it.isFinite() && abs(it) > 0.2f }
        val acFallback = float(m, P.CHARGING_AC_POWER_RAW)?.takeIf { it.isFinite() && abs(it) > 0.2f }?.let { if (it > 25f) it / 10f else it }
        val ac = (acPrimary ?: acFallback)?.takeIf { stateRaw != P.CHG_DC }
        val dc = float(m, P.DC_CHARGING_POWER)?.takeIf { it.isFinite() && abs(it) > 0.2f && stateRaw != P.CHG_AC }
        val cur = float(m, P.CHARGING_WORK_CURRENT)?.takeIf { it.isFinite() && abs(it) > 0.05f }
            ?: float(m, P.DCHA_CHARGE_ACDC_CURRENT)?.takeIf { it.isFinite() && abs(it) > 0.05f }
            ?: float(m, P.CHARGING_WORK_CURRENT)?.takeIf { it.isFinite() }
        val volt = float(m, P.CHARGING_WORK_VOLTAGE)?.takeIf { it.isFinite() && it > 10f }
            ?: float(m, P.DCHA_CHARGE_ACDC_VOLT)?.takeIf { it.isFinite() && it > 10f }
        val eta = float(m, P.CHARGING_ESTIMATED_TIME)?.takeIf { it.isFinite() && it >= 0f }
        val charge = decodeCharge(stateRaw)
        val power = when {
            charge == Charge.CHARGING && stateRaw == P.CHG_DC -> dc
            charge == Charge.CHARGING -> ac
            else -> null
        } ?: if (cur != null && volt != null && charge == Charge.CHARGING) abs(cur) * volt / 1000f else null

        val eDrive = float(m, P.ED_DRIVING_ENERGY_FLOW)?.takeIf { it.isFinite() && it in 0f..100f }
        val eClim = float(m, P.ED_CLIMATE_ENERGY_FLOW)?.takeIf { it.isFinite() && it in 0f..100f }
        val eBatt = float(m, P.ED_BATTERY_ENERGY_FLOW)?.takeIf { it.isFinite() && it in 0f..100f }
        val eOther = float(m, P.ED_OTHER_ENERGY_FLOW)?.takeIf { it.isFinite() && it in 0f..100f }
        val regenRaw = int(m, P.ENERGY_REGEN_LEVEL) ?: int(m, P.REGENCY_LEVEL)
        val regen = decodeRegen(regenRaw)
        val regenInt = decodeRegenInt(regenRaw) ?: decodeRegenInt(int(m, P.REGENCY_LEVEL))
        val drvModeSet = decodeDriveMode(int(m, P.PHEV_DRV_MODE))
            ?: decodeDriveMode(int(m, P.PHEV_DRV_MODE_SET))
            ?: decodeDriveMode(int(m, P.AP_DRIVE_MODE_SET_STATUS))
        val ignState = int(m, P.IGNITION_STATE)
        val v12Raw = int(m, P.BODY_BATTERY_U_BATT_INFO)
        val v12 = when {
            v12Raw == null -> null
            v12Raw in 80..180 -> v12Raw / 10f
            v12Raw in 8000..18000 -> v12Raw / 1000f
            v12Raw in 8..18 -> v12Raw.toFloat()
            else -> null
        }
        // Leitura do HVAC usando os mesmos IDs/áreas oficiais AOSP/ECARX do app nativo de climatização
        // (traduzidos automaticamente pelo IProperWrapper do CarPropertyManager do carro), com fallback vendor.
        val acPower = strictBool(m, P.HVAC_POWER_ON_AOSP, P.AREA_HVAC_POWER)
            ?: when (int(m, P.AC_POWER)) {
                1 -> true
                2, 0 -> false
                else -> bool(m, P.AC_POWER)
            }
        val acCompOn = strictBool(m, P.HVAC_AC_ON_AOSP, P.AREA_HVAC_ALL)
            ?: when (int(m, P.HVAC_AC_ON) ?: int(m, P.ACON)) {
                1 -> true
                0, 2 -> false
                else -> bool(m, P.HVAC_AC_ON) ?: bool(m, P.ACON)
            }
        val hvacTempAosp = strictFloat(m, P.HVAC_TEMPERATURE_SET_AOSP, P.AREA_HVAC_DRIVER)
            ?.takeIf { it.isFinite() && it in 16f..33f }
        val hvacTempRaw = int(m, P.HVAC_TEMPERATURE_ADJUST, P.AREA_HVAC_DRIVER)?.takeIf { it in 0..30 }
            ?: hvacTempAosp?.let { ((it - 17f) * 2f).toInt().coerceIn(0, 30) }
        val hvacTempC = hvacTempAosp ?: hvacTempRaw?.let { 17f + it * 0.5f }
        val hvacFan = strictInt(m, P.HVAC_FAN_SPEED_AOSP, P.AREA_HVAC_FAN)?.takeIf { it in 0..8 }
            ?: int(m, P.HVAC_FAN_SPEED_ADJUST)?.takeIf { it in 0..8 }
        // Direção no formato bitmask AOSP: 1=Rosto, 2=Pés, 3=Rosto+Pés, 4=Vidro, 6=Pés+Vidro
        val hvacDir = strictInt(m, P.HVAC_FAN_DIRECTION_AOSP, P.AREA_HVAC_DRIVER)
            ?.takeIf { it in setOf(1, 2, 3, 4, 5, 6, 7) }
            ?: int(m, P.HVAC_FAN_DIRECTION)?.let(::vendorDirToAospMask)
        val hvacDefFront = strictBool(m, P.HVAC_MAX_DEFROST_ON, P.AREA_HVAC_MAX_DEFROST)
            ?: int(m, P.HVAC_DEFROSTER, 1)?.let { it == 1 }
        val hvacDefRear = strictBool(m, P.HVAC_ELECTRIC_DEFROSTER_ON_AOSP, P.AREA_HVAC_REAR_DEFROST)
            ?: strictBool(m, P.HVAC_ELECTRIC_DEFROSTER_ON, P.AREA_HVAC_REAR_DEFROST)
            ?: int(m, P.HVAC_DEFROSTER, 2)?.let { it == 1 }
        val hvacRecirc = strictBool(m, P.HVAC_RECIRC_ON_AOSP, P.AREA_HVAC_ALL)
            ?: int(m, P.HVAC_RECIRC_ON, 0)?.let { it == 1 }
        val hvacMaxCool = strictBool(m, P.HVAC_MAX_AC_ON_AOSP, P.AREA_HVAC_ALL)
            ?: int(m, P.HVAC_MAX_AC_ON)?.let { it == 1 }
        val rapidWarmPid = resolveLogicalPropertyId(P.LOGICAL_HVAC_RAPID_WARMING)
        val hvacQuickHeat = (rapidWarmPid?.let { strictBool(m, it, P.AREA_HVAC_ALL) })
            ?: int(m, P.MAX_HEAT_KEY_STATE)?.let { it == 1 }

        val frunkOpen = int(m, P.BCM_HOOD_STATUS)?.let { it == 1 }
        val trunkOpen = int(m, P.BODY_DOOR_TRUNK_DOOR_POS)?.let { it > 0 }
        val doorFlOpen = int(m, P.DOOR_POS_VENDOR, 1)?.let { it == 1 }
        val doorFrOpen = int(m, P.DOOR_POS_VENDOR, 4)?.let { it == 1 }
        val doorRlOpen = int(m, P.DOOR_POS_VENDOR, 16)?.let { it == 1 }
        val doorRrOpen = int(m, P.DOOR_POS_VENDOR, 64)?.let { it == 1 }
        val anyDoorOpen = listOfNotNull(doorFlOpen, doorFrOpen, doorRlOpen, doorRrOpen)
            .takeIf { it.isNotEmpty() }?.any { it }
        val winFlPct = int(m, P.WINDOW_POS_READ, 16)?.coerceIn(0, 100)
        val winFrPct = int(m, P.WINDOW_POS_READ, 64)?.coerceIn(0, 100)
        val winRlPct = int(m, P.WINDOW_POS_READ, 256)?.coerceIn(0, 100)
        val winRrPct = int(m, P.WINDOW_POS_READ, 1024)?.coerceIn(0, 100)
        val anyWindowOpen = listOfNotNull(winFlPct, winFrPct, winRlPct, winRrPct)
            .takeIf { it.isNotEmpty() }?.any { it > 3 }

        val aebOn = int(m, P.ADAS_ACC_AUTOBRAKE_ON)?.let { it == 1 }
        val hdcOn = int(m, P.ADAS_HDC_CONTROL_ON)?.let { it == 1 }
        val escOn = int(m, P.DRIVE_ESC_ON)?.let { it == 1 }
        val autoHoldOn = int(m, P.DRIVE_AUTO_HOLD)?.let { it == 1 || it == 2 }
        // No EX2, BODY_WIRELESS_CHARGING_ON é invertido: 0 = ligado, 1 = desligado.
        val wirelessOn = int(m, P.BODY_WIRELESS_CHARGING_ON, 0)?.let { it == 0 }

        val acLimA = int(m, P.CHARGING_AC_CURRENT_VAL)?.takeIf { it in 5..64 }
        // No EX2, DISCHARGING_SWITCH_V2L retorna 16 quando está fornecendo energia (e 2 quando desligado).
        val v2lSwRaw = int(m, P.DISCHARGING_SWITCH_V2L)
        val v2lSw = v2lSwRaw?.let { it == P.V2L_STATE_ACTIVE }
        val v2lCable = int(m, P.OBC_STS_CC)?.let { it == P.V2L_CABLE_CONNECTED }
        val v2lPwr = float(m, P.DISCHARGING_CURRENT_PWR)?.takeIf { it.isFinite() && it >= 0f }
        val v2lVolt = float(m, P.DISCHARGING_WORK_VOLTAGE)?.takeIf { it.isFinite() && it >= 0f }
        val v2lCur = float(m, P.DISCHARGING_WORK_CURRENT)?.takeIf { it.isFinite() && it >= 0f }
        val superSavingRaw = int(m, P.SUPER_ENERGY_SAVING_MODE_SWT)
        val superSaving = superSavingRaw?.takeIf { it == P.SUPER_SAVING_ON || it == P.SUPER_SAVING_OFF }
            ?.let { it == P.SUPER_SAVING_ON }

        val rc = RoadcastManager.current()
        val effVolt = volt ?: rc.obcInVoltageV
        val effCur = cur?.takeIf { abs(it) > 0.05f } ?: rc.obcInCurrentA ?: cur
        val effPower = power ?: if (charge == Charge.CHARGING && effCur != null && effVolt != null) abs(effCur) * effVolt / 1000f else null
        val obcEff = if (charge == Charge.CHARGING && effPower != null && effPower > 0.3f && rc.packVoltageV != null && rc.packCurrentA != null) {
            val battKw = abs(rc.packVoltageV * rc.packCurrentA) / 1000f
            (battKw / effPower * 100f).takeIf { it.isFinite() && it in 40f..100f }
        } else null

        val out = CarState(
            source = Source.CAR,
            soc = soc ?: rc.bmsSocPct,
            panelRangeKm = range,
            speedKmh = speed,
            odometerKm = odo,
            gear = gear,
            ambientC = amb,
            plug = decodePlug(plugRaw),
            charge = charge,
            chargePowerKw = effPower,
            chargeCurrentA = effCur,
            chargeVoltageV = effVolt,
            chargeEtaMin = eta,
            chargeLimitPct = int(m, P.CHARGING_CAP)?.takeIf { it in 50..100 },
            acCurrentLimitA = acLimA,
            v2lProtectPct = int(m, P.DISCHARGING_SOC_SET)?.takeIf { it in 0..100 },
            v2lSwitchOn = v2lSw,
            v2lCablePlugged = v2lCable,
            v2lPowerKw = v2lPwr,
            v2lVoltageV = v2lVolt,
            v2lCurrentA = v2lCur,
            superSavingOn = superSaving,
            driveModeRaw = int(m, P.EVDT_MODE),
            energyDrivePct = eDrive,
            energyClimatePct = eClim,
            energyBatteryPct = eBatt,
            energyOtherPct = eOther,
            regenLevel = regen,
            regenLevelInt = regenInt,
            driveModeSet = drvModeSet,
            ignitionState = ignState,
            battery12vV = v12,
            acOn = acPower,
            hvacAcCompressorOn = acCompOn,
            hvacTempC = hvacTempC,
            hvacTempRaw = hvacTempRaw,
            hvacFanSpeed = hvacFan,
            hvacWindDir = hvacDir,
            hvacDefrostFront = hvacDefFront,
            hvacDefrostRear = hvacDefRear,
            hvacRecircOn = hvacRecirc,
            hvacMaxCoolOn = hvacMaxCool,
            hvacQuickHeatOn = hvacQuickHeat,
            frunkOpen = frunkOpen,
            trunkOpen = trunkOpen,
            anyDoorOpen = anyDoorOpen,
            anyWindowOpen = anyWindowOpen,
            doorFlOpen = doorFlOpen,
            doorFrOpen = doorFrOpen,
            doorRlOpen = doorRlOpen,
            doorRrOpen = doorRrOpen,
            winFlPct = winFlPct,
            winFrPct = winFrPct,
            winRlPct = winRlPct,
            winRrPct = winRrPct,
            aebOn = aebOn,
            hdcOn = hdcOn,
            escOn = escOn,
            autoHoldOn = autoHoldOn,
            wirelessChargeOn = wirelessOn,
            roadcastConnected = rc.connected,
            roadcastStatus = rc.status,
            motorPowerKw = rc.motorPowerKw,
            packVoltageV = rc.packVoltageV,
            packCurrentA = rc.packCurrentA,
            accelPedalPct = rc.accelPedalPct,
            brakePressed = rc.brakePressed,
            roadInclinePct = rc.roadInclinePct,
            obcEfficiencyPct = obcEff,
            thermalPowerKw = rc.thermalPowerKw,
        )
        logIfRelevant(out, socRaw, socLevel, speedRaw, stateWrapped, stateDirect, plugWrapped, plugDirect, ac, dc)
        return out
    }

    private fun logIfRelevant(
        s: CarState,
        socRaw: Float?,
        socLevel: Float?,
        speedRaw: Float?,
        stateWrapped: Int?,
        stateDirect: Int?,
        plugWrapped: Int?,
        plugDirect: Int?,
        acKw: Float?,
        dcKw: Float?,
    ) {
        val moving = (s.speedKmh ?: 0f) > 2f
        val odoBucket = s.odometerKm?.let { (it * 5f).toInt() } // mudança de 0,2 km
        val pwrBucket = s.chargePowerKw?.let { (it * 2f).toInt() } // mudança de 0,5 kW
        val sig = listOf(
            s.soc, socRaw, s.panelRangeKm, moving, odoBucket, s.gear,
            s.plug, s.charge, stateWrapped, stateDirect, plugWrapped, plugDirect,
            pwrBucket, s.chargeLimitPct, s.v2lProtectPct, s.v2lSwitchOn, s.v2lCablePlugged,
            s.superSavingOn, s.driveModeRaw
        ).joinToString("|")

        val now = s.timeMs
        val hbMs = if (moving || s.isCharging || s.plugged) 5 * 60_000L else 30 * 60_000L
        val changed = sig != lastSig
        if (!changed && now - lastLogMs < hbMs) return
        lastSig = sig
        lastLogMs = now

        DiagLogger.logEvent("CAR", if (changed) "state_change" else "heartbeat", JSONObject().apply {
            s.soc?.let { put("soc", it) }
            socRaw?.let { put("socRaw", it) }
            socLevel?.let { put("socLvl", it) }
            s.panelRangeKm?.let { put("range", it) }
            s.speedKmh?.let { put("spd", it) }
            speedRaw?.let { put("spdRaw", it) }
            s.odometerKm?.let { put("odo", it) }
            s.gear?.let { put("gear", it.toString()) }
            s.ambientC?.let { put("amb", it) }
            put("plug", s.plug.name)
            put("chg", s.charge.name)
            stateWrapped?.let { put("chgWrap", it) }
            stateDirect?.let { put("chgRaw", it) }
            plugWrapped?.let { put("plugWrap", it) }
            plugDirect?.let { put("plugRaw", it) }
            s.chargePowerKw?.let { put("chgKw", it) }
            acKw?.let { put("acKw", it) }
            dcKw?.let { put("dcKw", it) }
            s.chargeCurrentA?.let { put("chgA", it) }
            s.chargeVoltageV?.let { put("chgV", it) }
            s.chargeEtaMin?.let { put("etaMin", it) }
            s.chargeLimitPct?.let { put("cap", it) }
            s.v2lProtectPct?.let { put("v2lSoc", it) }
            s.v2lSwitchOn?.let { put("v2lOn", it) }
            s.v2lCablePlugged?.let { put("v2lCable", it) }
            s.superSavingOn?.let { put("superSaving", it) }
            s.driveModeRaw?.let { put("evdtMode", it) }
        })
    }

    /**
     * Escreve um inteiro numa propriedade do VHAL.
     * Tenta primeiro [CarPropertyManager.setIntProperty] e, se falhar, usa ICarProperty.setProperty
     * via reflexão (mesmo caminho usado no Android 9 da central do EX2).
     */
    fun writeInt(propId: Int, value: Int, area: Int = 0, tag: String = "prop"): Boolean {
        val m = manager()
        if (m != null) {
            val direct = runCatching { m.setIntProperty(propId, area, value) }
            if (direct.isSuccess) {
                DiagLogger.logEvent(
                    "CAR_WRITE",
                    tag,
                    JSONObject().put("prop", "0x${propId.toString(16)}").put("area", area).put("val", value).put("via", "pm"),
                )
                return true
            }
            Log.w(TAG, "setIntProperty($tag=0x${propId.toString(16)}, $value) falhou, tentando ICarProperty", direct.exceptionOrNull())
        }
        return writeViaICarProperty(propId, area, value, tag)
    }

    /** Escreve um booleano numa propriedade do VHAL (ex: HVAC_MAX_DEFROST_ON, HVAC_ELECTRIC_DEFROSTER_ON). */
    fun writeBool(propId: Int, value: Boolean, area: Int = 0, tag: String = "prop"): Boolean {
        val m = manager()
        if (m != null) {
            val direct = runCatching { m.setBooleanProperty(propId, area, value) }
            if (direct.isSuccess) {
                DiagLogger.logEvent(
                    "CAR_WRITE",
                    tag,
                    JSONObject().put("prop", "0x${propId.toString(16)}").put("area", area).put("val", value).put("via", "pm"),
                )
                return true
            }
        }
        return writeViaICarProperty(propId, area, value, tag)
    }

    /** Escreve um float numa propriedade do VHAL (ex: HVAC_TEMPERATURE_SET_AOSP 0x15600503 = 17.0..32.0°C). */
    fun writeFloat(propId: Int, value: Float, area: Int = 0, tag: String = "prop"): Boolean {
        val m = manager()
        if (m != null) {
            val direct = runCatching { m.setFloatProperty(propId, area, value) }
            if (direct.isSuccess) {
                DiagLogger.logEvent(
                    "CAR_WRITE",
                    tag,
                    JSONObject().put("prop", "0x${propId.toString(16)}").put("area", area).put("val", value.toDouble()).put("via", "pm"),
                )
                return true
            }
            Log.w(TAG, "setFloatProperty($tag=0x${propId.toString(16)}, $value) falhou, tentando ICarProperty", direct.exceptionOrNull())
        }
        return writeViaICarProperty(propId, area, value, tag)
    }

    private fun writeViaICarProperty(propId: Int, area: Int, value: Any, tag: String): Boolean {
        val (svc, method) = ensureICarProperty() ?: run {
            DiagLogger.logEvent(
                "CAR_WRITE",
                "${tag}_failed",
                JSONObject().put("prop", "0x${propId.toString(16)}").put("val", value).put("err", "no_icarproperty"),
            )
            return false
        }
        return try {
            val valCls = Class.forName("android.car.hardware.CarPropertyValue")
            val ctor = valCls.getConstructor(Integer.TYPE, Integer.TYPE, Any::class.java)
            val propVal = ctor.newInstance(propId, area, value)
            method.invoke(svc, propVal)
            DiagLogger.logEvent(
                "CAR_WRITE",
                tag,
                JSONObject().put("prop", "0x${propId.toString(16)}").put("area", area).put("val", value).put("via", "binder"),
            )
            true
        } catch (t: Throwable) {
            Log.w(TAG, "ICarProperty.setProperty($tag=0x${propId.toString(16)}, $value) falhou", t)
            DiagLogger.logEvent(
                "CAR_WRITE",
                "${tag}_failed",
                JSONObject().put("prop", "0x${propId.toString(16)}").put("val", value).put("err", "${t.javaClass.simpleName}: ${t.message}"),
            )
            false
        }
    }

    private fun ensureICarProperty(): Pair<Any, Method>? {
        val cachedSvc = iCarProperty
        val cachedMethod = setPropMethod
        if (cachedSvc != null && cachedMethod != null) return cachedSvc to cachedMethod
        return try {
            val sm = Class.forName("android.os.ServiceManager")
            val carBinder = sm.getMethod("getService", String::class.java).invoke(null, "car_service") as? IBinder ?: return null
            val iCar = Class.forName("android.car.ICar\$Stub")
                .getMethod("asInterface", IBinder::class.java).invoke(null, carBinder) ?: return null
            val propBinder = iCar.javaClass.getMethod("getCarService", String::class.java)
                .invoke(iCar, "property") as? IBinder ?: return null
            val iProp = Class.forName("android.car.hardware.property.ICarProperty\$Stub")
                .getMethod("asInterface", IBinder::class.java).invoke(null, propBinder) ?: return null
            val valCls = Class.forName("android.car.hardware.CarPropertyValue")
            val setM = iProp.javaClass.getMethod("setProperty", valCls)
            iCarProperty = iProp
            setPropMethod = setM
            iProp to setM
        } catch (t: Throwable) {
            Log.w(TAG, "ICarProperty indisponível: ${t.javaClass.simpleName} ${t.message}")
            null
        }
    }

    fun close() {
        runCatching { car?.disconnect() }
        car = null; pm = null; iCarProperty = null; setPropMethod = null
    }

    private fun manager(): CarPropertyManager? {
        pm?.let { return it }
        return try {
            val c = car ?: Car.createCar(app).also { car = it }
            (c.getCarManager(Car.PROPERTY_SERVICE) as? CarPropertyManager).also { pm = it }
        } catch (t: Throwable) {
            Log.w(TAG, "Serviço de carro indisponível: ${t.javaClass.simpleName} ${t.message}")
            DiagLogger.logErrorOnce("car_mgr_unavail", "${t.javaClass.simpleName}: ${t.message}")
            null
        }
    }

    /** Resolve um Function ID lógico ECARX (ex: IHvac.HVAC_FUNC_RAPID_WARMING) para o propertyId do CarPropertyManager. */
    fun resolveLogicalPropertyId(logicalId: Int): Int? =
        wrapped.getOrPut(logicalId) { resolveWrapped(logicalId) }?.propertyId

    private fun strictBool(m: CarPropertyManager, id: Int, area: Int): Boolean? =
        runCatching { m.getProperty(Boolean::class.javaObjectType, id, area)?.value }.getOrNull()

    private fun strictInt(m: CarPropertyManager, id: Int, area: Int): Int? =
        runCatching { m.getProperty(Int::class.javaObjectType, id, area)?.value }.getOrNull()

    private fun strictFloat(m: CarPropertyManager, id: Int, area: Int): Float? =
        runCatching { m.getProperty(Float::class.javaObjectType, id, area)?.value }.getOrNull()

    /** Converte enum vendor 0x21401020 (0..4) para bitmask AOSP (1=Rosto, 2=Pés, 3=Rosto+Pés, 4=Vidro, 6=Pés+Vidro). */
    private fun vendorDirToAospMask(vendor: Int): Int? = when (vendor) {
        0 -> 1 // Rosto
        1 -> 3 // Rosto + Pés
        2 -> 2 // Pés
        3 -> 6 // Pés + Para-brisa
        4 -> 4 // Para-brisa
        else -> null
    }

    private fun int(m: CarPropertyManager, id: Int, area: Int = 0): Int? =
        runCatching { m.getIntProperty(id, area) }
            .recoverCatching { m.getFloatProperty(id, area).toInt() }
            .getOrNull()

    private fun float(m: CarPropertyManager, id: Int, area: Int = 0): Float? =
        runCatching { m.getFloatProperty(id, area) }
            .recoverCatching {
                // Propriedades com tipo VHAL FLOAT (0x00600000) nunca são Integer; evita segunda chamada com erro no car_service.
                if ((id and 0x00FF0000) == 0x00600000) throw it
                m.getIntProperty(id, area).toFloat()
            }
            .getOrNull()

    private fun bool(m: CarPropertyManager, id: Int, area: Int = 0): Boolean? =
        runCatching { m.getBooleanProperty(id, area) }
            .recoverCatching { m.getIntProperty(id, area) != 0 }
            .getOrNull()

    private fun readGear(m: CarPropertyManager): Char? {
        val probes = listOf(
            int(m, P.CURRENT_GEAR, -1), int(m, P.CURRENT_GEAR, 0),
            int(m, P.GEAR_SELECTION, -1), int(m, P.GEAR_SELECTION, 0),
        )
        for (v in probes) {
            if (v == null) continue
            when {
                v and P.GEAR_D != 0 -> return 'D'
                v and P.GEAR_P != 0 -> return 'P'
                v and P.GEAR_R != 0 -> return 'R'
                v and P.GEAR_N != 0 -> return 'N'
            }
        }
        return null
    }

    /** IDs de recarga do EX2 passam pelo wrapper da ECARX (com.ecarx.xui.adaptapi). */
    private fun wrappedInt(m: CarPropertyManager, logicalId: Int): Int? {
        val w = wrapped.getOrPut(logicalId) { resolveWrapped(logicalId) } ?: return null
        val raw = int(m, w.propertyId) ?: return null
        return runCatching {
            w.idIface.getMethod("getPropertyAdaptValue", Integer.TYPE).invoke(w.idObject, raw) as? Int
        }.getOrNull() ?: raw
    }

    private fun resolveWrapped(logicalId: Int): Wrapped? = try {
        val carCls = Class.forName("com.ecarx.xui.adaptapi.car.Car")
        val wrapper = carCls.getMethod("createWrapper", Context::class.java).invoke(null, app)
        val iWrapper = Class.forName("com.ecarx.xui.adaptapi.car.IWrapper")
        val idObj = iWrapper.getMethod("getWrappedPropertyId", Integer.TYPE, Integer.TYPE)
            .invoke(wrapper, ECARX_ID_TYPE_FUNCTION, logicalId)
        val iface = Class.forName("com.ecarx.xui.adaptapi.car.IWrapper\$IPropertyId")
        val pid = idObj?.let { iface.getMethod("getPropertyId").invoke(it) as? Int }
        if (idObj != null && pid != null && pid != 0) {
            DiagLogger.logEvent("ECARX", "wrapper_resolved", JSONObject().put("logicalId", logicalId).put("pid", pid))
            Wrapped(pid, idObj, iface)
        } else {
            DiagLogger.logErrorOnce("ecarx_null_$logicalId", "getWrappedPropertyId retornou null/0 para $logicalId")
            null
        }
    } catch (t: Throwable) {
        DiagLogger.logErrorOnce("ecarx_err_$logicalId", "${t.javaClass.simpleName}: ${t.message}")
        null
    }

    private fun decodeSpeed(raw: Float): Float {
        val n = abs(raw).coerceIn(0f, 140f)
        // Correção do EX2: o VHAL mostra 1 km/h a menos que o painel acima de 10 km/h.
        return if (n >= 10f) (n + 1f).coerceIn(0f, 140f) else n
    }

    private fun decodeDriveMode(v: Int?): Int? = when (v) {
        P.DRV_MODE_COMFORT, P.DRV_MODE_ECO, P.DRV_MODE_SPORT -> v
        // Possíveis enums ECARX retornados em leitura passiva (0x22010101=Eco, 0x22010102=Comfort, 0x22010103=Sport)
        0x22010101 -> P.DRV_MODE_ECO
        0x22010102 -> P.DRV_MODE_COMFORT
        0x22010103 -> P.DRV_MODE_SPORT
        else -> null
    }

    private fun decodeRegen(v: Int?): String? = when (v) {
        P.REGEN_OFF -> "Desligada"
        P.REGEN_LOW, P.REGEN_CMD_LOW -> "Baixa"
        P.REGEN_MID, P.REGEN_CMD_MID -> "Média"
        P.REGEN_HIGH, P.REGEN_CMD_HIGH -> "Alta"
        P.REGEN_AUTO -> "Automática"
        else -> null
    }

    private fun decodeRegenInt(v: Int?): Int? = when (v) {
        P.REGEN_LOW, P.REGEN_CMD_LOW -> 1
        P.REGEN_MID, P.REGEN_CMD_MID -> 2
        P.REGEN_HIGH, P.REGEN_CMD_HIGH -> 3
        else -> null
    }

    private fun decodeCharge(v: Int?): Charge = when (v) {
        null -> Charge.UNKNOWN
        P.CHG_AC, P.CHG_DC -> Charge.CHARGING
        P.CHG_COMPLETE -> Charge.COMPLETE
        P.CHG_AC_SUSPEND -> Charge.SUSPENDED
        P.CHG_END, P.CHG_DC_END -> Charge.ENDED
        P.CHG_DISCHARGING -> Charge.DISCHARGING
        // No EX2, o wrapper ECARX retorna 2 (e o VHAL direto retorna 0) quando não está carregando.
        0, 2, P.CHG_NONE, P.CHG_BOOKING, P.CHG_HEATING -> Charge.IDLE
        else -> Charge.UNKNOWN
    }

    private fun decodePlug(v: Int?): Plug = when (v) {
        null -> Plug.UNKNOWN
        P.PLUG_NONE -> Plug.NONE
        P.PLUG_AC -> Plug.AC
        P.PLUG_DC -> Plug.DC
        P.PLUG_DISCHARGE -> Plug.DISCHARGE
        P.PLUG_INTEGRATION -> Plug.AC
        else -> Plug.UNKNOWN
    }

    companion object {
        private const val TAG = "CarReader"
        private const val ECARX_ID_TYPE_FUNCTION = 2
    }
}
