package yt.mycompany.inforoutemayotte.androidauto

import android.content.Intent
import androidx.car.app.Screen
import androidx.car.app.Session
import yt.mycompany.inforoutemayotte.driving.DrivingDetectionManager

/**
 * Session Android Auto : l'ouverture de Tsikay sur l'écran voiture est aussi
 * un signal de conduite → on alimente la même logique de rappel (rate-limitée,
 * dédupliquée avec la détection Bluetooth par le rate-limit 2h + unique work).
 */
class TsikaySession : Session() {

    override fun onCreateScreen(intent: Intent): Screen {
        DrivingDetectionManager.onDrivingDetected(carContext, "android_auto")
        return IncidentListScreen(carContext)
    }
}
