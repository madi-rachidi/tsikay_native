package yt.mycompany.inforoutemayotte.driving

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Construit et poste la notification "rappel conduite" :
 * 1. Localisation background dispo → incidents dans un rayon de 10 km (nearby)
 * 2. Sinon commune connue (prefs, dupliquée par le Dart) → incidents de la commune
 * 3. Sinon, ou zéro incident → message générique "Bonne route !"
 */
class DrivingNotificationWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "TsikayDriving"
        const val INPUT_MODE = "mode"
        const val CHANNEL_ID = "driving_reminders"
        const val NOTIF_ID = 4242
        private const val NOTIF_ID_FG = 4243
        private const val CONTENT_TIMEOUT_MS = 25_000L
        private const val LOCATION_TIMEOUT_MS = 8_000L
        private const val LAST_LOCATION_MAX_AGE_MS = 10 * 60 * 1000L // 10 min
    }

    override suspend fun doWork(): Result {
        val prefs = DrivingPrefs(applicationContext)
        val mode = inputData.getString(INPUT_MODE) ?: "unknown"

        // Re-check : le rate-limit a pu être consommé entre l'enqueue et l'exécution.
        if (!prefs.isEnabled() || !prefs.canNotify(System.currentTimeMillis())) {
            return Result.success()
        }
        if (!NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()) {
            prefs.bufferEvent(
                "driving_notif_skipped",
                mapOf("reason" to "notifs_blocked", "mode" to mode)
            )
            return Result.success()
        }

        // Le worker tourne dans un process potentiellement froid, sans moteur Flutter.
        if (FirebaseApp.getApps(applicationContext).isEmpty()) {
            try {
                FirebaseApp.initializeApp(applicationContext)
            } catch (e: Exception) {
                Log.w(TAG, "Init Firebase échouée : $e")
            }
        }

        // Le try doit englober withTimeoutOrNull, pas l'inverse :
        // TimeoutCancellationException hérite de CancellationException donc de
        // Exception. Un catch(Exception) à l'intérieur attraperait le timeout et
        // le rapporterait comme "exception", en plus de bufferiser deux events.
        val content = try {
            withTimeoutOrNull(CONTENT_TIMEOUT_MS) { buildContent(prefs) }
                ?: run {
                    Log.w(TAG, "buildContent timeout, fallback générique")
                    prefs.bufferEvent(
                        "driving_notif_degraded",
                        mapOf("reason" to "timeout", "mode" to mode),
                    )
                    DrivingContentBuilder.generic()
                }
        } catch (e: CancellationException) {
            // Worker arrêté par WorkManager : ne pas notifier, ne pas bufferiser.
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "buildContent échoué, fallback générique : $e")
            prefs.bufferEvent(
                "driving_notif_degraded",
                mapOf("reason" to "exception", "mode" to mode),
            )
            DrivingContentBuilder.generic()
        }

        postNotification(content)
        prefs.recordNotified(System.currentTimeMillis())
        prefs.bufferEvent(
            "driving_notif_sent",
            mapOf(
                "mode" to mode,
                "content" to content.type,
                "count" to content.count.toString(),
                // Corrobore l'état d'auth : user_commune n'est écrit que pour un
                // utilisateur connecté. content="logged_out" AVEC commune_known=true
                // signale une lecture d'auth ratée au démarrage à froid.
                "commune_known" to (prefs.userCommune() != null).toString(),
            )
        )
        Log.d(TAG, "Notification envoyée : type=${content.type} count=${content.count}")
        return Result.success()
    }

    // ── Contenu ────────────────────────────────────────────────────────────

    private suspend fun buildContent(prefs: DrivingPrefs): NotifContent {
        val db = FirebaseFirestore.getInstance()
        val loggedIn = FirebaseAuth.getInstance().currentUser != null

        // Un seul fetch, réutilisé pour nearby / commune / total.
        val reports = IncidentRepository.fetchActiveReports(db)
        val total = reports.size

        // Déconnecté : on ne cherche même pas la localisation, le but est de
        // ramener l'utilisateur dans l'app avec le volume global.
        if (!loggedIn) {
            return DrivingContentBuilder.fallback(
                loggedIn = false, localChecked = false, total = total,
            )
        }

        // 1. Proximité (10 km)
        val location = if (hasBackgroundLocation()) getFreshLocation() else null
        if (location != null) {
            val nearby = reports.filter { r ->
                r.lat != null && r.lng != null &&
                        IncidentRepository.haversineKm(
                            location.latitude, location.longitude, r.lat, r.lng
                        ) <= IncidentRepository.NEARBY_RADIUS_KM
            }
            if (nearby.isNotEmpty()) {
                return incidentContent(db, nearby, LocalScope.NEARBY)
            }
        }

        // 2. Commune. Atteint même quand la localisation a fonctionné mais n'a
        //    rien donné : c'est ce que l'ancien retour anticipé empêchait.
        val commune = prefs.userCommune()
        if (commune != null) {
            val villages = IncidentRepository.fetchVillages(db)
            val target = IncidentRepository.normalize(commune)
            val inCommune = reports.filter { r ->
                val c = IncidentRepository.resolveCommune(r, villages) ?: return@filter false
                IncidentRepository.normalize(c) == target
            }
            if (inCommune.isNotEmpty()) {
                return incidentContent(db, inCommune, LocalScope.COMMUNE)
            }
        }

        // 3-4. Total, ou générique s'il n'y a rien du tout.
        // localChecked : on a eu un fix GPS OU on connaissait la commune. Sinon on
        // n'a rien pu vérifier et on n'affirmera rien sur la proximité.
        return DrivingContentBuilder.fallback(
            loggedIn = true,
            localChecked = location != null || commune != null,
            total = total,
        )
    }

    private suspend fun incidentContent(
        db: FirebaseFirestore,
        reports: List<ActiveReport>,
        scope: LocalScope,
    ): NotifContent {
        val newest = reports.maxByOrNull { it.timePosted }
            ?: return DrivingContentBuilder.generic()
        return DrivingContentBuilder.localIncident(
            count = reports.size,
            scope = scope,
            libele = IncidentRepository.resolveLibele(db, newest.libeleRefPath),
            place = newest.villageString,
        )
    }

    // ── Localisation ───────────────────────────────────────────────────────

    private fun hasBackgroundLocation(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            applicationContext, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val background = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                applicationContext, Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return fine && background
    }

    @Suppress("MissingPermission") // vérifié par hasBackgroundLocation()
    private suspend fun getFreshLocation(): Location? {
        val fused = LocationServices.getFusedLocationProviderClient(applicationContext)
        return try {
            val last = fused.lastLocation.await()
            val now = System.currentTimeMillis()
            if (last != null && now - last.time < LAST_LOCATION_MAX_AGE_MS) {
                last
            } else {
                withTimeoutOrNull(LOCATION_TIMEOUT_MS) {
                    fused.getCurrentLocation(
                        Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                        CancellationTokenSource().token
                    ).await()
                } ?: last // fix impossible → dernière position connue, même vieille
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Localisation indisponible : $e")
            null
        }
    }

    // ── Notification ───────────────────────────────────────────────────────

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = applicationContext.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Rappels avant la route",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerte des incidents en cours quand vous prenez la route"
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun postNotification(content: NotifContent) {
        ensureChannel()

        val launchIntent = applicationContext.packageManager
            .getLaunchIntentForPackage(applicationContext.packageName)
            ?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra("from_driving_notif", true)
            }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(resolveSmallIcon())
            .setContentTitle(content.title)
            .setContentText(content.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content.body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(applicationContext).notify(NOTIF_ID, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "POST_NOTIFICATIONS refusée : $e")
        }
    }

    private fun resolveSmallIcon(): Int {
        // Réutilise l'icône de notification de l'app (celle des push OneSignal)
        // pour un rendu cohérent. Fournie par l'app en toutes densités.
        val onesignal = applicationContext.resources.getIdentifier(
            "ic_stat_onesignal_default", "drawable", applicationContext.packageName
        )
        // Fallback très défensif (ne devrait jamais servir tant que OneSignal
        // est intégré) : icône de l'app.
        return if (onesignal != 0) onesignal else applicationContext.applicationInfo.icon
    }

    /** Requis pour setExpedited() sous API < 31 (exécution en foreground service). */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        ensureChannel()
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(resolveSmallIcon())
            .setContentTitle("Tsikay")
            .setContentText("Vérification des routes…")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .build()
        return ForegroundInfo(NOTIF_ID_FG, notification)
    }
}
