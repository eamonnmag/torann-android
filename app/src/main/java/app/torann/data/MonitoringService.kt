package app.torann.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import app.torann.R
import app.torann.BuildConfig
import app.torann.audio.AWeighting
import app.torann.audio.SyntheticSignal
import app.torann.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max

/**
 * Captures microphone audio and converts it to dB readings.
 *
 * Lifecycle (fixes the "app not responding" dialog):
 *  - The activity only *binds* to this service. It used to call
 *    startForegroundService() on every launch without ever calling
 *    startForeground() until the user pressed Start, which makes Android
 *    raise an ANR roughly 10 s later.
 *  - The service promotes itself to the foreground only inside
 *    [startMonitoring], immediately after starting itself, and demotes /
 *    stops itself in [stopMonitoring].
 */
class MonitoringService : Service(), LocationListener {

    private val binder = LocalBinder()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Not cancelled in onDestroy, so the final session write always completes. */
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var sessionInsert: Deferred<Long>? = null
    private var sessionStartTs = 0L
    private val _finishedSession = MutableLiveData<Long>()
    /** Id of the session that just ended (emitted once per Stop). */
    val finishedSession: LiveData<Long> = _finishedSession

    private var audioRecord: AudioRecord? = null
    @Volatile private var isRecording = false
    private var recordingThread: Thread? = null

    private val _currentDecibel = MutableLiveData<Float>()
    val currentDecibel: LiveData<Float> = _currentDecibel

    private val _isMonitoring = MutableLiveData(false)
    val isMonitoring: LiveData<Boolean> = _isMonitoring

    private val _location = MutableLiveData<LocationWrapper?>()
    val location: LiveData<LocationWrapper?> = _location

    private var locationManager: LocationManager? = null
    @Volatile private var lastLocation: Location? = null

    private val _clipping = MutableLiveData(false)
    /** True while the input is hitting digital full scale: the real level is higher than shown. */
    val clipping: LiveData<Boolean> = _clipping

    // Session statistics (written on the audio thread, read on main).
    // Energy sums are kept as A-weighted mean square relative to full scale.
    @Volatile var sessionPeak = 0f; private set
    @Volatile var sessionMin = Float.NaN; private set
    @Volatile private var energySum = 0.0
    @Volatile private var energyCount = 0L

    /** Most recent Fast-weighted level (dBA), NaN when not measuring. Used to stamp notes. */
    @Volatile var latestLevel = Float.NaN; private set

    /** User calibration (dB) added on top of [BASE_OFFSET_DB]. */
    @Volatile var calibrationOffset = 0f
        private set

    /** Which capture path is in use (shown in the calibration sheet). */
    var audioSourceLabel: String = ""; private set
    var sampleRate: Int = 0; private set

    /** Energy-averaged level (LAeq) for the session, NaN if no data yet. */
    val sessionLeq: Float
        get() = if (energyCount == 0L) Float.NaN else toDb(energySum / energyCount)

    /** Highest level that can be displayed before the 16-bit input clips (full scale). */
    val maxMeasurableDb: Float get() = toDb(1.0)

    fun currentLocation(): Location? = lastLocation

    fun setCalibrationOffset(db: Float) {
        calibrationOffset = db
        Settings.setCalibrationOffset(this, db)
    }

    private fun toDb(meanSquare: Double): Float =
        (10 * log10(meanSquare) + BASE_OFFSET_DB + calibrationOffset).toFloat().coerceIn(0f, 160f)

    private var fastMs = -1.0

    // Warm-up: skip the first chunks while the mic and the A-weighting filter settle
    // (start-up samples are near-silent and produced bogus ~1 dB minimums).
    private var warmupChunks = 0
    private val WARMUP_CHUNKS = 5 // 5 × 100 ms

    // 1-second history for the session timeline (Leq and Fast max per second)
    private val secLeq = ArrayList<Float>()
    private val secMax = ArrayList<Float>()
    private var secMsSum = 0.0
    private var secChunks = 0
    private var secPeakDb = Float.NEGATIVE_INFINITY
    private var intervalSum = 0.0
    private var intervalChunks = 0
    private var lastStoreTs = 0L
    private var lastEmitTs = 0L
    private var lastNotifyTs = 0L
    private var clippedSinceEmit = false

