package com.example.rideassistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Picture;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;
import android.view.animation.LinearInterpolator;

final class SpeedGauge extends View {
    private static final float START = 145, SWEEP = 250;
    private static final int LOW_MAX = DialRange.LOW, HIGH_MAX = DialRange.HIGH;
    private static final int CYAN = 0xff30f2e4, AMBER = 0xffffa452, INK = 0xffe8eeef;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arc = new RectF(28, 28, 272, 272);
    private final RectF innerArc = new RectF(48, 48, 252, 252);
    private final Typeface digits = Typeface.create("sans-serif", Typeface.BOLD);
    private final Path bezel = new Path();
    private final Picture housing = new Picture();
    private final Shader steel = new LinearGradient(140, 141, 160, 159,
            new int[]{0xff343b3a, 0xffe5eeeb, 0xff5d6564, 0xffb6c2be}, null, Shader.TileMode.CLAMP);
    private final MotionTrail needleTrail = new MotionTrail();
    private final MotionTrail scaleTrail = new MotionTrail();
    private final Typeface mono = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    private final Picture face = new Picture();
    private ValueAnimator startup;
    private final DialMotion motion = new DialMotion();
    private final DialMotion digitMotion = new DialMotion();
    private long lastFix = -1;
    private long fixIntervalMs = 1000;
    private boolean tracking;
    private ValueAnimator rangeMotion;
    private int max = LOW_MAX;
    private float needleScale = LOW_MAX;
    private float displayed, displayedDigits, speed, forecast;
    private float brakingStrength;
    private long forecastUntil;

    SpeedGauge(Context context, int range) {
        super(context);
        max = range;
        needleScale = max;
        drawHousing(housing.beginRecording(300, 300));
        housing.endRecording();
        drawFace(face.beginRecording(300, 300));
        face.endRecording();
        setContentDescription("Speedometer, 0 kilometers per hour");
    }

