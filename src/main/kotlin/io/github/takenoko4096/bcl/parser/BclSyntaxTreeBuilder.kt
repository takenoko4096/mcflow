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

                for (child in node.children) {
                    if (child.type != "comment_command") {
                        continue
                    }

                    if (child.isError) {
                        analyze(context, child).run {
                            nodes.addAll(this.nodes)
                            diagnostics.addAll(this.diagnostics)
                        }
                        // あえて continue はしない
                    }

                    nodes.add(command(context, child, commentCommandDispatcher))
                }
            }
            "comment_command" -> {
                nodes.add(command(context, node, commentCommandDispatcher))
            }
            // "statement" -> {}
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

        /*val sb = StringBuilder(node.text)
        for (child in node.children) {
            if (child.isExtra) {
                sb.removeRange(child.range.startByte, child.range.endByte)
            }
        }

        val sourceCode = sb.toString()*/

        val reader = CommandLineReader.from(
            context.sourceCode,
            tokens = context.tokens.subList(indexRange.start, indexRange.endExclusive),
            sourceSpan,
            overSourcePosition = SourcePosition.from(context.sourceCode, node.range.endPoint),
            sender
        )

        System.err.println(
            "node.range = ${node.range}, tokens=${context.tokens.subList(indexRange.start, indexRange.endExclusive).map { it.value }}"
        )

        return try {
            dispatcher.parse(reader, sender)
        }
        catch (_: Exception) {
            CommandLineParseResult.error(sender, reader, dispatcher)
        }
    }
}
