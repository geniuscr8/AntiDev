package ai.antigem.data.telegram

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Telegram remote control over the Bot API: the user pairs one chat with a bot token + a one-time
 * pairing code (Settings → Agents → Telegram), after which that chat can send `/prompt <text>`,
 * `/approve` and `/deny` commands and receive task summaries from the Telegram MCP.
 *
 * The bot token lives in app-private preferences (the same storage the app already uses for other
 * device-local keys, e.g. the TTS key) — it never leaves the device except to api.telegram.org.
 * Polling runs for the app's lifetime once a token is saved; remote commands are handed to
 * [onRemotePrompt] / [onRemoteApprove] / [onRemoteDeny], registered by ChatViewModel.
 */
object TelegramManager {

    data class State(
        val configured: Boolean = false,
        val pairedChatId: String? = null,
        val botUsername: String? = null,
        val polling: Boolean = false
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile var onRemotePrompt: ((String) -> Unit)? = null
    @Volatile var onRemoteApprove: (() -> String)? = null
    @Volatile var onRemoteDeny: (() -> String)? = null

    private const val PREFS = "antigem_telegram"
    private const val KEY_TOKEN = "bot_token"
    private const val KEY_CHAT_ID = "paired_chat_id"
    private const val KEY_OFFSET = "update_offset"
    private const val KEY_CODE = "pairing_code"
    private const val KEY_CODE_EXPIRY = "pairing_expiry_ms"
    private const val KEY_BOT_USERNAME = "bot_username"
    private const val PAIRING_VALID_MS = 10 * 60 * 1000L

    @Volatile private var appContext: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollingJob: Job? = null

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()
    private val jsonMedia = "application/json".toMediaType()

    fun init(context: Context) {
        appContext = context.applicationContext
        refreshState()
        startIfConfigured()
    }

    private fun prefs() = appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun token(): String = prefs()?.getString(KEY_TOKEN, null)?.trim().orEmpty()

    fun pairedChatId(): String? = prefs()?.getString(KEY_CHAT_ID, null)?.takeIf { it.isNotBlank() }

    fun tokenHint(): String? = token().takeIf { it.isNotBlank() }?.let { "…" + it.takeLast(4) }

    private fun refreshState() {
        _state.value = State(
            configured = token().isNotBlank(),
            pairedChatId = pairedChatId(),
            botUsername = prefs()?.getString(KEY_BOT_USERNAME, null)?.takeIf { it.isNotBlank() },
            polling = pollingJob?.isActive == true
        )
    }

    fun saveToken(newToken: String) {
        val trimmed = newToken.trim()
        val editor = prefs()?.edit() ?: return
        if (trimmed != token()) editor.putLong(KEY_OFFSET, 0L)
        editor.putString(KEY_TOKEN, trimmed).apply()
        refreshState()
        startIfConfigured()
    }

    fun setBotUsername(username: String) {
        prefs()?.edit()?.putString(KEY_BOT_USERNAME, username.trim())?.apply()
        refreshState()
    }

    fun clearToken() {
        pollingJob?.cancel()
        pollingJob = null
        prefs()?.edit()
            ?.remove(KEY_TOKEN)?.remove(KEY_CHAT_ID)?.remove(KEY_CODE)
            ?.remove(KEY_CODE_EXPIRY)?.remove(KEY_BOT_USERNAME)?.remove(KEY_OFFSET)
            ?.apply()
        refreshState()
    }

    fun unpair() {
        prefs()?.edit()?.remove(KEY_CHAT_ID)?.remove(KEY_CODE)?.remove(KEY_CODE_EXPIRY)?.apply()
        refreshState()
    }

    /** A one-time pairing code (valid 10 minutes): send `/start <code>` to the bot from the chat to pair. */
    fun generatePairingCode(): String {
        val code = (100_000..999_999).random().toString()
        prefs()?.edit()
            ?.putString(KEY_CODE, code)
            ?.putLong(KEY_CODE_EXPIRY, System.currentTimeMillis() + PAIRING_VALID_MS)
            ?.apply()
        return code
    }

    private fun validPairingCode(): String? {
        val p = prefs() ?: return null
        val code = p.getString(KEY_CODE, null)?.takeIf { it.isNotBlank() } ?: return null
        val expiry = p.getLong(KEY_CODE_EXPIRY, 0L)
        return code.takeIf { expiry > System.currentTimeMillis() }
    }

    /**
     * Splits an incoming message into (command, rest): "/prompt@AntiDevBot hello there" becomes
     * "/prompt" to "hello there" (Telegram appends @BotName in groups). Non-commands return
     * "" to the trimmed text, and lookalikes such as "/promptfoo" stay their own command.
     */
    internal fun parseCommand(text: String): Pair<String, String> {
        val trimmed = text.trim()
        if (!trimmed.startsWith("/")) return "" to trimmed
        val splitAt = trimmed.indexOfFirst { it.isWhitespace() }
        val raw = if (splitAt < 0) trimmed else trimmed.substring(0, splitAt)
        val rest = if (splitAt < 0) "" else trimmed.substring(splitAt).trim()
        return raw.substringBefore('@').lowercase() to rest
    }

    // ---------------- Bot API ----------------

    suspend fun testToken(candidate: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val result = callApi(candidate.trim(), "getMe", JSONObject())
            result.optJSONObject("result")?.optString("username")?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("The bot did not return a username")
        }
    }

