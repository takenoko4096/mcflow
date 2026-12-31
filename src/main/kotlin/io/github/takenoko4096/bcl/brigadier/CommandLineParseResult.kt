package io.github.takenoko4096.bcl.brigadier

import io.github.takenoko4096.bcl.server.BclSemanticToken
import io.github.takenoko4096.bcl.ast.Node
import io.github.takenoko4096.bcl.brigadier.argument.ArgumentParseResult
import io.github.takenoko4096.bcl.brigadier.dispatcher.CommandDispatcher
import io.github.takenoko4096.bcl.brigadier.node.ArgumentCommandNode
import io.github.takenoko4096.bcl.brigadier.node.Command
import io.github.takenoko4096.bcl.brigadier.node.CommandNode
import io.github.takenoko4096.bcl.brigadier.node.LiteralCommandNode
import io.github.takenoko4096.bcl.completer.CompletionCandidate
import io.github.takenoko4096.bcl.reader.CommandLineReader
import io.github.takenoko4096.bcl.tokenizer.SourceSpan

sealed class CommandLineParseResult(
    open val command: Command?,
    val sender: CommandSender,
    val dispatcher: CommandDispatcher,
    val route: List<CommandNode>,
    val literals: List<Pair<LiteralCommandNode, SourceSpan>>,
    val arguments: List<Pair<ArgumentCommandNode<*>, ArgumentParseResult<*>>>,
    val completionCandidates: List<CompletionCandidate>,
    diagnostics: List<BclDiagnostic>,
    sourceSpan: SourceSpan,
    val reader: CommandLineReader,
    val semanticTokens: List<BclSemanticToken>
) : Node(sourceSpan, diagnostics) {
    class Successful(
        override val command: Command,
        sender: CommandSender,
        dispatcher: CommandDispatcher,
        route: List<CommandNode>,
        literals: List<Pair<LiteralCommandNode, SourceSpan>>,
        arguments: List<Pair<ArgumentCommandNode<*>, ArgumentParseResult<*>>>,
        completionCandidates: List<CompletionCandidate>,
        diagnostics: List<BclDiagnostic>,
        sourceSpan: SourceSpan,
        reader: CommandLineReader,
        semanticTokens: List<BclSemanticToken>,
        val resultValue: Any?
    ) : CommandLineParseResult(
        command,
        sender,
        dispatcher,
        route,
        literals,
        arguments,
        completionCandidates,
        diagnostics,
        sourceSpan,
        reader,
        semanticTokens
    ) {
        override fun toString(): String {
            val sb = StringBuilder()
            sb.append("-----Failure-----")
            sb.append('\n')
            sb.append("command:")
            sb.append('\n')
            sb.append(route.joinToString(" ") { it.toString() })
            sb.append('\n')
            sb.append("arguments[${arguments.size}]:")
            sb.append('\n')
            sb.append("-----------------")
            return sb.toString()
        }
    }

    class Failure(
        command: Command?,
        sender: CommandSender,
        dispatcher: CommandDispatcher,
        route: List<CommandNode>,
        literals: List<Pair<LiteralCommandNode, SourceSpan>>,
        arguments: List<Pair<ArgumentCommandNode<*>, ArgumentParseResult<*>>>,
        completionCandidates: List<CompletionCandidate>,
        diagnostics: List<BclDiagnostic>,
        sourceSpan: SourceSpan,
        reader: CommandLineReader,
        semanticTokens: List<BclSemanticToken>
    ) : CommandLineParseResult(
        command,
        sender,
        dispatcher,
        route,
        literals,
        arguments,
        completionCandidates,
        diagnostics,
        sourceSpan,
        reader,
        semanticTokens
    ) {
        override fun toString(): String {
            val sb = StringBuilder()
            sb.append("-----Failure-----")
            sb.append('\n')
            sb.append("command:")
            sb.append('\n')
            sb.append(route.joinToString(" ") { it.toString() }.ifEmpty { "UNKNOWN COMMAND" })
            sb.append('\n')
            sb.append("arguments[${arguments.size}]:")
            sb.append('\n')
            sb.append(arguments.joinToString(", ") { it.toString() })
            sb.append('\n')
            sb.append("diagnostics[${diagnostics.size}]:")
            sb.append('\n')
            sb.append(diagnostics.joinToString("\n") { it.toString() })
            sb.append('\n')
            sb.append("-----------------")
            return sb.toString()
        }
    }

    abstract override fun toString(): String

    companion object {
        /**
         * CommandDispatcher にバグが出ない限りはそうそう呼ばれない関数
         */
        fun error(sender: CommandSender, reader: CommandLineReader, dispatcher: CommandDispatcher) = Failure(
            command = null,
            sender,
            dispatcher,
            route = emptyList(),
            literals = emptyList(),
            arguments = emptyList(),
            completionCandidates = emptyList(),
            diagnostics = emptyList(),
            sourceSpan = reader.sourceSpan,
            reader = reader,
            semanticTokens = reader.preprocessedSemanticTokens
        )
    }
}
