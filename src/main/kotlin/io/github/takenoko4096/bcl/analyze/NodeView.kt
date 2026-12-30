package io.github.takenoko4096.bcl.analyze

import io.github.takenoko4096.bcl.brigadier.CommandLineParseResult
import io.github.takenoko4096.bcl.reader.CommandLineReader
import io.github.takenoko4096.bcl.server.CommandDocumentState
import io.github.takenoko4096.bcl.server.TreeSitterNode
import io.github.takenoko4096.bcl.tokenizer.BclTokenizer
import io.github.takenoko4096.bcl.tokenizer.SourcePosition
import io.github.takenoko4096.bcl.tokenizer.SourceSpan
import io.github.treesitter.jtreesitter.Point

sealed class NodeView<T>(protected val state: CommandDocumentState, protected val analysis: T, protected val node: TreeSitterNode) {
    companion object {
        fun command(state: CommandDocumentState, point: Point): CommandView? {
            // region
            val root = state.tree.rootNode

            // 1. Point版 Named
            System.err.println(
                "named-point: ${root.getNamedDescendant(point, point)}"
            )

            // 2. Point版 通常
            System.err.println(
                "point: ${root.getDescendant(point, point)}"
            )

            // 3. Byte版 Named
            System.err.println(
                "named-byte: ${root.getNamedDescendant(213, 213)}"
            )

            // 4. Byte版 通常
            System.err.println(
                "byte: ${root.getDescendant(213, 213)}"
            )
            // endregion

            val optional = state.tree.rootNode.getNamedDescendant(point, point)

            if (!optional.isPresent) return null
            val unwrapped = optional.get()

            if (unwrapped.type !in setOf("command_line", "comment_command")) return null

            val analysis = state.semanticAnalysis.commands.find { it.node.id == unwrapped.id }
                ?: return null

            return CommandView(state, analysis, unwrapped)
        }
    }

    class CommandView(state: CommandDocumentState, analysis: CommandAnalysis, node: TreeSitterNode) : NodeView<CommandAnalysis>(state, analysis, node) {
        val commandLineParseResult: CommandLineParseResult
            get() = analysis.result

        fun subSourceCodeUntil(index: Int): String {
            return state.sourceCode.substring(analysis.result.sourceSpan.start.index, index)
        }

        fun subReaderUntil(index: Int): CommandLineReader {
            val subSourceCode = subSourceCodeUntil(index)
            val tokenizer = BclTokenizer(subSourceCode, state.sender, interpretComments = true)
            val tokenizationResult = tokenizer.tokenize()

            return CommandLineReader.from(
                subSourceCode,
                tokenizationResult.tokens,
                SourceSpan.toSourceSpan(subSourceCode, subSourceCode.indices),
                SourcePosition.toSourcePosition(subSourceCode, subSourceCode.length)!!,
                state.sender
            )
        }
    }
}
