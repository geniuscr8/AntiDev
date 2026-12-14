package ai.antigem.data.ai

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** One answer from [Engine]: the text, who produced it and how long the whole chain took. */
data class EngineReply(
    val text: String,
    val providerId: String,
    val model: String,
    val millis: Long
)

/**
 * One-shot text generation for the app's own touches (commit messages, pull request drafts, the Test button in
 * Settings → Engine). It is not a chat: no tools, no history, one answer.
 *
 * The request goes through [FallbackRouter]'s free, keyless OpenAI-compatible chain, so a rate limit on one gateway
 * moves to the next. Nothing is stored: the prompt is not written to the chat history and the reply is only returned
 * to the caller. [UsageStore] meters it like any other request so the daily cap stays honest.
 */
object Engine {
    private const val PREFS = "engine_prefs"
    private const val KEY_FALLBACK = "free_fallback"
    private const val KEY_CONSENT = "draft_consent"

    private var sp: SharedPreferences? = null
    private var usageStore: UsageStore? = null
    private var router: FallbackRouter? = null

    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(75, TimeUnit.SECONDS)
        .callTimeout(90, TimeUnit.SECONDS)
        .build()

    fun init(context: Context) {
        if (sp != null) return
        val app = context.applicationContext
        sp = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        usageStore = UsageStore(app)
        router = FallbackRouter(usageStore)
    }

    /** Whether [generate] may use the free gateways (Settings → Engine). */
    var freeFallbackEnabled: Boolean
        get() = sp?.getBoolean(KEY_FALLBACK, true) ?: true
        set(value) {
            sp?.edit()?.putBoolean(KEY_FALLBACK, value)?.apply()
        }

    /** The user agreed that the staged diff or branch summary is sent to those gateways. Asked once. */
    var draftConsent: Boolean
        get() = sp?.getBoolean(KEY_CONSENT, false) ?: false
        set(value) {
            sp?.edit()?.putBoolean(KEY_CONSENT, value)?.apply()
        }

    /** The ordered chain shown in Settings → Engine. */
    fun chain(): List<FallbackCandidate> = FallbackRouter.FREE_DEFAULTS

    fun isCoolingDown(providerId: String): Boolean = router?.isCoolingDown(providerId) == true

    fun resetCooldowns() {
        router?.reset()
    }

    fun isCapReached(): Boolean = router?.isCapReached() == true

    /**
     * One answer for [user] under [system]. Throws [RetryableProviderException] when every provider failed
     * temporarily, [NonRetryableProviderException] for a refusal or a configuration problem, and
     * [IllegalStateException] when free models are turned off.
     */
    suspend fun generate(
        system: String,
        user: String,
        maxTokens: Int = 500
    ): EngineReply = withTimeout(120_000) {
        val active = router ?: throw IllegalStateException("The engine is not ready yet.")
        if (!freeFallbackEnabled) {
            throw IllegalStateException("Free fallback models are off (Settings → Engine).")
        }
        val started = System.currentTimeMillis()
        val result = active.execute(chain()) { candidate ->
            callOpenAi(candidate, system, user, maxTokens)
        }
        val text = result.value
        usageStore?.record(result.providerId, system.length + user.length, text.length)
        // the last attempt is the one that answered (the router returns as soon as one does)
        val usedModel = result.attempts.lastOrNull()?.model.orEmpty()
        EngineReply(text, result.providerId, usedModel, System.currentTimeMillis() - started)
    }

    private suspend fun callOpenAi(
        candidate: FallbackCandidate,
        system: String,
        user: String,
        maxTokens: Int
    ): String = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("model", candidate.model)
            put("temperature", 0.2)
            put("max_tokens", maxTokens)
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", system))
                put(JSONObject().put("role", "user").put("content", user))
            })
        }
        val request = Request.Builder()
            .url(candidate.baseUrl.trimEnd('/') + "/chat/completions")
            .post(payload.toString().toRequestBody(jsonType))
            .header("Accept", "application/json")
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw failure(response.code, candidate.needsKey, body)
            parseOpenAi(body)
        }
    }

    private fun parseOpenAi(body: String): String {
        val root = runCatching { JSONObject(body) }
            .getOrElse { throw IllegalStateException("The provider sent an answer that is not JSON.") }
        val choices = root.optJSONArray("choices")
            ?: throw IllegalStateException("The provider sent no choices.")
        val first = choices.optJSONObject(0)
            ?: throw IllegalStateException("The provider sent an empty answer.")
        val message = first.optJSONObject("message")
        // a JSON null (the message was all reasoning) is not an answer
        val raw = message?.opt("content").takeUnless { it == null || it == JSONObject.NULL }
            ?: first.opt("text").takeUnless { it == JSONObject.NULL }
        val text = when (raw) {
            is JSONArray -> buildString {
                for (i in 0 until raw.length()) {
                    val part = raw.opt(i)
                    append(
                        when (part) {
                            is JSONObject -> part.optString("text")
                            null -> ""
                            else -> part.toString()
                        }
                    )
                }
            }
            null -> ""
            else -> raw.toString()
        }
        val cleaned = clean(text)
        if (cleaned.isBlank()) throw IllegalStateException("The provider sent an empty answer.")
        return cleaned
    }

    /** Models like to wrap their answer in a fence or quotes; a commit message or a title wants neither. */
    private fun clean(text: String): String {
        var t = text.trim()
        if (t.startsWith("```")) {
            t = t.removePrefix("```")
            t = t.substringAfter('\n', t)
            t = t.removeSuffix("```").trim()
        }
        if (t.length >= 2 && t.first() == t.last() && (t.first() == '"' || t.first() == '\'')) {
            t = t.substring(1, t.length - 1).trim()
        }
        return t
    }

    private fun failure(code: Int, needsKey: Boolean, body: String): Exception {
        val detail = body.trim().take(160).takeIf { it.isNotEmpty() }?.let { ": $it" }.orEmpty()
        val reason = "HTTP $code$detail"
        return when {
            // a keyless gateway answering 401/403 is simply refusing this model: the next one may work
            code == 401 || code == 403 ->
                if (needsKey) NonRetryableProviderException(reason, code) else RetryableProviderException(reason, code)
            code == 408 || code == 429 || code >= 500 -> RetryableProviderException(reason, code)
            else -> NonRetryableProviderException(reason, code)
        }
    }
}
