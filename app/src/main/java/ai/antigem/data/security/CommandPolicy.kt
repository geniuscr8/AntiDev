package ai.antigem.data.security

import ai.antigem.data.model.Message

class CommandPolicy {
    private val disallowedCommands: Set<String> = setOf(
        "delete", "reboot", "shutdown", "format", "rm", "sudo", "halt", "su"
    )

    fun isCommandAllowed(message: Message): Boolean {
        val lowerCaseText = message.text.lowercase()
        return disallowedCommands.none { lowerCaseText.contains(it) }
    }
}
