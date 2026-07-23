package yt.mycompany.inforoutemayotte.driving

import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.util.Log

/**
 * Détecte la connexion Bluetooth à une voiture (comme Waze).
 *
 * ACTION_ACL_CONNECTED est un broadcast protégé émis par le système, présent
 * dans la liste des exceptions aux restrictions d'implicit broadcast
 * (Android 8+) : ce receiver déclaré au manifest est réveillé même app tuée.
 *
 * Sous Android 12+ (API 31), la permission runtime BLUETOOTH_CONNECT est
 * requise pour recevoir ce broadcast et lire la classe du périphérique ;
 * si elle est refusée, le broadcast n'est simplement pas délivré.
 */
class BluetoothCarReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "TsikayDriving"

        /** Action de test (adb) — acceptée uniquement en build debuggable. */
        const val ACTION_DEBUG = "yt.mycompany.inforoutemayotte.DEBUG_DRIVING"

        private fun isDebuggable(context: Context): Boolean =
            (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_DEBUG -> {
                if (isDebuggable(context)) {
                    Log.d(TAG, "Trigger DEBUG_DRIVING (adb)")
                    DrivingDetectionManager.onDrivingDetected(context, "bluetooth")
                }
                return
            }

            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                val device: BluetoothDevice? =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                if (device == null) return

                // bluetoothClass exige BLUETOOTH_CONNECT sur API 31+
                val btClass: BluetoothClass? = try {
                    device.bluetoothClass
                } catch (_: SecurityException) {
                    null
                } ?: return

                val deviceClass = btClass?.deviceClass ?: return
                val isCar = deviceClass == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO ||
                        deviceClass == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE

                // En debug, accepter aussi casques/écouteurs pour tester sans voiture.
                val isDebugAudioDevice = isDebuggable(context) &&
                        (deviceClass == BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET ||
                                deviceClass == BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES)

                Log.d(
                    TAG,
                    "BT connecté : classe=0x${Integer.toHexString(deviceClass)} " +
                            "voiture=$isCar debugAudio=$isDebugAudioDevice"
                )

                if (isCar || isDebugAudioDevice) {
                    DrivingDetectionManager.onDrivingDetected(context, "bluetooth")
                }
            }
        }
    }
}
