package com.energiaex2.app.car

/** Onde os números vieram. */
enum class Source { CAR, DEMO, NONE }

enum class Plug { NONE, AC, DC, DISCHARGE, UNKNOWN }

enum class Charge { IDLE, CHARGING, COMPLETE, SUSPENDED, ENDED, DISCHARGING, FAILED, UNKNOWN }

/**
 * Foto do carro num instante. Campo nulo = o carro não informou (nunca inventamos valor).
 */
data class CarState(
    val source: Source = Source.NONE,
    val timeMs: Long = System.currentTimeMillis(),
    val soc: Float? = null,
    val panelRangeKm: Int? = null,
    val speedKmh: Float? = null,
    val odometerKm: Float? = null,
    val gear: Char? = null,
    val ambientC: Float? = null,
    val plug: Plug = Plug.UNKNOWN,
    val charge: Charge = Charge.UNKNOWN,
    val chargePowerKw: Float? = null,
    val chargeCurrentA: Float? = null,
    val chargeVoltageV: Float? = null,
    val chargeEtaMin: Float? = null,
    val chargeLimitPct: Int? = null,
    val acCurrentLimitA: Int? = null,
    val v2lProtectPct: Int? = null,
    val v2lSwitchOn: Boolean? = null,
    /** Cabo de descarga V2L conectado (OBC_STS_CC == 3). */
    val v2lCablePlugged: Boolean? = null,
    val v2lPowerKw: Float? = null,
    val v2lVoltageV: Float? = null,
    val v2lCurrentA: Float? = null,
    /** Modo Supereconômico (SUPER_ENERGY_SAVING_MODE_SWT == 1): ECO, ar desligado, máx. 90 km/h. */
    val superSavingOn: Boolean? = null,
    /** Modo de autonomia do painel (EVDT_MODE): 0 = Dinâmico, 1 = Padrão. */
    val driveModeRaw: Int? = null,
    /** Distribuição de consumo (%): Tração, Ar-condicionado, Bateria, Outros/12V. */
    val energyDrivePct: Float? = null,
    val energyClimatePct: Float? = null,
    val energyBatteryPct: Float? = null,
    val energyOtherPct: Float? = null,
    /** Nível de regeneração ("Desligada", "Baixa", "Média", "Alta", "Automática"). */
    val regenLevel: String? = null,
    /** Nível de regeneração numérico (1=Baixa, 2=Média, 3=Alta). */
    val regenLevelInt: Int? = null,
    /** Modo de condução (2=Eco, 1=Conforto, 3=Sport). */
    val driveModeSet: Int? = null,
    /** Estado da ignição (0=OFF, 1=ACC, 2=ON/READY). */
    val ignitionState: Int? = null,
    /** Tensão da bateria 12V (V). */
    val battery12vV: Float? = null,
    /** Ar-condicionado / HVAC completo. */
    val acOn: Boolean? = null,
    /** Compressor A/C ligado (HVAC_AC_ON / ACON). */
    val hvacAcCompressorOn: Boolean? = null,
    /** Temperatura selecionada no ar-condicionado em °C (17..32°C: 17..24=Frio, 25..32=Quente). */
    val hvacTempC: Float? = null,
    /** Temperatura bruta do VHAL (0..30 = 17.0..32.0°C em passos de 0.5°C). */
    val hvacTempRaw: Int? = null,
    /** Velocidade do ventilador (0..8). */
    val hvacFanSpeed: Int? = null,
    /** Direção do vento (bitmask AOSP: 1=rosto, 2=pés, 3=rosto+pés, 4=vidro, 6=vidro+pés). */
    val hvacWindDir: Int? = null,
    val hvacDefrostFront: Boolean? = null,
    val hvacDefrostRear: Boolean? = null,
    val hvacRecircOn: Boolean? = null,
    /** Refrigeração Rápida ativa. */
    val hvacMaxCoolOn: Boolean? = null,
    /** Aquecimento Rápido ativo. */
    val hvacQuickHeatOn: Boolean? = null,
    /** Portas, Frunk, Porta-malas e Vidros (individuais e agregados). */
    val frunkOpen: Boolean? = null,
    val trunkOpen: Boolean? = null,
    val anyDoorOpen: Boolean? = null,
    val anyWindowOpen: Boolean? = null,
    val doorFlOpen: Boolean? = null,
    val doorFrOpen: Boolean? = null,
    val doorRlOpen: Boolean? = null,
    val doorRrOpen: Boolean? = null,
    val winFlPct: Int? = null,
    val winFrPct: Int? = null,
    val winRlPct: Int? = null,
    val winRrPct: Int? = null,
    /** Atalhos do veículo. */
    val aebOn: Boolean? = null,
    val hdcOn: Boolean? = null,
    val escOn: Boolean? = null,
    val autoHoldOn: Boolean? = null,
    val wirelessChargeOn: Boolean? = null,
    /** Sinais CAN via Roadcast (@roadcast). */
    val roadcastConnected: Boolean = false,
    val roadcastStatus: String? = null,
    /** Potência instantânea no motor (kW): positivo = tração, negativo = regenerando. */
    val motorPowerKw: Float? = null,
    /** Tensão HV do pack de bateria (V) via CAN (BMSH_BattVolt). */
    val packVoltageV: Float? = null,
    /** Corrente HV do pack de bateria (A) via CAN (BMSH_BattCurr). */
    val packCurrentA: Float? = null,
    /** Posição do pedal do acelerador (%) via CAN (VCU_AccelPedalPosition). */
    val accelPedalPct: Float? = null,
    /** Pedal do freio acionado via CAN (ESC_BrakePedalSwitchStatus). */
    val brakePressed: Boolean? = null,
    /** Inclinação da via (%) via CAN (ESC_RoadInclnRoadIncln). */
    val roadInclinePct: Float? = null,
    /** Eficiência do carregador embarcado (OBC %): bateria ÷ tomada × 100. */
    val obcEfficiencyPct: Float? = null,
    /** Potência térmica / AC (kW) via CAN (VCU_ThermalPwrAct). */
    val thermalPowerKw: Float? = null,
) {
    val isCharging get() = charge == Charge.CHARGING
    val isDriving get() = (speedKmh ?: 0f) > 2f || gear == 'D' || gear == 'R'
    val plugged get() = plug == Plug.AC || plug == Plug.DC
    val isV2lActive get() = v2lSwitchOn == true || plug == Plug.DISCHARGE
    val isV2lCableReady get() = v2lCablePlugged == true || plug == Plug.DISCHARGE
    val hasEnergySplit get() = energyDrivePct != null || energyClimatePct != null || energyBatteryPct != null || energyOtherPct != null
    val driveModeDynamic get() = driveModeRaw?.let { it == 0 || it == 2 }
    val inPark get() = gear == 'P' || (gear == null && (speedKmh ?: 0f) < 0.5f)
}
