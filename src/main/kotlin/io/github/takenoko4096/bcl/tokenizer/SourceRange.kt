package io.github.takenoko4096.bcl.tokenizer

class SourceRange(val start: SourcePosition, val endExclusive: SourcePosition) {
    val isEmpty: Boolean
        get() = start == endExclusive

    val isNotEmpty: Boolean
        get() = !isEmpty

    fun toSourceSpan(sourceCode: String): SourceSpan {
        if (isEmpty) {
            throw IllegalStateException("This source range is empty")
        }

        return SourceSpan(
            start,
            SourcePosition.toSourcePosition(sourceCode, endExclusive.index - 1)!!
        )
    }

    fun subSourceCode(sourceCode: String): String {
        require(endExclusive.index <= sourceCode.length) { "Maybe incorrect source code" }
        return sourceCode.substring(start.index, endExclusive.index)
    }

    fun subTokens(tokens: List<Token>): List<Token> {
        var startIndex = tokens.indexOfFirst { it.sourceSpan.start.index >= start.index }

        if (startIndex == -1) {
            startIndex = tokens.lastIndex
        }

        var nextStartIndex = tokens.indexOfFirst { it.sourceSpan.start.index >= endExclusive.index }

        if (nextStartIndex == -1) {
            nextStartIndex = tokens.size
        }

        return tokens.subList(startIndex, nextStartIndex)
    }
}
