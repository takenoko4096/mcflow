package io.github.takenoko4096.bcl.tokenizer

import io.github.takenoko4096.bcl.parser.Keyword

open class Token(
    val type: TokenType,
    open val value: String,
    val sourceSpan: SourceSpan
) {
    infix fun `is`(symbol: Symbol): Boolean {
        return type == TokenType.SYMBOL && value == symbol.value
    }

    infix fun `is`(keyword: Keyword): Boolean {
        return type == TokenType.WORD && value == keyword.value
    }

    override fun toString(): String {
        return "Token(${type.name}, << $value >>)"
    }

    fun addOffset(sourceCode: String, offset: Int): Token {
        return Token(type, value, SourceSpan(
            SourcePosition.toSourcePosition(sourceCode, sourceSpan.start.index + offset)!!,
            SourcePosition.toSourcePosition(sourceCode, sourceSpan.end.index + offset)!!
        ))
    }

    class Invalid(
        type: TokenType,
        val message: String,
        sourceSpan: SourceSpan
    ) : Token(type, message, sourceSpan) {

        override fun toString(): String {
            return "InvalidToken(${type.name}, << $message >>)"
        }
    }
}
