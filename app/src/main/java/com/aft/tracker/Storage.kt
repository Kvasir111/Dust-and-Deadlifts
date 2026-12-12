package com.aft.tracker

import android.app.Application
import android.net.Uri
import android.util.AtomicFile
import androidx.lifecycle.AndroidViewModel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

object DataCodec {
    fun encode(data: AppData): String = JSONObject().apply {
        put("schemaVersion", 9)
        put("personal", PersonalToolsCodec.encode(data.personal))
        put("manual", ManualCodec.encode(data.manual))
        put("achievements", JSONObject().apply {
            put("celebrations", data.achievementPreferences.celebrations); put("initialized", data.achievementPreferences.initialized)
            put("seenIds", JSONArray(data.achievementPreferences.seenIds.sorted()))
            put("firstBackupAt", data.achievementPreferences.firstBackupAt ?: JSONObject.NULL)
        })
        put("training", TrainingCodec.encode(data.training))
        put("profile", JSONObject().apply {
            put("age", data.profile.age); put("standard", data.profile.standard.name); put("metric", data.profile.metric)
            put("appearance", data.profile.appearance.name)
        })
        put("fitness", JSONArray().apply { data.fitness.forEach { r -> put(JSONObject().apply {
            put("eventType", r.eventType.name); put("id", r.id); put("date", r.date); put("age", r.age); put("standard", r.standard.name)
            put("results", JSONArray(r.results)); put("notes", r.notes); put("tableVersion", r.tableVersion)
        }) } })
        put("eventPractice", JSONArray().apply { data.eventPractice.forEach { r -> put(JSONObject().apply {
            put("id", r.id); put("date", r.date); put("age", r.age); put("standard", r.standard.name)
            put("event", r.event.name); put("result", r.result); put("notes", r.notes); put("tableVersion", r.tableVersion)
        }) } })
        put("body", JSONArray().apply { data.body.forEach { r -> put(JSONObject().apply {
            put("eventType", r.eventType.name); put("id", r.id); put("date", r.date); put("heightInches", r.heightInches); put("waistInches", r.waistInches)
            put("weightPounds", r.weightPounds ?: JSONObject.NULL); put("bodyFatPercent", r.bodyFatPercent ?: JSONObject.NULL); put("notes", r.notes)
        }) } })
        put("rucks", JSONArray().apply { data.rucks.forEach { r -> put(JSONObject().apply {
            put("session", RuckCodec.encode(r.session)); put("finishedAt", r.finishedAt)
        }) } })
        put("activeRuck", data.activeRuck?.let(RuckCodec::encode) ?: JSONObject.NULL)
    }.toString(2)

