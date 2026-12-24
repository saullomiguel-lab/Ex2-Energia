package com.energiaex2.app.car

/**
 * IDs das propriedades do VHAL do Geely EX2 (central Flyme Auto / ECARX).
 *
 * Baseado no projeto do Timóteo (https://github.com/Timoteohss/geelybattery_releases,
 * Apache-2.0) e propriedades confirmadas ao vivo no Geely EX2. Só este arquivo conhece
 * números do VHAL; o resto do app usa [CarState].
 */
object VehicleProps {
    // Bateria
    const val ED_EV_BATTERY_PERCENTAGE = 0x2140A6ED   // int, % (às vezes ×10)
    const val EV_BATTERY_LEVEL = 0x11600309           // float, % ou Wh (fallback)
    const val RANGE_REMAINING = 0x11400308            // int, km mostrados no painel

    // Condução
    const val IPKFUEL_VEHICLE_SPEED = 0x2140A258      // int, raw * 0.05625f = km/h exatos do painel
    const val PERF_VEHICLE_SPEED = 0x11600207         // float, km/h (fallback)
    const val PERF_ODOMETER = 0x11600204              // float, km
    const val GEAR_SELECTION = 0x11400400             // int, máscara P/R/N/D
    const val CURRENT_GEAR = 0x11400401
    const val IGNITION_STATE = 0x2140800B             // int, 0=OFF, 1=ACC, 2=ON/READY
    const val PHEV_DRV_MODE_SET = 0x214020D5          // int, R/W: 2=Eco, 1=Conforto, 3=Sport
    const val PHEV_DRV_MODE = 0x214020D7              // int, R: estado atual do modo de condução
    const val AP_DRIVE_MODE_SET_STATUS = 0x21403000   // int, R: fallback de status de condução
    const val IPK_AVERAGE_POWER_CONSUMPTION = 0x2140A6AA // int, (raw/10f)-20f kWh/100km

    // Modos de condução (PHEV_DRV_MODE_SET)
    const val DRV_MODE_COMFORT = 1
    const val DRV_MODE_ECO = 2
    const val DRV_MODE_SPORT = 3

    // Regeneração (escrita 1=Baixa, 2=Média, 3=Alta)
    const val REGEN_CMD_LOW = 1
    const val REGEN_CMD_MID = 2
    const val REGEN_CMD_HIGH = 3

    // Modo de autonomia do painel (EVDT_MODE): leitura 0/2 = Dinâmico, 1 = Padrão; escrita 2 = Dinâmico, 1 = Padrão
    const val EVDT_CMD_STANDARD = 1
    const val EVDT_CMD_DYNAMIC = 2

    // Ambiente
    const val AC_AMBIENT_TEMP = 0x2140A377            // int, °C = (bruto − 80) ÷ 2
    const val ENV_OUTSIDE_TEMPERATURE = 0x11600703    // float, °C (fallback)

    // Recarga (IDs diretos)
    const val CHARGING_DISCHARGING_STATE = 557871998
    const val CHARGING_PLUG_STATE = 557871753
    const val BATTERY_CHARGING_CURRENT_POWER = 606098432 // float, kW (AC)
    const val DC_CHARGING_POWER = 606105856              // float, kW (DC)
    const val CHARGING_WORK_CURRENT = 605291008          // float, A
    const val CHARGING_WORK_VOLTAGE = 605290752          // float, V
    const val CHARGING_ESTIMATED_TIME = 605291264        // float, min
    const val CHARGING_CAP = 0x2140A6E2                  // int, limite de carga %
    // Fallbacks confirmados no EX2
    const val CHARGING_AC_POWER_RAW = 0x2140A6B3         // int/float, 0,1 kW/bit (AC)
    const val CHARGING_DC_POWER_RAW = 0x2140A6B4         // int/float, kW (DC)
    const val DCHA_CHARGE_ACDC_CURRENT = 0x2160B055      // float, A (rede AC/DC)
    const val DCHA_CHARGE_ACDC_VOLT = 0x2160B056         // float, V (rede AC/DC)

    // Recarga (IDs lógicos, resolvidos pelo wrapper da ECARX)
    const val LOGICAL_CHARGE_STATE = 606100480
    const val LOGICAL_PLUG_STATE = 605225472

    // Modo de autonomia do painel (Padrão / Dinâmico): confirmado no carro 0 = Dinâmico, 1 = Padrão.
    const val EVDT_MODE = 0x2140A6CE                    // int/bool (0 = Dinâmico, 1 = Padrão)

