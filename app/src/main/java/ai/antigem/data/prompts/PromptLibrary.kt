package ai.antigem.data.prompts

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * A saved prompt: a title for the list, the text itself, free tags and a pin. It is inserted into the text box, never
 * sent by itself, so the user can still change a word or add a file before it goes.
 *
 * The placeholders in [body] (`{{selection}}`, `{{file}}`, `{{project}}`, `{{branch}}`, `{{diff}}`, `{{date}}`) are
 * filled by [PromptLibrary.expand] when a value is known; an unknown one stays visible, in case the user wants to
 * replace it by hand or the agent should see it.
 */
data class SavedPrompt(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val body: String,
    val tags: List<String> = emptyList(),
    val pinned: Boolean = false,
    val uses: Int = 0
) {
    val usable: Boolean get() = title.isNotBlank() && body.isNotBlank()

    fun matches(query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        return title.contains(q, ignoreCase = true) ||
            body.contains(q, ignoreCase = true) ||
            tags.any { it.contains(q, ignoreCase = true) }
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("body", body)
        .put("tags", JSONArray(tags))
        .put("pinned", pinned)
        .put("uses", uses)

    companion object {
        fun fromJson(o: JSONObject): SavedPrompt {
            val tags = o.optJSONArray("tags")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
            } ?: emptyList()
            return SavedPrompt(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                title = o.optString("title"),
                body = o.optString("body"),
                tags = tags,
                pinned = o.optBoolean("pinned"),
                uses = o.optInt("uses")
            )
        }
    }
}

/**
 * The user's prompt library (Settings → Prompts), stored on the phone like the app's other small settings.
 * Pinned prompts come first, then the most used, then the newest.
 */
object PromptLibrary {
    private const val PREFS = "prompt_library"
    private const val KEY_LIST = "list"
    private const val KEY_SEEDED = "seeded"

    private var sp: SharedPreferences? = null

    /** Every saved prompt, in the order the user made them. */
    val prompts = mutableStateListOf<SavedPrompt>()

    /** The placeholders [expand] understands, in the order the editor suggests them. */
    val variables: List<String> = listOf("selection", "file", "project", "branch", "diff", "date")

    fun init(context: Context) {
        if (sp != null) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        sp = prefs
        prompts.clear()
        prompts.addAll(read(prefs.getString(KEY_LIST, null)))
        if (prompts.isEmpty() && !prefs.getBoolean(KEY_SEEDED, false)) {
            prompts.addAll(seeds())
            prefs.edit().putBoolean(KEY_SEEDED, true).apply()
            save()
        }
    }

    fun add(prompt: SavedPrompt): SavedPrompt {
        prompts.add(prompt)
        save()
        return prompt
    }

    fun update(prompt: SavedPrompt) {
        val i = prompts.indexOfFirst { it.id == prompt.id }
        if (i < 0) return
        prompts[i] = prompt
        save()
    }

    fun delete(id: String) {
        prompts.removeAll { it.id == id }
        save()
    }

    fun setPinned(id: String, pinned: Boolean) {
        val i = prompts.indexOfFirst { it.id == id }
        if (i < 0) return
        prompts[i] = prompts[i].copy(pinned = pinned)
        save()
    }

    /** Called when a prompt is inserted: the used ones come first in the picker. */
    fun recordUse(id: String) {
        val i = prompts.indexOfFirst { it.id == id }
        if (i < 0) return
        prompts[i] = prompts[i].copy(uses = prompts[i].uses + 1)
        save()
    }

    /** The list the pickers show: pinned first, then most used, then newest. */
    fun ordered(): List<SavedPrompt> {
        val index = prompts.withIndex().associate { (i, p) -> p.id to i }
        return prompts.sortedWith(
            compareByDescending<SavedPrompt> { it.pinned }
                .thenByDescending { it.uses }
                .thenByDescending { index[it.id] ?: 0 }
        )
    }

    /** Replaces the `{{name}}` placeholders that have a value; the others are left as written. */
    fun expand(body: String, values: Map<String, String>): String =
        Regex("\\{\\{\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*\\}\\}").replace(body) { match ->
            val name = match.groupValues[1]
            values[name]?.takeIf { it.isNotBlank() } ?: match.value
        }

    private fun seeds(): List<SavedPrompt> = listOf(
        SavedPrompt(
            title = "Review the staged changes",
            body = "Review the staged changes in {{project}}. Start with bugs and risks, cite file and line, then " +
                "give the smallest fix for each. End with a verdict: ship it, fix first, or redesign.",
            tags = listOf("review", "git")
        ),
        SavedPrompt(
            title = "Explain this code",
            body = "Explain what this code does, in plain words, then list the inputs, outputs and the failure " +
                "cases it does not handle. Keep it short.\n\n{{selection}}",
            tags = listOf("explain")
        ),
        SavedPrompt(
            title = "Fix the failing test",
            body = "The test below fails. Find the cause, fix the code (not the test, unless the test is wrong) and " +
                "show the diff. Run the test again before saying it is done.\n\n{{selection}}",
            tags = listOf("tests", "debug")
        ),
        SavedPrompt(
            title = "Write the pull request",
            body = "Write a pull request description for the changes on {{branch}} in {{project}}: what changed, " +
                "why, how it was checked, and what is left. Do not claim tests that were not run.",
            tags = listOf("git", "release")
        )
    )

    private fun read(raw: String?): List<SavedPrompt> = try {
        val arr = JSONArray(raw ?: "[]")
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(SavedPrompt::fromJson) }
    } catch (_: Exception) {
        emptyList()
    }

    private fun save() {
        val arr = JSONArray()
        prompts.forEach { arr.put(it.toJson()) }
        sp?.edit()?.putString(KEY_LIST, arr.toString())?.apply()
    }
}
