package io.github.takenoko4096.bcl.tokenizer

enum class TokenType {
    INT,

    UINT,

    FLOAT,
    FLOAT_WITH_EXPONENT,

    SINGLE_QUOTED,
    DOUBLE_QUOTED,
    BACK_QUOTED,
    WORD,

    SYMBOL,

    COORDINATE_COMPONENT_RELATIVE,
    COORDINATE_COMPONENT_LOCAL,

    TIME_D,
    TIME_S,
    TIME_T,
    LEVEL,

    UNKNOWN;

    override fun toString(): String {
        return name.lowercase()
    }
}
