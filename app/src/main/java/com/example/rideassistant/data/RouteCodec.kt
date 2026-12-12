package com.example.rideassistant.data

import com.example.rideassistant.domain.RoutePoint
import java.io.ByteArrayOutputStream

/**
 * Compact binary form of a ride route, replacing the JSON array of `[dt, lat, lon, speed]`.
 *
 * Layout: one version byte, a varint point count, then for every point four zigzag varints that
 * hold the change since the previous point (the first point changes from zero): offset in ms,
 * latitude x 1e5, longitude x 1e5, speed x 10. A typical 2 s spacing at walking to riding
 * speed costs 4 to 8 bytes per point.
 */
object RouteCodec {
    private const val VERSION = 1
    private const val MAX_POINTS = 1_000_000

    fun encode(points: List<RoutePoint>): ByteArray {
        val out = ByteArrayOutputStream(2 + points.size * 6)
        out.write(VERSION)
        writeVarint(out, points.size.toLong())
        var offset = 0L
        var lat = 0L
        var lon = 0L
        var speed = 0L
        for (p in points) {
            writeVarint(out, zigzag(p.offsetMs - offset))
            writeVarint(out, zigzag(p.lat1e5 - lat))
            writeVarint(out, zigzag(p.lon1e5 - lon))
            writeVarint(out, zigzag(p.speed10 - speed))
            offset = p.offsetMs
            lat = p.lat1e5
            lon = p.lon1e5
            speed = p.speed10
        }
        return out.toByteArray()
    }

    /** Throws [IllegalArgumentException] for bytes this encoder did not produce. */
    fun decode(bytes: ByteArray): List<RoutePoint> {
        if (bytes.isEmpty()) return emptyList()
        require(bytes[0].toInt() == VERSION) { "Unknown route format ${bytes[0]}" }
        val cursor = Cursor(bytes, 1)
        val count = cursor.varint()
        require(count in 0..MAX_POINTS) { "Bad route point count $count" }
        val points = ArrayList<RoutePoint>(count.toInt())
        var offset = 0L
        var lat = 0L
        var lon = 0L
        var speed = 0L
        repeat(count.toInt()) {
            offset += unzigzag(cursor.varint())
            lat += unzigzag(cursor.varint())
            lon += unzigzag(cursor.varint())
            speed += unzigzag(cursor.varint())
            points += RoutePoint(offset, lat, lon, speed)
        }
        require(cursor.atEnd()) { "Trailing bytes after route" }
        return points
    }

    /** The parallel arrays the route view and `RouteSegments` read, with the speed in km/h. */
    class Arrays(val times: LongArray, val lat: DoubleArray, val lon: DoubleArray, val speed: DoubleArray)

    fun toArrays(points: List<RoutePoint>): Arrays = Arrays(
        times = LongArray(points.size) { points[it].offsetMs },
        lat = DoubleArray(points.size) { points[it].lat1e5.toInt().toDouble() },
        lon = DoubleArray(points.size) { points[it].lon1e5.toInt().toDouble() },
        speed = DoubleArray(points.size) { points[it].speed10.toInt() / 10.0 },
    )

    private fun zigzag(v: Long): Long = (v shl 1) xor (v shr 63)
    private fun unzigzag(v: Long): Long = (v ushr 1) xor -(v and 1)

    private fun writeVarint(out: ByteArrayOutputStream, value: Long) {
        var v = value
        while (v and 0x7FL.inv() != 0L) {
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
        out.write(v.toInt())
    }

    private class Cursor(val bytes: ByteArray, var index: Int) {
        fun atEnd() = index == bytes.size

        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                require(index < bytes.size) { "Route data ended early" }
                require(shift < 64) { "Route number too long" }
                val b = bytes[index++].toInt()
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
            }
        }
    }
}
