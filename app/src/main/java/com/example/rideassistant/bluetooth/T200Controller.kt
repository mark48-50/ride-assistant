package com.example.rideassistant.bluetooth

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** One open serial connection. [close] must unblock a read that is waiting. */
interface RfcommChannel : Closeable {
    val input: InputStream
    val output: OutputStream

    @Throws(IOException::class)
    fun connect()
}

/** Opens a SECURE RFCOMM channel to the earbuds. The real one is built on a bonded device. */
fun interface RfcommTransport {
    @Throws(IOException::class)
    fun open(): RfcommChannel
}

/** A paired or connected device as the selection rule sees it. Carries no address. */
data class DeviceCandidate<T>(val handle: T, val name: String?, val bonded: Boolean)

/**
 * Sends the two T200 frames, one command at a time. A [Mutex] serialises callers, an 8 s
 * deadline closes the socket to unblock a stuck read, and the socket is always closed. The
 * device name is easy to fake, so a device must also be bonded to be accepted.
 */
class T200Controller(
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val deadlineMs: Long = T200Protocol.DEADLINE_MS,
) {
    private val commandLock = Mutex()

    /** Returns [T200Protocol.ACKNOWLEDGED], [T200Protocol.CANCELLED] or an error message. */
    suspend fun setMode(transport: RfcommTransport, mode: Int, stillRequested: () -> Boolean): String =
        commandLock.withLock {
            if (!stillRequested()) return@withLock T200Protocol.CANCELLED
            withContext(io) {
                try {
                    exchange(transport, mode, stillRequested)
                } catch (error: IOException) {
                    "T200 mode unconfirmed: ${error.message}"
                } catch (error: SecurityException) {
                    "T200 mode unconfirmed: ${error.message}"
                }
            }
        }

    private suspend fun exchange(transport: RfcommTransport, mode: Int, stillRequested: () -> Boolean): String {
        val channel = transport.open()
        try {
            return coroutineScope {
                // Closing the channel is what unblocks a read. It happens on timeout and when
                // the caller is cancelled, because cancelling this scope cancels the watchdog.
                val watchdog = launch {
                    try {
                        delay(deadlineMs)
                    } finally {
                        closeQuietly(channel)
                    }
                }
                try {
                    channel.connect()
                    channel.output.write(T200Protocol.HANDSHAKE)
                    T200Protocol.awaitReply(
                        channel.input, T200Protocol.HANDSHAKE_GROUP, T200Protocol.HANDSHAKE_COMMAND, T200Protocol.HANDSHAKE_SEQUENCE,
                    )
                    if (!stillRequested()) return@coroutineScope T200Protocol.CANCELLED
                    channel.output.write(T200Protocol.modeFrame(mode))
                    val reply = T200Protocol.awaitReply(
                        channel.input, T200Protocol.MODE_GROUP, T200Protocol.MODE_COMMAND, T200Protocol.MODE_SEQUENCE_ID,
                    )
                    if (!T200Protocol.isModeAcknowledged(reply)) throw IOException("Unexpected reply")
                    T200Protocol.ACKNOWLEDGED
                } finally {
                    watchdog.cancel()
                }
            }
        } finally {
            closeQuietly(channel)
        }
    }

    private fun closeQuietly(channel: Closeable) {
        try {
            channel.close()
        } catch (_: IOException) {
            // Already closed.
        }
    }

    companion object {
        /** The first connected device that has the T200 name AND is bonded, or null. */
        fun <T> select(connected: List<DeviceCandidate<T>>): DeviceCandidate<T>? =
            connected.firstOrNull { T200Protocol.nameMatches(it.name) && it.bonded }
    }
}
