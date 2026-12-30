package io.github.takenoko4096.bcl.analyze

import io.github.takenoko4096.bcl.brigadier.BclDiagnostic
import io.github.takenoko4096.bcl.brigadier.BclSeverity
import io.github.takenoko4096.bcl.tokenizer.SourcePosition
import io.github.takenoko4096.bcl.tokenizer.SourceSpan
import io.github.takenoko4096.bcl.tokenizer.Token
import io.github.treesitter.jtreesitter.Range

data class BclDocumentSemanticAnalyzationContext(val sourceCode: String, val tokens: List<Token>) {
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
}