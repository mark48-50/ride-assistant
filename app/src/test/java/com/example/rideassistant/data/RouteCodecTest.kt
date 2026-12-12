package com.example.rideassistant.data

import com.example.rideassistant.domain.RoutePoint
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Random

class RouteCodecTest {
    private fun randomRoute(random: Random, size: Int): List<RoutePoint> {
        var t = 0L
        var lat = 1_000_000L + random.nextInt(2_000_000)
        var lon = 7_000_000L + random.nextInt(2_000_000)
        return List(size) {
            t += if (random.nextInt(20) == 0) random.nextInt(600_000).toLong() else 900L + random.nextInt(2200)
            lat += random.nextInt(401) - 200
            lon += random.nextInt(401) - 200
            RoutePoint(t, lat, lon, random.nextInt(1600).toLong())
        }
    }

    @Test
    fun emptyRouteRoundTrips() {
        assertEquals(emptyList<RoutePoint>(), RouteCodec.decode(RouteCodec.encode(emptyList())))
        assertEquals(emptyList<RoutePoint>(), RouteCodec.decode(ByteArray(0)))
    }

    @Test
    fun randomRoutesRoundTripExactly() {
        val random = Random(20260101)
        repeat(500) { n ->
            val size = if (n < 20) n else random.nextInt(3000)
            val route = randomRoute(random, size)
            assertEquals("route $n", route, RouteCodec.decode(RouteCodec.encode(route)))
        }
    }

    @Test
    fun extremeValuesRoundTrip() {
        val route = listOf(
            RoutePoint(0, -9_000_000, -18_000_000, 0),
            RoutePoint(1, 9_000_000, 18_000_000, 3000),
            RoutePoint(Long.MAX_VALUE / 4, 0, 0, 1),
            RoutePoint(Long.MAX_VALUE / 4, -1, -1, -1),
        )
        assertEquals(route, RouteCodec.decode(RouteCodec.encode(route)))
    }

    @Test
    fun aTypicalRideCostsAboutSixBytesAPointAndBeatsJson() {
        val route = randomRoute(Random(7), 1800)
        val bytes = RouteCodec.encode(route)
        val json = route.joinToString(",", "[", "]") { "[${it.offsetMs},${it.lat1e5},${it.lon1e5},${it.speed10}]" }
        assertTrue("size ${bytes.size}", bytes.size < route.size * 9)
        assertTrue(bytes.size < json.length / 2)
    }

    @Test
    fun noCoordinateAppearsAsReadableDigits() {
        val bytes = RouteCodec.encode(listOf(RoutePoint(0, 1_297_000, 7_759_400, 120)))
        assertTrue(!String(bytes, Charsets.ISO_8859_1).contains("1297000"))
    }

    @Test
    fun arraysMatchWhatTheRouteViewReads() {
        // RideRouteView.Prepared reads getInt(1)/getInt(2) as doubles and getInt(3) / 10.0.
        val route = listOf(RoutePoint(0, 1_297_123, 7_759_456, 123), RoutePoint(2100, 1_297_130, 7_759_440, 7))
        val arrays = RouteCodec.toArrays(RouteCodec.decode(RouteCodec.encode(route)))
        assertArrayEquals(longArrayOf(0, 2100), arrays.times)
        assertArrayEquals(doubleArrayOf(1_297_123.0, 1_297_130.0), arrays.lat, 0.0)
        assertArrayEquals(doubleArrayOf(7_759_456.0, 7_759_440.0), arrays.lon, 0.0)
        assertArrayEquals(doubleArrayOf(12.3, 0.7), arrays.speed, 0.0)
    }

    private fun rejects(bytes: ByteArray) {
        try {
            RouteCodec.decode(bytes)
            fail("accepted bad bytes ${bytes.toList()}")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun badBytesAreRejectedNotGuessed() {
        val good = RouteCodec.encode(randomRoute(Random(3), 50))
        rejects(byteArrayOf(9))                                  // unknown version
        rejects(good.copyOf(good.size - 1))                      // truncated
        rejects(good + byteArrayOf(0))                           // trailing byte
        rejects(byteArrayOf(1, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x7F)) // absurd count
        rejects(ByteArray(12) { 0xFF.toByte() }.also { it[0] = 1 }) // varint that never ends
    }

    @Test
    fun everyTruncationOfARouteIsRejected() {
        val good = RouteCodec.encode(randomRoute(Random(11), 20))
        for (cut in 1 until good.size) rejects(good.copyOf(cut))
    }
}
