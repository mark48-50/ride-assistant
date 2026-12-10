package com.example.rideassistant.probe;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.ViewAnimator;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;

/** Run with -e motion normal or -e motion reduced after setting the Android animator scale. */
public final class InterfaceMotionProbe extends Instrumentation {
    private boolean reduced, screenshots;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        reduced = "reduced".equals(args.getString("motion"));
        screenshots = "true".equals(args.getString("screenshots"));
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        Activity activity = null;
        int status = Activity.RESULT_CANCELED;
        try {
            check(!getTargetContext().getSharedPreferences("ride_speed", 0).contains("ride_started"),
                    "Finish the active ride before testing");
            activity = startActivitySync(new Intent().setClassName(getTargetContext().getPackageName(),
                    "com.example.rideassistant.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            final Activity dashboard = activity;
            SystemClock.sleep(650);
            String scale = android.provider.Settings.Global.getString(getTargetContext().getContentResolver(),
                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE);
            check(ValueAnimator.areAnimatorsEnabled() != reduced, "Incorrect system animator scale: " + scale);
            ViewAnimator pages = (ViewAnimator) field(dashboard, "pages");
            View ride = pages.getChildAt(0), data = pages.getChildAt(1);
            Object clock = field(dashboard, "clockIcon");
            Object duration = field(dashboard, "durationIcon");
            check(contains(ride, "Ride Assistant") && !contains(ride, "Ride history"), "Ride layout");
            check(contains(data, "Ride history") && contains(data, "Top speed"), "Ride Data layout");
            check(call(duration, "getComposition") == null, "Invisible duration icon loaded eagerly");
            check(call(clock, "getComposition") != null && visibleInk((View) clock) > 6, "Clock asset did not render");
            if (screenshots) capture("hybrid-ride");
            assertCue(clock, "Clock");
            assertVectorCue((View) field(dashboard, "rideIcon"), "Speedometer");
            View fuel = findIcon(ride, "FUEL");
            check(fuel != null, "Fuel icon missing");
            assertVectorCue(fuel, "Fuel");
            if (call(field(dashboard, "earbudsIcon"), "getComposition") != null) {
                assertCue(field(dashboard, "earbudsIcon"), "Earbuds");
            }

            Object toggle = field(dashboard, "dialScaleButton");
            boolean on = ((View) toggle).isSelected();
            assertToggle(toggle, !on, "Adaptive");
            assertToggle(toggle, on, "Adaptive restore");
            View dataTab = findText(dashboard.getWindow().getDecorView(), "Ride Data");
            // Find the clickable navigation item when the page title is also in the hierarchy.
            if (dataTab == null || !dataTab.isClickable()) dataTab = findClickableText(
                    dashboard.getWindow().getDecorView(), "Ride Data");
            check(dataTab != null && dataTab.isClickable(), "Ride Data tab is inaccessible");
            View tab = dataTab;
            runOnMainSync(() -> tab.performClick());
            check(pages.getDisplayedChild() == 1, "Ride Data tap did not switch pages");
            Object chart = field(dashboard, "rideDataIcon");
            SystemClock.sleep(700);
            check(call(duration, "getComposition") != null, "Duration asset did not load when shown");
            check(visibleInk((View) chart) > 6 && !(boolean) call(chart, "isAnimating"), "Chart did not settle");
            if (screenshots) capture("hybrid-ride-data");

            Object card = field(dashboard, "nowPlaying");
            View rideTab = (View) field(dashboard, "rideTab");
            runOnMainSync(() -> rideTab.performClick());
            SystemClock.sleep(350);
            Object play = field(card, "playPause");
            check(((View) play).isFocusable() && visibleInk((View) play) > 6, "Playback icon or focus");
            assertToggle(play, true, "Play to pause");
            assertToggle(play, false, "Pause to play");
            assertCue(field(card, "next"), "Next");
            assertCue(field(card, "previous"), "Previous");
            runOnMainSync(() -> tab.performClick());

            // A small fictional route exercises the real detail view without exporting personal GPS data.
            JSONObject example = new JSONObject("{\"start\":1796825940000,\"end\":1796827440000,"
                    + "\"distance\":15.06,\"duration\":1512000,\"average\":36.1,\"top\":78.5,"
                    + "\"fuel_l\":0.28,\"fuel_cost\":34.04,\"route\":["
                    + "[0,0,0,480],[2000,10,30,420],[4000,28,54,360],[6000,55,110,210],"
                    + "[8000,52,156,240],[10000,64,216,380],[12000,120,250,510],[14000,126,300,450]]}");
            runOnMainSync(() -> invoke(dashboard, "showTripDetails", new Class<?>[]{JSONObject.class, int.class},
                    example, 12));
            SystemClock.sleep(650);
            Dialog dialog = (Dialog) field(dashboard, "tripDialog");
            check(dialog != null && dialog.isShowing(), "Trip did not open");
            View root = dialog.getWindow().getDecorView();
            check(contains(root, "GPS route") && contains(root, "Effective mileage"), "Trip details missing");
            check(findClass(root, "RideRouteView"), "Route did not render");
            View gps = findIcon(root, "GPS");
            View end = findIcon(root, "ROUTE_END");
            check(gps != null && end != null && visibleInk(gps) > 6 && visibleInk(end) > 6,
                    "Map and endpoint icons must render");
            check(!(boolean) call(gps, "isAnimating"), "GPS icon loops after the route is ready");
            runOnMainSync(() -> invoke(gps, "setBusy", new Class<?>[]{boolean.class}, true));
            check((boolean) call(gps, "isAnimating") != reduced, "GPS loading motion preference");
            runOnMainSync(() -> invoke(gps, "setBusy", new Class<?>[]{boolean.class}, false));
            check(!(boolean) call(gps, "isAnimating") && !(boolean) call(end, "isAnimating"),
                    "GPS stop or static end marker");
            if (screenshots) capture("hybrid-trip-detail");
            View back = root.findViewWithTag("ride_trip_back");
            check(back != null && back.isFocusable(), "Back arrow not keyboard accessible");
            runOnMainSync(() -> back.performClick());
            check(!dialog.isShowing() && pages.getDisplayedChild() == 1, "Back did not return to Ride Data");
            result.putString("stream", "\n" + (reduced ? "Reduced" : "Normal")
                    + " motion passed: native rendering, lazy load, tabs, adaptive, speedometer and fuel cues, "
                    + "clock, earbuds, play/pause, previous and next, "
                    + "GPS loop start/stop, end marker, route and keyboard-focusable Back.\n");
            status = Activity.RESULT_OK;
        } catch (Throwable error) {
            result.putString("stream", "\nInterface motion failed: " + error + "\n");
        } finally {
            if (activity != null) {
                Activity dashboard = activity;
                runOnMainSync(dashboard::finish);
            }
        }
        finish(status, result);
    }

    private void assertCue(Object icon, String label) {
        runOnMainSync(() -> call(icon, "cue"));
        check((boolean) call(icon, "isAnimating") != reduced, label + " did not respect motion setting");
        SystemClock.sleep(520);
        check(!(boolean) call(icon, "isAnimating"), label + " did not settle");
    }

    private void assertVectorCue(View icon, String label) {
        AtomicReference<Float> initial = new AtomicReference<>();
        runOnMainSync(() -> {
            call(icon, "cue");
            initial.set(icon.getAlpha());
        });
        check(reduced ? initial.get() == 1f : initial.get() < 1f, label + " fallback motion");
        SystemClock.sleep(260);
        check(icon.getAlpha() == 1f, label + " fallback did not settle");
    }

    private void assertToggle(Object icon, boolean on, String label) throws Exception {
        check(call(icon, "getComposition") != null, label + " composition is missing");
        float end = on == label.startsWith("Adaptive") ? 1 : 0;
        AtomicReference<Float> firstFrame = new AtomicReference<>();
        runOnMainSync(() -> {
            invoke(icon, "showState", new Class<?>[]{boolean.class, boolean.class}, !on, false);
            invoke(icon, "showState", new Class<?>[]{boolean.class, boolean.class}, on, true);
            firstFrame.set((float) call(icon, "getProgress"));
        });
        check(reduced ? Math.abs(firstFrame.get() - end) < .02f : Math.abs(firstFrame.get() - end) > .5f,
                label + " didn't honor the system motion setting");
        SystemClock.sleep(440);
        check(Math.abs((float) call(icon, "getProgress") - end) < .02f, label + " didn't settle");
    }

    private void capture(String name) throws Exception {
        Bitmap screenshot = getUiAutomation().takeScreenshot();
        check(screenshot != null, "Screenshot unavailable");
        try (FileOutputStream output = new FileOutputStream(new File(getTargetContext().getFilesDir(), name + ".png"))) {
            screenshot.compress(Bitmap.CompressFormat.PNG, 100, output);
        } finally {
            screenshot.recycle();
        }
    }

    private int visibleInk(View view) {
        AtomicReference<Integer> ink = new AtomicReference<>(0);
        runOnMainSync(() -> {
            if (view.getWidth() <= 0 || view.getHeight() <= 0) return;
            Bitmap bitmap = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
            view.draw(new Canvas(bitmap));
            int bright = 0;
            for (int y = 0; y < bitmap.getHeight(); y++) {
                for (int x = 0; x < bitmap.getWidth(); x++) {
                    int rgba = bitmap.getPixel(x, y);
                    if ((rgba >>> 24) >= 60 && ((rgba >> 8) & 255) >= 70) bright++;
                }
            }
            bitmap.recycle();
            ink.set(bright);
        });
        return ink.get();
    }

    private static void check(boolean value, String name) {
        if (!value) throw new AssertionError(name);
    }

    private static Object field(Object obj, String name) throws Exception {
        java.lang.reflect.Field field = obj.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(obj);
    }

    private static Object call(Object obj, String name) {
        return invoke(obj, name, new Class<?>[0]);
    }

    private static Object invoke(Object obj, String name, Class<?>[] args, Object... values) {
        try {
            Class<?> type = obj.getClass();
            while (type != null) {
                try {
                    Method method = type.getDeclaredMethod(name, args);
                    method.setAccessible(true);
                    return method.invoke(obj, values);
                } catch (NoSuchMethodException missing) { type = type.getSuperclass(); }
            }
            throw new NoSuchMethodException(name);
        } catch (Exception failure) { throw new IllegalStateException(failure); }
    }

    private static boolean contains(View root, String label) { return findText(root, label) != null; }

    private static View findText(View root, String label) { return findText(root, label, false); }

    private static View findClickableText(View root, String label) { return findText(root, label, true); }

    private static View findText(View root, String label, boolean clickable) {
        if (root instanceof TextView && (!clickable || root.isClickable())
                && label.contentEquals(((TextView) root).getText())) return root;
        if (root instanceof ViewGroup) {
            ViewGroup children = (ViewGroup) root;
            for (int i = 0; i < children.getChildCount(); i++) {
                View found = findText(children.getChildAt(i), label, clickable);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean findClass(View root, String name) {
        if (root.getClass().getSimpleName().equals(name)) return true;
        if (root instanceof ViewGroup) {
            ViewGroup children = (ViewGroup) root;
            for (int i = 0; i < children.getChildCount(); i++) {
                if (findClass(children.getChildAt(i), name)) return true;
            }
        }
        return false;
    }

    private static View findIcon(View root, String name) throws Exception {
        if (root.getClass().getSimpleName().equals("AnimatedIcon") && field(root, "config").toString().equals(name)) {
            return root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup children = (ViewGroup) root;
            for (int i = 0; i < children.getChildCount(); i++) {
                View found = findIcon(children.getChildAt(i), name);
                if (found != null) return found;
            }
        }
        return null;
    }
}
