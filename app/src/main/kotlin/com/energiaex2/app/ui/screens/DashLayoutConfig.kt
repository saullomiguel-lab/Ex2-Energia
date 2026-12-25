package com.energiaex2.app.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.energiaex2.app.R
import com.energiaex2.app.data.Db
import org.json.JSONArray
import org.json.JSONObject

/**
 * Métricas reais do espaço (em dp) medidas via BoxWithConstraints:
 * permite que cada módulo modular se reorganize automaticamente conforme
 * a largura e altura reais do slot escolhido pelo usuário — zero texto cortado!
 */
@Immutable
internal data class SlotMetrics(
    val w: Dp = 440.dp,
    val h: Dp = 210.dp,
) {
    val isShort: Boolean get() = h < 155.dp
    val isUltraShort: Boolean get() = h < 125.dp
    val isNarrow: Boolean get() = w < 370.dp
    val isWide: Boolean get() = w >= 400.dp
    val isCompact: Boolean get() = isShort || isNarrow
}

/** Categorias de módulos na bandeja do Construtor de Layout. */
@Immutable
enum class DashModuleCategory(val label: String) {
    ALL("Todos"),
    DRIVE("Condução"),
    ENERGY("Energia"),
    VEHICLE("Veículo"),
    UTILS("Utilitários"),
}

/**
 * Módulos arrastáveis disponíveis no Construtor de Layout do Dash EX2.
 * Cada módulo se adapta automaticamente ao tamanho do espaço (slot) onde for solto.
 * O usuário não é obrigado a usar todos: basta preencher cada espaço com ao menos 1 módulo.
 */
