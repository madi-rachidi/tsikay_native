package yt.mycompany.inforoutemayotte.androidauto

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.text.SpannableString
import android.text.Spanned
import android.util.Log
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.Distance
import androidx.car.app.model.DistanceSpan
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.LocationServices
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import yt.mycompany.inforoutemayotte.driving.ActiveReport
import yt.mycompany.inforoutemayotte.driving.IncidentRepository

/**
 * Écran Android Auto : liste des incidents actifs (< 24h, approuvés),
 * triés par proximité si la localisation est disponible, sinon par date.
 * Lecture seule — conforme aux règles de distraction du conducteur.
 */
class IncidentListScreen(carContext: CarContext) : Screen(carContext) {

    private data class DisplayIncident(
        val libele: String,
        val place: String,
        val distanceKm: Double?,
        val ageMinutes: Long,
    )

    private var incidents: List<DisplayIncident>? = null // null = chargement
    private var loadFailed = false

    init {
        lifecycleScope.launch {
            try {
                if (FirebaseApp.getApps(carContext).isEmpty()) {
                    FirebaseApp.initializeApp(carContext)
                }
                incidents = loadIncidents()
            } catch (e: Exception) {
                Log.w("TsikayAuto", "Chargement incidents échoué : $e")
                loadFailed = true
                incidents = emptyList()
            }
            invalidate()
        }
    }

    private suspend fun loadIncidents(): List<DisplayIncident> {
        val db = FirebaseFirestore.getInstance()
        val reports = IncidentRepository.fetchActiveReports(db)
        if (reports.isEmpty()) return emptyList()

        val location = getLastLocation()
        val now = System.currentTimeMillis()

        val sorted: List<Pair<ActiveReport, Double?>> = reports
            .map { r ->
                val dist = if (location != null && r.lat != null && r.lng != null) {
                    IncidentRepository.haversineKm(
                        location.latitude, location.longitude, r.lat, r.lng
                    )
                } else null
                r to dist
            }
            .sortedWith(
                if (location != null) compareBy(nullsLast()) { it.second }
                else compareByDescending { it.first.timePosted }
            )

        // Résolution des libellés (types d'incidents distincts → peu de gets)
        val libeleCache = mutableMapOf<String?, String>()
        return sorted.map { (r, dist) ->
            val libele = libeleCache.getOrPut(r.libeleRefPath) {
                IncidentRepository.resolveLibele(db, r.libeleRefPath)
            }
            DisplayIncident(
                libele = libele,
                place = r.villageString.ifBlank { "Mayotte" },
                distanceKm = dist,
                ageMinutes = ((now - r.timePosted) / 60000).coerceAtLeast(0),
            )
        }
    }

    private suspend fun getLastLocation(): Location? {
        val granted = ContextCompat.checkSelfPermission(
            carContext, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        return try {
            @Suppress("MissingPermission")
            LocationServices.getFusedLocationProviderClient(carContext).lastLocation.await()
        } catch (_: Exception) {
            null
        }
    }

    override fun onGetTemplate(): Template {
        val current = incidents
        val builder = ListTemplate.Builder()
            .setTitle("Tsikay — Incidents en cours")
            .setHeaderAction(Action.APP_ICON)

        if (current == null) {
            return builder.setLoading(true).build()
        }

        val listBuilder = ItemList.Builder()
            .setNoItemsMessage(
                if (loadFailed) "Impossible de charger les incidents."
                else "Aucun incident actif. Bonne route !"
            )

        val maxRows = try {
            carContext.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        } catch (_: Exception) {
            6
        }

        current.take(maxRows).forEach { incident ->
            listBuilder.addItem(buildRow(incident))
        }

        return builder.setSingleList(listBuilder.build()).build()
    }

    private fun buildRow(incident: DisplayIncident): Row {
        val age = formatAge(incident.ageMinutes)
        val rowBuilder = Row.Builder().setTitle("${incident.libele} – ${incident.place}")

        if (incident.distanceKm != null) {
            // DistanceSpan : rendu natif de la distance par le host voiture
            val text = SpannableString("  · $age")
            text.setSpan(
                DistanceSpan.create(
                    Distance.create(incident.distanceKm, Distance.UNIT_KILOMETERS)
                ),
                0, 1, Spanned.SPAN_INCLUSIVE_INCLUSIVE
            )
            rowBuilder.addText(text)
        } else {
            rowBuilder.addText(age)
        }
        return rowBuilder.build()
    }

    private fun formatAge(minutes: Long): String = when {
        minutes < 60 -> "il y a $minutes min"
        minutes < 24 * 60 -> "il y a ${minutes / 60} h"
        else -> "il y a ${minutes / (24 * 60)} j"
    }
}
