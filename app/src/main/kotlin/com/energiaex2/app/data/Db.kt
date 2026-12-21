package com.energiaex2.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Contadores do diagnóstico de condução de uma viagem. */
data class TripCounters(val hardAcc: Int, val hardBrk: Int, val launches: Int, val launchSum: Double, val maxKmh: Float)

data class Station(val id: String, val name: String, val price: Double, val fee: Double)

data class ChargeSession(
    val id: Long,
    val startMs: Long,
    val endMs: Long?,
    val type: String,          // "AC" ou "DC"
    val soc0: Float,
    val soc1: Float,
    val kwh: Double,
    val peakKw: Float,
    val endReason: String?,
    val stationId: String?,
    val place: String,
    val paid: Double?,
    /** Preço do kWh informado como "Viagem": vale só para esta recarga, não muda eletroposto nem contas. */
    val tripPrice: Double? = null,
) {
    val active get() = endMs == null
    fun hours(now: Long = System.currentTimeMillis()) = ((endMs ?: now) - startMs) / 3_600_000.0
}

data class ChargeSample(val tMs: Long, val powerKw: Float?, val soc: Float?, val currentA: Float?, val voltageV: Float?)

/** Energia acumulada em janela de 1 minuto (persistida no SQLite para o Monitor de Energia). */
data class EnergyBucket(
    val bucketMs: Long,
    val driveKwh: Double,
    val parkKwh: Double,
    val regenKwh: Double,
    val km: Float,
    val sec: Int,
    val socFirst: Float?,
    val socLast: Float?,
)

data class Trip(
    val id: Long,
    val startMs: Long,
    val endMs: Long?,
    val odo0: Float,
    val odo1: Float,
    val soc0: Float,
    val soc1: Float,
    val range0: Int?,
    val range1: Int?,
    val driveSec: Long,
    val ambientC: Float?,
    /** Diagnóstico de condução (contado pelo Recorder a cada segundo). */
    val hardAcc: Int = 0,
    val hardBrk: Int = 0,
    val launches: Int = 0,
    val launchSum: Double = 0.0,
    val maxKmh: Float = 0f,
    /** Energia regenerada nesta viagem (kWh), persistida a partir da versão 5 do banco. */
    val regenKwh: Float = 0f,
) {
    val km get() = (odo1 - odo0).coerceAtLeast(0f)
    /** Viagem gravada já com o diagnóstico de condução (versão 2 do banco em diante). */
    val hasDiag get() = maxKmh > 0f
    /** Aceleração média de arrancada, em km/h por segundo. */
    val launchAvg get() = if (launches > 0) launchSum / launches else null
    /** Acelerações e freadas fortes a cada 10 km. */
    val hardPer10 get() = if (km >= 1f) (hardAcc + hardBrk) / km * 10.0 else null
    val active get() = endMs == null
    val avgSpeed get() = if (driveSec > 30) km / (driveSec / 3600f) else 0f
    /** kWh pela variação da bateria. */
    val kwh get() = ((soc0 - soc1) / 100f * Energy.CAPACITY_KWH).coerceAtLeast(0f)
    /** kWh/100 km; nulo se a viagem é curta demais para a % de bateria dizer algo. */
    val cons get() = if (km >= 3f && soc0 - soc1 >= 1f) kwh / km * 100f else null
}

object Energy {
    /** Bateria útil do EX2 (kWh). */
    const val CAPACITY_KWH = 39.4f
    /** O painel no modo Padrão conta ~4,1 km para cada 1%. */
    const val PANEL_KM_PER_PCT = 4.1f
}

