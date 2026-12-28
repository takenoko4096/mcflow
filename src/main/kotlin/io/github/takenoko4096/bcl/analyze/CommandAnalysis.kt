package io.github.takenoko4096.bcl.analyze

import io.github.takenoko4096.bcl.brigadier.CommandLineParseResult
import io.github.takenoko4096.bcl.server.TreeSitterNode

data class CommandAnalysis(
    val node: TreeSitterNode,
    val result: CommandLineParseResult
)
