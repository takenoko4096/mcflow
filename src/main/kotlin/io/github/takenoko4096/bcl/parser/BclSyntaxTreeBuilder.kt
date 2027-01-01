package io.github.takenoko4096.bcl.parser

import io.github.takenoko4096.bcl.ast.Block
import io.github.takenoko4096.bcl.ast.Node
import io.github.takenoko4096.bcl.brigadier.BclDiagnostic
import io.github.takenoko4096.bcl.brigadier.CommandLineParseResult
import io.github.takenoko4096.bcl.brigadier.CommandSender
import io.github.takenoko4096.bcl.brigadier.dispatcher.CommandDispatcher
import io.github.takenoko4096.bcl.reader.CommandLineReader
import io.github.takenoko4096.bcl.tokenizer.SourcePosition
import io.github.treesitter.jtreesitter.Tree

@Deprecated("No longer in use")
class BclSyntaxTreeBuilder(
    private val sender: CommandSender,
    private val vanillaCommandDispatcher: CommandDispatcher,
    private val commentCommandDispatcher: CommandDispatcher
) {
    typealias TreeSitterNode = io.github.treesitter.jtreesitter.Node

    fun build(context: SyntaxTreeBuildContext, tree: Tree): Block {
        return block(context, tree.rootNode)
    }

    private fun block(context: SyntaxTreeBuildContext, node: TreeSitterNode): Block {
        val sourceSpan = context.toSourceSpan(node.range)
        val nodes = mutableListOf<Node>()
        val diagnostics = mutableListOf<BclDiagnostic>()

        for (child in node.children) {
            when (child.type) {
                "open" -> {
                    if (child.isMissing) {
                        diagnostics.add(context.diagnostic(
                            context.toSourceSpan(child.range),
                            "ブロックの開始括弧が欠落しています"
                        ))
                    }
                }

                "close" -> {
                    if (child.isMissing) {
                        diagnostics.add(context.diagnostic(
                            context.toSourceSpan(child.range),
                            "ブロックの終了括弧が欠落しています"
                        ))
                    }
                }

                else -> {
                    analyze(context, child).run {
                        nodes.addAll(this.nodes)
                        diagnostics.addAll(this.diagnostics)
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

    private fun analyze(context: SyntaxTreeBuildContext, node: TreeSitterNode): TreeSitterNodeAnalysis {
        val nodes = mutableListOf<Node>()
        val diagnostics = mutableListOf<BclDiagnostic>()

        if (node.isMissing) {
            diagnostics.add(context.diagnostic(
                sourceSpan = context.toSourceSpan(node.range),
                message = "ノード '${node.type}' が欠落しています"
            ))
        }

        if (node.isError) {
            diagnostics.add(context.diagnostic(
                sourceSpan = context.toSourceSpan(node.range),
                message = "無効な構文です"
            ))
        }

        when (node.type) {
            "command_line" -> {
                nodes.add(command(context, node, vanillaCommandDispatcher))

                // 子の comment_command を並列化する
                for (child in node.children) {
                    if (child.type != "comment_command") continue

                    val analysis = analyze(context, child)
                    nodes.addAll(analysis.nodes)
                    diagnostics.addAll(analysis.diagnostics)
                }
            }
            "comment_command" -> {
                nodes.add(command(context, node, commentCommandDispatcher))
            }
            "statement" -> {
                // not implemented
            }
            "block" -> {
                nodes.add(block(context, node))
            }
            else -> {
                for (child in node.children) {
                    analyze(context, child).run {
                        nodes.addAll(this.nodes)
                        diagnostics.addAll(this.diagnostics)
                    }
                }
            }
        }

        return TreeSitterNodeAnalysis(nodes, diagnostics)
    }

    private fun command(context: SyntaxTreeBuildContext, node: TreeSitterNode, dispatcher: CommandDispatcher): CommandLineParseResult {
        val sourceSpan = context.toSourceSpan(node.range)
        val indexRange = context.toTokenIndexRange(sourceSpan)

        val reader = CommandLineReader.from(
            fullSourceCode = context.sourceCode,
            subTokens = context.tokens.subList(indexRange.start, indexRange.endExclusive),
            sourceSpan,
            overSourcePosition = SourcePosition.from(context.sourceCode, node.range.endPoint),
            sender
        )

        return try {
            dispatcher.parse(reader, sender)
        }
        catch (_: BclParseException) {
            CommandLineParseResult.error(sender, reader, dispatcher)
        }
    }
}
