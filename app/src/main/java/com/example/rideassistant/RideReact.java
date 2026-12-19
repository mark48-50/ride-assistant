package com.example.rideassistant;

import android.app.Activity;
import android.os.Bundle;
import com.facebook.hermes.reactexecutor.HermesExecutorFactory;
import com.facebook.react.ReactInstanceManager;
import com.facebook.react.ReactRootView;
import com.facebook.react.common.LifecycleState;
import com.facebook.react.bridge.ReactMarker;
import com.facebook.react.bridge.ReactMarkerConstants;
import com.facebook.react.shell.MainReactPackage;
import com.facebook.react.soloader.OpenSourceMergedSoMapping;
import com.facebook.soloader.SoLoader;
import java.io.IOException;

/**
 * The shared React Native runtime for the app process. Each Activity hosts its own React views, so the
 * JavaScript engine and bundle load once no matter how many screens use it. Android keeps owning
 * the ride, GPS, media and notification state and hands values to React as plain properties.
 */
final class RideReact {
    /** The React screens are the app's screens. */
    static final boolean REACT_UI = true;

    private static RideReact current;
    private static ReactInstanceManager sharedRuntime;
    private static boolean startupMarkersAdded;

    private final Activity activity;
    private ReactInstanceManager runtime;
    private boolean failed;
    private boolean resumed;
    private long startupAt = android.os.SystemClock.elapsedRealtime();

    private RideReact(Activity activity) {
        this.activity = activity;
    }

    static RideReact of(Activity activity) {
        if (current == null || current.activity != activity) current = new RideReact(activity);
        return current;
    }

    void emit(String event, Object value) {
        com.facebook.react.bridge.ReactContext context =
                sharedRuntime == null ? null : sharedRuntime.getCurrentReactContext();
        if (context != null) context.getJSModule(
                com.facebook.react.modules.core.DeviceEventManagerModule.RCTDeviceEventEmitter.class)
                .emit(event, value);
    }

    /** True when the runtime started. False means callers show their plain Android fallback. */
    boolean available() {
        if (runtime != null) return true;
        if (failed) return false;
        try {
            if (sharedRuntime == null) {
                if (activity.getPackageName().endsWith(".rntest")) {
                    android.util.Log.i("RideStartup", "runtime_init_begin");
                    if (!startupMarkersAdded) {
                        startupMarkersAdded = true;
                        ReactMarker.addListener((marker, tag, key) -> {
                            if (marker == ReactMarkerConstants.CREATE_REACT_CONTEXT_START
                                    || marker == ReactMarkerConstants.CREATE_REACT_CONTEXT_END
                                    || marker == ReactMarkerConstants.RUN_JS_BUNDLE_START
                                    || marker == ReactMarkerConstants.RUN_JS_BUNDLE_END
                                    || marker == ReactMarkerConstants.CONTENT_APPEARED) {
                                android.util.Log.i("RideStartup", "marker=" + marker.name());
                            }
                        });
                    }
                }
                SoLoader.init(activity.getApplication(), OpenSourceMergedSoMapping.INSTANCE);
                sharedRuntime = ReactInstanceManager.builder()
                        .setApplication(activity.getApplication())
                        .setBundleAssetName("index.android.bundle")
                        .setJSMainModulePath("index")
                        .setJavaScriptExecutorFactory(new HermesExecutorFactory())
                        .addPackage(new MainReactPackage())
                        .addPackage(new com.horcrux.svg.SvgPackage())
                        .addPackage(new RideControlsPackage())
                        .setLazyViewManagersEnabled(true)
                        .setUseDeveloperSupport(false)
                        .setInitialLifecycleState(LifecycleState.BEFORE_RESUME)
                        .build();
                if (activity.getPackageName().endsWith(".rntest")) {
                    android.util.Log.i("RideStartup", "runtime_init_end");
                }
            }
            runtime = sharedRuntime;
            if (resumed) runtime.onHostResume(activity, () -> {});
            return true;
        } catch (IOException | LinkageError | RuntimeException failure) {
            android.util.Log.e("RideAssistant", "React runtime unavailable", failure);
            failed = true;
            runtime = null;
            return false;
        }
    }

    ReactRootView mount(String component, Bundle properties) {
        if (!available()) return null;
        if (activity.getPackageName().endsWith(".rntest")) {
            android.util.Log.i("RideStartup", "mount=" + component);
        }
        ReactRootView root = new ReactRootView(activity) {
            private boolean launchQueued;
            private boolean drewContent;

            @Override protected void dispatchDraw(android.graphics.Canvas canvas) {
                super.dispatchDraw(canvas);
                if (!drewContent && getChildCount() > 0 && getChildAt(0).getWidth() > 0
                        && getChildAt(0).getHeight() > 0) {
                    drewContent = true;
                    if (activity.getPackageName().endsWith(".rntest")) {
                        android.util.Log.i("RideStartup", "react_draw_ms="
                                + (android.os.SystemClock.elapsedRealtime() - startupAt));
                    }
                }
            }

            @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
                if (getChildCount() == 0) return true;
                return super.dispatchTouchEvent(event);
            }

            @Override public void runApplication() {
                com.facebook.react.bridge.ReactContext context = getCurrentReactContext();
                if (!drewContent && activity.getPackageName().endsWith(".rntest")) {
                    android.util.Log.i("RideStartup", "run_enter context=" + (context != null)
                            + " queued=" + launchQueued + " tag=" + getRootViewTag());
                }
                if (context == null || launchQueued) return;
                launchQueued = true;
                int tag = getRootViewTag();
                // Paper registers its root on the native module queue. Start rendering after
                // registration, and discard a launch if the host detached in the meantime.
                context.runOnNativeModulesQueueThread(() -> activity.runOnUiThread(() -> {
                    launchQueued = false;
                    boolean attached = getCurrentReactContext() == context && isViewAttachedToReactInstance();
                    boolean ready = attached && getRootViewTag() == tag;
                    if (!drewContent && activity.getPackageName().endsWith(".rntest")) {
                        android.util.Log.i("RideStartup", "run_dequeued ready=" + ready + " tag=" + tag);
                    }
                    if (attached && !ready) {
                        // Paper can replace the provisional root tag while this launch is queued.
                        // Queue once more behind the new root registration; otherwise the first
                        // render waits for an unrelated property change (often the next clock tick).
                        runApplication();
                    } else if (ready) {
                        super.runApplication();
                        if (!drewContent && activity.getPackageName().endsWith(".rntest")) {
                            android.util.Log.i("RideStartup", "run_dispatched");
                        }
                    }
                }));
            }
        };
        root.startReactApplication(runtime, component, properties);
        return root;
    }

    void resume() {
        resumed = true;
        if (runtime != null) runtime.onHostResume(activity, () -> {});
    }

    void pause() {
        resumed = false;
        if (runtime != null) runtime.onHostPause(activity);
    }

    void destroy() {
        // A configuration change can replace the Activity while Hermes is still loading.
        // Views unmount with their Activity, but the process keeps the React context.
        if (runtime != null) runtime.onHostDestroy(activity);
        runtime = null;
        if (current == this) current = null;
    }
}
