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
internal fun updateCheckDue(lastAttempt: Long, now: Long): Boolean = lastAttempt <= 0 || now < lastAttempt || now - lastAttempt >= UPDATE_INTERVAL_MILLIS
