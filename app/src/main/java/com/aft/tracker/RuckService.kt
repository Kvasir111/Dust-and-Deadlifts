package com.aft.tracker

import android.Manifest
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.*
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

class RuckService : Service(), LocationListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val commands = Mutex()
    private lateinit var repository: TrackerRepository
    private lateinit var locations: LocationManager
    private val filter = RuckDistanceFilter()
    private var ticker: Job? = null
    private var lastTick = 0L
    private var lastCheckpoint = 0L
    private var lastFix = 0L
    private var signalLost = true
    private var stoppedCleanly = false
    private var gpsStartedAtNanos = 0L
    private var audio: WorkoutAudio? = null

    override fun onCreate() {
        super.onCreate()
        repository = TrackerRepository.get(application)
        locations = getSystemService(LocationManager::class.java)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Active workout", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: return START_NOT_STICKY
        if (action == START || action == RESUME) {
            try {
                check(ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) { "Precise location permission is required" }
                ServiceCompat.startForeground(this, NOTIFICATION, notification(repository.state.value.data.activeRuck),
                    if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0)
            } catch (error: Exception) {
                repository.report("Could not start GPS tracking. Open the Track tab and check precise location access.")
                stopSelf()
                return START_NOT_STICKY
            }
        }
        scope.launch {
            repository.state.first { !it.loading }
            commands.withLock {
                try {
                    when (action) {
                        START -> {
                            repository.state.value.data.activeRuck?.let {
                                if (!it.running) stopTracking()
                                return@withLock
                            }
                            val session = RuckCodec.decode(JSONObject(requireNotNull(intent.getStringExtra(SESSION))))
                            require(locations.isProviderEnabled(LocationManager.GPS_PROVIDER)) { "Turn on device location before starting" }
                            edit { data -> check(data.activeRuck == null) { "A workout is already active" }; data.copy(activeRuck = session.copy(startedAt = System.currentTimeMillis(), running = true, gpsStatus = "Waiting for accurate GPS. Timer is running.")) }
                            beginGps()
                        }
                        RESUME -> {
                            if (repository.state.value.data.activeRuck?.running == true) return@withLock
                            require(locations.isProviderEnabled(LocationManager.GPS_PROVIDER)) { "Turn on device location before resuming" }
                            edit { data -> val session = requireNotNull(data.activeRuck); check(!session.running && session.canPause()); data.copy(activeRuck = session.copy(running = true, gpsStatus = "Waiting for accurate GPS. Timer is running.")) }
                            beginGps()
                        }
                        PAUSE -> {
                            check(repository.state.value.data.activeRuck?.canPause() == true) { "Record events and timed runs cannot be paused" }
                            advance(persist = true, status = "Paused", stop = true)
                            stopTracking()
                        }
                        FINISH -> {
                            advance(persist = true, finish = true)
                            stopTracking()
                            repository.report("Workout saved")
                        }
                        DISCARD -> { edit { it.copy(activeRuck = null) }; stopTracking(); repository.report("Workout discarded") }
                    }
                } catch (error: Exception) {
                    pauseAfterError(error.message ?: "Tracking could not continue")
                }
            }
        }
        // A killed process recovers its last checkpoint paused; it never silently restarts GPS.
        return START_NOT_STICKY
    }

    private suspend fun edit(persist: Boolean = true, change: (AppData) -> AppData) = withContext(Dispatchers.IO) { repository.ruck(persist, change) }

    private fun beginGps() {
        stoppedCleanly = false
        if (repository.state.value.data.activeRuck?.audioCues == true) { audio?.finishWhenIdle(); audio = WorkoutAudio(applicationContext, repository::report) }
        gpsStartedAtNanos = SystemClock.elapsedRealtimeNanos()
        filter.reset(); lastFix = 0; signalLost = true
        lastTick = SystemClock.elapsedRealtime(); lastCheckpoint = lastTick
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) throw SecurityException("Precise location was revoked")
        locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper())
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                delay(1000)
                commands.withLock {
                    try {
                        if (ContextCompat.checkSelfPermission(this@RuckService, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) throw SecurityException("Location access was revoked. Tracking paused.")
                        val now = SystemClock.elapsedRealtime()
                        val lost = lastFix > 0 && SystemClock.elapsedRealtimeNanos() - lastFix > 15_000_000_000L
                        if (lost && !signalLost) { filter.reset(); signalLost = true }
                        advance(persist = now - lastCheckpoint >= 10_000, status = if (lost) "GPS signal lost. Time continues; distance is not estimated." else null)
                        if (now / 5000 != (now - 1000) / 5000) getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification(repository.state.value.data.activeRuck))
                    } catch (error: Exception) { pauseAfterError(error.message ?: "Tracking interrupted") }
                }
            }
        }
    }

    private suspend fun advance(persist: Boolean = false, distance: Double = 0.0, status: String? = null, stop: Boolean = false, finish: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        val delta = if (lastTick > 0) (now - lastTick).coerceAtLeast(0) else 0
        lastTick = now
        var spoken: Pair<RuckSession, Int>? = null
        edit(persist) { data ->
            val current = data.activeRuck ?: return@edit data
            val nextElapsed = current.elapsedMillis + if (current.running) delta else 0
            val nextDistance = current.distanceMeters + distance
            val splits = appendSplits(current, nextDistance, nextElapsed)
            val next = current.copy(distanceMeters = nextDistance,
                elapsedMillis = nextElapsed, splits = splits,
                distanceElapsedMillis = if (distance > 0) nextElapsed else current.distanceElapsedMillis,
                pauseCount = current.pauseCount + if (stop && current.canPause()) 1 else 0,
                running = current.running && !stop && !finish, gpsStatus = status ?: current.gpsStatus, interrupted = current.interrupted || (stop && !current.canPause()))
            if (splits.size > current.splits.size && next.audioCues) spoken = next to current.splits.size
            if (finish) data.copy(activeRuck = null).withWorkout(RuckRecord(next.copy(running = false, gpsStatus = "Finished"), System.currentTimeMillis().coerceAtLeast(next.startedAt)))
            else data.copy(activeRuck = next)
        }
        spoken?.let { (session, start) -> (start until session.splits.size).forEach { audio?.say(splitCue(session, it)) } }
        if (persist) lastCheckpoint = now
    }

    override fun onLocationChanged(location: Location) {
        scope.launch { commands.withLock {
            if (repository.state.value.data.activeRuck?.running != true) return@withLock
            if (location.elapsedRealtimeNanos < gpsStartedAtNanos) return@withLock
            try {
                val point = GpsPoint(location.latitude, location.longitude, if (location.hasAccuracy()) location.accuracy else Float.POSITIVE_INFINITY, location.elapsedRealtimeNanos)
                val distance = filter.accept(point, SystemClock.elapsedRealtimeNanos())
                if (distance != null) {
                    lastFix = location.elapsedRealtimeNanos; signalLost = false
                    val session = repository.state.value.data.activeRuck
                    val complete = session?.finishDistance()?.let { session.distanceMeters + distance >= it } == true
                    val crossedSplit = session != null && kotlin.math.floor((session.distanceMeters + distance) / session.plan.unit.meters) > kotlin.math.floor(session.distanceMeters / session.plan.unit.meters)
                    advance(persist = complete || crossedSplit, distance = distance, finish = complete, status = "GPS tracking · accuracy ±${location.accuracy.toInt()} m")
                    if (complete) { stopTracking(); repository.report(if (session.kind == WorkoutKind.TWO_MILE_RUN) "Two miles complete. Saved here and in AFT event practice." else "Planned distance completed. Workout saved.") }
                } else advance(status = "Weak GPS fix ignored. Waiting for an accurate location.")
            } catch (error: Exception) { pauseAfterError(error.message ?: "Location update failed") }
        } }
    }

    override fun onProviderDisabled(provider: String) {
        filter.reset(); signalLost = true
        scope.launch { commands.withLock { runCatching { advance(status = "Device location is off. Time continues; turn location on to track distance.") }.getOrElse { /* A stopped service has no status to update. */ } } }
    }
    override fun onProviderEnabled(provider: String) { filter.reset() }
    @Deprecated("Legacy LocationListener callback")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    private suspend fun pauseAfterError(message: String) {
        runCatching { advance(persist = true, status = "Tracking interrupted. Resume when ready.", stop = true) }
            .onFailure { runCatching { edit(false) { it.copy(activeRuck = it.activeRuck?.let { session -> session.copy(running = false, interrupted = session.interrupted || !session.canPause(), pauseCount = session.pauseCount + if (session.canPause() && session.running) 1 else 0, gpsStatus = "Could not save a checkpoint. Free storage and try again.") }) } }.getOrElse { /* Preserve the original tracking error. */ } }
        repository.report(message)
        stopTracking()
    }

    private fun stopTracking() {
        stoppedCleanly = true
        ticker?.cancel(); ticker = null
        locations.removeUpdates(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        locations.removeUpdates(this)
        scope.cancel()
        audio?.finishWhenIdle(); audio = null
        if (!stoppedCleanly) repository.trackingServiceStopped()
        super.onDestroy()
    }

    private fun notification(session: RuckSession?): Notification {
        val open = Intent(this, MainActivity::class.java).setAction("open_ruck").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val content = PendingIntent.getActivity(this, 200, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_ruck_notification)
            .setContentTitle("Dust & Deadlifts · ${if (session?.kind?.isRun == true) "run" else "ruck"} in progress").setContentIntent(content).setOngoing(true).setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
        if (session != null) {
            builder.setContentText("${String.format(java.util.Locale.US, "%.2f", session.distanceMeters / session.plan.unit.meters)} ${session.plan.unit.label} · ${formatPace(ruckPaceSeconds(session.distanceMeters, session.elapsedMillis, session.plan.unit))} /${session.plan.unit.label}")
                .setWhen(System.currentTimeMillis() - session.elapsedMillis).setUsesChronometer(true)
        }
        val pause = PendingIntent.getService(this, 201, Intent(this, RuckService::class.java).setAction(PAUSE), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (session == null || !session.canPause()) builder.addAction(0, "Open workout", content) else builder.addAction(0, "Pause", pause)
        return builder.build()
    }

    companion object {
        const val START = "ruck.start"
        const val RESUME = "ruck.resume"
        const val PAUSE = "ruck.pause"
        const val FINISH = "ruck.finish"
        const val DISCARD = "ruck.discard"
        const val SESSION = "ruck.session"
        private const val CHANNEL = "ruck_tracking"
        private const val NOTIFICATION = 700
    }
}
