package io.github.takenoko4096.bcl.server

import io.github.takenoko4096.bcl.analyze.BclDocumentSemanticAnalysis
import io.github.takenoko4096.bcl.analyze.NodeView
import io.github.takenoko4096.bcl.ast.BclComment
import io.github.takenoko4096.bcl.brigadier.CommandSender
import io.github.takenoko4096.bcl.tokenizer.KeyChar
import io.github.takenoko4096.bcl.tokenizer.SourcePosition
import io.github.takenoko4096.bcl.tokenizer.Token
import io.github.treesitter.jtreesitter.Parser
import io.github.treesitter.jtreesitter.Tree
import kotlin.jvm.optionals.getOrNull

sealed class CommandDocumentState(val sender: CommandSender, val sourceCode: String) {
    class Unloaded(sender: CommandSender, sourceCode: String) : CommandDocumentState(sender, sourceCode)

    class Loaded(
        sender: CommandSender,
        sourceCode: String,
        val tokens: List<Token>,
        val comments: List<BclComment>,
        val parser: Parser,
        val tree: Tree,
        val semanticAnalysis: BclDocumentSemanticAnalysis
    ) : CommandDocumentState(sender, sourceCode) {
        fun getCommandViewAt(cursor: SourcePosition): NodeView.CommandView? {
            val node = getSelectedNodeAt(cursor) ?: return null

            if (node.type !in setOf("command_line", "comment_command")) return null

            val analysis = semanticAnalysis.commands.find { it.node.id == node.id }
                ?: return null

            return NodeView.CommandView(this, analysis, node)
        }

        data class AdjacentNodes(val before: TreeSitterNode?, val after: TreeSitterNode?)

        fun getSelectedNodeAt(cursor: SourcePosition): TreeSitterNode? {
            require(cursor.index in 0..sourceCode.length)

            var index = cursor.index

            // 行末の水平空白領域にいる場合、空白を読み飛ばす
            val lineStart = sourceCode.lastIndexOf(KeyChar.LINEBREAK, (index - 1).coerceAtLeast(0))
                .let { if (index == 0 || it < 0) 0 else it + 1 }

            val lineEnd = sourceCode.indexOf(KeyChar.LINEBREAK, index)
                .let { if (it < 0) sourceCode.length else it }

            var trailingWhitespaceStart = lineEnd
            while (trailingWhitespaceStart > lineStart && sourceCode[trailingWhitespaceStart - 1].isHorizontalWhitespace()) {
                trailingWhitespaceStart--
            }

            if (index >= trailingWhitespaceStart) {
                index = trailingWhitespaceStart
            }

            val position = SourcePosition.toSourcePosition(sourceCode, index)!!
            val (before, after) = getAdjacentNodesAt(position)

            return when {
                before == null -> after
                after == null -> before
                before.id == after.id -> before
                else -> {
                    System.err.println("Cannot select a node at cursor: before: $before != after: $after; returning null instead.")
                    null
                }
            }
        }

        private fun Char.isHorizontalWhitespace(): Boolean =
            this == ' ' || this == '\t'

        fun getAdjacentNodesAt(cursor: SourcePosition): AdjacentNodes {
            require(cursor.index in 0..sourceCode.length)

            // サロゲートペアの途中を指す位置は受け付けない
            require(cursor.index == 0 || cursor.index == sourceCode.length || !(Character.isHighSurrogate(sourceCode[cursor.index - 1]) && Character.isLowSurrogate(sourceCode[cursor.index]))) {
                "Cursor position falls inside a surrogate pair."
            }

            val before = if (cursor.index > 0) {
                val start = SourcePosition.toSourcePosition(
                    sourceCode,
                    index = Character.offsetByCodePoints(sourceCode, cursor.index, -1)
                )!!
                val end = SourcePosition.toSourcePosition(sourceCode, index = cursor.index)!!

                tree.rootNode
                    .getNamedDescendant(start.toTreeSitterPoint(sourceCode), end.toTreeSitterPoint(sourceCode))
                    .filter { it.type != "source_file" }
                    .getOrNull()
            }
            else null

            val after = if (cursor.index < sourceCode.length) {
                val start = SourcePosition.toSourcePosition(sourceCode, cursor.index)!!
                val end = SourcePosition.toSourcePosition(
                    sourceCode,
                    index = Character.offsetByCodePoints(sourceCode, cursor.index, 1)
                )!!

                tree.rootNode
                    .getNamedDescendant(start.toTreeSitterPoint(sourceCode), end.toTreeSitterPoint(sourceCode))
                    .filter { it.type != "source_file" }
                    .getOrNull()
            }
            else null

            return AdjacentNodes(before, after)
        }
    }
}
