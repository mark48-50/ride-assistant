package com.example.rideassistant;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.session.MediaSessionManager;
import android.location.LocationManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.provider.Settings;
import android.widget.Button;

final class RideSetup {
    private final Activity activity;
    private ThemedSheet sheet;
    private Button location, devices, notifications, music, locationSetting, wifiSetting;

    RideSetup(Activity activity) {
        this.activity = activity;
    }

    void offerFirstRun() {
        android.content.SharedPreferences settings = activity.getSharedPreferences("ride_setup", Activity.MODE_PRIVATE);
        if (settings.getBoolean("seen", false)) return;
        settings.edit().putBoolean("seen", true).apply();
        show();
    }

    void show() {
        if (sheet != null && sheet.isShowing()) {
            refresh();
            return;
        }
        sheet = new ThemedSheet(activity, "Set up Ride Assistant");
        sheet.message("An active ride keeps tracking in the background. Allow notifications for ride controls, and enable music access to control other players.");
        notifications = sheet.button("Allow notifications", false, this::requestNotifications);
        music = sheet.button("Enable music access", false,
                () -> activity.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        sheet.button("Background and app settings", false, () -> activity.startActivity(
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + activity.getPackageName()))));
        sheet.message("Ride tracking needs precise location with Location and Wi-Fi turned on.");
        location = sheet.button("Allow precise location", false, () -> activity.requestPermissions(
                new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 6));
        locationSetting = sheet.button("Turn on Location", false, this::openLocationSettings);
        wifiSetting = sheet.button("Turn on Wi-Fi", false, this::openWifiSettings);
        devices = sheet.button("Allow nearby devices", false, () -> activity.requestPermissions(
                new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 5));
        sheet.button("Done", true, this::close);
        refresh();
        sheet.show();
    }

    void refresh() {
        if (sheet == null) return;
        mark(location, missingLocation(), "Allow precise location", "Precise location enabled");
        mark(devices, missingDevices(), "Allow nearby devices", "Nearby devices enabled");
        mark(notifications, missingNotifications(), "Allow notifications", "Notifications enabled");
        mark(music, !musicAccess(), "Enable music access", "Music access enabled");
        mark(locationSetting, !locationEnabled(), "Turn on Location", "Location is on");
        mark(wifiSetting, !wifiEnabled(), "Turn on Wi-Fi", "Wi-Fi is on");
        sheet.sync();
    }

    void close() {
        if (sheet != null) sheet.dismiss();
    }

    boolean isShowing() { return sheet != null && sheet.isShowing(); }

    boolean locationEnabled() {
        LocationManager locations = activity.getSystemService(LocationManager.class);
        return locations != null && locations.isProviderEnabled(LocationManager.GPS_PROVIDER);
    }

    boolean wifiEnabled() {
        WifiManager wifi = activity.getApplicationContext().getSystemService(WifiManager.class);
        return wifi != null && wifi.isWifiEnabled();
    }

    void openLocationSettings() {
        activity.startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
    }

    void openWifiSettings() {
        String action = Build.VERSION.SDK_INT >= 29 ? Settings.Panel.ACTION_WIFI : Settings.ACTION_WIFI_SETTINGS;
        try {
            activity.startActivity(new Intent(action));
        } catch (android.content.ActivityNotFoundException unavailable) {
            activity.startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
        }
    }

    private boolean missingLocation() {
        return activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED;
    }

    private boolean missingDevices() {
        return Build.VERSION.SDK_INT >= 31
                && activity.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED;
    }

    private boolean missingNotifications() {
        return !activity.getSystemService(NotificationManager.class).areNotificationsEnabled();
    }

    private boolean musicAccess() {
        if (Build.VERSION.SDK_INT >= 27) {
            return activity.getSystemService(NotificationManager.class)
                    .isNotificationListenerAccessGranted(MusicPlayer.access(activity));
        }
        try {
            activity.getSystemService(MediaSessionManager.class).getActiveSessions(MusicPlayer.access(activity));
            return true;
        } catch (SecurityException missing) {
            return false;
        }
    }

    private void requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33
                && activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7);
        } else {
            activity.startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, activity.getPackageName()));
        }
    }

    private static void mark(Button button, boolean missing, String request, String granted) {
        button.setText(missing ? request : granted);
        button.setEnabled(missing);
        button.setAlpha(missing ? 1 : 0.65f);
    }
}
