package io.github.takenoko4096.bcl.server

import io.github.takenoko4096.bcl.analyze.BclDocumentSemanticAnalyzationContext
import io.github.takenoko4096.bcl.analyze.BclDocumentSemanticAnalyzer
import io.github.takenoko4096.bcl.analyze.NodeView
import io.github.takenoko4096.bcl.brigadier.CommandSender
import io.github.takenoko4096.bcl.brigadier.dispatcher.RoutePotential
import io.github.takenoko4096.bcl.brigadier.node.ArgumentCommandNode
import io.github.takenoko4096.bcl.brigadier.node.Command
import io.github.takenoko4096.bcl.brigadier.node.LiteralCommandNode
import io.github.takenoko4096.bcl.completer.BclArgumentCompletionException
import io.github.takenoko4096.bcl.completer.BclCompletionContext
import io.github.takenoko4096.bcl.tokenizer.BclTokenizer
import io.github.takenoko4096.bcl.tokenizer.KeyChar
import io.github.takenoko4096.bcl.tokenizer.SourcePosition
import io.github.treesitter.jtreesitter.InputEncoding
import io.github.treesitter.jtreesitter.Parser
import io.github.treesitter.jtreesitter.Point
import org.eclipse.lsp4j.CompletionItem
import org.eclipse.lsp4j.CompletionItemKind
import org.eclipse.lsp4j.CompletionList
import org.eclipse.lsp4j.CompletionParams
import org.eclipse.lsp4j.DidChangeTextDocumentParams
import org.eclipse.lsp4j.DidCloseTextDocumentParams
import org.eclipse.lsp4j.DidOpenTextDocumentParams
import org.eclipse.lsp4j.DidSaveTextDocumentParams
import org.eclipse.lsp4j.InlayHint
import org.eclipse.lsp4j.InlayHintKind
import org.eclipse.lsp4j.InlayHintParams
import org.eclipse.lsp4j.ParameterInformation
import org.eclipse.lsp4j.SemanticTokens
import org.eclipse.lsp4j.SemanticTokensParams
import org.eclipse.lsp4j.SignatureHelp
import org.eclipse.lsp4j.SignatureHelpParams
import org.eclipse.lsp4j.SignatureInformation
import org.eclipse.lsp4j.TextEdit
import org.eclipse.lsp4j.jsonrpc.messages.Either
import org.eclipse.lsp4j.jsonrpc.messages.Tuple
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

    override fun signatureHelp(params: SignatureHelpParams): CompletableFuture<SignatureHelp?> {
        val state = documents[params.textDocument.uri]
            ?: return CompletableFuture.completedFuture(null)

        if (state.comments.any { it.sourceSpan.contains(params.position) }) {
            return CompletableFuture.completedFuture(null)
        }

        val sourcePosition = SourcePosition.from(state.sourceCode, params.position)

        val commandView = NodeView.command(state, sourcePosition.toTreeSitterPoint(state.sourceCode))
            ?: return CompletableFuture.completedFuture(null)

        val result = commandView.commandLineParseResult

        if (params.position.line > result.reader.overSourcePosition.line) {
            return CompletableFuture.completedFuture(null)
        }

        val subReader = commandView.subReaderUntil(sourcePosition.index)

        val potentials = result.dispatcher.parsePotentials(subReader, state.sender)
        val potential = potentials.maxWith(
            compareBy<RoutePotential> { it.furthestState.reader.cursor }.thenBy { it.furthestState.route.size }
        )
        val route = potential.furthestState.route
        val tail = route.last()
        val children = tail.getEffectiveChildren().values

        if (children.isEmpty()) {
            return CompletableFuture.completedFuture(null)
        }

        return CompletableFuture.completedFuture(SignatureHelp(
            children.map { child ->
                val ranges = mutableListOf<Pair<Tuple.Two<Int, Int>, String>>()

                var i = 0
                for (node in route + child) {
                    val string = if (node == child && tail.executor != null) "[$node]" else node.toString()
                    ranges += Tuple.two(i, i + string.length) to string
                    i += string.length
                    i++ // ' ' の分
                }

                val label = ranges.joinToString(" ") { (_, label) -> label }
                val parameters = ranges.map { (range, _) ->
                    val info = ParameterInformation()
                    info.label = Either.forRight(range)
                    return@map info
                }

                SignatureInformation(label, "", parameters)
            },
            null,
            route.size
        ))
    }

    override fun completion(params: CompletionParams): CompletableFuture<Either<List<CompletionItem>, CompletionList>> {
        val empty = CompletableFuture.completedFuture(Either.forLeft<List<CompletionItem>, CompletionList>(emptyList()))

        val state = documents[params.textDocument.uri] ?: return empty

        val comments = state.comments
        if (comments.any { it.sourceSpan.contains(params.position) }) return empty

        val sourcePosition = SourcePosition.from(state.sourceCode, params.position)

        // region
        val converted = sourcePosition.toTreeSitterPoint(state.sourceCode)
        val expected = Point(7, 4)

        System.err.run {
            println("sourcePosition = $sourcePosition")
            println("converted = $converted")
            println("expected = $expected")
            println("equal = ${converted == expected}")
            println("row equal = ${converted.row == expected.row}")
            println("column equal = ${converted.column == expected.column}")

            for (point in listOf(converted, expected)) {
                val cursor = state.tree.rootNode.walk()
                val index = cursor.gotoFirstChildForPoint(point)

                println("$point -> $index, ${cursor.currentNode.type}")
            }
        }
        // endregion

        val commandView = NodeView.command(state, sourcePosition.toTreeSitterPoint(state.sourceCode))
            ?: run {
                return CompletableFuture.completedFuture(null)
            }

        val result = commandView.commandLineParseResult
        val subSourceCode = commandView.subSourceCodeUntil(sourcePosition.index)

        val items = mutableListOf<CompletionItem>()

        for ((definition, start, inputSourceSpan) in result.completionCandidates) {
            when (definition) {
                is Command -> {
                    val names = definition.aliases + definition.name
                    items.addAll(names.map {
                        CompletionItem(it).apply {
                            kind = CompletionItemKind.Function
                            inputSourceSpan?.run {
                                textEdit = Either.forLeft(TextEdit(
                                    toLsp4jRange(state.sourceCode),
                                    it
                                ))
                            }
                        }
                    })
                }
                is LiteralCommandNode -> {
                    val item = CompletionItem(definition.name)
                    item.kind = CompletionItemKind.Function

                    inputSourceSpan?.run {
                        item.textEdit = Either.forLeft(TextEdit(
                            toLsp4jRange(state.sourceCode),
                            definition.name
                        ))
                    }

                    items.add(item)
                }
                is ArgumentCommandNode<*> -> {
                    val string = if (inputSourceSpan == null) {
                        ""
                    }
                    else {
                        try {
                            inputSourceSpan.getStringFromSourceCode(subSourceCode)
                        }
                        catch (_: Exception) {
                            ""
                        }
                    }

                    val context = BclCompletionContext(
                        string,
                        start,
                        inputSourceSpan,
                        state.sourceCode,
                        result.sender,
                        result.dispatcher,
                        result.route
                    )

                    val completionItems = try {
                        if (definition.completerOverride == null) {
                            definition.type.complete(context)
                        }
                        else {
                            definition.completerOverride(context)
                        }
                    }
                    catch (_: BclArgumentCompletionException) {
                        continue
                    }

                    items.addAll(completionItems)
                }
                else -> throw IllegalStateException("NEVER HAPPENS")
            }
        }

        val completionItems = items.distinctBy { it.label to it.textEdit }

        return CompletableFuture.completedFuture(Either.forLeft(completionItems))
    }
}