    companion object {
        private const val TAG = "MonitoringService"
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "torann_monitoring"
        private val SAMPLE_RATES = intArrayOf(48000, 44100)
        private const val EMIT_INTERVAL_MS = 250L
        private const val NOTIFY_INTERVAL_MS = 2000L
        /** Each stored reading is the LAeq over this interval. */
        private const val STORE_INTERVAL_MS = 5000L
        /** IEC 61672 "Fast" time weighting. */
        private const val FAST_TAU_S = 0.125
        /**
         * Assumed SPL (dB) of a full-scale signal. This is NOT measured for any device;
         * it's a rough default that the user corrects with [calibrationOffset].
         */
        const val BASE_OFFSET_DB = 90.0
    }

    inner class LocalBinder : Binder() {
        fun getService(): MonitoringService = this@MonitoringService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // We only self-start from startMonitoring(). If the system restarts us
        // without an active session, there's nothing to do.
        if (!isRecording) stopSelf(startId)
        return START_NOT_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    // ---------------------------------------------------------------- location

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        val lm = locationManager ?: return
        if (!hasLocationPermission()) {
            _location.value = null
            return
        }
        try {
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
            // Seed with the freshest last-known fix so the first readings are tagged.
            providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
                .maxByOrNull { it.time }
                ?.let { onLocationChanged(it) }
            providers.forEach {
                lm.requestLocationUpdates(it, 10_000L, 10f, this, Looper.getMainLooper())
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Location permission revoked", e)
        }
    }

    private fun stopLocationUpdates() {
        runCatching { locationManager?.removeUpdates(this) }
    }

    override fun onLocationChanged(location: Location) {
        val prev = lastLocation
        // Prefer accurate fixes; accept a worse one only if the previous is stale (>2 min).
        if (prev != null && location.accuracy > prev.accuracy * 2 &&
            location.time - prev.time < 120_000L
        ) return
        lastLocation = location
        _location.postValue(
            LocationWrapper(
                latitude = location.latitude,
                longitude = location.longitude,
                address = String.format(Locale.US, "%.5f, %.5f", location.latitude, location.longitude)
            )
        )
    }

    @Deprecated("Required for API < 29")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) = Unit

    // ---------------------------------------------------------------- audio

