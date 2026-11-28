package app.torann

import android.app.Application
import org.maplibre.android.MapLibre

class TorannApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Initialise MapLibre once, before any MapView is inflated.
        MapLibre.getInstance(this)
    }
}
