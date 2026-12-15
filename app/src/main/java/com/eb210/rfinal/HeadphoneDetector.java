package com.eb210.rfinal;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;

/** 判斷目前有沒有接耳機(有線、USB、藍牙都算)，用來決定環境太吵時要不要提醒戴耳機。 */
final class HeadphoneDetector {

    /** 沒接耳機時的輸出裝置名稱。 */
    static final String SPEAKER = "手機喇叭";

    private HeadphoneDetector() {
    }

    static boolean isHeadphoneConnected(Context context) {
        AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) {
            return false;
        }
        for (AudioDeviceInfo device : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            switch (device.getType()) {
                case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
                case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
                case AudioDeviceInfo.TYPE_USB_HEADSET:
                case AudioDeviceInfo.TYPE_BLE_HEADSET:
                    return true;
                default:
                    break;
            }
        }
        return false;
    }

    /** 目前聲音從哪裡出來，跟聽力測試結果一起記錄(換輸出裝置量到的聽閾不能互相比較)。
     * 藍牙耳機附上型號：不同耳機的頻率響應差很多，基準必須對應到同一副耳機。 */
    static String describeOutput(Context context) {
        AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) {
            return "未知";
        }
        for (AudioDeviceInfo device : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            switch (device.getType()) {
                case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
                    return "有線耳機";
                case AudioDeviceInfo.TYPE_USB_HEADSET:
                    return "USB 耳機";
                case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
                case AudioDeviceInfo.TYPE_BLE_HEADSET:
                    return "藍牙耳機（" + device.getProductName() + "）";
                default:
                    break;
            }
        }
        return SPEAKER;
    }
}
