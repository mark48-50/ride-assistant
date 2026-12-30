package com.example.rideassistant;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.View;

// A plain, instantly-drawn placeholder shown over slow-to-start content (an RN screen still
// booting its JS bridge, a WebView map still loading tiles) so the first frame is never a blank
// screen (ux-motion principle 16, Doherty threshold: show feedback within 100ms even when the
// real content takes longer). It shimmers gently, then fades out the moment the real content
// signals it is ready, or after a bounded fallback wait, whichever comes first.
final class Skeleton {
    private Skeleton() {}

    static View shimmer(Context context) {
        View view = new View(context);
        android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
        shape.setColor(RideTheme.line(context));
        shape.setCornerRadius(24 * context.getResources().getDisplayMetrics().density);
        view.setBackground(shape);
        ObjectAnimator pulse = ObjectAnimator.ofFloat(view, "alpha", 0.55f, 0.9f);
        pulse.setDuration(650);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.start();
        view.setTag(pulse);
        return view;
    }

    static void dismiss(View skeleton) {
        if (skeleton == null || skeleton.getVisibility() == View.GONE) return;
        Object tag = skeleton.getTag();
        if (tag instanceof ObjectAnimator) ((ObjectAnimator) tag).cancel();
        // ui-principles #8 (skeleton screens): fade into the real content over ~160ms ease-out,
        // never shift layout — this view shares the exact bounds of what replaces it underneath.
        skeleton.animate().alpha(0f).setDuration(160)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .withEndAction(() -> skeleton.setVisibility(View.GONE)).start();
    }
}
