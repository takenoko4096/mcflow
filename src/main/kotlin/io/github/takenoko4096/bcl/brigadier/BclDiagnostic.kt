package io.github.takenoko4096.bcl.brigadier

import io.github.takenoko4096.bcl.BclException
import io.github.takenoko4096.bcl.tokenizer.SourceRange
import io.github.takenoko4096.bcl.tokenizer.SourceSpan
import org.eclipse.lsp4j.Diagnostic

class BclDiagnostic(
    val message: String,
    val sourceCode: String,
    val sourceSpan: SourceSpan,
    val severity: BclSeverity = BclSeverity.ERROR
) {
    constructor(message: String, sourceCode: String, sourceRange: SourceRange, severity: BclSeverity = BclSeverity.ERROR)
        : this(message, sourceCode, sourceRange.toSourceSpan(sourceCode), severity)

    val isError = severity == BclSeverity.ERROR

    override fun toString(): String {
        return BclException.getPointedMessage(message, sourceCode, sourceSpan)
    }

    fun toLsp4jDiagnostic(): Diagnostic {
        val range = try {
            sourceSpan.toLsp4jRange(sourceCode)
        }
        catch (ex: Exception) {
            System.err.println("message=$message, sourceSpan=$sourceSpan, length=${sourceCode.length}")
            throw ex
        }
        val diagnostic = Diagnostic(range, message, severity.toLsp4jSeverity(), "mcflow")
        return diagnostic
    }
}
