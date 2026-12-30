package com.example.rideassistant;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;

final class RideAbout {
    private static final String REPO_URL = "https://github.com/mark48-50/ride-assistant";
    private static final String PREVIEW_URL = "https://mark48-50.github.io/ride-assistant/";
    private static final String PRIVACY_URL = "https://github.com/mark48-50/ride-assistant/blob/Harish-React-Native/PRIVACY.md";
    private static final String TERMS_URL = "https://github.com/mark48-50/ride-assistant/blob/Harish-React-Native/TERMS.md";

    private RideAbout() {}

    static void show(Activity activity) {
        ThemedSheet sheet = new ThemedSheet(activity, "About Ride Assistant");
        sheet.message("Version " + versionLabel(activity));
        sheet.message("Ride Assistant is a native Android dashboard for motorcycle riders: "
                + "GPS speed, trip history, petrol estimates, music controls, "
                + "all on one screen.");
        sheet.message("Developer: Harish Sontakke");
        sheet.message("Support and privacy: rideassistantapp@gmail.com");
        sheet.message("\u00a9 2026 Harish Sontakke. All rights reserved.");
        sheet.button("Privacy Policy", false, () -> openUrl(activity, PRIVACY_URL));
        sheet.button("Terms of Use", false, () -> openUrl(activity, TERMS_URL));
        sheet.button("View source on GitHub", false, () -> openUrl(activity, REPO_URL));
        sheet.button("Open web preview", false, () -> openUrl(activity, PREVIEW_URL));
        sheet.button("Close", true, sheet::dismiss);
        sheet.show();
    }

    private static String versionLabel(Activity activity) {
        try {
            PackageInfo info = activity.getPackageManager()
                    .getPackageInfo(activity.getPackageName(), 0);
            long code = Build_P.code(info);
            return info.versionName + " (" + code + ")";
        } catch (PackageManager.NameNotFoundException e) {
            return "unknown";
        }
    }

    private static void openUrl(Activity activity, String url) {
        activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
    }

    private static final class Build_P {
        static long code(PackageInfo info) {
            return android.os.Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
        }
    }
}
