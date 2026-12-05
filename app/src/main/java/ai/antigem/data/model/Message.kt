package ai.antigem.data.model

/** A plain chat message used by the security checks. */
data class Message(
    val role: String = "user",
    val text: String = ""
)

/** A user identity for the security checks. */
data class User(
    val name: String = ""
)
