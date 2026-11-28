package gdarai.audioknizka

import java.math.BigInteger

internal object ChapterOrder {
    private val number = Regex("[0-9]+")

    fun <T> sort(files: List<T>, name: (T) -> String): List<T> =
        files.sortedWith { left, right -> compareNames(name(left), name(right)) }

    private fun compareNames(left: String, right: String): Int {
        val leftNumbers = number.findAll(left.substringBeforeLast('.')).map { BigInteger(it.value) }.toList()
        val rightNumbers = number.findAll(right.substringBeforeLast('.')).map { BigInteger(it.value) }.toList()
        if (leftNumbers.isEmpty() != rightNumbers.isEmpty()) {
            return if (leftNumbers.isEmpty()) 1 else -1
        }
        for (index in 0 until minOf(leftNumbers.size, rightNumbers.size)) {
            val comparison = leftNumbers[index].compareTo(rightNumbers[index])
            if (comparison != 0) return comparison
        }
        if (leftNumbers.size != rightNumbers.size) {
            return leftNumbers.size.compareTo(rightNumbers.size)
        }
        return left.compareTo(right, ignoreCase = true).takeIf { it != 0 }
            ?: left.compareTo(right)
    }

    fun previousIndex(index: Int, positionMs: Int): Int =
        if (positionMs >= 1_000) index else (index - 1).coerceAtLeast(0)

    fun nextIndex(index: Int, count: Int): Int = (index + 1).coerceAtMost(count - 1)
}
