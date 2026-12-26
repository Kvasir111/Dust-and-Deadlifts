package com.aft.tracker

import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.work.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

/** FILE is replaced in place, which is what cloud pickers support best. FOLDER keeps recent dated copies. */
internal enum class BackupTarget { FILE, FOLDER }
internal data class AutoBackupState(val target: BackupTarget? = null, val name: String = "", val running: Boolean = false,
    val lastSuccess: Long = 0, val error: String? = null) { val enabled get() = target != null }

/**
 * Writes through Android's document picker, so any installed storage app that accepts files works
 * without an account or upload code here. Settings are device-local because grants do not transfer.
 */
internal class AutoBackup private constructor(private val context: Application) {
    private val preferences = context.getSharedPreferences("auto_backup", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val mutable = MutableStateFlow(AutoBackupState(
        preferences.getString("target", null)?.let { runCatching { BackupTarget.valueOf(it) }.getOrNull() },
        preferences.getString("name", "").orEmpty(), lastSuccess = preferences.getLong("success", 0), error = preferences.getString("error", null)))
    val state = mutable.asStateFlow()

    fun enable(target: BackupTarget, uri: Uri) {
        scope.launch {
            mutex.withLock {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                if (runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }.isFailure) {
                    mutable.update { it.copy(error = "That app does not allow automatic saving. Choose another location, or use Share backup.") }
                    return@withLock
                }
                preferences.getString("uri", null)?.toUriOrNull()?.takeIf { it != uri }?.let(::release)
                val name = displayName(target, uri)
                preferences.edit { clear(); putString("target", target.name); putString("uri", uri.toString()); putString("name", name) }
                mutable.value = AutoBackupState(target, name)
            }
            if (mutable.value.enabled) {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE,
                    PeriodicWorkRequestBuilder<AutoBackupWorker>(24, TimeUnit.HOURS, 6, TimeUnit.HOURS)
                        .setInitialDelay(18, TimeUnit.HOURS).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES).build())
                run(force = true)
            }
        }
    }

    fun disable() {
        scope.launch {
            mutex.withLock {
                WorkManager.getInstance(context).cancelUniqueWork(WORK)
                preferences.getString("uri", null)?.toUriOrNull()?.let(::release)
                preferences.edit { clear() }
                mutable.value = AutoBackupState()
            }
        }
    }

    fun now() { scope.launch { run(force = true) } }

    /** Returns false when the attempt should be retried later. */
    suspend fun run(force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val target = mutable.value.target ?: return@withLock true
            val uri = preferences.getString("uri", null)?.toUriOrNull() ?: return@withLock true
            val repository = TrackerRepository.get(context)
            val loaded = repository.loaded()
            if (loaded.fatalError != null) return@withLock true
            if (loaded.data.activeRuck != null) {
                if (force) repository.report("Finish your active workout, then back up.")
                return@withLock false
            }
            // Compare with this destination's own last copy, not with exports made elsewhere.
            if (!force && preferences.getString("fingerprint", null) == backupFingerprint(loaded.data)) return@withLock true
            mutable.update { it.copy(running = true) }
            try {
                val fingerprint = if (target == BackupTarget.FILE) repository.backup { open(uri) } else backupToFolder(repository, uri)
                val at = System.currentTimeMillis()
                preferences.edit { putLong("success", at); putString("fingerprint", fingerprint); remove("error") }
                mutable.update { it.copy(running = false, lastSuccess = at, error = null) }
                true
            } catch (cancelled: CancellationException) {
                mutable.update { it.copy(running = false) }
                throw cancelled
            } catch (error: Exception) {
                val message = when (error) {
                    is BackupTooLarge -> "Your backup is larger than 32 MiB and was not saved."
                    is SecurityException, is java.io.FileNotFoundException -> "The backup location is no longer available. Choose it again."
                    else -> "The last automatic backup did not finish. It will be tried again."
                }
                preferences.edit { putString("error", message) }
                mutable.update { it.copy(running = false, error = message) }
                false
            }
        }
    }

    private fun open(uri: Uri) = requireNotNull(context.contentResolver.openOutputStream(uri, "wt")) { "No output" }

    private suspend fun backupToFolder(repository: TrackerRepository, tree: Uri): String {
        val folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val name = autoBackupName(LocalDateTime.now())
        var created: Uri? = null
        val fingerprint = try {
            repository.backup { open(requireNotNull(DocumentsContract.createDocument(context.contentResolver, folder, "application/json", name)) { "No file" }.also { created = it }) }
        } catch (error: Exception) {
            created?.let { runCatching { DocumentsContract.deleteDocument(context.contentResolver, it) } }
            throw error
        }
        // A finished backup stays successful even if tidying up older copies fails.
        runCatching { prune(tree) }
        return fingerprint
    }

    private fun prune(tree: Uri) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val files = mutableListOf<Pair<String, String>>()
        context.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
            ?.use { while (it.moveToNext()) files += it.getString(0) to it.getString(1) }
        expiredBackups(files.map { it.first }).forEach { name ->
            files.filter { it.first == name }.forEach { DocumentsContract.deleteDocument(context.contentResolver, DocumentsContract.buildDocumentUriUsingTree(tree, it.second)) }
        }
    }

    private fun displayName(target: BackupTarget, uri: Uri): String = runCatching {
        val document = if (target == BackupTarget.FILE) uri else DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
        context.contentResolver.query(document, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: if (target == BackupTarget.FILE) "Chosen file" else "Chosen folder"

    private fun release(uri: Uri) {
        runCatching { context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
    }
    private fun String.toUriOrNull() = runCatching { Uri.parse(this) }.getOrNull()

    companion object {
        private const val WORK = "auto-backup"
        @Volatile private var instance: AutoBackup? = null
        fun get(context: Context): AutoBackup = instance ?: synchronized(this) { instance ?: AutoBackup(context.applicationContext as Application).also { instance = it } }
    }
}

private const val AUTO_PREFIX = "dust-and-deadlifts-auto-"
internal fun autoBackupName(at: LocalDateTime) = AUTO_PREFIX + at.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.US)) + ".json"
/** Only files this feature named are ever removed; timestamps sort by name. */
internal fun expiredBackups(names: List<String>, keep: Int = 7): List<String> =
    names.filter { it.matches(Regex(Regex.escape(AUTO_PREFIX) + "\\d{8}-\\d{6}\\.json")) }.distinct().sortedDescending().drop(keep)

class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = if (AutoBackup.get(applicationContext).run()) Result.success()
        else if (runAttemptCount < 5) Result.retry() else Result.failure()
}

/** For apps that accept shared files but not unattended saving, such as Proton Drive. */
internal object BackupShare {
    suspend fun intent(context: Context, data: AppData): Intent = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, "shared-backups").apply { deleteRecursively(); mkdirs() }
        val file = File(folder, "dust-and-deadlifts-backup-${java.time.LocalDate.now()}.json")
        BackupIo.write(data.withoutActive()) { file.outputStream() }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.sops", file)
        val send = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TITLE, file.name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri(file.name, uri)
        val chosen = Intent(context, BackupSharedReceiver::class.java).putExtra("at", System.currentTimeMillis()).putExtra("fingerprint", backupFingerprint(data))
        Intent.createChooser(send, "Share backup", PendingIntent.getBroadcast(context, 310, chosen, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE).intentSender)
    }
}

/** Runs only after an app is picked, so closing the share sheet does not count as a backup. */
class BackupSharedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val fingerprint = intent.getStringExtra("fingerprint") ?: return
        TrackerRepository.get(context.applicationContext as Application).shared(intent.getLongExtra("at", System.currentTimeMillis()), fingerprint)
    }
}
