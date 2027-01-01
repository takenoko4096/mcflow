package io.github.takenoko4096.bcl.parser

import io.github.takenoko4096.bcl.brigadier.BclDiagnostic
import io.github.takenoko4096.bcl.brigadier.BclSeverity
import io.github.takenoko4096.bcl.tokenizer.SourcePosition
import io.github.takenoko4096.bcl.tokenizer.SourceSpan
import io.github.takenoko4096.bcl.tokenizer.Token
import io.github.treesitter.jtreesitter.Range

@Deprecated("No longer in use")
data class SyntaxTreeBuildContext(val sourceCode: String, val tokens: List<Token>) {
    private val overSourcePosition = SourcePosition.toSourcePosition(sourceCode, sourceCode.length)!!

    fun diagnostic(sourceSpan: SourceSpan, message: String, severity: BclSeverity = BclSeverity.ERROR): BclDiagnostic {
        return BclDiagnostic(message, sourceCode, sourceSpan, severity)
    }

    fun toSourceSpan(range: Range): SourceSpan {
        val start = SourcePosition.from(sourceCode, range.startPoint)
        val endExclusive = SourcePosition.from(sourceCode, range.endPoint)

        val endInclusive = endExclusive - SourcePosition.ONE

        if (endInclusive.index < start.index) {
            return overSourcePosition..overSourcePosition
        }

        return start..endInclusive
    }

    fun toTokenIndexRange(sourceSpan: SourceSpan): OpenEndRange<Int> {
        var start = tokens.indexOfFirst { it.sourceSpan.start.index >= sourceSpan.start.index }

        if (start == -1) {
            start = tokens.lastIndex
        }

        var endExclusive = tokens.indexOfFirst { it.sourceSpan.end.index > sourceSpan.end.index }

        if (endExclusive == -1) {
            endExclusive = tokens.size
        }

        return start..<endExclusive
    }
}