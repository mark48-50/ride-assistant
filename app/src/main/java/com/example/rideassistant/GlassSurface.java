package com.example.rideassistant;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

final class GlassSurface {
    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private final MotionTrail trail = new MotionTrail();

    void drawTrack(Canvas canvas, float width, float top, float bottom) {
        pill(canvas, 1, top + 2, width - 1, bottom + 2, 0x995e7587, 0xff080e14);
        pill(canvas, 2, top, width - 2, bottom, 0xff536779, 0xff131f2c);
        pill(canvas, 3.5f, top + 1.5f, width - 3.5f, bottom - 1.5f, 0xff283e4b, 0xff101b27);
    }

    void drawThumb(Canvas canvas, float left, float top, float right, float bottom) {
        pill(canvas, left, top, right, bottom, 0xffd4edee, 0xff496c80);
        pill(canvas, left + 1.2f, top + 1.2f, right - 1.2f, bottom - 1.2f, 0xff607f91, 0xff233d50);
    }

    boolean drawWake(Canvas canvas, float x, float y, float halfWidth, float radius, int tint) {
        float length = trail.sample(x, System.nanoTime(), 22);
        if (Math.abs(length) < 0.7f) return false;
        for (int sample = 3; sample > 0; sample--) {
            float behind = x - length * sample / 3;
            paint.setColor((tint & 0xffffff) | ((22 - sample * 5) << 24));
            canvas.drawRoundRect(behind - halfWidth, y - radius, behind + halfWidth, y + radius,
                    radius, radius, paint);
        }
        return true;
    }

    void resetWake() { trail.reset(); }

    void pill(Canvas canvas, float left, float top, float right, float bottom,
            int light, int dark) {
        bounds.set(left, top, right, bottom);
        paint.setAlpha(255);
        paint.setShader(new LinearGradient(0, top, 0, bottom, light, dark, Shader.TileMode.CLAMP));
        float radius = bounds.height() / 2;
        canvas.drawRoundRect(bounds, radius, radius, paint);
        paint.setShader(null);
    }
}
