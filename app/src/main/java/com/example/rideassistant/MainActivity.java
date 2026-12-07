package com.example.rideassistant;

import android.Manifest; import android.app.Activity; import android.content.Intent; import android.content.pm.PackageManager; import android.os.Bundle; import android.widget.*; import android.view.ViewGroup;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

public class MainActivity extends Activity {
  private static final int OPEN_AUDIO = 8;
  private static final int BACK = 0xff101316, PANEL = 0xff151b20, MINT = 0xff30f2e4,
      INK = 0xfff3f6fc, MUTED = 0xffadb9c9, LINE = 0xff354249;
  private TextView topValue, distanceValue, averageValue, durationValue, savedStatus;
  private SpeedGauge gauge;
  private RideSlider rideButton;
  private GlassSwitch dialScaleButton;
  private android.app.Dialog tripDialog;
  private GlassSwitch autoButton;
  private BudsModeSelector modes;
  private NowPlayingCard nowPlaying;
  private RideSetup setup;
  private ThemedSheet accuracyWarning;
  private FuelPanel fuelPanel;
  private Button budsPermission;
  private boolean riding;
  private TextView budsState, mediaVolume;
  private LinearLayout historyList;
  private android.media.AudioManager audio;
  private TextView modePulse;
  private final android.util.SparseArray<Button> modeButtons = new android.util.SparseArray<>();
  private android.animation.ValueAnimator buttonPulse;
  private int pulsingMode;
  private int highlightedMode = -1;
  private String renderedHistory;
  private String historyBeforeEnd;
  private boolean showFinishedRide;
  private ViewAnimator pages;
  private RadioButton rideTab;
  private OnBackInvokedCallback navigationBack;

  private int dp(int value) {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }

  private android.graphics.drawable.GradientDrawable surface(int fill, int stroke) {
    android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
    shape.setColor(fill);
    shape.setCornerRadius(dp(12));
    shape.setStroke(dp(1), stroke);
    return shape;
  }

  private TextView label(String text, int size, int color, boolean bold) {
    TextView view = new TextView(this);
    view.setText(text);
    view.setTextSize(size);
    view.setTextColor(color);
    if (bold) view.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
    return view;
  }

  private void showMessage(TextView view, String message) {
    view.setText(message);
    view.setVisibility(message.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
  }

  private Button control(LinearLayout parent, String title, boolean primary, boolean accent) {
    Button button = new Button(this);
    button.setText(title);
    button.setAllCaps(false);
    button.setTextSize(16);
    button.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
    button.setTextColor(primary ? BACK : INK);
    button.setStateListAnimator(null);
    android.graphics.drawable.GradientDrawable background =
        surface(primary ? MINT : PANEL, accent ? MINT : LINE);
    if (primary) background.setCornerRadius(dp(28));
    button.setBackground(new android.graphics.drawable.RippleDrawable(
        android.content.res.ColorStateList.valueOf(0x3359f5cf),
        background, null));
    LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, dp(52));
    layout.topMargin = dp(10);
    parent.addView(button, layout);
    return button;
  }

  private TextView metric(LinearLayout parent, String title, int size, int color) {
    TextView heading = label(title, 14, MUTED, false);
    parent.addView(heading);
    TextView value = label("\u2014", size, color, true);
    parent.addView(value);
    return value;
  }
  private boolean switchingMode;

