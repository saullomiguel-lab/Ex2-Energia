package com.energiaex2.app.data

import kotlin.math.pow
import kotlin.random.Random

/**
 * Histórico de exemplo, só na variante do emulador (DEMO). No carro o histórico
 * começa vazio e é gravado pelo [Recorder].
 */
object DemoSeed {
    fun seedOnce(db: Db) {
        if (db.setting("demo_seeded") == "1") return
        db.setSetting("demo_seeded", "1")
        val day = 86_400_000L
        val now = System.currentTimeMillis()
        val midnight = now - now % day
        db.saveStation(Station("casa", "Casa", 0.92, 0.0))
        db.saveStation(Station("centro", "Eletroposto Centro", 1.89, 3.0))
        db.saveStation(Station("shop", "Shopping Norte", 0.0, 0.0))

        data class C(val daysAgo: Int, val hour: Double, val h: Double, val type: String, val s0: Float, val s1: Float, val kwh: Double, val peak: Float, val end: String, val st: String?, val place: String)
        listOf(
            C(0, 1.2, 4.2, "AC", 31f, 100f, 27.4, 7.0f, "Chegou ao limite", "casa", "Garagem"),
            C(4, 19.1, .63, "DC", 18f, 80f, 24.8, 58f, "Encerrada no carregador", "centro", "Av. Central, 1200 · vaga 3"),
            C(6, 23.2, 3.5, "AC", 42f, 100f, 23.1, 7.0f, "Chegou ao limite", "casa", "Garagem"),
            C(9, 13.3, 1.58, "AC", 55f, 81f, 10.3, 6.9f, "Plugue retirado", "shop", "Estacionamento G2"),
            C(22, 22.75, 4.67, "AC", 24f, 100f, 30.2, 7.0f, "Chegou ao limite", null, ""),
        ).forEach { c ->
            val start = midnight - c.daysAgo * day + (c.hour * 3_600_000).toLong()
            val end = start + (c.h * 3_600_000).toLong()
            val id = db.insertCharge(start, c.type, c.s0)
            db.updateCharge(id, c.s1, c.kwh, c.peak, c.type)
            db.endCharge(id, end, c.end)
            db.setChargeStation(id, c.st)
            db.setChargePlace(id, c.place)
            val n = 60
            for (i in 0 until n) {
                val f = i / (n - 1f)
                val soc = c.s0 + (c.s1 - c.s0) * (if (c.type == "DC") 1 - (1 - f).toDouble().pow(1.6).toFloat() else f)
                val p = if (c.type == "DC") (if (f < .06f) c.peak * f / .06f else c.peak * (1 - .55f * ((soc - 45) / 40f).coerceAtLeast(0f)))
                else if (f < .03f) c.peak * f / .03f else if (f > .94f) c.peak * (1 - (f - .94f) / .06f * .85f) else c.peak * (.97f + .015f * kotlin.math.sin(i.toFloat()))
                val u = if (c.type == "DC") (if (f < .06f) 380 + 20 * f / .06f else 400 + soc * .25f) else (if (f < .05f) 385 + 10 * f / .05f else 395 + soc * .2f)
                db.addSample(id, ChargeSample(start + ((end - start) * f).toLong(), p, soc, p * 1000 / u, u))
            }
        }

        // Viagens: dias úteis casa↔trabalho e passeios no fim de semana, últimos 45 dias.
        val r = Random(7)
        var odo = 1150f
        var soc = 90f
        for (d in 45 downTo 0) {
            val base = midnight - d * day
            val wd = ((base / day + 4) % 7).toInt() // 0 = domingo
            val legs = if (wd == 0 || wd == 6) (if (r.nextFloat() < .3f) emptyList() else listOf(10.0 to (8 + r.nextFloat() * 110f)))
            else if (r.nextFloat() < .1f) emptyList() else listOf(7.8 to (10 + r.nextFloat() * 10f), 18.1 to (10 + r.nextFloat() * 10f))
            for ((hour, km) in legs) {
                val speed = if (km > 40) 85f else 32f
                val cons = (if (km > 40) 14.6f else 10.5f) * (0.85f + r.nextFloat() * 0.3f)
                val used = km * cons / 100f / Energy.CAPACITY_KWH * 100f
                if (soc - used < 15f) soc = 95f
                val start = base + (hour * 3_600_000).toLong()
                val sec = (km / speed * 3600).toLong()
                val id = db.insertTrip(start, odo, soc, (soc * 4.1f).toInt(), 28f)
                db.updateTrip(
                    id, odo + km, soc - used, ((soc - used) * 4.1f).toInt(), sec,
                    TripCounters(r.nextInt(0, 3), r.nextInt(0, 2), 2, 2 * (4.5 + r.nextFloat() * 2.0), if (km > 40) 105f + r.nextFloat() * 15f else 50f + r.nextFloat() * 10f),
                )
                db.endTrip(id, start + sec * 1000 + 120_000, keep = true)
                odo += km; soc -= used
            }
        }
    }
}
