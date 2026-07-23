package yt.mycompany.inforoutemayotte.driving

import android.content.Context
import android.util.Log
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf

/**
 * Point d'entrée unique de la détection de conduite.
 * Appelé par BluetoothCarReceiver (mode="bluetooth") et par la session
 * Android Auto (mode="android_auto").
 *
 * Fait uniquement les vérifications gratuites (toggle + rate-limit lus en
 * SharedPreferences) puis délègue le travail réseau/localisation à un
 * WorkManager expedited — un BroadcastReceiver n'a que ~10s de budget,
 * insuffisant pour un fix GPS + requêtes Firestore sur réseau mobile.
 */
object DrivingDetectionManager {

    private const val TAG = "TsikayDriving"
    const val WORK_NAME = "driving_notif"

    fun onDrivingDetected(context: Context, mode: String) {
        val appContext = context.applicationContext
        val prefs = DrivingPrefs(appContext)

        if (!prefs.isEnabled()) {
            Log.d(TAG, "Détection ($mode) ignorée : rappel conduite désactivé")
            prefs.bufferEvent("driving_notif_skipped", mapOf("reason" to "disabled", "mode" to mode))
            return
        }

        prefs.bufferEvent("driving_detected", mapOf("mode" to mode))

        val now = System.currentTimeMillis()
        if (!prefs.canNotify(now)) {
            val minutesAgo = (now - prefs.lastNotifiedAt()) / 60000
            Log.d(TAG, "Détection ($mode) rate-limitée (dernière notif il y a ${minutesAgo}min)")
            prefs.bufferEvent(
                "driving_notif_skipped",
                mapOf("reason" to "rate_limited", "mode" to mode)
            )
            return
        }

        Log.d(TAG, "Détection conduite ($mode) → worker de notification")
        val request = OneTimeWorkRequestBuilder<DrivingNotificationWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(workDataOf(DrivingNotificationWorker.INPUT_MODE to mode))
            .build()

        // KEEP : si un double trigger arrive (BT puis Android Auto), le premier
        // job en cours est conservé, le second est ignoré.
        WorkManager.getInstance(appContext)
            .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }
}
