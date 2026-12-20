package io.github.takenoko4096.bcl.brigadier.argument.type

import io.github.takenoko4096.bcl.server.BclSemanticToken
import io.github.takenoko4096.bcl.brigadier.argument.Argument
import io.github.takenoko4096.bcl.brigadier.argument.ArgumentParseResult
import io.github.takenoko4096.bcl.brigadier.argument.ArgumentParseContext
import io.github.takenoko4096.bcl.brigadier.argument.NoValuedArgument
import io.github.takenoko4096.bcl.brigadier.value.json.value.CommandJsonArray
import io.github.takenoko4096.bcl.brigadier.value.json.value.CommandJsonObject
import io.github.takenoko4096.bcl.brigadier.value.json.value.CommandJsonValue
import io.github.takenoko4096.bcl.brigadier.value.json.schema.CommandJsonSchema
import io.github.takenoko4096.bcl.brigadier.value.json.schema.ObjectSchema
import io.github.takenoko4096.bcl.completer.BclCompleter
import io.github.takenoko4096.bcl.completer.BclCompletionContext
import io.github.takenoko4096.bcl.reader.BclTokenSeqReadException
import io.github.takenoko4096.bcl.server.BclSemanticTokenType
import org.eclipse.lsp4j.CompletionItem

abstract class JsonObjectArgumentType<T>(name: String) : ArgumentType<T>(name) {
    override fun parse(context: ArgumentParseContext): ArgumentParseResult<T> {
        val reader = context.reader
        val diagnostics = context.diagnostics
        val semanticTokens = context.semanticTokens

        val dummySemanticTokens = mutableListOf<BclSemanticToken>()
        val obj: CommandJsonObject

        try {
            obj = reader.readJsonObject(dummySemanticTokens)
        }
        catch (error: BclTokenSeqReadException) {
            semanticTokens.addAll(dummySemanticTokens)
            throw error
        }

        val result = try {
            val value = interpret(context, obj)
            Argument(this, value, obj.sourceSpan)
        }
        catch (error: BclTokenSeqReadException) {
            diagnostics.add(reader.diagnostic(error.sourceSpan, error.description))
            NoValuedArgument(this, obj.sourceSpan, diagnostics)
        }

        colorValue(obj, context, semanticTokens)

        return result
    }

    private fun colorValue(value: CommandJsonValue<*>, context: ArgumentParseContext, semanticTokens: MutableList<BclSemanticToken>) {
        when (value) {
            is CommandJsonObject -> colorObject(value, context, semanticTokens)
            is CommandJsonArray -> colorArray(value, context, semanticTokens)
            else -> when (value.value) {
                is Boolean -> semanticTokens.add(BclSemanticToken(BclSemanticTokenType.BOOLEAN, value.sourceSpan))
                is Number -> semanticTokens.add(BclSemanticToken(BclSemanticTokenType.NUMBER, value.sourceSpan))
                is String -> colorString(value as CommandJsonValue<String>, context, BclSemanticTokenType.STRING, semanticTokens)
            }
        }
    }

    private fun colorArray(arr: CommandJsonArray, context: ArgumentParseContext, semanticTokens: MutableList<BclSemanticToken>) {
        arr.list.forEach { colorValue(it, context, semanticTokens) }
    }

    private fun colorString(string: CommandJsonValue<String>, context: ArgumentParseContext,  type: BclSemanticTokenType, semanticTokens: MutableList<BclSemanticToken>) {
        for (span in string.sourceSpan.exclude(
            sourceCode = context.reader.sourceCode,
            exclusions = semanticTokens.filter { it.sourceSpan in string.sourceSpan }.map { it.sourceSpan }
        )) {
            semanticTokens.add(BclSemanticToken(type, span))
        }
    }

    private fun colorObject(obj: CommandJsonObject, context: ArgumentParseContext, semanticTokens: MutableList<BclSemanticToken>) {
        obj.entries.forEach { (key, value) ->
            colorString(key, context, BclSemanticTokenType.PARAMETER, semanticTokens)
            colorValue(value, context, semanticTokens)
        }
    }

    protected abstract fun getSchema(): ObjectSchema

    override fun complete(context: BclCompletionContext): List<CompletionItem> {
        val completer = BclCompleter(context)

        return when (val result = getSchema().complete(completer)) {
            is CommandJsonSchema.JsonCompletionResult.Complete -> result.items
            is CommandJsonSchema.JsonCompletionResult.Continue -> emptyList()
            is CommandJsonSchema.JsonCompletionResult.Invalid -> emptyList()
        }
    }

    protected abstract fun interpret(context: ArgumentParseContext, obj: CommandJsonObject): T
}
