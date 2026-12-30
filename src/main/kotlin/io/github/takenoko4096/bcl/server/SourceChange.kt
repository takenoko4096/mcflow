package io.github.takenoko4096.bcl.server

import io.github.takenoko4096.bcl.parser.SourceIndexRange
import io.github.takenoko4096.bcl.tokenizer.KeyChar
import io.github.takenoko4096.bcl.tokenizer.SourcePosition
import io.github.treesitter.jtreesitter.InputEdit
import io.github.treesitter.jtreesitter.Point
import org.eclipse.lsp4j.TextDocumentContentChangeEvent

data class SourceChange(
    val oldSourceCode: String,
    val newSourceCode: String,
    val startIndex: Int,
    val oldEndExclusiveIndex: Int,
    val newEndExclusiveIndex: Int
) {
    val oldChangedRange: SourceIndexRange
        get() = SourceIndexRange(startIndex, oldEndExclusiveIndex)

    val newChangedRange: SourceIndexRange
        get() = SourceIndexRange(startIndex, newEndExclusiveIndex)

    fun toInputEdit(): InputEdit {
        return InputEdit(
            toByteOffset(oldSourceCode, startIndex),
            toByteOffset(oldSourceCode, oldEndExclusiveIndex),
            toByteOffset(newSourceCode, newEndExclusiveIndex),

            toPoint(oldSourceCode, startIndex),
            toPoint(oldSourceCode, oldEndExclusiveIndex),
            toPoint(newSourceCode, newEndExclusiveIndex)
        )
    }

    companion object {
        private fun toByteOffset(sourceCode: String, index: Int): Int {
            return sourceCode.substring(0, index).toByteArray(Charsets.UTF_8).size
        }

        private fun toPoint(sourceCode: String, index: Int): Point {
            val prefix = sourceCode.substring(0, index)
            val lastLineBreak = prefix.lastIndexOf(KeyChar.LINEBREAK)

            val row = prefix.count { it == KeyChar.LINEBREAK }
            val column = prefix.substring(lastLineBreak + 1).toByteArray(Charsets.UTF_8).size

            return Point(row, column)
        }

        fun between(oldSourceCode: String, newSourceCode: String): SourceChange {
            var start = 0

            val commonLength = minOf(
                oldSourceCode.length,
                newSourceCode.length
            )

            while (start < commonLength && oldSourceCode[start] == newSourceCode[start]) {
                start++
            }

            // UTF-16 サロゲートペアの途中を境界にしない
            if (start > 0 && (
                (start < oldSourceCode.length && Character.isLowSurrogate(oldSourceCode[start])) ||
                (start < newSourceCode.length && Character.isLowSurrogate(newSourceCode[start]))
            )) {
                start--
            }

            var oldEnd = oldSourceCode.length
            var newEnd = newSourceCode.length

            while (oldEnd > start && newEnd > start && oldSourceCode[oldEnd - 1] == newSourceCode[newEnd - 1]) {
                oldEnd--
                newEnd--
            }

            // suffix 側もサロゲートペアの途中にならないようにする
            // TODO oldSourceCode[oldEnd - 1] <- string index out of bounds /+=
            if (oldEnd < oldSourceCode.length && Character.isHighSurrogate(oldSourceCode[oldEnd - 1])) {
                oldEnd++
                newEnd++
            }

            return SourceChange(
                oldSourceCode = oldSourceCode,
                newSourceCode = newSourceCode,
                startIndex = start,
                oldEndExclusiveIndex = oldEnd,
                newEndExclusiveIndex = newEnd
            )
        }

        fun fromContentChangeEvent(oldSourceCode: String, normalizeLineBreakCode: Boolean, event: TextDocumentContentChangeEvent): SourceChange {
            val range = event.range

            val startIndex: Int
            val oldEndExclusiveIndex: Int

            if (range == null) {
                startIndex = 0
                oldEndExclusiveIndex = oldSourceCode.length
            }
            else {
                startIndex = SourcePosition.from(oldSourceCode, position = range.start).index
                oldEndExclusiveIndex = SourcePosition.from(oldSourceCode, position = range.end).index
            }

            val insertedText = if (normalizeLineBreakCode) {
                event.text
                    .replace(KeyChar.WINDOWS_LINE_SEPARATOR_SEQUENCE, KeyChar.LINEBREAK.toString())
                    .replace(KeyChar.MAC_LINE_SEPARATOR, KeyChar.LINEBREAK)
            }
            else {
                event.text
            }

            val newSourceCode = buildString {
                append(oldSourceCode.substring(0, startIndex))
                append(insertedText)
                append(oldSourceCode.substring(oldEndExclusiveIndex))
            }

            return SourceChange(
                oldSourceCode,
                newSourceCode,
                startIndex,
                oldEndExclusiveIndex,
                startIndex + insertedText.length
            )
        }
    }
}
