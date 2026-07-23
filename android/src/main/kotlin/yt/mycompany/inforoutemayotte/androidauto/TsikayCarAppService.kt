package yt.mycompany.inforoutemayotte.androidauto

import android.content.pm.ApplicationInfo
import androidx.car.app.CarAppService
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator

/**
 * Service Android Auto de Tsikay (déclaré dans AndroidManifest.xml avec la
 * catégorie androidx.car.app.category.NAVIGATION).
 * Instancié par le host Android Auto quand l'utilisateur ouvre l'app
 * sur l'écran du véhicule.
 */
class TsikayCarAppService : CarAppService() {

    override fun createHostValidator(): HostValidator {
        // En debug (émulateur Desktop Head Unit), accepter tous les hosts ;
        // en release, uniquement les hosts officiels (Google Play Services).
        return if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            HostValidator.Builder(applicationContext)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build()
        }
    }

    override fun onCreateSession(): Session = TsikaySession()
}
