package com.example.rideassistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.animation.LinearInterpolator;
import android.widget.Button;

@android.annotation.SuppressLint("AppCompatCustomView")
final class RideSlider extends Button {
    private static final float INSET = 31;
    private final GlassSurface glass = new GlassSurface();
    private final Typeface labelFont = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final float density;
    private final int touchSlop;
    private ValueAnimator spring;
    private boolean riding, tracking, dragging;
    private float progress, downX, downY, downProgress;

    RideSlider(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setBackground(null);
        setAllCaps(false);
        setStateListAnimator(null);
        setText("Slide right to start");
    }

    void setRiding(boolean active) {
        if (active == riding) return;
        riding = active;
        setText(active ? "Slide left to end" : "Slide right to start");
        settle();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        float x = event.getX(), y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (Math.abs(x - (INSET + span() * progress) * density) > 35 * density) return false;
                if (spring != null) spring.cancel();
                tracking = true;
                downX = x;
                downY = y;
                downProgress = progress;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) return false;
                if (!dragging && Math.abs(x - downX) > touchSlop
                        && Math.abs(x - downX) > Math.abs(y - downY)) {
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (dragging) {
                    progress = clamp(downProgress + (x - downX) / (span() * density));
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (!tracking) return false;
                boolean commit = dragging && (riding ? progress <= 0.14f : progress >= 0.86f);
                tracking = dragging = false;
                if (commit) performClick();
                settle();
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                tracking = dragging = false;
                settle();
                return true;
            default:
                return tracking;
        }
    }

    private void settle() {
        if (spring != null) spring.cancel();
        float start = progress, target = riding ? 1 : 0;
        if (start == target || !ValueAnimator.areAnimatorsEnabled()) {
            if (start != target) glass.resetWake();
            progress = target;
            invalidate();
            return;
        }
        spring = ValueAnimator.ofFloat(0, 1);
        spring.setInterpolator(new LinearInterpolator());
        spring.setDuration(270);
        spring.addUpdateListener(frame -> {
            progress = start + (target - start) * GlassMotion.settle(frame.getAnimatedFraction());
            invalidate();
        });
        spring.start();
    }

    private float span() { return Math.max(1, getWidth() / density - 2 * INSET); }

    private static float clamp(float value) { return Math.max(0, Math.min(1, value)); }

    @Override protected void onDraw(Canvas canvas) {
        float width = getWidth() / density, y = getHeight() / density / 2;
        float x = INSET + span() * Math.max(-0.017f, Math.min(1.017f, progress));
        float travel = riding ? 1 - clamp(progress) : clamp(progress);
        float puck = 21 + (float) Math.sin(Math.PI * clamp(progress)) * 5.8f;
        Paint paint = glass.paint;
        boolean ending = riding && travel > .55f;
        int light = ending ? 0xffc87167 : 0xff31ead2;
        int dark = ending ? 0xff6d342e : 0xff15715d;
        int accent = ending ? 0xffffa99d : 0xffa1ffe1;
        canvas.save();
        canvas.scale(density, density);
        glass.drawTrack(canvas, width, y - 24, y + 24);
        glass.pill(canvas, 3.5f, y - 22.5f, width - 3.5f, y + 22.5f,
                ending ? 0xff522d32 : 0xff153f39, ending ? 0xff281c23 : 0xff152725);
        canvas.save();
        if (riding) canvas.clipRect(x - 4, y - 24, width, y + 24);
        else canvas.clipRect(0, y - 24, x + 4, y + 24);
        int trailAlpha = Math.min(215, Math.round(650 * travel)) << 24;
        glass.pill(canvas, 3.5f, y - 22.5f, width - 3.5f, y + 22.5f,
                trailAlpha | (light & 0xffffff), trailAlpha | (dark & 0xffffff));
        canvas.restore();
        paint.setTypeface(labelFont);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(16);
        paint.setColor(0xffe3f9f4);
        paint.setAlpha(Math.round(255 * (1 - travel)));
        canvas.drawText(getText().toString(), width / 2, y - (paint.ascent() + paint.descent()) / 2, paint);
        if (ValueAnimator.areAnimatorsEnabled() && glass.drawWake(canvas, x, y, puck, puck, accent)) {
            postInvalidateOnAnimation();
        }
        glass.pill(canvas, x - puck, y - puck, x + puck, y + puck, accent, dark);
        glass.pill(canvas, x - puck + 1.5f, y - puck + 1.5f,
                x + puck - 1.5f, y + puck - 1.5f, light, dark);
        paint.setColor(ending ? 0xfff1fff9 : 0xff09241f);
        paint.setStrokeWidth(2.5f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        float direction = riding ? -1 : 1;
        canvas.drawLine(x - direction * 3, y - 6, x + direction * 3, y, paint);
        canvas.drawLine(x + direction * 3, y, x - direction * 3, y + 6, paint);
        canvas.restore();
    }

    @Override protected void onDetachedFromWindow() {
        if (spring != null) spring.cancel();
        glass.resetWake();
        tracking = dragging = false;
        progress = riding ? 1 : 0;
        super.onDetachedFromWindow();
    }
}
