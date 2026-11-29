package io.github.takenoko4096.bcl.parser

import io.github.takenoko4096.bcl.ast.Block
import io.github.takenoko4096.bcl.ast.Node
import io.github.takenoko4096.bcl.brigadier.BclDiagnostic
import io.github.takenoko4096.bcl.brigadier.BclSeverity
import io.github.takenoko4096.bcl.brigadier.CommandLineParseResult
import io.github.takenoko4096.bcl.brigadier.CommandSender
import io.github.takenoko4096.bcl.brigadier.dispatcher.CommandDispatcher
import io.github.takenoko4096.bcl.reader.CommandLineReader
import io.github.takenoko4096.bcl.tokenizer.SourcePosition
import io.github.takenoko4096.bcl.tokenizer.SourceSpan
import io.github.takenoko4096.bcl.tokenizer.Token
import io.github.treesitter.jtreesitter.Range

class BclSyntaxTreeBuilder(
    private val sender: CommandSender,
    private val dispatcher: CommandDispatcher,
    private val commentCommandDispatcher: CommandDispatcher
) {
    typealias TreeSitterNode = io.github.treesitter.jtreesitter.Node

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

    fun block(context: SyntaxTreeBuildContext, node: TreeSitterNode): Block {
        val sourceSpan = context.toSourceSpan(node.range)
        val nodes = mutableListOf<Node>()
        val diagnostics = mutableListOf<BclDiagnostic>()

        for (child in node.children) {
            when (child.type) {
                "open" -> {
                    if (child.isMissing) {
                        diagnostics.add(context.diagnostic(
                            context.toSourceSpan(node.range),
                            "ブロックの開始括弧が欠落しています"
                        ))
                    }
                }

                "close" -> {
                    if (child.isMissing) {
                        diagnostics.add(context.diagnostic(
                            context.toSourceSpan(node.range),
                            "ブロックの終了括弧が欠落しています"
                        ))
                    }
                }

                else -> {
                    node(context, child)
                        ?.let {
                            nodes.add(it)
                        }
                        ?: run {
                            diagnostics.add(context.diagnostic(
                                context.toSourceSpan(child.range),
                                if (child.isMissing) "ノード '${child.type}' が欠落しています"
                                else if (child.isError) "無効なノードです"
                                else "NEVER HAPPENS"
                            ))
                        }
                }
            }
        }

        return Block(
            sourceSpan,
            diagnostics,
            nodes
        )
    }

    // -> nodes()
    private fun node(context: SyntaxTreeBuildContext, node: TreeSitterNode): Node? {
        if (node.isMissing) {
            return null
        }

        if (node.isError) {
            return null
        }

        return when (node.type) {
            "command_line" -> {
                val commandLineParseResult = commandLine(context, node)

                // command_line の children になれるのは文法規則上 comment_command だけ
                val commentCommandParseResults = node.children.map {
                    commentCommand(context, it)
                }

                // TODO commentCommandParseResults どうしよう

                commandLineParseResult
            }
            "comment_command" -> commentCommand(context, node)
            // "conditional_block_deriver_statement" -> conditionalBlockDeriverStatement(node)
            "block" -> block(context, node)
            else -> null
        }
    }

    private fun commandLine(context: SyntaxTreeBuildContext, node: TreeSitterNode): CommandLineParseResult {
        val sourceSpan = context.toSourceSpan(node.range)
        val indexRange = context.toTokenIndexRange(sourceSpan)

        val reader = CommandLineReader.from(
            context.sourceCode,
            tokens = context.tokens.subList(indexRange.start, indexRange.endExclusive),
            sourceSpan,
            overSourcePosition = SourcePosition.from(context.sourceCode, node.range.endPoint),
            sender
        )

        return try {
            dispatcher.parse(reader, sender)
        }
        catch (_: Throwable) {
            CommandLineParseResult.error(sender, reader, dispatcher)
        }
    }

    private fun commentCommand(context: SyntaxTreeBuildContext, node: TreeSitterNode): CommandLineParseResult {
        TODO()
    }
}
