package com.energiaex2.app.car

import android.content.Context
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.util.Log
import com.energiaex2.app.BuildConfig
import com.energiaex2.app.data.DiagLogger
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.abs

/** Snapshot thread-safe dos sinais CAN lidos do daemon Roadcast (@roadcast). */
data class RoadcastData(
    val connected: Boolean = false,
    val status: String = "inativo",
    val signalCount: Int = 0,
    val motorPowerKw: Float? = null,
    val packVoltageV: Float? = null,
    val packCurrentA: Float? = null,
    val bmsSocPct: Float? = null,
    val accelPedalPct: Float? = null,
    val brakePressed: Boolean? = null,
    val roadInclinePct: Float? = null,
    val obcInVoltageV: Float? = null,
    val obcInCurrentA: Float? = null,
    val thermalPowerKw: Float? = null,
)

/**
 * Supervisa o daemon `roadcastd` (via ADB local 127.0.0.1:5555) e mantém um cliente
 * Kotlin puro conectado ao socket abstrato `@roadcast` (protocolo v3, Apache-2.0).
 *
 * Não usa JNI nem NDK; roda em thread daemon dedicada e nunca bloqueia a UI ou o VHAL.
 */
object RoadcastManager {
    private const val TAG = "RoadcastManager"
    private const val ASSET_NAME = "roadcastd"
    private const val REMOTE_PATH = "/data/local/tmp/roadcastd"
    private const val SOCKET_ABSTRACT = "roadcast"
    private const val DEFAULT_HZ = 60

    // Protocolo Roadcast v3 (Big-Endian)
    private const val MAGIC = 0x52444354
    private const val PROTO_VER = 3
    private const val HEADER_SIZE = 32
    private const val MAX_PAYLOAD = 65536
    private const val MSG_HELLO = 1
    private const val MSG_WELCOME = 2
    private const val MSG_GET_SNAPSHOT = 3
    private const val MSG_SNAPSHOT = 4
    private const val MSG_SUBSCRIBE_ALL = 5
    private const val MSG_HEARTBEAT = 7
    private const val MSG_RESYNC_REQUIRED = 8
    private const val MSG_SUBSCRIBED = 9
    private const val MSG_GET_SCHEMA = 12
    private const val MSG_SCHEMA_CHUNK = 13
    private const val MSG_GET_SIGNAL_SNAPSHOT = 14
    private const val MSG_SIGNAL_SNAPSHOT_CHUNK = 15
    private const val MSG_SIGNAL_UPDATE_BATCH = 16
    private const val CAP_RAW_CAN = 1
    private const val CAP_DECODED_CAN = 2
    private const val OBS_VALID = 2
    private const val SCHEMA_CHUNK_PREFIX = 24
    private const val SCHEMA_ENTRY_FIXED = 44
    private const val BATCH_PREFIX = 20
    private const val SIGNAL_WIRE_SIZE = 40

    // Nomes dos sinais no DBC do EX2 (roadcast/data/dbc.json)
    private const val SIG_DRV_PWR = "VCU_DrvPwrAct"
    private const val SIG_TOT_DRV_PWR = "TotDrvPwrAct"
    private const val SIG_BATT_VOLT = "BMSH_BattVolt"
    private const val SIG_BATT_CURR = "BMSH_BattCurr"
    private const val SIG_BATT_SOC = "BMSH_BattSOC"
    private const val SIG_ACCEL_PEDAL = "VCU_AccelPedalPosition"
    private const val SIG_BRAKE_PEDAL = "ESC_BrakePedalSwitchStatus"
    private const val SIG_ROAD_INCLINE = "ESC_RoadInclnRoadIncln"
    private const val SIG_OBC_VOLT = "OBC_uInAct"
    private const val SIG_OBC_CURR = "OBC_iInAct"
    private const val SIG_THERMAL_PWR = "VCU_ThermalPwrAct"

    private val TARGET_SIGNALS = setOf(
        SIG_DRV_PWR, SIG_TOT_DRV_PWR, SIG_BATT_VOLT, SIG_BATT_CURR, SIG_BATT_SOC,
        SIG_ACCEL_PEDAL, SIG_BRAKE_PEDAL, SIG_ROAD_INCLINE, SIG_OBC_VOLT, SIG_OBC_CURR, SIG_THERMAL_PWR,
    )

