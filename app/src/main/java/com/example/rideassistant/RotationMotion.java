package com.example.rideassistant;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Carries the shared elements across a rotation. It draws snapshots over the window, so the live
 * views (and ride tracking) keep running underneath, and starts each one where it physically was.
 */
final class RotationMotion extends View {
    /** One element: where it is (centre, size, angle) and what it looks like. */
    static final class Shot {
        final Bitmap image;
        final float x, y, w, h, angle;
        Shot(Bitmap image, float x, float y, float w, float h, float angle) {
            this.image = image; this.x = x; this.y = y; this.w = w; this.h = h; this.angle = angle;
        }
    }

    interface Source {
        /** Visible elements of the given orientation, or null while they are not drawn yet. */
        Map<String, Shot> shots(boolean landscape);
    }

    /** While true, {@link #shot} only measures; drawing every frame is what made rotation slow. */
    private static boolean measuring;

    private static final int MOVE_MS = 300, SWAP_MS = 120, WAIT_MS = 700;
    /** Where each element sat last time, by screen and orientation: motion can start at once. */
    private final Map<String, Map<String, Shot>> seen = new java.util.HashMap<>();
    private String screen = "";
    private ValueAnimator swapAnimator;
    private float swap;
    private boolean moved, swapped;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Activity activity;
    private final Source source;
    private Map<String, Shot> from = new LinkedHashMap<>(), to;
    private ValueAnimator animator;
    private float progress;
    private int background, generation;
    private boolean running;

    RotationMotion(Activity activity, Source source) {
        super(activity);
        this.activity = activity;
        this.source = source;
    }

