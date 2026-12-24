package com.example.rideassistant;

import android.content.Context;
import android.graphics.Color;
import android.widget.FrameLayout;
import com.facebook.react.uimanager.SimpleViewManager;
import com.facebook.react.uimanager.ThemedReactContext;
import com.facebook.react.uimanager.annotations.ReactProp;

/** Reuses the app's cached, bundled Lottie artwork in React Native without a JS dependency. */
final class RideLottieIconManager extends SimpleViewManager<RideLottieIconManager.IconHost> {
    @Override public String getName() { return "RideLottieIcon"; }

    @Override protected IconHost createViewInstance(ThemedReactContext context) {
        return new IconHost(context);
    }

    @ReactProp(name = "name") public void setName(IconHost view, String name) { view.setName(name); }
    @ReactProp(name = "color") public void setColor(IconHost view, String color) { view.setColor(color); }
    @ReactProp(name = "loop") public void setLoop(IconHost view, boolean loop) { view.setLoop(loop); }

    static final class IconHost extends FrameLayout {
        private IconConfig config = IconConfig.GPS;
        private AnimatedIcon icon;
        private int color = AnimatedIcon.MINT;
        private boolean loop = true;

        IconHost(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            replaceIcon();
        }

        void setName(String name) {
            IconConfig next;
            try { next = IconConfig.valueOf(name); }
            catch (IllegalArgumentException | NullPointerException ignored) { next = IconConfig.GPS; }
            if (next == config) return;
            config = next;
            replaceIcon();
        }

        void setColor(String value) {
            if (value == null) return;
            try { color = Color.parseColor(value); }
            catch (IllegalArgumentException ignored) { return; }
            icon.setIconColor(color);
        }

        void setLoop(boolean value) {
            loop = value;
            icon.setContinuous(value);
        }

        private void replaceIcon() {
            removeAllViews();
            icon = new AnimatedIcon(getContext(), config, color);
            icon.setContinuous(loop);
            addView(icon, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }
    }
}
