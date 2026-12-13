package com.example.rideassistant.bluetooth

import java.io.IOException
import java.io.InputStream
import java.util.UUID

/**
 * The realme Buds T200 mode protocol over classic RFCOMM, byte for byte as the Java app sent it.
 * Nothing here touches Android, so the frames and the reply parser are unit tested directly.
 */
object T200Protocol {
    const val ACKNOWLEDGED = "T200 acknowledged the mode command"
    const val CANCELLED = "Mode request cancelled."
    const val DEVICE_NAME = "realme Buds T200"
    const val DEADLINE_MS = 8_000L

    /** Classic serial port profile. */
    val SERIAL_PORT: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")

    private const val MODE_SEQUENCE = 0x16

    /** Frame 1. The reply has group 0, command 0x81, sequence 0x15. */
    val HANDSHAKE: ByteArray = byteArrayOf(0xAA.toByte(), 7, 0, 0, 0, 1, 0x15, 0, 0)
    const val HANDSHAKE_GROUP = 0
    const val HANDSHAKE_COMMAND = 0x81
    const val HANDSHAKE_SEQUENCE = 0x15

    /** Frame 2. The reply has group 4, command 0x84, sequence 0x16. */
    fun modeFrame(mode: Int): ByteArray =
        byteArrayOf(0xAA.toByte(), 0x0A, 0, 0, 4, 4, MODE_SEQUENCE.toByte(), 3, 0, 1, 1, mode.toByte())

    const val MODE_GROUP = 4
    const val MODE_COMMAND = 0x84
    const val MODE_SEQUENCE_ID = MODE_SEQUENCE

    /** The mode reply is accepted only at length 8 with a zero status byte. */
    fun isModeAcknowledged(reply: ByteArray): Boolean = reply.size == 8 && reply[7].toInt() == 0

    /** Name match is case-insensitive, as before. */
    fun nameMatches(name: String?): Boolean = DEVICE_NAME.equals(name, ignoreCase = true)

    /**
     * Read until a frame with this group, command and sequence arrives. A frame starts with
     * 0xAA and a length byte, followed by that many bytes. Anything else is skipped.
     */
    @Throws(IOException::class)
    fun awaitReply(input: InputStream, group: Int, command: Int, sequence: Int): ByteArray {
        while (true) {
            val marker = input.read()
            if (marker < 0) throw IOException("Bluetooth connection closed")
            if (marker != 0xAA) continue
            val length = input.read()
            if (length < 0) throw IOException("Incomplete Bluetooth reply")
            if (length < 7) continue
            val body = ByteArray(length)
            var offset = 0
            while (offset < body.size) {
                val count = input.read(body, offset, body.size - offset)
                if (count < 0) throw IOException("Incomplete Bluetooth reply")
                offset += count
            }
            if ((body[2].toInt() and 255) == group && (body[3].toInt() and 255) == command &&
                (body[4].toInt() and 255) == sequence
            ) {
                return body
            }
        }
    }
}
