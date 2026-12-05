package ai.antigem.data.security

import ai.antigem.data.model.Message
import ai.antigem.data.model.User
import java.util.regex.Pattern

class SecretGuard {
    // TODO: Add more comprehensive secret patterns.
    private val secretsPatterns: List<Pattern> = listOf(
        Pattern.compile("(?i)password=["']?([^"'\s]+)["']?"),
        Pattern.compile("(?i)secret=["']?([^"'\s]+)["']?"),
        Pattern.compile("(?i)apikey=["']?([^"'\s]+)["']?"),
        Pattern.compile("(?i)sk-[a-zA-Z0-9]{48}")
    )

    fun hasSecrets(message: Message): Boolean {
        return secretsPatterns.any { it.matcher(message.text).find() }
    }

    fun hasSecrets(user: User): Boolean {
        return secretsPatterns.any { it.matcher(user.name).find() }
    }
}
