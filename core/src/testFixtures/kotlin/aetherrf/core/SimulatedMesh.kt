package aetherrf.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The picture that a made-up station puts together from reports, as JSON. looks says what its own radio found at a frequency. */
class SimulatedMesh(private val all: Collection<SimulatedStation.Source>, private val looks: (Long) -> String) {
    private class One(val source: String, val report: JsonObject, val finding: JsonObject) {
        fun text(name: String) = finding[name]?.jsonPrimitive?.content
    }
    private val findings = all.flatMap { one -> one.reports.flatMap { report -> report["findings"]!!.jsonArray.map { One(one.id, report, it.jsonObject) } } }

    fun sources() = all.joinToString(",") { """{"id":"${it.id}","name":"${it.name}","kind":"phone","state":"reporting","simulated":true,"since":"2026-12-31T00:00:00Z","findings":${it.reports.size}}""" }

    fun signals() = findings.filter { it.text("kind") == "signal" }.groupBy { it.text("frequency_hz")!!.toLong() }.entries.joinToString(",") { (hz, these) ->
        val said = these.groupBy { it.source }.values.joinToString(",") { it.last().let { one -> """{"source_id":"${one.source}","state":"${one.text("state")}","basis":"${one.text("basis")}","found_at":${one.report["found_at"]}}""" } }
        """{"frequency_hz":$hz,"title":"Made up","station":{"state":"${looks(hz)}"},"comparison":"differ","sources":[$said]}"""
    }

    fun squares() = findings.mapNotNull { one ->
        val at = one.report["place"]?.jsonObject ?: return@mapNotNull null
        """{"latitude":${at["latitude"]},"longitude":${at["longitude"]},"size_deg":0.01,"findings":[{"source_id":"${one.source}","found_at":${one.report["found_at"]},"received_at":${one.report["found_at"]},"finding":${one.finding}}]}"""
    }
}
