package com.example.rideassistant;

import com.facebook.react.ReactPackage;
import com.facebook.react.ViewManagerOnDemandReactPackage;
import com.facebook.react.bridge.NativeModule;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.bridge.ReactContextBaseJavaModule;
import com.facebook.react.bridge.ReactMethod;
import com.facebook.react.bridge.Promise;
import com.facebook.react.bridge.ReadableMap;
import com.facebook.react.bridge.WritableMap;
import com.facebook.react.bridge.Arguments;
import android.content.SharedPreferences;
import com.facebook.react.uimanager.ViewManager;
import java.util.Collections;
import java.util.List;

final class RideControlsPackage implements ReactPackage, ViewManagerOnDemandReactPackage {
    @Override public List<NativeModule> createNativeModules(ReactApplicationContext context) {
        return Collections.singletonList(new RideControls(context));
    }

    @Override public List<ViewManager> createViewManagers(ReactApplicationContext context) {
        return java.util.Arrays.asList(new RideSpeedGaugeManager(), new RideLottieIconManager(),
                new RideRoutePreviewManager());
    }

    @Override public java.util.Collection<String> getViewManagerNames(ReactApplicationContext context) {
        return java.util.Arrays.asList("RideSpeedGauge", "RideLottieIcon", "RideRoutePreview");
    }

    @Override public ViewManager createViewManager(ReactApplicationContext context, String name) {
        if ("RideSpeedGauge".equals(name)) return new RideSpeedGaugeManager();
        if ("RideLottieIcon".equals(name)) return new RideLottieIconManager();
        if ("RideRoutePreview".equals(name)) return new RideRoutePreviewManager();
        return null;
    }

    private static final class RideControls extends ReactContextBaseJavaModule {
        RideControls(ReactApplicationContext context) {
            super(context);
        }

        @Override public String getName() {
            return "RideControls";
        }

        @ReactMethod public void getIconAnimationsEnabled(Promise promise) {
            promise.resolve(AnimatedIcon.animationsEnabled(getReactApplicationContext()));
        }

        @ReactMethod public void setIconAnimationsEnabled(boolean enabled, Promise promise) {
            android.app.Activity activity = getCurrentActivity();
            if (activity == null) {
                promise.reject("NO_ACTIVITY", "Ride Assistant is not open.");
                return;
            }
            activity.runOnUiThread(() -> {
                if (AnimatedIcon.setAnimationsEnabled(getReactApplicationContext(), enabled))
                    promise.resolve(enabled);
                else promise.reject("ICON_SETTING", "Could not save icon animation setting.");
            });
        }

        @Override public java.util.Map<String, Object> getConstants() {
            android.content.Context context = getReactApplicationContext();
            java.util.Map<String, Object> values = new java.util.HashMap<>();
            values.put("light", RideTheme.light(context));
            try {
                android.content.pm.PackageManager packages = context.getPackageManager();
                android.content.pm.PackageInfo info = packages.getPackageInfo(context.getPackageName(), 0);
                values.put("appName", context.getApplicationInfo().loadLabel(packages).toString());
                values.put("version", info.versionName);
                values.put("build", String.valueOf(android.os.Build.VERSION.SDK_INT >= 28
                        ? info.getLongVersionCode() : info.versionCode));
                android.graphics.drawable.Drawable icon = context.getApplicationInfo().loadIcon(packages);
                android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(
                        192, 192, android.graphics.Bitmap.Config.ARGB_8888);
                icon.setBounds(0, 0, 192, 192);
                icon.draw(new android.graphics.Canvas(bitmap));
                java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, png);
                values.put("icon", "data:image/png;base64,"
                        + android.util.Base64.encodeToString(png.toByteArray(), android.util.Base64.NO_WRAP));
            } catch (android.content.pm.PackageManager.NameNotFoundException ignored) { }
            return values;
        }

