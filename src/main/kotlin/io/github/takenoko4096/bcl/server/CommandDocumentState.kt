package io.github.takenoko4096.bcl.server

import io.github.takenoko4096.bcl.analyze.BclDocumentSemanticAnalysis
import io.github.takenoko4096.bcl.ast.BclComment
import io.github.takenoko4096.bcl.ast.Block
import io.github.takenoko4096.bcl.brigadier.BclDiagnostic
import io.github.takenoko4096.bcl.brigadier.CommandSender
import io.github.takenoko4096.bcl.tokenizer.Token
import io.github.treesitter.jtreesitter.Parser
import io.github.treesitter.jtreesitter.Tree

data class CommandDocumentState(
    val sender: CommandSender,
    val sourceCode: String,
    val tokens: List<Token>,
    val comments: List<BclComment>,
    val parser: Parser,
    val tree: Tree,
    val semanticAnalysis: BclDocumentSemanticAnalysis
)
