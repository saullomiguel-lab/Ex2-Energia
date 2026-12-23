package com.energiaex2.app.ui

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.util.Locale

data class AppLanguage(val code: String, val nativeName: String, val shortLabel: String)

val LocalAppLang = staticCompositionLocalOf { "pt" }

/**
 * Motor de internacionalização automático do Energia EX2.
 *
 * Suporta todos os 10 idiomas disponíveis na central do Geely EX2:
 * pt, en, es, fr, ru, ar, th, vi, id, zh.
 *
 * Por padrão acompanha automaticamente o idioma do sistema do carro (e reage a
 * onConfigurationChanged / onResume). O usuário também pode escolher um idioma
 * manualmente nos Ajustes do Dash ("app_lang" = "auto" ou código ISO).
 */
object I18n {
    val LANGUAGES: List<AppLanguage> = listOf(
        AppLanguage("pt", "Português", "PT"),
        AppLanguage("en", "English", "EN"),
        AppLanguage("es", "Español", "ES"),
        AppLanguage("fr", "Français", "FR"),
        AppLanguage("ru", "Русский", "RU"),
        AppLanguage("ar", "العربية", "AR"),
        AppLanguage("th", "ภาษาไทย", "TH"),
        AppLanguage("vi", "Tiếng Việt", "VI"),
        AppLanguage("id", "Bahasa Indonesia", "ID"),
        AppLanguage("zh", "中文", "ZH"),
    )

    private val SUPPORTED = LANGUAGES.map { it.code }.toSet()

    private val _code = MutableStateFlow("pt")
    val code: StateFlow<String> = _code

    @Volatile
    private var appCtx: Context? = null

    @Volatile
    private var dict: Map<String, String> = emptyMap()

    private val cache = HashMap<String, Map<String, String>>()

    fun normalizeCode(raw: String?): String {
        val c = (raw ?: "").trim().lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')
        return when (c) {
            "in" -> "id" // Android legado para Bahasa Indonesia
            in SUPPORTED -> c
            else -> "en"
        }
    }

    fun systemLanguage(context: Context, config: Configuration? = null): String {
        val cfg = config ?: context.resources.configuration
        val loc = runCatching { cfg.locales.get(0) }.getOrNull() ?: Locale.getDefault()
        return normalizeCode(loc.language)
    }

    @Synchronized
    fun sync(context: Context, prefOverride: String? = null, config: Configuration? = null) {
        val app = context.applicationContext
        appCtx = app
        val target = if (!prefOverride.isNullOrBlank() && prefOverride != "auto" && prefOverride in SUPPORTED) {
            prefOverride
        } else {
            systemLanguage(app, config)
        }
        if (target == "pt") {
            dict = emptyMap()
            _code.value = "pt"
            return
        }
        val loaded = cache[target] ?: loadAsset(app, target).also { cache[target] = it }
        dict = loaded
        _code.value = target
    }

    fun locale(): Locale = when (_code.value) {
        "pt" -> Locale.forLanguageTag("pt-BR")
        "en" -> Locale.US
        "es" -> Locale.forLanguageTag("es-ES")
        "fr" -> Locale.FRANCE
        "ru" -> Locale.forLanguageTag("ru-RU")
        "ar" -> Locale.forLanguageTag("ar")
        "th" -> Locale.forLanguageTag("th-TH")
        "vi" -> Locale.forLanguageTag("vi-VN")
        "id" -> Locale.forLanguageTag("id-ID")
        "zh" -> Locale.SIMPLIFIED_CHINESE
        else -> Locale.US
    }

    private fun loadAsset(ctx: Context, lang: String): Map<String, String> = runCatching {
        val raw = ctx.assets.open("i18n/$lang.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val json = JSONObject(raw)
        val out = HashMap<String, String>(json.length() * 2)
        val keys = json.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = json.getString(k)
        }
        out
    }.getOrElse { emptyMap() }

    /** Traduz uma string de UI (exata ou dinâmica via templates) para o idioma ativo. */
    fun t(raw: String): String {
        if (_code.value == "pt" || raw.isEmpty()) return raw
        val m = dict
        if (m.isEmpty()) return raw

        // 1. Correspondência exata O(1)
        m[raw]?.let { return it }

        // 2. Preserva espaços nas pontas se o núcleo existir no dicionário
        val trimmed = raw.trim()
        if (trimmed.length != raw.length) {
            m[trimmed]?.let {
                val lead = raw.substring(0, raw.indexOf(trimmed))
                val tail = raw.substring(lead.length + trimmed.length)
                return lead + it + tail
            }
        }

        // 3. Regras dinâmicas (strings interpoladas)
        translatePattern(raw, m)?.let { return it }

        // 4. Multi-linha: traduz cada linha separadamente
        if ('\n' in raw) {
            val parts = raw.split('\n')
            val tr = parts.map { line -> t(line) }
            if (tr != parts) return tr.joinToString("\n")
        }

        // 5. Frases compostas separadas por " · "
        if (" · " in raw) {
            val parts = raw.split(" · ")
            val tr = parts.map { seg -> m[seg] ?: translatePattern(seg, m) ?: seg }
            if (tr != parts) return tr.joinToString(" · ")
        }

        return raw
    }

