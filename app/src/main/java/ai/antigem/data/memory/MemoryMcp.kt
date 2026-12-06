package ai.antigem.data.memory

import ai.antigem.domain.model.AgentKind
import org.json.JSONArray
import org.json.JSONObject

/**
 * memory_mcp: lets the model read and edit the user's agent memory (the memories the agents keep, the memory text
 * for a message, and the saved chats) and see or revert the ```antigem-memory blocks the bridge applied.
 * Served by AndroidLocalBridgeServer at /memory.
 */
object MemoryMcp {

    const val INSTRUCTIONS = "Reads and edits the user's agent memory: the memories the agents keep " +
        "(memory_list, memory_search, memory_save, memory_delete), the memory text for a message (memory_context), " +
        "and the saved chats (memory_sync, memory_history_list, memory_history_get, memory_history_save, " +
        "memory_history_delete, memory_history_clear). memory_applied / memory_undo show or revert one " +
        "```antigem-memory block. " +
        "These are the user's own memories: ask before deleting anything you did not create."

    // ---------------- tool list ----------------

    private fun prop(type: String, description: String, enum: List<String>? = null) = JSONObject().apply {
        put("type", type); put("description", description)
        enum?.let { put("enum", JSONArray(it)) }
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

    private val idProp = "id" to prop("string", "Memory id from memory_list or memory_save")
    private val fileProp = "file" to prop("string", "File name of the memory, e.g. notes.md")
    private val textProp = "text" to prop("string", "The memory's text")
    private val descriptionProp = "description" to prop("string", "One line describing the memory")
    private val scopeProp = "scope" to prop("string", "global or project (default global)", listOf("global", "project"))
    private val modeProp = "mode" to prop("string", "always or passive (default passive)", listOf("always", "passive"))
    private val projectProp = "project" to prop("string", "Project folder, when scope=project")
    private val queryProp = "query" to prop("string", "Search text")
    private val searchProjectProp = "project" to prop("string", "Only search this project's memories")
    private val agentProp = "agent" to prop("string", "agy, claude, codex, opencode, dsh or local (default agy)", listOf("agy", "claude", "codex", "opencode", "dsh", "local"))
    private val limitProp = "limit" to prop("integer", "Max memories in the context (default: the app's list limit)")
    private val historyFlagProp = "history" to prop("boolean", "Also include the chat's past messages (default: the app's setting)")
    private val timeoutProp = "timeout_ms" to prop("integer", "How long to wait for the bridge (default: the app's setting)")
    private val chatIdProp = "chat_id" to prop("string", "Chat id from memory_list / memory_sync")
    private val keyProp = "key" to prop("string", "The ```antigem-memory block's key (from memory_applied)")
    private val titleProp = "title" to prop("string", "Chat title (default: the first turn's text)")

    private fun turnArrayProp() = JSONObject().apply {
        put("type", "array")
        put("description", "The chat's turns, each with role (user, assistant or summary), text and at (unix ms)")
        put("items", JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject().apply {
                put("role", prop("string", "user, assistant or summary", listOf("user", "assistant", "summary")))
                put("text", prop("string", "The message text"))
                put("at", prop("integer", "Unix ms of the message (default 0)"))
            })
        })
    }

    fun tools(): JSONArray = JSONArray().apply {
        put(tool("memory_list", "List the memories (id, file, scope, project, mode, description, text, updated, agent) and the folder they are in."))
        put(tool("memory_search", "Search the memories and the saved chats for a text query.", listOf("query"),
            "query" to prop("string", "Search text"), searchProjectProp))
        put(tool("memory_context", "Build the memory text for a message (the memories the agent should keep in mind), by asking the bridge to compute it.",
            listOf("message"), "message" to prop("string", "The typed message"), projectProp, agentProp, limitProp, historyFlagProp, timeoutProp))
        put(tool("memory_save", "Create or update a memory (id from memory_list to update, or blank for a new one).",
            listOf("file", "text"), fileProp, textProp, idProp, scopeProp, projectProp, modeProp, descriptionProp))
        put(tool("memory_delete", "Delete a memory for good.", listOf("id"), idProp))
        put(tool("memory_sync", "Send a chat to the bridge: it applies the new memory blocks (a ```antigem-memory in the replies) and rewrites the chat's history file.",
            listOf("chat_id", "turns"), chatIdProp, "turns" to turnArrayProp(), projectProp, agentProp, titleProp, historyFlagProp))
        put(tool("memory_applied", "Show one ```antigem-memory block: what happened to it (saved/updated/deleted/error).", listOf("key"), keyProp))
        put(tool("memory_undo", "Revert one ```antigem-memory block: undo its last action.", listOf("key"), keyProp))
        put(tool("memory_history_list", "List the saved chats (newest first), with title, agent, project and path."))
        put(tool("memory_history_get", "A saved chat and its full text.", listOf("chat_id"), chatIdProp))
        put(tool("memory_history_save", "Edit a saved chat (its new messages are added).", listOf("chat_id", "text"), chatIdProp, "text" to prop("string", "The chat's new text")))
        put(tool("memory_history_delete", "Remove a saved chat (it is not saved again).", listOf("chat_id"), chatIdProp))
        put(tool("memory_history_clear", "Remove every saved chat. Returns how many."))
    }

    // ---------------- calls ----------------

    suspend fun call(name: String, args: JSONObject): JSONObject = try {
        when (name) {
            "memory_list" -> list(args)
            "memory_search" -> search(args)
            "memory_context" -> context(args)
            "memory_save" -> save(args)
            "memory_delete" -> delete(args)
            "memory_sync" -> sync(args)
            "memory_applied" -> applied(args)
            "memory_undo" -> undo(args)
            "memory_history_list" -> historyList(args)
            "memory_history_get" -> historyGet(args)
            "memory_history_save" -> historySave(args)
            "memory_history_delete" -> historyDelete(args)
            "memory_history_clear" -> historyClear(args)
            else -> error("Unknown tool $name")
        }
    } catch (e: Exception) {
        error("$name failed: ${e.message ?: e.javaClass.simpleName}")
    }

    // ---------------- tools ----------------

    private suspend fun list(args: JSONObject): JSONObject {
        val r = MemoryBridgeClient.list()
        val (root, memories) = r.getOrNull() ?: return error("Could not list the memories: ${r.exceptionOrNull()?.message ?: "unknown error"}")
        return json(JSONObject().apply {
            put("root", root)
            put("memories", JSONArray().apply { memories.forEach { put(memoryJson(it)) } })
        })
    }

    private suspend fun search(args: JSONObject): JSONObject {
        val q = args.optString("query").trim()
        if (q.isBlank()) return error("Pass query.")
        val project = args.optString("project").trim().ifBlank { null }
        val r = MemoryBridgeClient.search(q, project)
        val res = r.getOrNull() ?: return error("Search failed: ${r.exceptionOrNull()?.message ?: "unknown error"}")
        return json(JSONObject().apply {
            put("query", q)
            put("memories", JSONArray().apply { res.memories.forEach { put(memoryJson(it)) } })
            put("history", JSONArray().apply { res.history.forEach { put(historyHitJson(it)) } })
        })
    }

    private suspend fun context(args: JSONObject): JSONObject {
        val message = args.optString("message").trim()
        if (message.isBlank()) return error("Pass message.")
        val project = args.optString("project").trim().ifBlank { null }
        val agent = agentArg(args)
        val limit = if (args.has("limit")) args.optInt("limit") else AgentMemory.listLimit.value
        val history = if (args.has("history")) args.optBoolean("history") else AgentMemory.saveHistory.value
        val timeoutMs = if (args.has("timeout_ms")) args.optLong("timeout_ms") else AgentMemory.waitMs()
        val r = MemoryBridgeClient.context(project, agent, message, limit, history, timeoutMs)
        val memText = r.getOrNull() ?: return error("The bridge did not return a memory text: ${r.exceptionOrNull()?.message ?: "unknown error"}")
        return text(memText)
    }

    private suspend fun save(args: JSONObject): JSONObject {
        val file = args.optString("file").trim()
        if (file.isBlank()) return error("Pass file.")
        val textArg = args.optString("text")
        if (textArg.isBlank()) return error("Pass text.")
        val id = args.optString("id").trim().ifBlank { null }
        val scope = if (args.has("scope")) args.optString("scope").trim().lowercase() else "global"
        if (scope != "global" && scope != "project") return error("scope must be global or project")
        val project = if (scope == "project") {
            val p = args.optString("project").trim()
            if (p.isBlank()) return error("scope=project needs project.")
            p
        } else null
        val mode = if (args.has("mode")) args.optString("mode").trim().lowercase() else "passive"
        if (mode != "always" && mode != "passive") return error("mode must be always or passive")
        val description = if (args.has("description")) args.optString("description") else ""
        val r = MemoryBridgeClient.save(id, file, scope, project, mode, description, textArg)
        val m = r.getOrNull() ?: return error("Could not save the memory: ${r.exceptionOrNull()?.message ?: "unknown error"}")
        return json(memoryJson(m).put("note", "Saved ${m.name}."))
    }

    private suspend fun delete(args: JSONObject): JSONObject {
        val id = args.optString("id").trim()
        if (id.isBlank()) return error("Pass id.")
        val r = MemoryBridgeClient.delete(id)
        if (r.isFailure) return error("Could not delete the memory: ${r.exceptionOrNull()?.message ?: "unknown error"}")
        return text("Deleted ${id}.")
    }

    private suspend fun sync(args: JSONObject): JSONObject {
        val chatId = args.optString("chat_id").trim()
        if (chatId.isBlank()) return error("Pass chat_id.")
        val turnsArr = args.optJSONArray("turns")
        if (turnsArr == null || turnsArr.length() == 0) return error("Pass turns (the chat's messages, each with role, text and at).")
        val turns = ArrayList<MemoryBridgeClient.Turn>()
        for (i in 0 until turnsArr.length()) {
            val t = turnsArr.optJSONObject(i) ?: continue
            val role = t.optString("role").trim().lowercase()
            if (role !in listOf("user", "assistant", "summary")) return error("turn $i: role must be user, assistant or summary")
            turns.add(MemoryBridgeClient.Turn(role = role, text = t.optString("text"), at = t.optLong("at", 0)))
        }
        val project = args.optString("project").trim().ifBlank { null }
        val agent = agentArg(args)
        val title = if (args.has("title")) args.optString("title") else (turns.firstOrNull()?.text?.take(200) ?: "")
        val history = if (args.has("history")) args.optBoolean("history") else AgentMemory.saveHistory.value
        val r = MemoryBridgeClient.sync(project, agent, chatId, title, history, turns)
        val applied = r.getOrNull() ?: return error("Could not sync the chat: ${r.exceptionOrNull()?.message ?: "unknown error"}")
        return json(JSONObject().apply {
            put("chat_id", chatId)
            put("applied", JSONArray().apply { applied.forEach { put(appliedJson(it)) } })
        })
    }

    private suspend fun applied(args: JSONObject): JSONObject {
        val key = args.optString("key").trim()
        if (key.isBlank()) return error("Pass key.")
        val r = MemoryBridgeClient.applied(key)
        val a = r.getOrNull() ?: return error("Could not read the block: ${r.exceptionOrNull()?.message ?: "unknown error"}")
        return json(appliedJson(a))
    }

    private suspend fun undo(args: JSONObject): JSONObject {
        val key = args.optString("key").trim()
        if (key.isBlank()) return error("Pass key.")
        val r = MemoryBridgeClient.undo(key)
        val a = r.getOrNull() ?: return error("Could not undo the block: ${r.exceptionOrNull()?.message ?: "unknown error"}")
        return json(appliedJson(a))
    }

    private suspend fun historyList(args: JSONObject): JSONObject {
        val r = MemoryBridgeClient.historyList()
        val chats = r.getOrNull() ?: return error("Could not list the chats: ${r.exceptionOrNull()?.message ?: "unknown error"}")
        return json(JSONObject().apply {
            put("chats", JSONArray().apply { chats.forEach { put(historyChatJson(it)) } })
        })
    }

    private suspend fun historyGet(args: JSONObject): JSONObject {
        val chatId = args.optString("chat_id").trim()
        if (chatId.isBlank()) return error("Pass chat_id.")
        val r = MemoryBridgeClient.historyGet(chatId)
        val (chat, chatText) = r.getOrNull() ?: return error("Could not get the chat: ${r.exceptionOrNull()?.message ?: "unknown error"}")
        return json(JSONObject().apply {
            put("chat", historyChatJson(chat))
            put("text", chatText)
        })
    }

    private suspend fun historySave(args: JSONObject): JSONObject {
        val chatId = args.optString("chat_id").trim()
        val textArg = if (args.has("text")) args.optString("text") else ""
        if (chatId.isBlank() || textArg.isBlank()) return error("Pass chat_id and text.")
        val r = MemoryBridgeClient.historySave(chatId, textArg)
        val c = r.getOrNull() ?: return error("Could not save the chat: ${r.exceptionOrNull()?.message ?: "unknown error"}")
        return json(historyChatJson(c))
    }

    private suspend fun historyDelete(args: JSONObject): JSONObject {
        val chatId = args.optString("chat_id").trim()
        if (chatId.isBlank()) return error("Pass chat_id.")
        val r = MemoryBridgeClient.deleteHistory(chatId)
        if (r.isFailure) return error("Could not delete the chat: ${r.exceptionOrNull()?.message ?: "unknown error"}")
        return text("Deleted chat $chatId.")
    }

    private suspend fun historyClear(args: JSONObject): JSONObject {
        val r = MemoryBridgeClient.historyClear()
        val n = r.getOrNull() ?: return error("Could not clear the chats: ${r.exceptionOrNull()?.message ?: "unknown error"}")
        return text("Removed $n chat(s).")
    }

    // ---------------- helpers ----------------

    private fun agentArg(args: JSONObject): AgentKind {
        if (!args.has("agent")) return AgentKind.AGY
        val n = args.optString("agent").trim().lowercase()
        return AgentKind.entries.firstOrNull { it.name == n }
            ?: throw IllegalArgumentException("agent must be one of agy, claude, codex, opencode, dsh, local")
    }

    private fun memoryJson(m: MemoryBridgeClient.Memory): JSONObject = JSONObject().apply {
        put("id", m.id)
        put("file", m.file)
        put("scope", m.scope)
        put("project", m.project)
        put("mode", m.mode)
        put("description", m.description)
        put("text", m.text)
        put("updated", m.updated)
        put("agent", m.agent)
        if (m.source.isNotBlank()) put("source", m.source)
        if (m.path.isNotBlank()) put("path", m.path)
    }

    private fun appliedJson(a: MemoryBridgeClient.Applied): JSONObject = JSONObject().apply {
        put("key", a.key)
        put("found", a.found)
        put("action", a.action)
        put("id", a.id)
        put("description", a.description)
        put("error", a.error)
        put("undone", a.undone)
        put("at", a.at)
    }

    private fun historyChatJson(c: MemoryBridgeClient.HistoryChat): JSONObject = JSONObject().apply {
        put("chat_id", c.chatId)
        put("title", c.title)
        put("agent", c.agent)
        put("project", c.project)
        put("file", c.file)
        put("path", c.path)
        put("started", c.started)
        put("updated", c.updated)
        put("edited", c.edited)
        put("size", c.size)
    }

    private fun historyHitJson(h: MemoryBridgeClient.HistoryHit): JSONObject = JSONObject().apply {
        put("chat_id", h.chatId)
        put("title", h.title)
        put("agent", h.agent)
        put("project", h.project)
        put("file", h.file)
        put("path", h.path)
        put("updated", h.updated)
        put("snippet", h.snippet)
        put("score", h.score)
    }

    private fun text(message: String) = JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", message)))
    private fun json(o: JSONObject) = text(o.toString(2))
    private fun error(message: String) = text(message).put("isError", true)
}
