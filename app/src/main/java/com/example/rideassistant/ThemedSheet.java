package com.example.rideassistant;

import android.app.Dialog;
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
    private static final int BACK = 0xff101316, PANEL = 0xff151b20, LINE = 0xff354249;
    private static final int INK = 0xfff3f6fc, MUTED = 0xffadb9c9, MINT = 0xff30f2e4;
    private final Context context;
    private final Dialog dialog;
    private final LinearLayout body;

    ThemedSheet(Context context, String title) {
        this.context = context;
        dialog = new Dialog(context);
        ScrollView scroll = new ScrollView(context);
        body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(18), dp(18), dp(18), dp(18));
        body.setBackground(surface(PANEL, LINE, 22));
        scroll.addView(body);
        dialog.setContentView(scroll);
        TextView heading = text(title, 24, INK);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        body.addView(heading);
    }

    TextView message(String text) {
        TextView message = text(text, 14, MUTED);
        add(message);
        return message;
    }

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
        return button;
    }

    void show() {
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
        window.setGravity(Gravity.CENTER);
        dialog.show();
        int available = context.getResources().getDisplayMetrics().widthPixels - dp(32);
        window.setLayout(Math.min(dp(420), available), LinearLayout.LayoutParams.WRAP_CONTENT);
        if (Build.VERSION.SDK_INT >= 30 && window.getInsetsController() != null) {
            window.getInsetsController().hide(WindowInsets.Type.statusBars());
        }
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
