package com.example.rideassistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.SystemClock;
import android.os.Handler;
import android.os.Looper;
import android.database.ContentObserver;
import android.provider.Settings;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import com.airbnb.lottie.LottieAnimationView;
import com.airbnb.lottie.LottieDrawable;
import com.airbnb.lottie.LottieProperty;
import com.airbnb.lottie.SimpleColorFilter;
import com.airbnb.lottie.model.KeyPath;
import com.airbnb.lottie.value.LottieValueCallback;

/** A shared, lazy native Lottie view. Asset compositions are cached by Lottie under their asset filename. */
final class AnimatedIcon extends LottieAnimationView {
    static final int MINT = 0xff31ead2, MUTED = 0xffadbdba, RED = 0xffff6768;
    private static final PathInterpolator EASE_OUT = new PathInterpolator(0.16f, 1, 0.3f, 1);
    private static final String PREFS = "ride_speed";
    private static final String ANIMATE_ICONS = "animate_icons";
    private static final Set<AnimatedIcon> INSTANCES =
            Collections.newSetFromMap(new WeakHashMap<>());
    private final IconConfig config;
    private final LottieValueCallback<android.graphics.ColorFilter> tint = new LottieValueCallback<>();
    private boolean requested, loaded, busy, visible, stateful, active, continuous;
    private int color;
    private long lastCue = Long.MIN_VALUE / 2;
    private ValueAnimator transition;
    private ValueAnimator statePulse;
    private final ContentObserver animationSettings = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) { updateLoop(); }
    };

    AnimatedIcon(Context context, IconConfig config, int color) {
        super(context);
        INSTANCES.add(this);
        this.config = config;
        continuous = config.id != null;
        setScaleType(ImageView.ScaleType.FIT_CENTER);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setImageResource(config.fallback);
        setIconColor(color);
        addLottieOnCompositionLoadedListener(composition -> {
            loaded = true;
            setImageTintList(null);
            addValueCallback(new KeyPath("**"), LottieProperty.COLOR_FILTER, tint);
            restoreFrame();
            updateLoop();
        });
        setFailureListener(error -> {
            loaded = false;
            updateFallback();
        });
    }

    static boolean animationsEnabled(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(ANIMATE_ICONS, true);
    }

    static boolean setAnimationsEnabled(Context context, boolean enabled) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!prefs.edit().putBoolean(ANIMATE_ICONS, enabled).commit()) return false;
        for (AnimatedIcon icon : new java.util.ArrayList<>(INSTANCES)) {
            if (icon == null) continue;
            if (icon.transition != null) icon.transition.cancel();
            icon.animate().cancel();
            icon.updateLoop();
        }
        return true;
    }

    void setIconColor(int value) {
        if (value == color) return;
        color = value;
        tint.setValue(new SimpleColorFilter(value));
        if (!loaded) setImageTintList(ColorStateList.valueOf(value));
        invalidate();
    }

    void action(String label, OnClickListener listener) {
        setContentDescription(label);
        setTooltipText(label);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setFocusable(true);
        setBackground(actionBackground());
        setOnClickListener(view -> {
            if (!isEnabled()) return;
            cue();
            listener.onClick(view);
        });
    }

    static RippleDrawable actionBackground() {
        GradientDrawable outline = new GradientDrawable();
        outline.setColor(0x2231ead2);
        outline.setCornerRadius(100);
        outline.setStroke(2, MINT);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, outline);
        states.addState(new int[0], new android.graphics.drawable.ColorDrawable(0x00000000));
        return new RippleDrawable(ColorStateList.valueOf(0x3331ead2), states, null);
    }

    void cue() {
        long now = SystemClock.uptimeMillis();
        if (!motionAllowed() || stateful || busy || continuous || config.durationMs == 0
                || now - lastCue < config.durationMs) return;
        lastCue = now;
        if (loaded) {
            setRepeatCount(0);
            setSpeed(getComposition().getDuration() / config.durationMs);
            playAnimation();
        } else if (config.id == null) {
            setAlpha(0.72f);
            animate().alpha(1f).setDuration(config.durationMs).setInterpolator(EASE_OUT).start();
        }
    }

    void showState(boolean on, boolean animate) {
        boolean changed = !stateful || active != on;
        if (isAnimating()) cancelAnimation();
        setRepeatCount(0);
        stateful = true;
        active = on;
        updateStatePulse();
        if (!changed) return;
        if (transition != null) transition.cancel();
        if (!loaded) {
            if (!requested) updateFallback();
            return;
        }
        float end = stateProgress();
        if (!animate || !motionAllowed()) {
            setProgress(end);
            return;
        }
        transition = ValueAnimator.ofFloat(getProgress(), end);
        transition.setInterpolator(EASE_OUT);
        transition.setDuration(config.durationMs);
        transition.addUpdateListener(frame -> setProgress((float) frame.getAnimatedValue()));
        transition.start();
    }

    void setBusy(boolean value) {
        if (busy == value) return;
        busy = value;
        updateLoop();
    }

    void setContinuous(boolean value) {
        if (continuous == value) return;
        continuous = value;
        updateLoop();
    }

    private void updateLoop() {
        if (!loaded) return;
        if ((busy && config.canLoop || continuous && !stateful) && motionAllowed()) {
            setRepeatCount(LottieDrawable.INFINITE);
            setRepeatMode(com.airbnb.lottie.LottieDrawable.RESTART);
            setSpeed(getComposition().getDuration() / Math.max(1050, config.durationMs * 4));
            if (!isAnimating()) playAnimation();
        } else {
            cancelAnimation();
            setRepeatCount(0);
            restoreFrame();
        }
        updateStatePulse();
    }

    private void updateStatePulse() {
        if (!stateful || !continuous || !motionAllowed()) {
            if (statePulse != null) statePulse.cancel();
            statePulse = null;
            setScaleX(1f);
            setScaleY(1f);
            return;
        }
        // Stateful artwork already animates its own transition. A generic zoom pulse
        // would obscure the switch/play state and does not describe the icon's action.
    }

    private boolean motionAllowed() {
        return animationsEnabled(getContext()) && visible && isShown()
                && isAttachedToWindow() && ValueAnimator.areAnimatorsEnabled();
    }

    private void restoreFrame() {
        setProgress(stateProgress());
        setAlpha(1f);
    }

    private float stateProgress() {
        if (!stateful) return 0f;
        // The toggle artwork ends with its thumb on the right. The play/pause clip starts at pause.
        return active == (config == IconConfig.ADAPTIVE) ? 1f : 0f;
    }

    private void updateFallback() {
        int drawable = config.fallback;
        if (stateful && active) {
            if (config == IconConfig.PLAY_PAUSE) drawable = android.R.drawable.ic_media_pause;
            if (config == IconConfig.ADAPTIVE) drawable = android.R.drawable.checkbox_on_background;
        }
        setImageResource(drawable);
        setImageTintList(ColorStateList.valueOf(color));
    }

    @Override public void onVisibilityAggregated(boolean shown) {
        super.onVisibilityAggregated(shown);
        visible = shown;
        if (config == null) return;
        if (shown && !requested && config.id != null) {
            requested = true;
            setAnimation("useanimations/" + config.id + ".json");
        }
        if (!shown) {
            if (transition != null) transition.cancel();
            if (statePulse != null) statePulse.cancel();
            statePulse = null;
            animate().cancel();
            if (loaded) {
                cancelAnimation();
                restoreFrame();
            }
        }
        updateLoop();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getContext().getContentResolver().registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false, animationSettings);
        updateLoop();
    }

    @Override protected void onDetachedFromWindow() {
        getContext().getContentResolver().unregisterContentObserver(animationSettings);
        if (statePulse != null) statePulse.cancel();
        statePulse = null;
        cancelAnimation();
        super.onDetachedFromWindow();
    }
}
