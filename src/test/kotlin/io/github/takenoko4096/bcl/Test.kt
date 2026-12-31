package io.github.takenoko4096.bcl

import io.github.takenoko4096.bcl.brigadier.CommandSender
import io.github.takenoko4096.bcl.brigadier.dispatcher.CommandDispatcher
import io.github.takenoko4096.bcl.reader.CommandLineReader
import io.github.takenoko4096.bcl.tokenizer.SourcePosition
import io.github.takenoko4096.bcl.tokenizer.SourceRange
import org.junit.jupiter.api.Test

object Test {
    @Test
    fun test() {
        val dispatcher = CommandDispatcher("root")
        Commands.getAllVanillaCommandBuilders().forEach(dispatcher::register)

        val source = "clone 0 0 0 1 1 1 2 2 2 filtered force 0"
        val sender = CommandSender()
        val reader = CommandLineReader.from(
            source,
            SourceRange(
                SourcePosition.toSourcePosition(source, 0)!!,
                SourcePosition.toSourcePosition(source, source.length)!!
            ),
            sender
        )

        val potentials = dispatcher.parsePotentials(reader, sender)

        potentials.filterNot { it.state.route.isEmpty() }.forEachIndexed { index, potential ->
            println("========== Potential $index ==========")
            println("route:")
            potential.state.route.forEach {
                println("  $it")
            }

            println("arguments:")
            potential.state.arguments.forEach {
                println("  ${it.first.name}: ${it.second}")
            }

            println("state cursor: ${potential.state.reader.cursor}")
            println("furthest cursor: ${potential.furthestState.reader.cursor}")
            println("error cursor: ${potential.errorCursor}")

            println("diagnostics:")
            potential.diagnostics.forEach {
                println("  ${it.message} @${it.sourceSpan}")
            }

            println("======================================")
        }

        println(potentials.maxWith(dispatcher::comparePotentials))
    }
}
