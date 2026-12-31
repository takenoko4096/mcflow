package io.github.takenoko4096.bcl.brigadier

import io.github.takenoko4096.bcl.brigadier.value.misc.CommandPermissionLevel
import io.github.treesitter.jtreesitter.Language
import io.github.treesitter.jtreesitter.mcflow.TreeSitterMcflow
import io.github.treesitter.jtreesitter.mcfunction.TreeSitterMcfunction

data class CommandSender(
    var permissionLevel: CommandPermissionLevel = CommandPermissionLevel.GAME_DIRECTOR,
    var behaviorUnvanillaReport: BclSeverity? = BclSeverity.ERROR,
    var resourceUnvanillaReport: BclSeverity? = BclSeverity.WARNING,
    var isMcflow: Boolean = false,
    val beta: Boolean = false
) {
    val language: Language
        get() {
            return if (isMcflow) {
                MCFLOW_LANGUAGE
            }
            else {
                MCFUNCTION_LANGUAGE
            }
        }

    companion object {
        val MCFUNCTION_LANGUAGE
            get() = Language(TreeSitterMcfunction.mcfunction())

        val MCFLOW_LANGUAGE
            get() = Language(TreeSitterMcflow.mcflow())
    }
}