package aetherrf.app

import aetherrf.app.play.Pipe
import aetherrf.core.Fragments
import aetherrf.core.SimulatedControls
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.concurrent.thread

/** What the station sends goes through the real reader of the player. Whether a phone decodes and shows it, only a phone can tell. */
@RunWith(RobolectricTestRunner::class)
class LiveVideoTest {
    private class Track(val type: Int) : TrackOutput {
        var format: Format? = null
        val times = mutableListOf<Long>()
        var firstIsKey = false
        override fun format(format: Format) { this.format = format }
        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int { val b = ByteArray(length); return input.read(b, 0, length) }
        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) { data.skipBytes(length) }
        override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
            if (times.isEmpty()) firstIsKey = flags and C.BUFFER_FLAG_KEY_FRAME != 0
            times += timeUs
        }
    }

    private fun read(vararg pieces: ByteArray): Map<Int, Track> {
        val pipe = Pipe()
        thread { for (p in pieces) { pipe.add(p); Thread.sleep(20) }; pipe.end() }
        val source = pipe.source().apply { open(androidx.media3.datasource.DataSpec(Pipe.ADDRESS)) }
        val tracks = mutableMapOf<Int, Track>()
        val reader = Pipe.extractor()
        reader.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int) = tracks.getOrPut(type) { Track(type) }
            override fun endTracks() = Unit
            override fun seekMap(seekMap: SeekMap) = Unit
        })
        val input = DefaultExtractorInput(source, 0, C.LENGTH_UNSET.toLong())
        while (reader.read(input, PositionHolder()) != Extractor.RESULT_END_OF_INPUT) Unit
        return tracks
    }

    @Test fun `the player reads picture and sound of what arrives`() {
        val card = SimulatedControls.card
        val tracks = read(card[0], card[1], card[2])
        assertEquals("video/avc", tracks.getValue(C.TRACK_TYPE_VIDEO).format!!.sampleMimeType)
        assertEquals("audio/mp4a-latm", tracks.getValue(C.TRACK_TYPE_AUDIO).format!!.sampleMimeType)
        assertTrue(tracks.getValue(C.TRACK_TYPE_VIDEO).times.size > 30)
    }

    @Test fun `someone who comes later starts at zero, with a whole picture`() {
        val card = SimulatedControls.card
        val late = Fragments().apply { begin(card[0]) }
        val video = read(card[0], late.next(card[2])!!, late.next(card[3])!!).getValue(C.TRACK_TYPE_VIDEO)
        assertTrue("${video.times.first()}", video.times.first() < 100_000)
        assertTrue(video.firstIsKey)
        assertTrue(video.times.last() > 1_500_000)
    }
}
