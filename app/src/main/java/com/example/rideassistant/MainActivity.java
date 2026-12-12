package com.example.rideassistant;

import android.Manifest; import android.app.Activity; import android.content.Intent; import android.content.pm.PackageManager; import android.os.Bundle; import android.widget.*; import android.view.ViewGroup;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

public class MainActivity extends Activity {
  private static final int OPEN_AUDIO = 8;
  private static final int BACK = 0xff0b1515, PANEL = 0xff112022, MINT = 0xff31ead2,
      INK = 0xfff3f7f5, MUTED = 0xffadbdba, LINE = 0xff335454;
  private TextView topValue, distanceValue, averageValue, durationValue, savedStatus;
  private SpeedGauge gauge;
  private RideSlider rideButton;
  private AnimatedIcon dialScaleButton, rideIcon, rideDataIcon, clockIcon, durationIcon, earbudsIcon, liveStartIcon;
  private TextView rangeLabel, dataSummaryTitle;
  private String seenEarbuds = "";
  private long durationMinute = -1;
  private int lastIconSpeed = -1, historyCount = -1;
  private boolean liveMarkerActive;
  private final java.util.HashSet<Long> newHistoryRows = new java.util.HashSet<>();
  private android.app.Dialog tripDialog;
  private GlassSwitch autoButton;
  private BudsModeSelector modes;
  private NowPlayingCard nowPlaying;
  private RideSetup setup;
  private ThemedSheet accuracyWarning;
  private ThemedSheet lowFuelWarning;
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
  private final java.util.Map<Long, RideRouteView.Prepared> preparedRoutes =
      java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<Long, RideRouteView.Prepared>(32, .75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<Long, RideRouteView.Prepared> eldest) {
          return size() > 32;
        }
      });
  private String historyBeforeEnd;
  private boolean showFinishedRide;
  private ScrollView dashboardScroll;
  private TextView dashboardClock;
  private boolean dialFocusActive, dashboardTouched;
  private ViewAnimator pages;
  private final Runnable returnToDial = () -> {
    if (dialFocusActive && !dashboardTouched && hasWindowFocus()
        && pages.getDisplayedChild() == 0 && dashboardScroll.getScrollY() > 0) {
      dashboardScroll.smoothScrollTo(0, 0);
    }
  };

  private void scheduleDialFocus(long delay) {
    summaryHandler.removeCallbacks(returnToDial);
    if (dialFocusActive && !dashboardTouched && pages.getDisplayedChild() == 0
        && dashboardScroll.getScrollY() > 0) {
      summaryHandler.postDelayed(returnToDial, delay);
    }
  }

  @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
    if (dashboardScroll != null && pages != null && pages.getDisplayedChild() == 0) {
      summaryHandler.removeCallbacks(returnToDial);
      int action = event.getActionMasked();
      if (action == android.view.MotionEvent.ACTION_DOWN) dashboardTouched = true;
      if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) {
        dashboardTouched = false;
        scheduleDialFocus(3000);
      }
    }
    return super.dispatchTouchEvent(event);
  }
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
      float liveSpeed = hasReading ? stats.getFloat("live_speed", 0) : 0;
      gauge.setSpeed(liveSpeed, hasReading ? fix : -1);
      int shownSpeed = Math.round(liveSpeed);
      if (lastIconSpeed >= 0 && hasReading && shownSpeed != lastIconSpeed && pages.getDisplayedChild() == 0) {
        rideIcon.cue();
      }
      lastIconSpeed = shownSpeed;
      boolean focus = fresh && liveSpeed > 2;
      if (focus != dialFocusActive) {
        dialFocusActive = focus;
        scheduleDialFocus(0);
      }
      boolean adaptive = stats.getBoolean("adaptive_dial", true);
      gauge.setRange(currentDialRange(stats, adaptive));
      if (dialScaleButton.isSelected() != adaptive) showDialMode(adaptive, true);
      String clock = android.text.format.DateFormat.format(
          android.text.format.DateFormat.is24HourFormat(MainActivity.this) ? "HH:mm" : "h:mm a",
          System.currentTimeMillis() + 10 * 60_000L).toString();
      if (!android.text.TextUtils.equals(dashboardClock.getText(), clock)) {
        if (dashboardClock.length() > 0) clockIcon.cue();
        dashboardClock.setText(clock);
      }
      boolean earbudsPresent = T200Controller.hasHeadphoneOutput(MainActivity.this);
      nowPlaying.setMusicEnabled(earbudsPresent);
      nowPlaying.setResumeCountdown(riding ? stats.getLong(RideAudio.RESUME_UNTIL, 0) - now : 0);
      rideButton.setRiding(riding);
      String prefix = riding ? "live_" : "last_";
      boolean showStats = riding || showFinishedRide;
      long movingSince = stats.getLong("ride_moving_since", -1);
      boolean waitingToMove = riding && movingSince < started;
      String rideStatus = riding && !fresh ? hasReading ? "GPS signal lost" : "Waiting for GPS"
          : waitingToMove ? "Waiting to move" : showFinishedRide && !riding ? "Last ride" : "";
      setTextIfChanged(savedStatus, rideStatus);
      savedStatus.setVisibility(rideStatus.isEmpty() ? android.view.View.INVISIBLE : android.view.View.VISIBLE);
      setTextIfChanged(topValue, formatMetric(showStats ? stats.getFloat(prefix + "top", 0) : 0, "%.1f km/h"));
      setTextIfChanged(averageValue, formatMetric(showStats ? stats.getFloat(prefix + "average", 0) : 0, "%.1f km/h"));
      setTextIfChanged(distanceValue, formatMetric(showStats ? stats.getFloat(prefix + "distance", 0) : 0, "%.2f km"));
      long duration = riding ? waitingToMove ? 0 : now - movingSince
          : showFinishedRide ? stats.getLong("last_duration", 0) : 0;
      setTextIfChanged(durationValue, formatDuration(duration));
      if (durationMinute >= 0 && riding && duration / 60000 != durationMinute) durationIcon.cue();
      durationMinute = duration / 60000;
      setTextIfChanged(dataSummaryTitle, !riding && showFinishedRide ? "Last ride" : "Current ride");
      liveStartIcon.setIconColor(riding ? MINT : MUTED);
      if (riding && !liveMarkerActive) liveStartIcon.cue();
      liveMarkerActive = riding;
      int confirmed = stats.getInt("buds_mode", 0);
      boolean connected = earbudsPresent && T200Controller.isConnected(MainActivity.this);
      updateModeButtons(connected ? confirmed : 0);
      boolean manual = stats.getBoolean("buds_manual_override", false);
      showAutoState(connected && !manual);
      updateBudsAvailability(connected, earbudsPresent);
      String device = earbudsPresent ? T200Controller.connectedAudioName(MainActivity.this) : "";
      if (!device.equals(seenEarbuds)) {
        earbudsIcon.setIconColor(earbudsPresent ? MINT : MUTED);
        earbudsIcon.cue();
        seenEarbuds = device;
      }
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

  private void updateBudsAvailability(boolean connected, boolean earbudsPresent) {
    boolean needsPermission = android.os.Build.VERSION.SDK_INT >= 31 &&
        checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED;
    budsPermission.setVisibility(needsPermission && earbudsPresent
        ? android.view.View.VISIBLE : android.view.View.GONE);
    mediaVolume.setAlpha(earbudsPresent ? 1f : 0.45f);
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
    new Thread(() -> {
      try {
        org.json.JSONArray saved = new org.json.JSONArray(data);
        for (int i = 0; i < saved.length(); i++) {
          org.json.JSONObject ride = saved.getJSONObject(i);
          org.json.JSONArray route = ride.optJSONArray("route");
          if (route != null && route.length() > 1) {
            preparedRoutes.put(ride.optLong("start"), new RideRouteView.Prepared(route));
          }
        }
      } catch (org.json.JSONException invalid) {
        android.util.Log.w("RideAssistant", "Could not prepare saved routes", invalid);
      }
    }, "saved-route-preparation").start();
    historyList.removeAllViews();
    try {
      org.json.JSONArray rides = new org.json.JSONArray(data);
      java.text.DateFormat date = new java.text.SimpleDateFormat("d MMM\nyyyy", java.util.Locale.getDefault());
      if (rides.length() == 0) historyList.addView(label("No rides yet", 14, MUTED, false));
      for (int i = rides.length() - 1; i >= 0; i--) {
        org.json.JSONObject ride = rides.getJSONObject(i);
        int number = i + 1;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(65));
        LinearLayout.LayoutParams rowLayout = new LinearLayout.LayoutParams(-1, -2);
        historyList.addView(row, rowLayout);
        TextView day = label(date.format(new java.util.Date(ride.optLong("start"))), 12, MUTED, false);
        row.addView(day, new LinearLayout.LayoutParams(dp(60), -2));
        row.addView(new View(this) {
          private final android.graphics.Paint paint = new android.graphics.Paint(3);
          @Override protected void onDraw(android.graphics.Canvas canvas) {
            float x = getWidth() / 2f, y = getHeight() / 2f;
            paint.setColor(LINE);
            paint.setStrokeWidth(dp(1));
            canvas.drawLine(x, 0, x, getHeight(), paint);
            paint.setColor(number == rides.length() ? MINT : MUTED);
            canvas.drawCircle(x, y, dp(4), paint);
          }
        }, new LinearLayout.LayoutParams(dp(22), -1));
        LinearLayout summary = new LinearLayout(this);
        summary.setOrientation(LinearLayout.VERTICAL);
        summary.setPadding(dp(5), 0, 0, 0);
        row.addView(summary, new LinearLayout.LayoutParams(0, -2, 1));
        summary.addView(label(rideTitle(number, ride), 15, INK, false));
        summary.addView(label(formatMetric((float) ride.optDouble("distance", 0), "%.2f km"),
            18, INK, true));
        AnimatedIcon details = new AnimatedIcon(this, IconConfig.RIDE_DETAILS, INK);
        details.setPadding(dp(11), dp(11), dp(11), dp(11));
        row.addView(details, new LinearLayout.LayoutParams(dp(48), dp(48)));
        details.action("View ride " + number + " details", v -> showTripDetails(ride, number));
        summary.setOnClickListener(v -> details.performClick());
        long identity = ride.optLong("start", number);
        row.setTag(identity);
        if (historyCount >= 0 && i >= historyCount) newHistoryRows.add(identity);
      }
      historyCount = rides.length();
      if (pages.getDisplayedChild() == 1) animateNewRides();
    } catch (org.json.JSONException error) {
      historyList.addView(label("Ride history is unavailable.", 14, MUTED, false));
    }
  }

  private void animateNewRides() {
    if (newHistoryRows.isEmpty()) return;
    for (int i = 0; i < historyList.getChildCount(); i++) {
      View row = historyList.getChildAt(i);
      if (!newHistoryRows.remove(row.getTag())) continue;
      if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
        row.setAlpha(0f);
        row.setTranslationY(dp(9));
        row.animate().alpha(1f).translationY(0).setDuration(220)
            .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
      }
    }
    newHistoryRows.clear();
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
    LinearLayout heading = new LinearLayout(this);
    heading.setGravity(Gravity.CENTER_VERTICAL);
    AnimatedIcon back = new AnimatedIcon(this, IconConfig.BACK, INK);
    back.setTag("ride_trip_back");
    back.setPadding(dp(9), dp(9), dp(9), dp(9));
    back.action("Back", v -> dialog.dismiss());
    back.setOnHoverListener((v, event) -> {
      if (event.getActionMasked() == android.view.MotionEvent.ACTION_HOVER_ENTER) back.cue();
      return false;
    });
    back.setOnTouchListener((v, event) -> {
      if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) back.cue();
      return false;
    });
    heading.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
    heading.addView(label("Ride " + trip, 26, INK, true));
    content.addView(heading);
    java.text.DateFormat date = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM);
    content.addView(label(date.format(new java.util.Date(ride.optLong("start"))), 15, INK, false));
    LinearLayout firstMetrics = new LinearLayout(this);
    compactMetric(firstMetrics, "Distance", formatMetric((float) ride.optDouble("distance", 0), "%.2f km"));
    compactMetric(firstMetrics, "Duration", formatDuration(ride.optLong("duration")));
    content.addView(firstMetrics);
    LinearLayout secondMetrics = new LinearLayout(this);
    compactMetric(secondMetrics, "Average", formatMetric((float) ride.optDouble("average", 0), "%.1f km/h"));
    compactMetric(secondMetrics, "Top", formatMetric((float) ride.optDouble("top", 0), "%.1f km/h"));
    content.addView(secondMetrics);
    divider(content, 9);

    LinearLayout routeHeading = new LinearLayout(this);
    routeHeading.setGravity(Gravity.CENTER_VERTICAL);
    AnimatedIcon gpsIcon = new AnimatedIcon(this, IconConfig.GPS, MINT);
    routeHeading.addView(gpsIcon, new LinearLayout.LayoutParams(dp(23), dp(25)));
    TextView routeTitle = label("GPS route", 18, INK, true);
    routeTitle.setPadding(dp(6), 0, 0, 0);
    routeHeading.addView(routeTitle, new LinearLayout.LayoutParams(0, -2, 1));
    TextView legend = label("Below average", 12, 0xffffbf59, false);
    legend.setVisibility(View.INVISIBLE);
    routeHeading.addView(legend);
    content.addView(routeHeading, new LinearLayout.LayoutParams(-1, dp(44)));
    FrameLayout map = new FrameLayout(this);
    map.setBackground(surface(PANEL, LINE));
    map.setClipToOutline(true);
    int mapHeight = Math.max(dp(280), Math.round(getResources().getDisplayMetrics().heightPixels * .43f));
    content.addView(map, new LinearLayout.LayoutParams(-1, mapHeight));
    TextView wait = label("", 14, MUTED, false);
    wait.setGravity(Gravity.CENTER);
    wait.setPadding(dp(12), 0, dp(12), 0);
    map.addView(wait, new FrameLayout.LayoutParams(-1, -1));
    TextView places = label("", 14, MUTED, false);
    places.setVisibility(View.GONE);
    if (points == null || points.length() < 2) {
      wait.setText("Too few saved GPS points to draw a route.");
    } else {
      Runnable loading = () -> {
        if (tripDialog != dialog || wait.getParent() != map) return;
        gpsIcon.setBusy(true);
        wait.setText("Loading route…");
      };
      summaryHandler.postDelayed(loading, 300);
      double average = ride.optDouble("average", 0);
      new Thread(() -> {
        RideRouteView.Prepared prepared = null;
        try {
          long routeId = ride.optLong("start");
          prepared = preparedRoutes.get(routeId);
          if (prepared == null) {
            prepared = new RideRouteView.Prepared(points);
            preparedRoutes.put(routeId, prepared);
          }
        } catch (org.json.JSONException invalid) {
          android.util.Log.w("RideAssistant", "Could not read saved route", invalid);
        }
        RideRouteView.Prepared result = prepared;
        summaryHandler.post(() -> {
          summaryHandler.removeCallbacks(loading);
          gpsIcon.setBusy(false);
          if (tripDialog != dialog) return;
          if (result == null) {
            wait.setText("The saved GPS route could not be read.");
            return;
          }
          map.removeView(wait);
          RideRouteView route = new RideRouteView(this, result, average);
          map.addView(route, new FrameLayout.LayoutParams(-1, -1));
          if (TripStreetMap.available(this)) {
            TripStreetMap streets = new TripStreetMap(this, result, average);
            map.addView(streets, new FrameLayout.LayoutParams(-1, -1));
            dialog.setOnDismissListener(unused -> {
              streets.onPause();
              streets.destroy();
              tripDialog = null;
            });
          }
          legend.setVisibility(View.VISIBLE);
          legend.setContentDescription("Amber means below average for " + formatDuration(route.belowAverageMillis()));
        });
        if (result != null) {
          int last = result.times.length - 1;
          String from = endpointAddress(result, 0);
          String to = result.lat[0] == result.lat[last] && result.lon[0] == result.lon[last]
              ? from : endpointAddress(result, last);
          summaryHandler.post(() -> {
            if (tripDialog != dialog) return;
            places.setText("From  " + from + "\nTo       " + to);
            places.setVisibility(View.VISIBLE);
          });
        }
      }, "ride-route-loader").start();
    }
    LinearLayout endpoints = new LinearLayout(this);
    endpoints.setPadding(0, dp(10), 0, 0);
    endpoint(endpoints, "Start", ride.optLong("start"), IconConfig.ROUTE_START, MINT, true);
    endpoint(endpoints, "End", ride.optLong("end"), IconConfig.ROUTE_END, AnimatedIcon.RED, true);
    content.addView(endpoints);
    content.addView(places);
    divider(content, 9);
    content.addView(FuelPanel.tripSummary(this, ride));
    dialog.show();
    dialog.getWindow().setLayout(-1, -1);
    dialog.getWindow().setNavigationBarColor(BACK);
    hideStatusBar(dialog.getWindow());
  }

  @SuppressWarnings("deprecation")
  private String endpointAddress(RideRouteView.Prepared track, int index) {
    double lat = track.lat[index] / 100000d;
    double lon = track.lon[index] / 100000d;
    if (android.location.Geocoder.isPresent()) {
      try {
        java.util.List<android.location.Address> addresses =
            new android.location.Geocoder(getApplicationContext()).getFromLocation(lat, lon, 1);
        if (addresses != null && !addresses.isEmpty()) {
          String line = addresses.get(0).getAddressLine(0);
          if (line != null && !line.trim().isEmpty()) return line;
        }
      } catch (java.io.IOException | IllegalArgumentException unavailable) {
        // A saved coordinate is still useful when the geocoder is unavailable.
      }
    }
    return String.format(java.util.Locale.US, "%.5f, %.5f", lat, lon);
  }

  private void compactMetric(LinearLayout row, String name, String reading) {
    LinearLayout cell = new LinearLayout(this);
    cell.setOrientation(LinearLayout.VERTICAL);
    cell.setPadding(dp(4), 0, dp(4), 0);
    row.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
    LinearLayout nameRow = new LinearLayout(this);
    if ("Duration".equals(name)) {
      AnimatedIcon clock = new AnimatedIcon(this, IconConfig.CLOCK, MUTED);
      nameRow.addView(clock, new LinearLayout.LayoutParams(dp(13), dp(16)));
    }
    nameRow.addView(label(name, 12, MUTED, false));
    cell.addView(nameRow);
    TextView value = label(reading, 17, INK, true);
    value.setSingleLine();
    value.setFontFeatureSettings("tnum");
    value.setAutoSizeTextTypeUniformWithConfiguration(11, 17, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    cell.addView(value, new LinearLayout.LayoutParams(-1, dp(31)));
  }

  private void endpoint(LinearLayout row, String label, long time, IconConfig type, int color, boolean titled) {
    LinearLayout item = new LinearLayout(this);
    item.setGravity(Gravity.CENTER_VERTICAL);
    row.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
    AnimatedIcon dot = new AnimatedIcon(this, type, color);
    item.addView(dot, new LinearLayout.LayoutParams(dp(21), dp(26)));
    LinearLayout text = new LinearLayout(this);
    text.setOrientation(LinearLayout.VERTICAL);
    text.setPadding(dp(5), 0, 0, 0);
    if (titled) text.addView(label(label, 13, MUTED, false));
    String stamp = android.text.format.DateFormat.format("h:mm a", time).toString();
    TextView value = label(stamp, 16, INK, true);
    value.setContentDescription(label + ", " + stamp);
    text.addView(value);
    item.addView(text);
  }

  private String formatMetric(float value, String format) {
    return String.format(java.util.Locale.getDefault(), format, value);
  }

  private String rideTitle(int number, org.json.JSONObject ride) {
    long start = ride.optLong("start");
    return "Ride " + number + (start > 0 ? " · "
        + android.text.format.DateFormat.format("h:mm a", start) : "");
  }

  private static int currentDialRange(android.content.SharedPreferences prefs, boolean adaptive) {
    if (!adaptive) return DialRange.HIGH;
    if (!prefs.contains("ride_started")) return DialRange.LOW;
    return prefs.getInt(DialRange.KEY, DialRange.LOW);
  }

  @Override protected void onStart() {
    super.onStart();
    android.content.SharedPreferences prefs = getSharedPreferences("ride_speed", MODE_PRIVATE);
    FuelTracking.restoreLegacyRefill(prefs);
    if (FuelTracking.needsRefill(prefs) &&
        (lowFuelWarning == null || !lowFuelWarning.isShowing())) {
      int range = (int) Math.floor(FuelTracking.remainingRange(prefs));
      lowFuelWarning = new ThemedSheet(this, "Refill petrol soon");
      lowFuelWarning.setAlertGlow();
      lowFuelWarning.message(range + " km remaining");
      lowFuelWarning.button("Log refill", true, () -> {
        lowFuelWarning.dismiss();
        fuelPanel.showRefill();
      });
      lowFuelWarning.button("Later", false, () -> lowFuelWarning.dismiss());
      lowFuelWarning.show();
    }
  }

  @Override protected void onResume() {
    super.onResume();
    requestHighRefreshRate(getWindow());
    android.content.SharedPreferences prefs = getSharedPreferences("ride_speed", MODE_PRIVATE);
    if (RideHistory.recoverInterruptedRide(prefs)) {
      FuelTracking.restoreLegacyRefill(prefs);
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
    if (request != OPEN_AUDIO || result != RESULT_OK || data == null || data.getData() == null
        || !T200Controller.hasHeadphoneOutput(this)) return;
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
    summaryHandler.removeCallbacks(returnToDial);
    dialFocusActive = false;
    dashboardTouched = false;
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
    gauge.setRange(getSharedPreferences("ride_speed", MODE_PRIVATE).getBoolean("adaptive_dial", true)
        ? DialRange.LOW : DialRange.HIGH);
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
    dashboardScroll = scroll;
    scroll.setOnScrollChangeListener((View.OnScrollChangeListener)
        (view, x, y, oldX, oldY) -> scheduleDialFocus(3000));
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
    LinearLayout rangeSwitch = new LinearLayout(this);
    rangeSwitch.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
    rangeLabel = label("Adaptive", 13, INK, false);
    rangeSwitch.addView(rangeLabel);
    dialScaleButton = new AnimatedIcon(this, IconConfig.ADAPTIVE, MINT);
    dialScaleButton.setPadding(dp(3), dp(4), dp(3), dp(4));
    rangeSwitch.addView(dialScaleButton, new LinearLayout.LayoutParams(dp(48), dp(48)));
    header.addView(rangeSwitch);
    dialScaleButton.action("Dial range", v -> {
      boolean adaptive = !ridePrefs.getBoolean("adaptive_dial", true);
      ridePrefs.edit().putBoolean("adaptive_dial", adaptive).apply();
      showDialMode(adaptive, true);
      gauge.setRange(currentDialRange(ridePrefs, adaptive));
    });
    rangeLabel.setOnClickListener(v -> dialScaleButton.performClick());
    showDialMode(ridePrefs.getBoolean("adaptive_dial", true), false);
    box.addView(header);

    gauge = new SpeedGauge(this, currentDialRange(ridePrefs, ridePrefs.getBoolean("adaptive_dial", true)));
    box.addView(gauge, new LinearLayout.LayoutParams(-1, dp(226)));
    LinearLayout clockRow = new LinearLayout(this);
    clockRow.setGravity(Gravity.CENTER_VERTICAL);
    clockIcon = new AnimatedIcon(this, IconConfig.CLOCK, INK);
    clockRow.addView(clockIcon, new LinearLayout.LayoutParams(dp(20), dp(26)));
    dashboardClock = label("", 16, INK, true);
    dashboardClock.setPadding(dp(4), 0, 0, 0);
    clockRow.addView(dashboardClock);
    savedStatus = label("", 11, MUTED, false);
    savedStatus.setMaxLines(2);
    savedStatus.setPadding(dp(6), 0, 0, 0);
    savedStatus.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
    clockRow.addView(savedStatus, new LinearLayout.LayoutParams(0, -2, 1));
    box.addView(clockRow, new LinearLayout.LayoutParams(-1, dp(34)));
    fuelPanel = new FuelPanel(this, ridePrefs, this::refillSaved);
    LinearLayout.LayoutParams fuelLayout = new LinearLayout.LayoutParams(-1, -2);
    fuelLayout.topMargin = dp(8);
    box.addView(fuelPanel, fuelLayout);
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
    boolean earbudsPresent = T200Controller.hasHeadphoneOutput(this);
    nowPlaying.setMusicEnabled(earbudsPresent);
    LinearLayout.LayoutParams musicLayout = new LinearLayout.LayoutParams(-1, -2);
    musicLayout.topMargin = dp(14);
    box.addView(nowPlaying, musicLayout);
    divider(box, 5);
    LinearLayout budsHeader = new LinearLayout(this);
    budsHeader.setGravity(Gravity.CENTER_VERTICAL);
    box.addView(budsHeader);
    earbudsIcon = new AnimatedIcon(this, IconConfig.EARBUDS, MUTED);
    budsHeader.addView(earbudsIcon, new LinearLayout.LayoutParams(dp(26), dp(30)));
    LinearLayout budsLabels = new LinearLayout(this);
    budsLabels.setOrientation(LinearLayout.VERTICAL);
    budsLabels.setPadding(dp(6), 0, 0, 0);
    budsHeader.addView(budsLabels, new LinearLayout.LayoutParams(0, -2, 1));
    budsState = label("", 15, INK, true);
    budsLabels.addView(budsState);
    mediaVolume = label("Media volume: 0%", 11, MUTED, false);
    budsLabels.addView(mediaVolume);
    autoButton = new GlassSwitch(this, "Auto on", "Auto off", "Earbud automation");
    boolean budsConnected = earbudsPresent && T200Controller.isConnected(this);
    autoButton.setSwitchOn(budsConnected && !ridePrefs.getBoolean("buds_manual_override", false), false);
    budsHeader.addView(autoButton, new LinearLayout.LayoutParams(dp(98), dp(48)));
    autoButton.setOnClickListener(v -> toggleAutomaticBuds());
    modePulse = label("", 13, MINT, true);
    modePulse.setVisibility(View.GONE);
    box.addView(modePulse);
    modes = new BudsModeSelector(this);
    box.addView(modes, new LinearLayout.LayoutParams(-1, dp(50)));
    addModeButton(modes, "ANC", 0x08);
    addModeButton(modes, "Normal", 0x01);
    addModeButton(modes, "Transparency", 0x02);
    budsPermission = control(box, "Allow Nearby devices", false, false);
    budsPermission.setOnClickListener(v -> requestPermissions(
        new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 5));
    updateBudsAvailability(budsConnected, earbudsPresent);
    status = label("", 14, MUTED, false);
    status.setPadding(0, dp(8), 0, 0);
    box.addView(status);
    showMessage(status, "");
    addRideDataTab(screen, b != null && b.getBoolean("ride_data_open"));
  }

  private void showDialMode(boolean adaptive, boolean animate) {
    dialScaleButton.setSelected(adaptive);
    dialScaleButton.setIconColor(adaptive ? MINT : MUTED);
    dialScaleButton.showState(adaptive, animate);
    rangeLabel.setText(adaptive ? "Adaptive" : "0–120");
    dialScaleButton.setContentDescription(adaptive ? "Adaptive dial on" : "Fixed dial, 0 to 120");
    dialScaleButton.setTooltipText("Switch dial range");
  }

  private static void setTextIfChanged(TextView view, String text) {
    if (!android.text.TextUtils.equals(view.getText(), text)) view.setText(text);
  }

  private void divider(LinearLayout parent, int top) {
    View rule = new View(this);
    rule.setBackgroundColor(LINE);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
    lp.topMargin = dp(top);
    lp.bottomMargin = dp(top);
    parent.addView(rule, lp);
  }

  private TextView readout(LinearLayout parent, String heading, int size, int color, boolean clock) {
    LinearLayout labels = new LinearLayout(this);
    labels.setOrientation(LinearLayout.VERTICAL);
    labels.setPadding(0, dp(6), 0, dp(6));
    parent.addView(labels, new LinearLayout.LayoutParams(-1, -2));
    if (clock) {
      LinearLayout headingRow = new LinearLayout(this);
      headingRow.setGravity(Gravity.CENTER_VERTICAL);
      durationIcon = new AnimatedIcon(this, IconConfig.CLOCK, MUTED);
      headingRow.addView(durationIcon, new LinearLayout.LayoutParams(dp(16), dp(18)));
      TextView name = label(heading, 13, MUTED, false);
      name.setPadding(dp(4), 0, 0, 0);
      headingRow.addView(name);
      labels.addView(headingRow);
    } else {
      labels.addView(label(heading, 13, MUTED, false));
    }
    TextView value = label("", size, color, true);
    value.setFontFeatureSettings("tnum");
    value.setSingleLine();
    value.setAutoSizeTextTypeUniformWithConfiguration(14, size, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    labels.addView(value, new LinearLayout.LayoutParams(-1, dp(size + 12)));
    return value;
  }

  private void addRideDataTab(LinearLayout screen, boolean dataOpen) {
    ScrollView data = new ScrollView(this);
    LinearLayout body = new LinearLayout(this);
    body.setOrientation(LinearLayout.VERTICAL);
    body.setPadding(dp(16), dp(14), dp(16), dp(18));
    data.addView(body);
    pages.addView(data, new FrameLayout.LayoutParams(-1, -1));
    body.addView(label("Ride Assistant", 26, INK, true));
    divider(body, 12);
    TextView title = label("Ride Data", 25, INK, true);
    if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
    body.addView(title);
    LinearLayout currentHeading = new LinearLayout(this);
    currentHeading.setGravity(Gravity.CENTER_VERTICAL);
    currentHeading.setPadding(0, dp(12), 0, 0);
    dataSummaryTitle = label("Current ride", 18, INK, true);
    currentHeading.addView(dataSummaryTitle);
    liveStartIcon = new AnimatedIcon(this, IconConfig.ROUTE_START, MUTED);
    LinearLayout.LayoutParams marker = new LinearLayout.LayoutParams(dp(19), dp(19));
    marker.leftMargin = dp(6);
    currentHeading.addView(liveStartIcon, marker);
    body.addView(currentHeading);
    LinearLayout readings = new LinearLayout(this);
    readings.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout distance = new LinearLayout(this);
    distance.setOrientation(LinearLayout.VERTICAL);
    readings.addView(distance, new LinearLayout.LayoutParams(0, -2, 1.06f));
    distanceValue = readout(distance, "Distance", 32, MINT, false);
    View separator = new View(this);
    separator.setBackgroundColor(LINE);
    readings.addView(separator, new LinearLayout.LayoutParams(dp(1), dp(174)));
    LinearLayout rest = new LinearLayout(this);
    rest.setOrientation(LinearLayout.VERTICAL);
    rest.setPadding(dp(12), 0, 0, 0);
    readings.addView(rest, new LinearLayout.LayoutParams(0, -2, 1));
    durationValue = readout(rest, "Duration", 22, INK, true);
    divider(rest, 0);
    averageValue = readout(rest, "Average speed", 22, INK, false);
    divider(rest, 0);
    topValue = readout(rest, "Top speed", 22, INK, false);
    body.addView(readings);
    divider(body, 10);
    TextView historyHeading = label("Ride history", 20, INK, true);
    if (android.os.Build.VERSION.SDK_INT >= 28) historyHeading.setAccessibilityHeading(true);
    body.addView(historyHeading);
    historyList = new LinearLayout(this);
    historyList.setOrientation(LinearLayout.VERTICAL);
    body.addView(historyList);

    FrameLayout bar = new FrameLayout(this);
    bar.setBackgroundColor(PANEL);
    RadioGroup tabs = new RadioGroup(this);
    tabs.setOrientation(LinearLayout.HORIZONTAL);
    rideTab = addTab(tabs, "Ride");
    RadioButton dataTab = addTab(tabs, "Ride Data");
    bar.addView(tabs, new FrameLayout.LayoutParams(-1, -2));
    LinearLayout icons = new LinearLayout(this);
    icons.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    rideIcon = new AnimatedIcon(this, IconConfig.SPEEDOMETER, MINT);
    rideDataIcon = new AnimatedIcon(this, IconConfig.RIDE_DATA, MUTED);
    icons.addView(rideIcon, new LinearLayout.LayoutParams(0, dp(22), 1));
    icons.addView(rideDataIcon, new LinearLayout.LayoutParams(0, dp(22), 1));
    FrameLayout.LayoutParams iconLayout = new FrameLayout.LayoutParams(-1, dp(22), Gravity.TOP);
    iconLayout.topMargin = dp(7);
    bar.addView(icons, iconLayout);
    tabs.setOnCheckedChangeListener((group, selected) -> showTab(selected == dataTab.getId()));
    tabs.check(dataOpen ? dataTab.getId() : rideTab.getId());
    screen.addView(bar, new LinearLayout.LayoutParams(-1, -2));
  }

  private RadioButton addTab(RadioGroup tabs, String title) {
    RadioButton tab = new RadioButton(this);
    tab.setId(View.generateViewId());
    tab.setButtonDrawable((android.graphics.drawable.Drawable) null);
    tab.setText(title);
    tab.setTextSize(15);
    tab.setGravity(Gravity.CENTER);
    tab.setPadding(0, dp(21), 0, 0);
    tab.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
    int[] checked = {android.R.attr.state_checked};
    tab.setTextColor(new ColorStateList(new int[][]{checked, new int[0]}, new int[]{MINT, MUTED}));
    android.graphics.drawable.StateListDrawable track = new android.graphics.drawable.StateListDrawable();
    android.graphics.drawable.GradientDrawable underline = new android.graphics.drawable.GradientDrawable();
    underline.setColor(MINT);
    underline.setCornerRadius(dp(2));
    android.graphics.drawable.LayerDrawable active = new android.graphics.drawable.LayerDrawable(
        new android.graphics.drawable.Drawable[]{new android.graphics.drawable.ColorDrawable(0xff152728), underline});
    active.setLayerSize(1, dp(72), dp(2));
    active.setLayerGravity(1, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
    track.addState(new int[]{android.R.attr.state_focused}, surface(0xff1c3539, MINT));
    track.addState(checked, active);
    track.addState(new int[0], new android.graphics.drawable.ColorDrawable(PANEL));
    tab.setBackground(new android.graphics.drawable.RippleDrawable(
        ColorStateList.valueOf(0x3359f5cf), track, null));
    RadioGroup.LayoutParams layout = new RadioGroup.LayoutParams(0, dp(56), 1);
    layout.setMargins(dp(4), 0, dp(4), 0);
    tabs.addView(tab, layout);
    return tab;
  }

  private void showTab(boolean navigation) {
    int page = navigation ? 1 : 0;
    boolean changed = pages.getDisplayedChild() != page;
    pages.setDisplayedChild(page);
    rideIcon.setIconColor(navigation ? MUTED : MINT);
    rideDataIcon.setIconColor(navigation ? MINT : MUTED);
    if (changed && navigation) {
      rideDataIcon.post(rideDataIcon::cue);
      animateNewRides();
      if (riding) liveStartIcon.post(liveStartIcon::cue);
    }
    scheduleDialFocus(3000);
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
    state.putBoolean("ride_data_open", pages.getDisplayedChild() == 1);
  }

  @Override public void onBackPressed() {
    if (pages.getDisplayedChild() == 1) rideTab.setChecked(true);
    else super.onBackPressed();
  }

  private void hideStatusBar(android.view.Window window) {
    window.addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
    if (android.os.Build.VERSION.SDK_INT >= 30 && window.getInsetsController() != null) {
      window.getInsetsController().hide(android.view.WindowInsets.Type.statusBars());
    }
  }

}
