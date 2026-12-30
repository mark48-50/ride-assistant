package com.example.rideassistant;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.text.TextUtils;

/** Which earbuds or headphones are connected, read from Android's audio outputs. */
final class BudsManager {
    static String connectedAudioName(Context context) {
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
}
