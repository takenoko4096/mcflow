package io.github.takenoko4096.bcl.tokenizer

import io.github.treesitter.jtreesitter.Point
import org.eclipse.lsp4j.Position

// line, column, index starts with 0, index: index of kotlin.String
data class SourcePosition(val line: Int, val column: Int, val index: Int) {
    operator fun rangeTo(end: SourcePosition) = SourceSpan(this, end)

    /**
     * 既存 API との互換性のため残す。
     *
     * ただし、line / column / index を独立して加算する操作なので、
     * ソースコード上の位置計算には使用しないこと。
     */
    @Deprecated(
        "Use absolute index arithmetic with sourceCode instead.",
        ReplaceWith("SourcePosition.toSourcePosition(sourceCode, index + other.index)!!")
    )
    operator fun plus(other: SourcePosition) = SourcePosition(line + other.line, column + other.column, index + other.index,)

    @Deprecated("Use absolute index arithmetic with sourceCode instead.")
    operator fun minus(other: SourcePosition) = SourcePosition(line - other.line, column - other.column, index - other.index,)

    override fun hashCode() = index

    override fun equals(other: Any?) = other is SourcePosition && index == other.index

    override fun toString() = "line ${line + 1}, column ${column + 1}"

    fun toLsp4jPosition() = Position(line, column)

    fun toTreeSitterPoint(sourceCode: String): Point {
        require(index in 0..sourceCode.length)

        val lineStart = sourceCode
            .lastIndexOf(
                KeyChar.LINEBREAK,
                (index - 1).coerceAtLeast(0)
            )
            .let { if (index == 0 || it < 0) 0 else it + 1 }

        val byteColumn = sourceCode
            .substring(lineStart, index)
            .toByteArray(Charsets.UTF_8)
            .size

        return Point(line, byteColumn)
    }

    /**
     * 旧 API。
     *
     * column を UTF-8 バイト数とみなすことはできないため、
     * ASCII 以外を含むソースコードでは使用しないこと。
     */
    @Deprecated("UTF-8 byte column requires sourceCode. Use toTreeSitterPoint(sourceCode).")
    fun toTreeSitterPoint() = Point(line, column)

    companion object {
        val ZERO = SourcePosition(0, 0, 0)
        val ONE = SourcePosition(0, 1, 1)

        /**
         * LSP Position (UTF-16 code units) -> SourcePosition
         */
        fun from(sourceCode: String, position: Position): SourcePosition {
            require(position.line >= 0)
            require(position.character >= 0)

            var line = 0
            var lineStart = 0

            while (line < position.line) {
                val newline = sourceCode.indexOf('\n', lineStart)
                require(newline >= 0) {
                    "Line ${position.line} does not exist."
                }

                lineStart = newline + 1
                line++
            }

            val lineEnd = sourceCode.indexOf('\n', lineStart)
                .let { if (it < 0) sourceCode.length else it }

            val index = lineStart + position.character

            require(index <= lineEnd) {
                "Character ${position.character} exceeds line $line length."
            }

            return SourcePosition(
                line = line,
                column = position.character,
                index = index,
            )
        }

        /**
         * Tree-sitter Point (UTF-8 byte column) -> SourcePosition
         */
        fun from(sourceCode: String, point: Point): SourcePosition {
            require(point.row >= 0)
            require(point.column >= 0)

            var line = 0
            var lineStart = 0

            while (line < point.row) {
                val newline = sourceCode.indexOf('\n', lineStart)
                require(newline >= 0) {
                    "Line ${point.row} does not exist."
                }

                lineStart = newline + 1
                line++
            }

            val lineEnd = sourceCode.indexOf('\n', lineStart)
                .let { if (it < 0) sourceCode.length else it }

            var index = lineStart
            var byteColumn = 0
            var utf16Column = 0

            while (index < lineEnd && byteColumn < point.column) {
                val codePoint = Character.codePointAt(sourceCode, index)
                val charCount = Character.charCount(codePoint)
                val byteCount = String(Character.toChars(codePoint))
                    .toByteArray(Charsets.UTF_8)
                    .size

                require(byteColumn + byteCount <= point.column) {
                    "Tree-sitter point falls inside a UTF-8 character."
                }

                byteColumn += byteCount
                utf16Column += charCount
                index += charCount
            }

            require(byteColumn == point.column) {
                "Tree-sitter column ${point.column} exceeds line length."
            }

            return SourcePosition(
                line = line,
                column = utf16Column,
                index = index,
            )
        }

        /**
         * Absolute UTF-16 index -> SourcePosition
         * @return `null` when `index` is negative or over `sourceCode.length`
         */
        fun toSourcePosition(sourceCode: String, index: Int): SourcePosition? {
            if (index !in 0..sourceCode.length) return null

            var line = 0
            var lineStart = 0

            for (i in 0 until index) {
                if (sourceCode[i] == KeyChar.LINEBREAK) {
                    line++
                    lineStart = i + 1
                }
            }

            return SourcePosition(
                line = line,
                column = index - lineStart,
                index = index,
            )
        }
    }
}