    /** Snapshot of a view, or of one rectangle inside it (window coordinates). */
    static Shot shot(View view, View crop) {
        View area = crop == null ? view : crop;
        if (view == null || !area.isShown() || area.getWidth() <= 0 || area.getHeight() <= 0) return null;
        int[] at = new int[2];
        area.getLocationInWindow(at);
        if (measuring) return new Shot(null, at[0] + area.getWidth() / 2f, at[1] + area.getHeight() / 2f,
                area.getWidth(), area.getHeight(), 0);
        Bitmap image = Bitmap.createBitmap(area.getWidth(), area.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        int[] origin = new int[2];
        view.getLocationInWindow(origin);
        canvas.translate(origin[0] - at[0] - view.getScrollX(), origin[1] - at[1] - view.getScrollY());
        view.draw(canvas);
        return new Shot(image, at[0] + area.getWidth() / 2f, at[1] + area.getHeight() / 2f,
                area.getWidth(), area.getHeight(), 0);
    }

    boolean isRunning() { return running; }

    /** Call before the layout changes. {@code turns} is the change in display rotation, 1 or 3. */
    void begin(boolean oldLandscape, int turns, int color, String screen) {
        if (!ValueAnimator.areAnimatorsEnabled() || (turns != 1 && turns != 3)) {
            finish();
            return;
        }
        // A second rotation mid-move starts from wherever each element is right now.
        Map<String, Shot> current = running ? current() : source.shots(oldLandscape);
        if (current == null || current.isEmpty()) return;
        if (!running) remember(screen, oldLandscape, current);
        this.screen = screen;
        stop();
        Point size = new Point();
        activity.getWindowManager().getDefaultDisplay().getRealSize(size);
        from = new LinkedHashMap<>();
        for (Map.Entry<String, Shot> entry : current.entrySet()) {
            Shot s = entry.getValue();
            float x = turns == 1 ? s.y : size.x - s.y;
            float y = turns == 1 ? size.y - s.x : s.x;
            float angle = s.angle + (turns == 1 ? -90 : 90);
            while (angle > 180) angle -= 360;
            while (angle < -180) angle += 360;
            from.put(entry.getKey(), new Shot(s.image, x, y, s.w, s.h, angle));
        }
        background = color;
        running = true;
        setAlpha(1);
        ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
        if (getParent() == null) root.addView(this, new ViewGroup.LayoutParams(-1, -1));
        else bringToFront();
        invalidate();
    }

    /** Call after the layout change: waits for the new layout to be drawn, then moves. */
    void settle(boolean landscape) {
        if (!running) return;
        await(landscape, generation, android.os.SystemClock.uptimeMillis(), null, 0);
    }

    private void remember(String screen, boolean landscape, Map<String, Shot> shots) {
        Map<String, Shot> places = new LinkedHashMap<>();
        for (Map.Entry<String, Shot> e : shots.entrySet()) {
            Shot s = e.getValue();
            places.put(e.getKey(), new Shot(null, s.x, s.y, s.w, s.h, s.angle));
        }
        seen.put(screen + landscape, places);
    }

    /** The new layout has been drawn: take its pictures and cross-fade into them. */
    private void arrive(Map<String, Shot> real, boolean landscape) {
        if (real == null) {
            fade();
            return;
        }
        remember(screen, landscape, real);
        to = real;
        if (animator == null) move(real, landscape);
        swapAnimator = ValueAnimator.ofFloat(0, 1);
        swapAnimator.setDuration(SWAP_MS);
        swapAnimator.addUpdateListener(v -> { swap = (float) v.getAnimatedValue(); invalidate(); });
        int mine = generation;
        swapAnimator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator v) {
                if (mine != generation) return;
                swapped = true;
                if (moved) fade();
            }
        });
        swapAnimator.start();
    }

    private void await(boolean landscape, int mine, long since, String last, int stable) {
        postOnAnimation(() -> {
            if (mine != generation) return;
            boolean late = android.os.SystemClock.uptimeMillis() - since > WAIT_MS;
            measuring = true;
            Map<String, Shot> found = source.shots(landscape);
            measuring = false;
            StringBuilder print = new StringBuilder();
            if (found != null) for (Map.Entry<String, Shot> e : found.entrySet()) {
                Shot s = e.getValue();
                print.append(e.getKey()).append(s.x).append(',').append(s.y).append(',')
                        .append(s.w).append(',').append(s.h).append(';');
            }
            String now = found == null ? null : print.toString();
            int same = now != null && now.equals(last) ? stable + 1 : 0;
            Map<String, Shot> known = seen.get(screen + landscape);
            // Before React has drawn, parts are missing; wait for the same set unless it stays different.
            boolean complete = found != null && (known == null || found.keySet().equals(known.keySet()) || same >= 8);
            if ((same >= 1 && complete) || (late && found != null)) arrive(source.shots(landscape), landscape);
            else if (late) fade();
            else await(landscape, mine, since, now, same);
        });
    }

    private void move(Map<String, Shot> targets, boolean landscape) {
        to = targets;
        animator = ValueAnimator.ofFloat(0, 1);
        animator.setDuration(MOVE_MS);
        animator.setInterpolator(new PathInterpolator(0.65f, 0f, 0.35f, 1f));
        animator.addUpdateListener(a -> { progress = (float) a.getAnimatedValue(); invalidate(); });
        int mine = generation;
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                if (mine != generation) return;
                moved = true;
                if (swapped) fade();
            }
        });
        animator.start();
    }

    private void fade() {
        int mine = generation;
        animate().alpha(0).setDuration(90).withEndAction(() -> { if (mine == generation) finish(); }).start();
    }

    private void stop() {
        generation++;
        animate().cancel();
        if (animator != null) animator.cancel();
        animator = null;
        if (swapAnimator != null) swapAnimator.cancel();
        swapAnimator = null;
        swap = 0;
        moved = swapped = false;
        to = null;
        progress = 0;
    }

    void finish() {
        stop();
        running = false;
        from.clear();
        if (getParent() != null) ((ViewGroup) getParent()).removeView(this);
    }

    private static float mix(float a, float b, float t) { return a + (b - a) * t; }

    /** True when the picture lies on its side, so its box on screen has width and height swapped. */
    private static boolean sideways(Shot s) { return Math.round(Math.abs(s.angle)) == 90; }

    private static float boxW(Shot s) { return sideways(s) ? s.h : s.w; }

    private static float boxH(Shot s) { return sideways(s) ? s.w : s.h; }

    private Map<String, Shot> current() {
        Map<String, Shot> now = new LinkedHashMap<>();
        for (Map.Entry<String, Shot> e : from.entrySet()) {
            Shot a = e.getValue(), b = to == null ? null : to.get(e.getKey());
            if (b == null) {
                now.put(e.getKey(), a);
                continue;
            }
            Shot seenNow = swap < .5f || b.image == null ? a : b;
            float w = mix(boxW(a), boxW(b), progress), h = mix(boxH(a), boxH(b), progress);
            now.put(e.getKey(), new Shot(seenNow.image, mix(a.x, b.x, progress), mix(a.y, b.y, progress),
                    sideways(seenNow) ? h : w, sideways(seenNow) ? w : h, seenNow.angle));
        }
        return now;
    }

    /**
     * Draws a picture inside an upright box. The box is what moves; a picture only ever sits at a
     * right angle, so nothing tilts on the way.
     */
    private void draw(Canvas canvas, Shot shot, float x, float y, float boxW, float boxH, float alpha) {
        if (alpha <= 0 || shot.image == null) return;
        paint.setAlpha(Math.round(255 * Math.min(1, alpha)));
        canvas.save();
        canvas.translate(x, y);
        canvas.rotate(shot.angle);
        float w = sideways(shot) ? boxH : boxW, h = sideways(shot) ? boxW : boxH;
        // Fit inside the box: never stretched and never cut off.
        float scale = Math.min(w / shot.image.getWidth(), h / shot.image.getHeight());
        float halfW = shot.image.getWidth() * scale / 2, halfH = shot.image.getHeight() * scale / 2;
        canvas.drawBitmap(shot.image, null, new RectF(-halfW, -halfH, halfW, halfH), paint);
        canvas.restore();
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.drawColor(background);
        List<String> keys = new ArrayList<>(from.keySet());
        if (to != null) for (String key : to.keySet()) if (!from.containsKey(key)) keys.add(key);
        float t = progress;
        for (String key : keys) {
            Shot a = from.get(key), b = to == null ? null : to.get(key);
            if (a != null && b != null) {
                float x = mix(a.x, b.x, t), y = mix(a.y, b.y, t),
                        w = mix(boxW(a), boxW(b), t), h = mix(boxH(a), boxH(b), t);
                // Until the new picture exists the old one travels; then they cross-fade.
                draw(canvas, a, x, y, w, h, b.image == null ? 1 : 1 - swap);
                draw(canvas, b, x, y, w, h, swap);
            } else if (a != null) {
                draw(canvas, a, a.x, a.y, boxW(a), boxH(a), to == null ? 1 : 1 - t * 2);
            } else {
                draw(canvas, b, b.x, b.y, boxW(b), boxH(b), t * 2 - 1);
            }
        }
    }
}
