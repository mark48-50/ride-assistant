package com.example.rideassistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.animation.LinearInterpolator;
import android.widget.LinearLayout;

final class BudsModeSelector extends LinearLayout {
    private final GlassSurface glass = new GlassSurface();
    private ValueAnimator slide;
    private int selected = -1, pending = -1;
    private float position, stretch, pulse;

    BudsModeSelector(Context context) {
        super(context);
        setWillNotDraw(false);
    }

    void moveTo(int index) {
        if (index == selected) return;
        if (slide != null) slide.cancel();
        int previous = selected;
        selected = index;
        if (index < 0 || previous < 0 || !ValueAnimator.areAnimatorsEnabled()) {
            glass.resetWake();
            position = index;
            stretch = 0;
            invalidate();
            return;
        }
        float start = position;
        float initialStretch = stretch;
        slide = ValueAnimator.ofFloat(0, 1);
        slide.setInterpolator(new LinearInterpolator());
        slide.setDuration(520);
        slide.addUpdateListener(frame -> {
            float time = frame.getAnimatedFraction();
            position = start + (index - start) * GlassMotion.settle(time);
            float motion = (float) (Math.abs(Math.sin(11 * time)) * Math.exp(-4 * time));
            stretch = Math.max(motion, initialStretch * (1 - time));
            invalidate();
        });
        slide.start();
    }

    void setPulse(int index, float strength) {
        if (index == pending && strength == pulse) return;
        pending = index;
        pulse = strength;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (getChildCount() == 0) return;
        float density = getResources().getDisplayMetrics().density;
        float width = getWidth() / density, centerY = getHeight() / (2 * density);
        float segmentWidth = width / getChildCount();
        canvas.save();
        canvas.scale(density, density);
        glass.drawTrack(canvas, width, centerY - 22, centerY + 22);
        if (selected >= 0) {
            float x = segmentWidth * (position + 0.5f);
            float edge = Math.min(segmentWidth / 2 - 4 + 9 * stretch, Math.min(x, width - x) - 4);
            float radius = 18 - stretch * 2.5f;
            if (glass.drawWake(canvas, x, centerY, edge, radius, 0xff8af6e8)) postInvalidateOnAnimation();
            glass.drawThumb(canvas, x - edge, centerY - radius, x + edge, centerY + radius);
        }
        if (pending >= 0) {
            Paint paint = glass.paint;
            paint.setColor(0xff30f2e4);
            paint.setAlpha(80 + Math.round(175 * pulse));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f);
            canvas.drawRoundRect(segmentWidth * pending + 4, centerY - 18,
                    segmentWidth * (pending + 1) - 4, centerY + 18, 18, 18, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setAlpha(255);
        }
        canvas.restore();
    }

    @Override protected void onDetachedFromWindow() {
        if (slide != null) slide.cancel();
        glass.resetWake();
        position = selected;
        stretch = 0;
        super.onDetachedFromWindow();
    }
}
