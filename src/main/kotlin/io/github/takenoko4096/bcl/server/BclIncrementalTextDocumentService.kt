package io.github.takenoko4096.bcl.server

import io.github.takenoko4096.bcl.ast.BclComment
import io.github.takenoko4096.bcl.brigadier.CommandSender
import io.github.takenoko4096.bcl.parser.BclSyntaxTreeBuilder
import io.github.takenoko4096.bcl.parser.SyntaxTreeBuildContext
import io.github.takenoko4096.bcl.tokenizer.BclTokenizer
import io.github.takenoko4096.bcl.tokenizer.KeyChar
import io.github.takenoko4096.bcl.tokenizer.SourcePosition
import io.github.takenoko4096.bcl.tokenizer.Token
import io.github.treesitter.jtreesitter.InputEdit
import io.github.treesitter.jtreesitter.InputEncoding
import io.github.treesitter.jtreesitter.Language
import io.github.treesitter.jtreesitter.Parser
import io.github.treesitter.jtreesitter.Point
import io.github.treesitter.jtreesitter.Tree
import io.github.treesitter.jtreesitter.mcflow.TreeSitterMcflow
import io.github.treesitter.jtreesitter.mcfunction.TreeSitterMcfunction
import org.eclipse.lsp4j.DidChangeTextDocumentParams
import org.eclipse.lsp4j.DidCloseTextDocumentParams
import org.eclipse.lsp4j.DidOpenTextDocumentParams
import org.eclipse.lsp4j.DidSaveTextDocumentParams
import org.eclipse.lsp4j.TextDocumentContentChangeEvent
import org.eclipse.lsp4j.services.TextDocumentService

class BclIncrementalTextDocumentService(private val server: BedrockCommandLanguageServer) : TextDocumentService {
    data class CommandDocumentState(
        val sender: CommandSender,
        val parser: Parser,
        var sourceCode: String,
        var tree: Tree,
        val tokens: MutableList<Token>,
        val comments: MutableList<BclComment>
    )

    private val documents = mutableMapOf<String, CommandDocumentState>()

    private fun normalizeLinebreak(text: String): String {
        return text
            .replace(KeyChar.WINDOWS_LINE_SEPARATOR_SEQUENCE, KeyChar.LINEBREAK.toString())
            .replace(KeyChar.MAC_LINE_SEPARATOR, KeyChar.LINEBREAK)
    }

    override fun didOpen(params: DidOpenTextDocumentParams) {
        val textDocument = params.textDocument
        val sender = CommandSender(isMcflow = textDocument.uri.endsWith(".mcflow"))

        val treeSitterParser = Parser(if (sender.isMcflow) MCFLOW_LANGUAGE else MCFUNCTION_LANGUAGE)

        val sourceCode = normalizeLinebreak(textDocument.text)
        val tree = treeSitterParser.parse(sourceCode).orElseThrow()

        val tokenizer = BclTokenizer(sourceCode, sender, interpretComments = true)
        val tokenizationResult = tokenizer.tokenize()

        val builder = BclSyntaxTreeBuilder(
            sender = sender,
            vanillaCommandDispatcher = server.dispatcher,
            commentCommandDispatcher = server.commentCommandDispatcher
        )

        val tokens = tokenizationResult.tokens.toMutableList()

        builder.build(
            context = SyntaxTreeBuildContext(sourceCode, tokens),
            tree
        )

        documents[textDocument.uri] = CommandDocumentState(
            sender = sender,
            parser = treeSitterParser,
            sourceCode = sourceCode,
            tree = tree,
            tokens = tokens,
            comments = tokenizationResult.comments.toMutableList()
        )
    }

    private fun toByteOffset(sourceCode: String, index: Int): Int {
        return sourceCode.substring(0, index).toByteArray(Charsets.UTF_8).size
    }

    private fun toTreeSitterPoint(sourceCode: String, index: Int): Point {
        val prefix = sourceCode.substring(0, index)
        val lastLineBreak = prefix.lastIndexOf(KeyChar.LINEBREAK)

        val row = prefix.count { it == KeyChar.LINEBREAK }
        val column = prefix.substring(lastLineBreak + 1).toByteArray(Charsets.UTF_8).size

        return Point(row, column)

    }

    private fun createInputEdit(oldSourceCode: String, newSourceCode: String, startIndex: Int, oldEndExclusiveIndex: Int, newEndExclusiveIndex: Int): InputEdit {
        return InputEdit(
            toByteOffset(oldSourceCode, startIndex),
            toByteOffset(oldSourceCode, oldEndExclusiveIndex),
            toByteOffset(newSourceCode, newEndExclusiveIndex),

            toTreeSitterPoint(oldSourceCode, startIndex),
            toTreeSitterPoint(oldSourceCode, oldEndExclusiveIndex),
            toTreeSitterPoint(newSourceCode, newEndExclusiveIndex)
        )
    }

    private fun applyChange(oldSourceCode: String, change: TextDocumentContentChangeEvent): Pair<String, InputEdit> {
        val range = change.range

        val startIndex: Int
        val oldEndExclusiveIndex: Int

        if (range == null) {
            startIndex = 0
            oldEndExclusiveIndex = oldSourceCode.length
        }
        else {
            startIndex = SourcePosition.from(oldSourceCode, position = range.start).index
            oldEndExclusiveIndex = SourcePosition.from(oldSourceCode, position = range.end).index
        }

        val insertedText = normalizeLinebreak(change.text)

        val newSourceCode = buildString {
            append(oldSourceCode.substring(0, startIndex))
            append(insertedText)
            append(oldSourceCode.substring(oldEndExclusiveIndex))
        }

        val inputEdit = createInputEdit(
            oldSourceCode,
            newSourceCode,
            startIndex,
            oldEndExclusiveIndex,
            startIndex + insertedText.length
        )

        return newSourceCode to inputEdit
    }

    override fun didChange(params: DidChangeTextDocumentParams) {
        val state = documents[params.textDocument.uri] ?: return

        val oldTree = state.tree

        for (change in params.contentChanges) {
            val (newSourceCode, inputEdit) = applyChange(state.sourceCode, change)

            oldTree.edit(inputEdit)
            state.sourceCode = newSourceCode
        }

        val newTree = state.parser.parse(state.sourceCode, InputEncoding.UTF_8, oldTree).orElseThrow()

        val structureChangedRanges = oldTree.getChangedRanges(newTree)

        oldTree.close()
        state.tree = newTree

        for (range in structureChangedRanges) {

        }

        for (range in params.contentChanges) {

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
