package com.energiaex2.app.model

import com.energiaex2.app.data.Energy
import kotlin.math.max
import kotlin.math.min

enum class Mode { CITY, ROAD, MIX }
enum class Terrain(val extra: Float) { FLAT(0f), ROLLING(.05f), MOUNTAIN(.12f) }
enum class ConsSource { MODEL, HISTORY, LIVE, MANUAL }

/** Cenário da calculadora de autonomia real. */
data class Scenario(
    val mode: Mode = Mode.ROAD,
    val v: Int = 110,
    val temp: Int = 30,
    val ac: Boolean = true,
    val people: Int = 2,
    val bag: Boolean = false,
    val terrain: Terrain = Terrain.FLAT,
    val rain: Boolean = false,
    val src: ConsSource = ConsSource.MODEL,
    val manual: Float = 14.9f,
    val soc: Float = 74f,
    val reserve: Int = 10,
    val dist: Int = 120,
    val panel: Int = 120,
)

data class Part(val label: String, val kwh: Float, val color: Long)

/**
 * Modelo físico simples, calibrado com testes publicados do EX2 no Brasil:
 * parte fixa + parte que cresce com o quadrado da velocidade, mais ar-condicionado,
 * peso, relevo e chuva/frio.
 */
object RangeModel {
    const val E = Energy.CAPACITY_KWH
    const val PKM = Energy.PANEL_KM_PER_PCT

    fun acKw(t: Int): Float = when {
        t < 15 -> 1.2f
        t < 20 -> 0.25f
        else -> min(1.8f, 0.3f + (t - 20) * 0.08f)
    }

    class Result(val total: Float, val parts: List<Part>)

    fun model(o: Scenario): Result {
        val acp = if (o.ac || o.temp < 15) acKw(o.temp) else 0f
        val cityB = 7.4f; val cityAc = acp * 0.6f / 32f * 100f
        fun roadB(v: Int) = 4.6f + 0.00076f * v * v
        fun roadAc(v: Int) = acp / v * 100f
        val (b, ac) = when (o.mode) {
            Mode.CITY -> cityB to cityAc
            Mode.ROAD -> roadB(o.v) to roadAc(o.v)
            Mode.MIX -> (.4f * cityB + .6f * roadB(o.v)) to (.4f * cityAc + .6f * roadAc(o.v))
        }
        val load = b * (0.015f * (o.people - 1) + if (o.bag) 0.02f else 0f)
        val ter = b * o.terrain.extra
        val wx = b * ((if (o.rain) .08f else 0f) + (if (o.temp < 15) .06f else 0f))
        return Result(
            b + ac + load + ter + wx,
            listOf(
                Part("Velocidade e rolagem", b, 0xFF3FD15F),
                Part("Ar-condicionado", ac, 0xFF5B8CFF),
                Part("Peso", load, 0xFFA27CF5),
                Part("Relevo", ter, 0xFFF5B544),
                Part("Chuva e frio", wx, 0xFF8A9099),
            )
        )
    }

    /**
     * @param histFactor quanto o consumo medido nas viagens gravadas difere do modelo (1.0 = igual).
     * @param liveCons consumo real dos últimos km (kWh/100 km), se houver.
     */
    class Calc(val c: Scenario, private val histFactor: Float?, private val liveCons: Float?) {
        fun factor(): Float {
            val m = model(c).total
            val u = when (c.src) {
                ConsSource.HISTORY -> m * (histFactor ?: 1f)
                ConsSource.LIVE -> liveCons ?: m
                ConsSource.MANUAL -> if (c.manual > 3f) c.manual else m
                ConsSource.MODEL -> m
            }
            return u / m
        }
        fun consAt(over: Scenario = c): Float = model(over).total * factor()
        fun rng(soc: Float, res: Float, cons: Float) = max(0f, E * (soc - res) / cons)
        fun arrAt(over: Scenario = c): Float = c.soc - c.dist * consAt(over) / E
        fun hours(v: Int = c.v, mode: Mode = c.mode): Float = when (mode) {
            Mode.CITY -> c.dist / 32f
            Mode.ROAD -> c.dist / (v * .92f)
            Mode.MIX -> .4f * c.dist / 32f + .6f * c.dist / (v * .92f)
        }
        /** Maior velocidade (60–130) que ainda chega com a reserva; nula se nem a 60. */
        fun bestSpeed(): Int? {
            var v = 130
            while (v >= 60) { if (arrAt(c.copy(v = v)) >= c.reserve) return v; v -= 5 }
            return null
        }
    }
}