    fun decode(text: String): AppData {
        val json = JSONObject(text)
        val version = json.getInt("schemaVersion")
        require(version in 1..9) { "Unsupported backup version" }
        if (version >= 2) require(json.has("rucks") && json.has("activeRuck")) { "Incomplete ruck backup" }
        if (version >= 4) require(json.has("training")) { "Incomplete training backup" }
        if (version >= 5) require(json.has("achievements")) { "Incomplete achievement backup" }
        val achievements = if (json.has("achievements")) json.getJSONObject("achievements").let { a ->
            val ids = a.getJSONArray("seenIds").let { values -> List(values.length()) { values.getString(it) } }
            require(ids.size <= 2000 && ids.distinct().size == ids.size && ids.all { it.length in 1..80 && it.matches(Regex("[a-zA-Z0-9_.-]+")) })
            val firstBackup = if (a.isNull("firstBackupAt")) null else a.getLong("firstBackupAt").also { require(it > 0) }
            AchievementPreferences(a.getBoolean("celebrations"), a.getBoolean("initialized"), ids.toSet(), firstBackup)
        } else AchievementPreferences()
        val training = if (json.has("training")) TrainingCodec.decode(json.getJSONObject("training")) else TrainingPreferences()
        val p = json.getJSONObject("profile")
        val profile = Profile(p.getInt("age"), Standard.valueOf(p.getString("standard")), p.getBoolean("metric"),
            AppearanceMode.valueOf(p.optString("appearance", AppearanceMode.AUTOMATIC.name)))
        require(profile.age in 17..120)
        val fitness = json.getJSONArray("fitness").objects().map { r ->
            FitnessRecord(r.getString("id"), r.getString("date"), r.getInt("age"), Standard.valueOf(r.getString("standard")),
                r.getJSONArray("results").let { a -> List(a.length()) { a.getInt(it) } }, r.getString("notes"), r.getString("tableVersion"), EventType.valueOf(r.optString("eventType", "UNSPECIFIED")))
                .also {
                    require(validDate(it.date) && it.age in 17..120 && it.results.size == 5 && it.results.all { v -> v in 0..5999 })
                    require(it.results[0] <= 1000 && it.results[1] <= 1000 && it.results.drop(2).all { v -> v > 0 })
                    require(it.tableVersion == ScoreTable.VERSION && it.notes.length <= 2000 && it.id.length in 1..100)
                }
        }
        if (version >= 6) require(json.has("eventPractice")) { "Incomplete event practice backup" }
        val practice = if (json.has("eventPractice")) json.getJSONArray("eventPractice").objects().map { r ->
            EventPractice(r.getString("id"), r.getString("date"), r.getInt("age"), Standard.valueOf(r.getString("standard")),
                Event.valueOf(r.getString("event")), r.getInt("result"), r.getString("notes"), r.getString("tableVersion")).also {
                require(validDate(it.date) && it.age in 17..120 && validPracticeResult(it.event, it.result))
                require(it.notes.length <= 2000 && it.id.length in 1..100 && it.tableVersion == ScoreTable.VERSION)
            }
        } else emptyList()
        val body = json.getJSONArray("body").objects().map { r ->
            BodyRecord(r.getString("id"), r.getString("date"), r.getDouble("heightInches"), r.getDouble("waistInches"),
                r.nullableDouble("weightPounds"), r.nullableDouble("bodyFatPercent"), r.getString("notes"), EventType.valueOf(r.optString("eventType", "UNSPECIFIED"))).also {
                require(validDate(it.date) && it.heightInches in 36.0..100.0 && it.waistInches in 10.0..100.0)
                require(it.weightPounds == null || it.weightPounds in 40.0..1000.0)
                require(it.bodyFatPercent == null || it.bodyFatPercent in 1.0..75.0)
                require(it.notes.length <= 2000 && it.id.length in 1..100)
            }
        }
        val rucks = (if (json.has("rucks")) json.getJSONArray("rucks") else null)?.objects()?.map { r ->
            RuckRecord(RuckCodec.decode(r.getJSONObject("session")), r.getLong("finishedAt")).also {
                require(!it.session.running && it.finishedAt >= it.session.startedAt)
            }
        }.orEmpty()
        val active = if (json.has("activeRuck") && !json.isNull("activeRuck")) RuckCodec.decode(json.getJSONObject("activeRuck")) else null
        require((practice.map { it.id } + fitness.map { it.id } + body.map { it.id } + rucks.map { it.session.id } + listOfNotNull(active?.id)).let { it.size == it.toSet().size }) { "Duplicate record IDs" }
        require(version < 7 || json.has("manual")) { "Incomplete field manual backup" }
        val manual = if (json.has("manual")) ManualCodec.decode(json.getJSONObject("manual"), requireWocs = version >= 8) else ManualPreferences()
        require(version < 9 || json.has("personal")) { "Incomplete personal tools backup" }
        val personal = if (json.has("personal")) PersonalToolsCodec.decode(json.getJSONObject("personal")) else PersonalTools()
        return AppData(profile, fitness, body, rucks, active, training, achievements, practice, manual, personal)
    }

    private fun JSONArray.objects() = List(length()) { getJSONObject(it) }
    private fun JSONObject.nullableDouble(key: String) = if (isNull(key)) null else getDouble(key)
}

data class TrackerState(val data: AppData = AppData(), val loading: Boolean = true, val busy: Boolean = false, val fatalError: String? = null, val message: String? = null, val undoId: String? = null, val importPreview: ImportPreview? = null, val recoveryAvailable: Boolean = false)

