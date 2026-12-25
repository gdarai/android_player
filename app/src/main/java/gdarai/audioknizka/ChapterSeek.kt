package gdarai.audioknizka

internal object ChapterSeek {
    data class Result(val positionMs: Int, val atLimit: Boolean)

    fun rewindForPlayback(positionMs: Int): Int = (positionMs - 2_000).coerceAtLeast(0)

    fun incrementSeconds(skippedSeconds: Int): Int = if (skippedSeconds > 90) 30 else 10

    fun step(positionMs: Int, direction: Int, durationMs: Int?, incrementSeconds: Int): Result {
        require(direction == -1 || direction == 1)
        require(incrementSeconds > 0)
        val lastPosition = durationMs?.let { (it - 1_000).coerceAtLeast(0) }
        val proposed = positionMs.toLong() + direction * incrementSeconds.toLong() * 1_000L
        val bounded = proposed.coerceIn(0L, (lastPosition ?: Int.MAX_VALUE).toLong())
        return Result(
            bounded.toInt(),
            proposed <= 0L && direction < 0 ||
                lastPosition != null && proposed >= lastPosition && direction > 0
        )
    }
}
