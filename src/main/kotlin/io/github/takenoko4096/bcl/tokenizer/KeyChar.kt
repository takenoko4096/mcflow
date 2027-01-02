package io.github.takenoko4096.bcl.tokenizer

object KeyChar {
    const val SPACE = ' '
    const val TAB = '\t'
    const val CARRIAGE_RETURN = '\r'
    const val LINEBREAK = '\n'

    const val DECIMAL_POINT = '.'
    const val ZERO = '0'
    const val EXPONENTIAL = 'e'

    const val UNSIGNED = 'u'

    const val SINGLE_QUOTE = '\''
    const val DOUBLE_QUOTE = '"'
    const val BACK_QUOTE = '`'
    const val ESCAPE = '\\'
    const val SLASH = '/'
    const val HASH = '#'

    val WHITESPACE_CHARS = setOf(SPACE, TAB, LINEBREAK)
    val QUOTES = mapOf(
        SINGLE_QUOTE to TokenType.SINGLE_QUOTED,
        DOUBLE_QUOTE to TokenType.DOUBLE_QUOTED,
        BACK_QUOTE to TokenType.BACK_QUOTED
    )
    val NUMBER_CHAR_SEQUENCE = setOf('0', '1', '2', '3', '4', '5', '6', '7', '8', '9')

    const val LINE_COMMENT_SEQUENCE = "#"
    const val BLOCK_COMMENT_START_SEQUENCE = "#::"
    const val BLOCK_COMMENT_END_SEQUENCE = "::#"
    const val COMMENT_COMMAND_PREFIX_SEQUENCE = "$HASH$SLASH"

    const val WINDOWS_LINE_SEPARATOR_SEQUENCE = "$CARRIAGE_RETURN$LINEBREAK"
    const val MAC_LINE_SEPARATOR = CARRIAGE_RETURN

    val NUMBER_REGEX = "^-?\\d+(?:\\.\\d+)?$".toRegex()

    val CONTROL_CHARS = mapOf(
        'r' to CARRIAGE_RETURN,
        'n' to LINEBREAK,
        't' to TAB,
        ESCAPE to ESCAPE
    )

    const val COORDINATE_RELATIVE = '~'
    const val COORDINATE_LOCAL = '^'
    const val PLUS = '+'
    const val MINUS = '-'
    const val WILDCARD = '*'
    const val AT = '@'
    const val EXCLAMATION = '!'

    val COMMAND_WORD_TERMINATORS = charArrayOf(
        ' ', '{', '}', '[', ']', ',', '!', ';', '"', '\'', '`', '@', '=', '~', '^', '|', '/', '\\', '+', '#', '$', '<','>', '*', '&', '\r', '\n', '\t'
    )

    const val COLON = ':'

    const val DOT = '.'

    val SYMBOLS = charArrayOf(
        ' ', '{', '}', '[', ']', ',', '!', ';', '"', '\'', '`', '@', '=','~', '^', '|', '/', '#', '$',
        '<','>', '*', '+', '&', '\r', '\n', '\t', '.', ':', '-', '\\'
    )

    val INTEGER_POSTFIXES = charArrayOf('d', 's', 't', 'l')
}
