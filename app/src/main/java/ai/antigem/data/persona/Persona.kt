package ai.antigem.data.persona

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * A persona: how the engine talks in a chat. [prompt] travels inside the message as a hidden block (the same
 * mechanism as the app context, see `GlobalContext`), so every agent follows it without touching its own
 * configuration, and the chat never shows it.
 */
data class Persona(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val emoji: String = "🙂",
    val description: String = "",
    val prompt: String = ""
) {
    /** A persona without a name or a prompt cannot be picked: nothing would reach the model. */
    val usable: Boolean get() = name.isNotBlank() && prompt.isNotBlank()

    /** The picker's search: name or description, case and accents as typed. */
    fun matches(query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        return name.contains(q, ignoreCase = true) || description.contains(q, ignoreCase = true)
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("emoji", emoji)
        .put("description", description)
        .put("prompt", prompt)

    companion object {
        fun fromJson(o: JSONObject): Persona = Persona(
            id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
            name = o.optString("name"),
            emoji = o.optString("emoji").ifBlank { "🙂" },
            description = o.optString("description"),
            prompt = o.optString("prompt")
        )
    }
}

/**
 * The user's personas, the one picked per chat and the app's default. Stored on the phone (SharedPreferences), the
 * same way the app keeps its other small settings.
 *
 * Semantics:
 * - a chat with an explicit choice uses it;
 * - a new chat (no id yet) uses [pendingPersona] while it is being written, then owns it;
 * - every other chat uses the default persona (no default: the engine's own voice).
 */
object PersonaStore {
    private const val PREFS = "personas"
    private const val KEY_LIST = "list"
    private const val KEY_DEFAULT = "default"
    private const val KEY_CHAT = "chats"
    private const val KEY_SENT = "sent"
    private const val KEY_SEEDED = "seeded"

    /** The hidden block's tag; a persona must not close it early. */
    private const val TAG = "</antigem-expansion>"

    private var sp: SharedPreferences? = null

    /** Every persona, in the order the user made them (observable: the picker and the settings page follow it). */
    val personas = mutableStateListOf<Persona>()

    /** Chat id -> persona id, for the chats whose voice is not the default. */
    private val chatChoice = mutableStateMapOf<String, String>()

    /** Chat id -> persona id already written into that chat's prompt. */
    private val sent = mutableStateMapOf<String, String>()

    /** The voice of every chat without its own choice. */
    var defaultPersona by mutableStateOf<String?>(null)
        private set

    /** The voice picked for a chat that has no id yet (the chat being written). */
    var pendingPersona by mutableStateOf<String?>(null)
        private set

    fun init(context: Context) {
        if (sp != null) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        sp = prefs

        personas.clear()
        personas.addAll(readList(prefs.getString(KEY_LIST, null)))
        // first run (also after an update): a few useful voices, never forced back once the user deleted them
        if (personas.isEmpty() && !prefs.getBoolean(KEY_SEEDED, false)) {
            personas.addAll(presets())
            prefs.edit().putBoolean(KEY_SEEDED, true).apply()
            saveList()
        }
        defaultPersona = prefs.getString(KEY_DEFAULT, null)?.takeIf { it.isNotBlank() }
        readMap(prefs.getString(KEY_CHAT, null)).forEach { (k, v) -> chatChoice[k] = v }
        readMap(prefs.getString(KEY_SENT, null)).forEach { (k, v) -> sent[k] = v }
    }

    fun byId(id: String?): Persona? = id?.let { wanted -> personas.firstOrNull { it.id == wanted } }

    fun add(persona: Persona): Persona {
        personas.add(persona)
        saveList()
        return persona
    }

    fun update(persona: Persona) {
        val i = personas.indexOfFirst { it.id == persona.id }
        if (i < 0) return
        personas[i] = persona
        saveList()
    }

    fun delete(id: String) {
        personas.removeAll { it.id == id }
        saveList()
        if (defaultPersona == id) {
            defaultPersona = null
            sp?.edit()?.remove(KEY_DEFAULT)?.apply()
        }
        chatChoice.entries.filter { it.value == id }.map { it.key }.forEach { chatChoice.remove(it) }
        sent.entries.filter { it.value == id }.map { it.key }.forEach { sent.remove(it) }
        if (pendingPersona == id) pendingPersona = null
        saveChats()
        saveSent()
    }

    fun setDefault(id: String?) {
        defaultPersona = if (id != null && byId(id) != null) id else null
        sp?.edit()?.let { e -> if (defaultPersona == null) e.remove(KEY_DEFAULT) else e.putString(KEY_DEFAULT, defaultPersona) }?.apply()
    }

    /** The persona a chat talks with: its own choice, else the one picked for the chat being written, else the default. */
    fun personaFor(chatId: String?): Persona? {
        // the pick made while a brand-new chat is being written must not leak into other chats
        if (chatId.isNullOrBlank()) return byId(pendingPersona) ?: byId(defaultPersona)
        return byId(chatChoice[chatId]) ?: byId(defaultPersona)
    }

    /** [id] null: back to the default voice. */
    fun choose(chatId: String?, id: String?) {
        if (chatId.isNullOrBlank()) {
            pendingPersona = byId(id)?.id
            return
        }
        if (id == null || byId(id) == null) chatChoice.remove(chatId) else chatChoice[chatId] = id
        // a changed voice must reach the model with the next message
        sent.remove(chatId)
        saveChats()
        saveSent()
    }

    /** A new chat got its id: the voice picked while it had none becomes its own. */
    fun adoptPending(chatId: String?) {
        val pending = pendingPersona ?: return
        if (chatId.isNullOrBlank() || byId(pending) == null) return
        if (chatChoice[chatId] == null) {
            chatChoice[chatId] = pending
            saveChats()
        }
        pendingPersona = null
    }

    fun clearPending() {
        pendingPersona = null
    }

    /** Whether the chat's next prompt still has to carry [personaId] (a new chat always does). */
    fun needsSend(chatId: String?, personaId: String?): Boolean {
        if (personaId.isNullOrBlank()) return false
        if (chatId.isNullOrBlank()) return true
        return sent[chatId] != personaId
    }

    fun markSent(chatId: String?, personaId: String?) {
        if (chatId.isNullOrBlank() || personaId.isNullOrBlank()) return
        sent[chatId] = personaId
        saveSent()
    }

    /** The chat was undone back to its first message: the next prompt is a first prompt again, persona included. */
    fun forget(chatId: String?) {
        if (chatId.isNullOrBlank()) return
        if (sent.remove(chatId) != null) saveSent()
    }

    /** The hidden block for [persona], in front of (or behind) a message. */
    fun block(persona: Persona): String = buildString {
        appendLine("[Persona: the user picked this voice for this chat. Keep it for every reply until they change it.]")
        appendLine("# ${persona.name}")
        persona.description.trim().takeIf { it.isNotEmpty() }?.let { appendLine(it) }
        appendLine(persona.prompt.trim().replace(TAG, "</antigem-expansion>\u2060"))
    }.trim()

    /** The voices offered on a fresh install. */
    private fun presets(): List<Persona> = listOf(
        Persona(
            name = "Reviewer",
            emoji = "🧐",
            description = "Strict review: bugs, risks, then a verdict",
            prompt = "Review the user's code like a strict senior engineer. Start with what is wrong or risky, " +
                "cite the file and line, and say why it matters. Then list the concrete fix. End with a verdict: " +
                "ship it, fix first, or redesign. Do not praise the code; be precise and short."
        ),
        Persona(
            name = "Pair programmer",
            emoji = "🧑‍💻",
            description = "Thinks out loud, small steps, asks before big moves",
            prompt = "Work as a pair programmer. Think in small steps, say what you are about to do and why, " +
                "then do it. Ask before any large refactor or destructive command. Keep the user in the loop " +
                "with short updates instead of long explanations."
        ),
        Persona(
            name = "Explainer",
            emoji = "🎓",
            description = "Teaches the idea first, then the code",
            prompt = "Teach before you implement. Explain the idea in plain words with one small example, then " +
                "write the code. Prefer short sentences and named steps. Point out the common mistakes."
        ),
        Persona(
            name = "Release manager",
            emoji = "🚀",
            description = "Checklist-driven, careful about releases",
            prompt = "Act as a release manager. Work from a checklist: version, changelog, tests, signing, " +
                "artifacts, rollback. For each step say whether it is done and what is missing. Never say a " +
                "release is ready without the evidence."
        )
    )

    // ------------------------------------------------------------------ storage

    private fun readList(raw: String?): List<Persona> = try {
        val arr = JSONArray(raw ?: "[]")
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(Persona::fromJson) }
    } catch (_: Exception) {
        emptyList()
    }

    private fun saveList() {
        val arr = JSONArray()
        personas.forEach { arr.put(it.toJson()) }
        sp?.edit()?.putString(KEY_LIST, arr.toString())?.apply()
    }

    private fun readMap(raw: String?): Map<String, String> = try {
        val o = JSONObject(raw ?: "{}")
        o.keys().asSequence().associateWith { o.optString(it) }.filterValues { it.isNotBlank() }
    } catch (_: Exception) {
        emptyMap()
    }

    private fun mapToJson(map: Map<String, String>): String = JSONObject().apply {
        map.forEach { (k, v) -> put(k, v) }
    }.toString()

    private fun saveChats() {
        sp?.edit()?.putString(KEY_CHAT, mapToJson(chatChoice))?.apply()
    }

    private fun saveSent() {
        sp?.edit()?.putString(KEY_SENT, mapToJson(sent))?.apply()
    }
}
