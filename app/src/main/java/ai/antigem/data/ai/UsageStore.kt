package ai.antigem.data.ai

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Daily request and character/token usage summary for local budget enforcement. */
data class UsageToday(
    val date: String,
    val requests: Int = 0,
    val promptChars: Int = 0,
    val replyChars: Int = 0,
    val byProvider: Map<String, Int> = emptyMap()
) {
    /** Rough token estimate when endpoints do not return exact token usage. */
    val estimatedTokens: Int get() = (promptChars + replyChars) / 4
}

/**
 * Local, privacy-preserving usage meter with 14-day retention and an optional daily request cap.
 * Nothing is transmitted off-device.
 */
class UsageStore(
    context: Context,
    private val todayProvider: () -> String = {
        SimpleDateFormat(DAY_FORMAT, Locale.US).format(Date())
    }
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var dailyRequestCap: Int
        get() = prefs.getInt(KEY_DAILY_CAP, 0).coerceAtLeast(0)
        set(value) { prefs.edit().putInt(KEY_DAILY_CAP, value.coerceAtLeast(0)).apply() }

    /** Returns true when a daily cap (> 0) is configured and reached for today. */
    fun isCapReached(): Boolean {
        val cap = dailyRequestCap
        return cap > 0 && today().requests >= cap
    }

    fun record(providerId: String, promptChars: Int, replyChars: Int) {
        val date = todayProvider()
        val current = read(date)
        val updated = current.copy(
            requests = current.requests + 1,
            promptChars = current.promptChars + promptChars.coerceAtLeast(0),
            replyChars = current.replyChars + replyChars.coerceAtLeast(0),
            byProvider = current.byProvider.toMutableMap().apply {
                val id = providerId.ifBlank { "unknown" }
                this[id] = (this[id] ?: 0) + 1
            }
        )
        val editor = prefs.edit().putString(dayKey(date), updated.toJson().toString())
        for (old in storedDays().dropLast(RETENTION_DAYS - 1)) {
            editor.remove(dayKey(old))
        }
        editor.apply()
    }

    fun today(): UsageToday = read(todayProvider())

    fun history(): List<UsageToday> = storedDays().map { read(it) }

    fun resetToday() {
        prefs.edit().remove(dayKey(todayProvider())).apply()
    }

    private fun read(date: String): UsageToday {
        val raw = prefs.getString(dayKey(date), null) ?: return UsageToday(date)
        return try {
            val json = JSONObject(raw)
            val providers = json.optJSONObject("byProvider")
            val map = buildMap {
                if (providers != null) {
                    for (key in providers.keys()) put(key, providers.optInt(key))
                }
            }
            UsageToday(
                date = json.optString("date", date),
                requests = json.optInt("requests"),
                promptChars = json.optInt("promptChars"),
                replyChars = json.optInt("replyChars"),
                byProvider = map
            )
        } catch (_: Exception) {
            UsageToday(date)
        }
    }

    private fun storedDays(): List<String> = prefs.all.keys
        .filter { it.startsWith(KEY_PREFIX) }
        .map { it.removePrefix(KEY_PREFIX) }
        .sorted()

    private fun dayKey(date: String) = "$KEY_PREFIX$date"

    private fun UsageToday.toJson(): JSONObject = JSONObject().apply {
        put("date", date)
        put("requests", requests)
        put("promptChars", promptChars)
        put("replyChars", replyChars)
        put("byProvider", JSONObject(byProvider))
    }

    companion object {
        private const val PREFS = "antigem_usage_store"
        private const val KEY_PREFIX = "day_"
        private const val KEY_DAILY_CAP = "daily_request_cap"
        private const val DAY_FORMAT = "yyyy-MM-dd"
        private const val RETENTION_DAYS = 14
    }
}