    private val adb = LocalAdbShell()
    private val shaPattern = Regex("^[0-9a-fA-F]{64}$")

    @Volatile private var started = false
    @Volatile private var installedOk = false
    @Volatile private var latest = RoadcastData()
    private val dataLock = Any()

    // Cache interno de valores decodificados
    private var idxMap: Map<String, Int> = emptyMap()
    private var phys = DoubleArray(0)
    private var valid = BooleanArray(0)
    private var totalSignals = 0
    private var lastAliveMs = 0L

    fun current(): RoadcastData {
        val snap = latest
        if (!snap.connected) return snap
        if (System.currentTimeMillis() - lastAliveMs > 10_000L) {
            return snap.copy(connected = false, status = "sem resposta (reconectando)")
        }
        return snap
    }

    @Synchronized
    fun start(context: Context) {
        if (started || BuildConfig.DEMO) return
        started = true
        val app = context.applicationContext
        Thread({ runLoop(app) }, "roadcast-client").apply {
            isDaemon = true
            start()
        }
    }

    private fun runLoop(app: Context) {
        var backoffMs = 3_000L
        while (true) {
            try {
                if (!probeSocket()) {
                    latest = RoadcastData(connected = false, status = "iniciando daemon…")
                    ensureDaemonRunning(app)
                }
                if (probeSocket()) {
                    backoffMs = 3_000L
                    connectAndStream()
                } else {
                    latest = RoadcastData(connected = false, status = "aguardando @roadcast")
                }
            } catch (t: Throwable) {
                val msg = "${t.javaClass.simpleName}: ${t.message}"
                Log.w(TAG, "Roadcast falhou: $msg")
                DiagLogger.logErrorOnce("roadcast_loop_${t.javaClass.simpleName}", msg)
                latest = RoadcastData(connected = false, status = "indisponível (${t.javaClass.simpleName})")
            }
            try {
                Thread.sleep(backoffMs)
            } catch (_: InterruptedException) {
                return
            }
            backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
        }
    }

    private fun probeSocket(): Boolean {
        val s = LocalSocket()
        return try {
            s.connect(LocalSocketAddress(SOCKET_ABSTRACT, LocalSocketAddress.Namespace.ABSTRACT))
            true
        } catch (_: Exception) {
            false
        } finally {
            runCatching { s.close() }
        }
    }

    private fun ensureDaemonRunning(app: Context) {
        installIfNeeded(app)
        val launchCmd = "if [ ! -x $REMOTE_PATH ]; then echo RC_MISSING; else " +
            "pids=\$(pidof roadcastd 2>/dev/null); [ -z \"\$pids\" ] || kill \$pids; " +
            "sleep 1; " +
            "nohup $REMOTE_PATH --hz $DEFAULT_HZ --socket @$SOCKET_ABSTRACT </dev/null >/dev/null 2>&1 & " +
            "echo RC_LAUNCHED; fi"
        val out = adb.execute(launchCmd)
        DiagLogger.logEvent("ROADCAST", "launch", JSONObject().put("out", out.take(200)))
        if (out.contains("RC_MISSING")) {
            installedOk = false
            installIfNeeded(app)
            adb.execute(launchCmd)
        }
        var waitMs = 100L
        repeat(8) {
            if (probeSocket()) return
            Thread.sleep(waitMs)
            waitMs = (waitMs * 2).coerceAtMost(500L)
        }
    }

