package io.github.takenoko4096.bcl.analyze

import io.github.takenoko4096.bcl.brigadier.CommandLineParseResult
import io.github.takenoko4096.bcl.reader.CommandLineReader
import io.github.takenoko4096.bcl.server.CommandDocumentState
import io.github.takenoko4096.bcl.server.TreeSitterNode
import io.github.takenoko4096.bcl.tokenizer.SourcePosition
import io.github.takenoko4096.bcl.tokenizer.SourceRange

sealed class NodeView<T>(protected val state: CommandDocumentState.Loaded, protected val analysis: T, protected val node: TreeSitterNode) {
    class CommandView(state: CommandDocumentState.Loaded, analysis: CommandAnalysis, node: TreeSitterNode) : NodeView<CommandAnalysis>(state, analysis, node) {
        val commandLineParseResult: CommandLineParseResult
            get() = analysis.result

        fun subSourceCodeUntil(index: Int): String {
            return state.sourceCode.substring(analysis.result.sourceSpan.start.index, index)
        }

        fun subReaderUntil(index: Int): CommandLineReader {
            return CommandLineReader.from(
                state.sourceCode,
                SourceRange(
                    start = analysis.result.sourceSpan.start,
                    endExclusive = SourcePosition.toSourcePosition(state.sourceCode, index)!!
                ),
                state.sender
            )
        }
    }
}
