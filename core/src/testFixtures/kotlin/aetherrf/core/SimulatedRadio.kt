package aetherrf.core

import java.time.Instant

/** What a made-up radio received: some FM stations, or nothing, or no look at all. */
class SimulatedRadio(
    val signals: List<Pair<Long, Double>> = listOf(94_884_810L to 38.5, 103_691_195L to 33.5, 98_492_877L to 32.0),
    val looked: Boolean = true,
    val state: String = "ok",
    val mode: String = "simulation",
    val spectrumGone: Boolean = false,
    val held: Boolean = false,
    val minutesAgo: Long = 5,
    /** A check of everything after the look at FM, as a refresh of the station ends with. It is coarse, and has every signal. */
    val everything: Boolean = false,
    val shows: SimulatedShows? = SimulatedShows(),
) {
    fun answer(path: String, now: Instant): String? = when {
        path == "/v1/station" -> """{"station_id":"made-up","version":"simulated","mode":"$mode","now":"$now","receiver":{"state":"$state"}${if (held) ""","hold":{"since":"$now"}""" else ""}}"""
        path == "/v1/signals" -> signals(now)
        path == "/v1/situation" -> shows?.situation(now)
        path == "/v1/channels" -> shows?.channels(now)
        path == "/v1/positions" -> shows?.positions(now)
        path == "/v1/mesh" -> shows?.mesh(now)
        path == "/v1/observations/obs_fm/spectrum/outline" && !spectrumGone -> outline()
        else -> null
    }

    private fun signals(now: Instant): String {
        val at = now.minusSeconds(minutesAgo * 60)
        val list = signals.joinToString(",") { (hz, db) ->
            """{"frequency_hz":$hz,"above_noise_db":$db,"level_db":${db - 73.5},"title":"FM radio station","type":"fm_broadcast","basis":"band_plan","playable":true,"measured_at":"$at","observation_id":"${if (everything) "obs_all" else "obs_fm"}","receiver_id":"main","profile_id":"fm_baseline"}"""
        }
        val whole = """{"observation_id":"obs_all","band":"many bands","from_hz":1000000,"to_hz":6000000000,"at":"$now","signals":${signals.size + 9},"receiver_id":"main","profile_id":"reception-check"},"""
        val looks = if (!looked) "" else (if (everything) whole else "") +
            """{"observation_id":"obs_433","band":"Amateur radio, 70 cm","from_hz":430000000,"to_hz":440000000,"at":"$now","signals":0,"receiver_id":"main","profile_id":"sensors"},
               {"observation_id":"obs_fm","band":"FM radio","from_hz":88000000,"to_hz":108000000,"at":"$at","signals":${signals.size},"receiver_id":"main","profile_id":"fm_baseline"}"""
        return """{"from":"$at","to":"$now","summary":"Made up","kinds":[],"messages":[${shows?.messages(now).orEmpty()}],"signals":[$list],"signals_total":${signals.size},"looked":[$looks]}"""
    }

    private fun outline(): String {
        val points = (0 until 170).joinToString(",") { i ->
            val from = 88_000_000L + i * 20_000_000L / 170
            val to = 88_000_000L + (i + 1) * 20_000_000L / 170
            val peak = signals.filter { it.first in from until to }.maxOfOrNull { it.second }
            // One hole, where the receiver gave no data.
            if (i == 60) "null" else """{"from_hz":$from,"to_hz":$to,"low_db":-75,"middle_db":-73.5,"high_db":${-73.5 + (peak ?: (i % 3).toDouble())}}"""
        }
        return """{"observation_id":"obs_fm","from_hz":88000000,"to_hz":108000000,"bin_width_hz":100000,"bins":200,"bins_without_data":1,"bins_per_point":2,"middle_db":-73.5,"points":[$points]}"""
    }
}