  private void setEarbudMode(int mode) {
    if (switchingMode) return;
    if (android.os.Build.VERSION.SDK_INT >= 31 &&
        checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
      requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 5);
      showMessage(status, "Allow Nearby devices to change modes.");
      return;
    }
    if (!T200Controller.isConnected(this)) return;
    android.content.SharedPreferences prefs = getSharedPreferences("ride_speed", MODE_PRIVATE);
    long ride = prefs.getLong("ride_started", -1);
    prefs.edit().putBoolean("buds_manual_override", true)
        .remove("buds_switch_at").remove("buds_next_mode").remove("status").apply();
    showAutoState(false);
    hideModePulse();
    switchingMode = true;
    showMessage(status, "Switching to " + modeName(mode) + "\u2026");
    T200Controller.setPairedMode(this, mode,
        () -> prefs.getBoolean("buds_manual_override", false)
            && (ride < 0 || prefs.getLong("ride_started", -1) == ride), message -> runOnUiThread(() -> {
      switchingMode = false;
      if (prefs.getBoolean("buds_manual_override", false)) {
        showMessage(status, T200Controller.ACKNOWLEDGED.equals(message) ? "" : message);
      }
    }));
  }

  private void toggleAutomaticBuds() {
    if (!T200Controller.isConnected(this)) return;
    boolean enable = !autoButton.isSelected();
    getSharedPreferences("ride_speed", MODE_PRIVATE).edit().putBoolean("buds_manual_override", !enable)
        .remove("buds_switch_at").remove("buds_next_mode").remove("status").apply();
    showAutoState(enable);
    hideModePulse();
    showMessage(status, "");
  }

  private void showAutoState(boolean enabled) {
    if (autoButton.isSelected() != enabled) autoButton.setSwitchOn(enabled, autoButton.isEnabled());
  }

  private void addModeButton(LinearLayout box, String label, int mode) {
    Button button = control(box, label, false, false);
    LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(0, dp(52), 1);
    button.setLayoutParams(layout);
    button.setPadding(dp(2), 0, dp(2), 0);
    button.setTextSize(12);
    button.setBackground(new android.graphics.drawable.RippleDrawable(
        android.content.res.ColorStateList.valueOf(0x3459f5cf), null, surface(0xffffffff, 0xffffffff)));
    button.setOnClickListener(v -> setEarbudMode(mode));
    modeButtons.put(mode, button);
  }
  TextView status;
  private final android.os.Handler summaryHandler = new android.os.Handler(android.os.Looper.getMainLooper());
  private final android.content.SharedPreferences.OnSharedPreferenceChangeListener gpsUpdates =
      (prefs, key) -> {
        if ("live_fix".equals(key)) {
          summaryHandler.removeCallbacks(this.refreshSpeed);
          summaryHandler.post(this.refreshSpeed);
        }
      };
  private final Runnable refreshSpeed = new Runnable() {
    @Override public void run() {
      nowPlaying.refreshLocalSession();
      android.content.SharedPreferences stats = getSharedPreferences("ride_speed", MODE_PRIVATE);
      long now = android.os.SystemClock.elapsedRealtime();
      long started = stats.getLong("ride_started", -1);
      riding = started >= 0 && started <= now;
      String history = stats.getString(RideHistory.KEY, "[]");
      if (!riding && historyBeforeEnd != null) {
        showFinishedRide = !historyBeforeEnd.equals(history);
        historyBeforeEnd = null;
        if (showFinishedRide) openLatestTrip(history);
      }
      long fix = stats.getLong("live_fix", -1);
      boolean fresh = riding && fix >= started && now - fix <= 3000;
      boolean hasReading = riding && fix >= started;
      gauge.setSpeed(hasReading ? stats.getFloat("live_speed", 0) : 0, hasReading ? fix : -1);
      boolean adaptive = stats.getBoolean("adaptive_dial", false);
      gauge.setExpanded(!adaptive || (riding && stats.getBoolean("dial_expanded", false)));
      gauge.setFuel(stats.getFloat(FuelTracking.REMAINING, -1),
          stats.getFloat(FuelTracking.CAPACITY, 0),
          stats.getFloat(FuelTracking.REMINDER, FuelEstimate.DEFAULT_REMINDER_KM),
          FuelTracking.fast(stats));
      if (dialScaleButton.isSelected() != adaptive) dialScaleButton.setSwitchOn(adaptive, true);
      rideButton.setRiding(riding);
      String prefix = riding ? "live_" : "last_";
      boolean showStats = riding || showFinishedRide;
      long movingSince = stats.getLong("ride_moving_since", -1);
      boolean waitingToMove = riding && movingSince < started;
      String rideStatus = riding && !fresh ? hasReading ? "GPS signal lost" : "Waiting for GPS"
          : waitingToMove ? "Waiting to move" : showFinishedRide && !riding ? "Last ride" : "";
      savedStatus.setText(rideStatus);
      savedStatus.setVisibility(rideStatus.isEmpty() ? android.view.View.INVISIBLE : android.view.View.VISIBLE);
      topValue.setText(formatMetric(showStats ? stats.getFloat(prefix + "top", 0) : 0, "%.1f km/h"));
      averageValue.setText(formatMetric(showStats ? stats.getFloat(prefix + "average", 0) : 0, "%.1f km/h"));
      distanceValue.setText(formatMetric(showStats ? stats.getFloat(prefix + "distance", 0) : 0, "%.2f km"));
      long duration = riding ? waitingToMove ? 0 : now - movingSince
          : showFinishedRide ? stats.getLong("last_duration", 0) : 0;
      durationValue.setText(formatDuration(duration));
      int confirmed = stats.getInt("buds_mode", 0);
      boolean connected = T200Controller.isConnected(MainActivity.this);
      updateModeButtons(connected ? confirmed : 0);
      boolean manual = stats.getBoolean("buds_manual_override", false);
      showAutoState(connected && !manual);
      updateBudsAvailability(connected);
      String device = T200Controller.connectedAudioName(MainActivity.this);
      String mode = device.isEmpty() ? "No earbuds connected"
          : connected ? device : device + " · Noise modes unavailable";
      long remaining = stats.getLong("buds_switch_at", 0) - now;
      if (connected && !manual && fresh && remaining > 0) {
        int next = stats.getInt("buds_next_mode", 0);
        showModePulse(confirmed, next, (remaining + 999) / 1000);
      } else {
        hideModePulse();
        String error = stats.getString("status", "");
        if (connected && riding && !error.isEmpty()) mode += "\n" + error;
      }
      showMessage(budsState, mode);
      int stream = android.media.AudioManager.STREAM_MUSIC;
      int maxVolume = audio.getStreamMaxVolume(stream);
      int percent = maxVolume > 0 ? Math.round(100f * audio.getStreamVolume(stream) / maxVolume) : 0;
      mediaVolume.setText("Media volume: " + percent + "%");
      fuelPanel.refresh();
      updateHistory(history);
      summaryHandler.postDelayed(this, 500);
    }
  };

  private void updateBudsAvailability(boolean connected) {
    boolean needsPermission = android.os.Build.VERSION.SDK_INT >= 31 &&
        checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED;
    budsPermission.setVisibility(needsPermission ? android.view.View.VISIBLE : android.view.View.GONE);
    modes.setAlpha(connected ? 1 : 0.35f);
    for (int i = 0; i < modeButtons.size(); i++) modeButtons.valueAt(i).setEnabled(connected);
    setBudsEnabled(autoButton, connected);
  }

  private void setBudsEnabled(Button button, boolean enabled) {
    button.setEnabled(enabled);
    button.setAlpha(enabled ? 1 : 0.35f);
  }

  private void updateModeButtons(int confirmed) {
    if (highlightedMode == confirmed) return;
    highlightedMode = confirmed;
    modes.moveTo(modePosition(confirmed));
    for (int i = 0; i < modeButtons.size(); i++) {
      int mode = modeButtons.keyAt(i);
      modeButtons.valueAt(i).setSelected(mode == confirmed);
      if (mode != pulsingMode) styleModeButton(mode);
    }
  }

  private void styleModeButton(int mode) {
    Button button = modeButtons.get(mode);
    if (button == null) return;
    boolean selected = mode == highlightedMode;
    button.setTextColor(selected || mode == pulsingMode ? MINT : INK);
  }

  private void showModePulse(int current, int next, long seconds) {
    if (pulsingMode != next) {
      hideModePulse();
      int index = modePosition(next);
      if (index < 0) return;
      pulsingMode = next;
      styleModeButton(next);
      modes.setPulse(index, 1);
      if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
        buttonPulse = android.animation.ValueAnimator.ofFloat(0, 1);
        buttonPulse.setDuration(500);
        buttonPulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        buttonPulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        buttonPulse.addUpdateListener(frame -> modes.setPulse(index, (float) frame.getAnimatedValue()));
        buttonPulse.start();
      }
    }
    String arrow = modePosition(next) < modePosition(current) ? "\u2190" : "\u2192";
    modePulse.setText(arrow + "  " + modeName(next) + " in " + seconds + " s");
    modePulse.setVisibility(android.view.View.VISIBLE);
  }

  private int modePosition(int mode) {
    return mode == 8 ? 0 : mode == 1 ? 1 : mode == 2 ? 2 : -1;
  }

  private void hideModePulse() {
    if (buttonPulse != null) {
      buttonPulse.cancel();
      buttonPulse = null;
    }
    int previous = pulsingMode;
    pulsingMode = 0;
    styleModeButton(previous);
    modes.setPulse(-1, 0);
    modePulse.setVisibility(android.view.View.GONE);
  }

  private static String modeName(int mode) {
    switch (mode) {
      case 8: return "Noise Cancellation";
      case 1: return "Normal";
      case 2: return "Transparency";
      default: return "Unknown";
    }
  }

  private static String formatDuration(long duration) {
    long seconds = duration / 1000;
    return String.format(java.util.Locale.ROOT, "%02d:%02d:%02d",
        seconds / 3600, seconds / 60 % 60, seconds % 60);
  }

  private void updateHistory(String data) {
    if (data.equals(renderedHistory)) return;
    renderedHistory = data;
    historyList.removeAllViews();
    try {
      org.json.JSONArray rides = new org.json.JSONArray(data);
      java.text.DateFormat date = java.text.DateFormat.getDateTimeInstance(
          java.text.DateFormat.SHORT, java.text.DateFormat.SHORT);
      if (rides.length() == 0) historyList.addView(label("No rides yet", 14, MUTED, false));
      for (int i = rides.length() - 1; i >= 0; i--) {
        org.json.JSONObject ride = rides.getJSONObject(i);
        int number = i + 1;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(6), dp(6), dp(6));
        row.setBackground(surface(PANEL, LINE));
        LinearLayout.LayoutParams rowLayout = new LinearLayout.LayoutParams(-1, -2);
        rowLayout.topMargin = dp(8);
        historyList.addView(row, rowLayout);
        LinearLayout summary = new LinearLayout(this);
        summary.setOrientation(LinearLayout.VERTICAL);
        row.addView(summary, new LinearLayout.LayoutParams(0, -2, 1));
        summary.addView(label("Ride " + number, 17, INK, true));
        summary.addView(label(date.format(new java.util.Date(ride.optLong("start"))) + "  ·  "
            + formatMetric((float) ride.optDouble("distance", 0), "%.2f km"), 13, MUTED, false));
        ImageButton details = new ImageButton(this);
        details.setImageResource(android.R.drawable.ic_menu_view);
        details.setImageTintList(android.content.res.ColorStateList.valueOf(MINT));
        details.setContentDescription("View ride " + number + " details");
        details.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x3359f5cf), surface(BACK, LINE), null));
        row.addView(details, new LinearLayout.LayoutParams(dp(48), dp(48)));
        details.setOnClickListener(v -> showTripDetails(ride, number));
      }
    } catch (org.json.JSONException error) {
      historyList.addView(label("Ride history is unavailable.", 14, MUTED, false));
    }
  }

  private void openLatestTrip(String history) {
    try {
      org.json.JSONArray rides = new org.json.JSONArray(history);
      if (rides.length() > 0) showTripDetails(rides.getJSONObject(rides.length() - 1), rides.length());
    } catch (org.json.JSONException error) {
      showMessage(status, "The ride summary could not be read.");
    }
  }

  private void showTripDetails(org.json.JSONObject ride, int trip) {
    if (ride == null || tripDialog != null) return;
    org.json.JSONArray points = ride.optJSONArray("route");
    android.app.Dialog dialog = new android.app.Dialog(this,
        android.R.style.Theme_Material_NoActionBar);
    tripDialog = dialog;
    dialog.setOnDismissListener(unused -> tripDialog = null);
    ScrollView scroll = new ScrollView(this);
    scroll.setBackgroundColor(BACK);
    LinearLayout content = new LinearLayout(this);
    content.setOrientation(LinearLayout.VERTICAL);
    content.setPadding(dp(16), dp(20), dp(16), dp(20));
    scroll.addView(content);
    dialog.setContentView(scroll);
    Button back = control(content, "Back to dashboard", false, false);
    back.setOnClickListener(v -> dialog.dismiss());
    TextView title = label("Ride " + trip, 31, INK, true);
    title.setPadding(0, dp(20), 0, dp(3));
    content.addView(title);
    java.text.DateFormat date = java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG);
    content.addView(label(date.format(new java.util.Date(ride.optLong("start"))), 15, MUTED, false));
    LinearLayout first = new LinearLayout(this);
    content.addView(first);
    statTile(first, "Distance").setText(formatMetric((float) ride.optDouble("distance", 0), "%.2f km"));
    statTile(first, "Duration").setText(formatDuration(ride.optLong("duration")));
    LinearLayout second = new LinearLayout(this);
    content.addView(second);
    statTile(second, "Average speed").setText(formatMetric((float) ride.optDouble("average", 0), "%.1f km/h"));
    statTile(second, "Top speed").setText(formatMetric((float) ride.optDouble("top", 0), "%.1f km/h"));
    LinearLayout.LayoutParams fuelLayout = new LinearLayout.LayoutParams(-1, -2);
    fuelLayout.topMargin = dp(12);
    content.addView(FuelPanel.tripSummary(this, ride), fuelLayout);
    TextView endpoints = label("Trip endpoints", 22, INK, true);
    endpoints.setPadding(0, dp(20), 0, dp(8));
    content.addView(endpoints);
    addEndpoint(content, "Start", ride.optLong("start"), points != null ? points.optJSONArray(0) : null);
    addEndpoint(content, "End", ride.optLong("end"),
        points != null ? points.optJSONArray(points.length() - 1) : null);
    TextView routeTitle = label("GPS route", 22, INK, true);
    routeTitle.setPadding(0, dp(20), 0, dp(8));
    content.addView(routeTitle);
    try {
      if (points == null || points.length() < 2) {
        content.addView(label("Too few saved GPS points to draw a route.", 15, MUTED, false));
      } else {
        RideRouteView route = new RideRouteView(this, points, ride.optDouble("average", 0));
        content.addView(route, new LinearLayout.LayoutParams(-1, dp(260)));
        TextView legend = label("Mint: start  ·  Coral: end\nAmber line: below ride average ("
            + formatDuration(route.belowAverageMillis()) + ")", 14, MUTED, false);
        legend.setPadding(0, dp(8), 0, 0);
        content.addView(legend);
      }
    } catch (org.json.JSONException error) {
      content.addView(label("The saved GPS route could not be read.", 15, MUTED, false));
    }
    dialog.show();
    dialog.getWindow().setLayout(-1, -1);
    hideStatusBar(dialog.getWindow());
  }

  private void addEndpoint(LinearLayout content, String name, long time, org.json.JSONArray point) {
    java.text.DateFormat date = java.text.DateFormat.getDateTimeInstance(
        java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT);
    TextView heading = label(name + "  ·  " + date.format(new java.util.Date(time)), 15, INK, true);
    content.addView(heading);
    String coordinates = point == null ? "GPS coordinates unavailable"
        : String.format(java.util.Locale.ROOT, "%.5f, %.5f",
            point.optInt(1) / 100000.0, point.optInt(2) / 100000.0);
    TextView coordinate = label(coordinates, 14, MUTED, false);
    coordinate.setPadding(0, dp(3), 0, dp(9));
    content.addView(coordinate);
  }

  private String formatMetric(float value, String format) {
    return String.format(java.util.Locale.getDefault(), format, value);
  }

  @Override protected void onStart() {
    super.onStart();
    android.content.SharedPreferences prefs = getSharedPreferences("ride_speed", MODE_PRIVATE);
    if (FuelTracking.needsRefill(prefs)) {
      int range = (int) Math.floor(FuelEstimate.remainingRange(
          prefs.getFloat(FuelTracking.REMAINING, 0), FuelTracking.fast(prefs)));
      android.widget.Toast.makeText(this, "Refill petrol soon · " + range + " km remaining",
          android.widget.Toast.LENGTH_LONG).show();
    }
  }

  @Override protected void onResume() {
    super.onResume();
    requestHighRefreshRate(getWindow());
    android.content.SharedPreferences prefs = getSharedPreferences("ride_speed", MODE_PRIVATE);
    if (RideHistory.recoverInterruptedRide(prefs)) {
      showFinishedRide = true;
      showMessage(status, "Recovered the last saved ride.");
    }
    prefs.registerOnSharedPreferenceChangeListener(gpsUpdates);
    summaryHandler.post(refreshSpeed);
    nowPlaying.start();
    setup.offerFirstRun();
    setup.refresh();
    FuelTracking.checkReminder(this, prefs);
  }

  private void refillSaved() {
    android.content.SharedPreferences prefs = getSharedPreferences("ride_speed", MODE_PRIVATE);
    if (!prefs.contains(FuelTracking.REMAINING) || !requestNotificationsIfNeeded(prefs)) {
      FuelTracking.checkReminder(this, prefs);
    }
  }

  private boolean requestNotificationsIfNeeded(android.content.SharedPreferences prefs) {
    if (android.os.Build.VERSION.SDK_INT >= 33
        && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        && !prefs.getBoolean("fuel_notification_prompted", false)) {
      prefs.edit().putBoolean("fuel_notification_prompted", true).apply();
      requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7);
      return true;
    }
    return false;
  }

  @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
    super.onRequestPermissionsResult(code, permissions, results);
    setup.refresh();
    if (code == 7 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
      FuelTracking.checkReminder(this, getSharedPreferences("ride_speed", MODE_PRIVATE));
    }
  }

  private void openLocalAudio() {
    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
        .setType("audio/*"), OPEN_AUDIO);
  }

  @Override protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request != OPEN_AUDIO || result != RESULT_OK || data == null || data.getData() == null) return;
    MusicPlayer.select(this, getPackageName());
    startForegroundService(new Intent(this, LocalPlaybackService.class).setAction(LocalPlaybackService.LOAD)
        .setData(data.getData()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
  }

  private void requestHighRefreshRate(android.view.Window window) {
    android.view.Display display = android.os.Build.VERSION.SDK_INT >= 30
        ? getDisplay() : getWindowManager().getDefaultDisplay();
    if (display == null) return;
    float rate = 0;
    for (android.view.Display.Mode mode : display.getSupportedModes()) {
      float supported = mode.getRefreshRate();
      if (supported <= 120.1f && supported > 60.1f) rate = Math.max(rate, supported);
    }
    android.view.WindowManager.LayoutParams attributes = window.getAttributes();
    if (attributes.preferredRefreshRate != rate) {
      attributes.preferredRefreshRate = rate;
      window.setAttributes(attributes);
    }
  }
  @Override protected void onPause() {
    getSharedPreferences("ride_speed", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(gpsUpdates);
    summaryHandler.removeCallbacks(refreshSpeed);
    hideModePulse();
    nowPlaying.stop();
    super.onPause();
  }

  @Override protected void onStop() {
    showFinishedRide = false;
    historyBeforeEnd = null;
    super.onStop();
  }

  @Override protected void onDestroy() {
    if (android.os.Build.VERSION.SDK_INT >= 33 && navigationBack != null) {
      getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(navigationBack);
    }
    if (tripDialog != null) tripDialog.dismiss();
    if (accuracyWarning != null) accuracyWarning.dismiss();
    setup.close();
    nowPlaying.close();
    super.onDestroy();
  }

  private void startGpsRide() {
    boolean gpsEnabled = setup.locationEnabled();
    boolean wifiEnabled = setup.wifiEnabled();
    if (!gpsEnabled || !wifiEnabled) {
      String missing = !gpsEnabled && !wifiEnabled ? "Location and Wi-Fi"
          : !gpsEnabled ? "Location" : "Wi-Fi";
      showAccuracyWarning(missing, gpsEnabled, wifiEnabled);
      return;
    }
    if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
      requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
          Manifest.permission.ACCESS_COARSE_LOCATION}, 6);
      showMessage(status, "Allow precise location to start a ride.");
      return;
    }
    startForegroundService(new Intent(this, SpeedService.class));
    showFinishedRide = false;
    historyBeforeEnd = null;
    showMessage(status, "");
    riding = true;
    rideButton.setRiding(true);
    gauge.setExpanded(!getSharedPreferences("ride_speed", MODE_PRIVATE)
        .getBoolean("adaptive_dial", false));
    gauge.sweep();
    requestNotificationsIfNeeded(getSharedPreferences("ride_speed", MODE_PRIVATE));
  }

  private void showAccuracyWarning(String missing, boolean gpsEnabled, boolean wifiEnabled) {
    ThemedSheet warning = new ThemedSheet(this, "Enable " + missing);
    accuracyWarning = warning;
    warning.message("Turn on Location and Wi-Fi for ride tracking, then slide to start.");
    if (!gpsEnabled) warning.button("Location settings", true, () -> {
      warning.dismiss();
      setup.openLocationSettings();
    });
    if (!wifiEnabled) warning.button("Wi-Fi settings", gpsEnabled, () -> {
      warning.dismiss();
      setup.openWifiSettings();
    });
    warning.button("Close", false, warning::dismiss);
    warning.show();
  }

  @Override public void onCreate(Bundle b) {
    super.onCreate(b);
    setup = new RideSetup(this);
    audio = getSystemService(android.media.AudioManager.class);
    getWindow().setNavigationBarColor(BACK);
    LinearLayout screen = new LinearLayout(this);
    screen.setOrientation(LinearLayout.VERTICAL);
    screen.setBackgroundColor(BACK);
    pages = new ViewAnimator(this);
    screen.addView(pages, new LinearLayout.LayoutParams(-1, 0, 1));
    ScrollView scroll = new ScrollView(this);
    pages.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(dp(16), dp(16), dp(16), dp(18));
    scroll.addView(box);
    screen.setOnApplyWindowInsetsListener((view, insets) -> {
      if (android.os.Build.VERSION.SDK_INT >= 30) {
        android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.navigationBars()
            | android.view.WindowInsets.Type.displayCutout());
        view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
      }
      return insets;
    });
    setContentView(screen);
    hideStatusBar(getWindow());
    android.content.SharedPreferences ridePrefs = getSharedPreferences("ride_speed", MODE_PRIVATE);
    LinearLayout header = new LinearLayout(this);
    header.setGravity(android.view.Gravity.CENTER_VERTICAL);
    header.addView(label("Ride Assistant", 27, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
    dialScaleButton = new GlassSwitch(this, "Adaptive", "0–140", "Dial range");
    header.addView(dialScaleButton, new LinearLayout.LayoutParams(dp(112), dp(48)));
    dialScaleButton.setSwitchOn(ridePrefs.getBoolean("adaptive_dial", false), false);
    dialScaleButton.setOnClickListener(v -> {
      boolean adaptive = !ridePrefs.getBoolean("adaptive_dial", false);
      ridePrefs.edit().putBoolean("adaptive_dial", adaptive).apply();
      dialScaleButton.setSwitchOn(adaptive, true);
      gauge.setExpanded(!adaptive || (riding && ridePrefs.getBoolean("dial_expanded", false)));
    });
    box.addView(header);
    gauge = new SpeedGauge(this, !ridePrefs.getBoolean("adaptive_dial", false)
        || (ridePrefs.contains("ride_started") && ridePrefs.getBoolean("dial_expanded", false)));
    box.addView(gauge, new LinearLayout.LayoutParams(-1, dp(252)));
    TextClock clock = new TextClock(this);
    clock.setFormat12Hour("h:mm a");
    clock.setFormat24Hour("HH:mm");
    clock.setTextSize(17);
    clock.setTextColor(INK);
    clock.setGravity(android.view.Gravity.CENTER);
    clock.setTypeface(android.graphics.Typeface.MONOSPACE);
    LinearLayout clockRow = new LinearLayout(this);
    clockRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
    clockRow.addView(new android.view.View(this), new LinearLayout.LayoutParams(0, 1, 1));
    clockRow.addView(clock, new LinearLayout.LayoutParams(-2, -2));
    savedStatus = label("", 12, MUTED, false);
    savedStatus.setLines(2);
    savedStatus.setGravity(android.view.Gravity.END | android.view.Gravity.CENTER_VERTICAL);
    savedStatus.setPadding(dp(4), 0, 0, 0);
    clockRow.addView(savedStatus, new LinearLayout.LayoutParams(0, -2, 1));
    box.addView(clockRow);
    fuelPanel = new FuelPanel(this, ridePrefs, this::refillSaved);
    LinearLayout.LayoutParams fuelLayout = new LinearLayout.LayoutParams(-1, -2);
    fuelLayout.topMargin = dp(3);
    box.addView(fuelPanel, fuelLayout);
    LinearLayout first = new LinearLayout(this);
    box.addView(first);
    durationValue = statTile(first, "Duration");
    distanceValue = statTile(first, "Distance");
    LinearLayout second = new LinearLayout(this);
    box.addView(second);
    averageValue = statTile(second, "Average speed");
    topValue = statTile(second, "Top speed");
    rideButton = new RideSlider(this);
    LinearLayout.LayoutParams rideLayout = new LinearLayout.LayoutParams(-1, dp(64));
    rideLayout.topMargin = dp(10);
    box.addView(rideButton, rideLayout);
    rideButton.setOnClickListener(v -> {
      if (riding) {
        historyBeforeEnd = getSharedPreferences("ride_speed", MODE_PRIVATE)
            .getString(RideHistory.KEY, "[]");
        stopService(new Intent(this, SpeedService.class));
        rideButton.setRiding(false);
        showMessage(status, "");
      } else {
        startGpsRide();
      }
    });
    nowPlaying = new NowPlayingCard(this, this::openLocalAudio);
    LinearLayout.LayoutParams musicLayout = new LinearLayout.LayoutParams(-1, -2);
    musicLayout.topMargin = dp(14);
    box.addView(nowPlaying, musicLayout);
    TextView controls = label("Earbud controls", 22, INK, true);
    controls.setPadding(0, dp(18), 0, 0);
    box.addView(controls);
    budsState = label("", 14, MUTED, false);
    box.addView(budsState);
    mediaVolume = label("Media volume: 0%", 14, MUTED, false);
    box.addView(mediaVolume);
    modePulse = label("", 14, MINT, true);
    modePulse.setVisibility(android.view.View.GONE);
    box.addView(modePulse);
    modes = new BudsModeSelector(this);
    LinearLayout.LayoutParams modeLayout = new LinearLayout.LayoutParams(-1, dp(52));
    modeLayout.topMargin = dp(6);
    box.addView(modes, modeLayout);
    addModeButton(modes, "Noise Cancellation", 0x08);
    addModeButton(modes, "Normal", 0x01);
    addModeButton(modes, "Transparency", 0x02);
    autoButton = new GlassSwitch(this, "Auto on", "Auto off", "Earbud automation");
    boolean budsConnected = T200Controller.isConnected(this);
    autoButton.setSwitchOn(budsConnected && !ridePrefs.getBoolean("buds_manual_override", false), false);
    LinearLayout.LayoutParams autoLayout = new LinearLayout.LayoutParams(dp(112), dp(48));
    autoLayout.gravity = android.view.Gravity.END;
    box.addView(autoButton, autoLayout);
    autoButton.setOnClickListener(v -> toggleAutomaticBuds());
    budsPermission = control(box, "Allow Nearby devices", false, false);
    budsPermission.setOnClickListener(v -> requestPermissions(
        new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 5));
    updateBudsAvailability(budsConnected);
    status = label("", 14, MUTED, false);
    status.setPadding(0, dp(8), 0, 0);
    box.addView(status);
    showMessage(status, "");
    TextView historyHeading = label("Ride history", 22, INK, true);
    historyHeading.setPadding(0, dp(18), 0, dp(6));
    box.addView(historyHeading);
    historyList = new LinearLayout(this);
    historyList.setOrientation(LinearLayout.VERTICAL);
    box.addView(historyList);
    addNavigationTab(screen, b != null && b.getBoolean("navigation_open"));
  }

  private void addNavigationTab(LinearLayout screen, boolean navigationOpen) {
    FrameLayout navigationPage = new FrameLayout(this);
    LinearLayout skeleton = new LinearLayout(this);
    skeleton.setOrientation(LinearLayout.VERTICAL);
    skeleton.setPadding(dp(16), dp(20), dp(16), dp(20));
    navigationPlaceholder(skeleton, 132, 34);
    navigationPlaceholder(skeleton, -1, 252);
    navigationPlaceholder(skeleton, -1, 72);
    navigationPlaceholder(skeleton, -1, 72);
    navigationPlaceholder(skeleton, -1, 148);
    navigationPage.addView(skeleton, new FrameLayout.LayoutParams(-1, -1));
    View shade = new View(this);
    shade.setBackgroundColor(0xbb101316);
    navigationPage.addView(shade, new FrameLayout.LayoutParams(-1, -1));
    LinearLayout card = new LinearLayout(this);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setGravity(Gravity.CENTER);
    card.setPadding(dp(28), dp(28), dp(28), dp(28));
    card.setBackground(surface(PANEL, 0xff386361));
    TextView heading = label("Navigation", 24, INK, true);
    heading.setGravity(Gravity.CENTER);
    if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
    card.addView(heading);
    TextView message = label("Coming soon", 16, MINT, false);
    message.setGravity(Gravity.CENTER);
    message.setPadding(0, dp(8), 0, 0);
    card.addView(message);
    FrameLayout.LayoutParams cardLayout = new FrameLayout.LayoutParams(
        -1, -2, Gravity.CENTER);
    cardLayout.setMargins(dp(36), 0, dp(36), 0);
    navigationPage.addView(card, cardLayout);
    pages.addView(navigationPage, new FrameLayout.LayoutParams(-1, -1));

    RadioGroup tabs = new RadioGroup(this);
    tabs.setOrientation(LinearLayout.HORIZONTAL);
    tabs.setBackgroundColor(PANEL);
    tabs.setPadding(dp(12), dp(4), dp(12), dp(4));
    rideTab = addTab(tabs, "Ride");
    RadioButton navigationTab = addTab(tabs, "Navigation");
    tabs.setOnCheckedChangeListener((group, selected) -> showTab(selected == navigationTab.getId()));
    tabs.check(navigationOpen ? navigationTab.getId() : rideTab.getId());
    screen.addView(tabs, new LinearLayout.LayoutParams(-1, -2));
  }

  private void navigationPlaceholder(LinearLayout parent, int width, int height) {
    View block = new View(this);
    block.setBackground(surface(0xff222d33, 0xff2f4248));
    LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(
        width < 0 ? width : dp(width), dp(height));
    layout.bottomMargin = dp(14);
    parent.addView(block, layout);
    android.animation.ValueAnimator pulse = android.animation.ValueAnimator.ofFloat(0.35f, 0.7f);
    pulse.setDuration(1050);
    pulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
    pulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
    pulse.addUpdateListener(animation -> block.setAlpha((float) animation.getAnimatedValue()));
    pulse.start();
  }

  private RadioButton addTab(RadioGroup tabs, String title) {
    RadioButton tab = new RadioButton(this);
    tab.setId(View.generateViewId());
    tab.setButtonDrawable((android.graphics.drawable.Drawable) null);
    tab.setText(title);
    tab.setTextSize(15);
    tab.setGravity(Gravity.CENTER);
    tab.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
    int[] checked = {android.R.attr.state_checked};
    tab.setTextColor(new ColorStateList(new int[][]{checked, new int[0]}, new int[]{MINT, MUTED}));
    android.graphics.drawable.StateListDrawable track = new android.graphics.drawable.StateListDrawable();
    track.addState(checked, surface(0xff1c3539, 0xff386361));
    track.addState(new int[0], surface(PANEL, PANEL));
    tab.setBackground(new android.graphics.drawable.RippleDrawable(
        ColorStateList.valueOf(0x3359f5cf), track, null));
    RadioGroup.LayoutParams layout = new RadioGroup.LayoutParams(0, dp(48), 1);
    layout.setMargins(dp(4), 0, dp(4), 0);
    tabs.addView(tab, layout);
    return tab;
  }

  private void showTab(boolean navigation) {
    pages.setDisplayedChild(navigation ? 1 : 0);
    if (android.os.Build.VERSION.SDK_INT >= 33) {
      OnBackInvokedDispatcher dispatcher = getOnBackInvokedDispatcher();
      if (navigation && navigationBack == null) {
        navigationBack = () -> rideTab.setChecked(true);
        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, navigationBack);
      } else if (!navigation && navigationBack != null) {
        dispatcher.unregisterOnBackInvokedCallback(navigationBack);
        navigationBack = null;
      }
    }
  }

  @Override protected void onSaveInstanceState(Bundle state) {
    super.onSaveInstanceState(state);
    state.putBoolean("navigation_open", pages.getDisplayedChild() == 1);
  }

  @Override public void onBackPressed() {
    if (pages.getDisplayedChild() == 1) rideTab.setChecked(true);
    else super.onBackPressed();
  }

  private void hideStatusBar(android.view.Window window) {
    if (android.os.Build.VERSION.SDK_INT >= 30 && window.getInsetsController() != null) {
      window.getInsetsController().hide(android.view.WindowInsets.Type.statusBars());
    } else {
      window.addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
    }
  }

  private TextView statTile(LinearLayout row, String title) {
    LinearLayout tile = new LinearLayout(this);
    tile.setOrientation(LinearLayout.VERTICAL);
    tile.setPadding(dp(12), dp(7), dp(10), dp(7));
    tile.setBackground(surface(PANEL, LINE));
    LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(0, -2, 1);
    layout.setMargins(row.getChildCount() == 0 ? 0 : dp(8), dp(7), 0, 0);
    row.addView(tile, layout);
    return metric(tile, title, 21, INK);
  }
}
