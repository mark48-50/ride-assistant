package com.example.rideassistant.ui

import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.rideassistant.ui.components.StreetMapPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Each WebView restriction is set, and a navigation or request to another host is blocked. */
@RunWith(AndroidJUnit4::class)
class StreetMapWebViewTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun onMain(block: () -> Unit) {
        val done = CountDownLatch(1)
        var error: Throwable? = null
        instrumentation.runOnMainSync { try { block() } catch (t: Throwable) { error = t } finally { done.countDown() } }
        done.await(10, TimeUnit.SECONDS)
        error?.let { throw it }
    }

    private fun request(url: String, mainFrame: Boolean = true) = object : WebResourceRequest {
        override fun getUrl(): Uri = Uri.parse(url)
        override fun isForMainFrame() = mainFrame
        override fun isRedirect() = false
        override fun hasGesture() = false
        override fun getMethod() = "GET"
        override fun getRequestHeaders(): Map<String, String> = emptyMap()
    }

    @Test fun everyRestrictionIsSet() = onMain {
        val view = WebView(instrumentation.targetContext)
        StreetMapPolicy.apply(view.settings)
        val s = view.settings
        assertTrue("javascript is on for the bundled page", s.javaScriptEnabled)
        assertEquals(false, s.allowFileAccess)
        assertEquals(false, s.allowContentAccess)
        @Suppress("DEPRECATION") assertEquals(false, s.allowFileAccessFromFileURLs)
        @Suppress("DEPRECATION") assertEquals(false, s.allowUniversalAccessFromFileURLs)
        assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW, s.mixedContentMode)
        assertEquals(true, s.safeBrowsingEnabled)
        assertEquals(false, s.domStorageEnabled)
        assertEquals(false, s.javaScriptCanOpenWindowsAutomatically)
        assertEquals(false, s.supportMultipleWindows())
        view.destroy()
    }

    @Test fun navigationToAnotherHostIsDeniedAndOnlyTilesAreFetched() = onMain {
        val view = WebView(instrumentation.targetContext)
        val client = StreetMapPolicy.Client(onFailed = {}, onReady = {})
        assertTrue(client.shouldOverrideUrlLoading(view, request("https://evil.example.com/")))
        assertTrue(client.shouldOverrideUrlLoading(view, request("https://${StreetMapPolicy.TILE_HOST}/1/1/1.png")))
        assertTrue(client.shouldOverrideUrlLoading(view, request("file:///data/local/tmp/x")))
        val blocked = client.shouldInterceptRequest(view, request("https://evil.example.com/a.png", false))
        assertNotNull(blocked)
        assertEquals(403, blocked!!.statusCode)
        assertEquals(403, client.shouldInterceptRequest(view, request("http://${StreetMapPolicy.TILE_HOST}/1/1/1.png", false))!!.statusCode)
        assertNull("a tile goes to the network", client.shouldInterceptRequest(view, request("https://${StreetMapPolicy.TILE_HOST}/3/4/5.png", false)))
        view.destroy()
    }

    @Test fun aPageThatTriesToLeaveStaysWhereItIs() {
        val loaded = CountDownLatch(1)
        val blocked = CountDownLatch(1)
        lateinit var view: WebView
        onMain {
            view = WebView(instrumentation.targetContext)
            StreetMapPolicy.apply(view.settings)
            view.webViewClient = object : android.webkit.WebViewClient() {
                private val inner = StreetMapPolicy.Client(onFailed = {}, onReady = { loaded.countDown() })
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                    val result = inner.shouldOverrideUrlLoading(v, r)
                    if (r.url.host == "evil.example.com") blocked.countDown()
                    return result
                }
                override fun onPageFinished(v: WebView, url: String?) = inner.onPageFinished(v, url)
            }
            view.loadDataWithBaseURL(
                StreetMapPolicy.CONTACT_URL,
                "<html><body><script>setTimeout(function(){window.location.href='https://evil.example.com/steal'},300)</script></body></html>",
                "text/html", "UTF-8", null,
            )
        }
        assertTrue("page finished loading", loaded.await(15, TimeUnit.SECONDS))
        assertTrue("the navigation attempt reached the client and was denied", blocked.await(15, TimeUnit.SECONDS))
        onMain {
            // Chromium reports a data page as about:blank; what matters is that it never moved to the other host.
            assertTrue("page left to ${view.url}", view.url?.contains("evil.example.com") != true)
            view.destroy()
        }
    }

    /** The policy client itself must let the app's own page load; an earlier version answered 403 for it and the map never appeared. */
    @Test fun theAppsOwnPageLoadsThroughThePolicyClientAndRunsItsScript() {
        val finished = CountDownLatch(1)
        lateinit var view: WebView
        onMain {
            view = WebView(instrumentation.targetContext)
            StreetMapPolicy.apply(view.settings)
            view.webViewClient = StreetMapPolicy.Client(onFailed = {}, onReady = { finished.countDown() })
            view.loadDataWithBaseURL(
                StreetMapPolicy.CONTACT_URL,
                "<html><body><script>window.fitRideRoute=function(){};</script></body></html>",
                "text/html", "UTF-8", null,
            )
        }
        assertTrue("page finished loading", finished.await(15, TimeUnit.SECONDS))
        var answer: String? = null
        val deadline = System.currentTimeMillis() + 10_000
        while (answer != "true" && System.currentTimeMillis() < deadline) {
            val got = CountDownLatch(1)
            onMain { view.evaluateJavascript("!!window.fitRideRoute") { answer = it; got.countDown() } }
            got.await(2, TimeUnit.SECONDS)
            if (answer != "true") Thread.sleep(200)
        }
        onMain { view.destroy() }
        assertEquals("the page script ran", "true", answer)
    }
}
