package app.torann

import android.app.Application
import app.torann.data.SessionBackfill
import kotlinx.coroutines.runBlocking
import org.maplibre.android.MapLibre

class TorannApp : Application() {
    override fun onCreate() {
        super.onCreate()
        L10n.init(this)
        // Initialise MapLibre once, before any MapView is inflated.
        MapLibre.getInstance(this)
        Thread {
            // Demo build only: sample data (class lives in src/demo).
            if (BuildConfig.DEMO) runCatching {
                Class.forName("app.torann.demo.DemoSeeder").getMethod("seed", android.content.Context::class.java)
                    .invoke(null, this)
            }
            // One-off: derive sessions for readings recorded before sessions existed.
            runCatching { runBlocking { SessionBackfill.runOnce(this@TorannApp) } }
        }.start()
    }
}
