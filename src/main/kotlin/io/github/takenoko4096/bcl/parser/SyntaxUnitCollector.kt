package io.github.takenoko4096.bcl.parser

import io.github.treesitter.jtreesitter.Tree

@Deprecated("No longer in use")
class SyntaxUnitCollector(private val sourceCode: String) {
    private typealias TreeSitterNode = io.github.treesitter.jtreesitter.Node

    private fun visit(result: MutableList<SyntaxUnit>, node: TreeSitterNode, changedRanges: List<SourceIndexRange>) {
        val type = node.type

        val isCommandLine = type == "command_line"

        // command_line の内部にある comment_command は
        // 独立した解析単位ではない。
        val isTopLevelCommentCommand = type == "comment_command" && node.parent.orElse(null)?.type != "command_line"

        if (isCommandLine || isTopLevelCommentCommand) {
            val sourceIndexRange = SourceIndexRange.from(sourceCode, node.range)

            if (changedRanges.any { it.touches(sourceIndexRange) }) {
                result.add(SyntaxUnit(
                    type,
                    sourceIndexRange,
                    startByte = node.startByte,
                    endByte = node.endByte
                ))
            }

            // 解析単位の内部は探索しない。
            // 内部 comment_command も command_line に含まれる。
            return
        }

        for (child in node.children) {
            visit(result, child, changedRanges)
        }
    }

    fun collect(tree: Tree, changedRanges: List<SourceIndexRange>): List<SyntaxUnit> {
        if (changedRanges.isEmpty()) return emptyList()

        val result = mutableListOf<SyntaxUnit>()
        visit(result, tree.rootNode, changedRanges)

        return result
            .distinctBy {
                Triple(it.type, it.startByte, it.endByte)
            }
            .sortedBy {
                it.sourceIndexRange.start
            }
    }
}