    private fun installIfNeeded(app: Context) {
        if (installedOk) return
        val assetSha = app.assets.open(ASSET_NAME).use { input ->
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }
        val remoteSha = parseSha256(adb.execute("sha256sum $REMOTE_PATH 2>/dev/null"))
        if (remoteSha == assetSha) {
            installedOk = true
            return
        }
        val staging = File(app.cacheDir, "$ASSET_NAME.install")
        try {
            app.assets.open(ASSET_NAME).use { inp ->
                staging.outputStream().use { out -> inp.copyTo(out) }
            }
            val tmp = "$REMOTE_PATH.new"
            val qPath = staging.absolutePath.replace("'", "'\"'\"'")
            val cmd = "for pid in \$(pidof roadcastd 2>/dev/null); do kill \"\$pid\"; done; " +
                "sleep 1; rm -f $tmp; " +
                "if cp '$qPath' $tmp; then chown root:root $tmp; chmod 0755 $tmp; " +
                "d=\$(sha256sum $tmp 2>/dev/null | cut -d' ' -f1); " +
                "if [ \"\$d\" = \"$assetSha\" ]; then mv -f $tmp $REMOTE_PATH; echo \"\$d  $REMOTE_PATH\"; " +
                "else rm -f $tmp; echo RC_BAD_SHA; fi; else echo RC_CP_FAIL; fi"
            val res = adb.execute(cmd)
            val got = parseSha256(res)
            check(got == assetSha) { "Falha ao instalar roadcastd: ${res.take(120)}" }
            installedOk = true
            DiagLogger.logEvent("ROADCAST", "installed", JSONObject().put("sha256", assetSha.take(16)))
        } finally {
            staging.delete()
        }
    }

    private fun parseSha256(output: String): String? =
        output.lineSequence()
            .flatMap { it.trim().split(Regex("\\s+")).asSequence() }
            .firstOrNull { shaPattern.matches(it) }
            ?.lowercase()

