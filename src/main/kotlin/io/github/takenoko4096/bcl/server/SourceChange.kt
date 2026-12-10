package io.github.takenoko4096.bcl.server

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

        fun fromContentChangeEvent(oldSourceCode: String, event: TextDocumentContentChangeEvent): SourceChange {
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

            val insertedText = event.text
                .replace(KeyChar.WINDOWS_LINE_SEPARATOR_SEQUENCE, KeyChar.LINEBREAK.toString())
                .replace(KeyChar.MAC_LINE_SEPARATOR, KeyChar.LINEBREAK)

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
