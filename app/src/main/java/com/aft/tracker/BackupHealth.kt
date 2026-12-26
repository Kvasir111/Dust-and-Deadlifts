package com.aft.tracker

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/** Canonical keys keep the digest independent of JSONObject/map iteration order across devices. */
internal fun backupFingerprint(data: AppData): String {
    val normalized = data.copy(activeRuck = null, training = data.training.copy(lastBackupAt = null, lastBackupFingerprint = null),
        // Which celebrations were shown is bookkeeping; the first backup itself unlocks one.
        achievementPreferences = data.achievementPreferences.copy(firstBackupAt = null, initialized = false, seenIds = emptySet()))
    fun canonical(value: Any): String = when (value) {
        is JSONObject -> value.keys().asSequence().sorted().joinToString(",", "{", "}") { JSONObject.quote(it) + ":" + canonical(value.get(it)) }
        is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { canonical(value.get(it)) }
        is String -> JSONObject.quote(value)
        else -> value.toString()
    }
    val bytes = canonical(JSONObject(DataCodec.encode(normalized))).toByteArray(Charsets.UTF_8)
    return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
}
internal enum class BackupHealth { NEVER, UNKNOWN, CURRENT, CHANGED }
internal fun backupHealth(data: AppData, currentFingerprint: String): BackupHealth = when {
    data.training.lastBackupAt == null -> BackupHealth.NEVER
    data.training.lastBackupFingerprint == null -> BackupHealth.UNKNOWN
    data.training.lastBackupFingerprint == currentFingerprint -> BackupHealth.CURRENT
    else -> BackupHealth.CHANGED
}
