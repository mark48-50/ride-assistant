package com.example.rideassistant.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress

class ArtworkAndUriTest {
    private fun ip(text: String) = InetAddress.getByName(text)

    @Test
    fun privateLoopbackLinkLocalMulticastAndFriendsAreRefused() {
        for (bad in listOf(
            "127.0.0.1", "10.1.2.3", "172.16.0.1", "172.31.255.255", "192.168.1.1", "169.254.169.254", "224.0.0.1",
            "0.0.0.0", "100.64.0.1", "100.127.255.255", "240.0.0.1", "255.255.255.255",
            "::1", "fe80::1", "fc00::1", "fd12:3456::1", "ff02::1", "::", "::ffff:10.0.0.1", "::ffff:127.0.0.1",
        )) assertFalse("$bad accepted", ArtworkGuard.isPublic(ip(bad)))
        for (good in listOf("8.8.8.8", "93.184.216.34", "172.32.0.1", "100.63.255.255", "2606:4700:4700::1111", "::ffff:8.8.8.8")) {
            assertTrue("$good refused", ArtworkGuard.isPublic(ip(good)))
        }
    }

    @Test
    fun aHostWithAnyPrivateAnswerOrNoAnswerIsRefused() {
        assertTrue(ArtworkGuard.allPublic(listOf(ip("8.8.8.8"), ip("1.1.1.1"))))
        assertFalse(ArtworkGuard.allPublic(listOf(ip("8.8.8.8"), ip("10.0.0.1"))))
        assertFalse(ArtworkGuard.allPublic(emptyList()))
    }

    @Test
    fun onlyPlainHttpsUrlsPass() {
        assertEquals("example.com", ArtworkGuard.httpsHost("https://example.com/a.jpg"))
        assertNull(ArtworkGuard.httpsHost("http://example.com/a.jpg"))
        assertNull(ArtworkGuard.httpsHost("file:///sdcard/a.jpg"))
        assertNull(ArtworkGuard.httpsHost("content://x/y"))
        assertNull(ArtworkGuard.httpsHost("https://user:pw@example.com/a.jpg"))
        assertNull(ArtworkGuard.httpsHost("https:///a.jpg"))
        assertNull(ArtworkGuard.httpsHost("not a url"))
    }

    @Test
    fun onlyImageContentTypesPass() {
        assertTrue(ArtworkGuard.isImageType("image/jpeg"))
        assertTrue(ArtworkGuard.isImageType("IMAGE/PNG; charset=binary"))
        assertFalse(ArtworkGuard.isImageType("text/html"))
        assertFalse(ArtworkGuard.isImageType(null))
    }

    @Test
    fun theSizeCapIsExactlyOneMebibyte() {
        assertEquals(1 shl 20, ArtworkGuard.readCapped(ByteArrayInputStream(ByteArray(1 shl 20))).size)
        try { ArtworkGuard.readCapped(ByteArrayInputStream(ByteArray((1 shl 20) + 1))); fail() } catch (_: IOException) { }
    }

    private class Response(override val status: Int, override val contentType: String?, bytes: ByteArray) : ArtworkResponse {
        override val body: InputStream = ByteArrayInputStream(bytes)
        override fun close() {}
    }

    private fun fetcher(
        before: List<String>, after: List<String> = before, response: Response? = Response(200, "image/png", byteArrayOf(1, 2, 3)),
    ): Pair<ArtworkFetcher, IntArray> {
        val calls = intArrayOf(0, 0)
        val resolver = HostResolver { calls[0]++; (if (calls[0] == 1) before else after).map(::ip) }
        val opener = ArtworkOpener { _, timeout -> assertEquals(2_500, timeout); calls[1]++; response ?: throw IOException("x") }
        return ArtworkFetcher(resolver, opener) to calls
    }

    @Test
    fun aGoodImageIsReturned() {
        val (f, _) = fetcher(listOf("8.8.8.8"))
        assertArrayEquals(byteArrayOf(1, 2, 3), f.fetch("https://example.com/a.png"))
    }

    @Test
    fun aPrivateHostIsNeverContacted() {
        val (f, calls) = fetcher(listOf("192.168.0.9"))
        assertNull(f.fetch("https://example.com/a.png"))
        assertEquals(0, calls[1])
    }

    @Test
    fun aHostThatChangesToAPrivateAddressAfterTheCheckIsRefused() {
        val (f, _) = fetcher(before = listOf("8.8.8.8"), after = listOf("127.0.0.1"))
        assertNull(f.fetch("https://example.com/a.png"))
    }

    @Test
    fun redirectsNonImagesAndErrorsAreRefused() {
        assertNull(fetcher(listOf("8.8.8.8"), response = Response(302, "image/png", byteArrayOf(1))).first.fetch("https://e.com/a"))
        assertNull(fetcher(listOf("8.8.8.8"), response = Response(200, "text/html", byteArrayOf(1))).first.fetch("https://e.com/a"))
        assertNull(fetcher(listOf("8.8.8.8"), response = null).first.fetch("https://e.com/a"))
        assertNull(fetcher(listOf("8.8.8.8")).first.fetch("http://e.com/a"))
    }

    @Test
    fun localAudioAcceptsOnlyContentUris() {
        assertTrue(AudioUri.isAcceptedScheme("content"))
        assertTrue(AudioUri.isAcceptedScheme("CONTENT"))
        for (bad in listOf("file", "http", "https", "android.resource", "intent", "javascript", "", null)) {
            assertFalse("$bad accepted", AudioUri.isAcceptedScheme(bad))
        }
    }

    @Test
    fun theSelectedPlayerWinsAndAPlayingOneIsPreferred() {
        data class P(val pkg: String, val playing: Boolean)
        val list = listOf(P("a", false), P("b", false), P("b", true), P("c", true))
        fun pick(sel: String) = MusicPlayer.pickCurrent(list, sel, { it.pkg }) { it.playing }
        assertEquals(P("b", true), pick(""))             // none selected: first one that is playing
        assertEquals(P("b", true), pick("b"))
        assertEquals(P("a", false), pick("a"))           // nothing playing: first of the selected
        assertNull(pick("zzz"))
        assertNull(MusicPlayer.pickCurrent<P>(null, "", { it.pkg }) { true })
        assertEquals(16, MusicPlayer.SUPPORTED.size)
    }
}