class TrackerRepository private constructor(private val application: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val file = AtomicFile(File(application.filesDir, "tracker.json"))
    private val recovery = AtomicFile(File(application.filesDir, "before-import.json"))
    private val deletions = linkedMapOf<String, RecordBatch>()
    private val mutex = Mutex()
    private val mutable = MutableStateFlow(TrackerState())
    val state = mutable.asStateFlow()
    val table = ScoreTable(application.assets.open("aft_scores.csv").reader())

    init {
        scope.launch {
            runCatching { if (file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()) DataCodec.decode(file.openRead().bufferedReader().use { it.readText() }) else AppData() }
                .mapCatching { original ->
                    val next = AchievementEngine.baseline(recoverRuck(original), table)
                    if (next.achievementPreferences != original.achievementPreferences) write(next)
                    next
                }
                .onSuccess { mutable.value = TrackerState(data = it, loading = false, recoveryAvailable = recovery.baseFile.exists()) }
                .onFailure { mutable.value = TrackerState(loading = false, fatalError = "Saved data could not be read. Your file has been preserved. Restore a valid backup to continue.") }
        }
    }

    fun clearMessage() { mutable.value = mutable.value.copy(message = null, undoId = null) }
    fun report(message: String) { mutable.value = mutable.value.copy(message = message, undoId = null) }

    private fun update(success: String, restore: Boolean = false, undoable: Boolean = false, change: (AppData) -> AppData) {
        if (mutable.value.loading || mutable.value.busy || (mutable.value.fatalError != null && !restore)) return
        mutable.value = mutable.value.copy(busy = true)
        scope.launch {
            mutex.withLock {
                runCatching {
                    val previous = mutable.value.data
                    val next = change(previous)
                    // Validate before persisting; AtomicFile keeps the old copy on failure.
                    DataCodec.decode(DataCodec.encode(next))
                    write(next)
                    val undoId = if (undoable) java.util.UUID.randomUUID().toString().also { token ->
                        deletions[token] = removedRecords(previous, next)
                        while (deletions.size > 20) deletions.remove(deletions.keys.first())
                    } else null
                    next to undoId
                }.onSuccess { mutable.value = mutable.value.copy(data = it.first, loading = false, busy = false, fatalError = null, message = success.takeIf { it.isNotEmpty() }, undoId = it.second, recoveryAvailable = recovery.baseFile.exists(), importPreview = if (restore) null else mutable.value.importPreview) }
                    .onFailure { mutable.value = mutable.value.copy(busy = false, message = if (restore) "Could not restore this backup. Choose a valid Dust & Deadlifts JSON file. Your previous data is intact." else "Could not save. Your previous data is intact.") }
            }
        }
    }

    fun save(record: FitnessRecord) = update("AFT saved") { it.copy(fitness = it.fitness.filterNot { r -> r.id == record.id } + record) }
    fun save(record: BodyRecord) = update("Measurements saved") { it.copy(body = it.body.filterNot { r -> r.id == record.id } + record) }
    fun manual(value: ManualPreferences) = update("Manual saved") { value.validate(); it.copy(manual = value.copy(wocs = it.manual.wocs)) }
    // Reader position and ratings may arrive while another save is pending. Serialize transforms
    // against the latest data instead of dropping them or replacing unrelated Manual fields.
    fun wocs(change: WocsChange) {
        scope.launch {
            mutex.withLock {
                if (mutable.value.loading || mutable.value.fatalError != null) return@withLock
                runCatching {
                    val previous = mutable.value.data
                    val progress = change(previous.manual.wocs).also { it.validate() }
                    if (progress == previous.manual.wocs) return@withLock
                    val next = previous.copy(manual = previous.manual.copy(wocs = progress))
                    DataCodec.decode(DataCodec.encode(next))
                    write(next)
                    mutable.value = mutable.value.copy(data = next)
                }.onFailure { report("Could not save study progress. Your previous data is intact.") }
            }
        }
    }
    fun personal(change: PersonalChange) {
        scope.launch {
            mutex.withLock {
                if (mutable.value.loading || mutable.value.fatalError != null) return@withLock
                runCatching {
                    val previous = mutable.value.data
                    val personal = change(previous.personal).also { it.validate() }
                    if (personal == previous.personal) return@withLock
                    val next = previous.copy(personal = personal)
                    DataCodec.decode(DataCodec.encode(next)); write(next)
                    mutable.value = mutable.value.copy(data = next)
                }.onFailure { report("Could not save personal tools. Your previous data is intact.") }
            }
        }
    }
    fun profile(profile: Profile) = update("Profile saved") { it.copy(profile = profile) }
    fun appearance(mode: AppearanceMode) = update("Appearance saved") { it.copy(profile = it.profile.copy(appearance = mode)) }
    fun delete(id: String) = update("Record deleted", undoable = true) { it.copy(fitness = it.fitness.filterNot { r -> r.id == id }, body = it.body.filterNot { r -> r.id == id }, eventPractice = it.eventPractice.filterNot { r -> r.id == id }) }
    fun save(record: EventPractice) = update("Event practice saved") { it.copy(eventPractice = it.eventPractice.filterNot { r -> r.id == record.id } + record) }
    fun undoDelete(token: String) = update("Record restored") { restoreDeleted(it, requireNotNull(deletions[token])) }
    fun saveRun(record: RuckRecord) = update("Four-mile run saved") { require(record.session.kind == WorkoutKind.FOUR_MILE_RUN && record.session.source == RunSource.MANUAL); it.copy(rucks = it.rucks + record) }
    fun saveWorkout(record: RuckRecord) = update("Workout saved") { data ->
        data.withWorkout(record)
    }
    fun training(value: TrainingPreferences) = update("Training settings saved") { data ->
        data.copy(training = value.copy(lastBackupAt = data.training.lastBackupAt, lastBackupFingerprint = data.training.lastBackupFingerprint))
    }
    fun acknowledgeAchievements(ids: Set<String>) = update("") { data ->
        data.copy(achievementPreferences = data.achievementPreferences.copy(seenIds = data.achievementPreferences.seenIds + ids))
    }
    fun achievementCelebrations(enabled: Boolean) = update("Achievement settings saved") { data ->
        data.copy(achievementPreferences = data.achievementPreferences.copy(celebrations = enabled,
            seenIds = data.achievementPreferences.seenIds + AchievementEngine.evaluate(data, table).filter { it.earned }.map { it.definition.id }))
    }
    fun deleteRuck(id: String) = update("Workout deleted", undoable = true) { it.copy(rucks = it.rucks.filterNot { r -> r.session.id == id }) }

    /** The foreground service and UI share one writer and one state stream. */
    suspend fun ruck(persist: Boolean = true, change: (AppData) -> AppData) = mutex.withLock {
        check(!mutable.value.loading && mutable.value.fatalError == null) { "Saved data is unavailable" }
        val next = change(mutable.value.data)
        if (persist) { DataCodec.decode(DataCodec.encode(next)); write(next) }
        mutable.value = mutable.value.copy(data = next)
    }

    fun trackingServiceStopped() {
        scope.launch {
            runCatching {
                ruck { data -> data.copy(activeRuck = data.activeRuck?.let { if (it.running) it.copy(running = false, pauseCount = it.pauseCount + if (it.canPause()) 1 else 0, interrupted = it.interrupted || !it.canPause(), gpsStatus = "Tracking stopped. Interrupted runs cannot be resumed.") else it }) }
            }.getOrElse { /* The saved checkpoint remains available for recovery. */ }
        }
    }

    private fun write(data: AppData) {
        val stream = file.startWrite()
        try {
            stream.write(DataCodec.encode(data).toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (error: Exception) { file.failWrite(stream); throw error }
    }

    fun export(uri: Uri, csv: Boolean = false) {
        scope.launch {
            mutex.withLock {
                runCatching {
                    check(!mutable.value.loading && mutable.value.fatalError == null)
                    val current = mutable.value.data
                    val timestamp = System.currentTimeMillis()
                    val backupHash = if (csv) null else backupFingerprint(current)
                    val next = if (csv) current else current.copy(training = current.training.copy(lastBackupAt = timestamp, lastBackupFingerprint = backupHash),
                        achievementPreferences = current.achievementPreferences.copy(firstBackupAt = current.achievementPreferences.firstBackupAt ?: timestamp))
                    // Finish size checks before opening a destination that may already contain a backup.
                    if (csv) {
                        val text = CsvExport.encode(current, table)
                        requireNotNull(application.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(text) }
                    } else BackupIo.write(next) { requireNotNull(application.contentResolver.openOutputStream(uri, "wt")) }
                    if (!csv) { write(next); mutable.value = mutable.value.copy(data = next) }
                }.onSuccess { report(if (csv) "CSV exported" else "Backup exported") }
                    .onFailure { report(when {
                        it is BackupTooLarge -> "Backup exceeds 32 MiB. The destination was not changed; your records are intact."
                        csv -> "Could not export CSV"
                        else -> "Could not complete backup. Check the destination and available storage."
                    }) }
            }
        }
    }

    fun previewImport(uri: Uri) = loadImport { requireNotNull(application.contentResolver.openInputStream(uri)) }
    fun previewRecovery() = loadImport { recovery.openRead() }
    fun cancelImport() { mutable.value = mutable.value.copy(importPreview = null) }

    private fun loadImport(open: () -> java.io.InputStream) {
        if (mutable.value.loading || mutable.value.busy) return
        if (mutable.value.data.activeRuck != null) { report("Finish or discard your active workout before importing."); return }
        mutable.value = mutable.value.copy(busy = true)
        scope.launch {
            mutex.withLock {
                runCatching {
                    BackupIo.decode(open())
                }.onSuccess { mutable.value = mutable.value.copy(busy = false, importPreview = ImportPreview(it)) }
                    .onFailure { mutable.value = mutable.value.copy(busy = false, message = if (it is BackupTooLarge)
                        "Backup exceeds the 32 MiB import limit. Your data is unchanged."
                        else "Could not read this backup. Choose a valid Dust & Deadlifts JSON file. Your data is unchanged.") }
            }
        }
    }

    fun confirmImport(mode: ImportMode) {
        val preview = mutable.value.importPreview ?: return
        update(if (mode == ImportMode.MERGE) "Backup merged" else "Backup restored", restore = true) { current ->
            check(current.activeRuck == null)
            check(mode == ImportMode.REPLACE || mutable.value.fatalError == null)
            val imported = if (mode == ImportMode.MERGE) mergeRecords(current, preview.data).data else recoverRuck(preview.data)
            // Keep a recoverable copy before changing current data. Failure aborts the import.
            if (mutable.value.fatalError == null) {
                val stream = recovery.startWrite()
                try { stream.write(DataCodec.encode(current).toByteArray(Charsets.UTF_8)); recovery.finishWrite(stream) }
                catch (error: Exception) { recovery.failWrite(stream); throw error }
            } else if (file.baseFile.exists()) {
                file.openRead().use { input -> File(application.filesDir, "unreadable-before-import.json").outputStream().use { input.copyTo(it) } }
            }
            val next = AchievementEngine.baseline(imported.copy(achievementPreferences = imported.achievementPreferences.copy(initialized = false)), table)
            next
        }
    }

    private fun recoverRuck(data: AppData) = data.copy(activeRuck = data.activeRuck?.copy(running = false, pauseCount = data.activeRuck.pauseCount + if (data.activeRuck.running && data.activeRuck.canPause()) 1 else 0, interrupted = !data.activeRuck.canPause() || data.activeRuck.interrupted, gpsStatus = if (!data.activeRuck.canPause()) "Event interrupted. Save as incomplete or discard and start again." else "Recovered paused ruck. Resume to continue GPS tracking."))

    companion object {
        @Volatile private var instance: TrackerRepository? = null
        fun get(application: Application): TrackerRepository = instance ?: synchronized(this) {
            instance ?: TrackerRepository(application).also { instance = it }
        }
    }
}

class TrackerViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = TrackerRepository.get(application)
    val state = repository.state
    val table = repository.table
    fun clearMessage() = repository.clearMessage()
    fun report(message: String) = repository.report(message)
    fun save(record: FitnessRecord) = repository.save(record)
    fun save(record: BodyRecord) = repository.save(record)
    fun manual(value: ManualPreferences) = repository.manual(value)
    fun wocs(change: WocsChange) = repository.wocs(change)
    fun personal(change: PersonalChange) = repository.personal(change)
    fun profile(profile: Profile) = repository.profile(profile)
    fun appearance(mode: AppearanceMode) = repository.appearance(mode)
    fun delete(id: String) = repository.delete(id)
    fun saveRun(record: RuckRecord) = repository.saveRun(record)
    fun saveWorkout(record: RuckRecord) = repository.saveWorkout(record)
    fun training(value: TrainingPreferences) = repository.training(value)
    fun acknowledgeAchievements(ids: Set<String>) = repository.acknowledgeAchievements(ids)
    fun achievementCelebrations(enabled: Boolean) = repository.achievementCelebrations(enabled)
    fun deleteRuck(id: String) = repository.deleteRuck(id)
    fun export(uri: Uri) = repository.export(uri)
    fun exportCsv(uri: Uri) = repository.export(uri, csv = true)
    fun previewImport(uri: Uri) = repository.previewImport(uri)
    fun previewRecovery() = repository.previewRecovery()
    fun cancelImport() = repository.cancelImport()
    fun confirmImport(mode: ImportMode) = repository.confirmImport(mode)
    fun undoDelete(token: String) = repository.undoDelete(token)
    fun save(record: EventPractice) = repository.save(record)
}
