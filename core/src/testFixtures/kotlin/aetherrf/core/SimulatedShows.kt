package aetherrf.core

import java.time.Instant

/** What a made-up station says beside the signals: what arrives here, how things are, who was heard, and what phones found. */
class SimulatedShows(
    val everySeconds: Int = 1800,
    val news: Boolean = true,
    /** Whether anybody listened for aircraft and ships in the last hour. */
    val listened: Boolean = true,
    /** The phone's own findings: latitude, longitude, and whether there was a network. */
    val places: List<Triple<Double, Double, Boolean>> = emptyList(),
    val sourceId: String = "phone-made-up",
    /** How many FM stations arrive beside the usual four. With any, one more is on the air and could not be received. */
    val moreFm: Int = 0,
    /** A list of television as long as in a big city. Some of it was not in the newest look, and one has a name. */
    val manyTv: Boolean = false,
    /** What the station says about its own place. An older one has no such call. */
    val station: StationPlace = StationPlace.NotSaid,
    /** Whether others than ships were heard on the ships' channels too: a mark on charts, a station on land, and so on. */
    val others: Boolean = false,
) {
    private val fm = listOf(94_900_000L, 103_700_000L, 98_500_000L, 92_500_000L) + (1..moreFm).map { 88_100_000L + it * 200_000L }

    fun stationPlace(now: Instant): String? = when (station) {
        StationPlace.NotSaid -> null
        StationPlace.Unknown -> """{"known":false}"""
        is StationPlace.At -> """{"known":true,"place":{"latitude":${station.latitude},"longitude":${station.longitude},"accuracy_m":${station.accuracyM},"source":"map","set_at":"$now"}}"""
    }

    /** round is what POST /v1/refresh started, as JSON. */
    fun refresh(now: Instant, round: String?): String {
        val at = now.minusSeconds(240)
        fun kind(id: String, title: String, n: Int, words: String, looked: Boolean = true) =
            """{"can":true,"kind":"$id","title":"$title","summary":"$words","now":$n${if (looked) ""","looked_at":"$at","observation_id":"obs_$id"""" else ""}}"""
        val kinds = listOf(
            kind("television", "Television", 3, "3 channels"), kind("fm_radio", "FM radio", 10, "10 stations"),
            kind("weather_radio", "NOAA weather radio", 0, "Nobody has looked", looked = false), kind("aircraft", "Aircraft", 14, "14 aircraft"),
            kind("ships", "Ships", 2, "2 ships"), kind("sensors", "Sensors and remotes", 4, "4 senders"), kind("everything", "Everything else", 13, "13 signals"),
        ).joinToString(",")
        val fresh = if (!news) "" else """{"kind":"television","state":"new","title":"Channel 25","why":"30 dB above the noise, and in neither of the two looks before","actions":["watch"],"frequency_hz":539000000,"observation_id":"obs_television","seen_at":"$at"},
            {"kind":"aircraft","state":"busier","title":"Aircraft","why":"14 heard, usually 5 in the same time","actions":["show_map"],"now":14,"usual":5,"observation_id":"obs_aircraft","seen_at":"$at"}"""
        return """{"as_of":"$now","every_seconds":$everySeconds,"kinds":[$kinds],"looked_at":"$at","news":[$fresh],"news_summary":"Made up","summary":"Made up"${round?.let { ""","round":$it""" } ?: ""}}"""
    }

    fun situation(now: Instant) = """{"as_of":"$now","simulated":true,"summary":"Made up","items":[
        {"topic":"warnings","state":"unknown","title":"No word from weather radio","detail":"Nobody has listened to weather radio in the last 24 hours."},
        {"topic":"usual_signals","state":"good","title":"The usual signals are there","detail":"10 signals are as before.","at":"$now"},
        {"topic":"outages","state":"attention","title":"The station was off for 65 minutes","detail":"Its computer may have lost power.","at":"$now"}]}"""

    fun channels(now: Instant): String {
        fun fm(hz: Long) = """{"above_noise_db":30,"frequency_hz":$hz,"kept":false,"observation_id":"obs_fm","received":false,"receiver_id":"main","seen_at":"$now","state":"here","title":"${hz / 1e6} MHz"}"""
        fun tv(n: Int, hz: Long) = """{"above_noise_db":26,"channel":$n,"frequency_hz":$hz,"kept":false,"observation_id":"obs_tv","received":false,"receiver_id":"main","seen_at":"$now","state":"${if (n in listOf(26, 21, 9)) "missed" else "here"}"${if (n == 28) ""","name":"Local news"""" else ""},"title":"Channel $n"}"""
        val tv = if (!manyTv) listOf(25, 15, 33) else listOf(32, 16, 22, 11, 20, 27, 34, 6, 25, 15, 33, 28, 30, 36, 7, 13, 18, 19, 31, 35, 24, 29, 26, 21, 9)
        return """{"as_of":"$now","kinds":[
            {"type":"tv_broadcast","title":"Television","can_play":true,"summary":"${tv.size} arrive here now.","looked_at":"$now","more":0,"look_with":[],"unreadable":[],"channels":[${tv.joinToString(",") { tv(it, (Dial.read("$it", emptyList()) as Dialed.Plays).broadcast.frequencyHz) }}]},
            {"type":"fm_broadcast","title":"FM radio","can_play":true,"summary":"4 arrive here now.","looked_at":"$now","more":${maxOf(0, fm.size - 50)},"look_with":[],"unreadable":[${if (moreFm > 0) fm(107_100_000) else ""}],"channels":[${fm.take(50).joinToString(",", transform = ::fm)}]},
            {"type":"weather_radio","title":"NOAA weather radio","can_play":true,"summary":"Nobody has looked.","more":0,"look_with":[],"unreadable":[],"channels":[]}]}"""
    }

    fun messages(now: Instant) = """{"at":"$now","kind":"aircraft","listened_seconds":30,"observation_id":"obs_aircraft","senders":14,"state":"heard","summary":"Heard: 14 aircraft.","title":"Aircraft messages"},
        {"kind":"ships","state":"not_checked","summary":"Nobody has listened.","title":"Ship messages"}"""

    fun positions(now: Instant): String {
        val at = now.minusSeconds(17)
        val looked = if (listened) """{"records":1,"senders":2,"with_position":1,"last_ended_at":"$at"}""" else """{"records":0,"senders":0,"with_position":0}"""
        val list = if (!listened) "" else """{"kind":"aircraft","observation_id":"obs_aircraft","aircraft":{"address":"4840d6","address_kind":"icao","callsign":"KLM1023","altitude_ft":38000,"vertical_rate_fpm":-832,"on_ground":false,"track_deg":182.9,"latitude":52.2572,"longitude":3.91937,"position_at":"$at","messages":9}},
            {"kind":"ships","observation_id":"obs_ships","ship":{"mmsi":"235000000","kind":"class_a","name":"MADE UP","speed_kt":12.3,"course_deg":224,"latitude":51.5,"longitude":1.2,"position_at":"$at","messages":11}}"""
        fun other(kind: String, mmsi: String, lat: Double, more: String = "") = """,{"kind":"ships","observation_id":"obs_ships","ship":{"mmsi":"$mmsi","kind":"$kind"$more,"latitude":$lat,"longitude":1.5,"position_at":"$at","messages":3}}"""
        val more = if (!others) "" else other("aid_to_navigation", "992350000", 51.3, ""","name":"MB","virtual":true""") + other("base_station", "002350000", 51.1) +
            other("rescue_aircraft", "111235000", 51.7, ""","speed_kt":90.2,"course_deg":10""") + other("emergency_device", "972350000", 51.9) + other("class_b", "235000001", 52.0)
        return """{"mode":"simulation","from":"${now.minusSeconds(3600)}","to":"$now","omitted":0,"looked":{"aircraft":$looked,"ships":$looked},"positions":[$list$more]}"""
    }

    /** What phones and others of this test reported, and the made-up places. */
    fun mesh(now: Instant, sources: Collection<SimulatedStation.Source>, places: Boolean): String {
        val squares = this.places.map { (lat, lon, network) ->
            fun kept(source: String, finding: String) = """{"source_id":"$source","found_at":"$now","received_at":"$now","finding":$finding}"""
            val own = if (network) """{"kind":"connection","state":"found","basis":"measured","via":"cellular","delay_ms":90}""" else """{"kind":"connection","state":"nothing","basis":"device"}"""
            // Another phone reported there too. The map never shows what others did.
            """{"latitude":$lat,"longitude":$lon,"size_deg":0.01,"findings":[${kept(sourceId, own)},${kept("phone-of-someone", own)}]}"""
        } + """{"latitude":48.86,"longitude":2.35,"size_deg":0.01,"findings":[{"source_id":"phone-of-someone","found_at":"$now","received_at":"$now","finding":{"kind":"connection","state":"nothing","basis":"device"}}]}"""
        val all = SimulatedMesh(sources) { hz -> if (Dial.near(hz)?.first == Dial.WEATHER) "not_looked" else if (Dial.near(hz)?.second in listOf(539_000_000L, 479_000_000L, 587_000_000L) + fm) "found" else "nothing" }
        return """{"from":"${now.minusSeconds(3600)}","to":"$now","simulated":true,"sources":[${all.sources()}],"kinds":[],"radios":[],
            "signals":[${all.signals()}]${if (places) ""","places":[${(all.squares() + squares).joinToString(",")}]""" else ""}}"""
    }
}
