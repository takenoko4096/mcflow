package io.github.takenoko4096.bcl.brigadier.value.entity

import io.github.takenoko4096.bcl.server.BclSemanticToken
import io.github.takenoko4096.bcl.brigadier.argument.ArgumentParseResult
import io.github.takenoko4096.bcl.brigadier.BclDiagnostic
import io.github.takenoko4096.bcl.brigadier.CommandSender
import io.github.takenoko4096.bcl.brigadier.argument.ArgumentParseContext
import io.github.takenoko4096.bcl.brigadier.argument.NoValuedArgument
import io.github.takenoko4096.bcl.brigadier.argument.type.EntitySelectorArgumentType
import io.github.takenoko4096.bcl.parser.BclParseException
import io.github.takenoko4096.bcl.reader.BclTokenSeqReadException
import io.github.takenoko4096.bcl.reader.TokenSeqReader
import io.github.takenoko4096.bcl.server.BclSemanticTokenType
import io.github.takenoko4096.bcl.tokenizer.BclTokenizer
import io.github.takenoko4096.bcl.tokenizer.KeyChar
import io.github.takenoko4096.bcl.tokenizer.SourcePosition
import io.github.takenoko4096.bcl.tokenizer.SourceRange
import io.github.takenoko4096.bcl.tokenizer.SourceSpan

class EntitySelector(val type: SelectorType, val arguments: SelectorArguments) {
    private val c = if (type.argumentsOverridable) arguments.c ?: type.defaultArguments.c else type.defaultArguments.c

    val isPlayer = type.isPlayer || arguments.type.any { !it.inverted && it.value == VanillaEntityType.PLAYER.toEntityType() }

    val isSingle = c == 1 || c == -1

    val isWildcard = type == SelectorType.PLAYER && arguments.name.size == 1 && !arguments.name.first().inverted && arguments.name.first().value == KeyChar.WILDCARD.toString()

    override fun toString(): String {
        return "${type.getString()}${arguments.let { if (it.isEmpty()) "" else it }}"
    }

    companion object {
        fun parse(context: ArgumentParseContext, range: SourceRange, fallbackSourceRange: SourceRange): ArgumentParseResult<EntitySelector> {
            val type = EntitySelectorArgumentType()

            if (range.isEmpty) {
                context.diagnostics.add(BclDiagnostic(
                    "空のセレクターは無効です",
                    context.reader.sourceCode,
                    fallbackSourceRange
                ))

                return NoValuedArgument(
                    type,
                    fallbackSourceRange.toSourceSpan(context.reader.sourceCode), // safe
                    context.diagnostics
                )
            }

            val string = range.substring(context.reader.sourceCode)
            val tokenizer = BclTokenizer(string, context.sender, interpretComments = false)
            val tokens = tokenizer.tokenize().tokens.map { it.addOffset(context.reader.sourceCode, range.start.index) }

            val sourceSpan = range.toSourceSpan(context.reader.sourceCode)
            val overSourcePosition = SourcePosition.toSourcePosition(context.reader.sourceCode, range.endExclusive.index)!!

            val reader = TokenSeqReader(
                context.reader.sourceCode,
                tokens,
                sourceSpan,
                overSourcePosition,
                ::BclParseException
            )

            val start = reader.getCurrentTokenStartPosition()

            val selector = try {
                type.parse(context.copy(reader = reader))
            }
            catch (error: BclTokenSeqReadException) {
                context.diagnostics.add(reader.diagnostic(error.sourceRange, error.description))
                null
            }

            val end = reader.getPreviousTokenEndPosition()

            val result = selector ?: NoValuedArgument(type, start..end, context.diagnostics)

            if (!reader.isOver() && selector != null) {
                // 解析成功、 but 余計なのがあったとき
                context.diagnostics.add(reader.diagnostic(reader.getRemainingSourceSpan(), "セレクターの終了後に無効な文字列があります"))
                context.semanticTokens.add(BclSemanticToken(BclSemanticTokenType.ERROR, reader.getRemainingSourceSpan()))
            }

            return result
        }

        /**
         * @param string must be normalized
         */
        @Deprecated("use parse(ArgumentParseContext, SourceRange, CommandSender, SourceRange)")
        fun parse(context: ArgumentParseContext, string: String, offset: SourcePosition?, fallbackSourceSpan: SourceSpan): ArgumentParseResult<EntitySelector> {
            val dummyDiags = mutableListOf<BclDiagnostic>()
            val dummySemcs = mutableListOf<BclSemanticToken>()

            val tokenizer = BclTokenizer(
                string,
                context.sender.copy(isMcflow = false),
                interpretComments = false
            )
            val tokenizationResult = tokenizer.tokenize()

            val sourceSpan = SourceSpan.toSourceSpan(string, string.indices)
            val overSourcePosition = SourcePosition.toSourcePosition(string, string.length)!!

            val reader = TokenSeqReader(
                string,
                tokenizationResult.tokens,
                sourceSpan,
                overSourcePosition,
                ::BclParseException
            )
            val type = EntitySelectorArgumentType()

            if (string.isEmpty()) {
                context.diagnostics.add(BclDiagnostic(
                    "空のセレクターは無効です",
                    string,
                    fallbackSourceSpan
                ))
                return NoValuedArgument(type, fallbackSourceSpan, context.diagnostics)
            }
            offset!!

            val start = reader.getCurrentTokenStartPosition()

            val selector = try {
                type.parse(context.copy(
                    reader = reader,
                    diagnostics = dummyDiags,
                    semanticTokens = dummySemcs
                ))
            }
            catch (error: BclTokenSeqReadException) {
                dummyDiags.add(reader.diagnostic(error.sourceSpan, error.description))
                val span = reader.getRemainingSourceSpan()
                // TODO 大丈夫かな
                dummySemcs.add(BclSemanticToken(BclSemanticTokenType.ERROR, reader.peek(-1)!!.sourceSpan))
                dummySemcs.add(BclSemanticToken(BclSemanticTokenType.ERROR, span))
                null
            }

            val end = reader.getPreviousTokenEndPosition()

            if (!reader.isOver() && selector != null) {
                // 解析成功、 but 余計なのがあったとき
                dummyDiags.add(reader.diagnostic(reader.getRemainingSourceSpan(), "セレクターの終了後に無効な文字列があります"))
                dummySemcs.add(BclSemanticToken(BclSemanticTokenType.ERROR, reader.getRemainingSourceSpan()))
            }

            context.diagnostics.addAll(dummyDiags.map { diag ->
                BclDiagnostic(
                    diag.message,
                    diag.sourceCode,
                    (diag.sourceSpan.start + offset)..(diag.sourceSpan.end + offset),
                    diag.severity
                )
            })

            context.semanticTokens.addAll(dummySemcs.map { semc ->
                BclSemanticToken(
                    semc.type,
                    (semc.sourceSpan.start + offset)..(semc.sourceSpan.end + offset)
                )
            })

            return selector ?: NoValuedArgument(type, start..end, context.diagnostics)
        }
    }
}
