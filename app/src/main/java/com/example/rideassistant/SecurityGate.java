package com.example.rideassistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Debug;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.io.BufferedReader;
import java.io.FileReader;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Raises the cost of modified local releases. APK signing remains the trust anchor. */
final class SecurityGate {
    private static final String MESSAGE = "Security Violation: Unauthorized tampering or reverse-engineering environment detected. Execution terminated.";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WATCH = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "ride-integrity");
        thread.setDaemon(true);
        return thread;
    });
    private static volatile boolean started, violated;
    private static Application application;
    private static WeakReference<Activity> visible = new WeakReference<>(null);
    private static boolean dialogShown;

    static void start(Application app) {
        if (!BuildConfig.SECURE_RELEASE || started) return;
        application = app;
        started = true;
        if (!verify(app)) { fail(app); return; }
        if (!SecurePrefs.migrate(app)) { fail(app); return; }
        SharedPreferences ridePrefs = SecurePrefs.ride(app);
        try { RideStore.read(ridePrefs); }
        catch (RuntimeException error) { fail(app); return; }
        if (!RideStore.secureReady(ridePrefs)) { fail(app); return; }
        schedule(app);
    }

    static boolean allowed(Context context) {
        return !BuildConfig.SECURE_RELEASE || (started && !violated);
    }

    static void violate(Context context) { if (BuildConfig.SECURE_RELEASE) fail(context); }
    static void violate() { if (BuildConfig.SECURE_RELEASE && application != null) fail(application); }

    static void attach(Activity activity) {
        if (!BuildConfig.SECURE_RELEASE) return;
        visible = new WeakReference<>(activity);
        if (violated) showViolation(activity);
    }

    static void detach(Activity activity) {
        if (visible.get() == activity) visible.clear();
    }

    private static void schedule(Application app) {
        MAIN.postDelayed(() -> {
            if (violated) return;
            WATCH.execute(() -> {
                if (!verify(app) || !dataSafe(app)) MAIN.post(() -> fail(app));
                else MAIN.post(() -> schedule(app));
            });
        }, TimeUnit.SECONDS.toMillis(30));
    }

    private static boolean verify(Context context) {
        if ((context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0
                || Debug.isDebuggerConnected() || Debug.waitingForDebugger()) return false;
        try {
            if (traced() || injected()) return false;
            if (!signedByExpectedCertificate(context)) return false;
            return assetMatches(context, "index.android.bundle", SecureBuildValues.BUNDLE)
                    && assetMatches(context, "vector-basemap.js", SecureBuildValues.MAP)
                    && assetMatches(context, "leaflet.js", SecureBuildValues.LEAFLET);
        } catch (Exception failure) {
            return false;
        }
    }

    private static boolean dataSafe(Context context) {
        try {
            android.content.SharedPreferences prefs = SecurePrefs.ride(context);
            if (prefs.contains(FuelTracking.REMAINING)) prefs.getFloat(FuelTracking.REMAINING, -1);
            if (prefs.contains(FuelTracking.CAPACITY)) prefs.getFloat(FuelTracking.CAPACITY, -1);
            return RideStore.secureReady(prefs);
        } catch (RuntimeException failure) { return false; }
    }

    private static boolean traced() throws Exception {
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/self/status"))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("TracerPid:")) return Integer.parseInt(line.substring(10).trim()) != 0;
            }
        }
        throw new IllegalStateException("missing tracer status");
    }

    private static boolean injected() throws Exception {
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/self/maps"))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String lower = line.toLowerCase(Locale.ROOT);
                if (lower.contains("frida-agent") || lower.contains("libfrida")
                        || lower.contains("libxposed") || lower.contains("libsubstrate")) return true;
            }
        }
        return false;
    }

    private static boolean signedByExpectedCertificate(Context context) throws Exception {
        String expected = BuildConfig.SECURE_SIGNER_SHA256;
        if (expected.length() != 64) return false;
        PackageManager packages = context.getPackageManager();
        Signature[] signers;
        if (Build.VERSION.SDK_INT >= 28) {
            PackageInfo info = packages.getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
            if (info.signingInfo == null) return false;
            signers = info.signingInfo.getApkContentsSigners();
        } else {
            PackageInfo info = packages.getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNATURES);
            signers = info.signatures;
        }
        if (signers == null || signers.length != 1) return false;
        byte[] actual = MessageDigest.getInstance("SHA-256").digest(signers[0].toByteArray());
        byte[] pinned = hex(expected);
        return MessageDigest.isEqual(actual, pinned);
    }

    private static byte[] hex(String text) {
        byte[] value = new byte[text.length() / 2];
        for (int i = 0; i < value.length; i++)
            value[i] = (byte) Integer.parseInt(text.substring(i * 2, i * 2 + 2), 16);
        return value;
    }

    private static boolean assetMatches(Context context, String name, String expected) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = context.getAssets().open(name)) {
            byte[] buffer = new byte[8192];
            int length;
            while ((length = input.read(buffer)) != -1) digest.update(buffer, 0, length);
            java.util.Arrays.fill(buffer, (byte) 0);
        }
        return MessageDigest.isEqual(digest.digest(), hex(expected));
    }

    private static void fail(Context context) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(() -> fail(context));
            return;
        }
        if (violated) return;
        violated = true;
        RideStore.forgetDecryptedCache();
        Log.w("RideSecurity", "security_gate_failed");
        context.getSharedPreferences("ride_security", Context.MODE_PRIVATE).edit()
                .putLong("last_violation_ms", System.currentTimeMillis()).apply();
        context.stopService(new Intent(context, SpeedService.class));
        context.stopService(new Intent(context, NavigationService.class));
        context.stopService(new Intent(context, LocalPlaybackService.class));
        Activity activity = visible.get();
        if (activity != null) showViolation(activity);
        MAIN.postDelayed(() -> System.exit(1), TimeUnit.SECONDS.toMillis(15));
    }

    private static void showViolation(Activity activity) {
        if (dialogShown || activity.isFinishing()) return;
        dialogShown = true;
        new AlertDialog.Builder(activity).setTitle("Security Violation")
                .setMessage(MESSAGE).setCancelable(false)
                .setPositiveButton("Close", (dialog, which) -> {
                    activity.finishAndRemoveTask();
                    System.exit(1);
                }).show();
    }
}