        @ReactMethod public void toggleAdaptive() {
            android.app.Activity current = getCurrentActivity();
            if (current instanceof MainActivity) current.runOnUiThread(() -> {
                if (getCurrentActivity() == current && !current.isFinishing() && !current.isDestroyed()) {
                    ((MainActivity) current).toggleAdaptiveDial();
                }
            });
        }

        @ReactMethod public void action(String action) {
            android.app.Activity current = getCurrentActivity();
            if (current instanceof MainActivity) current.runOnUiThread(() -> {
                if (getCurrentActivity() == current && !current.isFinishing() && !current.isDestroyed()) {
                    ((MainActivity) current).reactRideAction(action);
                }
            });
        }

        @ReactMethod public void seekMusic(double fraction) {
            android.app.Activity current = getCurrentActivity();
            if (current instanceof MainActivity) current.runOnUiThread(() -> {
                if (getCurrentActivity() == current && !current.isFinishing() && !current.isDestroyed()) {
                    ((MainActivity) current).reactSeekMusic(fraction);
                }
            });
        }

        @ReactMethod public void getToolSnapshot(String kind, Promise promise) {
            android.app.Activity activity = getCurrentActivity();
            if (!(activity instanceof MainActivity)) {
                promise.reject("NO_ACTIVITY", "Ride Assistant is not open."); return;
            }
            activity.runOnUiThread(() -> {
                if (getCurrentActivity() != activity || activity.isFinishing() || activity.isDestroyed()) {
                    promise.reject("NO_ACTIVITY", "Ride Assistant is not open."); return;
                }
                promise.resolve(Arguments.fromBundle(((MainActivity) activity).reactToolSnapshot(kind)));
            });
        }

        @ReactMethod public void liveTool(String command, String kind, Promise promise) {
            android.app.Activity activity = getCurrentActivity();
            if (!(activity instanceof MainActivity)) {
                promise.reject("NO_ACTIVITY", "Ride Assistant is not open."); return;
            }
            activity.runOnUiThread(() -> {
                if (getCurrentActivity() != activity || activity.isFinishing() || activity.isDestroyed()) {
                    promise.reject("NO_ACTIVITY", "Ride Assistant is not open."); return;
                }
                promise.resolve(Arguments.fromBundle(((MainActivity) activity).reactLiveTool(command, kind)));
            });
        }

        private SharedPreferences fuelPrefs() {
            return SecurePrefs.ride(getReactApplicationContext());
        }

        @ReactMethod public void getFuelSettings(Promise promise) {
            SharedPreferences prefs = fuelPrefs();
            WritableMap result = Arguments.createMap();
            result.putDouble("capacity", prefs.getFloat(FuelTracking.CAPACITY, 0));
            result.putDouble("level", prefs.getFloat(FuelTracking.REMAINING, -1));
            result.putDouble("economy", FuelTracking.economy(prefs));
            result.putDouble("fast", FuelTracking.fast(prefs));
            result.putDouble("price", prefs.getFloat(FuelTracking.PRICE, FuelEstimate.DEFAULT_PRICE));
            result.putDouble("reminder", prefs.getFloat(FuelTracking.REMINDER, FuelEstimate.DEFAULT_REMINDER_KM));
            result.putBoolean("learn", prefs.getBoolean(FuelTracking.LEARN_MILEAGE, false));
            result.putBoolean("fullBaseline", FuelTracking.hasFullTankBaseline(prefs));
            result.putDouble("trackedKm", FuelTracking.trackedKm(prefs));
            result.putDouble("trackedLitres", FuelTracking.trackedLitres(prefs));
            promise.resolve(result);
        }

        private static double number(ReadableMap input, String key, double fallback) {
            return input.hasKey(key) && !input.isNull(key) ? input.getDouble(key) : fallback;
        }

        private static boolean validPositive(double value, double limit) {
            return Double.isFinite(value) && value > 0 && value <= limit;
        }

