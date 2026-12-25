package gdarai.audioknizka

import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterSeekTest {
    @Test
    fun rewindsTwoSecondsBeforePlaybackWithoutPassingChapterStart() {
        assertEquals(8_000, ChapterSeek.rewindForPlayback(10_000))
        assertEquals(0, ChapterSeek.rewindForPlayback(2_000))
        assertEquals(0, ChapterSeek.rewindForPlayback(1_000))
        assertEquals(0, ChapterSeek.rewindForPlayback(0))
        assertEquals(Int.MAX_VALUE - 2_000, ChapterSeek.rewindForPlayback(Int.MAX_VALUE))
    }

    @Test
    fun stepsWithinCurrentFile() {
        assertEquals(ChapterSeek.Result(20_000, false), ChapterSeek.step(10_000, 1, 60_000, 10))
        assertEquals(ChapterSeek.Result(10_000, false), ChapterSeek.step(20_000, -1, 60_000, 10))
        assertEquals(ChapterSeek.Result(50_000, false), ChapterSeek.step(20_000, 1, 90_000, 30))
        assertEquals(ChapterSeek.Result(20_000, false), ChapterSeek.step(50_000, -1, 90_000, 30))
    }

    @Test
    fun stopsAtStartAndEnd() {
        assertEquals(ChapterSeek.Result(0, true), ChapterSeek.step(4_000, -1, 60_000, 10))
        assertEquals(ChapterSeek.Result(59_000, true), ChapterSeek.step(55_000, 1, 60_000, 10))
        assertEquals(ChapterSeek.Result(0, true), ChapterSeek.step(0, 1, 0, 10))
        assertEquals(ChapterSeek.Result(59_000, true), ChapterSeek.step(49_000, 1, 60_000, 10))
        assertEquals(ChapterSeek.Result(59_000, true), ChapterSeek.step(35_000, 1, 60_000, 30))
        assertEquals(ChapterSeek.Result(0, true), ChapterSeek.step(25_000, -1, 60_000, 30))
    }

    @Test
    fun handlesUnpreparedAudioAndLargePositions() {
        assertEquals(ChapterSeek.Result(10_000, false), ChapterSeek.step(0, 1, null, 10))
        assertEquals(
            ChapterSeek.Result(Int.MAX_VALUE, false),
            ChapterSeek.step(Int.MAX_VALUE - 1, 1, null, 30)
        )
    }

    @Test
    fun increasesStepOnlyAfterNinetySecondsSkipped() {
        assertEquals(10, ChapterSeek.incrementSeconds(0))
        assertEquals(10, ChapterSeek.incrementSeconds(90))
        assertEquals(30, ChapterSeek.incrementSeconds(100))
    }
}
