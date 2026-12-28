package io.github.takenoko4096.bcl.server

import io.github.takenoko4096.bcl.ast.BclComment
import io.github.takenoko4096.bcl.ast.Block
import io.github.takenoko4096.bcl.brigadier.CommandSender
import io.github.takenoko4096.bcl.parser.BclSyntaxTreeBuilder
import io.github.takenoko4096.bcl.parser.BclSyntaxTreeBuilder.TreeSitterNode
import io.github.takenoko4096.bcl.parser.SourceRange
import io.github.takenoko4096.bcl.parser.SyntaxTreeBuildContext
import io.github.takenoko4096.bcl.parser.SyntaxUnit
import io.github.takenoko4096.bcl.parser.SyntaxUnitCollector
import io.github.takenoko4096.bcl.tokenizer.BclTokenizer
import io.github.takenoko4096.bcl.tokenizer.KeyChar
import io.github.takenoko4096.bcl.tokenizer.Token
import io.github.treesitter.jtreesitter.InputEncoding
import io.github.treesitter.jtreesitter.Language
import io.github.treesitter.jtreesitter.Parser
import io.github.treesitter.jtreesitter.Range
import io.github.treesitter.jtreesitter.Tree
import io.github.treesitter.jtreesitter.mcflow.TreeSitterMcflow
import io.github.treesitter.jtreesitter.mcfunction.TreeSitterMcfunction
import org.eclipse.lsp4j.DidChangeTextDocumentParams
import org.eclipse.lsp4j.DidCloseTextDocumentParams
import org.eclipse.lsp4j.DidOpenTextDocumentParams
import org.eclipse.lsp4j.DidSaveTextDocumentParams
import org.eclipse.lsp4j.services.TextDocumentService
import java.io.PrintStream

class BclIncrementalTextDocumentService(private val server: BedrockCommandLanguageServer) : TextDocumentService {
    data class CommandDocumentState(
        val sender: CommandSender,
        val parser: Parser,
        var sourceCode: String,
        var tree: Tree,
        var tokens: List<Token>,
        var comments: List<BclComment>,
        var block: Block
    )

    data class AffectedSyntaxUnits(
        val oldUnits: List<SyntaxUnit>,
        val newUnits: List<SyntaxUnit>
    )

    private val documents = mutableMapOf<String, CommandDocumentState>()

    override fun didOpen(params: DidOpenTextDocumentParams) {
        val textDocument = params.textDocument
        val sender = CommandSender(isMcflow = textDocument.uri.endsWith(".mcflow"))

        val treeSitterParser = Parser(if (sender.isMcflow) MCFLOW_LANGUAGE else MCFUNCTION_LANGUAGE)

        val sourceCode = textDocument.text
            .replace(KeyChar.WINDOWS_LINE_SEPARATOR_SEQUENCE, KeyChar.LINEBREAK.toString())
            .replace(KeyChar.MAC_LINE_SEPARATOR, KeyChar.LINEBREAK)

        val tree = treeSitterParser.parse(sourceCode).orElseThrow()
        tree.rootNode.println(System.err)

        val tokenizer = BclTokenizer(sourceCode, sender, interpretComments = true)
        val tokenizationResult = tokenizer.tokenize()

        val builder = BclSyntaxTreeBuilder(
            sender = sender,
            vanillaCommandDispatcher = server.dispatcher,
            commentCommandDispatcher = server.commentCommandDispatcher
        )

        val tokens = tokenizationResult.tokens.toList()

        val block = builder.build(context = SyntaxTreeBuildContext(sourceCode, tokens), tree)
        System.err.println(block.nodes)

        documents[textDocument.uri] = CommandDocumentState(
            sender,
            parser = treeSitterParser,
            sourceCode,
            tree,
            tokens,
            comments = tokenizationResult.comments.toList(),
            block
        )
    }

    private fun mapNewRangeToOld(range: SourceRange, change: SourceChange): SourceRange {
        val oldRange = change.oldChangedRange
        val newRange = change.newChangedRange

        val start = when {
            range.start <= newRange.start -> range.start
            range.start >= newRange.endExclusive -> range.start - (newRange.length - oldRange.length)
            else -> oldRange.start
        }

        val endExclusive = when {
            range.endExclusive <= newRange.start -> range.endExclusive
            range.endExclusive >= newRange.endExclusive -> range.endExclusive - (newRange.length - oldRange.length)
            else -> oldRange.endExclusive
        }

        return SourceRange(start, endExclusive)
    }

