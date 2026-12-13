package com.example.rideassistant.ui.components

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.view.MotionEvent
import android.webkit.WebView
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import com.example.rideassistant.data.RouteCodec
import com.example.rideassistant.domain.RouteSegments
import com.example.rideassistant.ui.theme.RideColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale

/** A saved route, prepared off the main thread. Positions are the stored 1e5 degree integers. */
class PreparedRoute(val arrays: RouteCodec.Arrays) {
    val size: Int get() = arrays.times.size
    val belowAverageMs: (Double) -> Long = { average ->
        var total = 0L
        for (i in 1 until size) {
            if (RouteSegments.connected(arrays.times, i) && RouteSegments.slow(arrays.speed, i, average)) {
                total += arrays.times[i] - arrays.times[i - 1]
            }
        }
        total
    }
}

/**
 * The offline GPS track: contour texture behind, mint and amber segments, start and end markers.
 * All geometry is computed once per size in [drawWithCache]; drawing only replays it.
 */
@Composable
fun RouteCanvas(route: PreparedRoute, average: Double, modifier: Modifier = Modifier) {
    val description = "GPS route of the saved ride"
    Canvas(modifier.clipToBounds().semantics { contentDescription = description }.drawWithCache {
        val density = this.density
        val width = size.width
        val height = size.height
        val contours = Path()
        for (field in 0 until 3) {
            val cx = (if (field == 0) .14f else if (field == 1) .56f else .91f) * width
            val cy = (if (field == 0) .05f else if (field == 1) .88f else .34f) * height
            for (ring in 1..7) {
                for (i in 0..128) {
                    val angle = 2 * Math.PI * i / 128
                    val ripple = 1 + .17 * Math.sin(3 * angle + field * 2) + .09 * Math.cos(5 * angle - field)
                    val x = cx + (ring * width * .049 * ripple * Math.cos(angle)).toFloat()
                    val y = cy + (ring * height * .079 * ripple * Math.sin(angle)).toFloat()
                    if (i == 0) contours.moveTo(x, y) else contours.lineTo(x, y)
                }
                contours.close()
            }
        }
        val a = route.arrays
        val n = a.times.size
        val mint = Path()
        val amber = Path()
        var startX = 0f; var startY = 0f; var endX = 0f; var endY = 0f
        if (n >= 2 && width > 0 && height > 0) {
            var minLat = a.lat[0]; var maxLat = a.lat[0]; var minLon = a.lon[0]; var maxLon = a.lon[0]
            for (i in 1 until n) {
                minLat = Math.min(minLat, a.lat[i]); maxLat = Math.max(maxLat, a.lat[i])
                minLon = Math.min(minLon, a.lon[i]); maxLon = Math.max(maxLon, a.lon[i])
            }
            val longitudeScale = Math.max(0.01, Math.cos(Math.toRadians((minLat + maxLat) / 200000)))
            val scale = Math.min(
                width * 0.84 / Math.max(1.0, (maxLon - minLon) * longitudeScale),
                height * 0.84 / Math.max(1.0, maxLat - minLat),
            )
            val centerLon = (minLon + maxLon) / 2
            val centerLat = (minLat + maxLat) / 2
            fun x(i: Int) = (width / 2.0 + (a.lon[i] - centerLon) * scale * longitudeScale).toFloat()
            fun y(i: Int) = (height / 2.0 - (a.lat[i] - centerLat) * scale).toFloat()
            // Each connected pair is its own segment, as in the Java view, so round caps join the runs.
            for (i in 1 until n) {
                if (!RouteSegments.connected(a.times, i)) continue
                val path = if (RouteSegments.slow(a.speed, i, average)) amber else mint
                path.moveTo(x(i - 1), y(i - 1))
                path.lineTo(x(i), y(i))
            }
            startX = x(0); startY = y(0); endX = x(n - 1); endY = y(n - 1)
        }
        val contourStroke = Stroke(density * .85f)
        val lineStroke = Stroke(4 * density, cap = StrokeCap.Round)
        val radius = 5 * density
        onDrawBehind {
            drawRect(RideColors.RouteContourBack)
            drawPath(contours, RideColors.RouteContour, style = contourStroke)
            if (n >= 2) {
                drawPath(mint, RideColors.Cyan, style = lineStroke)
                drawPath(amber, RideColors.Amber, style = lineStroke)
                drawCircle(RideColors.OffWhite300, radius + 2, Offset(startX, startY))
                drawCircle(RideColors.Cyan, radius, Offset(startX, startY))
                drawCircle(RideColors.OffWhite300, radius + 2, Offset(endX, endY))
                drawCircle(RideColors.Red, radius, Offset(endX, endY))
            }
        }
    }) { }
}

