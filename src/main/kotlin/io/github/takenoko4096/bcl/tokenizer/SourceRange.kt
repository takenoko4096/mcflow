package io.github.takenoko4096.bcl.tokenizer

import java.util.Objects

/**
 * end exclusive
 */
class SourceRange(val start: SourcePosition, val endExclusive: SourcePosition) {
    private typealias Lsp4jRange = org.eclipse.lsp4j.Range
    // private typealias TreeSitterRange = io.github.treesitter.jtreesitter.Range

    init {
        require(start.index <= endExclusive.index)
    }

    val isEmpty: Boolean
        get() = start == endExclusive

    val isNotEmpty: Boolean
        get() = !isEmpty

    val length: Int
        get() = endExclusive.index - start.index

    override fun hashCode(): Int {
        return Objects.hash(start, endExclusive)
    }

    override fun equals(other: Any?): Boolean {
        if (other !is SourceRange) return false
        return start == other.start && endExclusive == other.endExclusive
    }

    operator fun contains(sourcePosition: SourcePosition): Boolean {
        return start.index <= sourcePosition.index && sourcePosition.index < endExclusive.index
    }

    operator fun contains(sourceRange: SourceRange): Boolean {
        return start.index <= sourceRange.start.index && sourceRange.endExclusive.index <= endExclusive.index
    }

    override fun toString(): String {
        return "SourceRange { [$start, $endExclusive) }"
    }

    fun toLsp4jRange(sourceCode: String): Lsp4jRange {
        val endExclusive = SourcePosition.toSourcePosition(
            sourceCode,
            endExclusive.index,
        ) ?: throw IllegalArgumentException("SourceSpan end exceeds source code length: endExclusive.index = ${endExclusive.index}, sourceCode.length = ${sourceCode.length}")

        return Lsp4jRange(
            start.toLsp4jPosition(),
            endExclusive.toLsp4jPosition(),
        )
    }

    @Deprecated("できるだけ使わないようにしようね")
    fun toSourceSpan(sourceCode: String): SourceSpan {
        if (isEmpty) {
            throw IllegalStateException("This source range is empty")
        }

        return SourceSpan(
            start,
            SourcePosition.toSourcePosition(sourceCode, endExclusive.index - 1)!!
        )
    }

    fun substring(string: String): String {
        require(endExclusive.index <= string.length) { "Maybe incorrect source code" }
        return string.substring(start.index, endExclusive.index)
    }

    fun exclude(sourceCode: String, vararg exclusions: SourceRange): List<SourceRange> {
        if (isEmpty || exclusions.isEmpty()) {
            return if (isEmpty) emptyList() else listOf(this)
        }

        val clippedRanges = exclusions
            .mapNotNull { exclusion ->
                val start = maxOf(start.index, exclusion.start.index)
                val end = minOf(endExclusive.index, exclusion.endExclusive.index)

                if (start < end) start until end else null
            }
            .sortedBy { it.first }

        if (clippedRanges.isEmpty()) return listOf(this)

        val result = mutableListOf<SourceRange>()
        var cursor = start.index

        for (range in clippedRanges) {
            val (excludeStart, excludeEnd) = range.first to range.last
            // 直前の除外範囲との重複を吸収
            if (excludeStart >= cursor) {
                if (cursor < excludeStart) {
                    result += SourceRange(
                        SourcePosition.toSourcePosition(sourceCode, cursor)!!,
                        SourcePosition.toSourcePosition(sourceCode, excludeStart)!!
                    )
                }
                cursor = excludeEnd
            }
            else {
                cursor = maxOf(cursor, excludeEnd)
            }

            if (cursor >= endExclusive.index) break
        }

        if (cursor < endExclusive.index) {
            result += SourceRange(
                SourcePosition.toSourcePosition(sourceCode, cursor)!!,
                endExclusive
            )
        }

        return result
    }
}
