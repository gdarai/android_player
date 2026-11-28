package gdarai.audioknizka

import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterSeekTest {
    @Test
    fun stepsWithinCurrentFile() {
        assertEquals(ChapterSeek.Result(20_000, false), ChapterSeek.step(10_000, 1, 60_000))
        assertEquals(ChapterSeek.Result(10_000, false), ChapterSeek.step(20_000, -1, 60_000))
    }

    @Test
    fun stopsAtStartAndEnd() {
        assertEquals(ChapterSeek.Result(0, true), ChapterSeek.step(4_000, -1, 60_000))
        assertEquals(ChapterSeek.Result(59_000, true), ChapterSeek.step(55_000, 1, 60_000))
        assertEquals(ChapterSeek.Result(0, true), ChapterSeek.step(0, 1, 0))
        assertEquals(ChapterSeek.Result(59_000, true), ChapterSeek.step(49_000, 1, 60_000))
    }

    @Test
    fun handlesUnpreparedAudioAndLargePositions() {
        assertEquals(ChapterSeek.Result(10_000, false), ChapterSeek.step(0, 1, null))
        assertEquals(
            ChapterSeek.Result(Int.MAX_VALUE, false),
            ChapterSeek.step(Int.MAX_VALUE - 1, 1, null)
        )
    }
}
