package com.example.rideassistant.bluetooth

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

class T200Test {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    /** A reply frame: AA, length, then `length` body bytes with group/command/sequence at 2, 3, 4. */
    private fun frame(group: Int, command: Int, sequence: Int, length: Int = 8, status: Int = 0): ByteArray {
        val body = ByteArray(length)
        body[2] = group.toByte(); body[3] = command.toByte(); body[4] = sequence.toByte()
        if (length > 7) body[7] = status.toByte()
        return b(0xAA, length) + body
    }

    @Test
    fun framesAreByteExact() {
        assertArrayEquals(b(0xAA, 0x07, 0x00, 0x00, 0x00, 0x01, 0x15, 0x00, 0x00), T200Protocol.HANDSHAKE)
        for (mode in intArrayOf(1, 2, 8)) {
            assertArrayEquals(b(0xAA, 0x0A, 0, 0, 4, 4, 0x16, 3, 0, 1, 1, mode), T200Protocol.modeFrame(mode))
        }
        assertEquals("00001101-0000-1000-8000-00805f9b34fb", T200Protocol.SERIAL_PORT.toString())
        assertEquals(8_000L, T200Protocol.DEADLINE_MS)
    }

    @Test
    fun aValidReplyIsReturnedWhole() {
        val reply = T200Protocol.awaitReply(ByteArrayInputStream(frame(4, 0x84, 0x16)), 4, 0x84, 0x16)
        assertEquals(8, reply.size)
        assertTrue(T200Protocol.isModeAcknowledged(reply))
    }

    @Test
    fun garbageAndOtherFramesAreSkippedUntilTheRightOne() {
        val stream = b(1, 2, 3, 0xAA, 3) + frame(0, 0x81, 0x99) + frame(4, 0x84, 0x15) + b(0xAA, 6) + frame(4, 0x84, 0x16)
        val reply = T200Protocol.awaitReply(ByteArrayInputStream(stream), 4, 0x84, 0x16)
        assertEquals(0x16, reply[4].toInt())
    }

    @Test
    fun aWrongSequenceNeverMatches() {
        try {
            T200Protocol.awaitReply(ByteArrayInputStream(frame(4, 0x84, 0x17)), 4, 0x84, 0x16)
            fail()
        } catch (e: IOException) {
            assertEquals("Bluetooth connection closed", e.message)
        }
    }

    @Test
    fun truncatedRepliesAreErrors() {
        for (cut in listOf(1, 2, 5, 9)) {
            val full = frame(4, 0x84, 0x16)
            try {
                T200Protocol.awaitReply(ByteArrayInputStream(full.copyOf(cut)), 4, 0x84, 0x16)
                fail("cut $cut")
            } catch (_: IOException) { }
        }
    }

    @Test
    fun anOversizedLengthWithNoBodyIsAnErrorNotAHang() {
        try {
            T200Protocol.awaitReply(ByteArrayInputStream(b(0xAA, 255, 1, 2)), 4, 0x84, 0x16)
            fail()
        } catch (_: IOException) { }
    }

    @Test
    fun aShortLengthIsSkipped() {
        val reply = T200Protocol.awaitReply(ByteArrayInputStream(b(0xAA, 6) + frame(0, 0x81, 0x15)), 0, 0x81, 0x15)
        assertEquals(0x15, reply[4].toInt())
    }

    @Test
    fun onlyLengthEightWithZeroStatusIsAcknowledged() {
        assertTrue(T200Protocol.isModeAcknowledged(ByteArray(8)))
        assertFalse(T200Protocol.isModeAcknowledged(ByteArray(8).also { it[7] = 1 }))
        assertFalse(T200Protocol.isModeAcknowledged(ByteArray(9)))
        assertFalse(T200Protocol.isModeAcknowledged(ByteArray(7)))
    }

    @Test
    fun nameMatchIsCaseInsensitiveAndAnUnbondedDeviceIsRefused() {
        assertTrue(T200Protocol.nameMatches("REALME buds t200"))
        assertFalse(T200Protocol.nameMatches("realme Buds T200 Pro"))
        assertFalse(T200Protocol.nameMatches(null))
        val spoof = DeviceCandidate("spoof", "realme Buds T200", bonded = false)
        val real = DeviceCandidate("real", "realme Buds T200", bonded = true)
        val other = DeviceCandidate("other", "Some Buds", bonded = true)
        assertNull(T200Controller.select(listOf(spoof, other)))
        assertEquals("real", T200Controller.select(listOf(spoof, other, real))!!.handle)
    }

