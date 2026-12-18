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
    private static final int BACK = 0xff0b1515, PANEL = 0xff112022, LINE = 0xff335454;
    private static final int TEXT = 0xfff3f6fc, MUTED = 0xffadb9c9, MINT = 0xff30f2e4, RED = 0xffff8079;
    private final SharedPreferences prefs;
    private final TextView range, reserve, days, fullLabel;
    private final AnimatedIcon icon;
    private final TankBar tankBar;
    private boolean lowFuel;
    private final Runnable saved;
    private String usageHistory;
    private LocalDate usageDate;
    private ZoneId usageZone;
    private double lastRidingDayKm;

    FuelPanel(Context context, SharedPreferences prefs, Runnable saved) {
        super(context);
        this.prefs = prefs;
        this.saved = saved;
        setOrientation(VERTICAL);
        setBackground(surface(PANEL, LINE, 12));
        setPadding(dp(12), dp(9), dp(12), dp(8));
        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        addView(header);
        LinearLayout reading = new LinearLayout(context);
        reading.setGravity(Gravity.CENTER_VERTICAL);
        reading.setMinimumHeight(dp(48));
        reading.setBackground(AnimatedIcon.actionBackground());
        reading.setOnClickListener(v -> showTankSettings());
        reading.setFocusable(true);
        reading.setTooltipText("Tank settings");
        header.addView(reading, new LayoutParams(0, WRAP_CONTENT, 1));
        icon = new AnimatedIcon(context, IconConfig.FUEL, TEXT);
        reading.addView(icon, new LayoutParams(dp(30), dp(34)));
        View rule = new View(context);
        rule.setBackgroundColor(LINE);
        LayoutParams ruleLayout = new LayoutParams(dp(1), dp(32));
        ruleLayout.setMarginStart(dp(7));
        ruleLayout.setMarginEnd(dp(8));
        reading.addView(rule, ruleLayout);
        LinearLayout values = column(context);
        reading.addView(values, new LayoutParams(0, WRAP_CONTENT, 1));
        range = label(context, "", 23, TEXT, true);
        reserve = label(context, "", 14, TEXT, true);
        range.setFontFeatureSettings("tnum");
        values.addView(range);
        values.addView(reserve);
        Button log = button(context, "Log refill", false);
        log.setTextColor(TEXT);
        log.setPadding(dp(12), 0, dp(12), 0);
        android.graphics.drawable.StateListDrawable outline = new android.graphics.drawable.StateListDrawable();
        outline.addState(new int[]{android.R.attr.state_focused}, surface(0xff204b49, MINT, 8));
        outline.addState(new int[0], surface(BACK, MINT, 8));
        log.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x3830f2e4), outline, null));
        header.addView(log, new LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
        log.setOnClickListener(v -> showRefill());
        days = label(context, "", 13, MUTED, false);
        addSpaced(this, days, 5);
        tankBar = new TankBar(context);
        LayoutParams barLayout = new LayoutParams(MATCH_PARENT, dp(26));
        barLayout.topMargin = dp(8);
        addView(tankBar, barLayout);
        LinearLayout labels = new LinearLayout(context);
        addSpaced(this, labels, 3);
        labels.addView(label(context, "0 L", 12, MUTED, false), new LayoutParams(0, WRAP_CONTENT, 1));
        fullLabel = label(context, "", 12, MUTED, false);
        labels.addView(fullLabel);
        refresh();
    }

    void refresh() {
        float fuel = prefs.getFloat(FuelTracking.REMAINING, -1);
        float capacity = prefs.getFloat(FuelTracking.CAPACITY, 0);
        double mileage = FuelTracking.projectedMileage(prefs);
        double km = FuelEstimate.remainingRange(fuel, mileage);
        boolean low = FuelTracking.needsRefill(prefs);
        boolean changed = lowFuel != low;
        lowFuel = low;
        String tank;
        if (fuel < 0) {
            tank = "Fuel unknown";
        } else if (capacity > 0) {
            tank = String.format(Locale.getDefault(), "%.1f / %s L", fuel, printable(capacity));
        } else {
            tank = String.format(Locale.getDefault(), "Est. %.1f L", fuel);
        }
        changed |= !tank.contentEquals(range.getText());
        if (!tank.contentEquals(range.getText())) range.setText(tank);
        String remaining = (int) Math.floor(km) + " km remaining";
        String rangeText;
        if (low) {
            rangeText = "Refill soon\n" + remaining;
        } else if (capacity <= 0) {
            rangeText = fuel < 0 ? "Set tank capacity" : remaining;
        } else {
            rangeText = fuel < 0 ? "Set fuel level" : remaining;
        }
        if (!rangeText.contentEquals(reserve.getText())) {
            reserve.setText(rangeText);
            changed = true;
        }
        String scaleEnd = capacity > 0 ? printable(capacity) + " L" : "Capacity unknown";
        if (!scaleEnd.contentEquals(fullLabel.getText())) fullLabel.setText(scaleEnd);
        updateDays(fuel, mileage);
        reserve.setTextColor(low ? RED : TEXT);
        icon.setIconColor(low ? RED : TEXT);
        if (changed && fuel >= 0) icon.cue();
        double reserveLitres = prefs.getFloat(FuelTracking.REMINDER, FuelEstimate.DEFAULT_REMINDER_KM)
                / mileage;
        tankBar.update(fuel, capacity, reserveLitres, low);
    }

    private void updateDays(double remainingLitres, double mileage) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        String history = RideStore.read(prefs);
        if (!today.equals(usageDate) || !zone.equals(usageZone) || !history.equals(usageHistory)) {
            lastRidingDayKm = FuelTracking.averageDailyKm(history, today, zone);
            usageDate = today;
            usageZone = zone;
            usageHistory = history;
        }
        double dailyKm = lastRidingDayKm;
        if (dailyKm <= 0) {
            days.setText("Distance after your first completed ride");
            return;
        }
        if (remainingLitres < 0) {
            days.setText(String.format(Locale.getDefault(), "Last riding day %.1f km", dailyKm));
            return;
        }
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

    android.os.Bundle reactState() {
        android.os.Bundle state = new android.os.Bundle();
        float fuel = prefs.getFloat(FuelTracking.REMAINING, -1);
        float capacity = prefs.getFloat(FuelTracking.CAPACITY, 0);
        state.putString("tank", range.getText().toString());
        state.putString("remaining", reserve.getText().toString());
        state.putString("days", days.getText().toString());
        state.putString("capacity", fullLabel.getText().toString());
        state.putBoolean("low", lowFuel);
        state.putDouble("fill", capacity > 0 && fuel >= 0 ? Math.min(1, fuel / capacity) : 0);
        state.putDouble("reserve", capacity > 0 ? Math.min(1,
                prefs.getFloat(FuelTracking.REMINDER, FuelEstimate.DEFAULT_REMINDER_KM)
                        / FuelTracking.projectedMileage(prefs) / capacity) : 0);
        return state;
    }

    void showTankSettings() {
        Context context = getContext();
        Dialog dialog = new Dialog(context);
        LinearLayout body = newSheet(dialog, "Tank settings");
        float knownCapacity = prefs.getFloat(FuelTracking.CAPACITY, 0);
        float knownFuel = prefs.getFloat(FuelTracking.REMAINING, -1);
        addSpaced(body, label(context, days.getText().toString(), 13, MUTED, false), 6);
        if (FuelTracking.hasRefillBaseline(prefs)) {
            String stats = String.format(Locale.getDefault(),
                    "%.1f km tracked · %.2f L used\nRange uses %.1f km/L",
                    FuelTracking.trackedKm(prefs), FuelTracking.trackedLitres(prefs),
                    FuelTracking.projectedMileage(prefs));
            addSpaced(body, label(context, stats, 14, MUTED, false), 8);
        } else if (knownFuel >= 0) {
            addSpaced(body, label(context, "Log a refill to base your range on the rides that follow.",
                    14, MUTED, false), 8);
        }
        EditText capacity = labeledInput(body, "Tank capacity (L)",
                knownCapacity > 0 ? printable(knownCapacity) : "", "Enter your usable capacity");
        EditText economy = labeledInput(body, "Steady mileage near 50 km/h (km/L)",
                printable(FuelTracking.economy(prefs)), "62.5");
        EditText fast = labeledInput(body, "Steady mileage at 70 km/h (km/L)",
                printable(FuelTracking.fast(prefs)), "55");
        EditText current = labeledInput(body, "Correct estimated tank level (L)",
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
                FuelTracking.correctTankLevel(prefs, tank, remaining);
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
        AnimatedIcon icon = new AnimatedIcon(context, IconConfig.FUEL, MINT);
        row.addView(icon, new LayoutParams(dp(context, 21), dp(context, 26)));
        if (ride.has("fuel_l")) {
            double litres = ride.optDouble("fuel_l", 0);
            double distance = ride.optDouble("distance", 0);
            tripFuelValue(row, "Petrol estimate", String.format(Locale.getDefault(), "%.2f L", litres));
            String mileage = litres > 0 && distance > 0
                    ? String.format(Locale.getDefault(), "%.1f km/L", distance / litres) : "—";
            tripFuelValue(row, "Effective mileage", mileage);
            tripFuelValue(row, "Estimated cost", String.format(Locale.getDefault(), "₹%.2f",
                    ride.optDouble("fuel_cost", 0)));
        } else {
            tripFuelValue(row, "Petrol estimate", "Unavailable");
        }
        return row;
    }

    private static void tripFuelValue(LinearLayout row, String name, String value) {
        Context context = row.getContext();
        LinearLayout col = column(context);
        col.setPadding(dp(context, 7), 0, dp(context, 2), 0);
        col.addView(label(context, name, 11, MUTED, false));
        TextView result = label(context, value, 16, TEXT, true);
        result.setSingleLine();
        result.setFontFeatureSettings("tnum");
        result.setAutoSizeTextTypeUniformWithConfiguration(11, 16, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        col.addView(result, new LayoutParams(MATCH_PARENT, dp(context, 29)));
        row.addView(col, new LayoutParams(0, WRAP_CONTENT, 1));
    }

    void showRefill() {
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
        private float remaining = -1, capacity, warning;
        private boolean low;

        TankBar(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void update(float fuel, float capacity, double reserveLitres, boolean low) {
            float warning = (float) Math.min(reserveLitres, capacity);
            if (remaining == fuel && this.capacity == capacity && this.warning == warning && this.low == low) return;
            remaining = fuel;
            this.capacity = capacity;
            this.warning = warning;
            this.low = low;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float width = getWidth(), height = getHeight();
            float density = getResources().getDisplayMetrics().density;
            float radius = 3 * density;
            paint.setColor(0xff1f3c3c);
            if (capacity <= 0 || width <= 0) {
                canvas.drawRoundRect(0, 0, width, height, radius, radius, paint);
                return;
            }
            // Group litres only when individual cells would be too small to distinguish.
            int visibleCells = Math.max(1, (int) (width / (7 * density)));
            double litresPerCell = Math.max(1, Math.ceil((double) capacity / visibleCells));
            int count = (int) Math.ceil(capacity / litresPerCell);
            float gap = 2 * density;
            double pixelsPerLitre = (width - (count - 1) * gap) / capacity;
            float notch = 0;
            for (int i = 0; i < count; i++) {
                double from = i * litresPerCell;
                double to = Math.min(from + litresPerCell, capacity);
                float left = (float) (from * pixelsPerLitre + i * gap);
                float right = (float) (to * pixelsPerLitre + i * gap);
                paint.setColor(0xff1f3c3c);
                canvas.drawRoundRect(left, 0, right, height, radius, radius, paint);
                if (remaining > from) {
                    float filled = (float) (left + (Math.min(remaining, to) - from) * pixelsPerLitre);
                    canvas.save();
                    canvas.clipRect(left, 0, filled, height);
                    paint.setColor(low ? RED : MINT);
                    canvas.drawRoundRect(left, 0, right, height, radius, radius, paint);
                    canvas.restore();
                }
                if (warning > from && warning <= to) notch = (float) (left + (warning - from) * pixelsPerLitre);
            }
            if (remaining >= 0 && warning > 0) {
                notch = Math.min(width - density, Math.max(density, notch));
                paint.setColor(RED);
                canvas.drawRoundRect(notch - density, height * .70f, notch + density, height,
                        density, density, paint);
            }
        }
    }
}
