package io.github.takenoko4096.bcl.parser

data class SyntaxUnit(
    val type: String,
    val sourceRange: SourceRange,
    val startByte: Int,
    val endByte: Int,
)
