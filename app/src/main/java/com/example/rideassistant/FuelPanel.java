package com.example.rideassistant;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ColorDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import org.json.JSONObject;

final class FuelPanel extends LinearLayout {
    private static final int BACK = 0xff101316, PANEL = 0xff151b20, LINE = 0xff354249;
    private static final int TEXT = 0xfff3f6fc, MUTED = 0xffadb9c9, MINT = 0xff30f2e4, RED = 0xffff8079;
    private final SharedPreferences prefs;
    private final TextView range, reserve, days;
    private final FuelIcon icon;
    private final TankBar tankBar;
    private final Runnable saved;
    private String usageHistory;
    private LocalDate usageDate;
    private ZoneId usageZone;
    private double recentKmPerLitre;

    FuelPanel(Context context, SharedPreferences prefs, Runnable saved) {
        super(context);
        this.prefs = prefs;
        this.saved = saved;
        setOrientation(VERTICAL);
        setPadding(dp(12), dp(11), dp(12), dp(11));
        setBackground(surface(PANEL, LINE, 12));
        LinearLayout content = new LinearLayout(context);
        content.setGravity(Gravity.CENTER_VERTICAL);
        addView(content, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        icon = new FuelIcon(context);
        content.addView(icon, new LayoutParams(dp(32), dp(34)));
        LinearLayout values = column(context);
        LayoutParams valueLayout = new LayoutParams(0, WRAP_CONTENT, 1);
        valueLayout.leftMargin = dp(8);
        content.addView(values, valueLayout);
        range = label(context, "", 14, TEXT, true);
        reserve = label(context, "", 12, MUTED, false);
        days = label(context, "", 12, MUTED, false);
        values.addView(range);
        values.addView(reserve);
        values.addView(days);
        tankBar = new TankBar(context);
        LayoutParams barLayout = new LayoutParams(MATCH_PARENT, dp(6));
        barLayout.topMargin = dp(12);
        addView(tankBar, barLayout);
        values.setOnClickListener(v -> showTankSettings());
        values.setFocusable(true);
        Button log = button(context, "Log refill", false);
        content.addView(log, new LayoutParams(WRAP_CONTENT, dp(42)));
        log.setOnClickListener(v -> showRefill());
        refresh();
    }

    void refresh() {
        float fuel = prefs.getFloat(FuelTracking.REMAINING, -1);
        float capacity = prefs.getFloat(FuelTracking.CAPACITY, 0);
        double km = FuelEstimate.remainingRange(fuel, FuelTracking.fast(prefs));
        boolean low = FuelTracking.needsRefill(prefs);
        if (fuel < 0) {
            range.setText("Fuel level unknown");
        } else if (capacity > 0) {
            range.setText(String.format(Locale.getDefault(), "%.2f / %s L", fuel, printable(capacity)));
        } else {
            range.setText(String.format(Locale.getDefault(), "%.2f L estimated", fuel));
        }
        String remaining = (int) Math.floor(km) + " km remaining";
        if (low) {
            reserve.setText("Refill soon · " + remaining);
        } else if (capacity <= 0) {
            reserve.setText(fuel < 0 ? "Set tank capacity" : remaining + " · Set capacity");
        } else {
            reserve.setText(fuel < 0 ? "Set fuel level" : remaining);
        }
        days.setVisibility(VISIBLE);
        updateDays(fuel);
        reserve.setTextColor(low ? RED : MUTED);
        icon.setTint(low ? RED : MINT);
        double reserveLitres = prefs.getFloat(FuelTracking.REMINDER, FuelEstimate.DEFAULT_REMINDER_KM)
                / FuelEstimate.remainingRange(1, FuelTracking.fast(prefs));
        tankBar.update(fuel, capacity, reserveLitres);
    }

    private void updateDays(double remainingLitres) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        String history = prefs.getString(RideHistory.KEY, "[]");
        if (!today.equals(usageDate) || !zone.equals(usageZone) || !history.equals(usageHistory)) {
            recentKmPerLitre = FuelTracking.recentMileage(history, today, zone,
                    FuelTracking.economy(prefs), FuelTracking.fast(prefs));
            usageDate = today;
            usageZone = zone;
            usageHistory = history;
        }
        double dailyKm = FuelTracking.averageDailyKm(history, today, zone);
        if (dailyKm <= 0) {
            days.setText("Distance after your first completed ride");
            return;
        }
        if (remainingLitres < 0) {
            days.setText(String.format(Locale.getDefault(), "Last riding day %.1f km", dailyKm));
            return;
        }
        double mileage = recentKmPerLitre > 0 ? recentKmPerLitre : FuelTracking.fast(prefs);
        double estimate = FuelEstimate.daysRemaining(remainingLitres, mileage, dailyKm);
        String label;
        if (estimate == 0) label = "Est. 0 days";
        else if (estimate < 1) label = "Est. under 1 day";
        else {
            double rounded = Math.round(estimate * 10) / 10.0;
            label = String.format(Locale.getDefault(), "Est. %.1f %s", rounded, rounded == 1 ? "day" : "days");
        }
        days.setText(String.format(Locale.getDefault(), "%s · Last riding day %.1f km", label, dailyKm));
    }