@Immutable
enum class DashModuleId(
    val id: String,
    val title: String,
    val shortTitle: String,
    val subtitle: String,
    @param:DrawableRes val iconRes: Int,
    val category: DashModuleCategory = DashModuleCategory.VEHICLE,
) {
    CLIMATE(
        id = "climate",
        title = "Climatização",
        shortTitle = "Clima",
        subtitle = "Ar-condicionado e carga ao vivo",
        iconRes = R.drawable.ic_geely_fan,
        category = DashModuleCategory.VEHICLE,
    ),
    MEDIA(
        id = "media",
        title = "Mídia & Apps",
        shortTitle = "Mídia",
        subtitle = "Volume, faixas, FM e CarPlay/AA",
        iconRes = R.drawable.ic_geely_volume,
        category = DashModuleCategory.UTILS,
    ),
    APPS(
        id = "apps",
        title = "Apps · Favoritos & Recentes",
        shortTitle = "Apps",
        subtitle = "Favoritos em cima e recentes sem repetir",
        iconRes = R.drawable.ic_geely_apps,
        category = DashModuleCategory.UTILS,
    ),
    DRIVE_VOL(
        id = "drive_vol",
        title = "Condução, 12V & Volume",
        shortTitle = "Condução",
        subtitle = "Modos, regeneração, 12V e áudio",
        iconRes = R.drawable.ic_geely_drive,
        category = DashModuleCategory.DRIVE,
    ),
    SHORTCUTS(
        id = "shortcuts",
        title = "Atalhos do veículo",
        shortTitle = "Atalhos",
        subtitle = "8 comandos rápidos (360°, vidros…)",
        iconRes = R.drawable.ic_geely_shortcuts,
        category = DashModuleCategory.VEHICLE,
    ),
    POWER_PEDAL(
        id = "power_pedal",
        title = "Potência & Pedal",
        shortTitle = "Potência kW",
        subtitle = "Tração vs regeneração, pedal e AC",
        iconRes = R.drawable.ic_geely_speed,
        category = DashModuleCategory.DRIVE,
    ),
    ENERGY_FLOW(
        id = "energy_flow",
        title = "Fluxo de Energia",
        shortTitle = "Fluxo %",
        subtitle = "Tração, clima, bateria e 12V ao vivo",
        iconRes = R.drawable.ic_geely_energia,
        category = DashModuleCategory.ENERGY,
    ),
    TRIP_COMPUTER(
        id = "trip_computer",
        title = "Computador de Bordo",
        shortTitle = "Viagem",
        subtitle = "Km, tempo, kWh/100km e custo ao vivo",
        iconRes = R.drawable.ic_geely_incline,
        category = DashModuleCategory.DRIVE,
    ),
    DOORS_WINDOWS(
        id = "doors_windows",
        title = "Portas & Vidros",
        shortTitle = "Raio-X",
        subtitle = "Status das 4 portas, tampas e vidros %",
        iconRes = R.drawable.ic_geely_windows,
        category = DashModuleCategory.VEHICLE,
    ),
    CLOCK_STOP(
        id = "clock_stop",
        title = "Relógio & Parada",
        shortTitle = "Relógio",
        subtitle = "Hora digital e contador de parada",
        iconRes = R.drawable.ic_geely_clock,
        category = DashModuleCategory.UTILS,
    ),
    WEATHER(
        id = "weather",
        title = "Clima & GPS",
        shortTitle = "Tempo",
        subtitle = "Temperatura, cidade e previsão",
        iconRes = R.drawable.ic_geely_gps,
        category = DashModuleCategory.UTILS,
    ),
    INCLINE_COMPASS(
        id = "incline_compass",
        title = "Inclinação & Bússola",
        shortTitle = "Bússola",
        subtitle = "Ângulo da via e rumo GPS",
        iconRes = R.drawable.ic_geely_compass,
        category = DashModuleCategory.DRIVE,
    ),
    SLICES(
        id = "slices",
        title = "Fatia na bateria",
        shortTitle = "Fatia R$",
        subtitle = "Valor atual carregado na bateria",
        iconRes = R.drawable.ic_geely_energia,
        category = DashModuleCategory.ENERGY,
    ),
    CONSUMPTION(
        id = "consumption",
        title = "Últimos consumos",
        shortTitle = "Consumo",
        subtitle = "Resumo das 3 últimas viagens",
        iconRes = R.drawable.ic_geely_incline,
        category = DashModuleCategory.ENERGY,
    ),
    CHARGES(
        id = "charges",
        title = "Histórico de recargas",
        shortTitle = "Recargas",
        subtitle = "Últimas cargas AC/DC e valores",
        iconRes = R.drawable.ic_geely_regen,
        category = DashModuleCategory.ENERGY,
    ),
    CALENDAR(
        id = "calendar",
        title = "Calendário de uso",
        shortTitle = "Calendário",
        subtitle = "Km rodados e recargas no mês",
        iconRes = R.drawable.ic_geely_calendar,
        category = DashModuleCategory.ENERGY,
    ),
    FUEL_SAVINGS(
        id = "fuel_savings",
        title = "Economia vs Gasolina",
        shortTitle = "Economia",
        subtitle = "R$ poupados e litros vs combustão",
        iconRes = R.drawable.ic_geely_energia,
        category = DashModuleCategory.ENERGY,
    ),
    CAN_I_REACH(
        id = "can_i_reach",
        title = "Chego lá?",
        shortTitle = "Chego lá?",
        subtitle = "SOC na chegada aos seus destinos",
        iconRes = R.drawable.ic_geely_route,
        category = DashModuleCategory.ENERGY,
    ),
    REVISIONS(
        id = "revisions",
        title = "Revisões (BR)",
        shortTitle = "Revisões",
        subtitle = "Próxima revisão Geely Brasil e preço",
        iconRes = R.drawable.ic_geely_wrench,
        category = DashModuleCategory.VEHICLE,
    ),
    PERF_TIMER(
        id = "perf_timer",
        title = "Cronômetro 0–100",
        shortTitle = "0–100",
        subtitle = "Tempos 0–50, 0–60, 0–100 e pico kW",
        iconRes = R.drawable.ic_geely_speed,
        category = DashModuleCategory.DRIVE,
    );

    companion object {
        fun fromId(raw: String): DashModuleId? = entries.firstOrNull { it.id == raw }
    }
}

@Immutable
data class DashSlotSpec(
    val id: String,
    val label: String,
    val defaultModules: List<DashModuleId>,
    val compact: Boolean = false,
    val narrow: Boolean = false,
)