class Db private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "energia_ex2.db", null, 5) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE stations(id TEXT PRIMARY KEY, name TEXT NOT NULL, price REAL NOT NULL, fee REAL NOT NULL)")
        db.execSQL(
            """CREATE TABLE charges(id INTEGER PRIMARY KEY AUTOINCREMENT, start_ms INTEGER NOT NULL, end_ms INTEGER,
               type TEXT NOT NULL, soc0 REAL NOT NULL, soc1 REAL NOT NULL, kwh REAL NOT NULL, peak_kw REAL NOT NULL,
               end_reason TEXT, station_id TEXT, place TEXT NOT NULL DEFAULT '', paid REAL, trip_price REAL)"""
        )
        db.execSQL("CREATE TABLE charge_samples(charge_id INTEGER NOT NULL, t_ms INTEGER NOT NULL, power REAL, soc REAL, current REAL, voltage REAL)")
        db.execSQL("CREATE INDEX cs_idx ON charge_samples(charge_id, t_ms)")
        db.execSQL(
            """CREATE TABLE trips(id INTEGER PRIMARY KEY AUTOINCREMENT, start_ms INTEGER NOT NULL, end_ms INTEGER,
               odo0 REAL NOT NULL, odo1 REAL NOT NULL, soc0 REAL NOT NULL, soc1 REAL NOT NULL, range0 INTEGER, range1 INTEGER,
               drive_sec INTEGER NOT NULL DEFAULT 0, ambient REAL,
               hard_acc INTEGER NOT NULL DEFAULT 0, hard_brk INTEGER NOT NULL DEFAULT 0, launches INTEGER NOT NULL DEFAULT 0,
               launch_sum REAL NOT NULL DEFAULT 0, max_kmh REAL NOT NULL DEFAULT 0, regen_kwh REAL NOT NULL DEFAULT 0)"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS energy_buckets(
               bucket_ms INTEGER PRIMARY KEY, drive_kwh REAL NOT NULL DEFAULT 0, park_kwh REAL NOT NULL DEFAULT 0,
               regen_kwh REAL NOT NULL DEFAULT 0, km REAL NOT NULL DEFAULT 0, sec INTEGER NOT NULL DEFAULT 0,
               soc_first REAL, soc_last REAL)"""
        )
        db.execSQL("CREATE TABLE settings(k TEXT PRIMARY KEY, v TEXT)")
        db.execSQL("INSERT INTO settings VALUES('default_price','0.92')")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE trips ADD COLUMN hard_acc INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE trips ADD COLUMN hard_brk INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE trips ADD COLUMN launches INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE trips ADD COLUMN launch_sum REAL NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE trips ADD COLUMN max_kmh REAL NOT NULL DEFAULT 0")
        }
        if (oldVersion < 3) db.execSQL("ALTER TABLE charges ADD COLUMN trip_price REAL")
        if (oldVersion < 4) {
            db.execSQL(
                """CREATE TABLE IF NOT EXISTS energy_buckets(
                   bucket_ms INTEGER PRIMARY KEY, drive_kwh REAL NOT NULL DEFAULT 0, park_kwh REAL NOT NULL DEFAULT 0,
                   regen_kwh REAL NOT NULL DEFAULT 0, km REAL NOT NULL DEFAULT 0, sec INTEGER NOT NULL DEFAULT 0,
                   soc_first REAL, soc_last REAL)"""
            )
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE trips ADD COLUMN regen_kwh REAL NOT NULL DEFAULT 0")
        }
    }

    // ---------- avisos de mudança para a tela ----------
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version
    fun changed() { _version.value++ }

    // ---------- settings ----------
    fun setting(k: String): String? = readableDatabase.rawQuery("SELECT v FROM settings WHERE k=?", arrayOf(k)).use {
        if (it.moveToFirst()) it.getString(0) else null
    }
    fun setSetting(k: String, v: String?) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO settings(k,v) VALUES(?,?)", arrayOf(k, v)); changed()
    }
    var defaultPrice: Double
        get() = setting("default_price")?.toDoubleOrNull() ?: 0.92
        set(v) = setSetting("default_price", v.toString())

    /**
     * Eletroposto que dá o preço do kWh nas contas (gasolina x elétrico, custo da bateria, viagem).
     * null = automático (o da última recarga); "" = sem eletroposto (preço padrão); senão o id.
     */
    fun baseStationRaw(): String? = setting("base_station")
    /** O eletroposto escolhido para as contas (null se for automático ou sem eletroposto). */
    fun baseStationId(): String? = baseStationRaw()?.takeIf { it.isNotEmpty() }
    fun setBaseStation(id: String?) = setSetting("base_station", id ?: "")
    fun clearBaseStation() = setSetting("base_station", null)

    /** Valor do kWh usado nas contas. Escolhido: o do eletroposto. Automático: o da última recarga. */
    fun baseKwhPrice(): Double {
        val raw = baseStationRaw()
        if (raw != null) return if (raw.isEmpty()) defaultPrice else station(raw)?.price ?: defaultPrice
        val last = charges().firstOrNull { !it.active }
        if (last != null) {
            val st = station(last.stationId)
            last.paid?.let { if (last.kwh > 0.01) return it / last.kwh }
            return st?.price ?: defaultPrice
        }
        return defaultPrice
    }

    /**
     * Preço do kWh com base na última recarga concluída (ou tarifa padrão se ainda não houver recargas).
     * Retorna Pair(preçoPorKwh, descriçãoCurtaDaFonte).
     */
    fun lastChargeKwhPrice(): Pair<Double, String> {
        val last = charges().firstOrNull { !it.active } ?: charges().firstOrNull()
        if (last != null) {
            val st = station(last.stationId)
            val paid = last.paid
            if (paid != null && last.kwh > 0.01) {
                val label = st?.name?.let { "última carga · $it" } ?: "última carga"
                return (paid / last.kwh) to label
            }
            val tp = last.tripPrice
            if (tp != null) return tp to "última carga (viagem)"
            if (st != null) return st.price to "última carga · ${st.name}"
        }
        return baseKwhPrice() to "tarifa padrão"
    }
    /** Troca o eletroposto da recarga e, junto, o eletroposto das contas: um padrão só. */
    fun chooseChargeStation(chargeId: Long, stationId: String?) {
        setChargeStation(chargeId, stationId)
        setBaseStation(stationId)
    }

    // ---------- stations ----------
    fun stations(): List<Station> = readableDatabase.rawQuery("SELECT id,name,price,fee FROM stations ORDER BY name COLLATE NOCASE", null).use { c ->
        buildList { while (c.moveToNext()) add(Station(c.getString(0), c.getString(1), c.getDouble(2), c.getDouble(3))) }
    }
    fun station(id: String?): Station? = id?.let { sid -> stations().firstOrNull { it.id == sid } }
    fun saveStation(s: Station) {
        writableDatabase.insertWithOnConflict("stations", null, ContentValues().apply {
            put("id", s.id); put("name", s.name); put("price", s.price); put("fee", s.fee)
        }, SQLiteDatabase.CONFLICT_REPLACE); changed()
    }
    fun deleteStation(id: String) {
        writableDatabase.delete("stations", "id=?", arrayOf(id))
        writableDatabase.execSQL("UPDATE charges SET station_id=NULL WHERE station_id=?", arrayOf(id)); changed()
    }

    // ---------- charges ----------
    private fun Cursor.charge() = ChargeSession(
        getLong(0), getLong(1), if (isNull(2)) null else getLong(2), getString(3), getFloat(4), getFloat(5),
        getDouble(6), getFloat(7), getString(8), getString(9), getString(10) ?: "", if (isNull(11)) null else getDouble(11),
        if (isNull(12)) null else getDouble(12)
    )
    private val chargeCols = "id,start_ms,end_ms,type,soc0,soc1,kwh,peak_kw,end_reason,station_id,place,paid,trip_price"
    fun charges(sinceMs: Long = 0): List<ChargeSession> =
        readableDatabase.rawQuery("SELECT $chargeCols FROM charges WHERE start_ms>=? ORDER BY start_ms DESC", arrayOf(sinceMs.toString())).use { c ->
            buildList { while (c.moveToNext()) add(c.charge()) }
        }
    fun charge(id: Long): ChargeSession? = readableDatabase.rawQuery("SELECT $chargeCols FROM charges WHERE id=?", arrayOf(id.toString())).use {
        if (it.moveToFirst()) it.charge() else null
    }
    fun activeCharge(): ChargeSession? = readableDatabase.rawQuery("SELECT $chargeCols FROM charges WHERE end_ms IS NULL ORDER BY id DESC LIMIT 1", null).use {
        if (it.moveToFirst()) it.charge() else null
    }
    fun insertCharge(startMs: Long, type: String, soc: Float): Long =
        writableDatabase.insert("charges", null, ContentValues().apply {
            put("start_ms", startMs); put("type", type); put("soc0", soc); put("soc1", soc); put("kwh", 0.0); put("peak_kw", 0f)
        }).also { changed() }
    fun updateCharge(id: Long, soc1: Float, kwh: Double, peak: Float, type: String) {
        writableDatabase.execSQL("UPDATE charges SET soc1=?, kwh=?, peak_kw=?, type=? WHERE id=?", arrayOf(soc1, kwh, peak, type, id)); changed()
    }
    fun endCharge(id: Long, endMs: Long, reason: String) {
        writableDatabase.execSQL("UPDATE charges SET end_ms=?, end_reason=? WHERE id=?", arrayOf(endMs, reason, id)); changed()
    }
    fun deleteCharge(id: Long) {
        writableDatabase.delete("charges", "id=?", arrayOf(id.toString()))
        writableDatabase.delete("charge_samples", "charge_id=?", arrayOf(id.toString())); changed()
    }
    /** Escolher um eletroposto substitui a opção "Viagem" da recarga. */
    fun setChargeStation(id: Long, stationId: String?) {
        writableDatabase.execSQL("UPDATE charges SET station_id=?, trip_price=NULL WHERE id=?", arrayOf(stationId, id)); changed()
    }
    /** "Viagem": o usuário informa o kWh desta recarga sem cadastrar eletroposto. Não é fixo. */
    fun setChargeTrip(id: Long, pricePerKwh: Double) {
        writableDatabase.execSQL("UPDATE charges SET station_id=NULL, trip_price=? WHERE id=?", arrayOf(pricePerKwh, id)); changed()
    }
    fun setChargePlace(id: Long, place: String) {
        writableDatabase.execSQL("UPDATE charges SET place=? WHERE id=?", arrayOf(place, id)); changed()
    }
    fun setChargePaid(id: Long, paid: Double?) {
        writableDatabase.execSQL("UPDATE charges SET paid=? WHERE id=?", arrayOf(paid, id)); changed()
    }
    fun addSample(chargeId: Long, s: ChargeSample) {
        writableDatabase.insert("charge_samples", null, ContentValues().apply {
            put("charge_id", chargeId); put("t_ms", s.tMs); put("power", s.powerKw); put("soc", s.soc); put("current", s.currentA); put("voltage", s.voltageV)
        })
    }
    fun samples(chargeId: Long): List<ChargeSample> =
        readableDatabase.rawQuery("SELECT t_ms,power,soc,current,voltage FROM charge_samples WHERE charge_id=? ORDER BY t_ms", arrayOf(chargeId.toString())).use { c ->
            fun f(i: Int) = if (c.isNull(i)) null else c.getFloat(i)
            buildList { while (c.moveToNext()) add(ChargeSample(c.getLong(0), f(1), f(2), f(3), f(4))) }
        }

    /** Custo: valor pago > eletroposto (kWh × preço + taxa) > preço padrão. */
    fun costOf(s: ChargeSession, stations: List<Station> = stations(), defPrice: Double = defaultPrice): Double {
        s.paid?.let { return it }
        s.tripPrice?.let { return s.kwh * it }
        val st = stations.firstOrNull { it.id == s.stationId }
        return if (st != null) s.kwh * st.price + st.fee else s.kwh * defPrice
    }

    /** Custo médio do km: consumo real das viagens (kWh/km) × tarifa da fatia de carga ativa no momento. */
    fun costPerKm(sinceMs: Long = 0, currentSocPct: Float? = null): Double? {
        val done = trips(sinceMs).filter { !it.active }
        val km = done.sumOf { it.km.toDouble() }
        val kwh = done.sumOf { it.kwh.toDouble() }
        if (km < 1.0 || kwh <= 0.0) return null
        val snap = ChargeSlices.compute(this, currentSocPct)
        val price = if (snap.activeSlices.any { !it.isResidual }) snap.activePricePerKwh else baseKwhPrice()
        return kwh * price / km
    }

    // ---------- trips ----------
    private fun Cursor.trip() = Trip(
        getLong(0), getLong(1), if (isNull(2)) null else getLong(2), getFloat(3), getFloat(4), getFloat(5), getFloat(6),
        if (isNull(7)) null else getInt(7), if (isNull(8)) null else getInt(8), getLong(9), if (isNull(10)) null else getFloat(10),
        getInt(11), getInt(12), getInt(13), getDouble(14), getFloat(15), getFloat(16),
    )
    private val tripCols = "id,start_ms,end_ms,odo0,odo1,soc0,soc1,range0,range1,drive_sec,ambient,hard_acc,hard_brk,launches,launch_sum,max_kmh,regen_kwh"
    fun trips(sinceMs: Long = 0, limit: Int = 10_000): List<Trip> =
        readableDatabase.rawQuery("SELECT $tripCols FROM trips WHERE start_ms>=? ORDER BY start_ms DESC LIMIT $limit", arrayOf(sinceMs.toString())).use { c ->
            buildList { while (c.moveToNext()) add(c.trip()) }
        }
    fun activeTrip(): Trip? = readableDatabase.rawQuery("SELECT $tripCols FROM trips WHERE end_ms IS NULL ORDER BY id DESC LIMIT 1", null).use {
        if (it.moveToFirst()) it.trip() else null
    }
    fun insertTrip(startMs: Long, odo: Float, soc: Float, range: Int?, amb: Float?): Long =
        writableDatabase.insert("trips", null, ContentValues().apply {
            put("start_ms", startMs); put("odo0", odo); put("odo1", odo); put("soc0", soc); put("soc1", soc)
            put("range0", range); put("range1", range); put("ambient", amb)
        }).also { changed() }
    fun updateTrip(id: Long, odo: Float, soc: Float, range: Int?, driveSec: Long, c: TripCounters? = null, regenKwh: Float = 0f) {
        if (c == null) writableDatabase.execSQL("UPDATE trips SET odo1=?, soc1=?, range1=?, drive_sec=?, regen_kwh=? WHERE id=?", arrayOf(odo, soc, range, driveSec, regenKwh, id))
        else writableDatabase.execSQL(
            "UPDATE trips SET odo1=?, soc1=?, range1=?, drive_sec=?, hard_acc=?, hard_brk=?, launches=?, launch_sum=?, max_kmh=?, regen_kwh=? WHERE id=?",
            arrayOf(odo, soc, range, driveSec, c.hardAcc, c.hardBrk, c.launches, c.launchSum, c.maxKmh, regenKwh, id)
        )
        changed()
    }
    fun endTrip(id: Long, endMs: Long, keep: Boolean) {
        if (keep) writableDatabase.execSQL("UPDATE trips SET end_ms=? WHERE id=?", arrayOf(endMs, id))
        else writableDatabase.delete("trips", "id=?", arrayOf(id.toString()))
        changed()
    }

    // ---------- energy_buckets (Monitor de energia persistido) ----------
    // Compatível com SQLite 3.22 (Android 9 / API 28): sem sintaxe UPSERT ON CONFLICT DO UPDATE.
    fun addEnergyBucketDelta(b: EnergyBucket) {
        val wdb = writableDatabase
        wdb.beginTransaction()
        try {
            val cur = wdb.rawQuery(
                "SELECT drive_kwh,park_kwh,regen_kwh,km,sec,soc_first,soc_last FROM energy_buckets WHERE bucket_ms=?",
                arrayOf(b.bucketMs.toString())
            )
            val exists = cur.use { c ->
                if (c.moveToFirst()) {
                    val drive = c.getDouble(0) + b.driveKwh
                    val park = c.getDouble(1) + b.parkKwh
                    val regen = c.getDouble(2) + b.regenKwh
                    val km = c.getFloat(3) + b.km
                    val sec = c.getInt(4) + b.sec
                    val socFirst = if (c.isNull(5)) b.socFirst else c.getFloat(5)
                    val socLast = b.socLast ?: if (c.isNull(6)) null else c.getFloat(6)
                    wdb.execSQL(
                        "UPDATE energy_buckets SET drive_kwh=?, park_kwh=?, regen_kwh=?, km=?, sec=?, soc_first=?, soc_last=? WHERE bucket_ms=?",
                        arrayOf(drive, park, regen, km, sec, socFirst, socLast, b.bucketMs)
                    )
                    true
                } else false
            }
            if (!exists) {
                wdb.insert("energy_buckets", null, ContentValues().apply {
                    put("bucket_ms", b.bucketMs)
                    put("drive_kwh", b.driveKwh)
                    put("park_kwh", b.parkKwh)
                    put("regen_kwh", b.regenKwh)
                    put("km", b.km)
                    put("sec", b.sec)
                    if (b.socFirst != null) put("soc_first", b.socFirst)
                    if (b.socLast != null) put("soc_last", b.socLast)
                })
            }
            wdb.setTransactionSuccessful()
        } finally {
            wdb.endTransaction()
        }
    }

    fun energyBuckets(sinceMs: Long, untilMs: Long = Long.MAX_VALUE): List<EnergyBucket> =
        readableDatabase.rawQuery(
            "SELECT bucket_ms,drive_kwh,park_kwh,regen_kwh,km,sec,soc_first,soc_last FROM energy_buckets WHERE bucket_ms>=? AND bucket_ms<=? ORDER BY bucket_ms ASC",
            arrayOf(sinceMs.toString(), untilMs.toString())
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        EnergyBucket(
                            bucketMs = c.getLong(0),
                            driveKwh = c.getDouble(1),
                            parkKwh = c.getDouble(2),
                            regenKwh = c.getDouble(3),
                            km = c.getFloat(4),
                            sec = c.getInt(5),
                            socFirst = if (c.isNull(6)) null else c.getFloat(6),
                            socLast = if (c.isNull(7)) null else c.getFloat(7),
                        )
                    )
                }
            }
        }

    fun pruneEnergyBuckets(olderThanMs: Long) {
        writableDatabase.delete("energy_buckets", "bucket_ms<?", arrayOf(olderThanMs.toString()))
    }

    companion object {
        @Volatile private var inst: Db? = null
        fun get(ctx: Context): Db = inst ?: synchronized(this) { inst ?: Db(ctx.applicationContext).also { inst = it } }
    }
}