        @ReactMethod public void saveFuelSettings(ReadableMap input, Promise promise) {
            double capacity = number(input, "capacity", 0), economy = number(input, "economy", 0);
            double fast = number(input, "fast", 0), price = number(input, "price", 0);
            double reminder = number(input, "reminder", 0), level = number(input, "level", -1);
            if (!validPositive(capacity, Float.MAX_VALUE) || !validPositive(economy, 300)
                    || !validPositive(fast, 300) || !validPositive(price, Float.MAX_VALUE)
                    || !validPositive(reminder, Integer.MAX_VALUE) || level > capacity
                    || (level != -1 && (!Double.isFinite(level) || level < 0))) {
                promise.reject("INVALID_FUEL", "Check the tank, mileage, price, reminder and fuel level.");
                return;
            }
            SharedPreferences prefs = fuelPrefs();
            if (level == -1 && prefs.getFloat(FuelTracking.REMAINING, -1) > capacity) {
                promise.reject("INVALID_FUEL", "Update the fuel level to fit the tank.");
                return;
            }
            SharedPreferences.Editor edit = prefs.edit().putFloat(FuelTracking.CAPACITY, (float) capacity)
                    .putFloat(FuelTracking.ECONOMY, (float) economy).putFloat(FuelTracking.FAST, (float) fast)
                    .putFloat(FuelTracking.PRICE, (float) price).putFloat(FuelTracking.REMINDER, (float) reminder)
                    .putBoolean(FuelTracking.LEARN_MILEAGE, input.hasKey("learn") && input.getBoolean("learn"));
            if (level >= 0 && level != prefs.getFloat(FuelTracking.REMAINING, -1)) {
                FuelTracking.correctTankLevel(prefs, edit, level);
                edit.putBoolean("fuel_full_tank_baseline", level >= capacity - 0.05);
            }
            if (!edit.commit()) { promise.reject("FUEL_SAVE", "Could not save fuel settings."); return; }
            MainActivity activity = (MainActivity) getCurrentActivity();
            if (activity != null) activity.runOnUiThread(activity::refreshReactFuel);
            promise.resolve(true);
        }

        @ReactMethod public void logFuelRefill(ReadableMap input, Promise promise) {
            double quantity = number(input, "quantity", 0), price = number(input, "price", 0);
            double reminder = number(input, "reminder", 0), start = number(input, "startingFuel", -1);
            boolean byAmount = input.hasKey("byAmount") && input.getBoolean("byAmount");
            boolean full = input.hasKey("fullTank") && input.getBoolean("fullTank");
            double litres = FuelEstimate.refillLitres(byAmount, quantity, price);
            if (!validPositive(quantity, Float.MAX_VALUE) || !validPositive(price, Float.MAX_VALUE)
                    || !validPositive(reminder, Integer.MAX_VALUE) || !validPositive(litres, Float.MAX_VALUE)
                    || (start != -1 && (!Double.isFinite(start) || start < 0))) {
                promise.reject("INVALID_REFILL", "Enter a valid quantity, price, reminder and starting level.");
                return;
            }
            SharedPreferences prefs = fuelPrefs();
            if (full && prefs.getFloat(FuelTracking.CAPACITY, 0) <= 0) {
                promise.reject("INVALID_REFILL", "Set tank capacity before logging a full tank.");
                return;
            }
            String message = "Refill saved";
            if (full) {
                boolean learn = prefs.getBoolean(FuelTracking.LEARN_MILEAGE, false);
                boolean baseline = FuelTracking.hasFullTankBaseline(prefs);
                MileageLearning.Evaluation evaluation = learn && baseline
                    ? MileageLearning.evaluate(FuelTracking.economy(prefs), FuelTracking.fast(prefs),
                        FuelTracking.trackedKm(prefs), FuelTracking.trackedLitres(prefs), litres) : null;
                FuelTracking.logFullTank(prefs, litres, price, reminder);
                if (learn && !baseline) message = "Full tank saved. Ride, then log the next fill to the top.";
                else if (evaluation != null && evaluation.refusal == MileageLearning.Refusal.TOO_LITTLE_RIDING)
                    message = "Not enough riding yet. Mileage unchanged; this fill is the new starting point.";
                else if (evaluation != null && evaluation.refusal == MileageLearning.Refusal.DOES_NOT_ADD_UP)
                    message = "Distance and litres do not add up. Mileage unchanged; this fill is the new starting point.";
                else if (evaluation != null && evaluation.learned != null)
                    message = String.format(java.util.Locale.US, "Mileage learned: %.1f km/L over %.0f km.",
                            evaluation.learned.measuredKmpl, evaluation.learned.kilometres);
            } else FuelTracking.logRefill(prefs, litres, price, reminder, start);
            MainActivity activity = (MainActivity) getCurrentActivity();
            if (activity != null) activity.runOnUiThread(activity::refreshReactFuel);
            WritableMap result = Arguments.createMap();
            result.putDouble("litres", litres);
            result.putString("message", message);
            promise.resolve(result);
        }

