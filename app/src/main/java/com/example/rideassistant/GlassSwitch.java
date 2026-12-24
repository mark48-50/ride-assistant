package com.example.rideassistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.LinearInterpolator;
import android.widget.Button;

@android.annotation.SuppressLint("AppCompatCustomView")
final class GlassSwitch extends Button {
    private final GlassSurface glass = new GlassSurface();
    private final Typeface labelFont = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final String onLabel, offLabel, description;
    private ValueAnimator transition;
    private float position = 1, stretch;

    GlassSwitch(Context context, String onLabel, String offLabel, String description) {
        super(context);
        this.onLabel = onLabel;
        this.offLabel = offLabel;
        this.description = description;
        setBackground(null);
        setAllCaps(false);
        setStateListAnimator(null);
    }

    void setSwitchOn(boolean on, boolean animate) {
        setSelected(on);
        setText(on ? onLabel : offLabel);
        setContentDescription(description + ", " + getText());
        if (transition != null) transition.cancel();
        float destination = on ? 0 : 1;
        if (!animate || !ValueAnimator.areAnimatorsEnabled()) {
            glass.resetWake();
            position = destination;
            stretch = 0;
            invalidate();
            return;
        }
        float start = position;
        float distance = destination - start;
        float initialStretch = stretch;
        transition = ValueAnimator.ofFloat(0, 1);
        transition.setInterpolator(new LinearInterpolator());
        transition.setDuration(230);
        transition.addUpdateListener(frame -> {
            float time = frame.getAnimatedFraction();
            position = start + distance * GlassMotion.settle(time);
            float motion = Math.abs(distance) * (float) (Math.abs(Math.sin(11 * time)) * Math.exp(-4 * time));
            float remaining = 1 - time;
            float carried = initialStretch * remaining * remaining * remaining;
            stretch = Math.max(motion, carried);
            invalidate();
        });
        transition.start();
    }

    @Override protected void onDraw(Canvas canvas) {
        float density = getResources().getDisplayMetrics().density;
        float w = getWidth() / density, h = getHeight() / density;
        float top = (h - 37) / 2, bottom = top + 37;
        canvas.save();
        canvas.scale(density, density);
        glass.drawTrack(canvas, w, top, bottom);

        float x = 21 + (w - 42) * position;
        float centerY = h / 2;
        // Split the labels at the thumb's center and draw them under its opaque curved edge.
        Paint paint = glass.paint;
        paint.setTypeface(labelFont);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(12);
        paint.setColor(0xffe8ffff);
        float baseline = centerY - (paint.ascent() + paint.descent()) / 2;
        canvas.save();
        canvas.clipRect(0, top, x, bottom);
        canvas.drawText(offLabel, 42, baseline, paint);
        canvas.restore();
        canvas.save();
        canvas.clipRect(x, top, w, bottom);
        canvas.drawText(onLabel, w - 42, baseline, paint);
        canvas.restore();

        float edge = 14 + stretch * 10;
        float radius = 14 - stretch * 2.5f;
        if (glass.drawWake(canvas, x, centerY, edge, radius, 0xff8af6e8)) postInvalidateOnAnimation();
        glass.drawThumb(canvas, x - edge, centerY - radius, x + edge, centerY + radius);
        paint.setColor(0xff82ffec);
        canvas.drawOval(x - 3.2f - stretch, centerY - 3.2f, x + 3.2f + stretch, centerY + 3.2f, paint);
        canvas.restore();
    }

    @Override public CharSequence getAccessibilityClassName() {
        return "android.widget.Switch";
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setCheckable(true);
        info.setChecked(isSelected());
    }

    @Override protected void onDetachedFromWindow() {
        if (transition != null) transition.cancel();
        glass.resetWake();
        position = isSelected() ? 0 : 1;
        stretch = 0;
        super.onDetachedFromWindow();
    }
}
