package com.example.rideassistant;

import android.net.Uri;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.*;

final class NavigationRoute {
    static final ExecutorService IO = Executors.newSingleThreadExecutor();
    static final ExecutorService IMPORT = Executors.newFixedThreadPool(2);
    private static final Pattern URL = Pattern.compile("https://[^\\s<>]+");
    private static final Pattern COORDINATES = Pattern.compile(
            "^\\s*(-?\\d+(?:\\.\\d+)?)\\s*,\\s*(-?\\d+(?:\\.\\d+)?)\\s*$");
    private static final Pattern PIN = Pattern.compile("!3d(-?\\d+\\.\\d+)!4d(-?\\d+\\.\\d+)");

    static final class Point {
        final double lat, lon;
        Point(double lat, double lon) { this.lat = lat; this.lon = lon; }
        JSONArray json() { return new JSONArray(java.util.Arrays.asList(lat, lon)); }
    }
    static final class Destination {
        final Point point;
        final String label;
        Destination(Point point, String label) { this.point = point; this.label = label; }
    }
    static final class SharedPlaceName extends IOException {
        final String query;
        SharedPlaceName(String query) { this.query = query; }
    }
    static final class Step {
        final int index;
        final int type;
        final String text, voice;
        Step(JSONObject value) throws JSONException {
            index = value.getInt("begin_shape_index");
            type = value.optInt("type");
            text = value.optString("instruction", "Continue");
            voice = value.optString("verbal_pre_transition_instruction", text);
        }
        String arrow() {
            switch (type) {
                case 9: case 10: case 11: case 18: case 20: case 23: return "↱";
                case 14: case 15: case 16: case 19: case 21: case 24: return "↰";
                case 12: case 13: return "↶";
                case 26: case 27: return "↻";
                case 4: case 5: case 6: return "●";
                default: return "↑";
            }
        }
    }
    final Destination destination;
    final List<Point> points;
    final List<Step> steps;
    final double[] metres;
    final double seconds;
    private NavigationRoute(Destination destination, JSONObject trip) throws JSONException {
        this.destination = destination;
        JSONObject leg = trip.getJSONArray("legs").getJSONObject(0);
        points = decode(leg.getString("shape"));
        if (points.size() < 2) throw new JSONException("Empty route");
        metres = new double[points.size()];
        for (int i = 1; i < metres.length; i++) metres[i] = metres[i - 1] + distance(points.get(i - 1), points.get(i));
        seconds = trip.getJSONObject("summary").getDouble("time");
        steps = new ArrayList<>();
        JSONArray maneuvers = leg.getJSONArray("maneuvers");
        for (int i = 0; i < maneuvers.length(); i++) {
            Step step = new Step(maneuvers.getJSONObject(i));
            if (step.index >= 0 && step.index < points.size()) steps.add(step);
        }
    }
    double length() { return metres[metres.length - 1]; }
    JSONArray geometry() {
        JSONArray a = new JSONArray();
        for (Point p : points) a.put(p.json());
        return a;
    }
    static Point coordinates(String text) {
        if (text == null) return null;
        Matcher match = COORDINATES.matcher(text);
        if (!match.matches()) return null;
        return valid(Double.parseDouble(match.group(1)), Double.parseDouble(match.group(2)));
    }
    private static Point valid(double lat, double lon) {
        return Math.abs(lat) <= 90 && Math.abs(lon) <= 180 ? new Point(lat, lon) : null;
    }
    static String sharedSearchQuery(String text) {
        Matcher link = URL.matcher(text);
        if (!link.find()) return "";
        try {
            if (!isGoogleMapLink(new URL(link.group()))) return "";
        } catch (MalformedURLException invalid) {
            return "";
        }
        StringBuilder query = new StringBuilder();
        for (String line : URL.matcher(text).replaceAll("").split("\\R")) {
            String part = line.trim();
            if (part.isEmpty() || part.equalsIgnoreCase("Google Maps") || part.equalsIgnoreCase("Dropped pin")
                    || part.equalsIgnoreCase("Shared via Google Maps") || part.equalsIgnoreCase("Location shared via Google Maps")
                    || part.equalsIgnoreCase("See this place on Google Maps")) continue;
            if (query.length() > 0) query.append(", ");
            query.append(part);
        }
        return query.length() <= 250 ? query.toString() : "";
    }
    static Destination importDestination(String text) throws IOException {
        Point explicit = coordinates(text);
        if (explicit != null) return new Destination(explicit, "Dropped pin");
        Matcher match = URL.matcher(text);
        if (!match.find()) throw new IOException("Paste map coordinates or share a Google Maps pin.");
        URL link = new URL(match.group());
        long deadline = android.os.SystemClock.elapsedRealtime() + 6000;
        for (int redirects = 0; redirects < 6; redirects++) {
            String host = link.getHost().toLowerCase(java.util.Locale.ROOT);
            if (!isGoogleMapLink(link)) throw new IOException("Share a supported Google Maps link.");
            Uri uri = Uri.parse(link.toString());
            boolean directions = link.getPath().contains("/dir");
            String target = directions ? uri.getQueryParameter("destination")
                    : first(uri.getQueryParameter("query"), uri.getQueryParameter("q"));
            Point p = coordinates(target);
            if (p == null && !directions) {
                Matcher pin = PIN.matcher(Uri.decode(link.toString()));
                if (pin.find()) p = valid(Double.parseDouble(pin.group(1)), Double.parseDouble(pin.group(2)));
            }
            String label = "Shared destination";
            List<String> segments = uri.getPathSegments();
            int place = segments.indexOf("place");
            if (place >= 0 && place + 1 < segments.size()) label = segments.get(place + 1).replace('+', ' ');
            if (p != null) return new Destination(p, label);
            if (!(host.equals("maps.app.goo.gl") || host.equals("goo.gl"))) {
                String query = target != null ? target : place >= 0 ? label : "";
                if (!query.trim().isEmpty() && query.length() <= 250) throw new SharedPlaceName(query);
                break;
            }
            Point sharedPin = coordinates(sharedSearchQuery(text));
            if (sharedPin != null) return new Destination(sharedPin, "Shared destination");
            int remaining = (int) (deadline - android.os.SystemClock.elapsedRealtime());
            if (remaining <= 0) throw new SocketTimeoutException("Destination lookup timed out");
            HttpURLConnection conn = connection(link);
            conn.setConnectTimeout(Math.min(3500, remaining));
            conn.setReadTimeout(Math.min(3500, remaining));
            try {
                conn.setInstanceFollowRedirects(false);
                int status = conn.getResponseCode();
                String next = conn.getHeaderField("Location");
                if (status < 300 || status >= 400 || next == null) break;
                link = new URL(link, next);
            } finally { conn.disconnect(); }
        }
        throw new IOException("This link did not include a usable pin. Drop the destination on the map or enter its coordinates.");
    }
    private static boolean isGoogleMapLink(URL link) {
        String host = link.getHost().toLowerCase(java.util.Locale.ROOT);
        return "https".equals(link.getProtocol()) && link.getUserInfo() == null
                && (link.getPort() == -1 || link.getPort() == 443)
                && (host.equals("maps.app.goo.gl") || host.equals("goo.gl") || host.equals("www.google.com")
                || host.equals("maps.google.com") || host.equals("google.com"));
    }
    private static String first(String a, String b) { return a != null ? a : b; }
    static NavigationRoute fetch(Point origin, Destination destination) throws Exception {
        return fetch(origin, destination, false);
    }
    static NavigationRoute fetch(Point origin, Destination destination, boolean approximateOrigin) throws Exception {
        JSONObject start = location(origin);
        if (approximateOrigin) start.put("radius", 0); // Use the closest routable road for an estimated start.
        JSONObject request = new JSONObject().put("costing", "motorcycle")
                .put("units", "kilometers")
                .put("locations", new JSONArray().put(start).put(location(destination.point)));
        HttpURLConnection conn = connection(new URL("https://valhalla1.openstreetmap.de/route"));
        try {
            conn.setRequestMethod("POST");
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("X-Client-Id", "ride-assistant");
            conn.setDoOutput(true);
            try (OutputStream stream = conn.getOutputStream()) {
                stream.write(request.toString().getBytes(StandardCharsets.UTF_8));
            }
            int status = conn.getResponseCode();
            if (status != 200) throw new IOException("Routing service returned " + status + ".");
            try (InputStream stream = conn.getInputStream()) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int count;
                while ((count = stream.read(buffer)) != -1) {
                    if (body.size() + count > 4_000_000) throw new IOException("Route is too large.");
                    body.write(buffer, 0, count);
                }
                return new NavigationRoute(destination, new JSONObject(
                        new String(body.toByteArray(), StandardCharsets.UTF_8)).getJSONObject("trip"));
            }
        } finally { conn.disconnect(); }
    }
    private static JSONObject location(Point p) throws JSONException {
        return new JSONObject().put("lat", p.lat).put("lon", p.lon);
    }
    private static HttpURLConnection connection(URL url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(7500);
        conn.setReadTimeout(10000);
        conn.setRequestProperty("User-Agent", "RideAssistant/0.8 Navigation");
        return conn;
    }
    private static List<Point> decode(String shape) throws JSONException {
        ArrayList<Point> points = new ArrayList<>();
        int[] cursor = {0};
        long lat = 0, lon = 0;
        while (cursor[0] < shape.length()) {
            lat += delta(shape, cursor);
            lon += delta(shape, cursor);
            Point point = valid(lat / 1e6, lon / 1e6);
            if (point == null) throw new JSONException("Invalid route geometry");
            points.add(point);
        }
        return points;
    }
    private static long delta(String input, int[] cursor) throws JSONException {
        long sum = 0;
        for (int shift = 0; shift <= 30 && cursor[0] < input.length(); shift += 5) {
            int value = input.charAt(cursor[0]++) - 63;
            if (value < 0 || value > 63) break;
            sum |= (long) (value & 31) << shift;
            if ((value & 32) == 0) return (sum & 1) != 0 ? ~(sum >> 1) : sum >> 1;
        }
        throw new JSONException("Invalid encoded route");
    }
    static double distance(Point a, Point b) {
        float[] result = new float[1];
        android.location.Location.distanceBetween(a.lat, a.lon, b.lat, b.lon, result);
        return result[0];
    }
}
