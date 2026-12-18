package com.example.rideassistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;
import java.util.Locale;

final class RollingDistance extends View {
    private static final long ROLL_MS = 230;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String current = "";
    private String previous = "";
    private long started;
    private double distance;
    private int direction;

    RollingDistance(Context context, int color) {
        super(context);
        paint.setColor(color);
        paint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        update(0, false);
    }

    void update(double km, boolean animate) {
        String next = String.format(Locale.getDefault(), "%,.2f", km);
        if (next.equals(current)) return;
        previous = current;
        current = next;
        started = animate && km > 0 && ValueAnimator.areAnimatorsEnabled() ? SystemClock.uptimeMillis() : 0;
        direction = km >= distance ? 1 : -1;
        distance = km;
        setContentDescription("Trip odometer, " + next + " kilometres");
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        paint.setTextSize(22 * getResources().getDisplayMetrics().scaledDensity);
        int columns = Math.max(10, current.length() + 3);
        float width = paint.measureText("0");
        if (columns * width > getWidth()) {
            paint.setTextSize(paint.getTextSize() * getWidth() / (columns * width));
            width = paint.measureText("0");
        }
        float baseline = (getHeight() - paint.ascent() - paint.descent()) / 2;
        float step = Math.min(getHeight(), paint.descent() - paint.ascent());
        float progress = started == 0 || !ValueAnimator.areAnimatorsEnabled() ? 1
                : Math.min(1, (SystemClock.uptimeMillis() - started) / (float) ROLL_MS);
        float remaining = (1 - progress) * (1 - progress);
        for (int i = 0; i < current.length(); i++) {
            String digit = current.substring(i, i + 1);
            int oldIndex = previous.length() - current.length() + i;
            float x = i * width;
            if (progress < 1 && oldIndex >= 0 && Character.isDigit(digit.charAt(0))
                    && Character.isDigit(previous.charAt(oldIndex)) && digit.charAt(0) != previous.charAt(oldIndex)) {
                canvas.save();
                canvas.clipRect(x, baseline + paint.ascent(), x + width, baseline + paint.descent());
                canvas.drawText(previous, oldIndex, oldIndex + 1, x, baseline - direction * step * (1 - remaining), paint);
                canvas.drawText(digit, x, baseline + direction * step * remaining, paint);
                canvas.restore();
            } else {
                canvas.drawText(digit, x, baseline, paint);
            }
        }
        canvas.drawText(" km", current.length() * width, baseline, paint);
        if (progress < 1) postInvalidateOnAnimation();
    }
}
