package io.github.takenoko4096.bcl.parser

import io.github.takenoko4096.bcl.ast.Node
import io.github.takenoko4096.bcl.brigadier.BclDiagnostic

data class TreeSitterNodeAnalysis(
    val nodes: List<Node>,
    val diagnostics: List<BclDiagnostic>
)