    suspend fun sendMessage(text: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val chatId = pairedChatId()
                ?: throw IllegalStateException(
                    "Telegram is not paired yet. Open Settings > Agents > Telegram, generate a pairing " +
                        "code, and send /start <code> to the bot from Telegram."
                )
            text.chunked(4000).forEach { part ->
                if (part.isNotEmpty()) {
                    callApi("sendMessage", JSONObject().put("chat_id", chatId).put("text", part))
                }
            }
            Unit
        }
    }

    private fun callApi(method: String, body: JSONObject): JSONObject {
        val current = token()
        require(current.isNotBlank()) { "No Telegram bot token saved" }
        return callApi(current, method, body)
    }

    private fun callApi(botToken: String, method: String, body: JSONObject): JSONObject {
        val request = Request.Builder()
            .url("https://api.telegram.org/bot$botToken/$method")
            .post(body.toString().toRequestBody(jsonMedia))
            .build()
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(raw) }
                .getOrElse { throw IllegalStateException("Telegram returned HTTP ${response.code} without JSON") }
            if (!json.optBoolean("ok")) {
                throw IllegalStateException(
                    json.optString("description").ifBlank { "Telegram HTTP ${response.code}" }
                )
            }
            return json
        }
    }

    // ---------------- polling + remote commands ----------------

    fun startIfConfigured() {
        if (appContext == null || token().isBlank()) return
        if (pollingJob?.isActive == true) {
            refreshState()
            return
        }
        pollingJob = scope.launch { pollLoop() }
        refreshState()
    }

    private suspend fun CoroutineScope.pollLoop() {
        var backoffMs = 1_000L
        while (isActive) {
            val currentToken = token()
            if (currentToken.isBlank()) break
            try {
                val updates = fetchUpdates(currentToken)
                backoffMs = 1_000L
                for (i in 0 until updates.length()) {
                    val update = updates.optJSONObject(i) ?: continue
                    handleUpdate(currentToken, update)
                }
                refreshState()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
            }
        }
    }

    private fun fetchUpdates(botToken: String): JSONArray {
        val offset = prefs()?.getLong(KEY_OFFSET, 0L) ?: 0L
        val body = JSONObject()
            .put("offset", offset)
            .put("timeout", 25)
            .put("allowed_updates", JSONArray().put("message"))
        val result = callApi(botToken, "getUpdates", body)
        return result.optJSONArray("result") ?: JSONArray()
    }

    private suspend fun handleUpdate(botToken: String, update: JSONObject) {
        val updateId = update.optLong("update_id", 0L)
        if (updateId > 0) {
            prefs()?.edit()?.putLong(KEY_OFFSET, updateId + 1)?.apply()
        }
        val message = update.optJSONObject("message") ?: return
        val chatId = message.optJSONObject("chat")?.optString("id")?.takeIf { it.isNotBlank() } ?: return
        val text = message.optString("text").trim()
        if (text.isEmpty()) return

        val (command, rest) = parseCommand(text)
        val paired = pairedChatId()
        if (paired == null) {
            if (command == "/start") {
                val code = rest.split(Regex("\\s+")).firstOrNull { it.isNotBlank() }
                val expected = validPairingCode()
                if (expected != null && code == expected) {
                    prefs()?.edit()
                        ?.putString(KEY_CHAT_ID, chatId)
                        ?.remove(KEY_CODE)?.remove(KEY_CODE_EXPIRY)
                        ?.apply()
                    refreshState()
                    reply(botToken, chatId, "Paired. Commands: /prompt <text>, /approve, /deny, /status.")
                }
            }
            return
        }
        if (chatId != paired) return

        // Callbacks touch chat state: run them on the main dispatcher, not the polling IO thread.
        when (command) {
            "/prompt" -> {
                if (rest.isNotEmpty()) {
                    withContext(Dispatchers.Main) { onRemotePrompt?.invoke(rest) }
                    reply(botToken, chatId, "Sent to AntiDev.")
                }
            }
            "/approve" -> reply(
                botToken, chatId,
                withContext(Dispatchers.Main) { onRemoteApprove?.invoke() }
                    ?: "No AntiDev chat is open to approve in right now."
            )
            "/deny" -> reply(
                botToken, chatId,
                withContext(Dispatchers.Main) { onRemoteDeny?.invoke() }
                    ?: "No AntiDev chat is open to deny in right now."
            )
            "/status" ->
                reply(botToken, chatId, "AntiDev Telegram is paired and listening. Commands: /prompt <text>, /approve, /deny, /status.")
            "/start" ->
                reply(botToken, chatId, "Already paired. Commands: /prompt <text>, /approve, /deny, /status.")
        }
    }

    private fun reply(botToken: String, chatId: String, text: String) {
        runCatching {
            callApi(botToken, "sendMessage", JSONObject().put("chat_id", chatId).put("text", text))
        }
    }
}
