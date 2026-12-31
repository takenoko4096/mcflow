package io.github.takenoko4096.bcl.server

import org.eclipse.lsp4j.launch.LSPLauncher
import java.io.PrintStream
import java.nio.file.Path

typealias TreeSitterNode = io.github.treesitter.jtreesitter.Node

fun main() {
    System.setErr(PrintStream(System.err, true, Charsets.UTF_8))

    // tree-sitter 本体
    val nativePath = NativeLibraryResolver.resolve(System.mapLibraryName("tree-sitter"))
    System.load(nativePath.toString())

    val server = BedrockCommandLanguageServer()

    val launcher = LSPLauncher.createServerLauncher(
        server,
        System.`in`,
        System.out
    )

    val client = launcher.remoteProxy
    server.connect(client)

    launcher.startListening().get()
}

