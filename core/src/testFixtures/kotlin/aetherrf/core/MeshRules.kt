package aetherrf.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Duration
import java.time.Instant

/** What the station checks in a report, from internal/mesh/mesh.go at commit 483a3e4. */
object MeshRules {
    private val may = mapOf(
        "connection" to setOf("via", "delay_ms", "speed_kbps"),
        "cellular" to setOf("technology", "count", "level_dbm"),
        "wifi" to setOf("count", "level_dbm"),
        "bluetooth" to setOf("count", "level_dbm"),
        "signal" to setOf("frequency_hz", "above_noise_db"),
    )
    private val always = setOf("technology", "frequency_hz")
    private val allowed = mapOf(
        "state" to setOf("found", "nothing", "not_looked"), "basis" to setOf("measured", "device", "person"),
        "via" to setOf("cellular", "wifi", "wired", "other"), "technology" to setOf("2g", "3g", "4g", "5g"),
    )
    private val ranges = mapOf("delay_ms" to 0.0..60_000.0, "speed_kbps" to 0.0..1e8, "count" to 0.0..10_000.0, "level_dbm" to -200.0..50.0, "above_noise_db" to 0.0..200.0)

    /** Says what is wrong with a report, or null. */
    fun check(report: JsonObject, now: Instant): String? {
        (report.keys - setOf("found_at", "place", "findings")).firstOrNull()?.let { return "unknown field $it" }
        val at = Instant.parse(report["found_at"]?.jsonPrimitive?.content ?: return "found_at is missing")
        if (Duration.between(now, at) > Duration.ofMinutes(2) || Duration.between(at, now) > Duration.ofHours(24)) return "found_at must be in the last 24 hours, and not in the future"
        report["place"]?.jsonObject?.let { place ->
            if (place.keys != setOf("latitude", "longitude", "accuracy_m")) return "place has other fields"
            if (place.number("latitude") !in -90.0..90.0 || place.number("longitude") !in -180.0..180.0 || place.number("accuracy_m") !in 0.0..5000.0) return "place is out of its range"
        }
        val findings = report["findings"]?.jsonArray ?: return "findings are missing"
        if (findings.size !in 1..20) return "findings must be 1 to 20"
        return findings.firstNotNullOfOrNull { finding(it.jsonObject) }
    }

    private fun finding(one: JsonObject): String? {
        val kind = one["kind"]?.jsonPrimitive?.content
        val fields = may[kind] ?: return "kind must be connection, cellular, wifi, bluetooth or signal"
        for ((name, values) in allowed) {
            val value = one[name]?.jsonPrimitive?.content ?: if (name in setOf("state", "basis")) return "$name is missing" else continue
            if (value !in values) return "$name is wrong"
        }
        for (name in one.keys - setOf("kind", "state", "basis")) {
            if (name !in fields) return "$name does not belong to $kind"
            if (name !in always && one["state"]!!.jsonPrimitive.content != "found") return "$name is only for what was found"
            if (ranges[name]?.contains(one.number(name)) == false) return "a number is out of its range"
        }
        return null
    }

    private fun JsonObject.number(name: String) = getValue(name).jsonPrimitive.double
}
