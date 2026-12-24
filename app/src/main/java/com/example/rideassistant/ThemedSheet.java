package com.example.rideassistant;

import android.app.Dialog;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class ThemedSheet {
    private final int BACK, PANEL, LINE, INK, MUTED, MINT;
    private final Context context;
    private final Dialog dialog;
    private final LinearLayout body;
    private final ScrollView scroll;
    private ValueAnimator alertPulse;
    // React draws the sheet; these views stay as its model and click targets.
    private static final android.util.SparseArray<ThemedSheet> OPEN = new android.util.SparseArray<>();
    private static int nextId;
    private final java.util.List<android.view.View> items = new java.util.ArrayList<>();
    private final String title;
    private final int id = ++nextId;
    private com.facebook.react.ReactRootView react;
    private boolean alert, custom;

    ThemedSheet(Context context, String title) {
        this.context = context;
        this.title = title;
        BACK = RideTheme.back(context);
        PANEL = RideTheme.panel(context);
        LINE = RideTheme.line(context);
        INK = RideTheme.ink(context);
        MUTED = RideTheme.muted(context);
        MINT = RideTheme.accent(context);
        dialog = new Dialog(context);
        scroll = new ScrollView(context);
        body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(18), dp(18), dp(18), dp(18));
        body.setBackground(surface(PANEL, LINE, 22));
        scroll.addView(body);
        dialog.setContentView(scroll);
        TextView heading = text(title, 24, INK);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        body.addView(heading);
        dialog.setOnDismissListener(ignored -> {
            if (alertPulse != null) alertPulse.cancel();
            OPEN.remove(id);
            if (react != null) react.unmountReactApplication();
            react = null;
        });
    }

    void setAlertGlow() {
        alert = true;
        final int coral = RideTheme.color(dialog.getContext(), "danger");
        body.setBackground(surface(PANEL, coral, 22));
        scroll.setPadding(dp(12), dp(12), dp(12), dp(12));
        scroll.setClipToPadding(false);
        if (Build.VERSION.SDK_INT >= 28) {
            body.setOutlineAmbientShadowColor(coral);
            body.setOutlineSpotShadowColor(coral);
        }
        alertPulse = ValueAnimator.ofFloat(0f, 1f);
        alertPulse.setDuration(1400);
        alertPulse.setRepeatCount(ValueAnimator.INFINITE);
        alertPulse.setRepeatMode(ValueAnimator.REVERSE);
        alertPulse.addUpdateListener(frame -> body.setElevation(
                dp(8) + dp(8) * (float) frame.getAnimatedValue()));
    }

    TextView message(String text) {
        TextView message = text(text, 14, MUTED);
        add(message);
        items.add(message);
        return message;
    }

    void view(android.view.View child) { custom = true; add(child); }

    Button button(String title, boolean primary, Runnable click) {
        Button button = new Button(context);
        button.setText(title);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTextColor(primary ? BACK : INK);
        button.setMinHeight(dp(48));
        button.setStateListAnimator(null);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x3330f2e4),
                surface(primary ? MINT : BACK, primary ? MINT : LINE, 14), null));
        button.setOnClickListener(view -> click.run());
        add(button);
        items.add(button);
        return button;
    }

    Button dangerButton(String title, Runnable click) {
        Button button = button(title, false, click);
        int danger = RideTheme.color(context, "stopButton");
        button.setTag("danger");
        button.setTextColor(RideTheme.color(context, "onStop"));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),
                surface(danger, danger, 14), null));
        return button;
    }

    void show() {
        if (mountReact()) return;
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
        window.setGravity(Gravity.CENTER);
        dialog.show();
        if (alertPulse != null) alertPulse.start();
        int available = context.getResources().getDisplayMetrics().widthPixels - dp(32);
        window.setLayout(Math.min(dp(420), available), LinearLayout.LayoutParams.WRAP_CONTENT);
        if (Build.VERSION.SDK_INT >= 30 && window.getInsetsController() != null) {
            window.getInsetsController().hide(WindowInsets.Type.statusBars());
        }
    }

    private boolean mountReact() {
        if (custom || !(context instanceof android.app.Activity)
                || !RideReact.REACT_UI) return false;
        react = RideReact.of((android.app.Activity) context).mount("RideSheet", props());
        if (react == null) return false;
        dialog.setContentView(react, new android.view.ViewGroup.LayoutParams(-1, -1));
        OPEN.put(id, this);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
        window.setNavigationBarColor(RideTheme.back(dialog.getContext()));
        dialog.show();
        window.setLayout(-1, -1);
        if (Build.VERSION.SDK_INT >= 30 && window.getInsetsController() != null) {
            window.getInsetsController().hide(WindowInsets.Type.statusBars());
        }
        return true;
    }

    /** Pushes changed button labels and enabled states to React. */
    static void retheme() {
        for (int i = 0; i < OPEN.size(); i++) {
            android.app.Dialog open = OPEN.valueAt(i).dialog;
            open.getWindow().setNavigationBarColor(RideTheme.back(open.getContext()));
        }
    }

    void sync() {
        if (react != null) react.setAppProperties(props());
    }

    private android.os.Bundle props() {
        java.util.ArrayList<android.os.Bundle> rows = new java.util.ArrayList<>();
        for (android.view.View item : items) {
            android.os.Bundle row = new android.os.Bundle();
            row.putString("text", ((TextView) item).getText().toString());
            row.putBoolean("button", item instanceof Button);
            row.putBoolean("primary", item instanceof Button && ((TextView) item).getCurrentTextColor() == BACK);
            row.putBoolean("danger", "danger".equals(item.getTag()));
            row.putBoolean("enabled", item.isEnabled());
            rows.add(row);
        }
        android.os.Bundle props = new android.os.Bundle();
        props.putInt("sheetId", id);
        props.putString("title", title);
        props.putBoolean("alert", alert);
        props.putBoolean("light", RideTheme.light(context));
        props.putParcelableArrayList("items", rows);
        return props;
    }

    /** Handles "sheet:<id>:close" and "sheet:<id>:<item index>" from React. */
    static void react(String action) {
        String[] parts = action.split(":");
        if (parts.length != 3) return;
        try {
            ThemedSheet sheet = OPEN.get(Integer.parseInt(parts[1]));
            if (sheet == null) return;
            if ("close".equals(parts[2])) { sheet.dismiss(); return; }
            int index = Integer.parseInt(parts[2]);
            if (index >= 0 && index < sheet.items.size() && sheet.items.get(index).isEnabled()) {
                sheet.items.get(index).performClick();
            }
        } catch (NumberFormatException ignored) { }
    }

    boolean isShowing() { return dialog.isShowing(); }
    void dismiss() { dialog.dismiss(); }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private void add(android.view.View child) {
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        layout.topMargin = dp(10);
        body.addView(child, layout);
    }

    private GradientDrawable surface(int fill, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radius));
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