    private void showTankSettings() {
        Context context = getContext();
        Dialog dialog = new Dialog(context);
        LinearLayout body = newSheet(dialog, "Tank settings");
        float knownCapacity = prefs.getFloat(FuelTracking.CAPACITY, 0);
        float knownFuel = prefs.getFloat(FuelTracking.REMAINING, -1);
        EditText capacity = labeledInput(body, "Tank capacity (L)",
                knownCapacity > 0 ? printable(knownCapacity) : "", "Enter your usable capacity");
        EditText economy = labeledInput(body, "Mileage up to 65 km/h (km/L)",
                printable(FuelTracking.economy(prefs)), "62.5");
        EditText fast = labeledInput(body, "Mileage from 70 km/h (km/L)",
                printable(FuelTracking.fast(prefs)), "55");
        EditText current = labeledInput(body, "Fuel currently in tank (L)",
                knownFuel >= 0 ? printable(knownFuel) : "", "Optional · enter 0 if empty");
        Button save = button(context, "Save tank", true);
        addSpaced(body, save, 14);
        save.setOnClickListener(v -> {
            double total = number(capacity);
            double economyValue = number(economy);
            double fastValue = number(fast);
            double remaining = number(current);
            if (!(total > 0 && total <= Float.MAX_VALUE)) {
                capacity.setError("Enter a positive capacity");
                return;
            }
            if (!(economyValue > 0 && economyValue <= 300)) {
                economy.setError("Enter valid km/L");
                return;
            }
            if (!(fastValue > 0 && fastValue <= 300)) {
                fast.setError("Enter valid km/L");
                return;
            }
            if (current.length() > 0 && !(remaining >= 0 && remaining <= total)) {
                current.setError("Enter fuel between 0 and tank capacity");
                return;
            }
            SharedPreferences.Editor tank = prefs.edit().putFloat(FuelTracking.CAPACITY, (float) total)
                    .putFloat(FuelTracking.ECONOMY, (float) economyValue)
                    .putFloat(FuelTracking.FAST, (float) fastValue);
            if (current.length() > 0 && remaining != knownFuel) {
                tank.putFloat(FuelTracking.REMAINING, (float) remaining);
            } else if (knownFuel > total) {
                current.setError("Update the fuel level to fit the tank");
                return;
            }
            tank.apply();
            dialog.dismiss();
            refresh();
            saved.run();
        });
        presentSheet(dialog);
    }