    private fun tpl(m: Map<String, String>, key: String, vararg args: String): String? {
        var out = m[key] ?: return null
        args.forEachIndexed { idx, v ->
            out = out.replace("{${idx + 1}}", v)
        }
        return out
    }

    private fun translatePattern(s: String, m: Map<String, String>): String? {
        // Regras de prefixo / regex ordenadas das mais frequentes para as mais específicas
        RX_FAN.matchEntire(s)?.let { return tpl(m, "@fan", it.groupValues[1]) }
        RX_RAIN.matchEntire(s)?.let { return tpl(m, "@rain", it.groupValues[1]) }
        RX_VERSION.matchEntire(s)?.let { return tpl(m, "@version", it.groupValues[1]) }
        RX_SLICES_SUMMARY.matchEntire(s)?.let { return tpl(m, "@slicesSummary", it.groupValues[1], it.groupValues[2]) }
        RX_LAST30.matchEntire(s)?.let { return tpl(m, "@last30", it.groupValues[1]) }
        RX_LAST_KM.matchEntire(s)?.let { return tpl(m, "@lastKm", it.groupValues[1]) }
        RX_DAY_MONTH.matchEntire(s)?.let { return tpl(m, "@dayMonth", it.groupValues[1], it.groupValues[2]) }
        RX_DRIVEN_KM.matchEntire(s)?.let { return tpl(m, "@drivenKm", it.groupValues[1]) }
        RX_CHARGE_VAL.matchEntire(s)?.let {
            val v = m[it.groupValues[1]] ?: it.groupValues[1]
            return tpl(m, "@chargeVal", v)
        }
        RX_NEEDS_KWH.matchEntire(s)?.let { return tpl(m, "@needsKwh", it.groupValues[1]) }
        RX_COSTS_AT.matchEntire(s)?.let { return tpl(m, "@costsAt", it.groupValues[1], it.groupValues[2]) }
        RX_AVG_KM_COST.matchEntire(s)?.let { return tpl(m, "@avgKmCost", it.groupValues[1]) }
        RX_AVG_CONS.matchEntire(s)?.let { return tpl(m, "@avgCons", it.groupValues[1]) }
        RX_CHARGING_PCT.matchEntire(s)?.let { return tpl(m, "@chargingPct", it.groupValues[1]) }
        RX_IN_USE.matchEntire(s)?.let { return tpl(m, "@inUse", t(it.groupValues[1])) }
        RX_IN_USE_PAREN.matchEntire(s)?.let { return tpl(m, "@inUseParen", t(it.groupValues[1])) }
        RX_BATT_ARROW.matchEntire(s)?.let { return tpl(m, "@battArrow", it.groupValues[1], it.groupValues[2]) }
        RX_PWR_RANGE.matchEntire(s)?.let { return tpl(m, "@pwrRange", it.groupValues[1]) }
        RX_STARTED_SOC_LIM.matchEntire(s)?.let { return tpl(m, "@startedSocLim", it.groupValues[1], it.groupValues[2]) }
        RX_STARTED_AT_AGO.matchEntire(s)?.let { return tpl(m, "@startedAtAgo", it.groupValues[1], it.groupValues[2]) }
        RX_STARTED_TRIP_AT.matchEntire(s)?.let { return tpl(m, "@startedTripAt", it.groupValues[1]) }
        RX_PROJ_LIMIT.matchEntire(s)?.let { return tpl(m, "@projLimit", it.groupValues[1]) }
        RX_REM_LIMIT.matchEntire(s)?.let { return tpl(m, "@remLimit", it.groupValues[1]) }
        RX_UP_TO_PCT.matchEntire(s)?.let { return tpl(m, "@upToPct", it.groupValues[1]) }
        RX_LIM_PCT.matchEntire(s)?.let { return tpl(m, "@limPct", it.groupValues[1]) }
        RX_FOR_REM_KWH.matchEntire(s)?.let { return tpl(m, "@forRemKwh", it.groupValues[1]) }
        RX_TARIFF.matchEntire(s)?.let { return tpl(m, "@tariff", it.groupValues[1]) }
        RX_RATE_ONLY_THIS.matchEntire(s)?.let { return tpl(m, "@rateOnlyThis", it.groupValues[1]) }
        RX_TRIP_CHARGE_RATE.matchEntire(s)?.let { return tpl(m, "@tripChargeRate", it.groupValues[1]) }
        RX_TRIP_PAREN.matchEntire(s)?.let { return tpl(m, "@tripParen", it.groupValues[1]) }
        RX_SAVINGS_PAREN.matchEntire(s)?.let { return tpl(m, "@savingsParen", t(it.groupValues[1])) }
        RX_CONTACT_BUG.matchEntire(s)?.let { return tpl(m, "@contactBug", it.groupValues[1]) }
        RX_BASED_ON.matchEntire(s)?.let { return tpl(m, "@basedOn", it.groupValues[1], it.groupValues[2], it.groupValues[3]) }
        RX_REAL_CONS_LAST.matchEntire(s)?.let { return tpl(m, "@realConsLast", it.groupValues[1], it.groupValues[2]) }
        RX_TRIP_KM_COST.matchEntire(s)?.let { return tpl(m, "@tripKmCost", it.groupValues[1]) }
        RX_SINCE_DT.matchEntire(s)?.let { return tpl(m, "@sinceDt", it.groupValues[1]) }
        RX_CAR_SENSOR.matchEntire(s)?.let { return tpl(m, "@carSensor", it.groupValues[1]) }
        RX_READ_FROM_CAR.matchEntire(s)?.let { return tpl(m, "@readFromCar", it.groupValues[1], it.groupValues[2]) }
        RX_NO_CAR_READ.matchEntire(s)?.let { return tpl(m, "@noCarRead", it.groupValues[1]) }
        RX_CAR_PCT_PANEL.matchEntire(s)?.let { return tpl(m, "@carPctPanel", it.groupValues[1], it.groupValues[2]) }
        RX_LEFT_WITH_USED.matchEntire(s)?.let { return tpl(m, "@leftWithUsed", it.groupValues[1], it.groupValues[2]) }
        RX_ENERGY_DIST_ROW.matchEntire(s)?.let { return tpl(m, "@energyDistRow", it.groupValues[1], it.groupValues[2], it.groupValues[3], it.groupValues[4]) }
        RX_ACC_BRK.matchEntire(s)?.let { return tpl(m, "@accBrk", it.groupValues[1], it.groupValues[2]) }
        RX_DAYS_SUMMED.matchEntire(s)?.let { return tpl(m, "@daysSummed", it.groupValues[1]) }
        RX_IN_PERIOD.matchEntire(s)?.let { return tpl(m, "@inPeriod", it.groupValues[1]) }
        RX_CHARGES_RECORDED.matchEntire(s)?.let { return tpl(m, "@chargesRecorded", it.groupValues[1]) }
        RX_CHARGES_NO_ST.matchEntire(s)?.let { return tpl(m, "@chargesNoSt", it.groupValues[1]) }
        RX_STATIONS_COUNT.matchEntire(s)?.let { return tpl(m, "@stationsCount", it.groupValues[1]) }
        RX_DB_CHARGES.matchEntire(s)?.let { return tpl(m, "@dbCharges", it.groupValues[1]) }
        RX_KM_MADE.matchEntire(s)?.let { return tpl(m, "@kmMade", it.groupValues[1]) }
        RX_KM_MADE_IN_USE.matchEntire(s)?.let { return tpl(m, "@kmMadeInUse", it.groupValues[1]) }
        RX_KM_REM.matchEntire(s)?.let { return tpl(m, "@kmRem", it.groupValues[1]) }
        RX_KM_IN_TRIPS.matchEntire(s)?.let { return tpl(m, "@kmInTrips", it.groupValues[1], it.groupValues[2]) }
        RX_KWH_USED.matchEntire(s)?.let { return tpl(m, "@kwhUsed", it.groupValues[1]) }
        RX_KWH_IN_BATT.matchEntire(s)?.let { return tpl(m, "@kwhInBatt", it.groupValues[1], it.groupValues[2]) }
        RX_PCT_AT_ARRIVAL.matchEntire(s)?.let { return tpl(m, "@pctAtArrival", it.groupValues[1]) }
        RX_PCT_OF_BATT.matchEntire(s)?.let { return tpl(m, "@pctOfBatt", it.groupValues[1]) }
        RX_PCT_LESS_PANEL.matchEntire(s)?.let { return tpl(m, "@pctLessPanel", it.groupValues[1]) }
        RX_PCT_MORE_PANEL.matchEntire(s)?.let { return tpl(m, "@pctMorePanel", it.groupValues[1]) }
        RX_FREE_KM.matchEntire(s)?.let { return tpl(m, "@freeKm", it.groupValues[1]) }
        RX_TOTAL_MONEY.matchEntire(s)?.let { return tpl(m, "@totalMoney", it.groupValues[1]) }
        RX_SAVES_MONEY.matchEntire(s)?.let { return tpl(m, "@savesMoney", it.groupValues[1]) }
        RX_COSTS_MORE.matchEntire(s)?.let { return tpl(m, "@costsMore", it.groupValues[1]) }
        RX_RESERVE_PCT.matchEntire(s)?.let { return tpl(m, "@reservePct", it.groupValues[1]) }
        RX_YOU_KMH.matchEntire(s)?.let { return tpl(m, "@youKmh", it.groupValues[1]) }
        RX_ENERGY_KWH.matchEntire(s)?.let { return tpl(m, "@energyKwh", it.groupValues[1]) }
        RX_GASOLINE_L.matchEntire(s)?.let { return tpl(m, "@gasolineL", it.groupValues[1]) }
        RX_LAST_100_DAYS.matchEntire(s)?.let { return tpl(m, "@last100Days", it.groupValues[1]) }
        RX_LAST_DC.matchEntire(s)?.let { return tpl(m, "@lastDc", it.groupValues[1]) }
        RX_LAST_TRIP_HDR.matchEntire(s)?.let { return tpl(m, "@lastTripHdr", it.groupValues[1]) }
        RX_SHOWING_LAST_TRIP.matchEntire(s)?.let { return tpl(m, "@showingLastTrip", it.groupValues[1]) }
        RX_DURATION_HM.matchEntire(s)?.let { return tpl(m, "@durationHm", it.groupValues[1]) }
        RX_AVAILABLE_KM.matchEntire(s)?.let { return tpl(m, "@availableKm", it.groupValues[1]) }
        RX_USES_DEFAULT_PRICE.matchEntire(s)?.let { return tpl(m, "@usesDefaultPrice", it.groupValues[1]) }
        RX_CURVE_APPEARS.matchEntire(s)?.let { return tpl(m, "@curveAppears", it.groupValues[1]) }
        RX_WHERE_ENERGY_GOES.matchEntire(s)?.let { return tpl(m, "@whereEnergyGoes", it.groupValues[1]) }
        RX_KEEP_SPEED_ALT.matchEntire(s)?.let { return tpl(m, "@keepSpeedAlt", it.groupValues[1], it.groupValues[2], it.groupValues[3]) }
        RX_KEEP_SPEED.matchEntire(s)?.let { return tpl(m, "@keepSpeed", it.groupValues[1]) }
        RX_TO_ARRIVE_WITH.matchEntire(s)?.let { return tpl(m, "@toArriveWith", it.groupValues[1], it.groupValues[2], it.groupValues[3], it.groupValues[4]) }
        RX_REMAINING_REAL.matchEntire(s)?.let { return tpl(m, "@remainingReal", it.groupValues[1], it.groupValues[2]) }
        RX_BELOW_RESERVE.matchEntire(s)?.let { return tpl(m, "@belowReserve", it.groupValues[1], it.groupValues[2]) }
        RX_MISSING_BATT.matchEntire(s)?.let { return tpl(m, "@missingBatt", it.groupValues[1], it.groupValues[2], it.groupValues[3]) }
        RX_STOP_BEFORE.matchEntire(s)?.let { return tpl(m, "@stopBefore", it.groupValues[1]) }
        RX_PANEL_DISCOUNT.matchEntire(s)?.let { return tpl(m, "@panelDiscount", it.groupValues[1], it.groupValues[2]) }
        RX_PANEL_DISCOUNT_MORE.matchEntire(s)?.let { return tpl(m, "@panelDiscountMore", it.groupValues[1], it.groupValues[2]) }
        RX_PANEL_CONV_DESC.matchEntire(s)?.let { return tpl(m, "@panelConvDesc", it.groupValues[1], it.groupValues[2], it.groupValues[3], it.groupValues[4]) }
        RX_COMPARE_COST_20.matchEntire(s)?.let { return tpl(m, "@compareCost20", it.groupValues[1]) }
        RX_COMPARE_STATIONS.matchEntire(s)?.let { return tpl(m, "@compareStations", it.groupValues[1]) }
        RX_MONTH_PACE.matchEntire(s)?.let { return tpl(m, "@monthPace", it.groupValues[1], it.groupValues[2], it.groupValues[3], it.groupValues[4]) }
        RX_ICE_COMPARE.matchEntire(s)?.let { return tpl(m, "@iceCompare", it.groupValues[1], it.groupValues[2], it.groupValues[3], it.groupValues[4]) }
        RX_KWH_ENERGY_COST.matchEntire(s)?.let { return tpl(m, "@kwhEnergyCost", it.groupValues[1], it.groupValues[2], it.groupValues[3]) }
        RX_BATT_FROM_TO_PERIOD.matchEntire(s)?.let { return tpl(m, "@battFromToPeriod", it.groupValues[1], it.groupValues[2], t(it.groupValues[3])) }
        RX_UNTIL_RESERVE.matchEntire(s)?.let { return tpl(m, "@untilReserve", it.groupValues[1]) }
        RX_KM_TO_ZERO.matchEntire(s)?.let { return tpl(m, "@kmToZero", it.groupValues[1]) }
        RX_TIMES_BATT.matchEntire(s)?.let { return tpl(m, "@timesBatt", it.groupValues[1]) }
        RX_MONTH_YEAR.matchEntire(s)?.let {
            val mon = m[it.groupValues[1]] ?: it.groupValues[1]
            return "$mon ${it.groupValues[2]}"
        }
        RX_CAL_DAY_SELECTED.matchEntire(s)?.let {
            val wd = m[it.groupValues[1]] ?: it.groupValues[1]
            val monCap = it.groupValues[3].replaceFirstChar { c -> c.uppercase() }
            val mon = m[monCap] ?: it.groupValues[3]
            return tpl(m, "@calDaySelected", wd, it.groupValues[2], mon)
        }
        RX_CAL_DAY_SHORT.matchEntire(s)?.let {
            val wd = m[it.groupValues[1]] ?: it.groupValues[1]
            return tpl(m, "@calDayShort", wd, it.groupValues[2])
        }
        RX_DIAG_COUNTS.matchEntire(s)?.let { return tpl(m, "@diagCounts", it.groupValues[1], it.groupValues[2], it.groupValues[3]) }
        RX_AGO.matchEntire(s)?.let { return tpl(m, "@ago", it.groupValues[1]) }
        RX_PLUS_ACTIVATION.matchEntire(s)?.let { return tpl(m, "@plusActivation", it.groupValues[1]) }
        RX_FROM_TO_NOW.matchEntire(s)?.let { return tpl(m, "@fromToNow", it.groupValues[1]) }
        RX_REGEN_GAIN.matchEntire(s)?.let { return tpl(m, "@regenGain", it.groupValues[1], it.groupValues[2], it.groupValues[3], it.groupValues[4]) }
        RX_ROADCAST_STATUS.matchEntire(s)?.let { return tpl(m, "@roadcastStatus", t(it.groupValues[1])) }
        RX_ROADCAST_CONN.matchEntire(s)?.let { return tpl(m, "@roadcastConn", it.groupValues[1], it.groupValues[2]) }
        RX_AUTO_LANG.matchEntire(s)?.let { return tpl(m, "@autoLang", it.groupValues[1]) }
        RX_NOW_USES.matchEntire(s)?.let { return tpl(m, "@nowUses", it.groupValues[1], it.groupValues[2], it.groupValues[3], it.groupValues[4]) }
        RX_UPD_INSTALLED_TO_NEW.matchEntire(s)?.let { return tpl(m, "@updInstalledToNew", it.groupValues[1], it.groupValues[2]) }
        RX_UPD_INSTALLED.matchEntire(s)?.let { return tpl(m, "@updInstalled", it.groupValues[1]) }
        RX_UPD_NEW_AVAIL.matchEntire(s)?.let { return tpl(m, "@updNewAvailable", it.groupValues[1]) }
        RX_UPD_NEW_AVAIL_COLON.matchEntire(s)?.let { return tpl(m, "@updNewAvailColon", it.groupValues[1]) }
        RX_UPD_NEW_PILL.matchEntire(s)?.let { return tpl(m, "@updNewPill", it.groupValues[1]) }
        RX_UPD_DL_VER.matchEntire(s)?.let { return tpl(m, "@updDownloadingVer", it.groupValues[1]) }
        RX_UPD_INST_VER.matchEntire(s)?.let { return tpl(m, "@updInstallingVer", it.groupValues[1]) }
        RX_UPD_INST_FAIL.matchEntire(s)?.let { return tpl(m, "@updInstallFail", it.groupValues[1]) }
        RX_UPD_VER_TITLE.matchEntire(s)?.let { return tpl(m, "@updVerTitle", it.groupValues[1]) }
        RX_UPHILL_PCT.matchEntire(s)?.let { return tpl(m, "@uphillPct", it.groupValues[1]) }
        RX_DOWNHILL_PCT.matchEntire(s)?.let { return tpl(m, "@downhillPct", it.groupValues[1]) }
        RX_FLAT_PCT.matchEntire(s)?.let { return tpl(m, "@flatPct", it.groupValues[1]) }
        RX_GPS_HEADING.matchEntire(s)?.let { return tpl(m, "@gpsHeading", it.groupValues[1]) }
        RX_MISSING_SLOTS.matchEntire(s)?.let { return tpl(m, "@missingSlots", it.groupValues[1]) }
        RX_ACTIVE_MODS.matchEntire(s)?.let { return tpl(m, "@activeMods", it.groupValues[1]) }
        RX_DAY_NUM.matchEntire(s)?.let { return tpl(m, "@dayNum", it.groupValues[1]) }
        RX_LAST30_SHORT.matchEntire(s)?.let { return tpl(m, "@last30Short", it.groupValues[1]) }
        return null
    }