    // ---------------- Cliente protocolo v3 sobre LocalSocket ----------------
    private fun connectAndStream() {
        val sock = LocalSocket()
        try {
            sock.connect(LocalSocketAddress(SOCKET_ABSTRACT, LocalSocketAddress.Namespace.ABSTRACT))
            sock.soTimeout = 6_000
            val inp = DataInputStream(BufferedInputStream(sock.inputStream, 64 * 1024))
            val out = DataOutputStream(sock.outputStream)
            var seq = 1L

            // 1. HELLO
            val hello = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
                .putShort(PROTO_VER.toShort())
                .putShort(PROTO_VER.toShort())
                .putInt(CAP_RAW_CAN or CAP_DECODED_CAN)
                .array()
            sendMsg(out, MSG_HELLO, seq++, hello)

            // 2. WELCOME
            val (wHdr, wPay) = readMsg(inp)
            check(wHdr.type == MSG_WELCOME && wPay.size == 36) { "Esperava WELCOME, veio type=${wHdr.type}" }
            val wb = ByteBuffer.wrap(wPay).order(ByteOrder.BIG_ENDIAN)
            val hz = wb.int
            val frameCount = wb.int
            val sigCount = wb.int
            check(frameCount in 0..20_000) { "frameCount inválido: $frameCount" }
            check(sigCount in 1..20_000) { "signalCount inválido: $sigCount" }

            // 3. GET_SCHEMA em chunks
            val found = HashMap<String, Int>()
            var nextIdx = 0
            while (nextIdx < sigCount) {
                val req = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(nextIdx).array()
                sendMsg(out, MSG_GET_SCHEMA, seq++, req)
                val (sHdr, sPay) = readMsg(inp)
                check(sHdr.type == MSG_SCHEMA_CHUNK && sPay.size >= SCHEMA_CHUNK_PREFIX) {
                    "Esperava SCHEMA_CHUNK, veio type=${sHdr.type}"
                }
                val sb = ByteBuffer.wrap(sPay).order(ByteOrder.BIG_ENDIAN)
                /* schemaVer */ sb.int
                /* total */ sb.int
                val startIdx = sb.int
                val count = sb.int
                /* schemaHash */ sb.long
                var off = SCHEMA_CHUNK_PREFIX
                for (i in 0 until count) {
                    val idx = ByteBuffer.wrap(sPay, off + 8, 4).order(ByteOrder.BIG_ENDIAN).int
                    val nameLen = ByteBuffer.wrap(sPay, off + 22, 2).order(ByteOrder.BIG_ENDIAN).short.toInt() and 0xFFFF
                    val unitLen = ByteBuffer.wrap(sPay, off + 24, 2).order(ByteOrder.BIG_ENDIAN).short.toInt() and 0xFFFF
                    val name = String(sPay, off + SCHEMA_ENTRY_FIXED, nameLen, Charsets.UTF_8)
                    if (name in TARGET_SIGNALS) found[name] = idx
                    off += SCHEMA_ENTRY_FIXED + nameLen + unitLen
                }
                check(count > 0) { "SCHEMA_CHUNK vazio em $startIdx" }
                nextIdx = startIdx + count
            }

            synchronized(dataLock) {
                idxMap = found
                totalSignals = sigCount
                phys = DoubleArray(sigCount)
                valid = BooleanArray(sigCount)
            }

            // 4. GET_SNAPSHOT (frames CAN brutos — obrigatório antes de GET_SIGNAL_SNAPSHOT no roadcastd)
            var nextFrameIdx = 0
            while (nextFrameIdx < frameCount) {
                val req = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(nextFrameIdx).array()
                sendMsg(out, MSG_GET_SNAPSHOT, seq++, req)
                val (fHdr, fPay) = readMsg(inp)
                check(fHdr.type == MSG_SNAPSHOT && fPay.size >= BATCH_PREFIX) {
                    "Esperava SNAPSHOT, veio type=${fHdr.type}"
                }
                val fb = ByteBuffer.wrap(fPay).order(ByteOrder.BIG_ENDIAN)
                /* sampleSeq */ fb.long
                /* totalCount */ fb.int
                /* startIndex */ fb.int
                val count = fb.short.toInt() and 0xFFFF
                check(count > 0) { "SNAPSHOT vazio em $nextFrameIdx" }
                nextFrameIdx += count
            }

            // 5. GET_SIGNAL_SNAPSHOT em chunks
            nextIdx = 0
            while (nextIdx < sigCount) {
                val req = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(nextIdx).array()
                sendMsg(out, MSG_GET_SIGNAL_SNAPSHOT, seq++, req)
                val (bHdr, bPay) = readMsg(inp)
                check(bHdr.type == MSG_SIGNAL_SNAPSHOT_CHUNK) { "Esperava SNAPSHOT_CHUNK, veio type=${bHdr.type}" }
                val count = applySignalBatch(bPay)
                check(count > 0) { "SNAPSHOT_CHUNK vazio em $nextIdx" }
                nextIdx += count
            }

            // 6. SUBSCRIBE_ALL
            sendMsg(out, MSG_SUBSCRIBE_ALL, seq++, ByteArray(0))
            lastAliveMs = System.currentTimeMillis()
            publishSnapshot(connected = true, status = "conectado ($hz Hz · ${found.size}/${TARGET_SIGNALS.size} sinais)")
            DiagLogger.logEvent("ROADCAST", "connected", JSONObject().apply {
                put("hz", hz)
                put("signalCount", sigCount)
                put("mappedCount", found.size)
                put("mapped", found.keys.sorted().joinToString(","))
            })

            // 6. Loop contínuo
            while (true) {
                val (hdr, pay) = readMsg(inp)
                lastAliveMs = System.currentTimeMillis()
                when (hdr.type) {
                    MSG_SIGNAL_UPDATE_BATCH, MSG_SIGNAL_SNAPSHOT_CHUNK -> {
                        applySignalBatch(pay)
                        publishSnapshot(connected = true, status = "conectado ($hz Hz)")
                    }
                    MSG_HEARTBEAT, MSG_SUBSCRIBED -> {
                        // mantém vivo
                    }
                    MSG_RESYNC_REQUIRED -> {
                        DiagLogger.logEvent("ROADCAST", "resync_required", JSONObject())
                        break
                    }
                    else -> {
                        // ignora frames CAN brutos (UPDATE_BATCH) ou PONG
                    }
                }
            }
        } finally {
            runCatching { sock.close() }
        }
    }

