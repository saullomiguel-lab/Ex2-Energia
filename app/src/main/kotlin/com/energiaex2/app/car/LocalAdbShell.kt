package com.energiaex2.app.car

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Cliente ADB minimalista para executar comandos shell no adbd root local
 * (127.0.0.1:5555) da central EX2. Baseado no projeto do Timóteo
 * (https://github.com/Timoteohss/geelybattery_releases, Apache-2.0).
 */
internal class LocalAdbShell(
    private val host: String = DEFAULT_HOST,
    private val port: Int = DEFAULT_PORT,
) {
    fun execute(command: String, ioTimeoutMs: Int = IO_TIMEOUT_MS): String {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            socket.soTimeout = ioTimeoutMs

            val input = DataInputStream(socket.getInputStream())
            val output = DataOutputStream(socket.getOutputStream())
            writePacket(
                output,
                AdbPacket(
                    command = A_CNXN,
                    arg0 = ADB_VERSION,
                    arg1 = MAX_ADB_PAYLOAD,
                    payload = "host::energiaex2-roadcast\u0000".toByteArray(),
                )
            )

            val handshake = readPacket(input)
            when (handshake.command) {
                A_CNXN -> check(handshake.payload.toString(Charsets.UTF_8).contains("shell_v2")) {
                    "ADB local não suporta shell_v2"
                }
                A_AUTH -> error("ADB local pediu autenticação")
                else -> error("Handshake ADB inesperado: ${handshake.commandName}")
            }

            val localId = 1
            writePacket(
                output,
                AdbPacket(
                    command = A_OPEN,
                    arg0 = localId,
                    arg1 = 0,
                    payload = "shell,v2,raw:$command\u0000".toByteArray(),
                )
            )

            var remoteId = 0
            val out = ByteArrayOutputStream()
            val decoder = ShellV2Decoder { ch, payload ->
                if (ch == SHELL_STDOUT || ch == SHELL_STDERR) {
                    val rem = MAX_OUTPUT_BYTES - out.size()
                    if (rem > 0) out.write(payload, 0, payload.size.coerceAtMost(rem))
                }
            }
            while (true) {
                val pkt = readPacket(input)
                when (pkt.command) {
                    A_OKAY -> remoteId = pkt.arg0
                    A_WRTE -> {
                        remoteId = pkt.arg0
                        decoder.accept(pkt.payload)
                        writePacket(output, AdbPacket(A_OKAY, localId, remoteId))
                    }
                    A_CLSE -> {
                        decoder.finish()
                        writePacket(output, AdbPacket(A_CLSE, localId, pkt.arg0))
                        return out.toString(Charsets.UTF_8.name()).trim()
                    }
                    else -> error("Pacote ADB inesperado: ${pkt.commandName}")
                }
            }
        }
    }

    private class ShellV2Decoder(private val onPacket: (channel: Int, payload: ByteArray) -> Unit) {
        private var pending = ByteArray(0)
        fun accept(bytes: ByteArray) {
            check(pending.size + bytes.size <= MAX_SHELL_BUFFER_BYTES) { "Resposta shell_v2 excedeu limite" }
            pending += bytes
            var offset = 0
            while (pending.size - offset >= SHELL_HEADER_BYTES) {
                val ch = pending[offset].toUByte().toInt()
                val len = ByteBuffer.wrap(pending, offset + 1, 4).order(ByteOrder.LITTLE_ENDIAN).int
                require(len in 0..MAX_SHELL_PACKET_BYTES) { "Tamanho shell_v2 inválido: $len" }
                val pktBytes = SHELL_HEADER_BYTES + len
                if (pending.size - offset < pktBytes) break
                onPacket(ch, pending.copyOfRange(offset + SHELL_HEADER_BYTES, offset + pktBytes))
                offset += pktBytes
            }
            if (offset > 0) pending = pending.copyOfRange(offset, pending.size)
        }
        fun finish() {
            check(pending.isEmpty()) { "Resposta shell_v2 truncada" }
        }
    }

    private data class AdbPacket(
        val command: Int,
        val arg0: Int = 0,
        val arg1: Int = 0,
        val payload: ByteArray = ByteArray(0),
    ) {
        val commandName: String
            get() = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(command).array().toString(Charsets.US_ASCII)
    }

    private fun writePacket(output: DataOutputStream, pkt: AdbPacket) {
        require(pkt.payload.size <= MAX_ADB_PAYLOAD) { "Payload ADB excede limite" }
        val hdr = ByteBuffer.allocate(ADB_HEADER_BYTES)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(pkt.command)
            .putInt(pkt.arg0)
            .putInt(pkt.arg1)
            .putInt(pkt.payload.size)
            .putInt(checksum(pkt.payload))
            .putInt(pkt.command xor -1)
            .array()
        output.write(hdr)
        output.write(pkt.payload)
        output.flush()
    }

    private fun readPacket(input: DataInputStream): AdbPacket {
        val hdrBytes = ByteArray(ADB_HEADER_BYTES)
        input.readFully(hdrBytes)
        val hdr = ByteBuffer.wrap(hdrBytes).order(ByteOrder.LITTLE_ENDIAN)
        val cmd = hdr.int
        val arg0 = hdr.int
        val arg1 = hdr.int
        val len = hdr.int
        val csum = hdr.int
        val magic = hdr.int
        require(magic == (cmd xor -1)) { "Magic ADB inválido" }
        require(len in 0..MAX_ADB_PAYLOAD) { "Tamanho ADB inválido: $len" }
        val payload = ByteArray(len)
        input.readFully(payload)
        require(csum == 0 || csum == checksum(payload)) { "Checksum ADB inválido" }
        return AdbPacket(cmd, arg0, arg1, payload)
    }

    private fun checksum(payload: ByteArray): Int =
        payload.fold(0) { sum, b -> sum + b.toUByte().toInt() }

    companion object {
        private const val DEFAULT_HOST = "127.0.0.1"
        private const val DEFAULT_PORT = 5555
        private const val CONNECT_TIMEOUT_MS = 2_000
        private const val IO_TIMEOUT_MS = 5_000
        private const val MAX_OUTPUT_BYTES = 64 * 1024
        private const val A_CNXN = 0x4e584e43
        private const val A_OPEN = 0x4e45504f
        private const val A_OKAY = 0x59414b4f
        private const val A_CLSE = 0x45534c43
        private const val A_WRTE = 0x45545257
        private const val A_AUTH = 0x48545541
        private const val ADB_VERSION = 0x01000001
        private const val ADB_HEADER_BYTES = 24
        private const val MAX_ADB_PAYLOAD = 4096
        private const val SHELL_STDOUT = 1
        private const val SHELL_STDERR = 2
        private const val SHELL_HEADER_BYTES = 5
        private const val MAX_SHELL_PACKET_BYTES = 64 * 1024
        private const val MAX_SHELL_BUFFER_BYTES = MAX_SHELL_PACKET_BYTES + SHELL_HEADER_BYTES
    }
}
