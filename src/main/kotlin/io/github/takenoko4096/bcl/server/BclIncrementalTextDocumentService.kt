package io.github.takenoko4096.bcl.server

import io.github.takenoko4096.bcl.ast.BclComment
import io.github.takenoko4096.bcl.ast.Block
import io.github.takenoko4096.bcl.brigadier.CommandSender
import io.github.takenoko4096.bcl.parser.BclSyntaxTreeBuilder
import io.github.takenoko4096.bcl.parser.SyntaxTreeBuildContext
import io.github.takenoko4096.bcl.tokenizer.BclTokenizer
import io.github.takenoko4096.bcl.tokenizer.KeyChar
import io.github.takenoko4096.bcl.tokenizer.Token
import io.github.treesitter.jtreesitter.InputEncoding
import io.github.treesitter.jtreesitter.Language
import io.github.treesitter.jtreesitter.Parser
import io.github.treesitter.jtreesitter.Tree
import io.github.treesitter.jtreesitter.mcflow.TreeSitterMcflow
import io.github.treesitter.jtreesitter.mcfunction.TreeSitterMcfunction
import org.eclipse.lsp4j.DidChangeTextDocumentParams
import org.eclipse.lsp4j.DidCloseTextDocumentParams
import org.eclipse.lsp4j.DidOpenTextDocumentParams
import org.eclipse.lsp4j.DidSaveTextDocumentParams
import org.eclipse.lsp4j.services.TextDocumentService

class BclIncrementalTextDocumentService(private val server: BedrockCommandLanguageServer) : TextDocumentService {
    data class CommandDocumentState(
        val sender: CommandSender,
        val parser: Parser,
        var sourceCode: String,
        var tree: Tree,
        val tokens: MutableList<Token>,
        val comments: MutableList<BclComment>,
        val block: Block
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

        val tokenizer = BclTokenizer(sourceCode, sender, interpretComments = true)
        val tokenizationResult = tokenizer.tokenize()

        val builder = BclSyntaxTreeBuilder(
            sender = sender,
            vanillaCommandDispatcher = server.dispatcher,
            commentCommandDispatcher = server.commentCommandDispatcher
        )

        val tokens = tokenizationResult.tokens.toMutableList()

        val block = builder.build(context = SyntaxTreeBuildContext(sourceCode, tokens), tree)

        documents[textDocument.uri] = CommandDocumentState(
            sender,
            parser = treeSitterParser,
            sourceCode,
            tree,
            tokens,
            comments = tokenizationResult.comments.toMutableList(),
            block
        )
    }

    override fun didChange(params: DidChangeTextDocumentParams) {
        val state = documents[params.textDocument.uri] ?: return

        val oldTree = state.tree

        for (contentChangeEvent in params.contentChanges) {
            val sourceChange = SourceChange.fromContentChangeEvent(oldSourceCode = state.sourceCode, contentChangeEvent)
            oldTree.edit(sourceChange.toInputEdit())

            state.sourceCode = sourceChange.newSourceCode
        }

        val newTree = state.parser.parse(state.sourceCode, InputEncoding.UTF_8, oldTree).orElseThrow()

        val structureChangedRanges = oldTree.getChangedRanges(newTree)

        oldTree.close()
        state.tree = newTree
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
