package com.example.rideassistant;

import android.Manifest; import android.app.Activity; import android.content.Intent; import android.content.pm.PackageManager; import android.os.Bundle; import android.widget.*; import android.view.ViewGroup;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

public class MainActivity extends Activity {
  private static final int OPEN_AUDIO = 8;
  private int BACK = 0xff0b1515, PANEL = 0xff112022, MINT = 0xff31ead2,
      INK = 0xfff3f7f5, MUTED = 0xffadbdba, LINE = 0xff335454;
  private RideTools rideTools;
  private RideSettings rideSettings;
  private NavigationPage navigationPage;
  private RadioButton navigationTab;
  private RadioButton toolsTab;
  private RideReadouts readouts;
  private TextView topValue, distanceValue, averageValue, durationValue;
  private RideDial gauge;
  private RideSlider rideButton;
  private AnimatedIcon dialScaleButton, rideIcon, rideDataIcon, durationIcon, earbudsIcon, liveStartIcon;
  private TextView rangeLabel, dataSummaryTitle;
  private String seenEarbuds = "";
  private long durationMinute = -1;
  private int lastIconSpeed = -1, historyCount = -1;
  private boolean liveMarkerActive;
  private final java.util.HashSet<Long> newHistoryRows = new java.util.HashSet<>();
  private android.app.Dialog tripDialog;

  private NowPlayingCard nowPlaying;
  private RideSetup setup;
  private ThemedSheet accuracyWarning;
  private ThemedSheet lowFuelWarning;
  private FuelPanel fuelPanel;
  private boolean riding;
  private TextView budsState, mediaVolume;
  private LinearLayout historyList;
  private FrameLayout reactDataHost;
  private RadioButton settingsTab;
  private com.facebook.react.ReactRootView reactData;
  private java.util.ArrayList<Bundle> reactRides = new java.util.ArrayList<>();
  private boolean reactHistoryError;
  private Bundle lastDataSnapshot;
  private android.media.AudioManager audio;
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
  private boolean dialFocusActive, dashboardTouched, tutorialActive;
  private ViewAnimator pages;
  private LinearLayout chromeScreen, chromeSidebar, chromeTopBar, chromeLandscapeWrap;
  private FrameLayout chromeBar;
  private AnimatedIcon[] chromeSideIcons;
  private boolean chromeChanges, chromeLandscape;
  private int chromeInsetTop, chromeInsetBottom, chromeInsetLeft, chromeInsetRight;
  private final Runnable returnToDial = () -> {
    if (dialFocusActive && !dashboardTouched && !tutorialActive && hasWindowFocus()
        && pages.getDisplayedChild() == 0 && dashboardScroll.getScrollY() > 0) {
      dashboardScroll.smoothScrollTo(0, 0);
    }
  };

  private LinearLayout dashboardBox;
  private android.animation.ObjectAnimator tutorialAnimator;

  /** Gives the dashboard room to scroll any part above the tutorial card, and holds it there. */
  void tutorialMode(boolean on) {
    tutorialActive = on;
    summaryHandler.removeCallbacks(returnToDial);
    if (dashboardBox == null) return;
    if (tutorialAnimator != null) tutorialAnimator.cancel();
    dashboardBox.setPadding(dp(16), dp(16), dp(16), dp(on ? 378 : 18));
    // After the padding change has been laid out, or the scroll is lost.
    if (!on) dashboardScroll.post(() -> dashboardScroll.smoothScrollTo(0, 0));
  }

