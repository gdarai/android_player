package gdarai.audioknizka

internal object ChapterSeek {
    data class Result(val positionMs: Int, val atLimit: Boolean)

    fun step(positionMs: Int, direction: Int, durationMs: Int?): Result {
        require(direction == -1 || direction == 1)
        val lastPosition = durationMs?.let { (it - 1_000).coerceAtLeast(0) }
        val proposed = positionMs.toLong() + direction * 10_000L
        val bounded = proposed.coerceIn(0L, (lastPosition ?: Int.MAX_VALUE).toLong())
        return Result(
            bounded.toInt(),
            proposed <= 0L && direction < 0 ||
                lastPosition != null && proposed >= lastPosition && direction > 0
        )
    }
}
