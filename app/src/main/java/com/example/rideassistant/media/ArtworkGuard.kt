package com.example.rideassistant.media

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI

/**
 * Rules for fetching album artwork from a URL a music player supplied. https only, no
 * redirects, at most 1 MiB, 2.5 s timeouts, an image content type, and the host must resolve
 * only to public addresses. Nothing here logs a URL.
 */
object ArtworkGuard {
    const val MAX_BYTES = 1 shl 20
    const val TIMEOUT_MS = 2_500

    /** True for an address a phone may fetch from: not private, loopback, link-local, multicast or unspecified. */
    fun isPublic(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
            address.isSiteLocalAddress || address.isMulticastAddress
        ) {
            return false
        }
        val b = address.address
        return when (address) {
            is Inet4Address -> {
                val first = b[0].toInt() and 255
                val second = b[1].toInt() and 255
                !(first == 0 || (first == 100 && second in 64..127) || first >= 240)   // this-network, CGNAT, reserved
            }
            is Inet6Address -> {
                val first = b[0].toInt() and 255
                // Unique-local fc00::/7. IPv4-mapped addresses are judged by their IPv4 part.
                if ((first and 0xFE) == 0xFC) false else if (isV4Mapped(b)) isPublic(InetAddress.getByAddress(b.copyOfRange(12, 16))) else true
            }
            else -> false
        }
    }

    private fun isV4Mapped(b: ByteArray): Boolean =
        b.size == 16 && (0 until 10).all { b[it].toInt() == 0 } && b[10].toInt() == -1 && b[11].toInt() == -1

    /** The host of an acceptable https URL, or null. No user info, no missing host. */
    fun httpsHost(url: String): String? = try {
        val uri = URI(url)
        if (uri.scheme.equals("https", ignoreCase = true) && uri.userInfo == null && !uri.host.isNullOrEmpty()) uri.host else null
    } catch (_: Exception) {
        null
    }

    fun isImageType(contentType: String?): Boolean =
        contentType?.substringBefore(';')?.trim()?.lowercase()?.startsWith("image/") == true

    /** Read at most [MAX_BYTES]. Throws if the stream has more. */
    @Throws(IOException::class)
    fun readCapped(input: InputStream, limit: Int = MAX_BYTES): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return out.toByteArray()
            total += n
            if (total > limit) throw IOException("Artwork too large")
            out.write(buffer, 0, n)
        }
    }

    /** All addresses must be public, and there must be at least one. */
    fun allPublic(addresses: List<InetAddress>): Boolean = addresses.isNotEmpty() && addresses.all(::isPublic)
}

/** One HTTP response, as much as the guard needs. */
interface ArtworkResponse : AutoCloseable {
    val status: Int
    val contentType: String?
    val body: InputStream
}

fun interface ArtworkOpener {
    @Throws(IOException::class)
    fun open(url: String, timeoutMs: Int): ArtworkResponse
}

fun interface HostResolver {
    @Throws(IOException::class)
    fun resolve(host: String): List<InetAddress>
}

/** Fetches artwork under the [ArtworkGuard] rules, returning bytes or null. Never throws, never logs. */
class ArtworkFetcher(private val resolver: HostResolver, private val opener: ArtworkOpener) {
    fun fetch(url: String): ByteArray? {
        val host = ArtworkGuard.httpsHost(url) ?: return null
        return try {
            val before = resolver.resolve(host)
            if (!ArtworkGuard.allPublic(before)) return null
            opener.open(url, ArtworkGuard.TIMEOUT_MS).use { response ->
                if (response.status != 200 || !ArtworkGuard.isImageType(response.contentType)) return null
                // The connection used a fresh lookup. Check again so a changed answer is refused.
                val after = resolver.resolve(host)
                if (!ArtworkGuard.allPublic(after) || after.none { a -> before.any { it == a } }) return null
                ArtworkGuard.readCapped(response.body)
            }
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }
}
