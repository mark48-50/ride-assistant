package com.example.rideassistant.ui.components

import android.annotation.SuppressLint
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import java.net.URI

/**
 * Everything the street-map WebView is allowed to do, in one place so it can be tested.
 *
 * The page is a bundled Leaflet page that the app builds itself. It may run JavaScript and fetch
 * map tiles from one https host. It may not navigate, open windows, read files, call the app, or
 * load anything over plain http.
 */
object StreetMapPolicy {
    /** The only host a tile request may reach. Change the tile provider here and nowhere else. */
    const val TILE_HOST = "tile.openstreetmap.org"

    /**
     * Base URL given to `loadDataWithBaseURL`; it becomes the page origin and the Referer for tile
     * requests. PLACEHOLDER until the owner supplies a neutral contact URL (see MIGRATION_NOTES.md).
     */
    const val CONTACT_URL = "https://example.com/ride-assistant"

    /** Product token for the User-Agent; OpenStreetMap asks for an identifying agent with a contact. */
    fun userAgent(versionName: String, webViewAgent: String): String =
        "RideAssistant/$versionName (Android; $CONTACT_URL) $webViewAgent"

    /** True only for `https://tile.openstreetmap.org/<z>/<x>/<y>.png` with no user info, port or query. */
    fun allowsRequest(url: String?): Boolean {
        if (url == null) return false
        val uri = try { URI(url) } catch (_: Exception) { return false }
        return uri.scheme == "https" && uri.host == TILE_HOST && uri.userInfo == null && uri.port == -1 &&
            uri.query == null && uri.fragment == null && TILE_PATH.matches(uri.rawPath ?: "")
    }

    private val TILE_PATH = Regex("/\\d{1,2}/\\d{1,7}/\\d{1,7}\\.png")

    /** Applies every restriction. JavaScript stays on because the bundled map page needs it. */
    @SuppressLint("SetJavaScriptEnabled")
    @Suppress("DEPRECATION")
    fun apply(settings: WebSettings) {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.allowFileAccessFromFileURLs = false
        settings.allowUniversalAccessFromFileURLs = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.safeBrowsingEnabled = true
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(false)
        settings.setGeolocationEnabled(false)
        settings.databaseEnabled = false
        settings.saveFormData = false
    }

    /** Denies every navigation and every request except a tile, and survives a renderer crash. */
    class Client(private val onFailed: () -> Unit, private val onReady: (WebView) -> Unit) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            if (allowsRequest(request.url.toString())) null
            else WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))

        override fun onPageFinished(view: WebView, url: String?) = onReady(view)

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            onFailed()
            return true
        }
    }
}
