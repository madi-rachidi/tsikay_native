package yt.mycompany.inforoutemayotte.driving

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await
import java.text.Normalizer
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Accès Firestore natif aux incidents actifs et villages de Mayotte.
 * Partagé entre DrivingNotificationWorker et l'écran Android Auto.
 *
 * Schéma (voir lib/backend/schema/report_record.dart) :
 * - collection "report" : status (string), locationLatLong (GeoPoint),
 *   villageString (string), village (ref → ref_villages), time_posted,
 *   lastActivity (timestamps), reportLibele (ref → ReportName), isTest (bool)
 * - collection "ref_villages" : name, commune, latlng, is_active
 * Les deux collections sont en lecture publique (firestore.rules).
 */
data class VillageInfo(
    val name: String,
    val commune: String,
)

data class ActiveReport(
    val id: String,
    val lat: Double?,
    val lng: Double?,
    val villageString: String,
    val villageRefId: String?,
    val libeleRefPath: String?,
    val timePosted: Long,
    val lastActivity: Long,
)

object IncidentRepository {

    private const val ACTIVE_WINDOW_MS = 24 * 60 * 60 * 1000L // 24h
    const val NEARBY_RADIUS_KM = 10.0

    /**
     * Reports actifs : status == "approved" + activité < 24h + non-test.
     * La query n'utilise que l'index composite existant (status + time_posted) ;
     * les filtres 24h / isTest sont appliqués côté client (volume faible à
     * l'échelle de Mayotte, limit 100).
     */
    suspend fun fetchActiveReports(db: FirebaseFirestore): List<ActiveReport> {
        val cutoff = System.currentTimeMillis() - ACTIVE_WINDOW_MS
        val snapshot = db.collection("report")
            .whereEqualTo("status", "approved")
            .orderBy("time_posted", Query.Direction.DESCENDING)
            .limit(100)
            .get()
            .await()

        return snapshot.documents.mapNotNull { doc ->
            if (doc.getBoolean("isTest") == true) return@mapNotNull null
            val lastActivity = doc.getTimestamp("lastActivity")?.toDate()?.time
                ?: doc.getTimestamp("time_posted")?.toDate()?.time
                ?: return@mapNotNull null
            if (lastActivity < cutoff) return@mapNotNull null

            val geo = doc.getGeoPoint("locationLatLong")
            ActiveReport(
                id = doc.id,
                lat = geo?.latitude,
                lng = geo?.longitude,
                villageString = doc.getString("villageString") ?: "",
                villageRefId = doc.getDocumentReference("village")?.id,
                libeleRefPath = doc.getDocumentReference("reportLibele")?.path,
                timePosted = doc.getTimestamp("time_posted")?.toDate()?.time ?: 0L,
                lastActivity = lastActivity,
            )
        }
    }

    /** Villages de Mayotte, clé = id du document ref_villages. */
    suspend fun fetchVillages(db: FirebaseFirestore): Map<String, VillageInfo> {
        val snapshot = db.collection("ref_villages").get().await()
        return snapshot.documents.associate { doc ->
            doc.id to VillageInfo(
                name = doc.getString("name") ?: "",
                commune = doc.getString("commune") ?: "",
            )
        }
    }

    /** Libellé du type d'incident (collection ReportName, champ "name"). */
    suspend fun resolveLibele(db: FirebaseFirestore, path: String?): String {
        if (path == null) return "Incident"
        return try {
            db.document(path).get().await().getString("name") ?: "Incident"
        } catch (_: Exception) {
            "Incident"
        }
    }

    /**
     * Commune d'un report : d'abord via la référence village (robuste),
     * sinon en matchant villageString normalisé contre les noms de villages.
     */
    fun resolveCommune(report: ActiveReport, villages: Map<String, VillageInfo>): String? {
        report.villageRefId?.let { refId ->
            villages[refId]?.commune?.takeIf { it.isNotBlank() }?.let { return it }
        }
        if (report.villageString.isBlank()) return null
        val target = normalize(report.villageString)
        return villages.values
            .firstOrNull { normalize(it.name) == target }
            ?.commune
            ?.takeIf { it.isNotBlank() }
    }

    /**
     * Distance Haversine en km — port exact de la formule Dart de
     * get_nearest_village_struct.dart (12742 = 2 × rayon terrestre).
     */
    fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p = 0.017453292519943295 // pi / 180
        val a = 0.5 - cos((lat2 - lat1) * p) / 2 +
                cos(lat1 * p) * cos(lat2 * p) * (1 - cos((lon2 - lon1) * p)) / 2
        return 12742 * asin(sqrt(a))
    }

    /** Normalisation tolérante : trim + MAJUSCULES + suppression des accents. */
    fun normalize(s: String): String {
        val noAccents = Normalizer.normalize(s.trim(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return noAccents.uppercase().replace(Regex("[\\s-]+"), " ")
    }
}
