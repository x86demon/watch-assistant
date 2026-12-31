package dev.watchvoice.assistant

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.locks.ReentrantLock
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

class BandRefused(message: String) : IOException(message)

/** The link to the watch and the login: from BandNav (BandLink.kt, which follows Gadgetbridge, AGPL-3.0). The voice channel is described in findings.md. */
class WatchLink(input: InputStream, private val out: OutputStream, private val secret: ByteArray, private val ended: () -> Unit, private val voice: (content: ByteArray) -> Unit) {
    private val input = DataInputStream(input)
    private val nonce = ByteArray(16).also(SecureRandom()::nextBytes)
    private var rxKey = ByteArray(0)
    private var txKey = ByteArray(0)
    // Only for the first version of the packets: what the encryption starts with, and how many messages were encrypted.
    private var rxSalt = ByteArray(0)
    private var txSalt = ByteArray(0)
    private var sealed = 0
    /** Of the packets. Null: the band has not said it yet. */
    var version: Int? = null
        private set
    private val old get() = version == 1
    private var number = 0
    private var open = false
    private val unacked = ArrayDeque<ByteArray>()
    private val answers = ArrayDeque<Fields>()
    // Guards everything above; the reader tells when something has changed.
    private val lock = ReentrantLock()
    private val news = lock.newCondition()
    private var broken: IOException? = null

    private fun <T : Any> until(ready: () -> T?): T = lock.withLock {
        var got = ready()
        while (got == null) {
            broken?.let { throw it }
            news.await()
            got = ready()
        }
        got
    }

    /** What the Alexa screen of the watch should do: command 19/0, see findings.md. */
    fun instruct(type: Int, text: String? = null) = command(instruction(type, text))

    // Login