    // Distribuição do consumo (confirmados ao vivo no EX2, somam 100%)
    const val ED_DRIVING_ENERGY_FLOW = 0x2160A6E9       // float, % Tração
    const val ED_CLIMATE_ENERGY_FLOW = 0x2160A6EA       // float, % Ar-condicionado
    const val ED_BATTERY_ENERGY_FLOW = 0x2160A6EB       // float, % Climatização da bateria
    const val ED_OTHER_ENERGY_FLOW = 0x2160A6EC         // float, % Baixa tensão / Outros

    // Nível de regeneração (confirmado ao vivo no EX2)
    const val ENERGY_REGEN_LEVEL = 0x2140A6F3           // int (1..3 ou enum ECARX)
    const val REGENCY_LEVEL = 0x2140A201                // int (fallback de leitura)
    const val REGEN_OFF = 0
    const val REGEN_LOW = 537003265
    const val REGEN_MID = 537003266
    const val REGEN_HIGH = 537003267
    const val REGEN_AUTO = 537003268

    // Bateria 12V, Ar-condicionado (HVAC) e corrente AC configurada (confirmados ao vivo no EX2)
    // Os IDs AOSP abaixo passam automaticamente pelo IProperWrapper do CarPropertyManager do carro,
    // garantindo 100% de sincronização em tempo real com o app nativo de climatização e a barra do sistema.
    const val BODY_BATTERY_U_BATT_INFO = 0x21408006     // int, décimos de Volt (ex: 137 = 13,7 V)

    // HVAC AOSP/ECARX oficiais (idênticos ao app de climatização nativo do carro)
    const val HVAC_POWER_ON_AOSP = 354419984            // 0x15200510, bool, área 5: Liga/Desliga geral do ar
    const val AREA_HVAC_POWER = 5
    const val HVAC_AC_ON_AOSP = 354419973               // 0x15200505, bool, área 117: Compressor A/C
    const val AREA_HVAC_ALL = 117
    const val HVAC_FAN_SPEED_AOSP = 356517120           // 0x15400500, int, área 5: Ventilador 0..8
    const val AREA_HVAC_FAN = 5
    const val HVAC_FAN_DIRECTION_AOSP = 356517121       // 0x15400501, int, área 1: bitmask 1=Rosto, 2=Pés, 3=Rosto+Pés, 4=Vidro, 6=Pés+Vidro
    const val AREA_HVAC_DRIVER = 1
    const val HVAC_TEMPERATURE_SET_AOSP = 358614275     // 0x15600503, float, área 1: 17.0..32.0°C
    const val HVAC_RECIRC_ON_AOSP = 354419976           // 0x15200508, bool, área 117: true=Interno, false=Externo
    const val HVAC_MAX_DEFROST_ON = 354419975           // 0x15200507, bool, área 1: Desembaçador dianteiro
    const val AREA_HVAC_MAX_DEFROST = 1
    const val HVAC_ELECTRIC_DEFROSTER_ON_AOSP = 354419988 // 0x15200514, bool, área 2: Desembaçador traseiro
    const val AREA_HVAC_REAR_DEFROST = 2
    const val HVAC_MAX_AC_ON_AOSP = 354419974           // 0x15200506, bool, área 117: Refrigeração Rápida
    const val LOGICAL_HVAC_RAPID_WARMING = 269750528    // IHvac.HVAC_FUNC_RAPID_WARMING (bool, área 117): Aquecimento Rápido

    // IDs VHAL vendor diretos de fallback (confirmados ao vivo no EX2)
    const val AC_POWER = 0x2140A625                     // int, R: 1=ON, 2=OFF
    const val ACON = 0x2140A626                         // int, fallback compressor A/C (1=ON, 2/0=OFF)
    const val HVAC_TEMPERATURE_ADJUST = 0x25401036      // int, área 1: 0..30 (17.0..32.0°C em passos de 0.5)
    const val HVAC_FAN_SPEED_ADJUST = 0x2140101F        // int, R/W: 0..8
    const val HVAC_FAN_DIRECTION = 0x21401020           // int, R/W: 0=rosto, 1=rosto+pés, 2=pés, 3=pés+vidro, 4=vidro
    const val HVAC_AC_ON = 0x21401023                   // int, R: 1=ON, 2=OFF
    const val HVAC_RECIRC_ON = 0x21401026               // int, R(area 0): 1=interno, 0=externo
    const val HVAC_DEFROSTER = 0x23401024               // int, área 1=dianteiro (1=ON,2=OFF), área 2=traseiro (1=ON,0=OFF)
    const val HVAC_ELECTRIC_DEFROSTER_ON = 0x13200514   // bool, área 2: fallback desembaçador traseiro
    const val HVAC_MAX_AC_ON = 0x2140102F               // int, R: 1=ON, 2=OFF (Refrigeração Rápida)
    const val MAX_HEAT_KEY_STATE = 0x2140A6FA           // int, R: 1=ON, 2=OFF (Aquecimento Rápido)
    const val CHARGING_AC_CURRENT_VAL = 0x2140A6D8      // int, corrente AC configurada (5..32 A)