    private fun collectAffectedSyntaxUnits(oldTree: Tree, newTree: Tree, structureChangedRanges: List<Range>, change: SourceChange): AffectedSyntaxUnits {
        val newStructureRanges = structureChangedRanges.map {
            SourceRange.from(change.newSourceCode, it)
        }

        val oldStructureRanges = newStructureRanges.map {
            mapNewRangeToOld(it, change)
        }

        val oldRanges = buildList {
            add(change.oldChangedRange)
            addAll(oldStructureRanges)
        }

        val newRanges = buildList {
            add(change.newChangedRange)
            addAll(newStructureRanges)
        }

        val collector = SyntaxUnitCollector(change.oldSourceCode)
        val oldUnits = collector.collect(oldTree, oldRanges)

        val newCollector = SyntaxUnitCollector(change.newSourceCode)
        val newUnits = newCollector.collect(newTree, newRanges)

        return AffectedSyntaxUnits(oldUnits, newUnits)
    }

    override fun didChange(params: DidChangeTextDocumentParams) {
        val state = documents[params.textDocument.uri] ?: return

        val oldSourceCode = state.sourceCode
        val oldTree = state.tree

        // 元の Tree を残して編集用のコピーを作る
        val editedTree = oldTree.clone()
        var newTree: Tree? = null

        try {
            var newSourceCode = oldSourceCode

            // 新しいソースコードをつくる
            for (event in params.contentChanges) {
                val sourceChange = SourceChange.fromContentChangeEvent(oldSourceCode = newSourceCode, event)

                editedTree.edit(sourceChange.toInputEdit())
                newSourceCode = sourceChange.newSourceCode
            }

            // 最終的な旧・新ソース間の変更範囲を取得する
            val combinedChange = SourceChange.between(oldSourceCode, newSourceCode)

            if (combinedChange.oldChangedRange.isEmpty && combinedChange.newChangedRange.isEmpty) {
                editedTree.close()
                return
            }

            // 新しい tree をつくる
            newTree = state.parser.parse(
                newSourceCode,
                InputEncoding.UTF_8,
                editedTree
            ).orElseThrow()

            // tree の差分
            val structureChangedRanges = editedTree.getChangedRanges(newTree!!)

            val affectedUnits = collectAffectedSyntaxUnits(
                oldTree = oldTree,
                newTree = newTree,
                structureChangedRanges = structureChangedRanges,
                change = combinedChange
            )

            val tokenizationResult = BclTokenizer(
                sourceCode = newSourceCode,
                sender = state.sender,
                interpretComments = true
            ).tokenize()

            val newTokens = tokenizationResult.tokens.toList()
            val newComments = tokenizationResult.comments.toList()

            // 新しいトークンを使って AST 全体を再構築
            val context = SyntaxTreeBuildContext(
                newSourceCode,
                newTokens
            )

            val builder = BclSyntaxTreeBuilder(
                state.sender,
                server.dispatcher,
                server.commentCommandDispatcher
            )

            val newBlock = builder.build(context, newTree)

            // 編集用 Tree はもう不要
            editedTree.close()

            // ここから新しい状態に切り替える
            state.sourceCode = newSourceCode
            state.tree = newTree
            state.tokens = newTokens
            state.comments = newComments
            state.block = newBlock

            oldTree.close()

            // ここでは affectedUnits をログ出力などで確認できる。
            // 次の段階で部分 AST 再構築に使用する。
            newTree.rootNode.println(System.err)
            System.err.println(affectedUnits)
        }
        catch (exception: Exception) {
            editedTree.close()
            newTree?.close()

            // state は変更していないので旧状態を維持できる
            throw exception
        }
    }

    override fun didClose(params: DidCloseTextDocumentParams) {
        val textDocument = params.textDocument
        val state = documents[textDocument.uri] ?: return
        state.tree.close()
        state.parser.close()
        documents.remove(textDocument.uri)
    }

    override fun didSave(params: DidSaveTextDocumentParams) {}

    companion object {
        val MCFUNCTION_LANGUAGE = Language(TreeSitterMcfunction.mcfunction())

        val MCFLOW_LANGUAGE = Language(TreeSitterMcflow.mcflow())
    }
}
