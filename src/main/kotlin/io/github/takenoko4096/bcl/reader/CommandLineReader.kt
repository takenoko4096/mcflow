package io.github.takenoko4096.bcl.reader

import io.github.takenoko4096.bcl.brigadier.CommandSender
import io.github.takenoko4096.bcl.parser.BclParseException
import io.github.takenoko4096.bcl.server.BclSemanticToken
import io.github.takenoko4096.bcl.server.BclSemanticTokenType
import io.github.takenoko4096.bcl.tokenizer.BclTokenizer
import io.github.takenoko4096.bcl.tokenizer.SourcePosition
import io.github.takenoko4096.bcl.tokenizer.SourceRange
import io.github.takenoko4096.bcl.tokenizer.SourceSpan
import io.github.takenoko4096.bcl.tokenizer.Symbol
import io.github.takenoko4096.bcl.tokenizer.Token
import io.github.takenoko4096.bcl.tokenizer.`is`

class CommandLineReader(
    sourceCode: String,
    tokens: List<Token>,
    override val sourceSpan: SourceSpan,
    overSourcePosition: SourcePosition,
    exceptionConstructor: ExceptionConstructor,
    val preprocessedSemanticTokens: List<BclSemanticToken>,
    val isCommentCommand: Boolean
) : TokenSeqReader(sourceCode, tokens, sourceSpan, overSourcePosition, exceptionConstructor) {
    override fun clone(): CommandLineReader {
        val cpy = CommandLineReader(
            sourceCode,
            tokens,
            sourceSpan,
            overSourcePosition,
            exceptionConstructor,
            preprocessedSemanticTokens,
            isCommentCommand
        )
        cpy.cursor = cursor
        return cpy
    }

    companion object {
        @Deprecated(message = "Use from() instead.")
        fun of(reader: TokenSeqReader, sender: CommandSender): CommandLineReader {
            val sourceCode = reader.sourceCode
            val preprocessedSemanticTokens = mutableListOf<BclSemanticToken>()
            val tokens = mutableListOf<Token>()

            reader.skipNewLine()

            val startPosition = if (reader.isOver()) {
                reader.overSourcePosition
            }
            else {
                reader.getCurrentTokenStartPosition()
            }

            // コマンド範囲の終端位置（exclusive）
            var endExclusivePosition = startPosition

            var isCommentCommand = false
            var terminatedByNewLine = false

            if (!reader.isOver()) {
                val t = reader.peek()

                if (sender.isMcflow && t `is` Symbol.DIVIDE) {
                    preprocessedSemanticTokens.add(
                        BclSemanticToken(BclSemanticTokenType.SYMBOL, t.sourceSpan)
                    )
                    reader.next()
                    endExclusivePosition = SourcePosition.toSourcePosition(
                        sourceCode,
                        t.sourceSpan.end.index + 1
                    )!!
                }
                else if (reader.peek(0) `is` Symbol.HASH && reader.peek(1) `is` Symbol.DIVIDE) {
                    val hash = reader.peek(0)!!
                    val divide = reader.peek(1)!!

                    preprocessedSemanticTokens.add(
                        BclSemanticToken(BclSemanticTokenType.COMMENT, hash.sourceSpan)
                    )
                    reader.next()

                    preprocessedSemanticTokens.add(
                        BclSemanticToken(BclSemanticTokenType.COMMENT, divide.sourceSpan)
                    )
                    reader.next()

                    endExclusivePosition = SourcePosition.toSourcePosition(
                        sourceCode,
                        divide.sourceSpan.end.index + 1
                    )!!

                    isCommentCommand = true
                }
            }

            var isContinuingLine = false

            while (!reader.isOver()) {
                val current = reader.peek()
                reader.next()

                // 通常の改行はコマンドの終端。
                /*if (current `is` Symbol.NEWLINE) {
                    endExclusivePosition = current.sourceSpan.start
                    terminatedByNewLine = true
                    break
                }*/

                if (current `is` Symbol.NEWLINE) {
                    if (isContinuingLine) {
                        endExclusivePosition = SourcePosition.toSourcePosition(
                            sourceCode,
                            current.sourceSpan.end.index + 1
                        )!!
                        continue
                    }

                    endExclusivePosition = current.sourceSpan.start
                    terminatedByNewLine = true
                    break
                }

                // エスケープ改行はコマンドの一部として消費する。
                if (
                    sender.isMcflow &&
                    !isCommentCommand &&
                    current `is` Symbol.ESCAPE &&
                    !reader.isOver() &&
                    reader.peek() `is` Symbol.NEWLINE
                ) {
                    val newline = reader.peek()
                    reader.next()
                    isContinuingLine = true

                    preprocessedSemanticTokens.add(
                        BclSemanticToken(
                            BclSemanticTokenType.SYMBOL,
                            current.sourceSpan
                        )
                    )

                    endExclusivePosition = SourcePosition.toSourcePosition(
                        sourceCode,
                        newline.sourceSpan.end.index + 1
                    )!!

                    continue
                }

                tokens.add(current)
                isContinuingLine = false

                endExclusivePosition = SourcePosition.toSourcePosition(
                    sourceCode,
                    current.sourceSpan.end.index + 1
                )!!
            }

            // 通常の改行で終了していなければ、ReaderのEOFまでがコマンド範囲。
            // getOverNextSourceSpan() のように tokens.last() から推定してはいけない。
            if (!terminatedByNewLine) {
                endExclusivePosition = reader.overSourcePosition
            }

            // exclusiveな範囲をinclusiveなSourceSpanに変換する。
            val sourceSpan = run {
                check(startPosition.index < endExclusivePosition.index) {
                    "CommandLineReader must have a non-empty source range"
                }

                val endPosition = SourcePosition.toSourcePosition(
                    sourceCode,
                    endExclusivePosition.index - 1
                )!!

                startPosition..endPosition
            }

            return CommandLineReader(
                sourceCode = sourceCode,
                tokens = tokens,
                sourceSpan = sourceSpan,
                overSourcePosition = endExclusivePosition,
                exceptionConstructor = ::BclParseException,
                preprocessedSemanticTokens = preprocessedSemanticTokens,
                isCommentCommand = isCommentCommand
            )
        }

        fun from(sourceCode: String, sourceRange: SourceRange, sender: CommandSender): CommandLineReader {
            val subSourceCode = sourceRange.subSourceCode(sourceCode)
            val tokenizer = BclTokenizer(subSourceCode, sender, interpretComments = true)
            val subTokens = tokenizer.tokenize().tokens.map { it.addOffset(sourceCode, sourceRange.start.index) }
            val overSourcePosition = SourcePosition.toSourcePosition(sourceCode, sourceRange.endExclusive.index)!!
            return from(sourceCode, subTokens, sourceRange.toSourceSpan(sourceCode), overSourcePosition, sender)
        }

        fun from(fullSourceCode: String, subTokens: List<Token>, sourceSpan: SourceSpan, overSourcePosition: SourcePosition, sender: CommandSender): CommandLineReader {
            val processedTokens = mutableListOf<Token>()
            val semanticTokens = mutableListOf<BclSemanticToken>()

            var isCommentCommand = false
            var index = 0

            // 行頭の / または #/ を除去
            if (subTokens.isNotEmpty()) {
                if (sender.isMcflow && subTokens[0] `is` Symbol.DIVIDE) {
                    semanticTokens.add(
                        BclSemanticToken(BclSemanticTokenType.SYMBOL, subTokens[0].sourceSpan)
                    )
                    index = 1
                }
                else if (
                    subTokens.size >= 2 &&
                    subTokens[0] `is` Symbol.HASH &&
                    subTokens[1] `is` Symbol.DIVIDE
                ) {
                    semanticTokens.add(
                        BclSemanticToken(BclSemanticTokenType.COMMENT, subTokens[0].sourceSpan)
                    )
                    semanticTokens.add(
                        BclSemanticToken(BclSemanticTokenType.COMMENT, subTokens[1].sourceSpan)
                    )
                    index = 2
                    isCommentCommand = true
                }
            }

            // エスケープ改行を除去
            while (index < subTokens.size) {
                val current = subTokens[index]

                if (
                    sender.isMcflow &&
                    current `is` Symbol.ESCAPE &&
                    index + 1 < subTokens.size &&
                    subTokens[index + 1] `is` Symbol.NEWLINE
                ) {
                    semanticTokens.add(
                        BclSemanticToken(BclSemanticTokenType.SYMBOL, current.sourceSpan)
                    )
                    index += 2
                    continue
                }

                processedTokens.add(current)
                index++
            }

            return CommandLineReader(
                sourceCode = fullSourceCode,
                tokens = processedTokens,
                sourceSpan = sourceSpan,
                overSourcePosition = overSourcePosition,
                exceptionConstructor = ::BclParseException,
                preprocessedSemanticTokens = semanticTokens,
                isCommentCommand = isCommentCommand
            )
        }
    }
}
