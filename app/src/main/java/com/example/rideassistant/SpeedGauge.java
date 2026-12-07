package com.example.rideassistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Picture;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;
import android.view.animation.LinearInterpolator;

final class SpeedGauge extends View {
    private static final float START = 145, SWEEP = 250;
    private static final int LOW_MAX = 60, HIGH_MAX = 140;
    private static final int CYAN = 0xff30f2e4, AMBER = 0xffffa452, INK = 0xffe8eeef;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arc = new RectF(28, 28, 272, 272);
    private final RectF innerArc = new RectF(48, 48, 252, 252);
    private final RectF fuelArc = new RectF(15, 15, 285, 285);
    private final SpeedDigits digits = new SpeedDigits();
    private final MotionTrail needleTrail = new MotionTrail();
    private final MotionTrail scaleTrail = new MotionTrail();
    private final Typeface mono = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    private final Picture face = new Picture();
    private ValueAnimator startup;
    private final DialMotion motion = new DialMotion();
    private long lastFix = -1;
    private long fixIntervalMs = 1000;
    private boolean tracking;
    private ValueAnimator rangeMotion;
    private int max = LOW_MAX;
    private float needleScale = LOW_MAX;
    private float displayed, speed;
    private boolean snapDigits;
    private float fuelFraction = -1;
    private float reserveFraction;

    void setFuel(float remaining, float capacity, float reminderKm, float reserveMileage) {
        float fraction = remaining >= 0 && capacity > 0
                ? FuelEstimate.tankFraction(remaining, capacity) : -1;
        float reserve = capacity > 0 && reserveMileage > 0
                ? Math.min(1, reminderKm / reserveMileage / capacity) : 0;
        if (fuelFraction == fraction && reserveFraction == reserve) return;
        fuelFraction = fraction;
        reserveFraction = reserve;
        invalidate();
    }

    SpeedGauge(Context context, boolean expanded) {
        super(context);
        max = expanded ? HIGH_MAX : LOW_MAX;
        needleScale = max;
        drawFace(face.beginRecording(300, 300));
        face.endRecording();
        setContentDescription("Speedometer, 0 kilometers per hour");
    }

    void setExpanded(boolean expanded) {
        int next = expanded ? HIGH_MAX : LOW_MAX;
        if (next == max) return;
        max = next;
        drawFace(face.beginRecording(300, 300));
        face.endRecording();
        if (rangeMotion != null) rangeMotion.cancel();
        rangeMotion = ValueAnimator.ofFloat(needleScale, max);
        rangeMotion.setDuration(650);
        rangeMotion.addUpdateListener(frame -> {
            needleScale = (float) frame.getAnimatedValue();
            invalidate();
        });
        rangeMotion.start();
    }

    void setSpeed(float value, long fixTime) {
        if (fixTime < 0) {
            boolean hadReading = lastFix >= 0 || displayed != 0;
            lastFix = -1;
            fixIntervalMs = 1000;
            speed = 0;
            motion.clear();
            stopTracking();
            if (hadReading && (startup == null || !startup.isRunning())) {
                needleTrail.reset();
                snapDigits = true;
                render(0);
                setContentDescription("Speedometer, 0 kilometers per hour");
            }
            return;
        }
        if (fixTime <= lastFix) return;
        if (lastFix >= 0 && fixTime - lastFix <= 2000) {
            fixIntervalMs = (fixIntervalMs * 2 + fixTime - lastFix) / 3;
        }
        lastFix = fixTime;
        float next = Math.max(0, value);
        speed = next;
        setContentDescription("Speedometer, " + Math.round(speed) + " kilometers per hour");
        if (startup != null && startup.isRunning()) {
            if (speed <= 2) return;
            startup.cancel();
        }
        enqueueFix();
    }

    private void enqueueFix() {
        if (lastFix < 0) return;
        if (!ValueAnimator.areAnimatorsEnabled()) {
            stopTracking();
            render(speed);
            return;
        }
        long now = android.os.SystemClock.elapsedRealtime();
        motion.retarget(speed, now, displayed, fixIntervalMs);
        if (tracking) return;
        if (!motion.hasPending(now)) {
            if (displayed != speed) render(speed);
            return;
        }
        tracking = true;
        postOnAnimation(trackFrame);
    }

    private void stopTracking() {
        removeCallbacks(trackFrame);
        tracking = false;
    }

