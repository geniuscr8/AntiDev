package ai.antigem.data.telegram

import org.json.JSONArray
import org.json.JSONObject

/**
 * telegram_mcp: lets the agent send task summaries and alerts to the user's paired Telegram chat.
 * Served by AndroidLocalBridgeServer at /telegram. The bot token and pairing live in
 * [ai.antigem.data.telegram.TelegramManager] (Settings → Agents → Telegram).
 */
object TelegramMcp {

    const val INSTRUCTIONS = "Sends a message to the user's paired Telegram chat (telegram_send_message): " +
        "use it for task summaries and alerts the user asked to be notified about. It fails with a clear " +
        "message when Telegram is not paired yet; ask the user to pair it in Settings > Agents > Telegram. " +
        "Keep messages short and self-contained; long logs belong in the chat, not Telegram."

    private fun prop(type: String, description: String) = JSONObject().apply {
        put("type", type); put("description", description)
    }

    private fun tool(name: String, description: String, required: List<String> = emptyList(), vararg props: Pair<String, JSONObject>) = JSONObject().apply {
        put("name", name)
        put("description", description)
        put("inputSchema", JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject().apply { props.forEach { (k, v) -> put(k, v) } })
            if (required.isNotEmpty()) put("required", JSONArray(required))
        })
    }

    fun tools(): JSONArray = JSONArray().apply {
        put(tool("telegram_send_message", "Send a text message to the user's paired Telegram chat.", listOf("text"),
            "text" to prop("string", "The message text (long messages are split at 4000 characters)")))
    }

    suspend fun call(name: String, args: JSONObject): JSONObject = try {
        when (name) {
            "telegram_send_message" -> send(args)
            else -> error("Unknown tool $name")
        }
    } catch (e: Exception) {
        error("$name failed: ${e.message ?: e.javaClass.simpleName}")
    }

    private suspend fun send(args: JSONObject): JSONObject {
        val text = args.optString("text").trim()
        if (text.isBlank()) return error("Pass text.")
        val result = TelegramManager.sendMessage(text)
        val failure = result.exceptionOrNull()
        return if (failure == null) textResult("Sent to Telegram.") else error("Could not send: ${failure.message}")
    }

    private fun textResult(message: String) = JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", message)))
    private fun error(message: String) = textResult(message).put("isError", true)
}
