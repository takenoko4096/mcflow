package io.github.takenoko4096.bcl.parser

import io.github.takenoko4096.bcl.tokenizer.SourcePosition
import io.github.takenoko4096.bcl.tokenizer.SourceSpan
import io.github.treesitter.jtreesitter.Point
import io.github.treesitter.jtreesitter.Range

data class SourceRange(val start: Int, val endExclusive: Int) {
    init {
        require(start >= 0)
        require(endExclusive >= start)
    }

    val isEmpty: Boolean
        get() = start == endExclusive

    val length: Int
        get() = endExclusive - start

    fun intersects(other: SourceRange): Boolean =
        !isEmpty &&
        !other.isEmpty &&
        start < other.endExclusive &&
        other.start < endExclusive

    fun touches(other: SourceRange): Boolean =
        if (isEmpty) {
            start >= other.start && start <= other.endExclusive
        }
        else if (other.isEmpty) {
            other.start in start..endExclusive
        }
        else {
            start <= other.endExclusive && other.start <= endExclusive
        }

    fun merge(other: SourceRange): SourceRange =
        SourceRange(
            minOf(start, other.start),
            maxOf(endExclusive, other.endExclusive)
        )

    fun toSourceSpan(sourceCode: String): SourceSpan? {
        if (isEmpty) return null
        if (endExclusive > sourceCode.length) return null

        val startPosition = SourcePosition.toSourcePosition(sourceCode, start)
            ?: return null

        val endPosition = SourcePosition.toSourcePosition(sourceCode, endExclusive - 1)
            ?: return null

        return SourceSpan(startPosition, endPosition)
    }

    companion object {
        fun from(sourceCode: String, range: Range): SourceRange {
            val start = SourcePosition.from(sourceCode, range.startPoint)
            val end = SourcePosition.from(sourceCode, range.endPoint)

            return SourceRange(start = start.index, endExclusive = end.index)
        }
    }
}
