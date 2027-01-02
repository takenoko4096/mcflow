package io.github.takenoko4096.bcl.tokenizer

import io.github.takenoko4096.bcl.ast.BclComment
import io.github.takenoko4096.bcl.brigadier.CommandSender

class BclTokenizer(
    private val sourceCode: String,
    private val sender: CommandSender,
    private val interpretComments: Boolean
) {
    private var line: Int = 0
    private var cursor: Int = 0
    private var linebreakCursor: Int = 0

    /**
     * カーソルが文字列外であれば `true`
     */
    private fun isOver(): Boolean {
        return cursor >= sourceCode.length
    }

    private fun invalid(sourceSpan: SourceSpan, type: TokenType, message: String): Token.Invalid {
        return Token.Invalid(type, message, sourceSpan)
    }

    private fun exception(sourceSpan: SourceSpan, message: String, cause: Throwable? = null): BclTokenizationException {
        return BclTokenizationException(message, sourceCode, sourceSpan, cause)
    }

    private fun peek(): Char {
        if (isOver()) {
            throw exception(getPreviousSourcePosition()..getPreviousSourcePosition(), "入力が不足しています")
        }

        return sourceCode[cursor]
    }

    private fun peek(offset: Int): Char? {
        return sourceCode.getOrNull(cursor + offset)
    }

    private fun next() {
        val current = peek()
        cursor++

        if (current == KeyChar.LINEBREAK) {
            line++
            linebreakCursor = cursor
        }
    }

    private fun test(string: String): Boolean {
        for ((index, char) in string.withIndex()) {
            if (peek(index) != char) {
                return false
            }
        }

        return true
    }

    private fun testThenAdvance(string: String): Boolean {
        for ((index, char) in string.withIndex()) {
            if (peek(index) != char) {
                return false
            }
        }

        for (i in string.indices) {
            next()
        }

        return true
    }

    private fun skipWhitespace(): WhitespaceSkipResult {
        if (isOver()) {
            return WhitespaceSkipResult(false, null)
        }

        var currentChar = peek()
        var result = WhitespaceSkipResult(false, null)

        while (currentChar in KeyChar.WHITESPACE_CHARS) {
            if (!result.foundWhitespace) {
                result = WhitespaceSkipResult(true, result.linebreak)
            }

            if (result.linebreak == null && currentChar == KeyChar.LINEBREAK) {
                result = WhitespaceSkipResult(result.foundWhitespace, getCurrentSourcePosition())
            }

            next()
            if (isOver()) break
            currentChar = peek()
        }

        return result
    }

    private fun getCurrentSourcePosition(): SourcePosition {
        return SourcePosition(
            line,
            (cursor - linebreakCursor),
            cursor
        )
    }

    private fun getPreviousSourcePosition(): SourcePosition {
        cursor--
        val p = getCurrentSourcePosition()
        cursor++
        return p
    }

    private fun tokenOf(type: TokenType, value: String, start: SourcePosition, end: SourcePosition): Token {
        return Token(
            type,
            value,
            start..end
        )
    }

    private fun tokenOf(symbol: Symbol, start: SourcePosition, end: SourcePosition): Token {
        return Token(TokenType.SYMBOL, symbol.value, start..end)
    }

    private fun negativeSign(): Boolean {
        var negative = false

        if (!isOver() && peek() == KeyChar.MINUS) {
            negative = true
            next()
        }

        return negative
    }

    private fun digits(): String {
        val sb = StringBuilder()

        val numbers = KeyChar.NUMBER_CHAR_SEQUENCE

        while (!isOver() && peek() in numbers) {
            sb.append(peek())
            next()
        }

        return sb.toString()
    }

    /**
     * 0b, 0o, 0x, s(signed), u(unsigned), b, s, i, l, f, d は邪魔なのでここで削除する
     * 単項演算子マイナスも含む
     */
    /*private fun number(): Token {
        val sb = StringBuilder()

        val start = getCurrentSourcePosition()

        if (peek() == KeyChar.MINUS) {
            sb.append(KeyChar.MINUS)
            next()
        }

        val radix = run {
            if (!sender.isMcflow) return@run Radix.DECIMAL

            if (peek() != KeyChar.ZERO) return@run Radix.DECIMAL

            for (entry in Radix.entries) {
                if (peek(1) == null) return@run Radix.DECIMAL

                if (peek(1) == entry.char && peek(2) in KeyChar.NUMBER_CHAR_SEQUENCE.slice(0..<entry.value)) {
                    next()
                    next()
                    return@run entry
                }
            }

            return@run Radix.DECIMAL
        }

        val intPart = digits(radix.value)

        if (intPart.isEmpty()) {
            val end = getPreviousSourcePosition()
            return invalid(start..end, radix.apply(true), "数字を含まない数値リテラルは無効です")
        }

        sb.append(intPart)

        if (!isOver()
            && (peek() == KeyChar.DECIMAL_POINT || (peek() == KeyChar.EXPONENTIAL && sender.isMcflow))
            && radix.value == 10
            && peek(1) in KeyChar.NUMBER_CHAR_SEQUENCE.slice(0..<radix.value)
        ) {
            val isExp = peek() == KeyChar.EXPONENTIAL

            sb.append(peek())
            next()
            sb.append(digits(10))

            val end = getPreviousSourcePosition()

            val tokenType = if (isExp) {
                TokenType.FLOAT_WITH_EXPONENT
            }
            else {
                TokenType.FLOAT
            }

            val str = sb.toString()
            try {
                str.toFloat()
            }
            catch (_: NumberFormatException) {
                return invalid(start..end, tokenType, "無効な浮動小数点数です: '$str'")
            }

            return tokenOf(tokenType, str, start, end)
        }

        var end = getPreviousSourcePosition()

        try {
            sb.toString().toInt()
        }
        catch (_: NumberFormatException) {
            val end = getPreviousSourcePosition()
            return invalid(start..end, radix.apply(true), "無効な整数です: '$intPart'")
        }

        if (isOver()) {
            return tokenOf(radix.apply(true), sb.toString(), start, end)
        }

        val suffix = peek()
        var signed = true
        var integerPostfix: Char? = null
        if (sender.isMcflow && suffix == KeyChar.UNSIGNED) {
            signed = false
            end = getCurrentSourcePosition()
            next()
        }
        else if (suffix in KeyChar.INTEGER_POSTFIXES) {
            end = getCurrentSourcePosition()
            next()
            integerPostfix = suffix
        }

        if (sb.startsWith(KeyChar.MINUS) && !signed) {
            end = getCurrentSourcePosition()
            next()
            return invalid(start..end, radix.apply(signed = false), "符号無し整数に負の符号が付いています")
        }

        if (integerPostfix != null) {
            val type = when (integerPostfix) {
                'd' -> TokenType.TIME_D
                's' -> TokenType.TIME_S
                't' -> TokenType.TIME_T
                'l' -> TokenType.LEVEL
                else -> throw IllegalStateException("NEVER HAPPENS")
            }

            if (radix != Radix.DECIMAL) {
                return invalid(start..end, type, "整数接尾辞は10進数に対してのみ有効です")
            }

            return tokenOf(
                type,
                sb.toString(),
                start,
                end
            )
        }

        return tokenOf(
            radix.apply(signed),
            sb.toString(),
            start,
            end
        )
    }*/

    /**
     * 整数部・小数部の先頭の 0 は省略可能。
     *
     * allowLeadingDecimal が false の場合、
     * .5 や -.5 は受け付けない。
     *
     * Radix は廃止し、10進数のみを扱う。
     */
    private fun number(allowLeadingDecimal: Boolean = false): Token {
        val sb = StringBuilder()
        val start = getCurrentSourcePosition()

        val negative = negativeSign()
        if (negative) {
            sb.append(KeyChar.MINUS)
        }

        if (isOver()) {
            val end = getPreviousSourcePosition()
            return invalid(start..end, TokenType.INT, "数字を含まない数値リテラルは無効です")
        }

        // 整数部
        val intPart = digits()
        sb.append(intPart)

        if (intPart.isEmpty()) {
            if (
                !allowLeadingDecimal ||
                isOver() ||
                peek() != KeyChar.DECIMAL_POINT
            ) {
                val end = getPreviousSourcePosition()
                return invalid(start..end, TokenType.INT, "数字を含まない数値リテラルは無効です")
            }
        }

        var isFloat = false
        var isExponent = false

        // 小数部
        if (!isOver() && peek() == KeyChar.DECIMAL_POINT) {
            val nextChar = peek(1)

            // 小数点の直後が数字、または数値の終端なら小数点を受け付ける
            // これによって 1.0 と 1. を同一視
            val canConsumeDecimalPoint =
                nextChar in KeyChar.NUMBER_CHAR_SEQUENCE ||
                    nextChar == KeyChar.EXPONENTIAL ||
                    nextChar == null ||
                    nextChar in KeyChar.WHITESPACE_CHARS ||
                    nextChar in KeyChar.COMMAND_WORD_TERMINATORS

            if (canConsumeDecimalPoint) {
                isFloat = true
                sb.append(KeyChar.DECIMAL_POINT)
                next()

                val fractionPart = digits()
                sb.append(fractionPart)
            }
        }

        // 整数部が省略されている場合、小数部は必須
        if (intPart.isEmpty() && sb.length == 1 + if (negative) 1 else 0) {
            val end = getPreviousSourcePosition()
            return invalid(start..end, TokenType.FLOAT, "数字を含まない数値リテラルは無効です")
        }

        // 指数表記
        if (
            sender.isMcflow &&
            !isOver() &&
            peek() == KeyChar.EXPONENTIAL &&
            (peek(1) == KeyChar.MINUS || peek(1) in KeyChar.NUMBER_CHAR_SEQUENCE)
        ) {
            isExponent = true
            sb.append(KeyChar.EXPONENTIAL)
            next()
            val negative = negativeSign()
            if (negative) {
                sb.append(KeyChar.MINUS)
            }

            if (isOver()) {
                val end = getPreviousSourcePosition()
                return invalid(start..end, TokenType.INT, "指数部に数字を含まない数値リテラルは無効です")
            }

            val exponentDigits = digits()

            if (exponentDigits.isEmpty()) {
                val end = getPreviousSourcePosition()
                return invalid(start..end, TokenType.INT, "指数部に数字を含まない数値リテラルは無効です")
            }

            sb.append(exponentDigits)
        }

        val str = sb.toString()
        var end = getPreviousSourcePosition()

        // 数値としての妥当性検証
        if (isFloat || isExponent) {
            try {
                str.toFloat()
            }
            catch (_: NumberFormatException) {
                return invalid(
                    start..end,
                    if (isExponent) TokenType.FLOAT_WITH_EXPONENT else TokenType.FLOAT,
                    "無効な浮動小数点数です: '$str'"
                )
            }

            return tokenOf(
                if (isExponent) TokenType.FLOAT_WITH_EXPONENT else TokenType.FLOAT,
                str,
                start,
                end
            )
        }

        try {
            str.toInt()
        }
        catch (_: NumberFormatException) {
            return invalid(start..end, TokenType.INT, "無効な整数です: '$str'")
        }

        // 整数接尾辞
        var signed = true
        var integerPostfix: Char? = null

        if (!isOver()) {
            val suffix = peek()

            if (sender.isMcflow && suffix == KeyChar.UNSIGNED) {
                signed = false
                end = getCurrentSourcePosition()
                next()
            }
            else if (suffix in KeyChar.INTEGER_POSTFIXES) {
                integerPostfix = suffix
                end = getCurrentSourcePosition()
                next()
            }
        }

        if (negative && !signed) {
            return invalid(
                start..end,
                TokenType.UINT,
                "符号無し整数に負の符号が付いています"
            )
        }

        if (integerPostfix != null) {
            val type = when (integerPostfix) {
                'd' -> TokenType.TIME_D
                's' -> TokenType.TIME_S
                't' -> TokenType.TIME_T
                'l' -> TokenType.LEVEL
                else -> throw IllegalStateException("NEVER HAPPENS")
            }

            return tokenOf(type, str, start, end)
        }

        return tokenOf(
            if (signed) TokenType.INT else TokenType.UINT,
            str,
            start,
            end
        )
    }

    /**
     * ', ", ` は削除
     */
    private fun string(): Token {
        val sb = StringBuilder()

        val start = getCurrentSourcePosition()

        if (peek() !in KeyChar.QUOTES.keys || (!sender.isMcflow && peek() != KeyChar.DOUBLE_QUOTE)) {
            // NEVER HAPPENS?
            return invalid(start..start, TokenType.DOUBLE_QUOTED, "文字列の初めにはクォートが必要ですが、'${peek()}' が見つかりました")
        }

        val quote = peek()
        next()

        if (isOver()) {
            return invalid(start..start, TokenType.DOUBLE_QUOTED, "文字列の解析に失敗しました: 文字列が $quote で閉じられていません")
        }

        if (peek() == quote) {
            val end = getCurrentSourcePosition()
            next()
            return tokenOf(KeyChar.QUOTES[quote]!!, sb.toString(), start, end)
        }

        var end: SourcePosition

        while (true) {
            if (isOver()) {
                end = getPreviousSourcePosition()
                return invalid(start..end, KeyChar.QUOTES[quote]!!, "文字列の解析に失敗しました: 文字列が $quote で閉じられていません: $sb")
            }

            if (peek() == quote) {
                // クォートだったら解析終了
                // sb.append(peek())

                end = getCurrentSourcePosition()
                next()
                break
            }
            else if (peek() == KeyChar.LINEBREAK) {
                end = getPreviousSourcePosition()
                return invalid(start..end, KeyChar.QUOTES[quote]!!, "文字列の解析に失敗しました: 文字列が $quote で閉じられていません: $sb")
            }
            else if (peek() == KeyChar.ESCAPE) {
                next()
                // エスケープだったら次の文字を今回のループにおける文字とする
                var c = peek()

                // ただし改行お前はダメだ
                if (c == KeyChar.LINEBREAK) {
                    if (sender.isMcflow) {
                        next()
                        continue
                    }

                    end = getPreviousSourcePosition()
                    return invalid(start..end, TokenType.DOUBLE_QUOTED, "文字列の解析に失敗しました: 文字列が $quote で閉じられていません; 文字列内で改行することはできません")
                }

                if (c in KeyChar.CONTROL_CHARS) {
                    c = KeyChar.CONTROL_CHARS[c]!!
                }

                sb.append(c)
                next()
            }
            else {
                // それ以外なら普通に連結
                sb.append(peek())
                next()
            }
        }

        return tokenOf(KeyChar.QUOTES[quote]!!, sb.toString(), start, end)
    }

    private fun skipComment(comments: MutableList<BclComment>): Boolean {
        if (!interpretComments) {
            return false
        }

        if (isOver()) return false

        val start = getCurrentSourcePosition()

        if (sender.isMcflow && testThenAdvance(KeyChar.BLOCK_COMMENT_START_SEQUENCE)) {
            var count = 1
            var start = start
            var end: SourcePosition
            while (true) {
                if (isOver()) {
                    end = getPreviousSourcePosition()
                    if (end.index >= start.index) {
                        comments.add(BclComment.Multiline(start..end))
                    }
                    break
                }
                else if (testThenAdvance(KeyChar.BLOCK_COMMENT_START_SEQUENCE)) {
                    count++
                }
                else if (testThenAdvance(KeyChar.BLOCK_COMMENT_END_SEQUENCE)) {
                    count--
                }
                else if (peek() == KeyChar.LINEBREAK) {
                    end = getPreviousSourcePosition()
                    next()
                    if (end.index >= start.index) comments.add(BclComment.Multiline(start..end))
                    start = getCurrentSourcePosition()
                    continue
                }
                else {
                    next()
                }

                if (count == 0) {
                    end = getPreviousSourcePosition()
                    comments.add(BclComment.Multiline(start..end))
                    break
                }
            }

            return true
        }
        else if (test(KeyChar.COMMENT_COMMAND_PREFIX_SEQUENCE)) {
            return false
        }
        else if (testThenAdvance(KeyChar.LINE_COMMENT_SEQUENCE)) {
            while (!isOver()) {
                if (peek() == KeyChar.LINEBREAK) break
                next()
            }

            val end = getPreviousSourcePosition()
            val sourceSpan = start..end
            comments.add(BclComment.Line(sourceSpan))

            return true
        }

        return false
    }

    private fun word(): Token {
        val sb = StringBuilder()

        val start = getCurrentSourcePosition()

        var current = peek()

        // TODO
        if (current !in KeyChar.SYMBOLS && current !in KeyChar.NUMBER_CHAR_SEQUENCE) {
            sb.append(current)
        }
        else {
            next()
            val end = getPreviousSourcePosition()
            return invalid(start..end, TokenType.WORD, "識別子として無効な文字です: '$current'")
        }

        var end = getCurrentSourcePosition()
        next()

        while (!isOver()) {
            current = peek()

            if (current !in KeyChar.SYMBOLS) {
                sb.append(current)
                end = getCurrentSourcePosition()
                next()
            }
            else break
        }

        return tokenOf(TokenType.WORD, sb.toString(), start, end)
    }

    /*private fun coordinate(marker: Char, type: TokenType): Token {
        val start = getCurrentSourcePosition()

        if (peek() != marker) {
            next()
            val end = getPreviousSourcePosition()
            return invalid(start..end, type, "座標入力は $marker で開始されることが期待されましたが、 ${peek()} が見つかりました")
        }

        next()

        if (isOver()) {
            val end = getPreviousSourcePosition()
            return tokenOf(type, "0", start, end)
        }

        if (peek() == KeyChar.MINUS || peek() in KeyChar.NUMBER_CHAR_SEQUENCE) {
            val numToken = number()

            if (numToken.type == TokenType.UINT || numToken is Token.Invalid) {
                val end = getPreviousSourcePosition()
                return invalid(
                    start..end,
                    type,
                    "位置成分として無効なトークンです: '${numToken.sourceSpan.getStringFromSourceCode(sourceCode)}'"
                )
            }

            val number = numToken.value

            val end = getPreviousSourcePosition()

            return tokenOf(type, number, start, end)
        }
        else {
            return tokenOf(type, KeyChar.ZERO.toString(), start, start)
        }
    }*/

    private fun coordinate(marker: Char, type: TokenType): Token {
        val start = getCurrentSourcePosition()

        if (peek() != marker) {
            val found = peek()
            next()

            val end = getPreviousSourcePosition()

            return invalid(
                start..end,
                type,
                "座標入力は $marker で開始されることが期待されましたが、 $found が見つかりました"
            )
        }

        next()

        // 入力末尾なら 0
        if (isOver()) {
            val end = getPreviousSourcePosition()
            return tokenOf(type, KeyChar.ZERO.toString(), start, end)
        }

        // 数値成分が存在するか確認
        if (
            peek() == KeyChar.MINUS ||
            peek() in KeyChar.NUMBER_CHAR_SEQUENCE ||
            peek() == KeyChar.DECIMAL_POINT
        ) {
            val numToken = number(allowLeadingDecimal = true)

            if (numToken.type == TokenType.UINT || numToken is Token.Invalid) {
                val end = getPreviousSourcePosition()

                return invalid(
                    start..end,
                    type,
                    "位置成分として無効なトークンです: '${numToken.sourceSpan.getStringFromSourceCode(sourceCode)}'"
                )
            }

            return tokenOf(
                type,
                numToken.value,
                start,
                numToken.sourceSpan.end
            )
        }

        // 数値成分が省略されている場合は 0
        return tokenOf(
            type,
            KeyChar.ZERO.toString(),
            start,
            start
        )
    }

    private fun token(previous: Token?, comments: MutableList<BclComment>): Token? {
        var result = skipWhitespace()

        var noSeparator = previous != null
            && previous.type != TokenType.SYMBOL
            && previous.type != TokenType.COORDINATE_COMPONENT_LOCAL
            && previous.type != TokenType.COORDINATE_COMPONENT_RELATIVE
            && previous.type != TokenType.INT // ?
            && !result.foundWhitespace

        while (true) {
            if (result.linebreak != null) {
                return tokenOf(Symbol.NEWLINE, result.linebreak, result.linebreak)
            }

            if (skipComment(comments)) {
                noSeparator = false
                result = skipWhitespace()
                continue
            }

            break
        }

        if (isOver()) {
            return null
        }

        val start = getCurrentSourcePosition()

        if (peek() == KeyChar.DOUBLE_QUOTE || (sender.isMcflow && peek() in KeyChar.QUOTES.keys)) {
            if (noSeparator) {
                next()
                val end = getPreviousSourcePosition()
                return invalid(start..end, TokenType.DOUBLE_QUOTED, "区切りが必要です")
            }

            return string()
        }

        if (
            peek() in KeyChar.NUMBER_CHAR_SEQUENCE ||
            (peek() == KeyChar.MINUS && (peek(1) in KeyChar.NUMBER_CHAR_SEQUENCE || peek(1) == KeyChar.DECIMAL_POINT))
        ) {
            return number(allowLeadingDecimal = peek() == KeyChar.MINUS)
        }
        /*if ((peek() == KeyChar.MINUS && peek(1) in KeyChar.NUMBER_CHAR_SEQUENCE) || peek() in KeyChar.NUMBER_CHAR_SEQUENCE) {
            return number()
        }*/

        if (peek() == KeyChar.COORDINATE_RELATIVE) {
            return coordinate(KeyChar.COORDINATE_RELATIVE, TokenType.COORDINATE_COMPONENT_RELATIVE)
        }

        if (peek() == KeyChar.COORDINATE_LOCAL) {
            return coordinate(KeyChar.COORDINATE_LOCAL, TokenType.COORDINATE_COMPONENT_LOCAL)
        }

        if (testThenAdvance(Symbol.AT.value)) {
            for (symbol in Symbol.entries) {
                if (test(symbol.value)) {
                    return tokenOf(Symbol.AT, start, getPreviousSourcePosition())
                }
            }

            val end = getPreviousSourcePosition()

            if (isOver() || peek() in KeyChar.COMMAND_WORD_TERMINATORS) {
                return tokenOf(TokenType.WORD, Symbol.AT.value, start, end)
            }

            val word = word()
            if (word is Token.Invalid) {
                return invalid(start..word.sourceSpan.end, TokenType.WORD, word.message)
            }

            return tokenOf(TokenType.WORD, "${Symbol.AT.value}${word.value}", start, getPreviousSourcePosition())
        }

        a@for (symbol in Symbol.entries.sortedByDescending { it.value.length }) {
            val start = getCurrentSourcePosition()

            for ((index, char) in symbol.value.withIndex()) {
                if (peek(index) != char) {
                    continue@a
                }
            }

            var end = getCurrentSourcePosition()
            for (i in symbol.value.indices) {
                end = getCurrentSourcePosition()
                next()
            }

            return tokenOf(symbol, start, end)
        }

        if (noSeparator) {
            word()
            val end = getPreviousSourcePosition()
            return invalid(start..end, TokenType.WORD, "トークン $previous の直後には区切りが必要です")
        }

        return word()
    }

    data class BclTokenizationResult(
        val tokens: List<Token>,
        val comments: List<BclComment>
    )

    fun tokenize(): BclTokenizationResult {
        val tokens = mutableListOf<Token>()
        val comments = mutableListOf<BclComment>()

        var previous: Token? = null
        var current: Token

        try {
            while (!isOver()) {
                current = token(previous, comments) ?: break
                tokens.add(current)
                previous = current
            }

            return BclTokenizationResult(tokens, comments)
        }
        catch (error: BclTokenizationException) {
            tokens.add(invalid(error.sourceSpan, TokenType.UNKNOWN, error.description))
            return BclTokenizationResult(tokens, comments)
        }
        finally {
            cursor = 0
            line = 0
            linebreakCursor = 0
        }
    }
}
