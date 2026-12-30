package com.example.rideassistant;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.location.*;
import android.os.*;
import android.view.Gravity;
import android.view.View;
import android.webkit.*;
import android.widget.*;
import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;

final class NavigationPage extends LinearLayout {
    static final int LOCATION_PERMISSION = 7801;
    private static final int MINT = 0xff29e9df, INK = 0xffe8f1f1, MUTED = 0xffaac0c4;
    private final Activity activity;
    private final LocationManager provider;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final TextView heading, instruction;
    private final NavigationMetrics metrics;
    private final NavigationMetrics landscapeMetrics;
    private LinearLayout landscapeBar;
    private final Button change, action, mute, recenter;
    private com.facebook.react.ReactRootView reactHeader, reactButton;
    private com.facebook.react.ReactRootView reactMapButtons, reactMusic;
    private final WebView map;
    private final FrameLayout dashboardSlot;
    private final LinearLayout dashboard;
    private final LinearLayout tripColumn;
    private final FrameLayout distanceRow;
    private final LinearLayout rail;
    private final NowPlayingCard music;
    private final android.view.View musicHost;
    private final LinearLayout.LayoutParams tripWidth;
    private final SharedPreferences rideStats;
    private final LinearLayout panel;
    private final FrameLayout canvas;
    private final android.view.View mapSkeleton;
    private final LinearLayout controls;
    private Boolean navLandscape;
    private ValueAnimator dashboardAnimation;
    private NavigationRoute.Destination destination;
    private NavigationRoute preview, drawnRoute;
    private NavigationRoute.Destination drawnDestination;
    private Location position;
    private Location approximate;
    private boolean visible, listening, loading, ready, selecting, follow = true, wasActive;
    private boolean approximateAttempt, approximatePreview, routeFailed;
    private int request;
    private String notice;
    private String retryLink;
    private java.util.List<NavigationRoute.Destination> pendingMatches = java.util.Collections.emptyList();
    private long drawnFix;
    private final LocationListener fixes = new LocationListener() {
        @Override public void onLocationChanged(Location fix) {
            if (usable(fix)) position = fix;
            if (usableForPreview(fix)) approximate = fix;
        }
        @Override public void onProviderEnabled(String name) {}
        @Override public void onProviderDisabled(String name) {}
        @Override public void onStatusChanged(String name, int status, Bundle extras) {}
    };
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!visible) return;
            update();
            keepMapPicture();
            main.postDelayed(this, 650);
        }
    };

    NavigationPage(Activity activity, Runnable browseLocalAudio) {
        super(activity);
        this.activity = activity;
        rideStats = SecurePrefs.ride(activity);
        provider = activity.getSystemService(LocationManager.class);
        setOrientation(VERTICAL);
        setPadding(dp(8), dp(8), dp(8), dp(4));
        setBackgroundColor(RideTheme.color(activity, "bg"));
        panel = new LinearLayout(activity);
        panel.setOrientation(VERTICAL);
        panel.setPadding(dp(12), dp(8), dp(12), dp(8));
        panel.setBackground(surface(0xff142527, 0xff355357));
        heading = text(panel, "", 19, INK);
        heading.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        heading.setMaxLines(2);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        instruction = text(panel, "", 13, MUTED);
        instruction.setMaxLines(2);
        instruction.setEllipsize(android.text.TextUtils.TruncateAt.END);
        change = button("Set destination", false, this::editDestination);
        panel.addView(change, new LayoutParams(-1, dp(48)));

        canvas = new FrameLayout(activity);
        map = new WebView(activity);
        canvas.setBackground(card());
        canvas.setClipToOutline(true);
        canvas.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (r - l != oldR - oldL || b - t != oldB - oldT) js("resize()");
        });
        map.setBackgroundColor(RideTheme.color(activity, "card"));
        map.getSettings().setJavaScriptEnabled(true);
        map.getSettings().setAllowFileAccess(false);
        map.getSettings().setAllowContentAccess(false);
        map.getSettings().setUserAgentString(map.getSettings().getUserAgentString() + " RideAssistant/0.8");
        map.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return true; }
            @Override public void onPageFinished(WebView view, String url) {
                ready = true;
                js("setRideTheme(" + RideTheme.light(activity) + ")");
                update();
                Skeleton.dismiss(mapSkeleton);
            }
        });
        map.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onConsoleMessage(ConsoleMessage message) {
                if (!selecting || !message.message().startsWith("RA_PIN:")) return false;
                NavigationRoute.Point point = NavigationRoute.coordinates(message.message().substring(7));
                if (point != null) setDestination(new NavigationRoute.Destination(point, "Dropped pin"));
                return true;
            }
        });
        map.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_MOVE) follow = false;
            return false;
        });
        canvas.addView(map, new FrameLayout.LayoutParams(-1, -1));
        // The map's WebView takes a visible beat to load its page and first tiles; cover that
        // gap with an instant native placeholder instead of a blank/white rectangle.
        mapSkeleton = Skeleton.shimmer(activity);
        canvas.addView(mapSkeleton, new FrameLayout.LayoutParams(-1, -1));
        postDelayed(() -> Skeleton.dismiss(mapSkeleton), 1200);
        themed.add(() -> {
            setBackgroundColor(RideTheme.color(activity, "bg"));
            canvas.setBackground(card());
            map.setBackgroundColor(RideTheme.color(activity, "card"));
            js("setRideTheme(" + RideTheme.light(activity) + ")");
        });
        if (RideReact.REACT_UI) {
            reactHeader = RideReact.of(activity).mount("RideNavigationHeader", new Bundle());
            if (reactHeader != null) panel.setVisibility(GONE);
        }

        controls = new LinearLayout(activity);
        controls.setOrientation(VERTICAL);
        mute = button("Mute voice", false, () -> {
            if (NavigationService.active != null) NavigationService.active.toggleMute();
            update();
        });
        recenter = button("Recenter", false, () -> {
            follow = true;
            drawnFix = 0;
            if (NavigationService.active == null) drawnRoute = null;
            update();
        });
        controls.addView(mute, new LayoutParams(-1, dp(48)));
        LayoutParams recenterParams = new LayoutParams(-1, dp(48));
        recenterParams.topMargin = dp(4);
        controls.addView(recenter, recenterParams);
        if (RideReact.REACT_UI) {
            reactMapButtons = RideReact.of(activity).mount("RideNavigationMapButtons", new Bundle());
            if (reactMapButtons != null) controls.setVisibility(GONE);
        }
        dashboardSlot = new FrameLayout(activity);
        dashboard = new LinearLayout(activity);
        dashboard.setOrientation(VERTICAL);
        dashboardSlot.addView(dashboard, new FrameLayout.LayoutParams(-1, -2));
        rail = new LinearLayout(activity);
        rail.setOrientation(HORIZONTAL);
        addDashboardRow(rail, dp(160));
        tripColumn = new LinearLayout(activity);
        tripColumn.setOrientation(VERTICAL);
        tripWidth = new LinearLayout.LayoutParams(0, -1, 1);
        tripWidth.rightMargin = dp(6);
        rail.addView(tripColumn, tripWidth);
        metrics = new NavigationMetrics(activity);
        landscapeMetrics = new NavigationMetrics(activity, true);
        distanceRow = new FrameLayout(activity);
        distanceRow.setBackground(surface(0xff142527, 0xff355357));
        metrics.attachOdometer(distanceRow);
        music = new NowPlayingCard(activity, browseLocalAudio, true);
        music.setBackground(surface(0xff142527, 0xff355357));
        if (RideReact.REACT_UI) {
            reactMusic = RideReact.of(activity).mount("RideNavigationMusic", new Bundle());
        }
        musicHost = reactMusic != null ? reactMusic : music;
        rail.addView(musicHost, new LinearLayout.LayoutParams(0, -1, 1));
        themed.add(() -> {
            distanceRow.setBackground(card());
            music.setBackground(card());
        });
        themed.forEach(Runnable::run);
        Button end = button("End navigation", false, this::action);
        end.setBackground(surface(0xff512326, 0xffa85055));
        if (!RideReact.REACT_UI) addDashboardRow(end, dp(48));
        action = button("Start navigation", true, this::action);
        if (RideReact.REACT_UI) {
            reactButton = RideReact.of(activity).mount("RideNavigationAction", new Bundle());
            if (reactButton != null) action.setVisibility(GONE);
        }
        applyOrientation(RideReact.REACT_UI
                && activity.getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE);
        initMap();
        update();
    }

    // Portrait stacks the map above a destination/trip dashboard. Landscape gives the whole page to
    // the map, with guidance and Recenter on top of it and a compact trip bar underneath.
    // A web map cannot be redrawn into a bitmap, so keep a recent copy of what is on screen.
    private android.graphics.Bitmap mapPicture;

    private void keepMapPicture() {
        if (android.os.Build.VERSION.SDK_INT < 26 || !RideReact.REACT_UI
                || !canvas.isShown() || canvas.getWidth() <= 0 || ((MainActivity) activity).rotating()) return;
        int[] at = new int[2];
        canvas.getLocationInWindow(at);
        android.graphics.Bitmap next = android.graphics.Bitmap.createBitmap(canvas.getWidth(), canvas.getHeight(),
                android.graphics.Bitmap.Config.ARGB_8888);
        try {
            android.view.PixelCopy.request(activity.getWindow(), new android.graphics.Rect(at[0], at[1],
                    at[0] + canvas.getWidth(), at[1] + canvas.getHeight()), next, result -> {
                if (result == android.view.PixelCopy.SUCCESS) mapPicture = next;
            }, main);
        } catch (IllegalArgumentException ignored) { }
    }

    /** The pieces that travel across a rotation. */
    void motionParts(java.util.Map<String, RotationMotion.Shot> out) {
        boolean landscape = navLandscape != null && navLandscape;
        RotationMotion.Shot area = RotationMotion.shot(canvas, null);
        if (area != null && area.image != null && mapPicture != null)
            area = new RotationMotion.Shot(mapPicture, area.x, area.y, area.w, area.h, 0);
        if (area != null) out.put("map", area);
        View[] views = {reactHeader != null ? reactHeader : panel, reactMapButtons != null ? reactMapButtons : controls,
                landscape ? landscapeBar : reactButton != null ? reactButton : action};
        String[] keys = {"header", "buttons", "action"};
        for (int i = 0; i < views.length; i++) {
            RotationMotion.Shot shot = RotationMotion.shot(views[i], null);
            if (shot != null) out.put(keys[i], shot);
        }
    }

    void applyOrientation(boolean landscape) {
        if (navLandscape != null && navLandscape == landscape) return;
        navLandscape = landscape;
        detach(canvas);
        detach(panel);
        detach(reactHeader);
        detach(controls);
        detach(reactMapButtons);
        detach(dashboardSlot);
        detach(action);
        detach(reactButton);
        detach(landscapeMetrics);
        detach(landscapeBar);
        if (metrics.getParent() == null) tripColumn.addView(metrics, 0, new LayoutParams(-1, 0, 1));
        if (distanceRow.getParent() == null) {
            LayoutParams distanceSize = new LayoutParams(-1, dp(36));
            distanceSize.topMargin = dp(4);
            tripColumn.addView(distanceRow, distanceSize);
        }
        if (landscape) {
            setOrientation(VERTICAL);
            addView(canvas, new LayoutParams(-1, 0, 1));
            FrameLayout.LayoutParams guidance = new FrameLayout.LayoutParams(dp(330), -2, Gravity.TOP | Gravity.START);
            View header = reactHeader != null ? reactHeader : panel;
            canvas.addView(header, guidance);
            FrameLayout.LayoutParams overlay = new FrameLayout.LayoutParams(dp(132), -2, Gravity.END | Gravity.BOTTOM);
            overlay.setMargins(0, 0, dp(8), dp(26));
            canvas.addView(reactMapButtons != null ? reactMapButtons : controls, overlay);
            if (landscapeBar == null) {
                landscapeBar = new LinearLayout(activity);
                landscapeBar.setGravity(Gravity.CENTER_VERTICAL);
                landscapeBar.setPadding(dp(6), dp(4), dp(6), dp(4));
                themed.add(() -> landscapeBar.setBackground(card()));
            }
            landscapeBar.setBackground(card());
            landscapeBar.removeAllViews();
            landscapeBar.addView(landscapeMetrics, new LinearLayout.LayoutParams(0, -1, 1));
            landscapeMetrics.setVisibility(wasActive ? VISIBLE : GONE);
            landscapeBar.addView(reactButton != null ? reactButton : action,
                    new LinearLayout.LayoutParams(wasActive ? dp(170) : LayoutParams.MATCH_PARENT, dp(58)));
            LayoutParams bar = new LayoutParams(-1, dp(66));
            bar.topMargin = dp(6);
            addView(landscapeBar, bar);
        } else {
            setOrientation(VERTICAL);
            LayoutParams canvasSize = new LayoutParams(-1, 0, 1);
            canvasSize.topMargin = dp(6);
            addView(canvas, canvasSize);
            FrameLayout.LayoutParams guidance = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
            guidance.setMargins(dp(8), dp(8), dp(8), 0);
            canvas.addView(panel, guidance);
            if (reactHeader != null) {
                FrameLayout.LayoutParams top = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
                canvas.addView(reactHeader, top);
            }
            if (reactMapButtons != null) {
                FrameLayout.LayoutParams overlay = new FrameLayout.LayoutParams(dp(112), dp(110),
                        Gravity.END | Gravity.BOTTOM);
                overlay.setMargins(0, 0, dp(8), dp(38));
                canvas.addView(reactMapButtons, overlay);
            } else {
                FrameLayout.LayoutParams placement = new FrameLayout.LayoutParams(dp(112), -2, Gravity.END | Gravity.BOTTOM);
                placement.setMargins(0, 0, dp(8), dp(20));
                canvas.addView(controls, placement);
            }
            addView(dashboardSlot, new LayoutParams(-1, 0));
            if (reactButton != null) addView(reactButton, new LayoutParams(-1, dp(58)));
            else addView(action, new LayoutParams(-1, dp(50)));
        }
        post(() -> js("resize()"));
        // The rebuild above leaves the dashboard at zero height; reopen it if navigation is running.
        if (reactHeader != null) reactHeader.setVisibility(VISIBLE);
        else panel.setVisibility(VISIBLE);
        if (wasActive) postDelayed(() -> {
            showDashboard(true);
            // A re-attached React view keeps its old size until it is measured again.
            (landscape ? landscapeMetrics : metrics).requestLayout();
        }, 100);
    }

    private static void detach(android.view.View view) {
        if (view != null && view.getParent() != null) ((android.view.ViewGroup) view.getParent()).removeView(view);
    }

    private final java.util.List<Runnable> themed = new java.util.ArrayList<>();

    private android.graphics.drawable.Drawable card() {
        return surface(RideTheme.color(activity, "card"), RideTheme.color(activity, "lineCard"));
    }

    void applyTheme() {
        themed.forEach(Runnable::run);
        update();
    }

    private void addDashboardRow(View view, int height) {
        LayoutParams params = new LayoutParams(-1, height);
        params.topMargin = dp(4);
        dashboard.addView(view, params);
    }

    private void showDashboard(boolean navigating) {
        if (dashboardAnimation != null) dashboardAnimation.cancel();
        action.setVisibility(navigating || reactButton != null ? GONE : VISIBLE);
        boolean landscape = navLandscape != null && navLandscape;
        View header = reactHeader != null ? reactHeader : panel;
        if (navigating) music.start(); else music.stop();
        // Landscape has no dashboard; update() switches its trip bar on and off.
        if (landscape) return;
        int width = getWidth() - getPaddingLeft() - getPaddingRight();
        if (width <= 0 || !ValueAnimator.areAnimatorsEnabled()) {
            setDashboardHeight(navigating ? -2 : 0);
            return;
        }
        dashboard.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int measuredHeight = dashboard.getMeasuredHeight();
        final int height = measuredHeight;
        dashboard.setLayoutParams(new FrameLayout.LayoutParams(-1, height));
        dashboardAnimation = ValueAnimator.ofInt(dashboardSlot.getHeight(), navigating ? height : 0);
        dashboardAnimation.setDuration(navigating ? 360 : 180);
        dashboardAnimation.setInterpolator(new android.view.animation.DecelerateInterpolator());
        dashboardAnimation.addUpdateListener(animation -> {
            int shown = (int) animation.getAnimatedValue();
            setDashboardHeight(shown);
            dashboard.setTranslationY(height - shown);
            if (animation.getAnimatedFraction() == 1) {
                dashboard.setLayoutParams(new FrameLayout.LayoutParams(-1, -2));
                if (navigating) setDashboardHeight(-2);
            }
        });
        dashboardAnimation.start();
    }

    void reactAction(String command) {
        if ("primary".equals(command)) { action(); return; }
        if ("end-ride".equals(command)) { endNavigation(true); return; }
        if ("end-navigation".equals(command)) { endNavigation(false); return; }
        if ("destination".equals(command)) { editDestination(); return; }
        if ("drop-pin".equals(command)) { beginPinSelection(); return; }
        if ("mute".equals(command)) { mute.performClick(); return; }
        if ("recenter".equals(command)) { recenter.performClick(); return; }
        if ("cancel-results".equals(command)) { pendingMatches = java.util.Collections.emptyList(); update(); return; }
        if (command.startsWith("pick:")) {
            try {
                int index = Integer.parseInt(command.substring(5));
                if (index >= 0 && index < pendingMatches.size()) setDestination(pendingMatches.get(index));
            } catch (NumberFormatException ignored) { }
            return;
        }
        if (command.startsWith("find:")) {
            String query = command.substring(5).trim();
            if (query.startsWith("https://") || query.contains("https://")
                    || NavigationRoute.coordinates(query) != null) accept(query);
            else searchDestination(query);
        }
    }

    private void setDashboardHeight(int height) {
        android.view.ViewGroup.LayoutParams params = dashboardSlot.getLayoutParams();
        if (params == null) return;
        params.height = height;
        dashboardSlot.setLayoutParams(params);
        if (height == -2) dashboard.setTranslationY(0);
    }

    void setActive(boolean active) {
        if (visible != active) {
            if (active) {
                metrics.resume(activity);
                landscapeMetrics.resume(activity);
            } else {
                metrics.pause(activity);
                landscapeMetrics.pause(activity);
            }
        }
        visible = active;
        main.removeCallbacks(tick);
        if (active) tick.run();
        else {
            stopLocation();
            music.stop();
        }
        if (active && wasActive) music.start();
    }
    void dispose() {
        setActive(false);
        request++;
        if (dashboardAnimation != null) dashboardAnimation.cancel();
        music.close();
        if (reactHeader != null) reactHeader.unmountReactApplication();
        if (reactButton != null) reactButton.unmountReactApplication();
        if (reactMapButtons != null) reactMapButtons.unmountReactApplication();
        if (reactMusic != null) reactMusic.unmountReactApplication();
        metrics.close();
        landscapeMetrics.close();
        map.destroy();
    }
    void accept(String value) {
        if (value == null || value.length() > 8192) return;
        if (NavigationService.active != null) {
            Toast.makeText(activity, "End current navigation before importing a destination.", Toast.LENGTH_LONG).show();
            return;
        }
        final int ticket = ++request;
        retryLink = null;
        loading = true;
        notice = "Opening shared destination…";
        update();
        NavigationRoute.IMPORT.execute(() -> {
            NavigationRoute.Destination result = null;
            String error = null;
            String query = "";
            boolean canRetry = false;
            try { result = NavigationRoute.importDestination(value.trim()); }
            catch (NavigationRoute.SharedPlaceName place) { query = place.query; }
            catch (java.net.SocketTimeoutException | java.net.UnknownHostException | java.net.ConnectException unavailable) {
                canRetry = true;
                error = "Couldn’t open the Google Maps short link. Retry or search by place name.";
            } catch (java.io.IOException failure) {
                String detail = failure.getMessage();
                if (detail != null && (detail.startsWith("This link") || detail.startsWith("Share a")
                        || detail.startsWith("Paste map"))) {
                    error = detail;
                } else {
                    canRetry = true;
                    error = "Could not open the shared link. Retry or choose a destination manually.";
                }
            } catch (RuntimeException invalid) {
                error = "Could not read the destination. Drop a pin or enter coordinates.";
            }
            if (result == null && query.isEmpty() && value.contains("https://")) {
                query = NavigationRoute.sharedSearchQuery(value);
            }
            NavigationRoute.Destination imported = result;
            String fallbackQuery = query;
            String message = error;
            boolean retryable = canRetry;
            main.post(() -> {
                if (ticket != request || activity.isDestroyed()) return;
                loading = false;
                if (imported != null) setDestination(imported);
                else if (!fallbackQuery.isEmpty()) searchDestination(fallbackQuery, value);
                else {
                    retryLink = retryable ? value : null;
                    notice = message == null ? "Couldn’t import this link." : message;
                    update();
                }
            });
        });
    }
    private void editDestination() {
        EditText field = new EditText(activity);
        field.setSingleLine(true);
        field.setHint("Place, address, Maps link or coordinates");
        if (retryLink != null) {
            String label = NavigationRoute.sharedSearchQuery(retryLink);
            if (!label.isEmpty()) field.setText(label);
        }
        new android.app.AlertDialog.Builder(activity).setTitle("Destination").setView(field)
                .setPositiveButton("Find destination", (dialog, which) -> {
                    String query = field.getText().toString().trim();
                    if (query.startsWith("https://") || query.contains("https://")
                            || NavigationRoute.coordinates(query) != null) accept(query);
                    else searchDestination(query);
                })
                .setNeutralButton("Drop pin", (dialog, which) -> beginPinSelection())
                .setNegativeButton("Cancel", null).show();
    }
    private void beginPinSelection() {
        request++;
        loading = false;
        retryLink = null;
        selecting = true;
        notice = "Tap the map to place the destination.";
        js("pick=true");
        update();
    }
    private void searchDestination(String query) {
        searchDestination(query, null);
    }
    private void searchDestination(String query, String sharedLink) {
        if (query.isEmpty() || query.length() > 250) {
            Toast.makeText(activity, "Enter a place name or address.", Toast.LENGTH_SHORT).show();
            return;
        }
        // The search service receives only the typed query. The user picks the result before routing.
        int ticket = ++request;
        pendingMatches = java.util.Collections.emptyList();
        retryLink = sharedLink;
        loading = true;
        selecting = false;
        js("pick=false");
        notice = "Searching for " + query + "…";
        update();
        NavigationRoute.IMPORT.execute(() -> {
            java.util.List<Address> found = null;
            try {
                if (Geocoder.isPresent()) {
                    found = new Geocoder(activity.getApplicationContext(), Locale.getDefault())
                            .getFromLocationName(query, 5);
                }
            } catch (java.io.IOException | IllegalArgumentException unavailable) {
                android.util.Log.w("RideNavigation", "Destination search unavailable", unavailable);
            }
            java.util.ArrayList<NavigationRoute.Destination> matches = new java.util.ArrayList<>();
            if (found != null) for (Address address : found) {
                if (!address.hasLatitude() || !address.hasLongitude()) continue;
                String label = address.getAddressLine(0);
                if (label == null || label.isEmpty()) label = query;
                matches.add(new NavigationRoute.Destination(
                        new NavigationRoute.Point(address.getLatitude(), address.getLongitude()), label));
            }
            main.post(() -> {
                if (ticket != request || activity.isDestroyed()) return;
                loading = false;
                if (matches.isEmpty()) {
                    notice = "No address results. Try adding a city or drop a pin.";
                    update();
                    return;
                }
                notice = sharedLink == null ? "Choose the matching address." : "Confirm the destination from the shared place name.";
                pendingMatches = matches;
                update();
                String[] labels = new String[matches.size()];
                for (int i = 0; i < labels.length; i++) labels[i] = matches.get(i).label;
                if (!RideReact.REACT_UI) {
                    new android.app.AlertDialog.Builder(activity)
                            .setTitle(sharedLink == null ? "Choose destination" : "Confirm shared destination")
                            .setItems(labels, (dialog, index) -> setDestination(matches.get(index)))
                            .setNegativeButton("Cancel", null).show();
                }
            });
        });
        main.postDelayed(() -> {
            if (ticket != request || !loading || activity.isDestroyed()) return;
            request++;
            loading = false;
            notice = "Address search took too long. Try again or drop a pin.";
            update();
        }, 9000);
    }
    private void setDestination(NavigationRoute.Destination next) {
        request++;
        destination = next;
        pendingMatches = java.util.Collections.emptyList();
        retryLink = null;
        preview = null;
        approximateAttempt = approximatePreview = routeFailed = false;
        loading = false;
        selecting = false;
        notice = null;
        follow = true;
        js("pick=false");
        requestPreview();
        update();
    }
    private boolean permission() {
        return activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }
    private boolean locationEnabled() {
        if (android.os.Build.VERSION.SDK_INT >= 28) return provider.isLocationEnabled();
        return provider.isProviderEnabled(LocationManager.GPS_PROVIDER)
                || provider.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
    }
    private static boolean usable(Location fix) {
        return fix != null && LocationManager.GPS_PROVIDER.equals(fix.getProvider())
                && recent(fix, 50, 20_000_000_000L);
    }
    private static boolean usableForPreview(Location fix) {
        return recent(fix, 250, 300_000_000_000L);
    }
    private static boolean recent(Location fix, float accuracy, long maxAgeNanos) {
        return fix != null && fix.hasAccuracy() && fix.getAccuracy() <= accuracy
                && SystemClock.elapsedRealtimeNanos() - fix.getElapsedRealtimeNanos() <= maxAgeNanos;
    }
    private void syncLocation() {
        if (!visible || NavigationService.active != null || !permission()) {
            stopLocation();
            return;
        }
        if (listening) return;
        try {
            Location recent = provider.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (usable(recent)) position = recent;
            Location network = provider.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
            if (usableForPreview(network) && (!usableForPreview(recent)
                    || network.getElapsedRealtimeNanos() > recent.getElapsedRealtimeNanos())) recent = network;
            if (usableForPreview(recent)) approximate = recent;
            provider.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, fixes, Looper.getMainLooper());
            listening = true;
            if (provider.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                provider.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2000, 0, fixes, Looper.getMainLooper());
            }
        } catch (SecurityException | IllegalArgumentException unavailable) {
            stopLocation();
        }
    }
    private void stopLocation() {
        if (listening) provider.removeUpdates(fixes);
        listening = false;
    }
    private void requestPreview() {
        if (loading || selecting || destination == null || !permission() || !locationEnabled()) return;
        boolean estimated = !usable(position);
        if (estimated && (preview != null || !usableForPreview(approximate))) return;
        Location fix = estimated ? approximate : position;
        NavigationRoute.Point origin = new NavigationRoute.Point(fix.getLatitude(), fix.getLongitude());
        NavigationRoute.Destination target = destination;
        int ticket = ++request;
        loading = true;
        approximateAttempt = estimated;
        notice = estimated ? "Finding a route from a nearby road…" : "Calculating the route from your GPS location…";
        NavigationRoute.IO.execute(() -> {
            NavigationRoute result = null;
            try { result = NavigationRoute.fetch(origin, target, estimated); }
            catch (Exception failure) { android.util.Log.w("RideNavigation", "Route unavailable", failure); }
            NavigationRoute route = result;
            main.post(() -> {
                if (ticket != request || activity.isDestroyed()) return;
                loading = false;
                routeFailed = route == null;
                if (route != null) {
                    preview = route;
                    approximatePreview = estimated;
                }
                notice = null;
                update();
            });
        });
    }
    private void action() {
        if (NavigationService.active != null) {
            confirmEnd();
        } else if (retryLink != null) {
            accept(retryLink);
        } else if (!permission()) {
            activity.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATION_PERMISSION);
        } else if (destination != null && !locationEnabled()) {
            activity.startActivity(new Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        } else if (destination == null) {
            editDestination();
        } else if (preview == null || approximatePreview) {
            notice = null;
            requestPreview();
        } else if (usable(position)) {
            try {
                NavigationService.begin(activity, preview);
                if (!SpeedService.hasRunningSession()) activity.startForegroundService(new Intent(activity, SpeedService.class));
                follow = true;
            } catch (RuntimeException error) {
                notice = "Navigation could not start. Check location permission.";
            }
        }
        update();
    }

    private void confirmEnd() {
        ThemedSheet sheet = new ThemedSheet(activity, "End Ride?");
        sheet.message("What would you like to end? You can either end the entire ride or stop navigation while keeping your ride active.");
        sheet.dangerButton("End Ride Also", () -> { sheet.dismiss(); endNavigation(true); });
        sheet.button("Only End Navigation", true, () -> { sheet.dismiss(); endNavigation(false); });
        sheet.button("Cancel", false, sheet::dismiss);
        sheet.show();
    }

    private void endNavigation(boolean endRide) {
        if (NavigationService.active != null) {
            activity.stopService(new Intent(activity, NavigationService.class));
        }
        if (endRide && SpeedService.hasRunningSession()) {
            activity.stopService(new Intent(activity, SpeedService.class));
        }
        update();
    }
    private void update() {
        NavigationService active = NavigationService.active;
        syncLocation();
        if (active == null && wasActive) {
            preview = null;
            approximateAttempt = approximatePreview = routeFailed = false;
            drawnRoute = null;
            notice = "Navigation ended.";
            js("m.getPane('mapPane').style.rotate='0deg';m.getPane('mapPane').style.scale='1'");
        }
        if (wasActive != (active != null)) showDashboard(active != null);
        if (landscapeBar != null && navLandscape != null && navLandscape)
            landscapeMetrics.setVisibility(active == null ? GONE : VISIBLE);
        if (landscapeBar != null && navLandscape != null && navLandscape) {
            View bottomAction = reactButton != null ? reactButton : action;
            android.view.ViewGroup.LayoutParams size = bottomAction.getLayoutParams();
            int wanted = active == null ? LayoutParams.MATCH_PARENT : dp(170);
            if (size != null && size.width != wanted) {
                size.width = wanted;
                bottomAction.setLayoutParams(size);
            }
        }
        wasActive = active != null;
        boolean precise = usable(position);
        boolean upgrade = approximateAttempt && precise;
        if (active == null && visible && notice == null && (upgrade || preview == null && !routeFailed)) requestPreview();
        NavigationRoute route = active == null ? preview : active.route;
        Location here = active != null ? active.fix : precise ? position
                : usableForPreview(approximate) ? approximate : null;
        NavigationRoute.Destination pin = route == null ? destination : route.destination;
        if (active == null) {
            boolean locationOn = locationEnabled();
            boolean waiting = pin != null && permission() && locationOn && !precise
                    && (preview != null || here == null);
            heading.setText(pin == null ? "Navigation" : pin.label);
            instruction.setText(notice != null ? notice : pin == null ? "Share a pin from Google Maps or set a destination."
                    : !permission() ? "Allow precise location to calculate your route."
                    : !locationOn ? "Turn on Location to find a route."
                    : routeFailed && (preview == null || precise) ? "Couldn’t load the route. Check your connection and retry."
                    : approximatePreview ? "Estimated route from a nearby road. Waiting for live GPS."
                    : waiting ? "Waiting for a fresh GPS fix."
                    : "Motorcycle route");
            change.setText(retryLink != null ? "Choose destination manually" : pin == null ? "Set destination" : "Adjust pin");
            change.setVisibility(VISIBLE);
            action.setText(loading ? (notice != null && (notice.startsWith("Calculating") || notice.startsWith("Finding a route"))
                    ? "Calculating route…" : "Please wait…")
                    : retryLink != null ? "Retry link"
                    : !permission() ? "Allow precise location" : pin == null ? "Set destination"
                    : !locationOn ? "Turn on Location" : waiting ? "Waiting for GPS…"
                    : preview != null && !approximatePreview ? "Start navigation" : "Find route");
            action.setEnabled(!loading && (!waiting || retryLink != null));
        } else {
            boolean stale = here == null || SystemClock.elapsedRealtimeNanos() - here.getElapsedRealtimeNanos() > 5_000_000_000L;
            heading.setText(active.arrived ? "You’ve arrived" : active.rerouting ? "Rerouting…" : stale ? "Waiting for GPS"
                    : active.retry ? "Reroute unavailable" : active.next == null ? "Continue"
                    : active.next.arrow() + "  " + distance(active.nextMetres));
            instruction.setText(active.arrived ? route.destination.label : active.rerouting ? "Finding a new route"
                    : stale ? "Guidance resumes after a fresh fix." : active.retry ? "Check your connection."
                    : active.next == null ? route.destination.label : active.next.text);
            change.setVisibility(GONE);
            action.setEnabled(true);
            action.setText("End navigation");
        }
        action.setTextColor(active == null ? RideTheme.color(activity, "onAccent") : RideTheme.ink(activity));
        action.setBackground(active == null ? surface(RideTheme.accent(activity), RideTheme.accent(activity)) : card());
        mute.setVisibility(active != null ? VISIBLE : GONE);
        if (active != null) mute.setText(active.muted ? "Unmute voice" : "Mute voice");
        if (active != null) {
            metrics.updateDistance(String.format(Locale.getDefault(), "%.2f", rideStats.getFloat("live_distance", 0)));
            boolean earbudsConnected = BudsManager.hasHeadphoneOutput(activity);
            if ((musicHost.getVisibility() == VISIBLE) != earbudsConnected) {
                musicHost.setVisibility(earbudsConnected ? VISIBLE : GONE);
                if (navLandscape == null || !navLandscape) {
                    tripWidth.width = earbudsConnected ? 0 : LayoutParams.MATCH_PARENT;
                    tripWidth.weight = earbudsConnected ? 1 : 0;
                    tripWidth.rightMargin = earbudsConnected ? dp(6) : 0;
                    tripColumn.setLayoutParams(tripWidth);
                }
                metrics.requestLayout();
            }
            music.setMusicEnabled(earbudsConnected);
            music.refreshLocalSession();
            music.setResumeCountdown(rideStats.getLong(RideAudio.RESUME_UNTIL, 0) - SystemClock.elapsedRealtime());
        }
        if (active != null && route != null) {
            double left = Math.max(0, route.length() - active.progress);
            double seconds = route.length() > 0 ? route.seconds * left / route.length() : 0;
            DateFormat timeFormat = DateFormat.getTimeInstance(DateFormat.SHORT);
            long now = RideClock.now();
            boolean calculating = active.rerouting || active.retry;
            String speed = usable(here) && here.hasSpeed()
                    ? Math.round(here.getSpeed() * 3.6) + " km/h" : "— km/h";
            metrics.update(calculating ? "—" : String.format(Locale.getDefault(), "%.1f km", left / 1000),
                    calculating ? "—" : timeFormat.format(new Date(now + Math.round(seconds * 1000))),
                    speed, timeFormat.format(new Date(now)),
                    Math.round(rideStats.getFloat("live_top", 0)) + " km/h",
                    calculating ? "" : Math.max(1, Math.round(seconds / 60.0)) + " min");
            landscapeMetrics.update(calculating ? "—" : String.format(Locale.getDefault(), "%.1f km", left / 1000),
                    calculating ? "—" : timeFormat.format(new Date(now + Math.round(seconds * 1000))),
                    speed, timeFormat.format(new Date(now)),
                    Math.round(rideStats.getFloat("live_top", 0)) + " km/h",
                    calculating ? "" : Math.max(1, Math.round(seconds / 60.0)) + " min");
        }
        if (ready && (route != drawnRoute || pin != drawnDestination)) {
            drawnRoute = route;
            drawnDestination = pin;
            js("showRoute(" + (route == null ? "[]" : route.geometry()) + ","
                    + (pin == null ? "null" : pin.point.json()) + "," + (active == null) + ","
                    + (active == null && approximatePreview) + ")");
        }
        if (ready && here != null && here.getElapsedRealtimeNanos() != drawnFix) {
            drawnFix = here.getElapsedRealtimeNanos();
            NavigationRoute.Point point = new NavigationRoute.Point(here.getLatitude(), here.getLongitude());
            js("showPosition(" + point.json() + "," + (follow && (active != null || route == null && pin == null))
                    + "," + (active == null && !usable(here)) + ","
                    + (active != null && here.hasBearing() ? here.getBearing() : 0) + ","
                    + (active != null && here.hasSpeed() ? here.getSpeed() * 3.6 : 0) + ","
                    + (active != null ? active.nextMetres : -1) + "," + (active != null) + ")");
        } else if (ready && here == null && drawnFix != 0) {
            drawnFix = 0;
            js("if(pos){pos.remove();pos=null}");
        }
        if (reactHeader != null) {
            Bundle props = new Bundle();
            props.putString("heading", heading.getText().toString());
            props.putString("instruction", instruction.getText().toString());
            props.putString("change", change.getText().toString());
            props.putBoolean("showChange", active == null);
            props.putBoolean("duplicate", change.getText().toString().equals(action.getText().toString()));
            String[] labels = new String[pendingMatches.size()];
            for (int i = 0; i < labels.length; i++) labels[i] = pendingMatches.get(i).label;
            props.putStringArray("matches", labels);
            props.putBoolean("light", RideTheme.light(activity));
            reactHeader.setAppProperties(props);
        }
        if (reactButton != null) {
            Bundle props = new Bundle();
            props.putString("label", action.getText().toString());
            props.putBoolean("enabled", action.isEnabled());
            props.putBoolean("active", active != null);
            props.putBoolean("light", RideTheme.light(activity));
            reactButton.setAppProperties(props);
        }
        if (reactMapButtons != null) {
            Bundle props = new Bundle();
            props.putBoolean("navigating", active != null);
            props.putBoolean("muted", active != null && active.muted);
            props.putBoolean("light", RideTheme.light(activity));
            reactMapButtons.setAppProperties(props);
        }
        if (reactMusic != null && active != null) {
            Bundle props = new Bundle();
            props.putBundle("music", music.reactState());
            reactMusic.setAppProperties(props);
        }
    }

    private void initMap() {
        try {
            String html = "<!doctype html><meta name='viewport' content='width=device-width,initial-scale=1'>"
                    + "<style>" + TripStreetMap.asset(activity, "leaflet.css")
                    + "html,body,#map{height:100%;margin:0;background:#142527}"
                    + ".leaflet-tile-pane{filter:invert(.89) hue-rotate(145deg) saturate(.65)}"
                    + ".leaflet-control-attribution{background:#142527!important;color:#fff!important}"
                    + "html.light,html.light body,html.light #map{background:" + RideTheme.token(activity, "card", true) + "}"
                    + "html.light .leaflet-tile-pane{filter:none}"
                    + "html.light .leaflet-control-attribution{background:" + RideTheme.token(activity, "card", true)
                    + "!important;color:" + RideTheme.token(activity, "ink", true) + "!important}"
                    + ".ra-marker{background:none;border:0}.ra-marker svg{display:block;filter:drop-shadow(0 2px 4px #0009)}</style>"
                    + "<div id='map'></div><script>" + TripStreetMap.asset(activity, "leaflet.js") + "</script>"
                    + "<script>" + TripStreetMap.asset(activity, "vector-basemap.js") + "</script>"
                    + "<script>const m=L.map('map',{zoomControl:false}).setView([21.15,79.08],5);"
                    + "setRideTheme(" + RideTheme.light(activity) + ");addRideBasemap(m);"
                    + "let line=L.polyline([],{color:'#29e9df',weight:6}).addTo(m),pin=null,pos=null,pick=false,fitPending=false,overview=false;"
                    + "window.rideRecolour=()=>line.setStyle({color:rideLight?'" + RideTheme.token(activity, "route", true) + "':'#29e9df'});rideRecolour();"
                    + "const framing={paddingTopLeft:[24,176],paddingBottomRight:[24,72],maxZoom:16,animate:false};"
                    // While the map box changes size the route stays framed: whole route in view, never cropped.
                    + "function resize(){m.invalidateSize({animate:false,pan:true});"
                    + "if(overview&&line.getLatLngs().length){m.options.zoomSnap=0;m.fitBounds(line.getBounds(),framing);}}"
                    + "const destinationIcon=L.divIcon({className:'ra-marker',iconSize:[30,38],iconAnchor:[15,36],"
                    + "html:'<svg width=30 height=38 viewBox=\"0 0 30 38\"><path d=\"M15 36C12 31 2 22 2 15a13 13 0 1 1 26 0c0 7-10 16-13 21Z\" fill=\"#ff4d61\" stroke=\"white\" stroke-width=\"2\"/><circle cx=\"15\" cy=\"15\" r=\"4\" fill=\"white\"/></svg>'});"
                    + "m.on('click',e=>{if(pick)console.log('RA_PIN:'+e.latlng.lat+','+e.latlng.lng)});"
                    + "function showRoute(points,end,fit,estimated){m.invalidateSize();line.setLatLngs(points);"
                    + "line.setStyle({dashArray:estimated?'9 7':null});"
                    + "if(pin)pin.remove();pin=end?L.marker(end,{icon:destinationIcon,title:'Destination',alt:'Destination'}).addTo(m):null;"
                    + "fitPending=fit&&!points.length&&!!pin;"
                    + "overview=fit&&points.length>0;m.options.zoomSnap=1;"
                    + "if(fit&&points.length)m.fitBounds(line.getBounds(),framing);"
                    + "else if(fitPending&&pos)fitEndpoints();else if(fitPending)m.setView(end,15);}"
                    + "function fitEndpoints(){fitPending=false;m.fitBounds([pos.getLatLng(),pin.getLatLng()],"
                    + "{padding:[38,38],maxZoom:16,animate:false});}"
                    + "function showPosition(p,follow,approximate,bearing,speed,turn,navigating){m.invalidateSize();"
                    + "if(pos)pos.setLatLng(p);else pos=L.circleMarker(p,{radius:9,color:'#fff',weight:3,fillColor:'#267bff'}).addTo(m).bindTooltip('Your location');"
                    + "pos.setStyle({fillOpacity:approximate ? .55 : 1,dashArray:approximate?'3 3':null});"
                    + "pos.setTooltipContent(approximate?'Approximate location':'Your location');pos.bringToFront();"
                    + "if(follow){overview=false;m.options.zoomSnap=1;let zoom=turn>=0&&turn<150?18:speed>65?15:speed>35?16:17;"
                    + "m.setView(p,zoom,{animate:true,duration:.35});"
                    + "let pane=m.getPane('mapPane');pane.style.width=m.getSize().x+'px';"
                    + "pane.style.height=m.getSize().y+'px';pane.style.transformOrigin='50% 50%';"
                    + "pane.style.transition='rotate .35s ease-out';"
                    + "pane.style.rotate=navigating?(-bearing)+'deg':'0deg';"
                    + "pane.style.scale=navigating?'1.42':'1';}"
                    + "else if(fitPending)fitEndpoints();}"
                    + "</script>";
            map.loadDataWithBaseURL("https://ride-assistant.local/", html, "text/html", "utf-8", null);
        } catch (java.io.IOException unavailable) {
            notice = "Map unavailable.";
        }
    }
    private void js(String code) { if (ready) map.evaluateJavascript(code, null); }
    private static String distance(double metres) {
        return metres < 1000 ? Math.round(metres / 10) * 10 + " m"
                : String.format(Locale.getDefault(), "%.1f km", metres / 1000);
    }
    private TextView text(LinearLayout parent, String label, int sp, int color) {
        TextView view = new TextView(activity);
        view.setText(label);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setPadding(dp(4), dp(6), dp(4), dp(6));
        parent.addView(view, new LayoutParams(-1, -2));
        return view;
    }
    private Button button(String name, boolean primary, Runnable click) {
        Button button = new Button(activity);
        button.setAllCaps(false);
        button.setText(name);
        button.setTextColor(primary ? 0xff0d1819 : INK);
        button.setBackground(surface(primary ? MINT : 0xff142527, 0xff355357));
        button.setOnClickListener(v -> click.run());
        return button;
    }
    private GradientDrawable surface(int fill, int line) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(12));
        drawable.setStroke(dp(1), line);
        return drawable;
    }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
}