    /** First of all, once. */
    fun login() {
        thread(isDaemon = true, name = "band") {
            var end: IOException? = null
            while (end == null) try { read() } catch (e: IOException) { end = e } catch (e: RuntimeException) { end = IOException(e) }
            lock.withLock { broken = end; news.signalAll() }
            ended()
        }
        // The question for the version in the old packet format, as Gadgetbridge sends it.
        write(byteArrayOf(0xba.toByte(), 0xdc.toByte(), 0xfe.toByte(), 0, 0xc0.toByte(), 3, 0, 0, 0, 0, 0xef.toByte()))
        lock.withLock {
            var left = 5_000_000_000L
            while (version == null && left > 0) { broken?.let { throw it }; left = news.awaitNanos(left) }
            if (version == null) version = 1 // as Gadgetbridge takes it
        }
        if (!old) until { if (open) true else null }
        data(COMMAND, PLAIN, message(1, 26, 3, bytes(30, bytes(1, nonce))))
        val first = answer(1, 26).sub(3).sub(31)
        val theirs = first.data(1)
        if (theirs.isEmpty()) throw BandRefused(KEY)
        val keys = keys(secret, nonce, theirs)
        lock.withLock { rxKey = keys.copyOfRange(0, 16); txKey = keys.copyOfRange(16, 32); rxSalt = keys.copyOfRange(32, 36); txSalt = keys.copyOfRange(36, 40) }
        if (!MessageDigest.isEqual(hmac(rxKey, join(theirs, nonce)), first.data(2))) throw BandRefused(KEY)
        val api = ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN).put(0x15).putFloat(33f).array()
        val info = join(number(1, 0), api, bytes(3, "Phone".toByteArray()), number(4, 224), bytes(5, "EN".toByteArray()))
        val step = join(bytes(1, hmac(txKey, join(nonce, theirs))), bytes(2, ccm(txKey, salted(txSalt, 0), info)))
        data(COMMAND, PLAIN, message(1, 27, 3, bytes(32, step)))
        answer(1, 27)
    }

    // Packets

    private fun command(content: ByteArray) = data(COMMAND, SECRET, content)

    private fun data(channel: Int, op: Int, content: ByteArray) = lock.withLock {
        if (old) return oldData(channel, op, content)
        val frame = frame(3, number, join(byteArrayOf(channel.toByte(), op.toByte()), if (op == SECRET) ctr(txKey, content) else content))
        number = number + 1 and 0xff
        unacked += frame
        write(frame)
    }

    private fun oldData(channel: Int, op: Int, content: ByteArray) {
        val body = when {
            channel == DATA -> ccm(txKey, salted(txSalt, 0), content)
            op == SECRET -> { sealed++; join(short(sealed), ccm(txKey, salted(txSalt, sealed), content)) }
            else -> content
        }
        val kind = if (channel == DATA || op == SECRET) 1 else 2
        write(join(byteArrayOf(0xba.toByte(), 0xdc.toByte(), 0xfe.toByte(), if (channel == DATA) 5 else 2, 0x80.toByte()), short(body.size + 3), byteArrayOf(2, number.toByte(), kind.toByte()), body, byteArrayOf(0xef.toByte())))
        number = number + 1 and 0xff
    }

    private fun answer(type: Long, sub: Long) = answer { it.number(1, -1) == type && it.number(2) == sub }

    private fun answer(wanted: (Fields) -> Boolean): Fields = until {
        var found: Fields? = null
        while (found == null && answers.isNotEmpty()) found = answers.removeFirst().takeIf(wanted)
        found
    }

    /** Takes one packet from the band. */
    private fun read() {
        var a = input.readUnsignedByte()
        while (true) {
            val b = input.readUnsignedByte()
            if (a == 0xba && b == 0xdc) return oldPacket()
            if (a == 0xa5 && b == 0xa5) return packet()
            a = b
        }
    }

    /** The version always comes in the old format. */
    private fun oldPacket() {
        if (input.readUnsignedByte() != 0xfe) return
        val channel = input.readUnsignedByte()
        val flags = input.readUnsignedByte()
        val body = ByteArray(short()).also(input::readFully)
        if (input.readUnsignedByte() != 0xef || body.size < 3) return
        val content = body.copyOfRange(3, body.size)
        if (channel != 0 && channel != 1) {
            // Outside the lock: what listens here sends commands itself.
            if (channel == VOICE) voice(if (body[2].toInt() == 1) unlock(rxKey, salted(rxSalt, 0), content) else content)
            return
        }
        lock.withLock {
            if (channel == 0 && version == null) {
                version = if (content.isNotEmpty() && content[0] >= 2) 2 else 1
                if (!old) write(frame(2, 0, SESSION))
            } else if (channel == 1 && old) keep(if (body[2].toInt() == 1 && rxKey.isNotEmpty()) unlock(rxKey, salted(rxSalt, 0), content) else content)
            news.signalAll()
        }
    }

    private fun keep(content: ByteArray) {
        val f = Fields(content)
        answers += f
        if (answers.size > 50) answers.removeFirst() // nobody asks for a long time
    }

    private fun packet() {
        val type = input.readUnsignedByte() and 0xf
        val of = input.readUnsignedByte()
        val length = short()
        val sum = short()
        val body = ByteArray(length).also(input::readFully)
        if (crc(body) != sum) return // the band sends it again
        lock.withLock { take(type, of, body); news.signalAll() }
    }

    private fun take(type: Int, of: Int, body: ByteArray) {
        when (type) {
            0 -> { acked(of - 1 and 0xff); unacked.toList().forEach(::write) } // one got lost: everything from there again
            1 -> acked(of)
            2 -> open = true
            3 -> {
                write(frame(1, of, ByteArray(0)))
                if (body.size >= 2 && body[0].toInt() and 0xf == COMMAND) {
                    val content = body.copyOfRange(2, body.size)
                    keep(if (body[1].toInt() == SECRET && rxKey.isNotEmpty()) ctr(rxKey, content) else content)
                }
            }
        }
    }

    private fun acked(of: Int) {
        val i = unacked.indexOfFirst { it[3].toInt() and 0xff == of }
        repeat(i + 1) { unacked.removeFirst() }
    }

    private fun short() = input.readUnsignedByte() or (input.readUnsignedByte() shl 8)
    private fun write(data: ByteArray) { out.write(data); out.flush() }

    /** One message, read as far as it makes sense. */
    private class Fields(private val d: ByteArray) {
        private val numbers = HashMap<Int, Long>()
        private val blocks = HashMap<Int, MutableList<ByteArray>>()
        private var at = 0

        init {
            while (at < d.size) {
                val tag = next()
                val field = (tag ushr 3).toInt()
                when ((tag and 7).toInt()) {
                    0 -> numbers.putIfAbsent(field, next())
                    1 -> at += 8
                    2 -> { val n = next(); if (n !in 0..(d.size - at).toLong()) break; blocks.getOrPut(field) { ArrayList() } += d.copyOfRange(at, at + n.toInt()); at += n.toInt() }
                    5 -> at += 4
                    else -> break
                }
            }
        }

        private fun next(): Long {
            var v = 0L
            var shift = 0
            while (at < d.size && shift < 64) { val b = d[at++].toLong(); v = v or (b and 127 shl shift); if (b >= 0) break; shift += 7 }
            return v
        }

        fun number(field: Int, none: Long = 0) = numbers[field] ?: none
        fun all(field: Int): List<ByteArray> = blocks[field].orEmpty()
        fun data(field: Int) = all(field).firstOrNull() ?: ByteArray(0)
        fun sub(field: Int) = Fields(data(field))
    }

    companion object {
        private const val COMMAND = 1
        private const val DATA = 2
        private const val PLAIN = 1
        private const val SECRET = 2
        private const val VOICE = 4
        private const val KEY = "The key does not fit this watch."
        // Version 1.0.0, packets up to 64512 bytes, 32 at a time, 10 seconds to answer.
        private val SESSION = byteArrayOf(1, 1, 3, 0, 1, 0, 0, 2, 2, 0, 0, 0xfc.toByte(), 3, 2, 0, 0x20, 0, 4, 2, 0, 0x10, 0x27)

        fun instruction(type: Int, text: String?) = message(19, 0, 21, bytes(1, bytes(1, join(number(1, type.toLong()), if (text == null) ByteArray(0) else bytes(6, bytes(1, text.toByteArray()))))))

        /** The key as people copy it: 32 digits of 0-9 and a-f, often after 0x. Null when it is something else. */
        fun key(text: String): ByteArray? {
            val s = text.filterNot { it.isWhitespace() }.removePrefix("0x").removePrefix("0X")
            if (s.length != 32 || s.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) return null
            return ByteArray(16) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
        }

        private fun frame(type: Int, number: Int, body: ByteArray) =
            join(byteArrayOf(0xa5.toByte(), 0xa5.toByte(), type.toByte(), number.toByte()), short(body.size), short(crc(body)), body)

        private fun short(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())

        /** CRC-16/ARC */
        fun crc(data: ByteArray): Int {
            var crc = 0
            for (b in data) {
                crc = crc xor (b.toInt() and 0xff)
                repeat(8) { crc = if (crc and 1 != 0) crc ushr 1 xor 0xa001 else crc ushr 1 }
            }
            return crc
        }

        private fun hmac(key: ByteArray, data: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }

        private fun keys(secret: ByteArray, mine: ByteArray, theirs: ByteArray): ByteArray {
            val key = hmac(join(mine, theirs), secret)
            val name = "miwear-auth".toByteArray()
            val first = hmac(key, name + 1.toByte())
            return first + hmac(key, first + name + 2.toByte())
        }

        private fun ctr(key: ByteArray, data: ByteArray): ByteArray =
            Cipher.getInstance("AES/CTR/NoPadding").run { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(key)); doFinal(data) }

        private fun salted(salt: ByteArray, count: Int) = join(salt, ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(0).putInt(count).array())

        /** Opens what ccm() made. The tag is not compared: some devices send a wrong one, as Gadgetbridge knows, and the new packets have none. */
        private fun unlock(key: ByteArray, nonce: ByteArray, data: ByteArray): ByteArray =
            if (data.size < 4) data else ccm(key, nonce, data.copyOf(data.size - 4)).copyOf(data.size - 4)

        /** AES-CCM with a 12 byte nonce and a 4 byte tag. Android has no CCM of its own. */
        private fun ccm(key: ByteArray, nonce: ByteArray, data: ByteArray): ByteArray {
            val aes = Cipher.getInstance("AES/ECB/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES")) }
            fun block(first: Int, i: Int) = join(byteArrayOf(first.toByte()), nonce, byteArrayOf((i shr 16).toByte(), (i shr 8).toByte(), i.toByte()))
            fun xor(a: ByteArray, b: ByteArray) = ByteArray(minOf(a.size, b.size)) { (a[it].toInt() xor b[it].toInt()).toByte() }
            var tag = aes.doFinal(block(0x0a, data.size))
            val text = ByteArrayOutputStream()
            for ((i, at) in data.indices.step(16).withIndex()) {
                val part = data.copyOfRange(at, minOf(at + 16, data.size))
                tag = aes.doFinal(xor(tag, part.copyOf(16)))
                text.write(xor(part, aes.doFinal(block(2, i + 1))))
            }
            return join(text.toByteArray(), xor(tag, aes.doFinal(block(2, 0))).copyOf(4))
        }

        // Messages (protocol buffers)

        private fun join(vararg parts: ByteArray) = ByteArrayOutputStream().apply { for (p in parts) write(p, 0, p.size) }.toByteArray()
        private fun varint(value: Long) = ByteArrayOutputStream().apply {
            var v = value
            while (v > 127) { write((v and 127 or 128).toInt()); v = v ushr 7 }
            write(v.toInt())
        }.toByteArray()
        private fun number(field: Int, v: Long) = join(varint(field.toLong() shl 3), varint(v))
        private fun double(field: Int, v: Double) = join(varint(field.toLong() shl 3 or 1), ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putDouble(v).array())
        private fun signed(field: Int, v: Int) = number(field, ((v shl 1) xor (v shr 31)).toLong() and 0xffffffffL)
        private fun bytes(field: Int, v: ByteArray) = join(varint(field.toLong() shl 3 or 2), varint(v.size.toLong()), v)
        private fun message(type: Long, sub: Long, field: Int, v: ByteArray) = join(number(1, type), number(2, sub), bytes(field, v))
    }
}
