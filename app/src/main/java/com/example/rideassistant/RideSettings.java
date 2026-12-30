package com.example.rideassistant;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.FrameLayout;
import android.os.Bundle;

final class RideSettings extends FrameLayout {
    private com.facebook.react.ReactRootView react;

    void applyTheme(Activity activity) {
        setBackgroundColor(RideTheme.back(activity));
        if (react == null) return;
        react.setAppProperties(props(activity));
    }

    private static Bundle props(Activity activity) {
        Bundle props = new Bundle();
        props.putBoolean("light", RideTheme.light(activity));
        props.putInt("theme", RideTheme.selected(activity));
        props.putInt("gpsMode", GpsMode.selected(SecurePrefs.ride(activity)));
        props.putBoolean("riding", SpeedService.hasRunningSession());
        SharedPreferences prefs = SecurePrefs.ride(activity);
        Bundle mileage = new Bundle();
        mileage.putBoolean("active", prefs.getBoolean(MileageTest.ACTIVE, false));
        mileage.putDouble("km", prefs.getFloat(MileageTest.KM, 0));
        mileage.putString("method", prefs.getString(MileageTest.METHOD, "approx"));
        mileage.putDouble("startLitres", prefs.getFloat(MileageTest.START_LITRES, 0));
        mileage.putString("result", prefs.getString(MileageTest.RESULT, ""));
        mileage.putString("error", mileageError);
        props.putBundle("mileage", mileage);
        return props;
    }

    /** Why the last mileage entry was refused; cleared by the next accepted command. */
    static String mileageError = "";

    RideSettings(Activity activity, Runnable replayTutorial) {
        super(activity);
        int ink = RideTheme.ink(activity), muted = RideTheme.muted(activity);
        setBackgroundColor(RideTheme.back(activity));
        if (RideReact.REACT_UI) {
            react = RideReact.of(activity).mount("RideSettings", props(activity));
            if (react != null) {
                addView(react, new FrameLayout.LayoutParams(-1, -1));
                return;
            }
        }
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20), dp(26), dp(20), dp(28));
        scroll.addView(body);
        TextView heading = text(activity, "Settings", 32, ink, true);
        body.addView(heading);
        TextView section = text(activity, "DISPLAY", 13, muted, true);
        LinearLayout.LayoutParams sectionLayout = new LinearLayout.LayoutParams(-1, -2);
        sectionLayout.topMargin = dp(32);
        body.addView(section, sectionLayout);
        TextView name = text(activity, "Theme", 19, ink, true);
        LinearLayout.LayoutParams nameLayout = new LinearLayout.LayoutParams(-1, -2);
        nameLayout.topMargin = dp(14);
        body.addView(name, nameLayout);
        TextView explanation = text(activity, "Follow your phone or choose a look", 14, muted, false);
        body.addView(explanation);
        TextView replay = text(activity, "Show the welcome tutorial again", 17, RideTheme.accent(activity), true);
        replay.setGravity(Gravity.CENTER_VERTICAL);
        replay.setMinimumHeight(dp(48));
        replay.setOnClickListener(v -> replayTutorial.run());
        body.addView(replay);
        RadioGroup choices = new RadioGroup(activity);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable track = new GradientDrawable();
        track.setColor(RideTheme.panel(activity));
        track.setCornerRadius(dp(28));
        track.setStroke(dp(1), RideTheme.line(activity));
        choices.setBackground(track);
        LinearLayout.LayoutParams choiceLayout = new LinearLayout.LayoutParams(-1, dp(56));
        choiceLayout.topMargin = dp(12);
        body.addView(choices, choiceLayout);
        for (int i = 0; i < RideTheme.MODES.length; i++) {
            final int mode = i;
            RadioButton choice = new RadioButton(activity);
            choice.setId(android.view.View.generateViewId());
            choice.setButtonDrawable((android.graphics.drawable.Drawable) null);
            choice.setText(RideTheme.MODES[i]);
            choice.setTextSize(15);
            choice.setTypeface(Typeface.DEFAULT_BOLD);
            choice.setGravity(Gravity.CENTER);
            choice.setTextColor(i == RideTheme.selected(activity) ?
                    (RideTheme.light(activity) ? 0xffffffff : 0xff102725) : ink);
            GradientDrawable background = new GradientDrawable();
            background.setColor(i == RideTheme.selected(activity) ? RideTheme.accent(activity) :
                    RideTheme.panel(activity));
            background.setCornerRadius(dp(28));
            choice.setBackground(background);
            choices.addView(choice, new RadioGroup.LayoutParams(0, -1, 1));
            choice.setChecked(i == RideTheme.selected(activity));
            choice.setOnClickListener(v -> RideTheme.select(activity, mode));
        }
        TextView aboutSection = text(activity, "ABOUT", 13, muted, true);
        LinearLayout.LayoutParams aboutSectionLayout = new LinearLayout.LayoutParams(-1, -2);
        aboutSectionLayout.topMargin = dp(32);
        body.addView(aboutSection, aboutSectionLayout);
        TextView about = text(activity, "About Ride Assistant", 17, RideTheme.accent(activity), true);
        about.setGravity(Gravity.CENTER_VERTICAL);
        about.setMinimumHeight(dp(48));
        LinearLayout.LayoutParams aboutLayout = new LinearLayout.LayoutParams(-1, -2);
        aboutLayout.topMargin = dp(14);
        about.setOnClickListener(v -> RideAbout.show(activity));
        body.addView(about, aboutLayout);
    }

    private static TextView text(Activity activity, String value, int size, int color, boolean bold) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        return view;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
