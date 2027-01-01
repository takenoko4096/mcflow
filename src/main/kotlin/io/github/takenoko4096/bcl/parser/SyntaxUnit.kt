package io.github.takenoko4096.bcl.parser

@Deprecated("No longer in use")
data class SyntaxUnit(
    val type: String,
    val sourceIndexRange: SourceIndexRange,
    val startByte: Int,
    val endByte: Int,
)
