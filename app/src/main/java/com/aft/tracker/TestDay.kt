package com.aft.tracker

import android.content.Context
import android.provider.Settings
import androidx.core.content.edit
import org.json.JSONObject

/** One guided run through the five events. Nothing here is a record until the AFT form saves it. */
internal data class TestDay(
    val step: Int = 0,
    val values: List<String> = List(Event.entries.size) { "" },
    val clock: EventClock = EventClock(),
    /** Set while resting before [step]; null while performing it. */
    val restEndsAt: Long? = null
) {
    val event get() = Event.entries.getOrNull(step)
    val finished get() = step >= Event.entries.size
    fun result(event: Event) = eventValue(event, values[event.ordinal])
    fun edit(value: String, clock: EventClock) = copy(values = values.toMutableList().also { it[step] = value }, clock = clock)
    fun advance(now: Long): TestDay = copy(step = step + 1, clock = EventClock(),
        restEndsAt = Event.entries.getOrNull(step + 1)?.let { now + restBefore(it) })
    fun back() = copy(step = (step - 1).coerceAtLeast(0), clock = EventClock(), restEndsAt = null)

    fun toJson(boot: Int): String = JSONObject().put("boot", boot).put("step", step).put("values", org.json.JSONArray(values))
        .put("startedAt", clock.startedAt ?: JSONObject.NULL).put("banked", clock.banked).put("restEndsAt", restEndsAt ?: JSONObject.NULL).toString()

    companion object {
        /** Training defaults, not an official test schedule. */
        fun restBefore(event: Event) = if (event == Event.RUN) 600_000L else 300_000L

        fun fromJson(text: String, boot: Int): TestDay {
            val json = JSONObject(text)
            // Monotonic times restart with the device; keep results but not a clock from before a reboot.
            val sameBoot = json.getInt("boot") == boot
            val values = json.getJSONArray("values").let { a -> List(a.length()) { a.getString(it) } }
            require(values.size == Event.entries.size && json.getInt("step") in 0..Event.entries.size)
            return TestDay(json.getInt("step"), values,
                EventClock(if (!sameBoot || json.isNull("startedAt")) null else json.getLong("startedAt"), json.getLong("banked")),
                if (!sameBoot || json.isNull("restEndsAt")) null else json.getLong("restEndsAt"))
        }
    }
}

internal fun eventValue(event: Event, text: String): Int? = (if (event.timed) parseTime(text) else text.toIntOrNull())?.takeIf { validPracticeResult(event, it) }

/** Survives the app being closed mid-test. Device-local, never part of a backup. */
internal class TestDayStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("test_day", Context.MODE_PRIVATE)
    private val boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
    fun load(): TestDay? = preferences.getString("session", null)?.let { text -> runCatching { TestDay.fromJson(text, boot) }.getOrNull() }
    fun save(value: TestDay) = preferences.edit { putString("session", value.toJson(boot)) }
    fun clear() = preferences.edit { remove("session") }
}