@Immutable
enum class DashSkeleton(
    val code: String,
    val title: String,
    val shortTitle: String,
    val hasCarPlay: Boolean,
    val slots: List<DashSlotSpec>,
) {
    A(
        code = "A",
        title = "4 Blocos",
        shortTitle = "4 Blocos",
        hasCarPlay = false,
        slots = listOf(
            DashSlotSpec(
                id = "a_top_right",
                label = "Topo direito",
                defaultModules = listOf(DashModuleId.WEATHER),
                compact = false,
            ),
            DashSlotSpec(
                id = "a_bot_left",
                label = "Inferior esquerdo",
                defaultModules = listOf(DashModuleId.MEDIA, DashModuleId.DRIVE_VOL, DashModuleId.SHORTCUTS),
                compact = false,
            ),
            DashSlotSpec(
                id = "a_bot_right",
                label = "Inferior direito",
                defaultModules = listOf(
                    DashModuleId.CLIMATE,
                    DashModuleId.SLICES,
                    DashModuleId.INCLINE_COMPASS,
                    DashModuleId.CONSUMPTION,
                    DashModuleId.CHARGES,
                    DashModuleId.CALENDAR,
                ),
                compact = false,
            ),
        ),
    ),
    B(
        code = "B",
        title = "3 Colunas",
        shortTitle = "3 Colunas",
        hasCarPlay = false,
        slots = listOf(
            DashSlotSpec(
                id = "b_top_right",
                label = "Topo direito",
                defaultModules = listOf(DashModuleId.WEATHER),
                compact = false,
            ),
            DashSlotSpec(
                id = "b_bot_left",
                label = "Coluna esquerda",
                defaultModules = listOf(DashModuleId.MEDIA),
                compact = true,
                narrow = true,
            ),
            DashSlotSpec(
                id = "b_bot_center",
                label = "Coluna central",
                defaultModules = listOf(DashModuleId.CLIMATE, DashModuleId.DRIVE_VOL, DashModuleId.SHORTCUTS),
                compact = true,
            ),
            DashSlotSpec(
                id = "b_bot_right",
                label = "Coluna direita",
                defaultModules = listOf(
                    DashModuleId.SLICES,
                    DashModuleId.INCLINE_COMPASS,
                    DashModuleId.CONSUMPTION,
                    DashModuleId.CHARGES,
                    DashModuleId.CALENDAR,
                ),
                compact = true,
                narrow = true,
            ),
        ),
    ),
    C(
        code = "C",
        title = "Palco Amplo",
        shortTitle = "Palco",
        hasCarPlay = false,
        slots = listOf(
            DashSlotSpec(
                id = "c_top_right",
                label = "Topo direito",
                defaultModules = listOf(DashModuleId.WEATHER),
                compact = false,
            ),
            DashSlotSpec(
                id = "c_bot_left",
                label = "Inferior esquerdo",
                defaultModules = listOf(DashModuleId.MEDIA),
                compact = true,
                narrow = true,
            ),
            DashSlotSpec(
                id = "c_bot_right",
                label = "Palco amplo",
                defaultModules = listOf(
                    DashModuleId.CLIMATE,
                    DashModuleId.DRIVE_VOL,
                    DashModuleId.SHORTCUTS,
                    DashModuleId.INCLINE_COMPASS,
                    DashModuleId.SLICES,
                    DashModuleId.CONSUMPTION,
                    DashModuleId.CHARGES,
                    DashModuleId.CALENDAR,
                ),
                compact = false,
            ),
        ),
    ),
    D(
        code = "D",
        title = "Cockpit CP",
        shortTitle = "Cockpit CP",
        hasCarPlay = true,
        slots = listOf(
            DashSlotSpec(
                id = "d_bot_left",
                label = "Base esquerda",
                defaultModules = listOf(DashModuleId.CLIMATE),
                compact = true,
            ),
            DashSlotSpec(
                id = "d_bot_right",
                label = "Base direita",
                defaultModules = listOf(
                    DashModuleId.SHORTCUTS,
                    DashModuleId.WEATHER,
                    DashModuleId.INCLINE_COMPASS,
                    DashModuleId.SLICES,
                    DashModuleId.CONSUMPTION,
                    DashModuleId.CHARGES,
                    DashModuleId.CALENDAR,
                ),
                compact = true,
                narrow = true,
            ),
        ),
    ),
    E(
        code = "E",
        title = "CP + 3 Cards",
        shortTitle = "CP + 3",
        hasCarPlay = true,
        slots = listOf(
            DashSlotSpec(
                id = "e_bot_1",
                label = "Base esquerda",
                defaultModules = listOf(DashModuleId.DRIVE_VOL, DashModuleId.SHORTCUTS),
                compact = true,
            ),
            DashSlotSpec(
                id = "e_bot_2",
                label = "Base central",
                defaultModules = listOf(DashModuleId.CLIMATE),
                compact = true,
            ),
            DashSlotSpec(
                id = "e_bot_3",
                label = "Base direita",
                defaultModules = listOf(
                    DashModuleId.WEATHER,
                    DashModuleId.INCLINE_COMPASS,
                    DashModuleId.SLICES,
                    DashModuleId.CONSUMPTION,
                    DashModuleId.CHARGES,
                    DashModuleId.CALENDAR,
                ),
                compact = true,
                narrow = true,
            ),
        ),
    ),
    F(
        code = "F",
        title = "CP Máximo",
        shortTitle = "CP Máximo",
        hasCarPlay = true,
        slots = listOf(
            DashSlotSpec(
                id = "f_bot_left",
                label = "Faixa esquerda",
                defaultModules = listOf(DashModuleId.CLIMATE),
                compact = true,
            ),
            DashSlotSpec(
                id = "f_bot_right",
                label = "Faixa direita",
                defaultModules = listOf(
                    DashModuleId.SHORTCUTS,
                    DashModuleId.WEATHER,
                    DashModuleId.INCLINE_COMPASS,
                    DashModuleId.SLICES,
                    DashModuleId.CONSUMPTION,
                    DashModuleId.CHARGES,
                    DashModuleId.CALENDAR,
                ),
                compact = true,
                narrow = true,
            ),
        ),
    );

    fun defaultSlotMap(): Map<String, List<DashModuleId>> =
        slots.associate { it.id to it.defaultModules }

    companion object {
        fun fromCode(code: String?): DashSkeleton =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: A
    }
}

