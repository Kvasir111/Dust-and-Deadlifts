package com.aft.tracker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun UpdateBanner() {
    val updates = Updates.get(LocalContext.current)
    val state by updates.state.collectAsStateWithLifecycle()
    val release = state.available?.takeIf { it.tag != state.dismissed } ?: return
    val uri = LocalUriHandler.current
    var failed by remember { mutableStateOf(false) }
    Panel("A FRESH EVOLUTION") {
        Text("Dust & Deadlifts ${release.version} is available", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Get the latest APK and see what's new on GitHub. Your records stay on this device.")
        SecondaryButton(onClick = { failed = runCatching { uri.openUri(release.page) }.isFailure }, modifier = Modifier.fillMaxWidth()) { Text("View update") }
        TextButton(onClick = updates::dismiss) { Text("Later") }
        if (failed) Text("Could not open a browser. Visit ${ReleaseInfo.LATEST}.")
    }
}

@Composable
internal fun UpdateSettings() {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val updates = remember(context) { Updates.get(context) }
    val state by updates.state.collectAsStateWithLifecycle()
    var notice by remember { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        updates.alerts(granted)
        if (!granted) notice = "Update notifications need Android notification permission. In-app update notices still work."
    }
    fun open(url: String) { notice = if (runCatching { uri.openUri(url) }.isFailure) "Could not open a browser. Visit $url." else null }
    Panel("APP UPDATES") {
        Text("Installed: ${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.SemiBold)
        Text("Updates come from Kvasir111/Dust-and-Deadlifts on GitHub. Checks send no fitness records or measurements.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        LabeledSwitch("Automatic update checks", "Daily after successful checks. Failed checks retry sooner; manual checks remain available.", state.automatic, updates::automatic)
        LabeledSwitch("Background update alerts", "Optional daily checks and a notification for each new stable APK. Android may delay background work.", state.alerts, { enabled ->
            if (!enabled) updates.alerts(false)
            else if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) notice = "Notifications are blocked in Android. Open notification settings below to allow them."
            else updates.alerts(true)
        }, state.automatic)
        Text(state.message)
        if (state.lastChecked > 0) Text("Last successful check: " + DateTimeFormatter.ofPattern("MMM d, yyyy · HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(state.lastChecked)), style = MaterialTheme.typography.bodySmall)
        SecondaryButton(onClick = updates::manualCheck, enabled = !state.checking, modifier = Modifier.fillMaxWidth()) { Text(if (state.checking) "Checking…" else "Check for updates") }
        state.available?.let { release ->
            PrimaryButton(onClick = { open(release.page) }, modifier = Modifier.fillMaxWidth()) { Text("View version ${release.version}") }
        }
        TextButton(onClick = { open(ReleaseInfo.LATEST) }) { Text("GitHub releases") }
        TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }) { Text("Android notification settings") }
        notice?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Text("Checks use your internet connection. APK downloads and installation are always your choice. Update preferences stay on this device and are not included in fitness backups.", style = MaterialTheme.typography.bodySmall)
    }
}
