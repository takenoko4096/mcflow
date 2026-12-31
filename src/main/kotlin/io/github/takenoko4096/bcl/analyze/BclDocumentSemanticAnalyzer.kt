package io.github.takenoko4096.bcl.analyze

import io.github.takenoko4096.bcl.brigadier.BclDiagnostic
import io.github.takenoko4096.bcl.brigadier.CommandLineParseResult
import io.github.takenoko4096.bcl.brigadier.CommandSender
import io.github.takenoko4096.bcl.brigadier.dispatcher.CommandDispatcher
import io.github.takenoko4096.bcl.parser.BclParseException
import io.github.takenoko4096.bcl.reader.CommandLineReader
import io.github.takenoko4096.bcl.server.BclSemanticToken
import io.github.takenoko4096.bcl.server.TreeSitterNode
import io.github.takenoko4096.bcl.tokenizer.SourcePosition

class BclDocumentSemanticAnalyzer(
    private val sender: CommandSender,
    private val vanillaCommandDispatcher: CommandDispatcher,
    private val commentCommandDispatcher: CommandDispatcher
) {
    private fun block(context: BclDocumentSemanticAnalyzationContext, node: TreeSitterNode): BclDocumentSemanticAnalysis {
        val commands = mutableListOf<CommandAnalysis>()
        val diagnostics = mutableListOf<BclDiagnostic>()
        val semanticTokens = mutableListOf<BclSemanticToken>()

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
                    val analysis = analyze(context, child)
                    commands.addAll(analysis.commands)
                    diagnostics.addAll(analysis.diagnostics)
                    semanticTokens.addAll(analysis.semanticTokens)
                }
            }
        }

        return BclDocumentSemanticAnalysis(
            commands,
            diagnostics,
            semanticTokens
        )
    }

    fun analyze(context: BclDocumentSemanticAnalyzationContext, node: TreeSitterNode): BclDocumentSemanticAnalysis {
        val commands = mutableListOf<CommandAnalysis>()
        val diagnostics = mutableListOf<BclDiagnostic>()
        val semanticTokens = mutableListOf<BclSemanticToken>()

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
                val commandAnalysis = command(context, node, vanillaCommandDispatcher)
                commands.add(commandAnalysis)
                diagnostics.addAll(commandAnalysis.result.diagnostics)

                // 子の comment_command を並列化する
                for (child in node.children) {
                    if (child.type != "comment_command") continue

                    val analysis = analyze(context, child)
                    commands.addAll(analysis.commands)
                    diagnostics.addAll(analysis.diagnostics)
                    semanticTokens.addAll(analysis.semanticTokens)
                }
            }
            "comment_command" -> {
                val commandAnalysis = command(context, node, commentCommandDispatcher)
                commands.add(commandAnalysis)
                diagnostics.addAll(commandAnalysis.result.diagnostics)
            }
            "statement" -> {
                // not implemented
            }
            "block" -> {
                val analysis = block(context, node)
                commands.addAll(analysis.commands)
                diagnostics.addAll(analysis.diagnostics)
                semanticTokens.addAll(analysis.semanticTokens)
            }
            else -> {
                for (child in node.children) {
                    val analysis = analyze(context, child)
                    commands.addAll(analysis.commands)
                    diagnostics.addAll(analysis.diagnostics)
                    semanticTokens.addAll(analysis.semanticTokens)
                }
            }
        }

        return BclDocumentSemanticAnalysis(
            commands, diagnostics, semanticTokens
        )
    }

    private fun command(context: BclDocumentSemanticAnalyzationContext, node: TreeSitterNode, dispatcher: CommandDispatcher): CommandAnalysis {
        val sourceSpan = context.toSourceSpan(node.range)
        val indexRange = sourceSpan.toTokenIndexRange(context.tokens)

        val reader = CommandLineReader.from(
            fullSourceCode = context.sourceCode,
            subTokens = context.tokens.subList(indexRange.start, indexRange.endExclusive),
            sourceSpan,
            overSourcePosition = SourcePosition.from(context.sourceCode, node.range.endPoint),
            sender
        )

        val result = try {
            dispatcher.parse(reader, sender)
        }
        catch (_: BclParseException) {
            CommandLineParseResult.error(sender, reader, dispatcher)
        }

        return CommandAnalysis(
            node,
            result
        )
    }
}