    void setRange(int next) {
        if (next == max) return;
        max = next;
        drawFace(face.beginRecording(300, 300));
        face.endRecording();
        if (rangeMotion != null) rangeMotion.cancel();
        if (!ValueAnimator.areAnimatorsEnabled()) {
            needleScale = max;
            invalidate();
            return;
        }
        rangeMotion = ValueAnimator.ofFloat(needleScale, max);
        rangeMotion.setDuration(460);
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
            brakingStrength = 0;
            forecastUntil = 0;
            motion.clear();
            digitMotion.clear();
            stopTracking();
            if (hadReading && (startup == null || !startup.isRunning())) {
                needleTrail.reset();
                render(0);
                setContentDescription("Speedometer, 0 kilometers per hour");
            }
            return;
        }
        if (fixTime <= lastFix) return;
        long interval = lastFix < 0 ? 0 : fixTime - lastFix;
        if (interval > 0 && interval <= 2000) {
            fixIntervalMs = (fixIntervalMs * 2 + interval) / 3;
        }
        lastFix = fixTime;
        float next = Math.max(0, value);
        brakingStrength = SpeedForecast.brakingStrength(speed, next, interval);
        forecast = SpeedForecast.target(speed, next, interval);
        forecastUntil = forecast == next ? 0 : fixTime + Math.min(1600, Math.max(700, fixIntervalMs + 200));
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
        motion.retarget(now < forecastUntil ? forecast : speed, now, displayed, fixIntervalMs, brakingStrength);
        digitMotion.retarget(speed, now, displayedDigits, fixIntervalMs, brakingStrength);
        if (tracking) return;
        if (!motion.hasPending(now) && !digitMotion.hasPending(now) && now >= forecastUntil) return;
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
            if (forecastUntil != 0 && now >= forecastUntil) {
                forecastUntil = 0;
                motion.retarget(speed, now, displayed, fixIntervalMs);
            }
            displayed = motion.speedAt(now);
            displayedDigits = digitMotion.speedAt(now);
            invalidate();
            if (!motion.hasPending(now) && !digitMotion.hasPending(now) && forecastUntil == 0) tracking = false;
            else postOnAnimation(this);
        }
    };

    void sweep() {
        stopTracking();
        motion.clear();
        digitMotion.clear();
        forecastUntil = 0;
        if (startup != null) startup.cancel();
        needleTrail.reset();
        render(0);
        if (!ValueAnimator.areAnimatorsEnabled()) {
            enqueueFix();
            return;
        }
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
        displayedDigits = value;
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        if (startup != null) startup.cancel();
        stopTracking();
        if (rangeMotion != null) rangeMotion.cancel();
        needleTrail.reset();
        scaleTrail.reset();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float side = Math.min(getWidth(), getHeight());
        canvas.save();
        canvas.translate((getWidth() - side) / 2, (getHeight() - side) / 2);
        canvas.scale(side / 300, side / 300);
        canvas.drawPicture(housing);
        long now = System.nanoTime();
        boolean animate = ValueAnimator.areAnimatorsEnabled();
        boolean morphing = rangeMotion != null && rangeMotion.isRunning();
        float red = redStart(needleScale);
        if (morphing) {
            float wake = animate ? scaleTrail.sample(needleScale, now, 4) : 0;
            drawFace(canvas, needleScale, needleScale - wake);
        }
        else canvas.drawPicture(face);
        paint.setStyle(Paint.Style.FILL);
        float orange = orangeStart(needleScale);
        int needleColor = displayed >= red ? 0xfff46049 : displayed >= orange ? AMBER : CYAN;
        drawLeds(canvas, red, orange, animate);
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
        boolean needleMoving = Math.abs(trail) > 0.32f;
        if (needleMoving) {
            for (int sample = 4; sample > 0; sample--) {
                paint.setColor(withOpacity(needleColor, 0.23f - sample * 0.04f));
                paint.setStrokeWidth(2.8f - sample * 0.24f);
                ray(canvas, Math.toRadians(degrees - trail * sample / 4), 14, 116);
            }
        }
        paint.setColor(0xfff5fff9);
        paint.setStrokeWidth(3);
        ray(canvas, radians, 0, 118);
        paint.setShader(steel);
        canvas.drawCircle(150, 150, 12, paint);
        paint.setShader(null);
        paint.setTypeface(digits);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(56);
        paint.setColor(0xfff4f7f3);
        canvas.drawText(Integer.toString(Math.round(displayedDigits)), 150, 218, paint);
        canvas.restore();
        if (needleMoving) postInvalidateOnAnimation();
    }

    private void drawFace(Canvas canvas) {
        drawFace(canvas, max, max);
    }

    private void drawHousing(Canvas canvas) {
        bezel.moveTo(118, 5);
        bezel.quadTo(150, 1, 182, 5);
        bezel.lineTo(234, 20);
        bezel.quadTo(255, 24, 265, 45);
        bezel.lineTo(288, 101);
        bezel.quadTo(303, 150, 288, 199);
        bezel.lineTo(265, 255);
        bezel.quadTo(255, 276, 234, 280);
        bezel.lineTo(182, 295);
        bezel.quadTo(150, 299, 118, 295);
        bezel.lineTo(66, 280);
        bezel.quadTo(45, 276, 35, 255);
        bezel.lineTo(12, 199);
        bezel.quadTo(-3, 150, 12, 101);
        bezel.lineTo(35, 45);
        bezel.quadTo(45, 24, 66, 20);
        bezel.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(26, 10, 270, 300,
                new int[]{0xff626966, 0xff272f30, 0xff101718}, null, Shader.TileMode.CLAMP));
        canvas.drawPath(bezel, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2);
        paint.setColor(0xff495654);
        canvas.drawPath(bezel, paint);
        paint.setStrokeWidth(1.15f);
        paint.setColor(0xff3b8479);
        canvas.drawCircle(150, 150, 134, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff0e1716);
        canvas.drawCircle(150, 150, 131, paint);
        for (float x : new float[]{47, 253}) {
            for (float y : new float[]{42, 258}) {
                paint.setColor(0xff151c1d);
                canvas.drawCircle(x, y, 6, paint);
                paint.setColor(0xff83918e);
                canvas.drawCircle(x, y - .6f, 3.8f, paint);
                paint.setColor(0xff293331);
                paint.setStrokeWidth(1.4f);
                canvas.drawLine(x - 2.3f, y + 1, x + 2.2f, y - 2.3f, paint);
            }
        }
    }

    private void drawFace(Canvas canvas, float scale, float trailingScale) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(9);
        paint.setColor(0xff23343a);
        canvas.drawArc(innerArc, START, SWEEP, false, paint);
        paint.setStrokeWidth(7);
        paint.setColor(CYAN);
        canvas.drawArc(arc, START, SWEEP, false, paint);
        paint.setColor(AMBER);
        float orange = orangeStart(scale);
        float red = redStart(scale);
        float wide = Math.min(1, (scale - LOW_MAX) / (DialRange.MID - LOW_MAX));
        if (wide > 0) {
            paint.setStrokeWidth(3);
            paint.setColor(withOpacity(0xff62e39a, wide));
            canvas.drawArc(innerArc, angle(30, scale), SWEEP * 20 / scale, false, paint);
            paint.setStrokeWidth(7);
        }
        paint.setColor(AMBER);
        canvas.drawArc(arc, angle(orange, scale), SWEEP * (red - orange) / scale, false, paint);
        paint.setColor(0xfff46049);
        canvas.drawArc(arc, angle(red, scale), SWEEP * (scale - red) / scale, false, paint);
        paint.setStyle(Paint.Style.FILL);
        float high = Math.max(0, (scale - DialRange.MID) / (HIGH_MAX - DialRange.MID));
        for (int mark = 0; mark <= scale; mark += 5) {
            float labelOpacity = mark % 20 == 0 ? 1 : mark % 10 == 0 ? 1 - high : 0;
            float edge = mark <= LOW_MAX ? 1 : Math.min(1, (scale - mark) / 8);
            if (scale == DialRange.MID || scale == HIGH_MAX) edge = 1;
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

    private long ledAlertStarted;
    private boolean ledAlert;

    private void drawLeds(Canvas canvas, float red, float orange, boolean animate) {
        float finalThreshold = needleScale;
        // Allow 2 km/h of hysteresis so GPS jitter cannot restart the blink.
        boolean warning = displayed >= finalThreshold || (ledAlert && displayed >= finalThreshold - 2);
        long now = android.os.SystemClock.uptimeMillis();
        if (warning && !ledAlert) ledAlertStarted = now;
        ledAlert = warning;
        long elapsed = now - ledAlertStarted;
        boolean blinking = warning && animate && elapsed < 1000;
        boolean bright = !blinking || elapsed % 500 < 250;
        for (int section = 0; section < 3; section++) {
            float from = section == 0 ? 0 : section == 1 ? orange : red;
            float to = section == 0 ? orange : section == 1 ? red : needleScale;
            int count = section == 0 ? 9 : 5;
            int color = section == 0 ? CYAN : section == 1 ? AMBER : 0xffff493c;
            for (int i = 0; i < count; i++) {
                float fraction = section == 2 ? i / (float) (count - 1) : i / (float) count;
                float mark = from + (to - from) * fraction;
                double angle = Math.toRadians(angle(mark, needleScale));
                boolean lit = warning ? bright : section == 2 && displayed >= mark;
                float x = x(angle, 129), y = y(angle, 129);
                paint.setColor(0xff101719);
                canvas.drawCircle(x, y, 4.6f, paint);
                if (lit) {
                    paint.setColor(withOpacity(color, .24f));
                    canvas.drawCircle(x, y, 6f, paint);
                }
                paint.setColor(lit ? color : withOpacity(color, .32f));
                canvas.drawCircle(x, y, 3.5f, paint);
            }
        }
        if (blinking) postInvalidateDelayed(250 - elapsed % 250);
    }
    private static float orangeStart(float scale) {
        return scale <= DialRange.MID ? 30 + (scale - LOW_MAX) * 25 / 30
                : 55 + (scale - DialRange.MID) * 20 / 30;
    }

    private static float redStart(float scale) {
        return scale <= DialRange.MID ? 45 + (scale - LOW_MAX) * 25 / 30
                : 70 + (scale - DialRange.MID) * 25 / 30;
    }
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
