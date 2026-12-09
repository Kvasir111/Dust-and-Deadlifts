package com.aft.tracker

import org.json.JSONObject
import org.json.JSONArray

object RuckCodec {
    fun encode(session: RuckSession) = JSONObject().apply {
        put("eventType", session.eventType.name); put("loadPounds", session.loadPounds ?: JSONObject.NULL)
        put("terrain", session.terrain); put("notes", session.notes); put("audioCues", session.audioCues)
        put("requirements", session.requirements?.let { TrainingCodec.course(it) } ?: JSONObject.NULL)
        put("splits", JSONArray().apply { session.splits.forEach { split -> put(JSONObject().apply { put("distanceMeters", split.distanceMeters); put("elapsedMillis", split.elapsedMillis) }) } })
        put("pauseCount", session.pauseCount); put("distanceElapsedMillis", session.distanceElapsedMillis); put("editedAt", session.editedAt ?: JSONObject.NULL)
        put("kind", session.kind.name); put("source", session.source.name); put("interrupted", session.interrupted)
        put("id", session.id); put("startedAt", session.startedAt)
        put("distanceMeters", session.distanceMeters); put("elapsedMillis", session.elapsedMillis)
        put("running", session.running); put("gpsStatus", session.gpsStatus)
        put("unit", session.plan.unit.name)
        put("distanceGoalMeters", session.plan.distanceGoalMeters ?: JSONObject.NULL)
        put("paceGoalSeconds", session.plan.paceGoalSeconds ?: JSONObject.NULL)
        put("timeGoalSeconds", session.plan.timeGoalSeconds ?: JSONObject.NULL)
    }

    fun decode(json: JSONObject): RuckSession {
        val plan = RuckPlan(DistanceUnit.valueOf(json.getString("unit")),
            if (json.isNull("distanceGoalMeters")) null else json.getDouble("distanceGoalMeters"),
            if (json.isNull("paceGoalSeconds")) null else json.getInt("paceGoalSeconds"),
            if (json.isNull("timeGoalSeconds")) null else json.getInt("timeGoalSeconds"))
        plan.validate()
        return RuckSession(json.getString("id"), json.getLong("startedAt"), plan, json.getDouble("distanceMeters"),
            json.getLong("elapsedMillis"), json.getBoolean("running"), json.getString("gpsStatus"), WorkoutKind.valueOf(json.optString("kind", "RUCK")),
            RunSource.valueOf(json.optString("source", "GPS")), json.optBoolean("interrupted", false), EventType.valueOf(json.optString("eventType", "UNSPECIFIED")),
            if (!json.has("loadPounds") || json.isNull("loadPounds")) null else json.getDouble("loadPounds"),
            json.optString("terrain", ""), json.optString("notes", ""), json.optBoolean("audioCues", false),
            if (!json.has("requirements") || json.isNull("requirements")) null else TrainingCodec.course(json.getJSONObject("requirements")),
            json.optJSONArray("splits")?.let { a -> List(a.length()) { index -> a.getJSONObject(index).let { WorkoutSplit(it.getDouble("distanceMeters"), it.getLong("elapsedMillis")) } } }.orEmpty(),
            json.optLong("distanceElapsedMillis", json.getLong("elapsedMillis")), if (!json.has("editedAt") || json.isNull("editedAt")) null else json.getLong("editedAt"), json.optInt("pauseCount", 0)).also {
            require(it.pauseCount in 0..100000)
            require(it.loadPounds == null || it.loadPounds.isFinite() && it.loadPounds in 0.0..300.0)
            require(it.terrain.length <= 200 && it.notes.length <= 2000 && (it.editedAt == null || it.editedAt > 0))
            require(it.distanceElapsedMillis in 0..it.elapsedMillis && it.splits.size <= 1000 && it.distanceElapsedMillis >= (it.splits.lastOrNull()?.elapsedMillis ?: 0L))
            it.splits.forEachIndexed { index, split ->
                require(split.distanceMeters.isFinite() && split.distanceMeters >= it.plan.unit.meters - .01 && kotlin.math.abs(split.distanceMeters - kotlin.math.round(split.distanceMeters / it.plan.unit.meters) * it.plan.unit.meters) < .01 && split.distanceMeters <= it.distanceMeters && (index == 0 || split.distanceMeters > it.splits[index - 1].distanceMeters))
                require(split.elapsedMillis in 0..it.elapsedMillis && (index == 0 || split.elapsedMillis >= it.splits[index - 1].elapsedMillis))
            }
            if (it.kind == WorkoutKind.FOUR_MILE_RUN) {
                require(it.plan.distanceGoalMeters == FOUR_MILE_METERS && it.plan.timeGoalSeconds != null && it.plan.paceGoalSeconds == null)
                require(it.source != RunSource.MANUAL || (!it.running && it.distanceMeters == FOUR_MILE_METERS && it.elapsedMillis >= 60000))
            }
            require(it.id.length in 1..100 && it.startedAt > 0 && it.distanceMeters.isFinite() && it.distanceMeters in 0.0..1_000_000.0)
            require(it.elapsedMillis in 0..31_536_000_000L && it.gpsStatus.length <= 300)
        }
    }
}