  /** Scrolls by up to deltaDp and returns how far it will really go, so the highlight can aim there. */
  double tutorialScroll(double deltaDp, int milliseconds) {
    if (tutorialAnimator != null) tutorialAnimator.cancel();
    if (dashboardScroll == null || dashboardBox == null) return 0;
    float density = getResources().getDisplayMetrics().density;
    int from = dashboardScroll.getScrollY();
    int most = Math.max(0, dashboardBox.getHeight() - dashboardScroll.getHeight());
    int to = (int) Math.max(0, Math.min(most, Math.round(from + deltaDp * density)));
    if (to != from) {
      tutorialAnimator = android.animation.ObjectAnimator.ofInt(dashboardScroll, "scrollY", from, to);
      tutorialAnimator.setDuration(milliseconds);
      tutorialAnimator.setInterpolator(new android.view.animation.PathInterpolator(0.65f, 0f, 0.35f, 1f));
      tutorialAnimator.start();
    }
    return (to - from) / density;
  }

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
  TextView status;
  private long lastRideAction = -10_000;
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
      long refreshStarted = android.os.SystemClock.elapsedRealtime();
      nowPlaying.refreshLocalSession();
      android.content.SharedPreferences stats = SecurePrefs.ride(MainActivity.this);
      long now = android.os.SystemClock.elapsedRealtime();
      long started = stats.getLong("ride_started", -1);
      riding = started >= 0 && started <= now;
      String history = RideStore.read(stats);
      if (!riding && historyBeforeEnd != null) {
        showFinishedRide = !historyBeforeEnd.equals(history);
        historyBeforeEnd = null;
        if (showFinishedRide) openLatestTrip(history);
      }
      long fix = stats.getLong("live_fix", -1);
      boolean fresh = riding && fix >= started && now - fix <= 3000;
      boolean hasReading = riding && fix >= started;
      float liveSpeed = hasReading ? stats.getFloat("live_speed", 0) : 0;
      // A reading older than three seconds is cleared, never held.
      gauge.setSpeed(fresh ? liveSpeed : 0, fresh ? fix : -1);
      gauge.setGps(GpsStatus.label(riding, hasReading, hasReading ? now - fix : 0,
          stats.getFloat("live_accuracy", -1)));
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
          RideClock.now()).toString();
      boolean earbudsPresent = BudsManager.hasHeadphoneOutput(MainActivity.this);
      nowPlaying.setMusicEnabled(earbudsPresent);
      nowPlaying.setResumeCountdown(riding ? stats.getLong(RideAudio.RESUME_UNTIL, 0) - now : 0);
      rideButton.setRiding(riding);
      String prefix = riding ? "live_" : "last_";
      boolean showStats = riding || showFinishedRide;
      long movingSince = stats.getLong("ride_moving_since", -1);
      boolean waitingToMove = riding && movingSince < started;
      String rideStatus = riding && !fresh ? hasReading ? "GPS signal lost" : "Waiting for GPS"
          : waitingToMove ? "Waiting to move" : showFinishedRide && !riding ? "Last ride" : "";
      setTextIfChanged(topValue, formatMetric(showStats ? stats.getFloat(prefix + "top", 0) : 0, "%.1f km/h"));
      setTextIfChanged(averageValue, formatMetric(showStats ? stats.getFloat(prefix + "average", 0) : 0, "%.1f km/h"));
      double tripKm = showStats ? stats.getFloat(prefix + "distance", 0) : 0;
      updateTripCounter(tripKm, riding);
      String tripDistance = String.format(java.util.Locale.getDefault(), "%,.2f", tripKm);
      boolean animateReadouts = riding && pages.getDisplayedChild() == 0;
      if (gauge.includesReadouts()) {
        gauge.setReadouts(clock, rideStatus, tripDistance, topValue.getText().toString(), animateReadouts);
      } else {
        readouts.update(clock, rideStatus, tripDistance, topValue.getText().toString(), animateReadouts);
      }
      long duration = riding ? waitingToMove ? 0 : RideHistory.duration(stats, movingSince, now)
          : showFinishedRide ? stats.getLong("last_duration", 0) : 0;
      setTextIfChanged(durationValue, formatDuration(duration));
      if (durationMinute >= 0 && riding && duration / 60000 != durationMinute) durationIcon.cue();
      durationMinute = duration / 60000;
      setTextIfChanged(dataSummaryTitle, !riding && showFinishedRide ? "Last ride" : "Current ride");
      liveStartIcon.setIconColor(riding ? MINT : MUTED);
      if (riding && !liveMarkerActive) liveStartIcon.cue();
      liveMarkerActive = riding;
      mediaVolume.setAlpha(earbudsPresent ? 1f : 0.45f);
      String device = earbudsPresent ? BudsManager.connectedAudioName(MainActivity.this) : "";
      if (!device.equals(seenEarbuds)) {
        earbudsIcon.setIconColor(earbudsPresent ? MINT : MUTED);
        earbudsIcon.cue();
        seenEarbuds = device;
      }
      showMessage(budsState, device.isEmpty() ? "No earbuds connected" : device);
      int stream = android.media.AudioManager.STREAM_MUSIC;
      int maxVolume = audio.getStreamMaxVolume(stream);
      int percent = maxVolume > 0 ? Math.round(100f * audio.getStreamVolume(stream) / maxVolume) : 0;
      mediaVolume.setText("Media volume: " + percent + "%");
      fuelPanel.refresh();
      if (gauge.includesReadouts()) {
        gauge.setControls(riding, stats.getBoolean(MileageTest.ACTIVE, false), fuelPanel.reactState());
        Bundle buds = new Bundle();
        buds.putString("device", device);
        buds.putInt("volume", percent);
        Bundle music = nowPlaying.reactState();
        gauge.setMedia(music, buds);
        int panelHeight = (earbudsPresent ? 928 : 668)
            + (earbudsPresent && music.getBoolean("accessNeeded") ? 48 : 0);
        int panelPx = dp(panelHeight);
        // The test build fits the portrait panel to the visible screen instead of scrolling.
        if (RideReact.REACT_UI && dashboardScroll.getHeight() > 0) {
          panelPx = Math.max(dp(480), dashboardScroll.getHeight() - dp(16 + 18));
        }
        ViewGroup.LayoutParams panelLayout = gauge.getLayoutParams();
        if (!chromeLandscape && panelLayout.height != panelPx) {
          panelLayout.height = panelPx;
          gauge.setLayoutParams(panelLayout);
        }
      }
      updateHistory(history);
      if (pages.getDisplayedChild() == 1) publishRideData();
      long refreshDuration = android.os.SystemClock.elapsedRealtime() - refreshStarted;
      if (refreshDuration > 250 && getPackageName().endsWith(".rntest")) {
        android.util.Log.i("RideStartup", "refresh_slow_ms=" + refreshDuration);
      }
      summaryHandler.postDelayed(this, 500);
    }
  };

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
    if (reactDataHost != null) {
      java.util.ArrayList<Bundle> rows = new java.util.ArrayList<>();
      reactHistoryError = false;
      try {
        org.json.JSONArray rides = new org.json.JSONArray(data);
        java.text.DateFormat date = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM);
        for (int i = rides.length() - 1; i >= 0; i--) {
          org.json.JSONObject ride = rides.getJSONObject(i);
          Bundle row = new Bundle();
          row.putString("id", (i + 1) + ":" + ride.optLong("start"));
          row.putString("title", rideTitle(i + 1, ride));
          row.putString("date", date.format(new java.util.Date(ride.optLong("start"))));
          row.putString("distance", distanceReading(ride.optDouble("distance", 0)));
          row.putString("duration", formatDuration(ride.optLong("duration")));
          row.putString("average", formatMetric((float) ride.optDouble("average", 0), "%.1f km/h"));
          row.putString("highest", formatMetric((float) ride.optDouble("top", 0), "%.1f km/h"));
          row.putString("fuel", String.format(java.util.Locale.getDefault(), "%.2f L", ride.optDouble("fuel_l", 0)));
          row.putString("cost", String.format(java.util.Locale.getDefault(), "₹%.2f", ride.optDouble("fuel_cost", 0)));
          rows.add(row);
        }
      } catch (org.json.JSONException invalid) {
        rows.clear();
        reactHistoryError = true;
      }
      reactRides = rows;
      return;
    }
    historyList.removeAllViews();
    try {
      org.json.JSONArray rides = new org.json.JSONArray(data);
      java.text.DateFormat date = new java.text.SimpleDateFormat("d MMM\nyyyy", java.util.Locale.getDefault());
      double totalKm = totalRecordedKm(rides);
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
        details.action("View ride " + number + " details", v -> showTripDetails(ride, number, totalKm));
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

  private void publishRideData() {
    if (reactDataHost == null) return;
    Bundle state = new Bundle();
    state.putString("heading", dataSummaryTitle.getText().toString());
    state.putString("distance", distanceValue.getText().toString());
    state.putString("duration", durationValue.getText().toString());
    state.putString("average", averageValue.getText().toString());
    state.putString("highest", topValue.getText().toString());
    state.putParcelableArrayList("rides", reactRides);
    state.putBoolean("historyError", reactHistoryError);
    state.putBoolean("light", RideTheme.light(this));
    try {
      org.json.JSONArray all = new org.json.JSONArray(RideStore.read(
          SecurePrefs.ride(this)));
      state.putString("total", distanceReading(totalRecordedKm(all)));
      state.putInt("trips", all.length());
    } catch (org.json.JSONException invalid) {
      state.putString("total", "—");
      state.putInt("trips", 0);
    }
    if (lastDataSnapshot != null && state.keySet().stream().allMatch(key ->
        java.util.Objects.equals(state.get(key), lastDataSnapshot.get(key)))) return;
    Bundle props = new Bundle();
    props.putParcelableArrayList("rides", reactRides);
    props.putBoolean("historyError", reactHistoryError);
    props.putBoolean("light", state.getBoolean("light"));
    props.putBundle("metrics", stateMetrics(state));
    if (reactData == null) {
      reactData = RideReact.of(this).mount("RideData", props);
      if (reactData == null) return;
      reactDataHost.addView(reactData, new FrameLayout.LayoutParams(-1, -1));
    } else {
      reactData.setAppProperties(props);
    }
    lastDataSnapshot = state;
  }

  private static Bundle stateMetrics(Bundle state) {
    Bundle metrics = new Bundle(state);
    metrics.remove("rides");
    metrics.remove("historyError");
    metrics.remove("light");
    return metrics;
  }

  private void openReactRide(String id) {
    try {
      int separator = id.indexOf(':');
      if (separator < 1) return;
      int number = Integer.parseInt(id.substring(0, separator));
      org.json.JSONArray rides = new org.json.JSONArray(RideStore.read(
          SecurePrefs.ride(this)));
      org.json.JSONObject ride = rides.optJSONObject(number - 1);
      if (ride != null && id.equals(number + ":" + ride.optLong("start"))) {
        showTripDetails(ride, number, totalRecordedKm(rides));
      }
    } catch (org.json.JSONException | NumberFormatException invalid) {
      android.util.Log.w("RideAssistant", "Could not open saved ride details", invalid);
    }
  }

  private void openLatestTrip(String history) {
    try {
      org.json.JSONArray rides = new org.json.JSONArray(history);
      if (rides.length() > 0) showTripDetails(rides.getJSONObject(rides.length() - 1), rides.length(), totalRecordedKm(rides));
    } catch (org.json.JSONException error) {
      showMessage(status, "The ride summary could not be read.");
    }
  }


  private static String distanceReading(double km) {
    return String.format(java.util.Locale.getDefault(), "%,.2f km", km);
  }

  private static double totalRecordedKm(org.json.JSONArray rides) {
    double total = 0;
    for (int i = 0; i < rides.length(); i++) {
      org.json.JSONObject ride = rides.optJSONObject(i);
      if (ride != null) total += Math.max(0, ride.optDouble("distance", 0));
    }
    return total;
  }

  private void mileageCommand(String command) {
    android.content.SharedPreferences prefs = SecurePrefs.ride(this);
    if ("ride".equals(command)) {
      if (rideTab != null) rideTab.setChecked(true);
      return;
    }
    boolean active = prefs.getBoolean(MileageTest.ACTIVE, false);
    double capacity = prefs.getFloat(FuelTracking.CAPACITY, 0);
    String error = null;
    if ("cancel".equals(command)) MileageTest.cancel(prefs);
    else if (prefs.contains("ride_started")) error = "End the current ride first.";
    else if (command.startsWith("start:") && !active) {
      String[] parts = command.split(":", 3);
      boolean measured = parts.length > 2 && "measured".equals(parts[1]);
      double litres = measured ? MileageCalc.litres(parts[2]) : 0;
      if (measured) error = MileageCalc.tankProblem(litres, capacity);
      if (error == null) MileageTest.start(prefs, parts[1], litres);
    } else if (command.startsWith("finish:") && active) {
      error = MileageTest.finish(prefs, command.substring("finish:".length()), capacity);
    }
    RideSettings.mileageError = error == null ? "" : error;
    if (rideSettings != null) rideSettings.applyTheme(this);
  }

  private void updateTripCounter(double km, boolean riding) {
    String reading = distanceReading(km);
    if (reading.contentEquals(distanceValue.getText())) return;
    distanceValue.animate().cancel();
    distanceValue.setTranslationY(0);
    distanceValue.setText(reading);
    if (riding && km > 0 && pages.getDisplayedChild() == 1
        && android.animation.ValueAnimator.areAnimatorsEnabled()) {
      distanceValue.setTranslationY(dp(3));
      distanceValue.animate().translationY(0).setDuration(140)
          .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }
  }

  private void showTripDetails(org.json.JSONObject ride, int trip, double totalKm) {
    if (ride == null || tripDialog != null) return;
    org.json.JSONArray points = ride.optJSONArray("route");
    android.app.Dialog dialog = new android.app.Dialog(this,
        android.R.style.Theme_Material_NoActionBar);
    tripDialog = dialog;
    java.util.ArrayList<com.facebook.react.ReactRootView> detailRoots = new java.util.ArrayList<>();
    TripStreetMap[] activeStreetMap = new TripStreetMap[1];
    dialog.setOnDismissListener(unused -> {
      for (com.facebook.react.ReactRootView root : detailRoots) root.unmountReactApplication();
      if (activeStreetMap[0] != null) {
        activeStreetMap[0].onPause();
        activeStreetMap[0].destroy();
      }
      tripDialog = null;
      detailThemed.clear();
    });
    ScrollView scroll = new ScrollView(this);
    scroll.setBackgroundColor(BACK);
    detailThemed.add(() -> {
      scroll.setBackgroundColor(BACK);
      dialog.getWindow().setNavigationBarColor(BACK);
    });
    LinearLayout content = new LinearLayout(this);
    content.setOrientation(LinearLayout.VERTICAL);
    content.setPadding(dp(16), dp(20), dp(16), dp(20));
    scroll.addView(content);
    dialog.setContentView(scroll);
    if (reactDataHost != null) {
      Bundle props = new Bundle();
      props.putString("title", "Ride " + trip);
      props.putString("date", java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM)
          .format(new java.util.Date(ride.optLong("start"))));
      props.putString("distance", distanceReading(ride.optDouble("distance", 0)));
      props.putString("duration", formatDuration(ride.optLong("duration")));
      props.putString("average", formatMetric((float) ride.optDouble("average", 0), "%.1f km/h"));
      props.putString("highest", formatMetric((float) ride.optDouble("top", 0), "%.1f km/h"));
      props.putString("total", distanceReading(totalKm));
      addReactDetail(content, detailRoots, "RideDetailHeader", props, 246);
    }
    if (detailRoots.isEmpty()) {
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
    compactMetric(firstMetrics, "Trip distance", distanceReading(ride.optDouble("distance", 0)));
    compactMetric(firstMetrics, "Duration", formatDuration(ride.optLong("duration")));
    content.addView(firstMetrics);
    LinearLayout secondMetrics = new LinearLayout(this);
    compactMetric(secondMetrics, "Average", formatMetric((float) ride.optDouble("average", 0), "%.1f km/h"));
    compactMetric(secondMetrics, "Highest speed", formatMetric((float) ride.optDouble("top", 0), "%.1f km/h"));
    content.addView(secondMetrics);
    LinearLayout allRides = new LinearLayout(this);
    compactMetric(allRides, "Total recorded distance · all saved rides", distanceReading(totalKm));
    content.addView(allRides);
    }
    divider(content, 9);

    LinearLayout routeHeading = new LinearLayout(this);
    routeHeading.setGravity(Gravity.CENTER_VERTICAL);
    AnimatedIcon gpsIcon = new AnimatedIcon(this, IconConfig.GPS, MINT);
    routeHeading.addView(gpsIcon, new LinearLayout.LayoutParams(dp(23), dp(25)));
    TextView routeTitle = label("GPS route", 18, INK, true);
    routeTitle.setPadding(dp(6), 0, 0, 0);
    routeHeading.addView(routeTitle, new LinearLayout.LayoutParams(0, -2, 1));
    TextView legend = label("Below average", 12, RideTheme.color(this, "warn"), false);
    legend.setVisibility(View.INVISIBLE);
    routeHeading.addView(legend);
    content.addView(routeHeading, new LinearLayout.LayoutParams(-1, dp(44)));
    FrameLayout map = new FrameLayout(this);
    map.setBackground(surface(PANEL, LINE));
    detailThemed.add(() -> {
      gpsIcon.setIconColor(MINT);
      routeTitle.setTextColor(INK);
      legend.setTextColor(RideTheme.color(this, "warn"));
      map.setBackground(surface(PANEL, LINE));
      for (int i = 0; i < map.getChildCount(); i++) {
        View child = map.getChildAt(i);
        if (child instanceof TripStreetMap) ((TripStreetMap) child).applyTheme();
        else child.invalidate();
      }
    });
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
            activeStreetMap[0] = streets;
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
    boolean reactFooter = false;
    if (!detailRoots.isEmpty()) {
      Bundle props = new Bundle();
      props.putString("start", android.text.format.DateFormat.format("h:mm a", ride.optLong("start")).toString());
      props.putString("end", android.text.format.DateFormat.format("h:mm a", ride.optLong("end")).toString());
      double litres = ride.optDouble("fuel_l", 0);
      double km = ride.optDouble("distance", 0);
      boolean fuelAvailable = ride.has("fuel_l");
      props.putString("fuel", fuelAvailable ? String.format(java.util.Locale.getDefault(), "%.2f L", litres) : "Unavailable");
      if (fuelAvailable) {
        props.putString("mileage", litres > 0 && km > 0
            ? String.format(java.util.Locale.getDefault(), "%.1f km/L", km / litres) : "—");
        props.putString("cost", String.format(java.util.Locale.getDefault(), "₹%.2f", ride.optDouble("fuel_cost", 0)));
      }
      reactFooter = addReactDetail(content, detailRoots, "RideDetailFooter", props, fuelAvailable ? 170 : 115);
    }
    if (!reactFooter) {
    LinearLayout endpoints = new LinearLayout(this);
    endpoints.setPadding(0, dp(10), 0, 0);
    endpoint(endpoints, "Start", ride.optLong("start"), IconConfig.ROUTE_START, MINT, true);
    endpoint(endpoints, "End", ride.optLong("end"), IconConfig.ROUTE_END, AnimatedIcon.RED, true);
    content.addView(endpoints);
    }
    content.addView(places);
    if (!reactFooter) {
      divider(content, 9);
      content.addView(FuelPanel.tripSummary(this, ride));
    }
    dialog.show();
    dialog.getWindow().setLayout(-1, -1);
    dialog.getWindow().setNavigationBarColor(BACK);
    hideStatusBar(dialog.getWindow());
  }

  private boolean addReactDetail(LinearLayout content, java.util.List<com.facebook.react.ReactRootView> roots,
      String component, Bundle props, int height) {
    com.facebook.react.ReactRootView root = RideReact.of(this).mount(component, props);
    if (root == null) return false;
    roots.add(root);
    float fontScale = Math.max(1f, getResources().getConfiguration().fontScale);
    content.addView(root, new LinearLayout.LayoutParams(-1, dp(Math.round(height * fontScale))));
    return true;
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
    if (!SecurityGate.allowed(this)) return;
    android.content.SharedPreferences prefs = SecurePrefs.ride(this);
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
    SecurityGate.attach(this);
    if (!SecurityGate.allowed(this)) { SecurityGate.attach(this); return; }
    long resumeStarted = android.os.SystemClock.elapsedRealtime();
    RideReact.of(this).resume();
    if (rideTools != null) rideTools.setActive(pages.getDisplayedChild() == 2);
    if (navigationPage != null) navigationPage.setActive(pages.getDisplayedChild() == 3);
    requestHighRefreshRate(getWindow());
    android.content.SharedPreferences prefs = SecurePrefs.ride(this);
    if (RideHistory.recoverInterruptedRide(prefs)) {
      FuelTracking.restoreLegacyRefill(prefs);
      showFinishedRide = true;
      showMessage(status, "Recovered the last saved ride.");
    }
    prefs.registerOnSharedPreferenceChangeListener(gpsUpdates);
    summaryHandler.post(refreshSpeed);
    nowPlaying.start();
    if (getPackageName().endsWith(".rntest")) {
      android.util.Log.i("RideStartup", "media_start_ms="
          + (android.os.SystemClock.elapsedRealtime() - resumeStarted));
    }
    setup.offerFirstRun();
    setup.refresh();
    FuelTracking.checkReminder(this, prefs);
    if (getPackageName().endsWith(".rntest")) {
      android.util.Log.i("RideStartup", "resume_end_ms="
          + (android.os.SystemClock.elapsedRealtime() - resumeStarted));
    }
  }

  private void refillSaved() {
    android.content.SharedPreferences prefs = SecurePrefs.ride(this);
    if (!prefs.contains(FuelTracking.REMAINING) || !requestNotificationsIfNeeded(prefs)) {
      FuelTracking.checkReminder(this, prefs);
    }
  }

  void refreshReactFuel() {
    if (fuelPanel != null) {
      fuelPanel.refresh();
      if (gauge != null && gauge.includesReadouts()) {
        android.content.SharedPreferences prefs = SecurePrefs.ride(this);
        gauge.setControls(riding, prefs.getBoolean(MileageTest.ACTIVE, false), fuelPanel.reactState());
      }
    }
    refillSaved();
  }

  boolean isSetupShowing() { return setup != null && setup.isShowing(); }

  private void replayTutorial() {
    getSharedPreferences("ride_onboarding", MODE_PRIVATE).edit().putBoolean("tutorial_seen", false).apply();
    rideTab.setChecked(true);
  }

  boolean deleteAllRideData() {
    if (riding) return false;
    android.content.SharedPreferences prefs = SecurePrefs.ride(this);
    android.content.SharedPreferences.Editor edit = prefs.edit();
    RideStore.clear(prefs, edit);
    FuelTracking.clearRideLedger(edit);
    if (!edit.commit()) return false;
    preparedRoutes.clear();
    updateHistory("[]");
    publishRideData();
    if (fuelPanel != null) fuelPanel.refresh();
    return true;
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
      FuelTracking.checkReminder(this, SecurePrefs.ride(this));
    }
  }

  private void openLocalAudio() {
    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
        .setType("audio/*"), OPEN_AUDIO);
  }

  @Override protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request != OPEN_AUDIO || result != RESULT_OK || data == null || data.getData() == null
        || !BudsManager.hasHeadphoneOutput(this)) return;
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
    SecurityGate.detach(this);
    if (!SecurityGate.allowed(this)) { super.onPause(); return; }
    RideReact.of(this).pause();
    if (rideTools != null) rideTools.setActive(false);
    if (navigationPage != null) navigationPage.setActive(false);
    summaryHandler.removeCallbacks(returnToDial);
    dialFocusActive = false;
    dashboardTouched = false;
    SecurePrefs.ride(this).unregisterOnSharedPreferenceChangeListener(gpsUpdates);
    summaryHandler.removeCallbacks(refreshSpeed);
    nowPlaying.stop();
    super.onPause();
  }

  @Override protected void onStop() {
    showFinishedRide = false;
    historyBeforeEnd = null;
    super.onStop();
  }

  @Override protected void onDestroy() {
    if (!SecurityGate.allowed(this)) {
      SecurityGate.detach(this);
      super.onDestroy();
      return;
    }
    SecurityGate.detach(this);
    if (android.os.Build.VERSION.SDK_INT >= 33 && navigationBack != null) {
      getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(navigationBack);
    }
    if (tripDialog != null) tripDialog.dismiss();
    if (accuracyWarning != null) accuracyWarning.dismiss();
    setup.close();
    nowPlaying.close();
    if (navigationPage != null) navigationPage.dispose();
    if (readouts != null) readouts.close();
    if (gauge != null) gauge.close();
    if (reactData != null) reactData.unmountReactApplication();
    RideReact.of(this).destroy();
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
    gauge.setRange(SecurePrefs.ride(this).getBoolean("adaptive_dial", true)
        ? DialRange.LOW : DialRange.HIGH);
    gauge.sweep();
    requestNotificationsIfNeeded(SecurePrefs.ride(this));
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
    SecurityGate.attach(this);
    if (!SecurityGate.allowed(this)) return;
    RideTheme.applyNightMode(this);
    shownLight = RideTheme.light(this);
    BACK = RideTheme.back(this);
    PANEL = RideTheme.panel(this);
    MINT = RideTheme.accent(this);
    INK = RideTheme.ink(this);
    MUTED = RideTheme.muted(this);
    LINE = RideTheme.line(this);
    setup = new RideSetup(this);
    audio = getSystemService(android.media.AudioManager.class);
    getWindow().setNavigationBarColor(RideTheme.back(this));
    LinearLayout screen = new LinearLayout(this);
    screen.setOrientation(LinearLayout.VERTICAL);
    screen.setBackgroundColor(RideTheme.back(this));
    pages = new ViewAnimator(this);
    // Starting directly in landscape (cold launch, or recreated by a theme change while
    // rotated): the React Native dial/screens must never get their first measure pass at the
    // full device width and then jump into the narrower sidebar-inset width a moment later.
    // Leave `pages` unattached here; applyChrome() below attaches it to its real, final-width
    // container once, before anything inside it (the RN root view included) is ever measured.
    boolean startsInLandscape = RideReact.REACT_UI
        && getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    if (!startsInLandscape) screen.addView(pages, new LinearLayout.LayoutParams(-1, 0, 1));
    ScrollView scroll = new ScrollView(this);
    dashboardScroll = scroll;
    scroll.setOnScrollChangeListener((View.OnScrollChangeListener)
        (view, x, y, oldX, oldY) -> scheduleDialFocus(3000));
    pages.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(dp(16), dp(16), dp(16), dp(18));
    dashboardBox = box;
    scroll.addView(box);
    screen.setOnApplyWindowInsetsListener((view, insets) -> {
      if (android.os.Build.VERSION.SDK_INT >= 30) {
        android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.navigationBars()
            | android.view.WindowInsets.Type.displayCutout());
        view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
      }
      return insets;
    });
    // The view tree is rebuilt with generated tab IDs on a theme change. Restoring the old
    // hierarchy can apply a saved non-button state to a RadioButton and crash on recreation.
    // Ride/session state is stored separately; keep only our explicit Activity state bundle.
    screen.setSaveFromParentEnabled(false);
    setContentView(screen);
    hideStatusBar(getWindow());
    android.content.SharedPreferences ridePrefs = SecurePrefs.ride(this);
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
    dialScaleButton.action("Dial range", v -> toggleAdaptiveDial());
    rangeLabel.setOnClickListener(v -> dialScaleButton.performClick());
    showDialMode(ridePrefs.getBoolean("adaptive_dial", true), false);
    boolean adaptive = ridePrefs.getBoolean("adaptive_dial", true);
    gauge = new RideDial(this, currentDialRange(ridePrefs, adaptive), adaptive);
    if (!gauge.includesReadouts()) box.addView(header);
    box.addView(gauge, new LinearLayout.LayoutParams(-1, dp(gauge.includesReadouts() ? 1030 : 226)));
    if (!gauge.includesReadouts()) {
      readouts = new RideReadouts(this);
      box.addView(readouts, new LinearLayout.LayoutParams(-1, dp(104)));
    }
    fuelPanel = new FuelPanel(this, ridePrefs, this::refillSaved);
    LinearLayout.LayoutParams fuelLayout = new LinearLayout.LayoutParams(-1, -2);
    fuelLayout.topMargin = dp(8);
    if (!gauge.includesReadouts()) box.addView(fuelPanel, fuelLayout);
    rideButton = new RideSlider(this);
    LinearLayout.LayoutParams rideLayout = new LinearLayout.LayoutParams(-1, dp(64));
    rideLayout.topMargin = dp(10);
    if (!gauge.includesReadouts()) box.addView(rideButton, rideLayout);
    rideButton.setOnClickListener(v -> {
      if (riding) {
        historyBeforeEnd = RideStore.read(
            SecurePrefs.ride(this));
        stopService(new Intent(this, SpeedService.class));
        rideButton.setRiding(false);
        showMessage(status, "");
      } else {
        startGpsRide();
      }
    });
    nowPlaying = new NowPlayingCard(this, this::openLocalAudio);
    boolean earbudsPresent = BudsManager.hasHeadphoneOutput(this);
    nowPlaying.setMusicEnabled(earbudsPresent);
    LinearLayout.LayoutParams musicLayout = new LinearLayout.LayoutParams(-1, -2);
    musicLayout.topMargin = dp(14);
    if (!gauge.includesReadouts()) {
      box.addView(nowPlaying, musicLayout);
      divider(box, 5);
    }
    LinearLayout budsHeader = new LinearLayout(this);
    budsHeader.setGravity(Gravity.CENTER_VERTICAL);
    if (!gauge.includesReadouts()) box.addView(budsHeader);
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
    status = label("", 14, MUTED, false);
    status.setPadding(0, dp(8), 0, 0);
    box.addView(status);
    showMessage(status, "");
    addRideDataTab(screen, b != null && b.getBoolean("ride_data_open"));
    if (b != null) {
      int restoredTab = b.getInt("selected_tab", 0);
      if (restoredTab == 2) toolsTab.setChecked(true);
      else if (restoredTab == 3) navigationTab.setChecked(true);
      else if (restoredTab == 4) settingsTab.setChecked(true);
    }
    if (b == null) openNavigationIntent(getIntent());
  }

  void toggleAdaptiveDial() {
    android.content.SharedPreferences prefs = SecurePrefs.ride(this);
    boolean adaptive = !prefs.getBoolean("adaptive_dial", true);
    prefs.edit().putBoolean("adaptive_dial", adaptive).apply();
    gauge.setRange(currentDialRange(prefs, adaptive));
    showDialMode(adaptive, true);
  }

  void reactRideAction(String action) {
    if (action.startsWith("sheet:")) { ThemedSheet.react(action); return; }
    if ("history:close".equals(action)) {
      if (tripDialog != null) tripDialog.dismiss();
      return;
    }
    if ("data:settings".equals(action)) {
      if (settingsTab != null) settingsTab.setChecked(true);
      return;
    }
    if (action.startsWith("history:")) {
      if (reactDataHost != null && pages.getDisplayedChild() == 1) openReactRide(action.substring(8));
      return;
    }
    if (action.startsWith("music:")) {
      nowPlaying.reactAction(action.substring(6));
      return;
    }
    if (action.startsWith("tools:")) {
      if (rideTools != null) rideTools.reactAction(action.substring(6));
      return;
    }
    if (action.startsWith("navigation:")) {
      if (navigationPage != null) navigationPage.reactAction(action.substring(11));
      return;
    }
    if (action.startsWith("settings:theme:")) {
      try {
        int mode = Integer.parseInt(action.substring("settings:theme:".length()));
        if (mode >= 0 && mode < RideTheme.MODES.length) RideTheme.select(this, mode);
      } catch (NumberFormatException ignored) { }
      return;
    }
    if (action.startsWith("settings:mileage:")) {
      mileageCommand(action.substring("settings:mileage:".length()));
      return;
    }
    if (action.startsWith("settings:gps:")) {
      int choice = action.charAt(action.length() - 1) - '0';
      if (!SpeedService.hasRunningSession() && choice >= 0 && choice < GpsMode.NAMES.length) {
        SecurePrefs.ride(this).edit().putInt(GpsMode.KEY, choice).apply();
      }
      if (rideSettings != null) rideSettings.applyTheme(this);
      return;
    }
    if ("settings:tutorial".equals(action)) {
      replayTutorial();
      return;
    }
    if ("settings:fuel".equals(action)) {
      if (rideTab != null) rideTab.setChecked(true);
      if (fuelPanel != null) fuelPanel.showTankSettings();
      return;
    }
    switch (action) {
      case "ride":
        // One gesture, one action. The short delay lets the slider draw its feedback first.
        long pressed = android.os.SystemClock.elapsedRealtime();
        if (pressed - lastRideAction < 1200) break;
        lastRideAction = pressed;
        android.util.Log.d("RideTrace", "ride action t=" + pressed);
        summaryHandler.postDelayed(rideButton::performClick, 80);
        break;
      case "refill":
        fuelPanel.showRefill();
        break;
      case "tank":
        fuelPanel.showTankSettings();
        break;
      default:
        return;
    }
  }

  void reactSeekMusic(double fraction) {
    nowPlaying.reactSeek(fraction);
  }

  Bundle reactToolSnapshot(String kind) {
    return rideTools == null ? new Bundle() : rideTools.snapshot(kind);
  }

  Bundle reactLiveTool(String command, String kind) {
    if (rideTools == null) return new Bundle();
    switch (command) {
      case "open": rideTools.openLiveTool(kind); break;
      case "close": rideTools.closeLiveTool(); break;
      case "arm": rideTools.armLiveTool(); break;
      case "reset": rideTools.resetLiveToolPeak(); break;
      case "snapshot": break;
      default: return new Bundle();
    }
    return rideTools.liveToolSnapshot();
  }

  private void showDialMode(boolean adaptive, boolean animate) {
    if (gauge != null) gauge.setAdaptive(adaptive);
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
    if (tripDialog != null) detailThemed.add(() -> rule.setBackgroundColor(LINE));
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
    if (gauge.includesReadouts()) reactDataHost = new FrameLayout(this);
    pages.addView(reactDataHost == null ? data : reactDataHost, new FrameLayout.LayoutParams(-1, -1));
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
    distanceValue = readout(distance, "Trip odometer", 24, MINT, false);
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
    topValue = readout(rest, "Highest speed", 22, INK, false);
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
    toolsTab = addTab(tabs, "Tools");
    navigationTab = addTab(tabs, "Navigation");
    navigationTab.setTextSize(13);
    settingsTab = addTab(tabs, "Settings");
    settingsTab.setTextSize(13);
    // Tools/Navigation/Settings each mount their own RN root view. Building all three up front
    // (like Ride Data already deferred) would have five extra RN components registering and
    // doing initial render work on the JS thread while the Ride tab's own content is still
    // trying to reach its first paint. Hold a cheap placeholder at each index instead, and
    // build the real tab only the first time someone actually opens it (see ensureTab()).
    pages.addView(new FrameLayout(this), new FrameLayout.LayoutParams(-1, -1));
    pages.addView(new FrameLayout(this), new FrameLayout.LayoutParams(-1, -1));
    pages.addView(new FrameLayout(this), new FrameLayout.LayoutParams(-1, -1));
    bar.addView(tabs, new FrameLayout.LayoutParams(-1, -2));
    LinearLayout icons = new LinearLayout(this);
    icons.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    rideIcon = new AnimatedIcon(this, IconConfig.SPEEDOMETER, MINT);
    rideDataIcon = new AnimatedIcon(this, IconConfig.RIDE_DATA, MUTED);
    icons.addView(rideIcon, new LinearLayout.LayoutParams(0, dp(22), 1));
    icons.addView(rideDataIcon, new LinearLayout.LayoutParams(0, dp(22), 1));
    icons.addView(new AnimatedIcon(this, IconConfig.TOOLS, MUTED), new LinearLayout.LayoutParams(0, dp(22), 1));
    icons.addView(new AnimatedIcon(this, IconConfig.GPS, MUTED), new LinearLayout.LayoutParams(0, dp(22), 1));
    icons.addView(new AnimatedIcon(this, IconConfig.SETTINGS_LOOP, MUTED), new LinearLayout.LayoutParams(0, dp(22), 1));
    FrameLayout.LayoutParams iconLayout = new FrameLayout.LayoutParams(-1, dp(22), Gravity.TOP);
    iconLayout.topMargin = dp(7);
    bar.addView(icons, iconLayout);
    tabs.setOnCheckedChangeListener((group, selected) -> showTab(selected == settingsTab.getId() ? 4 : selected == navigationTab.getId() ? 3 : selected == toolsTab.getId() ? 2 : selected == dataTab.getId() ? 1 : 0));
    tabs.check(dataOpen ? dataTab.getId() : rideTab.getId());
    themed.add(() -> {
      screen.setBackgroundColor(BACK);
      bar.setBackgroundColor(PANEL);
      for (int i = 0; i < tabs.getChildCount(); i++) styleTab((RadioButton) tabs.getChildAt(i));
      for (int i = 0; i < icons.getChildCount(); i++) ((AnimatedIcon) icons.getChildAt(i)).setIconColor(MUTED);
      int page = pages.getDisplayedChild();
      rideIcon.setIconColor(page != 0 ? MUTED : MINT);
      rideDataIcon.setIconColor(page == 1 ? MINT : MUTED);
      if (rideTools != null) rideTools.setBackgroundColor(BACK);
      if (navigationPage != null) navigationPage.applyTheme();
      if (rideSettings != null) rideSettings.applyTheme(this);
    });
    styleSystemBars();
    if (RideReact.REACT_UI) {
      chromeChanges = true;
      chromeScreen = screen;
      chromeBar = bar;
      // Keep every edge of the chrome clear of the status bar, any display cutout and the
      // navigation bar (which docks to a screen side, not just the bottom, in landscape on
      // gesture- and 3-button-nav devices alike), so no tab, icon or label ever sits under them.
      chromeScreen.setOnApplyWindowInsetsListener((v, insets) -> {
        int left = insets.getSystemWindowInsetLeft();
        int top = insets.getSystemWindowInsetTop();
        int right = insets.getSystemWindowInsetRight();
        int bottom = insets.getSystemWindowInsetBottom();
        boolean changed = left != chromeInsetLeft || top != chromeInsetTop
            || right != chromeInsetRight || bottom != chromeInsetBottom;
        chromeInsetLeft = left;
        chromeInsetTop = top;
        chromeInsetRight = right;
        chromeInsetBottom = bottom;
        v.setPadding(left, top, right, bottom);
        // The first layout pass in onCreate runs before insets are delivered, so the landscape
        // content pane's fixed pixel height (screen height minus the real inset and top-bar
        // heights) is only correct once the real inset values are known. Android can redeliver
        // the same insets on later, unrelated layout passes (e.g. a tab switch); re-running the
        // full chrome rebuild on those does nothing useful and risks racing the tab-switch's own
        // view changes, so only rebuild when the inset values actually changed.
        if (changed && chromeLandscapeWrap != null) applyChrome(chromeLandscape, false, true);
        return insets.consumeSystemWindowInsets();
      });
      chromeScreen.requestApplyInsets();
      String[] sideLabels = {"Ride", "Ride Data", "Tools", "Navigation", "Settings"};
      IconConfig[] sideIcons = {IconConfig.SPEEDOMETER, IconConfig.RIDE_DATA, IconConfig.TOOLS, IconConfig.GPS, IconConfig.SETTINGS_LOOP};
      RadioButton[] sideTargets = {rideTab, dataTab, toolsTab, navigationTab, settingsTab};
      chromeSideIcons = new AnimatedIcon[5];
      // A slim top bar carrying only the brand mark and title (no tab items in it), with
      // navigation moved into a compact left sidebar of icon+label rows below it — this keeps
      // the dial and map as the largest things on screen instead of a wide tab strip.
      chromeTopBar = new LinearLayout(this);
      chromeTopBar.setOrientation(LinearLayout.HORIZONTAL);
      chromeTopBar.setBackgroundColor(PANEL);
      chromeTopBar.setGravity(Gravity.CENTER_VERTICAL);
      chromeTopBar.setPadding(dp(14), dp(6), dp(14), dp(6));
      AnimatedIcon brandIcon = new AnimatedIcon(this, IconConfig.SPEEDOMETER, MINT);
      chromeTopBar.addView(brandIcon, new LinearLayout.LayoutParams(dp(22), dp(22)));
      TextView brandTitle = label("Ride Assistant", 15, INK, true);
      LinearLayout.LayoutParams brandParams = new LinearLayout.LayoutParams(-2, -2);
      brandParams.setMarginStart(dp(8));
      chromeTopBar.addView(brandTitle, brandParams);
      chromeSidebar = new LinearLayout(this);
      chromeSidebar.setOrientation(LinearLayout.VERTICAL);
      chromeSidebar.setBackgroundColor(PANEL);
      chromeSidebar.setPadding(0, dp(6), 0, dp(6));
      for (int i = 0; i < 5; i++) {
        final int shownIndex = i;
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setPadding(dp(4), dp(2), dp(4), dp(2));
        item.setMinimumHeight(dp(48));
        item.setBackground(pillBackground());
        item.setTag("chromeTabPill");
        AnimatedIcon icon = new AnimatedIcon(this, sideIcons[i], MUTED);
        chromeSideIcons[i] = icon;
        item.addView(icon, new LinearLayout.LayoutParams(dp(19), dp(19)));
        TextView lbl = label(sideLabels[i], 12, MUTED, false);
        lbl.setTag("chromeLabel");
        LinearLayout.LayoutParams lblParams = new LinearLayout.LayoutParams(-2, -2);
        lblParams.setMarginStart(0);
        lbl.setTextSize(11);
        lbl.setSingleLine(true);
        item.addView(lbl, lblParams);
        item.setClickable(true);
        item.setFocusable(true);
        item.setOnClickListener(v -> sideTargets[shownIndex].setChecked(true));
        LinearLayout.LayoutParams itemParams = new LinearLayout.LayoutParams(-1, 0, 1);
        itemParams.setMargins(dp(6), i == 0 ? 0 : dp(4), dp(6), 0);
        chromeSidebar.addView(item, itemParams);
      }
      tabs.setOnCheckedChangeListener((group, selected) -> {
        int shown = selected == settingsTab.getId() ? 4 : selected == navigationTab.getId() ? 3 : selected == toolsTab.getId() ? 2 : selected == dataTab.getId() ? 1 : 0;
        showTab(shown);
        if (shown == 4 && rideSettings != null) rideSettings.applyTheme(this);
        updateChromeSelection(shown);
      });
      updateChromeSelection(dataOpen ? 1 : 0);
      applyChrome(getResources().getConfiguration().orientation
          == android.content.res.Configuration.ORIENTATION_LANDSCAPE, false);
      setUpRotationMotion();
    } else {
      screen.addView(bar, new LinearLayout.LayoutParams(-1, -2));
    }
  }

  private android.graphics.drawable.GradientDrawable pillBackground() {
    android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
    d.setCornerRadius(dp(10));
    d.setColor(0x00000000);
    return d;
  }

  private void updateChromeSelection(int shown) {
    if (chromeSideIcons == null) return;
    for (int i = 0; i < chromeSideIcons.length; i++) {
      boolean selected = i == shown;
      boolean outline = selected && i == 3;
      int tint = !selected ? MUTED : outline ? MINT : INK;
      chromeSideIcons[i].setIconColor(tint);
      View item = (View) chromeSideIcons[i].getParent();
      TextView lbl = (TextView) item.findViewWithTag("chromeLabel");
      if (lbl != null) lbl.setTextColor(tint);
      android.graphics.drawable.GradientDrawable pill = pillBackground();
      if (selected) {
        if (outline) pill.setStroke(dp(1), MINT);
        pill.setColor(outline ? 0x1a31ead2 : 0x4031ead2);
      }
      item.setBackground(pill);
    }
  }

  /** Rebuilds the top-level chrome (sidebar in landscape, bottom bar in portrait) with
   *  an automatic fade/move transition instead of an activity recreation on rotation. */
  private void applyChrome(boolean landscape, boolean animate) {
    applyChrome(landscape, animate, false);
  }

  private void applyChrome(boolean landscape, boolean animate, boolean force) {
    if (!force && chromeLandscape == landscape && chromeLandscapeWrap != null) return;
    chromeLandscape = landscape;
    if (pages.getParent() != null) ((ViewGroup) pages.getParent()).removeView(pages);
    if (chromeBar.getParent() != null) ((ViewGroup) chromeBar.getParent()).removeView(chromeBar);
    if (chromeLandscapeWrap != null && chromeLandscapeWrap.getParent() != null) {
      ((ViewGroup) chromeLandscapeWrap.getParent()).removeView(chromeLandscapeWrap);
    }
    if (chromeTopBar.getParent() != null) ((ViewGroup) chromeTopBar.getParent()).removeView(chromeTopBar);
    if (chromeSidebar.getParent() != null) ((ViewGroup) chromeSidebar.getParent()).removeView(chromeSidebar);
    if (landscape) {
      if (chromeLandscapeWrap == null) {
        chromeLandscapeWrap = new LinearLayout(this);
        chromeLandscapeWrap.setOrientation(LinearLayout.VERTICAL);
      }
      chromeLandscapeWrap.removeAllViews();
      int topBarHeight = 0;
      chromeTopBar.setVisibility(View.GONE);
      LinearLayout innerRow = new LinearLayout(this);
      innerRow.setOrientation(LinearLayout.HORIZONTAL);
      ScrollView sidebarScroll = new ScrollView(this);
      sidebarScroll.setVerticalScrollBarEnabled(false);
      sidebarScroll.setFillViewport(true);
      sidebarScroll.addView(chromeSidebar, new ScrollView.LayoutParams(-1, -2));
      int sidebarWidth = dp(94);
      innerRow.addView(sidebarScroll, new LinearLayout.LayoutParams(sidebarWidth, -1));
      // A weighted (layout_weight) size here forces Android's two-pass weighted measure on
      // EVERY layout pass. RideDial pushes new props into the React root roughly every 500ms
      // (gauge.setReadouts from refreshSpeed), and each of those re-renders re-triggers that
      // weighted remeasure; small rounding differences between passes then compound, so the
      // whole RN panel (dial, "Adaptive" toggle, ...) visibly crept over time. An explicit,
      // fixed pixel size removes the weighted remeasure entirely: the content pane's size is
      // set once here and never recomputed by an unrelated prop update.
      int pagesWidth = getResources().getDisplayMetrics().widthPixels
          - chromeInsetLeft - chromeInsetRight - sidebarWidth;
      int pagesHeight = getResources().getDisplayMetrics().heightPixels
          - chromeInsetTop - chromeInsetBottom - topBarHeight;
      innerRow.addView(pages, new LinearLayout.LayoutParams(pagesWidth, -1));
      chromeLandscapeWrap.addView(innerRow, new LinearLayout.LayoutParams(-1, pagesHeight));
      chromeBar.setVisibility(View.GONE);
      chromeScreen.addView(chromeLandscapeWrap, 0, new LinearLayout.LayoutParams(-1, 0, 1));
      sizeRideBox(pagesHeight);
    } else {
      chromeBar.setVisibility(View.VISIBLE);
      chromeScreen.addView(pages, 0, new LinearLayout.LayoutParams(-1, 0, 1));
      chromeScreen.addView(chromeBar, new LinearLayout.LayoutParams(-1, -2));
      sizeRideBox(-1);
    }
  }

  // Portrait stacks the whole Ride panel (dial, readouts, fuel, music, buds, slider) in one
  // scrollable column, so the gauge view is given a generous fixed height (1030dp) to hold it
  // all. Landscape instead renders a fixed two-column layout that must fit the actual screen
  // with no scrolling: reusing that same 1030dp height there was the root cause of the dial
  // being clipped and fuel/music/buds only reachable by scrolling. Size the gauge to exactly
  // the real available pixel height instead, so its RN root is a bounded flex container that
  // the JS side lays out to fit, rather than an oversized canvas sliced by a scroll viewport.
  private void sizeRideBox(int pagesHeightPx) {
    if (gauge == null || !gauge.includesReadouts()) return;
    ViewGroup.LayoutParams lp = gauge.getLayoutParams();
    if (lp == null) return;
    lp.height = pagesHeightPx >= 0 ? Math.max(dp(240), pagesHeightPx - dp(16 + 18)) : dp(1030);
    gauge.setLayoutParams(lp);
  }

  @Override protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    openNavigationIntent(intent);
  }

  private void openNavigationIntent(Intent intent) {
    if (intent == null || navigationTab == null) return;
    if (Intent.ACTION_SEND.equals(intent.getAction()) && "text/plain".equals(intent.getType())) {
      navigationTab.setChecked(true);
      CharSequence value = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
      if (value != null) {
        String shared = value.toString();
        String subject = intent.getStringExtra(Intent.EXTRA_SUBJECT);
        if (subject != null && shared.contains("https://") && NavigationRoute.sharedSearchQuery(shared).isEmpty()) {
          shared = subject + "\n" + shared;
        }
        navigationPage.accept(shared);
      }
    } else if (intent.getBooleanExtra("open_navigation", false)) {
      navigationTab.setChecked(true);
    }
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
    styleTab(tab);
    RadioGroup.LayoutParams layout = new RadioGroup.LayoutParams(0, dp(56), 1);
    layout.setMargins(dp(4), 0, dp(4), 0);
    tabs.addView(tab, layout);
    return tab;
  }

  private void styleTab(RadioButton tab) {
    int[] checked = {android.R.attr.state_checked};
    tab.setTextColor(new ColorStateList(new int[][]{checked, new int[0]}, new int[]{MINT, MUTED}));
    android.graphics.drawable.StateListDrawable track = new android.graphics.drawable.StateListDrawable();
    android.graphics.drawable.GradientDrawable underline = new android.graphics.drawable.GradientDrawable();
    underline.setColor(MINT);
    underline.setCornerRadius(dp(2));
    android.graphics.drawable.LayerDrawable active = new android.graphics.drawable.LayerDrawable(
        new android.graphics.drawable.Drawable[]{new android.graphics.drawable.ColorDrawable(
            RideTheme.color(this, "tabOn")), underline});
    active.setLayerSize(1, dp(72), dp(2));
    active.setLayerGravity(1, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
    track.addState(new int[]{android.R.attr.state_focused}, surface(
        RideTheme.color(this, "tabFocus"), MINT));
    track.addState(checked, active);
    track.addState(new int[0], new android.graphics.drawable.ColorDrawable(PANEL));
    tab.setBackground(new android.graphics.drawable.RippleDrawable(
        ColorStateList.valueOf(0x3359f5cf), track, null));
  }

  private final java.util.List<Runnable> themed = new java.util.ArrayList<>();
  private final java.util.List<Runnable> detailThemed = new java.util.ArrayList<>();
  private boolean shownLight;

  /** Recolours the native surfaces in place; React views follow the rideTheme event. */
  void applyTheme() {
    boolean light = RideTheme.light(this);
    if (light == shownLight) {
      if (rideSettings != null) rideSettings.applyTheme(this);
      return;
    }
    shownLight = light;
    BACK = RideTheme.back(this);
    PANEL = RideTheme.panel(this);
    MINT = RideTheme.accent(this);
    INK = RideTheme.ink(this);
    MUTED = RideTheme.muted(this);
    LINE = RideTheme.line(this);
    getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BACK));
    styleSystemBars();
    RideReact.of(this).emit("rideTheme", light);
    themed.forEach(Runnable::run);
    detailThemed.forEach(Runnable::run);
    ThemedSheet.retheme();
  }

  @SuppressWarnings("deprecation")
  private void styleSystemBars() {
    getWindow().setNavigationBarColor(BACK);
    View decor = getWindow().getDecorView();
    int flags = decor.getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
    decor.setSystemUiVisibility(shownLight ? flags | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : flags);
  }

  private RotationMotion rotationMotion;
  private int shownRotation;

  boolean rotating() { return rotationMotion != null && rotationMotion.isRunning(); }

  private int displayRotation() {
    return getWindowManager().getDefaultDisplay().getRotation();
  }

  private void setUpRotationMotion() {
    if (rotationMotion != null || chromeSideIcons == null) return;
    rotationMotion = new RotationMotion(this, this::motionShots);
    // The overlay replaces Android's own rotate-a-screenshot animation.
    if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
      android.view.WindowManager.LayoutParams window = getWindow().getAttributes();
      window.rotationAnimation = android.view.WindowManager.LayoutParams.ROTATION_ANIMATION_JUMPCUT;
      getWindow().setAttributes(window);
    }
    shownRotation = displayRotation();
    View decor = getWindow().getDecorView();
    decor.getViewTreeObserver().addOnPreDrawListener(() -> {
      // Only trust the rotation while the window still matches it.
      int rotation = displayRotation();
      boolean wide = decor.getWidth() > decor.getHeight();
      if (wide == (getResources().getConfiguration().orientation
          == android.content.res.Configuration.ORIENTATION_LANDSCAPE) && wide == (rotation % 2 == 1))
        shownRotation = rotation;
      return true;
    });
  }

  private java.util.Map<String, RotationMotion.Shot> motionShots(boolean landscape) {
    java.util.Map<String, RotationMotion.Shot> shots = new java.util.LinkedHashMap<>();
    RadioButton[] tabs = {rideTab, dataTab(), toolsTab, navigationTab, settingsTab};
    View menu = landscape ? (View) chromeSidebar.getParent() : chromeBar;
    if (menu == null || !menu.isShown() || menu.getWidth() <= 0
        || (landscape ? menu.getHeight() < menu.getWidth() : menu.getWidth() < menu.getHeight())) return null;
    android.graphics.Bitmap plain = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888);
    plain.eraseColor(PANEL);
    int[] at = new int[2];
    menu.getLocationInWindow(at);
    shots.put("menu", new RotationMotion.Shot(plain, at[0] + menu.getWidth() / 2f, at[1] + menu.getHeight() / 2f,
        menu.getWidth(), menu.getHeight(), 0));
    java.util.Map<String, RotationMotion.Shot> parts = new java.util.LinkedHashMap<>();
    View page = null;
    int index = 0;
    for (int i = 0; i < pages.getChildCount(); i++) {
      if (pages.getChildAt(i).getVisibility() == View.VISIBLE) {
        page = pages.getChildAt(i);
        index = i;
        break;
      }
    }
    if (page == null || page.getWidth() <= 0) return null;
    if (page == navigationPage) navigationPage.motionParts(parts);
    else taggedParts(page, landscape ? "ra:L:" : "ra:P:", parts);
    // Ride and Settings are React screens: wait until they have drawn this orientation.
    if (parts.isEmpty() && (index == 0 || index == 4)) return null;
    if (parts.isEmpty()) {
      RotationMotion.Shot whole = RotationMotion.shot(page, null);
      if (whole != null) parts.put("page", whole);
    }
    shots.putAll(parts);
    for (int i = 0; i < 5; i++) {
      RotationMotion.Shot item = landscape
          ? RotationMotion.shot((View) chromeSideIcons[i].getParent(), null)
          : RotationMotion.shot(chromeBar, tabs[i]);
      if (item == null) return null;
      shots.put("nav" + i, item);
    }
    return shots;
  }

  private RadioButton dataTab() {
    return (RadioButton) ((ViewGroup) rideTab.getParent()).getChildAt(1);
  }

  private void taggedParts(View view, String prefix, java.util.Map<String, RotationMotion.Shot> out) {
    Object tag = view.getTag(com.facebook.react.R.id.view_tag_native_id);
    if (tag instanceof String && ((String) tag).startsWith(prefix)) {
      RotationMotion.Shot shot = RotationMotion.shot(view, null);
      if (shot != null) out.put(((String) tag).substring(prefix.length()), shot);
    } else if (view instanceof ViewGroup && view.getVisibility() == View.VISIBLE) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) taggedParts(group.getChildAt(i), prefix, out);
    }
  }

  @Override public void onConfigurationChanged(android.content.res.Configuration configuration) {
    super.onConfigurationChanged(configuration);
    // React works on its own thread: give it the new orientation before the native work starts.
    if (gauge != null && gauge.includesReadouts()) gauge.refresh();
    boolean wide = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    boolean turned = rotationMotion != null && chromeChanges && wide != chromeLandscape && !isInMultiWindowMode();
    if (turned) {
      int rotation = displayRotation();
      rotationMotion.begin(chromeLandscape, (rotation - shownRotation + 4) % 4, RideTheme.back(this),
          String.valueOf(pages.getDisplayedChild()));
      shownRotation = rotation;
    }
    if (RideReact.REACT_UI) applyTheme();
    else if (RideTheme.light(this) != shownLight) recreate();
    if (chromeChanges) {
      applyChrome(configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE, true);
    }
    if (navigationPage != null) navigationPage.applyOrientation(RideReact.REACT_UI
        && configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE);
    if (turned) rotationMotion.settle(wide);
  }

  private void ensureTab(int page) {
    if (page == 2 && rideTools == null) {
      rideTools = new RideTools(this, SecurePrefs.ride(this));
      pages.removeViewAt(2);
      pages.addView(rideTools, 2, new FrameLayout.LayoutParams(-1, -1));
      rideTools.setBackgroundColor(BACK);
    } else if (page == 3 && navigationPage == null) {
      navigationPage = new NavigationPage(this, this::openLocalAudio);
      pages.removeViewAt(3);
      pages.addView(navigationPage, 3, new FrameLayout.LayoutParams(-1, -1));
      // NavigationPage's own constructor already applies the current orientation.
      navigationPage.applyTheme();
    } else if (page == 4 && rideSettings == null) {
      rideSettings = new RideSettings(this, this::replayTutorial);
      pages.removeViewAt(4);
      pages.addView(rideSettings, 4, new FrameLayout.LayoutParams(-1, -1));
      rideSettings.applyTheme(this);
    }
  }

  private void showTab(int page) {
    ensureTab(page);
    boolean navigation = page != 0;
    boolean changed = pages.getDisplayedChild() != page;
    pages.setDisplayedChild(page);
    if (rideTools != null) rideTools.setActive(page == 2);
    if (navigationPage != null) navigationPage.setActive(page == 3);
    rideIcon.setIconColor(navigation ? MUTED : MINT);
    rideDataIcon.setIconColor(page == 1 ? MINT : MUTED);
    if (changed && page == 1) {
      publishRideData();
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
    state.putInt("selected_tab", pages.getDisplayedChild());
  }

  @Override public void onBackPressed() {
    if (pages.getDisplayedChild() != 0) rideTab.setChecked(true);
    else super.onBackPressed();
  }

  private void hideStatusBar(android.view.Window window) {
    window.addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
    if (android.os.Build.VERSION.SDK_INT >= 30 && window.getInsetsController() != null) {
      window.getInsetsController().hide(android.view.WindowInsets.Type.statusBars());
    }
  }

}
