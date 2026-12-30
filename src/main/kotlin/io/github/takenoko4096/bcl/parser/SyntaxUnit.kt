package io.github.takenoko4096.bcl.parser

data class SyntaxUnit(
    val type: String,
    val sourceIndexRange: SourceIndexRange,
    val startByte: Int,
    val endByte: Int,
)