    private val RX_FAN = Regex("^Ventilador (\\d+)/8$")
    private val RX_RAIN = Regex("^(\\d+)% chuva$")
    private val RX_VERSION = Regex("^versão (.+)$")
    private val RX_SLICES_SUMMARY = Regex("^(\\d+) fatia\\(s\\) · (.+) kWh$")
    private val RX_LAST30 = Regex("^Últimos 30 dias: (.+) kWh$")
    private val RX_LAST_KM = Regex("^Últimos (.+) km$")
    private val RX_DAY_MONTH = Regex("^Dia (\\d+) · (.+)$")
    private val RX_DRIVEN_KM = Regex("^Rodado: (.+) km$")
    private val RX_CHARGE_VAL = Regex("^Recarga: (.+)$")
    private val RX_NEEDS_KWH = Regex("^Precisa de (.+) kWh pra ficar cheia$")
    private val RX_COSTS_AT = Regex("^custa (.+) a R\\$ (.+)/kWh ▾$")
    private val RX_AVG_KM_COST = Regex("^Custo médio do km: (.+)$")
    private val RX_AVG_CONS = Regex("^Consumo médio: (.+)$")
    private val RX_CHARGING_PCT = Regex("^Carregando · (.+)$")
    private val RX_IN_USE = Regex("^Em uso: (.+)$")
    private val RX_IN_USE_PAREN = Regex("^(.+) \\(em uso\\)$")
    private val RX_BATT_ARROW = Regex("^Bateria (.+)% → (.+)%$")
    private val RX_PWR_RANGE = Regex("^Potência \\((.+)%→100%\\)$")
    private val RX_STARTED_SOC_LIM = Regex("^Começou em (.+)% · limite (.+)%$")
    private val RX_STARTED_AT_AGO = Regex("^Começou às (.+) · há (.+)$")
    private val RX_STARTED_TRIP_AT = Regex("^Iniciada às (.+)$")
    private val RX_PROJ_LIMIT = Regex("^Projeção até (.+)%$")
    private val RX_REM_LIMIT = Regex("^Falta até o limite \\((.+)%\\)$")
    private val RX_UP_TO_PCT = Regex("^Até (.+)%$")
    private val RX_LIM_PCT = Regex("^Lim (.+)%$")
    private val RX_FOR_REM_KWH = Regex("^pelos (.+) kWh que faltam$")
    private val RX_TARIFF = Regex("^Tarifa (.+)/kWh$")
    private val RX_RATE_ONLY_THIS = Regex("^(.+)/kWh só nesta recarga$")
    private val RX_TRIP_CHARGE_RATE = Regex("^Carga de viagem · (.+)/kWh$")
    private val RX_TRIP_PAREN = Regex("^Viagem \\((.+)/kWh\\)$")
    private val RX_SAVINGS_PAREN = Regex("^Economia \\((.+)\\)$")
    private val RX_CONTACT_BUG = Regex("^Encontrou um bug ou tem alguma pergunta\\? Escreva para (.+)\\.$")
    private val RX_BASED_ON = Regex("^Baseado em (.+) km rodados \\((\\d+) viagens · (.+) kWh\\)\\.$")
    private val RX_REAL_CONS_LAST = Regex("^Consumo real dos últimos (.+) km: (.+) kWh/100 km\\.$")
    private val RX_TRIP_KM_COST = Regex("^Custo por km nesta viagem: (.+)$")
    private val RX_SINCE_DT = Regex("^Desde (.+)\\.$")
    private val RX_CAR_SENSOR = Regex("^Sensor do carro: (.+) °C$")
    private val RX_READ_FROM_CAR = Regex("^Lida do carro: (.+)% · bateria de (.+) kWh$")
    private val RX_NO_CAR_READ = Regex("^Sem leitura do carro · bateria de (.+) kWh$")
    private val RX_CAR_PCT_PANEL = Regex("^Carro: (.+)% · painel (.+) km$")
    private val RX_LEFT_WITH_USED = Regex("^Saiu com (.+)% · usou (.+)%$")
    private val RX_ENERGY_DIST_ROW = Regex("^Tração (.+)% · AC (.+)% · Bat (.+)% · Out (.+)%$")
    private val RX_ACC_BRK = Regex("^(\\d+) acel\\. · (\\d+) freadas fortes$")
    private val RX_DAYS_SUMMED = Regex("^(\\d+) dias somados$")
    private val RX_IN_PERIOD = Regex("^(\\d+) no período$")
    private val RX_CHARGES_RECORDED = Regex("^(\\d+) recargas? gravadas?$")
    private val RX_CHARGES_NO_ST = Regex("^(\\d+) recargas? sem eletroposto$")
    private val RX_STATIONS_COUNT = Regex("^(\\d+) cadastrados?$")
    private val RX_DB_CHARGES = Regex("^banco: (\\d+) recargas$")
    private val RX_KM_MADE = Regex("^(.+) km feitos$")
    private val RX_KM_MADE_IN_USE = Regex("^(.+) km · em uso$")
    private val RX_KM_REM = Regex("^~(.+) km restantes$")
    private val RX_KM_IN_TRIPS = Regex("^(.+) km em (\\d+) viagens$")
    private val RX_KWH_USED = Regex("^(.+) kWh gastos$")
    private val RX_KWH_IN_BATT = Regex("^(.+) kWh na bateria \\((.+)%\\)$")
    private val RX_PCT_AT_ARRIVAL = Regex("^(.+)% na chegada$")
    private val RX_PCT_OF_BATT = Regex("^(.+)% (?:de|da) bateria$")
    private val RX_PCT_LESS_PANEL = Regex("^(.+)% a menos que o painel$")
    private val RX_PCT_MORE_PANEL = Regex("^(.+)% a mais que o painel$")
    private val RX_FREE_KM = Regex("^(.+) km grátis$")
    private val RX_TOTAL_MONEY = Regex("^(.+) no total$")
    private val RX_SAVES_MONEY = Regex("^economiza (.+)$")
    private val RX_COSTS_MORE = Regex("^custa (.+) a mais$")
    private val RX_RESERVE_PCT = Regex("^reserva (.+)%$")
    private val RX_YOU_KMH = Regex("^você: (.+) km/h$")
    private val RX_ENERGY_KWH = Regex("^Energia · (.+) kWh$")
    private val RX_GASOLINE_L = Regex("^Gasolina · (.+) L$")
    private val RX_LAST_100_DAYS = Regex("^Última 100%: há (\\d+)d$")
    private val RX_LAST_DC = Regex("^Última recarga DC: (.+)$")
    private val RX_LAST_TRIP_HDR = Regex("^Última viagem · (.+)$")
    private val RX_SHOWING_LAST_TRIP = Regex("^Mostrando última viagem \\((.+)\\)$")
    private val RX_DURATION_HM = Regex("^Duração (.+)$")
    private val RX_AVAILABLE_KM = Regex("^Disponível ~(.+)$")
    private val RX_USES_DEFAULT_PRICE = Regex("^Usa o preço padrão de (.+)/kWh$")
    private val RX_CURVE_APPEARS = Regex("^A curva aparece depois de rodar pelo menos (\\d+) km\\.$")
    private val RX_WHERE_ENERGY_GOES = Regex("^Para onde vai a energia · (.+) kWh/100 km$")
    private val RX_KEEP_SPEED_ALT = Regex("^Dá para manter (\\d+) km/h\\. A (\\d+) km/h chegaria com (\\d+)%\\.$")
    private val RX_KEEP_SPEED = Regex("^Dá para manter (\\d+) km/h\\.$")
    private val RX_TO_ARRIVE_WITH = Regex("^Para chegar com (\\d+)%, ande no máximo a (\\d+) km/h\\. Chega com (\\d+)% e leva só (\\d+) min a mais\\.$")
    private val RX_REMAINING_REAL = Regex("^Sobram ≈ (.+) km reais · viagem de (.+)$")
    private val RX_BELOW_RESERVE = Regex("^Chega, mas abaixo da reserva de (\\d+)%\\. Sobram só ≈ (.+) km\\.$")
    private val RX_MISSING_BATT = Regex("^Faltam (\\d+)% de bateria \\(≈ (.+) kWh\\)\\. Com o que tem, anda ≈ (.+) km\\. ?$")
    private val RX_STOP_BEFORE = Regex("^Pare para carregar antes de (.+) km\\.$")
    private val RX_PANEL_DISCOUNT = Regex("^No painel, estes (\\d+) km vão descontar ≈ (.+) km\\.$")
    private val RX_PANEL_DISCOUNT_MORE = Regex("^O painel descontou (.+) km a mais do que você rodou \\((.+) km de painel por km rodado\\)\\.$")
    private val RX_PANEL_CONV_DESC = Regex("^(\\d+) km no painel ≈ (.+)% de bateria\\. Neste cenário cada 1% rende (.+) km; o painel conta (.+)\\.$")
    private val RX_COMPARE_COST_20 = Regex("^Uma recarga de 20 kWh sai por (.+)$")
    private val RX_COMPARE_STATIONS = Regex("^Quanto custaria uma recarga de (.+) kWh \\(a sua última\\) em cada eletroposto\\.$")
    private val RX_MONTH_PACE = Regex("^No ritmo dos (\\d+) primeiros dias, o mês deve fechar em ~(.+) · ~(.+) km · ~(.+) kWh carregados\\.$")
    private val RX_ICE_COMPARE = Regex("^Um carro a combustão que faz (.+) km/L, com gasolina a (.+)/L, gastaria (.+) nesses (.+) km\\. ?$")
    private val RX_KWH_ENERGY_COST = Regex("^Com o kWh a (.+) e (.+) kWh/100 km, a energia custa (.+)\\. Toque para mudar\\.$")
    private val RX_BATT_FROM_TO_PERIOD = Regex("^.*Bateria de (.+)% para (.+)%\\. (.+)$")
    private val RX_UNTIL_RESERVE = Regex("^até (\\d+)% de reserva$")
    private val RX_KM_TO_ZERO = Regex("^(.+) km até zerar$")
    private val RX_TIMES_BATT = Regex("^(.+)× a bateria$")
    private val RX_MONTH_YEAR = Regex("^(Janeiro|Fevereiro|Março|Abril|Maio|Junho|Julho|Agosto|Setembro|Outubro|Novembro|Dezembro) (\\d{4})$")
    private val RX_CAL_DAY_SELECTED = Regex("^(Domingo|Segunda-feira|Terça-feira|Quarta-feira|Quinta-feira|Sexta-feira|Sábado), (\\d+) de ([a-zç]+)$")
    private val RX_CAL_DAY_SHORT = Regex("^(Dom|Seg|Ter|Qua|Qui|Sex|Sáb), dia (\\d+)$")
    private val RX_DIAG_COUNTS = Regex("^(\\d+) viagens · (\\d+) recargas · (\\d+) postos$")
    private val RX_AGO = Regex("^há (.+)$")
    private val RX_PLUS_ACTIVATION = Regex("^(.+) \\+ (.+) de ativação$")
    private val RX_FROM_TO_NOW = Regex("^(.+) – agora$")
    private val RX_REGEN_GAIN = Regex("^Com a regeneração .*? você ganhou \\+(.+) km a mais a custo zero \\(economizou (.+) a (.+)/kWh · média (.+) kWh/100 km\\)\\.$")
    private val RX_ROADCAST_STATUS = Regex("^Roadcast: (.+)$")
    private val RX_ROADCAST_CONN = Regex("^conectado \\((\\d+) Hz · (.+) sinais\\)$")
    private val RX_AUTO_LANG = Regex("^Automático \\((.+)\\)$")
    private val RX_NOW_USES = Regex("^\"Agora\" usa (.+) kWh/100 km\\. Cidade (.+), 100 km/h (.+), 120 km/h (.+)\\.$")
    private val RX_UPD_INSTALLED_TO_NEW = Regex("^Versão instalada: v(.+) → Nova versão: v(.+)$")
    private val RX_UPD_INSTALLED = Regex("^Versão instalada: v(.+)$")
    private val RX_UPD_NEW_AVAIL = Regex("^Nova versão v(.+) disponível$")
    private val RX_UPD_NEW_AVAIL_COLON = Regex("^Nova versão disponível: v(.+)$")
    private val RX_UPD_NEW_PILL = Regex("^Nova: v(.+)$")
    private val RX_UPD_DL_VER = Regex("^Baixando a versão (.+)…$")
    private val RX_UPD_INST_VER = Regex("^Instalando a versão (.+)…$")
    private val RX_UPD_INST_FAIL = Regex("^Não deu para instalar \\((.+)\\)$")
    private val RX_UPD_VER_TITLE = Regex("^Versão (.+)$")
    private val RX_UPHILL_PCT = Regex("^Subida · \\+(.+)%$")
    private val RX_DOWNHILL_PCT = Regex("^Descida · (.+)%$")
    private val RX_FLAT_PCT = Regex("^Plano · (.+)%$")
    private val RX_GPS_HEADING = Regex("^Rumo GPS · (.+)$")
    private val RX_MISSING_SLOTS = Regex("^Faltam (\\d+)$")
    private val RX_ACTIVE_MODS = Regex("^(\\d+) módulos ativos$")
    private val RX_DAY_NUM = Regex("^Dia (\\d+)$")
    private val RX_LAST30_SHORT = Regex("^30d: (.+) kWh$")
}