    /** A channel that scripts replies and records writes. Reads of an exhausted script block until closed. */
    private class FakeChannel(replies: ByteArray, private val failConnect: Boolean = false) : RfcommChannel {
        val written = ByteArrayOutputStream()
        val closed = CountDownLatch(1)
        val closeCount = AtomicInteger()
        private val script = ByteArrayInputStream(replies)
        override val output: OutputStream get() = written
        override val input: InputStream = object : InputStream() {
            override fun read(): Int {
                val v = script.read()
                if (v >= 0) return v
                closed.await()
                throw IOException("closed")
            }
        }
        override fun connect() { if (failConnect) throw IOException("refused") }
        override fun close() { closeCount.incrementAndGet(); closed.countDown() }
    }

    private fun handshake() = frame(0, 0x81, 0x15)
    private fun modeAck() = frame(4, 0x84, 0x16)

    @Test
    fun aGoodExchangeSendsBothFramesInOrderAndClosesTheSocket() = runBlocking {
        val channel = FakeChannel(handshake() + modeAck())
        val result = T200Controller(Dispatchers.IO, 2_000).setMode({ channel }, 8) { true }
        assertEquals(T200Protocol.ACKNOWLEDGED, result)
        assertArrayEquals(T200Protocol.HANDSHAKE + T200Protocol.modeFrame(8), channel.written.toByteArray())
        assertTrue(channel.closeCount.get() >= 1)
    }

    @Test
    fun aStaleRequestIsCancelledBeforeAnyBluetoothTraffic() = runBlocking {
        var opened = false
        val result = T200Controller(Dispatchers.IO, 2_000).setMode({ opened = true; FakeChannel(ByteArray(0)) }, 1) { false }
        assertEquals(T200Protocol.CANCELLED, result)
        assertFalse(opened)
    }

    @Test
    fun aRequestWithdrawnAfterTheHandshakeSendsNoModeFrame() = runBlocking {
        val channel = FakeChannel(handshake() + modeAck())
        var calls = 0
        val result = T200Controller(Dispatchers.IO, 2_000).setMode({ channel }, 2) { calls++ == 0 }
        assertEquals(T200Protocol.CANCELLED, result)
        assertArrayEquals(T200Protocol.HANDSHAKE, channel.written.toByteArray())
        assertTrue(channel.closeCount.get() >= 1)
    }

    @Test
    fun aSilentEarbudTimesOutAndTheSocketIsClosed() = runBlocking {
        val channel = FakeChannel(ByteArray(0))
        val started = System.nanoTime()
        val result = T200Controller(Dispatchers.IO, 300).setMode({ channel }, 1) { true }
        assertTrue(result, result.startsWith("T200 mode unconfirmed"))
        assertTrue((System.nanoTime() - started) / 1_000_000 in 250..3000)
        assertTrue(channel.closed.await(1, java.util.concurrent.TimeUnit.SECONDS))
    }

    @Test
    fun cancellingTheCallerClosesTheSocket() = runBlocking {
        val channel = FakeChannel(ByteArray(0))
        val job = async(Dispatchers.Default) { T200Controller(Dispatchers.IO, 60_000).setMode({ channel }, 1) { true } }
        delay(200)
        job.cancelAndJoin()
        assertTrue("socket still open after cancel", channel.closed.await(2, java.util.concurrent.TimeUnit.SECONDS))
    }

    @Test
    fun aConnectFailureAndAnUnexpectedReplyAreReportedAndClosed() = runBlocking {
        val refused = FakeChannel(ByteArray(0), failConnect = true)
        assertEquals("T200 mode unconfirmed: refused", T200Controller(Dispatchers.IO, 2_000).setMode({ refused }, 1) { true })
        assertTrue(refused.closeCount.get() >= 1)
        val bad = FakeChannel(handshake() + frame(4, 0x84, 0x16, status = 1))
        assertEquals("T200 mode unconfirmed: Unexpected reply", T200Controller(Dispatchers.IO, 2_000).setMode({ bad }, 1) { true })
        assertTrue(bad.closeCount.get() >= 1)
    }

    @Test
    fun oneCommandAtATime() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val order = java.util.Collections.synchronizedList(mutableListOf<String>())
        val controller = T200Controller(Dispatchers.IO, 5_000)
        val first = async(Dispatchers.Default) {
            controller.setMode({ order += "open1"; gate.await0(); FakeChannel(handshake() + modeAck()).also { order += "ready1" } }, 1) { true }
        }
        delay(100)
        val second = async(Dispatchers.Default) {
            controller.setMode({ order += "open2"; FakeChannel(handshake() + modeAck()) }, 2) { true }
        }
        delay(200)
        assertEquals(listOf("open1"), order.toList())          // the second command has not started
        gate.complete(Unit)
        first.await(); second.await()
        assertEquals(listOf("open1", "ready1", "open2"), order.toList())
    }

    private fun CompletableDeferred<Unit>.await0() = runBlocking { await() }
}
