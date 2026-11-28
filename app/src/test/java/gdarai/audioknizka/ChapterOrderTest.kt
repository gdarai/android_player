package gdarai.audioknizka

import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterOrderTest {
    @Test
    fun sortsEveryNumberGroupNumericallyAndPlacesUnnumberedFilesLast() {
        val names = listOf("intro.mp3", "chapter 3-1.mp3", "chapter 2-10.mp3",
            "chapter 2-2.mp3", "chapter 02-2.mp3", "chapter 2.mp3", "after.mp3")

        assertEquals(
            listOf("chapter 2.mp3", "chapter 02-2.mp3", "chapter 2-2.mp3",
                "chapter 2-10.mp3", "chapter 3-1.mp3", "after.mp3", "intro.mp3"),
            ChapterOrder.sort(names) { it }
        )
    }

    @Test
    fun handlesLargeChapterNumbersWithoutOverflow() {
        assertEquals(
            listOf("12.mp3", "999999999999999999999.mp3"),
            ChapterOrder.sort(listOf("999999999999999999999.mp3", "12.mp3")) { it }
        )
    }

    @Test
    fun ignoresTheNumberInTheMp3Extension() {
        assertEquals(
            listOf("chapter 10.MP3", "chapter 20.mp3", "intro.mp3"),
            ChapterOrder.sort(listOf("intro.mp3", "chapter 20.mp3", "chapter 10.MP3")) { it }
        )
    }

    @Test
    fun previousRestartsAfterOneSecondAndClampsAtFirst() {
        assertEquals(2, ChapterOrder.previousIndex(2, 1_000))
        assertEquals(1, ChapterOrder.previousIndex(2, 999))
        assertEquals(0, ChapterOrder.previousIndex(0, 0))
    }

    @Test
    fun nextStopsAtLastChapter() {
        assertEquals(2, ChapterOrder.nextIndex(1, 3))
        assertEquals(2, ChapterOrder.nextIndex(2, 3))
    }
}
