package io.github.takenoko4096.bcl

import io.github.takenoko4096.bcl.brigadier.CommandSender
import io.github.takenoko4096.bcl.tokenizer.BclTokenizer
import org.junit.jupiter.api.Test
import java.io.PrintStream

object Test {
    @Test
    fun test() {
        System.setOut(PrintStream(System.out, true, Charsets.UTF_8))
        System.setErr(PrintStream(System.err, true, Charsets.UTF_8))

        val sourceCode = "~."
        val sender = CommandSender(isMcflow = false)

        val tokenizer = BclTokenizer(sourceCode, sender, interpretComments = false)
        val result = tokenizer.tokenize()

        println(result.tokens)
    }
}
