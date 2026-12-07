package com.example.rideassistant;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

final class SpeedDigits {
    private static final int[] DIGITS = {
        0x3f, 0x06, 0x5b, 0x4f, 0x66, 0x6d, 0x7d, 0x07, 0x7f, 0x6f
    };
    private static final int[][] SEGMENTS = {
        {5, 0, 27, 0, 32, 4, 27, 8, 5, 8, 0, 4},
        {33, 5, 37, 9, 37, 26, 33, 30, 29, 26, 29, 9},
        {33, 32, 37, 36, 37, 53, 33, 57, 29, 53, 29, 36},
        {5, 54, 27, 54, 32, 58, 27, 62, 5, 62, 0, 58},
        {-1, 32, 3, 36, 3, 53, -1, 57, -5, 53, -5, 36},
        {-1, 5, 3, 9, 3, 26, -1, 30, -5, 26, -5, 9},
        {5, 27, 27, 27, 32, 31, 27, 35, 5, 35, 0, 31}
    };
    private final Path[] shapes = new Path[7];
    private final RectF[] bounds = new RectF[7];
    private final float[] levels = new float[21], previous = new float[21];
    private final int[] masks = new int[3];
    private int value = -1, direction;
    private long start, duration;
    private float columns = 1, fromColumns = 1;
    private int targetColumns = 1;

    SpeedDigits() {
        for (int i = 0; i < shapes.length; i++) {
            int[] points = SEGMENTS[i];
            Path path = new Path();
            path.moveTo(points[0], points[1]);
            for (int p = 2; p < points.length; p += 2) path.lineTo(points[p], points[p + 1]);
            path.close();
            bounds[i] = new RectF();
            path.computeBounds(bounds[i], true);
            shapes[i] = path;
        }
    }

    boolean draw(Canvas canvas, Paint paint, int reading, long now, boolean animate) {
        int next = Math.min(999, Math.max(0, reading));
        if (next != value || !animate) select(next, now, animate);
        boolean moving = advance(now);
        float scale = Math.min(0.91f, 132f / (columns * 48));
        canvas.save();
        canvas.translate(150 - (24 * (columns - 1) + 16 + 48 * (3 - columns)) * scale, 164);
        canvas.scale(scale, scale);
        for (int column = 0; column < 3; column++) {
            float visible = Math.max(0, Math.min(1, columns - 2 + column));
            if (visible > 0) drawColumn(canvas, paint, column, visible);
            canvas.translate(48, 0);
        }
        canvas.restore();
        return moving;
    }

    private void select(int next, long now, boolean animate) {
        boolean first = value < 0;
        advance(now);
        System.arraycopy(levels, 0, previous, 0, levels.length);
        fromColumns = columns;
        targetColumns = next >= 100 ? 3 : next >= 10 ? 2 : 1;
        masks[0] = targetColumns == 3 ? DIGITS[next / 100] : 0;
        masks[1] = targetColumns >= 2 ? DIGITS[next / 10 % 10] : 0;
        masks[2] = DIGITS[next % 10];
        direction = Integer.compare(next, value);
        value = next;
        duration = !animate || first ? 0 : now - start < 34_000_000L ? 30_000_000L : 64_000_000L;
        start = now;
    }

    private boolean advance(long now) {
        float t = duration == 0 ? 1 : Math.min(1, (float) (now - start) / duration);
        float eased = t * (2 - t);
        columns = fromColumns + (targetColumns - fromColumns) * eased;
        for (int column = 0; column < 3; column++) {
            for (int segment = 0; segment < 7; segment++) {
                int at = column * 7 + segment;
                float target = (masks[column] & (1 << segment)) == 0 ? 0 : 1;
                levels[at] = previous[at] + (target - previous[at]) * eased;
            }
        }
        return t < 1;
    }

    private void drawColumn(Canvas canvas, Paint paint, int column, float visible) {
        for (int i = 0; i < shapes.length; i++) {
            float level = levels[column * 7 + i];
            if (level < 1) {
                paint.setColor(color(0x203034, visible));
                canvas.drawPath(shapes[i], paint);
            }
            if (level <= 0) continue;
            if (level < 1) {
                RectF box = bounds[i];
                float size = 0.55f + 0.45f * level;
                float blur = 4 * level * (1 - level);
                canvas.save();
                canvas.translate(0, 1.4f * direction * blur);
                canvas.scale(1, size, box.centerX(), box.centerY());
                paint.setColor(color(0x30f2e4, visible * blur * 0.16f));
                canvas.drawPath(shapes[i], paint);
                canvas.translate(0, -2.6f * direction * blur);
                paint.setColor(color(0x30f2e4, visible * level));
                canvas.drawPath(shapes[i], paint);
                canvas.restore();
            } else {
                paint.setColor(color(0x30f2e4, visible));
                canvas.drawPath(shapes[i], paint);
            }
        }
    }

    private static int color(int rgb, float alpha) {
        return rgb | (Math.round(alpha * 255) << 24);
    }
}