    // Portas, Frunk, Porta-malas e Vidros
    const val FRONT_TRUNK_SWT = 0x2140B048              // int, W (em P): 1 = abrir frunk
    const val BCM_HOOD_STATUS = 0x2140801E              // int, R: 0=fechado, 1=aberto
    const val DOOR_MOVE = 0x16400B01                    // int, área 0x20000000 (traseiro) W(em P): 1=abrir/fechar
    const val AREA_TRUNK_REAR = 0x20000000
    const val BODY_DOOR_TRUNK_DOOR_POS = 0x21402013     // int, R: >0 aberto
    const val DOOR_POS_VENDOR = 0x264020A9              // int, áreas 1=FL, 4=FR, 16=RL, 64=RR (1=aberta)
    const val WINDOW_POS_READ = 0x234020AB              // int, áreas 16=FL, 64=FR, 256=RL, 1024=RR (0..100%)
    const val WINDOW_POS_WRITE = 0x13400BC0             // int, áreas 16,64,256,1024 (0=fechar, 100=abrir)

    // Atalhos rápidos do veículo (confirmados no EX2)
    const val ADAS_ACC_AUTOBRAKE_ON = 0x2140403A        // int, AEB: 1=ON, 2=OFF
    const val ADAS_HDC_CONTROL_ON = 0x21404000          // int, HDC (descida): 1=ON, 2=OFF
    const val DRIVE_ESC_ON = 0x21402001                 // int, ESC: R 1=ON, W 1=toggle
    const val DRIVE_AUTO_HOLD = 0x2140208B              // int, Auto Hold: R 1/2=ON, W 1=ON, 0=OFF
    const val BODY_WIRELESS_CHARGING_ON = 0x214020C7    // int, R(area 0): 0=ON, 1=OFF | W(area 5): 0=ON, 1=OFF (invertido!)
    const val AVM_DISPLAY_SWITCH_FROM = 0x2140A654      // int, W: 4 = abrir Câmera 360°

    // Fornecimento (V2L) — confirmados ao vivo no EX2
    const val DISCHARGING_SOC_SET = 0x2140A6DC          // int, % de proteção (R/W: 20, 30, 40, 50)
    const val DISCHARGING_SWITCH_V2L = 0x2140A6DE       // int, R: 16 = fornecendo | W: 1 = iniciar, 2 = parar
    const val OBC_STS_CC = 0x2140A800                   // int, R: 3 = cabo de descarga V2L conectado
    const val DISCHARGING_WORK_CURRENT = 0x2140A6B9     // float/int, A
    const val DISCHARGING_WORK_VOLTAGE = 0x2140A6BA     // float/int, V
    const val DISCHARGING_CURRENT_PWR = 0x2140A6BB      // float/int, kW

    // Controles de recarga e modo supereconômico (confirmados no EX2)
    const val CHARGING_AC_SWT = 0x2140A6DF              // int, W: 1 = iniciar, 2 = parar recarga AC
    const val CHARGING_DC_SWT = 0x2140A6E0              // int, W: 1 = iniciar, 2 = parar recarga DC
    const val SUPER_ENERGY_SAVING_MODE_SWT = 0x2140A6D2 // int, R/W: 1 = ligado, 2 = desligado

    // Valores de comando/estado para recarga e V2L
    const val CHG_CMD_START = 1
    const val CHG_CMD_STOP = 2
    const val V2L_STATE_ACTIVE = 16
    const val V2L_CABLE_CONNECTED = 3
    const val V2L_CMD_START = 1
    const val V2L_CMD_STOP = 2
    const val SUPER_SAVING_ON = 1
    const val SUPER_SAVING_OFF = 2

    // Valores de estado de recarga (depois do "adapt" da ECARX)
    const val CHG_NONE = 606100481
    const val CHG_AC = 606100482
    const val CHG_END = 606100483
    const val CHG_COMPLETE = 606100484
    const val CHG_HEATING = 606100485
    const val CHG_BOOKING = 606100486
    const val CHG_DISCHARGING = 606100488
    const val CHG_DC = 606100501
    const val CHG_AC_SUSPEND = 606100517
    const val CHG_DC_END = 606100518

    // Valores do plugue
    const val PLUG_NONE = 605225490
    const val PLUG_AC = 605225491
    const val PLUG_DC = 605225492
    const val PLUG_DISCHARGE = 605225494
    const val PLUG_INTEGRATION = 605225499

    // Marcha (máscara)
    const val GEAR_N = 0x1
    const val GEAR_R = 0x2
    const val GEAR_P = 0x4
    const val GEAR_D = 0x8
}
