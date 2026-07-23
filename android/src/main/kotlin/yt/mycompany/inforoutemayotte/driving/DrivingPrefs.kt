package yt.mycompany.inforoutemayotte.driving

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Accès aux préférences partagées Dart ↔ Kotlin.
 *
 * Le plugin Flutter `shared_preferences` (API héritée SharedPreferences.getInstance())
 * écrit dans le fichier Android "FlutterSharedPreferences" avec le préfixe "flutter."
 * sur chaque clé. On lit/écrit le même fichier pour que le Dart puisse piloter le
 * toggle et lire le buffer d'events sans MethodChannel.
 *
 * ⚠️ Côté Dart : ne JAMAIS migrer ces clés vers SharedPreferencesAsync (backend
 * DataStore) — le natif ne les verrait plus.
 */
class DrivingPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)

    companion object {
        const val KEY_ENABLED = "flutter.driving_notif_enabled"
        const val KEY_LAST_TS = "flutter.last_driving_notif_ts"
        const val KEY_COMMUNE = "flutter.user_commune"
        const val KEY_EVENT_BUFFER = "flutter.native_event_buffer"
        const val RATE_LIMIT_MS = 2 * 60 * 60 * 1000L // 2 heures
        private const val EVENT_BUFFER_CAP = 50
    }

    /** Toggle utilisateur (futur réglage Flutter). Absent = activé par défaut. */
    fun isEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, true)

    /** true si la dernière notification date de plus de 2h. */
    fun canNotify(now: Long): Boolean = now - lastNotifiedAt() >= RATE_LIMIT_MS

    fun lastNotifiedAt(): Long = prefs.getLong(KEY_LAST_TS, 0L)

    /** commit() synchrone : le process du worker peut mourir juste après. */
    fun recordNotified(now: Long) {
        prefs.edit().putLong(KEY_LAST_TS, now).commit()
    }

    /** Commune de l'utilisateur (MAJUSCULES), dupliquée depuis Firestore par le Dart. */
    fun userCommune(): String? = prefs.getString(KEY_COMMUNE, null)?.takeIf { it.isNotBlank() }

    /**
     * Bufferise un event analytics : le process natif n'a pas de SDK PostHog
     * initialisé, donc on stocke en JSON et le Dart rejoue tout au prochain
     * lancement via la custom action flushNativeEvents().
     */
    fun bufferEvent(event: String, props: Map<String, String>) {
        try {
            val array = try {
                JSONArray(prefs.getString(KEY_EVENT_BUFFER, null) ?: "[]")
            } catch (_: Exception) {
                JSONArray()
            }
            if (array.length() >= EVENT_BUFFER_CAP) return
            val entry = JSONObject().apply {
                put("event", event)
                put("props", JSONObject(props as Map<*, *>))
                put("ts", System.currentTimeMillis())
            }
            array.put(entry)
            prefs.edit().putString(KEY_EVENT_BUFFER, array.toString()).commit()
        } catch (_: Exception) {
            // L'analytics ne doit jamais faire échouer la feature.
        }
    }
}
