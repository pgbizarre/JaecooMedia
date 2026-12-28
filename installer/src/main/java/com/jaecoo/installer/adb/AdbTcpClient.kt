package com.jaecoo.installer.adb

import android.content.Context
import android.util.Base64
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher

/**
 * Pure Kotlin implementation of Android's ADB-over-TCP protocol (port 5555).
 * Enables APK installation & Device Owner provisioning directly from an Android phone over Wi-Fi.
 */
class AdbTcpClient(
    private val context: Context,
    private val host: String,
    private val port: Int = 5555
) : Closeable {

    private var socket: Socket? = null
    private var input: DataInputStream? = null
    private var output: BufferedOutputStream? = null
    private var peerMaxData: Int = 256 * 1024
    private var nextLocalId: Int = 1

    private val keyPair: KeyPair by lazy { loadOrGenerateRsaKeyPair() }

    private data class AdbPacket(
        val command: Int,
        val arg0: Int,
        val arg1: Int,
        val payload: ByteArray
    )

    fun connect(timeoutMs: Int = 45_000) {
        close()
        val s = Socket()
        s.connect(InetSocketAddress(host, port), 8_000)
        s.soTimeout = timeoutMs
        socket = s
        input = DataInputStream(BufferedInputStream(s.getInputStream()))
        output = BufferedOutputStream(s.getOutputStream())

        // Send initial CNXN handshake
        sendPacket(
            command = A_CNXN,
            arg0 = ADB_VERSION,
            arg1 = MAX_PAYLOAD,
            payload = "host::\u0000".toByteArray(StandardCharsets.UTF_8)
        )

        var sentPublicKey = false
        while (true) {
            val pkt = readPacket()
            when (pkt.command) {
                A_CNXN -> {
                    peerMaxData = if (pkt.arg1 > 0) pkt.arg1 else MAX_PAYLOAD
                    return
                }
                A_AUTH -> {
                    if (pkt.arg0 == ADB_AUTH_TOKEN) {
                        if (!sentPublicKey) {
                            val sig = signToken(pkt.payload, keyPair.private)
                            sendPacket(A_AUTH, ADB_AUTH_SIGNATURE, 0, sig)
                            sentPublicKey = true
                        } else {
                            val pubBytes = encodeAdbPublicKey(keyPair.public as RSAPublicKey)
                            sendPacket(A_AUTH, ADB_AUTH_RSAPUBLICKEY, 0, pubBytes)
                        }
                    }
                }
                else -> error("Unexpected ADB handshake command: 0x${pkt.command.toString(16)}")
            }
        }
    }

    fun runShell(command: String): String = runService("shell:$command")

    fun runService(service: String): String {
        val localId = nextLocalId++
        val dest = "$service\u0000".toByteArray(StandardCharsets.UTF_8)
        sendPacket(A_OPEN, localId, 0, dest)

        var remoteId = 0
        val out = ByteArrayOutputStream()
        while (true) {
            val pkt = readPacket()
            if (pkt.arg1 != localId && pkt.command != A_OPEN) {
                if (pkt.command == A_CLSE && pkt.arg1 == localId) break
                continue
            }
            when (pkt.command) {
                A_OKAY -> {
                    if (remoteId == 0) remoteId = pkt.arg0
                }
                A_WRTE -> {
                    if (remoteId == 0) remoteId = pkt.arg0
                    out.write(pkt.payload)
                    sendPacket(A_OKAY, localId, remoteId, ByteArray(0))
                }
                A_CLSE -> {
                    if (remoteId != 0) {
                        sendPacket(A_CLSE, localId, remoteId, ByteArray(0))
                    }
                    break
                }
            }
        }
        return out.toString(StandardCharsets.UTF_8.name()).trim()
    }

    fun pushFile(
        remotePath: String,
        totalSize: Long,
        sourceStream: InputStream,
        onProgress: (Int) -> Unit
    ) {
        val localId = nextLocalId++
        sendPacket(A_OPEN, localId, 0, "sync:\u0000".toByteArray(StandardCharsets.UTF_8))

        val remoteId = waitForOkay(localId)

        // Send SYNC "SEND" request: <"SEND"><len><path,mode>
        val spec = "$remotePath,33188".toByteArray(StandardCharsets.UTF_8)
        val sendHeader = ByteBuffer.allocate(8 + spec.size).order(ByteOrder.LITTLE_ENDIAN)
        sendHeader.put("SEND".toByteArray(StandardCharsets.US_ASCII))
        sendHeader.putInt(spec.size)
        sendHeader.put(spec)
        writeStreamPacket(localId, remoteId, sendHeader.array())

        val chunkLimit = minOf(peerMaxData - 16, 32 * 1024).coerceAtLeast(4096)
        val buf = ByteArray(chunkLimit)
        var sentBytes = 0L
        var lastPct = -1

        sourceStream.use { stream ->
            while (true) {
                val r = stream.read(buf)
                if (r <= 0) break
                val dataPkt = ByteBuffer.allocate(8 + r).order(ByteOrder.LITTLE_ENDIAN)
                dataPkt.put("DATA".toByteArray(StandardCharsets.US_ASCII))
                dataPkt.putInt(r)
                dataPkt.put(buf, 0, r)
                writeStreamPacket(localId, remoteId, dataPkt.array())

                sentBytes += r.toLong()
                if (totalSize > 0L) {
                    val pct = ((sentBytes * 100L) / totalSize).toInt().coerceIn(0, 99)
                    if (pct != lastPct) {
                        lastPct = pct
                        onProgress(pct)
                    }
                }
            }
        }

        val mtimeSec = (System.currentTimeMillis() / 1000L).toInt()
        val donePkt = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        donePkt.put("DONE".toByteArray(StandardCharsets.US_ASCII))
        donePkt.putInt(mtimeSec)
        writeStreamPacket(localId, remoteId, donePkt.array())

        // Read SYNC response ("OKAY" or "FAIL")
        val reply = readSyncResponse(localId, remoteId)
        sendPacket(A_CLSE, localId, remoteId, ByteArray(0))
        if (reply.startsWith("FAIL")) {
            error(reply)
        }
        onProgress(100)
    }

    private fun writeStreamPacket(localId: Int, remoteId: Int, payload: ByteArray) {
        val maxChunk = peerMaxData.coerceAtLeast(4096)
        var offset = 0
        while (offset < payload.size) {
            val len = minOf(maxChunk, payload.size - offset)
            val slice = payload.copyOfRange(offset, offset + len)
            sendPacket(A_WRTE, localId, remoteId, slice)
            waitForOkay(localId)
            offset += len
        }
    }

    private fun waitForOkay(localId: Int): Int {
        while (true) {
            val pkt = readPacket()
            if (pkt.arg1 != localId) continue
            when (pkt.command) {
                A_OKAY -> return pkt.arg0
                A_CLSE -> error("ADB stream closed prematurely")
            }
        }
    }

    private fun readSyncResponse(localId: Int, remoteId: Int): String {
        val bos = ByteArrayOutputStream()
        while (true) {
            val pkt = readPacket()
            if (pkt.arg1 != localId) continue
            when (pkt.command) {
                A_WRTE -> {
                    bos.write(pkt.payload)
                    sendPacket(A_OKAY, localId, remoteId, ByteArray(0))
                    val raw = bos.toByteArray()
                    if (raw.size >= 8) {
                        val tag = String(raw, 0, 4, StandardCharsets.US_ASCII)
                        if (tag == "OKAY") return "OKAY"
                        if (tag == "FAIL") {
                            val msg = if (raw.size > 8) String(raw, 8, raw.size - 8, StandardCharsets.UTF_8) else "Sync failed"
                            return "FAIL: $msg"
                        }
                    }
                }
                A_CLSE -> return "OKAY"
            }
        }
    }

    private fun sendPacket(command: Int, arg0: Int, arg1: Int, payload: ByteArray) {
        val os = output ?: error("ADB socket not open")
        var crc = 0
        for (b in payload) {
            crc += (b.toInt() and 0xFF)
        }
        val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(command)
        header.putInt(arg0)
        header.putInt(arg1)
        header.putInt(payload.size)
        header.putInt(crc)
        header.putInt(command xor -1)
        os.write(header.array())
        if (payload.isNotEmpty()) {
            os.write(payload)
        }
        os.flush()
    }

    private fun readPacket(): AdbPacket {
        val dis = input ?: error("ADB socket not open")
        val hdrBytes = ByteArray(24)
        dis.readFully(hdrBytes)
        val bb = ByteBuffer.wrap(hdrBytes).order(ByteOrder.LITTLE_ENDIAN)
        val cmd = bb.int
        val arg0 = bb.int
        val arg1 = bb.int
        val dataLen = bb.int
        bb.int // crc32
        bb.int // magic
        if (dataLen < 0 || dataLen > 4 * 1024 * 1024) {
            throw EOFException("Invalid ADB packet length: $dataLen")
        }
        val payload = ByteArray(dataLen)
        if (dataLen > 0) {
            dis.readFully(payload)
        }
        return AdbPacket(cmd, arg0, arg1, payload)
    }

    private fun loadOrGenerateRsaKeyPair(): KeyPair {
        val privFile = File(context.filesDir, "adb_rsa.priv")
        val pubFile = File(context.filesDir, "adb_rsa.pub")
        if (privFile.exists() && pubFile.exists()) {
            val loaded = runCatching {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                val pub = kf.generatePublic(X509EncodedKeySpec(pubFile.readBytes()))
                KeyPair(pub, priv)
            }.getOrNull()
            if (loaded != null) return loaded
        }

        val gen = KeyPairGenerator.getInstance("RSA")
        gen.initialize(2048)
        val pair = gen.generateKeyPair()
        privFile.writeBytes(pair.private.encoded)
        pubFile.writeBytes(pair.public.encoded)
        return pair
    }

    private fun signToken(token: ByteArray, privateKey: PrivateKey): ByteArray {
        val payload = ByteArray(SHA1_ASN1_PREFIX.size + token.size)
        System.arraycopy(SHA1_ASN1_PREFIX, 0, payload, 0, SHA1_ASN1_PREFIX.size)
        System.arraycopy(token, 0, payload, SHA1_ASN1_PREFIX.size, token.size)
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, privateKey)
        return cipher.doFinal(payload)
    }

    private fun encodeAdbPublicKey(pub: RSAPublicKey): ByteArray {
        val modWords = 64 // 2048 / 32
        val n = pub.modulus
        val r32 = BigInteger.ONE.shiftLeft(32)
        val n0inv = BigInteger.ZERO.subtract(n.modInverse(r32)).mod(r32).toInt()
        val rr = BigInteger.ONE.shiftLeft(4096).mod(n)

        val buf = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(modWords)
        buf.putInt(n0inv)
        putBigIntLittleEndianWords(buf, n, modWords)
        putBigIntLittleEndianWords(buf, rr, modWords)
        buf.putInt(pub.publicExponent.toInt())

        val b64 = Base64.encodeToString(buf.array(), Base64.NO_WRAP)
        return "$b64 jaecoo@mobile\u0000".toByteArray(StandardCharsets.UTF_8)
    }

    private fun putBigIntLittleEndianWords(buf: ByteBuffer, value: BigInteger, words: Int) {
        var cur = value
        val mask = BigInteger.valueOf(0xFFFFFFFFL)
        for (i in 0 until words) {
            buf.putInt(cur.and(mask).toInt())
            cur = cur.shiftRight(32)
        }
    }

    override fun close() {
        runCatching { socket?.close() }
        socket = null
        input = null
        output = null
    }

    companion object {
        private const val A_CNXN = 0x4e584e43
        private const val A_AUTH = 0x48545541
        private const val A_OPEN = 0x4e45504f
        private const val A_OKAY = 0x59414b4f
        private const val A_CLSE = 0x45534c43
        private const val A_WRTE = 0x45545257

        private const val ADB_VERSION = 0x01000000
        private const val MAX_PAYLOAD = 256 * 1024

        private const val ADB_AUTH_TOKEN = 1
        private const val ADB_AUTH_SIGNATURE = 2
        private const val ADB_AUTH_RSAPUBLICKEY = 3

        private val SHA1_ASN1_PREFIX = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e,
            0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14
        )
    }
}
