package com.aft.tracker

import org.json.JSONObject

/** Numeric versions prevent 0.10.0 from sorting before 0.9.0. Stable releases only. */
data class AppVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<AppVersion> {
    override fun compareTo(other: AppVersion): Int = compareValuesBy(this, other, AppVersion::major, AppVersion::minor, AppVersion::patch)
    override fun toString() = "$major.$minor.$patch"
    companion object {
        fun parse(value: String): AppVersion? {
            val match = Regex("v?(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)").matchEntire(value) ?: return null
            val numbers = match.groupValues.drop(1).map { it.toIntOrNull() ?: return null }
            return AppVersion(numbers[0], numbers[1], numbers[2])
        }
    }
}

data class ReleaseInfo(val version: AppVersion, val tag: String, val page: String, val apk: String) {
    companion object {
        const val REPOSITORY = "https://github.com/Kvasir111/Dust-and-Deadlifts"
        const val API = "https://api.github.com/repos/Kvasir111/Dust-and-Deadlifts/releases/latest"
        const val LATEST = "$REPOSITORY/releases/latest"
        fun parse(text: String): ReleaseInfo? {
            val json = JSONObject(text)
            if (json.getBoolean("draft") || json.getBoolean("prerelease")) return null
            val tag = json.getString("tag_name")
            val version = AppVersion.parse(tag) ?: return null
            if (tag != "v$version" && tag != version.toString()) return null
            val page = "$REPOSITORY/releases/tag/$tag"
            if (json.getString("html_url") != page) return null
            val name = "Dust-and-Deadlifts-$version.apk"
            val download = "$REPOSITORY/releases/download/$tag/$name"
            val assets = json.getJSONArray("assets")
            val valid = (0 until assets.length()).any { index ->
                val asset = assets.getJSONObject(index)
                asset.optString("name") == name && asset.optString("state") == "uploaded" && asset.optLong("size") > 0 && asset.optString("browser_download_url") == download
            }
            return if (valid) ReleaseInfo(version, tag, page, download) else null
        }
    }
}

internal const val UPDATE_INTERVAL_MILLIS = 24 * 60 * 60 * 1000L
internal const val UPDATE_RETRY_BASE_MILLIS = 15 * 60 * 1000L
internal fun updateRetryDelay(failures: Int): Long =
    (UPDATE_RETRY_BASE_MILLIS * (1L shl (failures.coerceIn(1, 6) - 1))).coerceAtMost(6 * 60 * 60 * 1000L)

internal fun updateCheckDue(lastAttempt: Long, now: Long, lastSuccess: Long = lastAttempt,
    failures: Int = 0, notBefore: Long = 0): Boolean {
    if (lastAttempt <= 0 || now < lastAttempt) return true
    if (now < notBefore) return false
    val delay = if (failures > 0 || lastAttempt > lastSuccess) updateRetryDelay(failures) else UPDATE_INTERVAL_MILLIS
    return now - lastAttempt >= delay
}

internal fun githubRetryNotBefore(now: Long, retryAfter: String?, reset: String?): Long {
    val seconds = retryAfter?.trim()?.toLongOrNull()?.coerceIn(0, 86400)
    val date = retryAfter?.let { runCatching { java.time.ZonedDateTime.parse(it, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull() }
    val resetMillis = reset?.toLongOrNull()?.takeIf { it in 0..(Long.MAX_VALUE / 1000) }?.times(1000)
    val deadline = seconds?.let { now + it * 1000 } ?: date ?: resetMillis ?: (now + 60 * 60 * 1000L)
    return deadline.coerceIn(now + 60_000, now + UPDATE_INTERVAL_MILLIS)
}
