package io.github.takenoko4096.bcl.tokenizer

import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.Range

// end inclusive
data class SourceSpan(val start: SourcePosition, val end: SourcePosition) {
    init {
        require(end.index >= start.index) {
            "Invalid source span: $start..$end"
        }
    }

    val startIndex: Int
        get() = start.index

    val endIndexExclusive: Int
        get() = end.index + 1

    val length: Int
        get() = end.index - start.index + 1

    operator fun contains(other: SourceSpan) = startIndex <= other.startIndex && endIndexExclusive >= other.endIndexExclusive

    operator fun contains(position: SourcePosition) = position.index in startIndex until endIndexExclusive

    /**
     * 既存 API。
     * LSP Position は UTF-16 基準。
     */
    operator fun contains(position: Position): Boolean {
        return if (position.line == start.line) {
            position.character >= start.column
        }
        else if (position.line == end.line) {
            position.character <= end.column
        }
        else if (start.line < position.line && position.line < end.line) {
            true
        }
        else {
            false
        }
    }

    /**
     * 先頭と末尾の1文字を除いた範囲。
     */
    @Deprecated("手動でやれ")
    fun trimEdge(sourceCode: String): SourceSpan? {
        val newStartIndex = startIndex + 1
        val newEndIndex = end.index - 1

        if (newStartIndex > newEndIndex) return null

        val newStart = SourcePosition.toSourcePosition(
            sourceCode,
            newStartIndex,
        ) ?: return null

        val newEnd = SourcePosition.toSourcePosition(
            sourceCode,
            newEndIndex,
        ) ?: return null

        return SourceSpan(newStart, newEnd)
    }

    /**
     * 旧 API。
     * 同一行内での利用を想定した互換性用。
     */
    @Deprecated("Use trimEdge(sourceCode) for correct multiline handling.")
    fun trimEdge(): SourceSpan? {
        val newStartIndex = startIndex + 1
        val newEndIndex = end.index - 1

        if (newStartIndex > newEndIndex) return null

        return SourceSpan(
            start.copy(column = start.column + 1, index = newStartIndex),
            end.copy(column = end.column - 1, index = newEndIndex),
        )
    }

    /**
     * 除外範囲を取り除いた残りの範囲を返す。
     *
     * 全ての演算を絶対インデックス基準で行う。
     */
    fun exclude(sourceCode: String, exclusions: List<SourceSpan>): List<SourceSpan> {
        var remaining = listOf(startIndex until endIndexExclusive)

        for (exclusion in exclusions) {
            val exclusionRange = exclusion.startIndex until exclusion.endIndexExclusive

            remaining = remaining.flatMap { range ->
                if (range.last < exclusionRange.first || exclusionRange.last < range.first) {
                    listOf(range)
                }
                else {
                    buildList {
                        if (range.first < exclusionRange.first) {
                            add(range.first until exclusionRange.first)
                        }

                        if (exclusionRange.last < range.last) {
                            add((exclusionRange.last + 1)..range.last)
                        }
                    }
                }
            }
        }

        return remaining.mapNotNull { range ->
            if (range.isEmpty()) return@mapNotNull null

            val newStart = SourcePosition.toSourcePosition(
                sourceCode,
                range.first,
            ) ?: return@mapNotNull null

            val newEnd = SourcePosition.toSourcePosition(
                sourceCode,
                range.last,
            ) ?: return@mapNotNull null

            SourceSpan(newStart, newEnd)
        }
    }

    /**
     * 旧 API。
     */
    @Deprecated("Use exclude(exclusions, sourceCode) for correct multiline handling.")
    fun exclude(exclusions: List<SourceSpan>): List<SourceSpan> {
        var remaining = listOf(this)

        for (exclusion in exclusions) {
            remaining = remaining.flatMap { span ->
                if (exclusion.end.index < span.start.index || span.end.index < exclusion.start.index) {
                    listOf(span)
                }
                else {
                    buildList {
                        if (span.start.index < exclusion.start.index) {
                            add(SourceSpan(span.start, exclusion.start - SourcePosition.ONE))
                        }
                        if (exclusion.end.index < span.end.index) {
                            add(SourceSpan(exclusion.end + SourcePosition.ONE, span.end))
                        }
                    }
                }
            }
        }

        return remaining
    }

    fun toLsp4jRange(sourceCode: String): Range {
        val endI = if (end.index == sourceCode.length) {
            end.index
        }
        else {
            endIndexExclusive
        }

        val endExclusive = SourcePosition.toSourcePosition(
            sourceCode,
            endI,
        ) ?: throw IllegalArgumentException("SourceSpan end exceeds source code length: endIndexExclusive = $endIndexExclusive, sourceCode.length = ${sourceCode.length}")

        return Range(
            start.toLsp4jPosition(),
            endExclusive.toLsp4jPosition(),
        )
    }

    /**
     * 旧 API。
     * 複数行にまたがる範囲では正確な end-exclusive を計算できない。
     */
    @Deprecated("Use toLsp4jRange(sourceCode) for correct multiline handling.")
    fun toLsp4jRange() = Range(
        start.toLsp4jPosition(),
        Position(end.line, end.column + 1)
    )

    fun getStringFromSourceCode(sourceCode: String): String {
        if (sourceCode.isEmpty()) return ""

        val from = startIndex.coerceIn(0, sourceCode.length)
        val toExclusive = endIndexExclusive.coerceIn(0, sourceCode.length)

        if (from >= toExclusive) return ""

        return sourceCode.substring(from, toExclusive)
    }

    fun toTokenIndexRange(tokens: List<Token>): OpenEndRange<Int> {
        var start = tokens.indexOfFirst { it.sourceSpan.start.index >= start.index }

        if (start == -1) {
            start = tokens.lastIndex
        }

        var endExclusive = tokens.indexOfFirst { it.sourceSpan.end.index > end.index }

        if (endExclusive == -1) {
            endExclusive = tokens.size
        }

        return start..<endExclusive
    }

    fun toSourceRange(sourceCode: String): SourceRange {
        val endExclusive = SourcePosition.toSourcePosition(sourceCode, end.index + 1)!!
        return SourceRange(start, endExclusive)
    }

    companion object {
        fun toSourceSpan(sourceCode: String, range: IntRange): SourceSpan {
            require(!range.isEmpty())
            require(range.first >= 0)
            require(range.last < sourceCode.length)

            val start = SourcePosition.toSourcePosition(sourceCode, range.first)!!
            val end = SourcePosition.toSourcePosition(sourceCode, range.last)!!

            return SourceSpan(start, end)
        }

        fun toSourceSpanOrNull(sourceCode: String, range: IntRange): SourceSpan? {
            require(!range.isEmpty())
            require(range.first >= 0)
            require(range.last < sourceCode.length)

            val start = SourcePosition.toSourcePosition(sourceCode, range.first)
            val end = SourcePosition.toSourcePosition(sourceCode, range.last)

            if (start == null || end == null) {
                return null
            }

            if (start.index > end.index) {
                return null
            }

            return SourceSpan(start, end)
        }

        fun toLsp4jRange(start: SourcePosition, endExclusive: SourcePosition): Range {
            return Range(
                start.toLsp4jPosition(),
                endExclusive.toLsp4jPosition(),
            )
        }
    }
}