    static View tripSummary(Context context, JSONObject ride) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(context, 12), dp(context, 9), dp(context, 10), dp(context, 9));
        row.setBackground(surface(context, PANEL, LINE, 12));
        FuelIcon icon = new FuelIcon(context);
        row.addView(icon, new LayoutParams(dp(context, 32), dp(context, 36)));
        LinearLayout used = column(context);
        LayoutParams usedLayout = new LayoutParams(0, WRAP_CONTENT, 1);
        usedLayout.leftMargin = dp(context, 8);
        row.addView(used, usedLayout);
        used.addView(label(context, "Petrol used", 14, MUTED, false));
        if (ride.has("fuel_l")) {
            used.addView(label(context, String.format(Locale.getDefault(), "%.2f L", ride.optDouble("fuel_l", 0)),
                    23, TEXT, true));
            used.addView(label(context, "Estimated", 12, MUTED, false));
            LinearLayout cost = column(context);
            cost.setGravity(Gravity.END);
            row.addView(cost);
            cost.addView(label(context, String.format(Locale.getDefault(), "₹%.2f", ride.optDouble("fuel_cost", 0)),
                    23, TEXT, true));
            cost.addView(label(context, "Estimated cost", 12, MUTED, false));
        } else {
            used.addView(label(context, "Estimate unavailable", 14, TEXT, false));
        }
        return row;
    }

    private void showRefill() {
        Context context = getContext();
        Dialog dialog = new Dialog(context);
        LinearLayout body = newSheet(dialog, "Log refill");

        LinearLayout choices = new LinearLayout(context);
        choices.setBackground(surface(BACK, LINE, 24));
        addSpaced(body, choices, 12);
        Button amount = button(context, "Amount", false), litres = button(context, "Litres", false);
        choices.addView(amount, new LayoutParams(0, dp(48), 1));
        choices.addView(litres, new LayoutParams(0, dp(48), 1));
        TextView quantityLabel = label(context, "Amount paid (₹)", 14, MUTED, false);
        addSpaced(body, quantityLabel, 12);
        EditText quantity = numberField(context, "", "0.00");
        body.addView(quantity);
        EditText price = labeledInput(body, "Petrol price (₹/L)",
                printable(prefs.getFloat(FuelTracking.PRICE, FuelEstimate.DEFAULT_PRICE)), "111");
        EditText startingFuel = prefs.contains(FuelTracking.REMAINING) ? null
                : labeledInput(body, "Fuel in tank before refill (L)", "", "Optional · enter 0 if empty");
        EditText threshold = labeledInput(body, "Remind me at (km left)",
                printable(prefs.getFloat(FuelTracking.REMINDER, FuelEstimate.DEFAULT_REMINDER_KM)), "30");
        LinearLayout summary = new LinearLayout(context);
        summary.setGravity(Gravity.CENTER_VERTICAL);
        addSpaced(body, summary, 12);
        summary.addView(label(context, "Fuel added", 16, MUTED, false), new LayoutParams(0, WRAP_CONTENT, 1));
        TextView added = label(context, "— L", 21, TEXT, true);
        summary.addView(added);
        Button save = button(context, "Save refill", true);
        addSpaced(body, save, 14);

        boolean[] byAmount = {true};
        String[] drafts = {"", ""};
        Runnable update = () -> {
            double value = number(quantity), perLitre = number(price);
            double fuel = FuelEstimate.refillLitres(byAmount[0], value, perLitre);
            boolean valid = Double.isFinite(fuel) && fuel > 0 && fuel <= Float.MAX_VALUE
                    && perLitre > 0 && perLitre <= Float.MAX_VALUE;
            added.setText(valid ? String.format(Locale.getDefault(), "%.2f L", fuel) : "— L");
            save.setEnabled(valid);
            save.setAlpha(valid ? 1 : 0.45f);
        };
        android.view.View.OnClickListener changeMode = view -> {
            drafts[byAmount[0] ? 0 : 1] = quantity.getText().toString();
            byAmount[0] = view == amount;
            markChoice(amount, byAmount[0]);
            markChoice(litres, !byAmount[0]);
            quantityLabel.setText(byAmount[0] ? "Amount paid (₹)" : "Litres added");
            quantity.setText(drafts[byAmount[0] ? 0 : 1]);
            quantity.setSelection(quantity.length());
            update.run();
        };
        amount.setOnClickListener(changeMode);
        litres.setOnClickListener(changeMode);
        markChoice(amount, true);
        markChoice(litres, false);
        TextWatcher preview = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { update.run(); }
            @Override public void afterTextChanged(Editable s) {}
        };
        quantity.addTextChangedListener(preview);
        price.addTextChangedListener(preview);
        update.run();
        save.setOnClickListener(v -> {
            double perLitre = number(price);
            double fuel = FuelEstimate.refillLitres(byAmount[0], number(quantity), perLitre);
            double alertAt = number(threshold);
            if (!(alertAt > 0 && alertAt <= Integer.MAX_VALUE)) {
                threshold.setError("Enter a positive range");
                return;
            }
            double existing = -1;
            if (startingFuel != null && startingFuel.length() > 0) {
                existing = number(startingFuel);
                if (!(existing >= 0 && existing + fuel <= Float.MAX_VALUE)) {
                    startingFuel.setError("Enter a valid fuel level");
                    return;
                }
            }
            if (!(fuel > 0 && fuel <= Float.MAX_VALUE && perLitre > 0 && perLitre <= Float.MAX_VALUE)) return;
            FuelTracking.logRefill(prefs, fuel, perLitre, alertAt, existing);
            dialog.dismiss();
            refresh();
            saved.run();
        });

        presentSheet(dialog);
    }

    private LinearLayout newSheet(Dialog dialog, String title) {
        Context context = getContext();
        ScrollView scroll = new ScrollView(context);
        LinearLayout body = column(context);
        body.setPadding(dp(18), dp(14), dp(18), dp(18));
        body.setBackground(surface(PANEL, LINE, 24));
        scroll.addView(body);
        dialog.setContentView(scroll);
        body.addView(label(context, title, 25, TEXT, true));
        return body;
    }

    private void presentSheet(Dialog dialog) {
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
        window.setGravity(Gravity.BOTTOM);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        dialog.show();
        window.setLayout(MATCH_PARENT, WRAP_CONTENT);
        if (android.os.Build.VERSION.SDK_INT >= 30 && window.getInsetsController() != null) {
            window.getInsetsController().hide(android.view.WindowInsets.Type.statusBars());
        }
    }

    private EditText labeledInput(LinearLayout body, String hint, String value, String placeholder) {
        Context context = getContext();
        addSpaced(body, label(context, hint, 14, MUTED, false), 10);
        EditText field = numberField(context, value, placeholder);
        field.setContentDescription(hint);
        body.addView(field);
        return field;
    }

    private EditText numberField(Context context, String value, String hint) {
        EditText field = new EditText(context);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        field.setSingleLine();
        field.setTextColor(TEXT);
        field.setHintTextColor(MUTED);
        field.setTextSize(17);
        field.setHint(hint);
        field.setText(value);
        field.setPadding(dp(12), dp(6), dp(12), dp(6));
        field.setMinHeight(dp(48));
        field.setBackground(surface(BACK, LINE, 10));
        return field;
    }

    private void markChoice(Button button, boolean selected) {
        button.setSelected(selected);
        button.setBackground(surface(selected ? 0xff23584d : BACK, selected ? MINT : LINE, 24));
    }

    private void addSpaced(LinearLayout parent, View child, int gap) {
        LayoutParams layout = new LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        layout.topMargin = dp(gap);
        parent.addView(child, layout);
    }

    private static double number(EditText field) {
        try {
            return Double.parseDouble(field.getText().toString().trim().replace(',', '.'));
        } catch (NumberFormatException error) {
            return Double.NaN;
        }
    }

    private static String printable(float value) {
        return value == (int) value ? Integer.toString((int) value) : Float.toString(value);
    }

    private static LinearLayout column(Context context) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(VERTICAL);
        return box;
    }

    private static TextView label(Context context, String text, int size, int color, boolean bold) {
        TextView label = new TextView(context);
        label.setText(text);
        label.setTextColor(color);
        label.setTextSize(size);
        if (bold) label.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return label;
    }

    private Button button(Context context, String label, boolean primary) {
        Button button = new Button(context);
        button.setText(label);
        button.setTextSize(13);
        button.setAllCaps(false);
        button.setTextColor(primary ? BACK : MINT);
        button.setMinHeight(dp(48));
        button.setStateListAnimator(null);
        button.setBackground(surface(primary ? MINT : BACK, primary ? MINT : LINE, 16));
        return button;
    }

    private GradientDrawable surface(int fill, int border, int radius) {
        return surface(getContext(), fill, border, radius);
    }

    private static GradientDrawable surface(Context context, int fill, int border, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(fill);
        background.setCornerRadius(dp(context, radius));
        background.setStroke(dp(context, 1), border);
        return background;
    }

    private int dp(int value) { return dp(getContext(), value); }
    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static final class TankBar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float level, reserve;

        TankBar(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void update(float remaining, float capacity, double reserveLitres) {
            float next = FuelEstimate.tankFraction(remaining, capacity);
            float limit = FuelEstimate.tankFraction(reserveLitres, capacity);
            if (next == level && limit == reserve) return;
            level = next;
            reserve = limit;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float width = getWidth(), height = getHeight(), corner = height / 2;
            paint.setColor(LINE);
            canvas.drawRoundRect(0, 0, width, height, corner, corner, paint);
            span(canvas, 0, reserve * width, 0xff63383c, width, height, corner);
            span(canvas, 0, Math.min(level, reserve) * width, RED, width, height, corner);
            span(canvas, reserve * width, level * width, MINT, width, height, corner);
        }

        private void span(Canvas canvas, float from, float to, int color,
                float width, float height, float corner) {
            if (to <= from) return;
            canvas.save();
            canvas.clipRect(from, 0, to, height);
            paint.setColor(color);
            canvas.drawRoundRect(0, 0, width, height, corner, corner, paint);
            canvas.restore();
        }
    }

    private static final class FuelIcon extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        FuelIcon(Context context) {
            super(context);
            paint.setColor(MINT);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.8f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setTint(int color) {
            if (paint.getColor() == color) return;
            paint.setColor(color);
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float scale = Math.min(getWidth(), getHeight()) / 28f;
            canvas.save();
            canvas.translate((getWidth() - 24 * scale) / 2, (getHeight() - 24 * scale) / 2);
            canvas.scale(scale, scale);
            canvas.drawRoundRect(3, 2, 15, 21, 2, 2, paint);
            canvas.drawRect(6, 5, 12, 10, paint);
            canvas.drawLine(1, 21, 17, 21, paint);
            canvas.drawLine(17, 5, 22, 10, paint);
            canvas.drawLine(22, 10, 22, 17, paint);
            canvas.drawArc(16, 14, 22, 20, 0, 180, false, paint);
            canvas.drawLine(16, 17, 16, 14, paint);
            canvas.restore();
        }
    }
}
