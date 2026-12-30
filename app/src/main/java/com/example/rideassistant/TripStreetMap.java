package com.example.rideassistant;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.view.MotionEvent;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Online OpenStreetMap layer. The native GPS track remains available offline. */
final class TripStreetMap extends WebView {
    private static String leafletCss;
    private static String leafletJs;

    static boolean available(Context context) {
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        if (manager == null || manager.getActiveNetwork() == null) return false;
        NetworkCapabilities caps = manager.getNetworkCapabilities(manager.getActiveNetwork());
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    TripStreetMap(Context context, RideRouteView.Prepared route, double average) {
        super(context);
        // Dark until the tiles arrive, instead of a white flash.
        setBackgroundColor(RideTheme.color(context, "card"));
        setContentDescription("OpenStreetMap street map of the saved ride. Pinch to zoom and drag to explore. "
                + "Turquoise marks the start, red marks the end, amber marks below-average speed.");
        WebSettings settings = getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setUserAgentString("RideAssistant/0.8.2 (Android; https://github.com/mark48-50/ride-assistant) "
                + settings.getUserAgentString());
        setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                evaluateJavascript("!!window.fitRideRoute", ready -> {
                    if (!"true".equals(ready)) setVisibility(GONE);
                });
            }
        });
        setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN
                    || event.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN) {
                getParent().requestDisallowInterceptTouchEvent(true);
            } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                getParent().requestDisallowInterceptTouchEvent(false);
            }
            return false;
        });
        try {
            loadDataWithBaseURL("https://mark48-50.github.io/ride-assistant/",
                    page(context, route, average), "text/html", "UTF-8", null);
        } catch (IOException unavailable) {
            setVisibility(GONE);
        }
    }

    void applyTheme() {
        evaluateJavascript("window.setRideTheme&&setRideTheme(" + RideTheme.light(getContext()) + ")", null);
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        if (width > 0 && height > 0) {
            post(() -> evaluateJavascript("window.fitRideRoute&&window.fitRideRoute()", null));
        }
    }

    private static String point(RideRouteView.Prepared route, int i) {
        return String.format(Locale.US, "[%.5f,%.5f]",
                route.lat[i] / 100000d, route.lon[i] / 100000d);
    }

    static synchronized String asset(Context context, String name) throws IOException {
        if ("leaflet.css".equals(name) && leafletCss != null) return leafletCss;
        if ("leaflet.js".equals(name) && leafletJs != null) return leafletJs;
        String source;
        try (java.io.InputStream stream = context.getAssets().open(name)) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = stream.read(buffer)) != -1) bytes.write(buffer, 0, count);
            source = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        }
        if ("leaflet.css".equals(name)) leafletCss = source;
        else if ("leaflet.js".equals(name)) leafletJs = source;
        return source;
    }

    private static String page(Context context, RideRouteView.Prepared route, double average) throws IOException {
        StringBuilder lines = new StringBuilder();
        RouteSegments.visit(route.times, route.speed, average, (start, end, below) -> {
            if (lines.length() > 0) lines.append(',');
            lines.append("{points:[");
            for (int i = start; i <= end; i++) {
                if (i > start) lines.append(',');
                lines.append(point(route, i));
            }
            lines.append("],color:'").append(below ? "#ffa452" : "#30f2e4").append("'}");
        });
        StringBuilder all = new StringBuilder("[");
        for (int i = 0; i < route.times.length; i++) {
            if (i > 0) all.append(',');
            all.append(point(route, i));
        }
        all.append(']');
        return "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no'>"
                + "<style>" + asset(context, "leaflet.css") + "</style>"
                + "<style>html,body,#map{height:100%;width:100%;margin:0;background:#122126}"
                + ".leaflet-container{background:#122126}.leaflet-control-attribution{font:11px sans-serif!important}"
                + "html.light path[fill='#30f2e4']{fill:" + RideTheme.token(context, "route", true) + "}"
                + "html.light,html.light body,html.light #map,html.light .leaflet-container{background:"
                + RideTheme.token(context, "card", true) + "}"
                + "</style></head><body><div id='map'></div>"
                + "<script>" + asset(context, "leaflet.js") + "</script>"
                + "<script>" + asset(context, "vector-basemap.js") + "</script>"
                + "<script>if(window.L){const map=L.map('map',{zoomControl:true,scrollWheelZoom:false});"
                + "setRideTheme(" + RideTheme.light(context) + ");addRideBasemap(map);"
                + "const all=" + all + ";const lines=[" + lines + "];"
                + "const drawn=lines.map(s=>[s.color,L.polyline(s.points,{color:s.color,weight:5,opacity:.95}).addTo(map)]);"
                + "window.rideRecolour=()=>drawn.forEach(([c,l])=>l.setStyle({color:!rideLight?c:c==='#ffa452'?'"
                + RideTheme.token(context, "warn", true) + "':'" + RideTheme.token(context, "route", true) + "'}));"
                + "rideRecolour();"
                + "const pin=(p,c,label)=>L.circleMarker(p,{radius:9,color:'#ffffff',weight:2,fillColor:c,fillOpacity:1}).addTo(map).bindPopup(label);"
                + "const loop=all.length>1&&all[0][0]===all[all.length-1][0]&&all[0][1]===all[all.length-1][1];"
                + "pin(all[0],'#30f2e4',loop?'Start and end':'Start');"
                + "if(all.length>1&&!loop)"
                + "pin(all[all.length-1],'#ff6868','End');"
                + "const bounds=L.latLngBounds(all).pad(.15);"
                + "window.fitRideRoute=()=>{map.invalidateSize(true);map.fitBounds(bounds,{maxZoom:16})};"
                + "window.fitRideRoute();}"
                + "</script></body></html>";
    }
}