        @ReactMethod public void onboardingState(Promise promise) {
            SharedPreferences prefs = getReactApplicationContext().getSharedPreferences("ride_onboarding", android.content.Context.MODE_PRIVATE);
            WritableMap result = Arguments.createMap();
            result.putBoolean("tutorialSeen", prefs.getBoolean("tutorial_seen", false));
            result.putBoolean("bikeSeen", prefs.getBoolean("bike_seen", false));
            android.app.Activity activity = getCurrentActivity();
            result.putBoolean("setupShowing", activity instanceof MainActivity && ((MainActivity) activity).isSetupShowing());
            promise.resolve(result);
        }

        @ReactMethod public void tutorialMode(boolean on) {
            android.app.Activity current = getCurrentActivity();
            if (current instanceof MainActivity) current.runOnUiThread(() -> ((MainActivity) current).tutorialMode(on));
        }

        @ReactMethod public void tutorialScroll(double delta, int milliseconds, Promise promise) {
            android.app.Activity current = getCurrentActivity();
            if (!(current instanceof MainActivity)) { promise.resolve(0); return; }
            current.runOnUiThread(() ->
                    promise.resolve(((MainActivity) current).tutorialScroll(delta, milliseconds)));
        }

        @ReactMethod public void tutorialCutout(Promise promise) {
            android.app.Activity activity = getCurrentActivity();
            if (activity == null || android.os.Build.VERSION.SDK_INT < 30) { promise.resolve(0); return; }
            activity.runOnUiThread(() -> {
                android.view.WindowInsets insets = activity.getWindow().getDecorView().getRootWindowInsets();
                int top = insets == null ? 0 : insets.getInsets(android.view.WindowInsets.Type.displayCutout()).top;
                promise.resolve(top / activity.getResources().getDisplayMetrics().density);
            });
        }

        @ReactMethod public void markOnboarding(String step, Promise promise) {
            if (!"tutorial_seen".equals(step) && !"bike_seen".equals(step)) {
                promise.reject("INVALID_STEP", "Unknown onboarding step"); return;
            }
            boolean saved = getReactApplicationContext().getSharedPreferences("ride_onboarding", android.content.Context.MODE_PRIVATE)
                    .edit().putBoolean(step, true).commit();
            if (saved) promise.resolve(true);
            else promise.reject("SAVE_FAILED", "Could not save onboarding progress");
        }

        @ReactMethod public void deleteRideData(Promise promise) {
            android.app.Activity activity = getCurrentActivity();
            if (!(activity instanceof MainActivity)) {
                promise.reject("NO_ACTIVITY", "Ride Assistant is not open."); return;
            }
            activity.runOnUiThread(() -> {
                if (((MainActivity) activity).deleteAllRideData()) promise.resolve(true);
                else promise.reject("DELETE_BLOCKED", "End the active ride before deleting saved rides, or try again.");
            });
        }
    }
}
