package com.aft.tracker

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.work.*
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class UpdateState(val automatic: Boolean = true, val alerts: Boolean = false, val checking: Boolean = false,
    val available: ReleaseInfo? = null, val dismissed: String? = null, val lastChecked: Long = 0, val message: String = "Check GitHub for the latest published APK.")

internal class Updates internal constructor(private val context: Application,
    private val fetchRelease: (() -> String?)? = null, private val clock: () -> Long = System::currentTimeMillis) {
    private val preferences = context.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val installed = requireNotNull(AppVersion.parse(BuildConfig.VERSION_NAME))
    private val mutable = MutableStateFlow(UpdateState(
        automatic = preferences.getBoolean("automatic", true), alerts = preferences.getBoolean("alerts", false),
        available = runCatching { ReleaseInfo.parse(preferences.getString("release", "").orEmpty()) }.getOrNull()?.takeIf { it.version > installed },
        dismissed = preferences.getString("dismissed", null), lastChecked = preferences.getLong("checked", 0)))
    val state = mutable.asStateFlow()

    fun start() {
        schedule()
        if (mutable.value.automatic) scope.launch { check() }
    }
    fun manualCheck() { scope.launch { check(force = true) } }
    fun automatic(enabled: Boolean) {
        preferences.edit { putBoolean("automatic", enabled) }
        mutable.value = mutable.value.copy(automatic = enabled)
        if (!enabled) alerts(false) else start()
    }
    fun alerts(enabled: Boolean) {
        val allowed = enabled && mutable.value.automatic
        preferences.edit { putBoolean("alerts", allowed) }
        mutable.value = mutable.value.copy(alerts = allowed)
        schedule()
        if (allowed) manualCheck()
    }
    fun dismiss() {
        val tag = mutable.value.available?.tag ?: return
        preferences.edit { putString("dismissed", tag) }
        mutable.value = mutable.value.copy(dismissed = tag)
    }
    private fun schedule() {
        val work = WorkManager.getInstance(context)
        if (mutable.value.automatic && mutable.value.alerts) {
            val request = PeriodicWorkRequestBuilder<UpdateWorker>(24, TimeUnit.HOURS, 6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .build()
            work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
        } else {
            work.cancelUniqueWork(WORK)
            NotificationManagerCompat.from(context).cancel(NOTIFICATION)
        }
    }

    suspend fun check(force: Boolean = false, background: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (background && (!mutable.value.automatic || !mutable.value.alerts)) return@withLock true
            val now = clock()
            val attempt = preferences.getLong("attempt", 0)
            val checked = preferences.getLong("checked", 0)
            // Older installs have attempt/checked but no failure count. Recover their failed checks too.
            val failures = preferences.getInt("failures", if (attempt > checked) 1 else 0)
            val notBefore = preferences.getLong("retryNotBefore", 0)
            if (now >= attempt && now < notBefore) {
                mutable.value = mutable.value.copy(message = "GitHub asked us to wait before checking again. Your last update information is still available.")
                return@withLock !background
            }
            if (!force && !updateCheckDue(attempt, now, checked, failures, notBefore)) return@withLock !background || (failures == 0 && attempt <= checked)
            preferences.edit { putLong("attempt", now) }
            mutable.value = mutable.value.copy(checking = true, message = "Checking GitHub…")
            try {
                val response = if (fetchRelease != null) fetchRelease.invoke() else fetch()
                currentCoroutineContext().ensureActive()
                val release = response?.let(ReleaseInfo::parse)
                val available = release?.takeIf { it.version > installed }
                preferences.edit { putLong("checked", now); putString("release", response); putInt("failures", 0); remove("retryNotBefore") }
                mutable.value = mutable.value.copy(checking = false, lastChecked = now, available = available,
                    message = when {
                        response == null -> "No published release yet. The first release will appear here."
                        release == null -> "The latest release has no matching stable APK yet."
                        available != null -> "Version ${release.version} is ready to download."
                        else -> "You're up to date with the latest published release."
                    })
                if (available == null) NotificationManagerCompat.from(context).cancel(NOTIFICATION)
                else if (mutable.value.automatic && mutable.value.alerts && preferences.getString("notified", null) != available.tag && notify(available)) {
                    preferences.edit { putString("notified", available.tag) }
                }
                true
            } catch (cancelled: CancellationException) {
                mutable.value = mutable.value.copy(checking = false)
                throw cancelled
            } catch (error: Exception) {
                preferences.edit {
                    putInt("failures", failures.coerceIn(0, 31) + 1)
                    if (error is GitHubRateLimit) putLong("retryNotBefore", error.until) else remove("retryNotBefore")
                }
                mutable.value = mutable.value.copy(checking = false, message = if (error is GitHubRateLimit) "GitHub's request limit was reached. Try again later." else "Could not check GitHub. Check your connection and try again. Your records are unaffected.")
                false
            }
        }
    }

    private fun fetch(): String? {
        val connection = URL(ReleaseInfo.API).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10000; connection.readTimeout = 10000; connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            connection.setRequestProperty("User-Agent", "Dust-and-Deadlifts/${BuildConfig.VERSION_NAME}")
            when (connection.responseCode) {
                404 -> return null
                403, 429 -> throw GitHubRateLimit(githubRetryNotBefore(clock(),
                    connection.getHeaderField("Retry-After"), connection.getHeaderField("X-RateLimit-Reset")))
                200 -> Unit
                else -> error("GitHub request failed")
            }
            return connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(output.size() + count <= 1_000_000) { "Release response too large" }
                    output.write(buffer, 0, count)
                }
                output.toString("UTF-8")
            }
        } finally { connection.disconnect() }
    }

    private fun notify(release: ReleaseInfo): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT))
        if (context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        val intent = PendingIntent.getActivity(context, 5422, Intent(Intent.ACTION_VIEW, release.page.toUri()), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return runCatching {
            manager.notify(NOTIFICATION, NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_update)
                .setContentTitle("A fresh evolution is ready")
                .setContentText("Dust & Deadlifts ${release.version} is available on GitHub.")
                .setContentIntent(intent).setAutoCancel(true).build())
            true
        }.getOrDefault(false)
    }
    private class GitHubRateLimit(val until: Long) : Exception()
    companion object {
        private const val WORK = "github-release-check"
        private const val CHANNEL = "app_updates"
        private const val NOTIFICATION = 5422
        @Volatile private var instance: Updates? = null
        fun get(context: Context): Updates = instance ?: synchronized(this) { instance ?: Updates(context.applicationContext as Application).also { instance = it } }
    }
}

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = if (Updates.get(applicationContext).check(background = true)) Result.success()
        else if (runAttemptCount < 5) Result.retry() else Result.failure()
}
