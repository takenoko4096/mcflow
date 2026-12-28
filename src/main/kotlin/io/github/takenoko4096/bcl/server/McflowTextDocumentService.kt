package io.github.takenoko4096.bcl.server

import io.github.takenoko4096.bcl.analyze.BclDocumentSemanticAnalyzationContext
import io.github.takenoko4096.bcl.analyze.BclDocumentSemanticAnalyzer
import io.github.takenoko4096.bcl.brigadier.CommandLineParseResult
import io.github.takenoko4096.bcl.brigadier.CommandSender
import io.github.takenoko4096.bcl.tokenizer.BclTokenizer
import io.github.takenoko4096.bcl.tokenizer.KeyChar
import io.github.takenoko4096.bcl.tokenizer.SourcePosition
import io.github.treesitter.jtreesitter.InputEncoding
import io.github.treesitter.jtreesitter.Parser
import org.eclipse.lsp4j.DidChangeTextDocumentParams
import org.eclipse.lsp4j.DidCloseTextDocumentParams
import org.eclipse.lsp4j.DidOpenTextDocumentParams
import org.eclipse.lsp4j.DidSaveTextDocumentParams
import org.eclipse.lsp4j.InlayHint
import org.eclipse.lsp4j.InlayHintKind
import org.eclipse.lsp4j.InlayHintParams
import org.eclipse.lsp4j.SemanticTokens
import org.eclipse.lsp4j.SemanticTokensParams
import org.eclipse.lsp4j.SignatureHelp
import org.eclipse.lsp4j.SignatureHelpParams
import org.eclipse.lsp4j.jsonrpc.messages.Either
import org.eclipse.lsp4j.services.TextDocumentService
import java.util.concurrent.CompletableFuture

class McflowTextDocumentService(private val server: BedrockCommandLanguageServer) : TextDocumentService {
    private val documents = mutableMapOf<String, CommandDocumentState>()

    override fun didOpen(params: DidOpenTextDocumentParams) {
        val sender = CommandSender(isMcflow = params.textDocument.languageId == "mcflow")

        val sourceCode = params.textDocument.text
            .replace(KeyChar.WINDOWS_LINE_SEPARATOR_SEQUENCE, KeyChar.LINEBREAK.toString())
            .replace(KeyChar.MAC_LINE_SEPARATOR, KeyChar.LINEBREAK)

        // まずソースファイルの概形を tree-sitter に解析させる
        val parser = Parser(sender.language)
        val tree = parser.parse(sourceCode).orElseThrow()

        // 全文 tokenize (コメントはここで検出)
        val tokenizer = BclTokenizer(sourceCode, sender, interpretComments = true)
        val (tokens, comments) = tokenizer.tokenize()

        val analyzer = BclDocumentSemanticAnalyzer(sender, server.vanillaCommandDispatcher, server.commentCommandDispatcher)
        val context = BclDocumentSemanticAnalyzationContext(sourceCode, tokens)
        val analysis = analyzer.analyze(context, tree.rootNode)

        val state =  CommandDocumentState(
            sender, sourceCode,
            tokens, comments,
            parser, tree,
            semanticAnalysis = analysis
        )

        documents[params.textDocument.uri] = state
    }

    override fun didClose(params: DidCloseTextDocumentParams) {
        val state = documents[params.textDocument.uri] ?: return
        state.parser.close()
        state.tree.close()
        documents.remove(params.textDocument.uri)
    }

