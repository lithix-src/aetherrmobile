package aetherrf.core

import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapReaderTest {
    private val station = HandClock().let { clock -> SimulatedStation { clock.instant() } }
    @AfterTest fun close() = station.close()
    private fun read(shows: SimulatedShows) = runBlocking {
        station.radio = SimulatedRadio(shows = shows)
        MapReader(StationClient(station.url, station.owner.secret), "phone-made-up").read()
    }

    @Test fun `aircraft and ships are at their last position, and say when that was`() {
        val view = read(SimulatedShows())
        assertEquals(listOf("KLM1023", "MADE UP"), view.senders.map { it.name })
        assertEquals(17, java.time.Duration.between(view.senders[0].at, view.now).seconds)
        assertEquals("38,000 ft, descending", view.senders[0].detail)
        assertEquals("12 kt", view.senders[1].detail)
        assertEquals(2, view.aircraft?.heard)
    }

    @Test fun `what is no ship is not called one`() {
        val others = read(SimulatedShows(others = true)).senders.drop(2)
        assertEquals(listOf(Sender.Kind.MARK, Sender.Kind.LAND, Sender.Kind.RESCUE, Sender.Kind.BEACON, Sender.Kind.SHIP), others.map { it.kind })
        assertEquals(listOf("MB", "A station on land", "A rescue aircraft", "A distress beacon", "A ship"), others.map { it.name })
        assertEquals(listOf("Buoy or beacon, only on charts", "Station on land", "Rescue aircraft, 90 kt", "Distress beacon, or a test of one", ""), others.map { it.detail })
    }

    @Test fun `nobody listened is not none heard`() {
        val view = read(SimulatedShows(listened = false))
        assertTrue(view.senders.isEmpty())
        assertNull(view.aircraft)
        assertNull(view.ships)
    }

    @Test fun `only the squares of this phone are shown, never those of others`() {
        val view = read(SimulatedShows(places = listOf(Triple(51.48, 0.0, true), Triple(51.5, 0.02, false))))
        assertEquals(listOf(51.48 to true, 51.5 to false), view.squares.map { it.latitude to it.network })
        assertEquals(90, view.squares[0].delayMs)
    }

    @Test fun `the station says where it is, or that it does not know, or is too old to say`() {
        val at = StationPlace.At(51.61, 0.21, 100.0)
        for (one in listOf(at, StationPlace.Unknown, StationPlace.NotSaid)) assertEquals(one, read(SimulatedShows(station = one)).station)
        assertEquals(2, read(SimulatedShows(station = StationPlace.NotSaid)).senders.size) // The rest of the map is there all the same.
    }

    @Test fun `the address of an aircraft and the number of a ship are not kept`() =
        assertFalse(read(SimulatedShows()).toString().let { "4840d6" in it || "235000000" in it })

    @Test fun `a place on the map comes back from the picture`() {
        for ((lat, lon) in listOf(51.48 to 0.0, -33.9 to 151.2, 0.0 to -179.5)) {
            assertEquals(lat, Mercator.lat(Mercator.y(lat)), 1e-9)
            assertEquals(lon, Mercator.lon(Mercator.x(lon)), 1e-9)
        }
    }

    @Test fun `the view fits everything, also across the date line`() {
        val view = MapWindow.around(listOf(10.0 to 179.0, 12.0 to -179.0), 400f, 300f)!!
        for (lon in listOf(179.0, -179.0)) assertTrue(kotlin.math.abs(Mercator.near(Mercator.x(lon), view.x) - view.x) * view.width < 200)
        assertTrue(view.width > 256 * 4)
        assertNull(MapWindow.around(emptyList(), 400f, 300f))
    }

    @Test fun `zooming keeps the middle and has an end`() {
        val from = MapWindow(0.5, 0.33, 4096.0)
        val near = (1..30).fold(from) { it, _ -> it.zoomed(2.0, 400f, 300f) }
        assertEquals(from.x, near.x, 1e-9)
        assertEquals(256 * Math.pow(2.0, 12.5), near.width, 1.0)
    }

    @Test fun `a tile is read as the station sends it`() {
        val tile = BaseTile.parse("""{"per_degree":100,"land":[[0,0,100,0,0,100],[5,5,1,1]],"tiles":["45_0"],"towns":[["Paris",235,386,17]]}""", west = 0.0, south = 45.0)
        assertEquals(setOf("45_0"), tile.tiles)
        assertEquals(6, tile.land[0].size)
        assertEquals(Mercator.x(1.0), tile.land[0][2], 1e-9)
        assertEquals(Mercator.y(46.0), tile.land[0][5], 1e-9)
        assertEquals("Paris", tile.names.single().name)
        assertEquals(1.7, tile.names.single().zoom)
    }

    @Test fun `the tiles that a view needs are named as the station names them`() {
        val world = BaseTile.parse("""{"per_degree":1,"tiles":["45_0","45_-15","45_-180","30_165"]}""", -180.0, -90.0)
        val names = BaseTile.wanted(MapWindow(Mercator.x(0.0), Mercator.y(50.0), 256 * 64.0), 400f, 300f, world)
        assertEquals(setOf("45_0", "45_-15"), names.map { it.name }.toSet())
        val over = BaseTile.wanted(MapWindow(Mercator.x(179.9), Mercator.y(47.0), 256 * 64.0), 400f, 300f, world)
        assertEquals(1, over.single { it.name == "45_-180" }.turn)
    }
}
