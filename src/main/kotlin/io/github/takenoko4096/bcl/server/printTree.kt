package io.github.takenoko4096.bcl.server

import io.github.treesitter.jtreesitter.Node
import java.io.PrintStream

fun Node.println(printStream: PrintStream, indent: String = "") {
    printStream.println(
        "$indent${type}" +
            " [(${range.startPoint.row}, ${range.startPoint.column}), (${range.endPoint.row}, ${range.endPoint.column}])]" +
            (if (isNamed) " (named)" else "") +
            (if (isMissing) " (missing)" else "") +
            (if (isError) " (error)" else "")
    )

    for (child in children) {
        child.println(printStream, "$indent  ")
    }
}
