package aetherrf.app

import aetherrf.core.Asker
import aetherrf.core.BaseTile
import aetherrf.core.Broadcast
import aetherrf.core.Ears
import aetherrf.core.MapReader
import aetherrf.core.MapView
import aetherrf.core.Medium
import aetherrf.core.NoAnswer
import aetherrf.core.PageAction
import aetherrf.core.Player
import aetherrf.core.Refused
import aetherrf.core.Rights
import aetherrf.core.StationClient
import aetherrf.core.Tuner
import aetherrf.core.Voice
import aetherrf.core.endRefresh
import aetherrf.core.mapTile
import aetherrf.core.refresh
import aetherrf.core.rights
import aetherrf.core.voice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What makes sound and pictures on this phone, and what hears. */
class Media(val player: Player, val ears: Ears)

data class DeskShown(
    val rights: Rights = Rights(),
    /** Whether the rights were read. Until then nothing says that something is missing. */
    val known: Boolean = false,
    /** Whether the station understands speech now. */
    val voice: Boolean = false,
    /** Whether the station was asked to begin or end a refresh, and has not answered yet. */
    val asking: Boolean = false,
    val problem: String? = null,
    val volume: Float = 1f,
    val map: MapView? = null,
    val mapProblem: String? = null,
)

/** What someone does at the station from this phone: refresh, listen, watch, ask, and look at the map. There is one for each login. */
class Desk(private val station: StationClient, val sourceId: String, private val scope: CoroutineScope, media: Media) {
    private val mutable = MutableStateFlow(DeskShown())
    val state: StateFlow<DeskShown> = mutable.asStateFlow()
    private val player = media.player
    val tuner = Tuner(station, player, scope)
    val asker = Asker(station, scope, media.ears, act = ::carryOut)

    private val drawn = MutableStateFlow<Map<String, BaseTile>>(emptyMap())
    val tiles: StateFlow<Map<String, BaseTile>> = drawn.asStateFlow()
    private val underWay = mutableSetOf<String>()

    // While someone talks, or the station does, a broadcast is only quiet.
    private val ducking = scope.launch {
        combine(mutable.map { it.volume }, asker.state.map { it.voice != Voice.IDLE }) { volume, talks -> if (talks) volume * QUIET else volume }
            .distinctUntilChanged().collect(player::volume)
    }

    /** Reads what this login may do. It is asked again with every look at the station, because its owner can change it. */
    suspend fun learn() {
        try {
            val rights = station.rights()
            val voice = rights.ask && station.voice()?.state == "ready"
            mutable.update { it.copy(rights = rights, known = true, voice = voice) }
        } catch (_: NoAnswer) { // What was known stays, and the next look at the station says what is wrong.
        } catch (_: Refused) {
        }
    }

    fun refresh(on: Boolean, then: () -> Unit) {
        if (!mutable.value.rights.refresh || mutable.value.asking) return
        mutable.update { it.copy(asking = true, problem = null) }
        attempt { try { if (on) station.refresh() else station.endRefresh(); then() } finally { mutable.update { it.copy(asking = false) } } }
    }

    fun listen(what: Broadcast) {
        mutable.update { it.copy(problem = null) }
        tuner.start(what, mutable.value.rights)
    }

    fun volume(part: Float) {
        val now = part.coerceIn(0f, 1f)
        mutable.update { it.copy(volume = now) }
        if (asker.state.value.voice == Voice.IDLE) player.volume(now)
    }

    /** Does what an answer of the agent says, with this phone's own login. */
    fun carryOut(what: PageAction) {
        val hz = what.frequency_hz
        val step = 0.15f
        when (what.action) {
            "listen" if hz != null -> listen(Broadcast(if (what.player == "video") Medium.WATCH else Medium.LISTEN, hz, what.title.removePrefix("Listen to ").removePrefix("Watch "), what.program))
            "stop" -> tuner.stop()
            "control" -> when (what.control) {
                "play" -> tuner.pause(false)
                "pause" -> tuner.pause(true)
                "mute" -> volume(0f)
                "unmute" -> volume(1f)
                "louder" -> volume(mutable.value.volume + step)
                "quieter" -> volume(mutable.value.volume - step)
                "volume" -> volume((what.volume ?: 100) / 100f)
                "start_recording" -> tuner.record(true)
                "stop_recording" -> tuner.record(false)
                else -> cannot(what)
            }
            else -> cannot(what)
        }
    }

    private fun cannot(what: PageAction) = mutable.update { it.copy(problem = "“${what.title}” works only on the station’s page. The app cannot do it yet.") }

    /** Says whether the map could be read. One lost answer says nothing about the station: the line on top of every screen does. */
    fun readMap(): Deferred<Boolean> = scope.async {
        val problem = try {
            val view = MapReader(station, sourceId).read()
            mutable.update { it.copy(map = view, mapProblem = null) }
            return@async true
        } catch (_: NoAnswer) { null } catch (e: Refused) { "The station refused: ${e.detail}".takeIf { e.status < 500 } }
        mutable.update { it.copy(mapProblem = problem ?: "The map could not be read just now${if (it.map == null) "" else ", so this is as it was"}. The app tries again by itself.") }
        false
    }

    /** Asks for the pieces of the map that are missing. The first one is the picture of the whole world. */
    fun wantTiles(which: List<BaseTile.Wanted>) {
        for (one in which.map { Triple(it.name, it.west, it.south) } + Triple(WORLD, -180.0, -90.0)) {
            if (one.first in drawn.value || !underWay.add(one.first)) continue
            scope.launch {
                try {
                    val tile = withContext(Dispatchers.Default) { station.mapTile(one.first, one.second, one.third) }
                    drawn.update { old -> (old + (one.first to tile)).let { if (it.size > MOST_TILES) it - it.keys.first { k -> k != WORLD } else it } }
                } catch (_: NoAnswer) { // It is asked for again with the next look at the map.
                } catch (_: Refused) {
                } finally { underWay -= one.first }
            }
        }
    }

    /** The app is out of sight. Nothing goes on that holds the station's radio or the microphone. */
    fun leave() {
        tuner.stop()
        asker.quiet()
    }

    /** The phone forgets the station. */
    fun close() {
        leave()
        asker.anew()
        ducking.cancel()
    }

    private fun attempt(what: suspend () -> Unit) = scope.launch {
        val words = try { what(); return@launch } catch (_: NoAnswer) { "The station does not answer. Try again." } catch (e: Refused) { e.reason?.let { aetherrf.core.why(it) } ?: "The station refused: ${e.detail}" }
        mutable.update { it.copy(problem = words) }
    }

    companion object {
        const val WORLD = "world"
        private const val QUIET = 0.15f
        private const val MOST_TILES = 24
    }
}