    @SuppressLint("MissingPermission")
    fun startMonitoring(): Boolean {
        if (isRecording) return true

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "RECORD_AUDIO not granted; cannot start audio capture")
            return false
        }

        // Prefer a capture path without AGC / noise suppression:
        // UNPROCESSED where the device declares support, otherwise VOICE_RECOGNITION
        // (Android's CDD requires it to have noise reduction and AGC disabled).
        // The plain MIC source may apply AGC, which flattens loud and quiet sounds.
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val unprocessed = am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        val sources = buildList {
            if (unprocessed) add(MediaRecorder.AudioSource.UNPROCESSED to getString(R.string.mic_unprocessed))
            add(MediaRecorder.AudioSource.VOICE_RECOGNITION to getString(R.string.mic_voice_recognition))
            add(MediaRecorder.AudioSource.MIC to getString(R.string.mic_default))
        }

        var record: AudioRecord? = null
        var readSamples = 0
        if (BuildConfig.DEMO) {
            // Demo build (store screenshots): synthetic signal instead of the microphone.
            readSamples = 4800; sampleRate = 48000; audioSourceLabel = getString(R.string.mic_demo)
        } else outer@ for ((src, label) in sources) for (rate in SAMPLE_RATES) {
            val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (minBuf <= 0) continue
            val chunk = rate / 10 // 100 ms per read
            val r = try {
                AudioRecord(src, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    max(minBuf * 2, chunk * 2 * 2))
            } catch (e: Exception) { null }
            if (r?.state == AudioRecord.STATE_INITIALIZED) {
                record = r; readSamples = chunk; sampleRate = rate; audioSourceLabel = label
                break@outer
            }
            r?.release()
        }
        if (record == null && !BuildConfig.DEMO) {
            Log.e(TAG, "AudioRecord init failed for all sources/rates")
            return false
        }
        calibrationOffset = Settings.calibrationOffset(this)

        // Start + promote to foreground *together*, so Android never sees a
        // started service that hasn't called startForeground().
        ContextCompat.startForegroundService(this, Intent(this, MonitoringService::class.java))
        try {
            var type = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                if (hasLocationPermission()) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(null), type)
        } catch (e: Exception) {
            // e.g. ForegroundServiceStartNotAllowedException when started from background
            Log.e(TAG, "startForeground failed", e)
            record?.release()
            stopSelf()
            return false
        }

        audioRecord = record
        resetSession()
        sessionStartTs = System.currentTimeMillis()
        val startTs = sessionStartTs
        sessionInsert = persistScope.async {
            TorannDatabase.getInstance(applicationContext).sessionDao().insert(Session(startTs = startTs))
        }
        isRecording = true
        record?.startRecording()
        _isMonitoring.value = true
        startLocationUpdates()

        val rec = record
        val chunk = readSamples
        recordingThread = Thread({ audioLoop(rec, chunk) }, "torann-audio").apply {
            priority = Thread.NORM_PRIORITY + 1
            start()
        }
        return true
    }

    private fun audioLoop(record: AudioRecord?, readSamples: Int) {
        val buffer = ShortArray(readSamples)
        val synthetic = if (record == null) SyntheticSignal(sampleRate, BASE_OFFSET_DB) else null
        val weighting = AWeighting(sampleRate.toDouble())
        val chunkSeconds = readSamples.toDouble() / sampleRate
        val alpha = 1 - exp(-chunkSeconds / FAST_TAU_S)
        lastStoreTs = SystemClock.elapsedRealtime()
        try {
            while (isRecording) {
                val n = if (record != null) record.read(buffer, 0, buffer.size)
                else { Thread.sleep(100); synthetic!!.fill(buffer) }
                if (n <= 0) {
                    if (n < 0) Log.w(TAG, "AudioRecord.read error $n")
                    continue
                }
                var peak = 0
                for (k in 0 until n) { val a = abs(buffer[k].toInt()); if (a > peak) peak = a }
                if (peak >= 32700) clippedSinceEmit = true

                val ms = weighting.meanSquare(buffer, n)
                // ms == 0 means digital silence (mic muted / privacy toggle), not a real level
                if (ms <= 0.0) continue

                if (warmupChunks < WARMUP_CHUNKS) { warmupChunks++; continue }

                fastMs = if (fastMs < 0) ms else fastMs + alpha * (ms - fastMs)
                energySum += ms; energyCount++
                intervalSum += ms; intervalChunks++

                // per-second Leq/max; the session minimum comes from 1-s Leq (robust to blips)
                val fastDb = toDb(fastMs)
                if (fastDb > secPeakDb) secPeakDb = fastDb
                secMsSum += ms; secChunks++
                if (secChunks * chunkSeconds >= 0.999) {
                    val l = toDb(secMsSum / secChunks)
                    synchronized(secLeq) { secLeq += l; secMax += secPeakDb }
                    if (sessionMin.isNaN() || l < sessionMin) sessionMin = l
                    secMsSum = 0.0; secChunks = 0; secPeakDb = Float.NEGATIVE_INFINITY
                }

                val now = SystemClock.elapsedRealtime()
                if (now - lastStoreTs >= STORE_INTERVAL_MS && intervalChunks > 0) {
                    storeMeasurement(toDb(intervalSum / intervalChunks))
                    intervalSum = 0.0; intervalChunks = 0; lastStoreTs = now
                }

                if (now - lastEmitTs < EMIT_INTERVAL_MS) continue
                lastEmitTs = now

                val db = toDb(fastMs)
                latestLevel = db
                _currentDecibel.postValue(db)
                _clipping.postValue(clippedSinceEmit)
                clippedSinceEmit = false
                if (db > sessionPeak) sessionPeak = db

                if (now - lastNotifyTs >= NOTIFY_INTERVAL_MS) {
                    lastNotifyTs = now
                    updateNotification(db)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Audio thread died", e)
        }
    }

    private fun storeMeasurement(decibel: Float) {
        val loc = lastLocation
        val measurement = NoiseMeasurement(
            timestamp = System.currentTimeMillis(),
            decibelLevel = decibel,
            location = loc?.let { String.format(Locale.US, "%.5f, %.5f", it.latitude, it.longitude) },
            latitude = loc?.latitude,
            longitude = loc?.longitude,
            note = null,
            isPeak = decibel >= sessionPeak - 0.5f && decibel > 60f
        )
        ioScope.launch {
            TorannDatabase.getInstance(applicationContext).noiseMeasurementDao().insert(measurement)
        }
    }

    fun stopMonitoring() {
        if (!isRecording && audioRecord == null) return
        isRecording = false
        val record = audioRecord
        audioRecord = null
        // stop() unblocks a pending read(); join with a timeout so the main
        // thread can never hang here.
        runCatching { record?.stop() }
        runCatching { recordingThread?.join(500) }
        recordingThread = null
        runCatching { record?.release() }

        finishSession()
        stopLocationUpdates()
        _isMonitoring.value = false
        _clipping.value = false
        latestLevel = Float.NaN
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf() // stays alive while the activity is still bound
    }

    private fun finishSession() {
        val insert = sessionInsert ?: return
        sessionInsert = null
        val start = sessionStartTs
        val end = System.currentTimeMillis()
        val leq = sessionLeq
        val min = sessionMin
        val peak = sessionPeak
        val loc = lastLocation
        val timeline = synchronized(secLeq) {
            if (secLeq.size >= 2) SessionTimeline.fromSeconds(start, secLeq.toList(), secMax.toList()) else null
        }
        persistScope.launch {
            val dao = TorannDatabase.getInstance(applicationContext).sessionDao()
            val id = insert.await()
            if (end - start < 10_000L || leq.isNaN()) {
                dao.delete(id) // too short to be meaningful
            } else {
                dao.update(
                    Session(
                        id = id, startTs = start, endTs = end, leq = leq,
                        minDb = min.takeIf { !it.isNaN() }, peakDb = peak,
                        latitude = loc?.latitude, longitude = loc?.longitude,
                        timelineStepMs = timeline?.stepMs,
                        timelineLeq = timeline?.let { SessionTimeline.encode(it.leq) },
                        timelineMax = timeline?.let { SessionTimeline.encode(it.max) }
                    )
                )
                _finishedSession.postValue(id)
            }
        }
    }

    private fun resetSession() {
        sessionPeak = 0f
        sessionMin = Float.NaN
        energySum = 0.0
        energyCount = 0
        fastMs = -1.0
        intervalSum = 0.0
        intervalChunks = 0
        clippedSinceEmit = false
        warmupChunks = 0
        synchronized(secLeq) { secLeq.clear(); secMax.clear() }
        secMsSum = 0.0; secChunks = 0; secPeakDb = Float.NEGATIVE_INFINITY
    }

    /** Resets peak/min/avg without interrupting capture. */
    fun resetPeak() {
        sessionPeak = 0f
        sessionMin = Float.NaN
        energySum = 0.0
        energyCount = 0
    }

    // ---------------------------------------------------------------- notification

    private fun buildNotification(db: Float?): Notification {
        val text = if (db == null) getString(R.string.notification_starting)
            else getString(R.string.notification_text, db, sessionPeak)
        val contentIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(this, R.color.brand_sky))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(contentIntent)
            .build()
    }

    @SuppressLint("MissingPermission")
    private fun updateNotification(db: Float) {
        if (!isRecording) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        runCatching { NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification(db)) }
    }

    override fun onDestroy() {
        stopMonitoring()
        stopLocationUpdates()
        ioScope.cancel()
        super.onDestroy()
    }
}

data class LocationWrapper(
    val latitude: Double?,
    val longitude: Double?,
    val address: String?
)