    private fun applySignalBatch(pay: ByteArray): Int {
        if (pay.size < BATCH_PREFIX) return 0
        val bb = ByteBuffer.wrap(pay).order(ByteOrder.BIG_ENDIAN)
        /* sampleSeq */ bb.long
        /* totalCount */ bb.int
        /* startIndex */ bb.int
        val count = bb.short.toInt() and 0xFFFF
        /* pad */ bb.short
        var off = BATCH_PREFIX
        synchronized(dataLock) {
            for (i in 0 until count) {
                if (off + SIGNAL_WIRE_SIZE > pay.size) break
                val rb = ByteBuffer.wrap(pay, off, SIGNAL_WIRE_SIZE).order(ByteOrder.BIG_ENDIAN)
                val idx = rb.int
                val state = rb.get().toInt() and 0xFF
                /* calibrated */ rb.get()
                /* pad */ rb.short
                /* raw */ rb.long
                val value = rb.double
                if (idx in 0 until totalSignals) {
                    phys[idx] = value
                    valid[idx] = (state == OBS_VALID && value.isFinite())
                }
                off += SIGNAL_WIRE_SIZE
            }
        }
        return count
    }

    private fun publishSnapshot(connected: Boolean, status: String) {
        synchronized(dataLock) {
            fun read(name: String): Float? {
                val idx = idxMap[name] ?: return null
                if (idx !in 0 until totalSignals || !valid[idx]) return null
                val v = phys[idx]
                return if (v.isFinite()) v.toFloat() else null
            }

            val vPack = read(SIG_BATT_VOLT)?.takeIf { it in 100f..600f }
            val iPack = read(SIG_BATT_CURR)?.takeIf { abs(it) <= 600f }
            val drvPwr = read(SIG_DRV_PWR)?.takeIf { it in -150f..200f }
                ?: read(SIG_TOT_DRV_PWR)?.takeIf { it in -150f..200f }
                ?: if (vPack != null && iPack != null) (vPack * iPack / 1000f) else null

            val accel = read(SIG_ACCEL_PEDAL)?.takeIf { it in 0f..100f }
            val brake = read(SIG_BRAKE_PEDAL)?.let { it >= 0.5f }
            val incline = read(SIG_ROAD_INCLINE)?.takeIf { it in -45f..45f }
            val obcV = read(SIG_OBC_VOLT)?.takeIf { it in 50f..500f }
            val obcI = read(SIG_OBC_CURR)?.takeIf { it in 0f..100f }
            val thermal = read(SIG_THERMAL_PWR)?.takeIf { it in 0f..20f }
            val bmsSoc = read(SIG_BATT_SOC)?.takeIf { it in 0f..100f }

            latest = RoadcastData(
                connected = connected,
                status = status,
                signalCount = totalSignals,
                motorPowerKw = drvPwr,
                packVoltageV = vPack,
                packCurrentA = iPack,
                bmsSocPct = bmsSoc,
                accelPedalPct = accel,
                brakePressed = brake,
                roadInclinePct = incline,
                obcInVoltageV = obcV,
                obcInCurrentA = obcI,
                thermalPowerKw = thermal,
            )
        }
    }

    private data class RcHeader(val version: Int, val type: Int, val payloadBytes: Int, val sequence: Long)

    private fun sendMsg(out: DataOutputStream, type: Int, seq: Long, payload: ByteArray) {
        val hdr = ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.BIG_ENDIAN)
            .putInt(MAGIC)
            .putShort(PROTO_VER.toShort())
            .putShort(type.toShort())
            .putInt(0)
            .putInt(payload.size)
            .putLong(seq)
            .putLong(System.nanoTime())
            .array()
        out.write(hdr)
        if (payload.isNotEmpty()) out.write(payload)
        out.flush()
    }

    private fun readMsg(inp: DataInputStream): Pair<RcHeader, ByteArray> {
        val hdrBytes = ByteArray(HEADER_SIZE)
        inp.readFully(hdrBytes)
        val bb = ByteBuffer.wrap(hdrBytes).order(ByteOrder.BIG_ENDIAN)
        val magic = bb.int
        check(magic == MAGIC) { "Magic @roadcast inválido: 0x${magic.toString(16)}" }
        val ver = bb.short.toInt() and 0xFFFF
        val type = bb.short.toInt() and 0xFFFF
        /* flags */ bb.int
        val len = bb.int
        val seq = bb.long
        /* tsNs */ bb.long
        check(len in 0..MAX_PAYLOAD) { "Payload @roadcast inválido: $len" }
        val pay = ByteArray(len)
        if (len > 0) inp.readFully(pay)
        return RcHeader(ver, type, len, seq) to pay
    }
}