private fun versionName(context: Context): String =
    try { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0" } catch (_: Exception) { "0" }

/** True when the phone has a validated internet connection, so the street map is worth loading. */
fun streetMapAvailable(context: Context): Boolean {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
    val network = manager.activeNetwork ?: return false
    val caps = manager.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

/**
 * Online OpenStreetMap layer. The WebView is locked down by [StreetMapPolicy]; the page is built off the main thread.
 */
@Composable
fun StreetMap(route: PreparedRoute, average: Double, onUnavailable: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val html by produceState<String?>(null, route, average) {
        value = withContext(Dispatchers.Default) { try { page(context, route, average) } catch (_: IOException) { null } }
        if (value == null) onUnavailable()
    }
    val page = html ?: return
    // WebView reports a finished load for its initial blank page too, so "no map yet" is not a failure on
    // its own. The page announces itself by defining fitRideRoute; if that never happens the map is dropped.
    var ready by androidx.compose.runtime.remember(page) { androidx.compose.runtime.mutableStateOf(false) }
    val webView = androidx.compose.runtime.remember(page) { arrayOfNulls<WebView>(1) }
    androidx.compose.runtime.LaunchedEffect(page) {
        var waited = 0
        while (!ready && waited < 12_000) {
            kotlinx.coroutines.delay(300)
            waited += 300
            webView[0]?.evaluateJavascript("!!window.fitRideRoute") { answer -> if (answer == "true") ready = true }
        }
        if (!ready) onUnavailable()
    }
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                webView[0] = this
                // Without explicit match-parent params the WebView sizes to its content and lays the page out 0 px high.
                layoutParams = android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                )
                contentDescription = "OpenStreetMap street map of the saved ride. Pinch to zoom and drag to explore. " +
                    "Turquoise marks the start, red marks the end, amber marks below-average speed."
                StreetMapPolicy.apply(settings)
                settings.userAgentString = StreetMapPolicy.userAgent(versionName(ctx), settings.userAgentString)
                webViewClient = StreetMapPolicy.Client(onFailed = onUnavailable) { view ->
                    view.evaluateJavascript("!!window.fitRideRoute") { answer -> if (answer == "true") ready = true }
                }
                setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> v.parent?.requestDisallowInterceptTouchEvent(true)
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                    false
                }
                // Blink lays the page out against the size it has at load, so wait until the view has one.
                var started = false
                addOnLayoutChangeListener { view, left, top, right, bottom, _, _, _, _ ->
                    if (!started && right - left > 0 && bottom - top > 0) {
                        started = true
                        (view as WebView).loadDataWithBaseURL(StreetMapPolicy.CONTACT_URL, page, "text/html", "UTF-8", null)
                    }
                }
            }
        },
        onRelease = { webView[0] = null; it.destroy() },
        update = { it.post { it.evaluateJavascript("window.fitRideRoute&&window.fitRideRoute()", null) } },
        modifier = modifier,
    )
}

private val assetCache = HashMap<String, String>()

@Synchronized
private fun asset(context: Context, name: String): String =
    assetCache.getOrPut(name) { context.assets.open(name).use { String(it.readBytes(), Charsets.UTF_8) } }

private fun point(a: RouteCodec.Arrays, i: Int): String =
    String.format(Locale.US, "[%.5f,%.5f]", a.lat[i] / 100000.0, a.lon[i] / 100000.0)

private fun page(context: Context, route: PreparedRoute, average: Double): String {
    val a = route.arrays
    val lines = StringBuilder()
    RouteSegments.visit(a.times, a.speed, average) { start, end, below ->
        if (lines.isNotEmpty()) lines.append(',')
        lines.append("{points:[")
        for (i in start..end) {
            if (i > start) lines.append(',')
            lines.append(point(a, i))
        }
        lines.append("],color:'").append(if (below) "#ffa452" else "#30f2e4").append("'}")
    }
    val all = StringBuilder("[")
    for (i in 0 until a.times.size) {
        if (i > 0) all.append(',')
        all.append(point(a, i))
    }
    all.append(']')
    return "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no'>" +
        "<style>" + asset(context, "leaflet.css") + "</style>" +
        "<style>html,body{margin:0;height:100%;overflow:hidden;background:#122126}#map{position:absolute;top:0;left:0;right:0;bottom:0;background:#122126}" +
        ".leaflet-container{background:#122126}.leaflet-control-attribution{font:11px sans-serif!important}" +
        "</style></head><body><div id='map'></div>" +
        "<script>" + asset(context, "leaflet.js") + "</script>" +
        "<script>if(window.L){const map=L.map('map',{zoomControl:true,scrollWheelZoom:false});" +
        "L.tileLayer('https://"+StreetMapPolicy.TILE_HOST+"/{z}/{x}/{y}.png'," +
        "{attribution:'&copy; OpenStreetMap contributors',maxZoom:19}).addTo(map);" +
        "const all=" + all + ";const lines=[" + lines + "];" +
        "lines.forEach(s=>L.polyline(s.points,{color:s.color,weight:5,opacity:.95}).addTo(map));" +
        "const pin=(p,c,label)=>L.circleMarker(p,{radius:9,color:'#e8e5dc',weight:2,fillColor:c,fillOpacity:1}).addTo(map).bindPopup(label);" +
        "const loop=all.length>1&&all[0][0]===all[all.length-1][0]&&all[0][1]===all[all.length-1][1];" +
        "pin(all[0],'#30f2e4',loop?'Start and end':'Start');" +
        "if(all.length>1&&!loop)" +
        "pin(all[all.length-1],'#ff6868','End');" +
        "const bounds=L.latLngBounds(all).pad(.15);" +
        "window.fitRideRoute=()=>{map.invalidateSize(true);map.fitBounds(bounds,{maxZoom:16})};" +
        "window.addEventListener('load',()=>requestAnimationFrame(window.fitRideRoute),{once:true});}" +
        "</script></body></html>"
}
