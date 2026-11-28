package app.torann.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.annotation.MainThread
import app.torann.data.MonitoringService

/**
 * Shares a single bound connection to [MonitoringService] across fragments.
 *
 * Binding alone does NOT start the service in the foreground; the service
 * promotes itself only when monitoring actually starts. (Calling
 * startForegroundService() here without a matching startForeground() was
 * the cause of the ANR dialog.)
 */
@MainThread
object ServiceConnectionManager {

    var service: MonitoringService? = null
        private set

    private var isBound = false

    /** Start monitoring as soon as the connection is up (button tapped while connecting). */
    var pendingStart = false

    fun interface Listener {
        fun onConnected(service: MonitoringService)
    }

    private val listeners = linkedSetOf<Listener>()

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val svc = (binder as MonitoringService.LocalBinder).getService()
            service = svc
            listeners.toList().forEach { it.onConnected(svc) }
            if (pendingStart) {
                pendingStart = false
                svc.startMonitoring()
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
        }
    }

    fun bind(context: Context) {
        if (isBound) return
        val ctx = context.applicationContext
        isBound = ctx.bindService(
            Intent(ctx, MonitoringService::class.java), connection, Context.BIND_AUTO_CREATE
        )
    }

    fun unbind(context: Context) {
        if (!isBound) return
        context.applicationContext.unbindService(connection)
        isBound = false
        service = null
    }

    /** Registers [listener]; invoked immediately if already connected. */
    fun addListener(listener: Listener) {
        if (listeners.add(listener)) service?.let { listener.onConnected(it) }
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }
}