    private final Runnable trackFrame = new Runnable() {
        @Override public void run() {
            long now = android.os.SystemClock.elapsedRealtime();
            render(motion.speedAt(now));
            if (!motion.hasPending(now)) tracking = false;
            else postOnAnimation(this);
        }
    };

    void sweep() {
        stopTracking();
        motion.clear();
        if (startup != null) startup.cancel();
        needleTrail.reset();
        snapDigits = true;
        render(0);
        startup = new ValueAnimator();
        startup.setDuration(1700);
        startup.setValues(android.animation.PropertyValuesHolder.ofKeyframe("speed",
                android.animation.Keyframe.ofFloat(0f, 0),
                android.animation.Keyframe.ofFloat(0.47f, max),
                android.animation.Keyframe.ofFloat(0.53f, max),
                android.animation.Keyframe.ofFloat(1f, 0)));
        startup.setInterpolator(new LinearInterpolator());
        startup.addUpdateListener(frame -> render((float) frame.getAnimatedValue()));
        startup.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator animator) {
                cancelled = true;
            }
            @Override public void onAnimationEnd(android.animation.Animator animator) {
                if (!cancelled) enqueueFix();
            }
        });
        startup.start();
    }

    private void render(float value) {
        displayed = value;
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        if (startup != null) startup.cancel();
        stopTracking();
        if (rangeMotion != null) rangeMotion.cancel();
        needleTrail.reset();
        scaleTrail.reset();
        snapDigits = true;
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float side = Math.min(getWidth(), getHeight());
        canvas.save();
        canvas.translate((getWidth() - side) / 2, (getHeight() - side) / 2);
        canvas.scale(side / 300, side / 300);
        long now = System.nanoTime();
        boolean animate = ValueAnimator.areAnimatorsEnabled();
        boolean morphing = rangeMotion != null && rangeMotion.isRunning();
        if (morphing) {
            float wake = animate ? scaleTrail.sample(needleScale, now, 4) : 0;
            drawFace(canvas, needleScale, needleScale - wake);
        }
        else canvas.drawPicture(face);
        drawFuel(canvas);
        paint.setStyle(Paint.Style.FILL);
        float orange = orangeStart(needleScale);
        float red = redStart(needleScale);
        int needleColor = displayed >= red ? 0xfff46049 : displayed >= orange ? AMBER : CYAN;
        paint.setStrokeWidth(3);
        float degrees = START + SWEEP * Math.min(1, displayed / needleScale);
        double radians = Math.toRadians(degrees);
        float trail = animate ? needleTrail.sample(degrees, now, 11) : 0;
        if (displayed > 0) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.5f);
            paint.setColor(withOpacity(needleColor, 0.7f));
            canvas.drawArc(innerArc, START, SWEEP * Math.min(1, displayed / needleScale), false, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        if (displayed >= red) {
            paint.setColor(0x44f46049);
            paint.setStrokeWidth(12);
            ray(canvas, radians, 12, 118);
            paint.setColor(0x88f46049);
            paint.setStrokeWidth(7);
            ray(canvas, radians, 12, 118);
        }
        boolean needleMoving = Math.abs(trail) > 0.32f;
        if (needleMoving) {
            for (int sample = 4; sample > 0; sample--) {
                paint.setColor(withOpacity(needleColor, 0.23f - sample * 0.04f));
                paint.setStrokeWidth(2.8f - sample * 0.24f);
                ray(canvas, Math.toRadians(degrees - trail * sample / 4), 14, 116);
            }
        }
        paint.setColor(needleColor);
        paint.setStrokeWidth(3);
        ray(canvas, radians, 0, 118);
        paint.setColor(0xff4b5c64);
        canvas.drawCircle(150, 150, 10, paint);
        paint.setColor(0xff172228);
        canvas.drawCircle(150, 150, 8, paint);
        boolean digitsMoving = digits.draw(canvas, paint, Math.round(displayed), now, animate && !snapDigits);
        snapDigits = false;
        canvas.restore();
        if (needleMoving || digitsMoving) postInvalidateOnAnimation();
    }

    private void drawFuel(Canvas canvas) {
        if (fuelFraction < 0) return;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(5);
        paint.setColor(0xff304046);
        canvas.drawArc(fuelArc, START, SWEEP, false, paint);
        if (reserveFraction > 0) {
            paint.setColor(0xffa84d49);
            canvas.drawArc(fuelArc, START, SWEEP * reserveFraction, false, paint);
        }
        if (fuelFraction > 0) {
            paint.setColor(fuelFraction <= reserveFraction ? 0xffff8079 : CYAN);
            canvas.drawArc(fuelArc, START, SWEEP * fuelFraction, false, paint);
        }
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawFace(Canvas canvas) {
        drawFace(canvas, max, max);
    }

    private void drawFace(Canvas canvas, float scale, float trailingScale) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff10161b);
        canvas.drawCircle(150, 150, 143, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(9);
        paint.setColor(0xff23343a);
        canvas.drawArc(innerArc, START, SWEEP, false, paint);
        paint.setStrokeWidth(5);
        paint.setColor(0xff386468);
        canvas.drawArc(arc, START, SWEEP, false, paint);
        paint.setColor(AMBER);
        float orange = orangeStart(scale);
        float red = redStart(scale);
        float wide = (scale - LOW_MAX) / (HIGH_MAX - LOW_MAX);
        if (wide > 0) {
            paint.setStrokeWidth(3);
            paint.setColor(withOpacity(0xff62e39a, wide));
            canvas.drawArc(innerArc, angle(30, scale), SWEEP * 20 / scale, false, paint);
            paint.setStrokeWidth(5);
        }
        paint.setColor(AMBER);
        canvas.drawArc(arc, angle(orange, scale), SWEEP * (red - orange) / scale, false, paint);
        paint.setColor(0xfff46049);
        canvas.drawArc(arc, angle(red, scale), SWEEP * (scale - red) / scale, false, paint);
        paint.setStyle(Paint.Style.FILL);
        for (int mark = 0; mark <= scale; mark += 5) {
            boolean shared = mark <= LOW_MAX && mark % 20 == 0;
            float labelOpacity = shared ? 1 : mark <= LOW_MAX && mark % 10 == 0
                    ? 1 - wide : mark % 20 == 0 ? wide : 0;
            float edge = mark <= LOW_MAX ? 1 : Math.min(1, (scale - mark) / 8);
            if (scale == HIGH_MAX) edge = 1;
            float degrees = angle(mark, scale);
            double radians = Math.toRadians(degrees);
            int tickColor = mark >= red ? 0xfff46049 : mark >= orange ? AMBER
                    : labelOpacity > 0 ? CYAN : 0xff64858a;
            paint.setStrokeWidth(1 + 1.5f * labelOpacity);
            float trailing = angle(mark, trailingScale);
            if (Math.abs(degrees - trailing) > 0.65f) {
                paint.setColor(withOpacity(tickColor, 0.13f * edge));
                ray(canvas, Math.toRadians(degrees + (trailing - degrees) * 0.55f), 113 - 9 * labelOpacity, 121);
            }
            paint.setColor(withOpacity(tickColor, edge));
            ray(canvas, radians, 113 - 9 * labelOpacity, 121);
            if (labelOpacity * edge > 0) {
                text(canvas, Integer.toString(mark), x(radians, 91), y(radians, 91) + 4,
                        13, withOpacity(INK, labelOpacity * edge));
            }
        }
        text(canvas, "km/h", 150, 244, 15, CYAN);
        if (wide > 0) text(canvas, "ECO 30–50", 150, 266, 11, withOpacity(0xff62e39a, wide));
    }

    private static float orangeStart(float scale) { return 30 + (scale - LOW_MAX) * 70 / 80; }
    private static float redStart(float scale) { return 45 + (scale - LOW_MAX) * 75 / 80; }
    private static int withOpacity(int color, float opacity) {
        return (color & 0x00ffffff) | (Math.round(opacity * 255) << 24);
    }

    private static float angle(float value, float scale) { return START + SWEEP * value / scale; }
    private static float x(double angle, float radius) { return 150 + (float) Math.cos(angle) * radius; }
    private static float y(double angle, float radius) { return 150 + (float) Math.sin(angle) * radius; }
    private void ray(Canvas canvas, double angle, float inner, float outer) {
        canvas.drawLine(x(angle, inner), y(angle, inner), x(angle, outer), y(angle, outer), paint);
    }
    private void text(Canvas canvas, String value, float x, float y, float size, int color) {
        paint.setTypeface(mono);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(size);
        paint.setColor(color);
        canvas.drawText(value, x, y, paint);
    }
}
