package com.icejung.l802translator

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

data class AudioRouteInfo(
    val bluetoothAudioConnected: Boolean,
    val connectedDeviceNames: List<String>,
    val scoOn: Boolean,
)

/**
 * Routes microphone input and TTS output through the Bluetooth headset (HFP/SCO),
 * which is how the L802-03DC smart glasses expose their mic and speakers.
 */
class BluetoothAudioRouter(context: Context) {

    private val audioManager =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    @Suppress("DEPRECATION")
    fun startSco() {
        try {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            audioManager.isBluetoothScoOn = true
            audioManager.startBluetoothSco()
        } catch (_: Exception) {
            // Fall back to the phone's own mic/speaker.
        }
    }

    @Suppress("DEPRECATION")
    fun stopSco() {
        try {
            audioManager.stopBluetoothSco()
            audioManager.isBluetoothScoOn = false
            audioManager.mode = AudioManager.MODE_NORMAL
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    fun routeInfo(): AudioRouteInfo {
        val names = try {
            audioManager
                .getDevices(AudioManager.GET_DEVICES_INPUTS or AudioManager.GET_DEVICES_OUTPUTS)
                .filter {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
                }
                .mapNotNull { it.productName?.toString()?.trim()?.takeIf { name -> name.isNotEmpty() } }
                .distinct()
        } catch (_: Exception) {
            emptyList()
        }
        val sco = try {
            audioManager.isBluetoothScoOn
        } catch (_: Exception) {
            false
        }
        return AudioRouteInfo(
            bluetoothAudioConnected = names.isNotEmpty(),
            connectedDeviceNames = names,
            scoOn = sco,
        )
    }
}
