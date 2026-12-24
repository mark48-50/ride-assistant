package com.example.rideassistant;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.text.TextUtils;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutorService;
import java.util.function.BooleanSupplier;

final class T200Controller {
    static final String ACKNOWLEDGED = "T200 acknowledged the mode command";
    private static final UUID SERIAL_PORT = UUID.fromString(
            "00001101-0000-1000-8000-00805f9b34fb");
    private static final ExecutorService commands = Executors.newSingleThreadExecutor();
    private static final ScheduledExecutorService timeouts = Executors.newSingleThreadScheduledExecutor();
    private static BluetoothProfile mediaProfile, headsetProfile;
    private static boolean mediaRequested, headsetRequested;
    private static final BluetoothProfile.ServiceListener profileListener = new BluetoothProfile.ServiceListener() {
        @Override public void onServiceConnected(int profile, BluetoothProfile proxy) {
            if (profile == BluetoothProfile.A2DP) mediaProfile = proxy;
            if (profile == BluetoothProfile.HEADSET) headsetProfile = proxy;
        }

        @Override public void onServiceDisconnected(int profile) {
            if (profile == BluetoothProfile.A2DP) mediaProfile = null;
            if (profile == BluetoothProfile.HEADSET) headsetProfile = null;
        }
    };

    interface Result {
        void done(String message);
    }

    static void setPairedMode(Context context, int mode, BooleanSupplier stillRequested, Result result) {
        try {
            BluetoothDevice device = connectedT200(context);
            if (device == null) {
                result.done("Connect your realme Buds T200 first.");
                return;
            }
            setMode(device, mode, stillRequested, message -> {
                if (ACKNOWLEDGED.equals(message)) {
                    SecurePrefs.ride(context)
                            .edit().putInt("buds_mode", mode).apply();
                }
                result.done(message);
            });
        } catch (SecurityException error) {
            result.done("Allow Nearby devices in Ride Assistant first.");
        }
    }

    static boolean isConnected(Context context) {
        try {
            return connectedT200(context) != null;
        } catch (SecurityException ignored) {
            return false;
        }
    }

    static String connectedAudioName(Context context) {
        try {
            BluetoothDevice device = connectedT200(context);
            if (device == null) device = firstConnected(mediaProfile);
            if (device == null) device = firstConnected(headsetProfile);
            if (device != null) {
                String alias = Build.VERSION.SDK_INT >= 30 ? device.getAlias() : null;
                String name = TextUtils.isEmpty(alias) ? device.getName() : alias;
                return TextUtils.isEmpty(name) ? "Bluetooth audio" : name;
            }
        } catch (SecurityException missingNearbyPermission) {
            // Android can still expose the current audio outputs without Bluetooth access.
        }
        AudioDeviceInfo output = headphoneOutput(context);
        if (output == null) return "";
        CharSequence name = output.getProductName();
        return TextUtils.isEmpty(name) ? "Connected earbuds" : name.toString();
    }

    static boolean hasHeadphoneOutput(Context context) {
        return headphoneOutput(context) != null;
    }

    private static AudioDeviceInfo headphoneOutput(Context context) {
        AudioManager audio = context.getSystemService(AudioManager.class);
        for (AudioDeviceInfo output : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            switch (output.getType()) {
                case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
                case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
                case AudioDeviceInfo.TYPE_BLE_HEADSET:
                case AudioDeviceInfo.TYPE_HEARING_AID:
                case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
                case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                case AudioDeviceInfo.TYPE_USB_HEADSET:
                    return output;
                default:
                    break;
            }
        }
        return null;
    }

    private static BluetoothDevice firstConnected(BluetoothProfile profile) {
        if (profile == null) return null;
        List<BluetoothDevice> devices = profile.getConnectedDevices();
        return devices.isEmpty() ? null : devices.get(0);
    }

    private static BluetoothDevice connectedT200(Context context) {
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null || !adapter.isEnabled()) return null;
        Context app = context.getApplicationContext();
        if (!mediaRequested) mediaRequested = adapter.getProfileProxy(app, profileListener, BluetoothProfile.A2DP);
        if (!headsetRequested) headsetRequested = adapter.getProfileProxy(app, profileListener, BluetoothProfile.HEADSET);
        BluetoothDevice device = findT200(mediaProfile);
        return device != null ? device : findT200(headsetProfile);
    }

    private static BluetoothDevice findT200(BluetoothProfile profile) {
        if (profile == null) return null;
        for (BluetoothDevice device : profile.getConnectedDevices()) {
            try {
                if ("realme Buds T200".equalsIgnoreCase(device.getName())) return device;
            } catch (SecurityException denied) { return null; }
        }
        return null;
    }

    private static void setMode(BluetoothDevice buds, int mode, BooleanSupplier stillRequested, Result result) {
        commands.execute(() -> {
            if (!stillRequested.getAsBoolean()) {
                result.done("Mode request cancelled.");
                return;
            }
            try (BluetoothSocket socket = buds.createRfcommSocketToServiceRecord(SERIAL_PORT)) {
                ScheduledFuture<?> deadline = timeouts.schedule(() -> {
                    try { socket.close(); } catch (IOException ignored) { }
                }, 8, TimeUnit.SECONDS);
                try {
                    socket.connect();
                    InputStream input = socket.getInputStream();
                    socket.getOutputStream().write(new byte[] {
                        (byte) 0xAA, 7, 0, 0, 0, 1, 0x15, 0, 0
                    });
                    awaitReply(input, 0, 0x81, 0x15);
                    if (!stillRequested.getAsBoolean()) {
                        result.done("Mode request cancelled.");
                        return;
                    }
                    byte sequence = 0x16;
                    socket.getOutputStream().write(new byte[] {
                        (byte) 0xAA, 0x0A, 0, 0, 4, 4, sequence, 3, 0, 1, 1, (byte) mode
                    });
                    byte[] reply = awaitReply(input, 4, 0x84, sequence);
                    if (reply.length != 8 || reply[7] != 0) {
                        throw new IOException("Unexpected reply");
                    }
                    result.done(ACKNOWLEDGED);
                } finally {
                    deadline.cancel(false);
                }
            } catch (IOException | SecurityException error) {
                result.done("T200 mode unconfirmed: " + error.getMessage());
            }
        });
    }

    private static byte[] awaitReply(InputStream input, int group, int command, int sequence)
            throws IOException {
        while (true) {
            int marker = input.read();
            if (marker < 0) throw new IOException("Bluetooth connection closed");
            if (marker != 0xAA) continue;
            int length = input.read();
            if (length < 0) throw new IOException("Incomplete Bluetooth reply");
            if (length < 7) continue;
            byte[] body = new byte[length];
            int offset = 0;
            while (offset < body.length) {
                int count = input.read(body, offset, body.length - offset);
                if (count < 0) throw new IOException("Incomplete Bluetooth reply");
                offset += count;
            }
            if ((body[2] & 255) == group && (body[3] & 255) == command
                    && (body[4] & 255) == sequence) return body;
        }
    }
}