@Immutable
data class DashLayoutConfig(
    val skeleton: DashSkeleton,
    val slots: Map<String, List<DashModuleId>>,
    val heroOnRight: Boolean = false,
    val anchorsOnBottom: Boolean = false,
) {
    fun modulesFor(slotId: String): List<DashModuleId> {
        val list = slots[slotId]
        if (!list.isNullOrEmpty()) return list
        return skeleton.slots.firstOrNull { it.id == slotId }?.defaultModules ?: listOf(DashModuleId.WEATHER)
    }

    fun emptySlotCount(): Int = skeleton.slots.count { slots[it.id].isNullOrEmpty() }

    fun isComplete(): Boolean = emptySlotCount() == 0

    fun placedModules(): Set<DashModuleId> = slots.values.flatten().toSet()

    fun toJson(): String {
        val root = JSONObject()
        root.put("skeleton", skeleton.code)
        root.put("heroOnRight", heroOnRight)
        root.put("anchorsOnBottom", anchorsOnBottom)
        val obj = JSONObject()
        skeleton.slots.forEach { spec ->
            val arr = JSONArray()
            (slots[spec.id] ?: emptyList()).forEach { arr.put(it.id) }
            obj.put(spec.id, arr)
        }
        root.put("slots", obj)
        return root.toString()
    }

    companion object {
        const val KEY_CONFIG = "dash_layout_config"
        const val KEY_LAYOUT = "dash_layout"

        fun defaultFor(skeleton: DashSkeleton): DashLayoutConfig =
            DashLayoutConfig(skeleton, skeleton.defaultSlotMap())

        fun load(db: Db): DashLayoutConfig {
            val savedCode = db.setting(KEY_LAYOUT) ?: "A"
            val raw = db.setting(KEY_CONFIG)
            if (raw.isNullOrBlank()) return defaultFor(DashSkeleton.fromCode(savedCode))
            return parse(raw, fallbackCode = savedCode)
        }

        fun parse(raw: String, fallbackCode: String = "A"): DashLayoutConfig {
            return runCatching {
                val root = JSONObject(raw)
                val skel = DashSkeleton.fromCode(root.optString("skeleton", fallbackCode))
                val heroOnRight = root.optBoolean("heroOnRight", false)
                val anchorsOnBottom = root.optBoolean("anchorsOnBottom", false)
                val slotsObj = root.optJSONObject("slots") ?: return defaultFor(skel)
                val map = LinkedHashMap<String, List<DashModuleId>>()
                skel.slots.forEach { spec ->
                    val arr = slotsObj.optJSONArray(spec.id)
                    val list = mutableListOf<DashModuleId>()
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val m = DashModuleId.fromId(arr.optString(i))
                            if (m != null && m !in list) list += m
                        }
                    }
                    map[spec.id] = if (list.isNotEmpty()) list else spec.defaultModules
                }
                DashLayoutConfig(skel, map, heroOnRight = heroOnRight, anchorsOnBottom = anchorsOnBottom)
            }.getOrElse { defaultFor(DashSkeleton.fromCode(fallbackCode)) }
        }

        fun save(db: Db, config: DashLayoutConfig) {
            db.setSetting(KEY_LAYOUT, config.skeleton.code)
            db.setSetting(KEY_CONFIG, config.toJson())
        }
    }
}