    override fun didChange(params: DidChangeTextDocumentParams) {
        val state = documents[params.textDocument.uri] ?: return

        val oldSourceCode = state.sourceCode
        val oldTree = state.tree

        // 元の Tree を残して編集用のコピーを作る
        val copiedTree = oldTree.clone()

        // 新しいソースコードをつくる
        var sourceCode = oldSourceCode
        for (event in params.contentChanges) {
            val sourceChange = SourceChange.fromContentChangeEvent(
                oldSourceCode = sourceCode,
                normalizeLineBreakCode = true,
                event
            )

            copiedTree.edit(sourceChange.toInputEdit())
            sourceCode = sourceChange.newSourceCode
        }

        // 新しい tree-sitter Tree をつくる
        val newTree = try {
            state.parser.parse(
                sourceCode,
                InputEncoding.UTF_8,
                copiedTree
            ).orElseThrow()
        }
        catch (e: Exception) {
            copiedTree.close()
            throw e
        }

        // 編集用 Tree はもう不要
        copiedTree.close()

        val tokenizer = BclTokenizer(sourceCode, sender = state.sender, interpretComments = true)
        val (tokens, comments) = tokenizer.tokenize()

        oldTree.close()

        val analyzer = BclDocumentSemanticAnalyzer(state.sender, server.vanillaCommandDispatcher, server.commentCommandDispatcher)
        val context = BclDocumentSemanticAnalyzationContext(sourceCode, tokens)
        val analysis = analyzer.analyze(context, newTree.rootNode)

        documents[params.textDocument.uri] = CommandDocumentState(
            sender = state.sender,
            sourceCode,
            tokens,
            comments,
            state.parser,
            newTree,
            semanticAnalysis = analysis
        )
    }

    override fun didSave(params: DidSaveTextDocumentParams) {}

    override fun semanticTokensFull(params: SemanticTokensParams): CompletableFuture<SemanticTokens> {
        val state = documents[params.textDocument.uri]
            ?: return CompletableFuture.completedFuture(null)

        val semanticTokens = SemanticTokens()

        val commandLineParseResults = state.semanticAnalysis.commands.map { it.result }
        val commentSemanticTokens = state.comments.map { BclSemanticToken(BclSemanticTokenType.COMMENT, it.sourceSpan) }

        val tokens = (commandLineParseResults.flatMap { it.semanticTokens } + commentSemanticTokens)
            .sortedBy { it.sourceSpan.start.index }
            .toList()

        val data = mutableListOf<Int>()

        var previousLine = 0
        var previousStart = 0

        for ((type, sourceSpan) in tokens) {
            val start = sourceSpan.start
            val end = sourceSpan.end

            val line = start.line
            val character = start.column

            val deltaLine = line - previousLine
            val deltaStart = if (deltaLine == 0) character - previousStart else character

            val length = end.column - start.column + 1

            data.add(deltaLine)
            data.add(deltaStart)
            data.add(length)
            data.add(type.ordinal)
            data.add(0)

            previousLine = line
            previousStart = character
        }

        semanticTokens.data = data

        return CompletableFuture.completedFuture(semanticTokens)
    }

    override fun inlayHint(params: InlayHintParams): CompletableFuture<List<InlayHint>> {
        val state = documents[params.textDocument.uri]
            ?: return CompletableFuture.completedFuture(emptyList())

        val hints = mutableListOf<InlayHint>()

        val start = SourcePosition.from(state.sourceCode, params.range.start)
        val end = SourcePosition.from(state.sourceCode, params.range.end)

        for (commandAnalysis in state.semanticAnalysis.commands) {
            if (start in commandAnalysis.result.sourceSpan || end in commandAnalysis.result.sourceSpan) {
                continue
            }

            for ((definition, argument) in commandAnalysis.result.arguments) {
                if (!argument.type.hasInlayHint) continue

                val sourceSpan = argument.sourceSpan ?: continue

                val position = sourceSpan.start.toLsp4jPosition()
                hints.add(InlayHint().apply {
                    this.position = position
                    label = Either.forLeft("${definition.name}:")
                    kind = InlayHintKind.Parameter
                    paddingRight = true
                })
            }
        }

        return CompletableFuture.completedFuture(hints)
    }

    override fun signatureHelp(params: SignatureHelpParams?): CompletableFuture<SignatureHelp?>? {

    }
}
