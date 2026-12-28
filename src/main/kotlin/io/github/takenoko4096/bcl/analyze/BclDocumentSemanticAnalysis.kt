package io.github.takenoko4096.bcl.analyze

import io.github.takenoko4096.bcl.brigadier.BclDiagnostic
import io.github.takenoko4096.bcl.server.BclSemanticToken

class BclDocumentSemanticAnalysis(
    val commands: List<CommandAnalysis>,
    val diagnostics: List<BclDiagnostic>,
    val semanticTokens: List<BclSemanticToken>
)
