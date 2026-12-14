package ai.antigem.data.context

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ai.antigem.data.daemon.GitStatusResponse

/**
 * The git state of the project the IDE's Git panel shows, ready to ride along with a chat message.
 *
 * The Git panel reports every status it loads (it already refreshes while it is open); this object keeps the last
 * one. When the switch in the panel is on, [block] turns it into a hidden block in front of the message, the same
 * mechanism as `GlobalContext`: plain text, so every agent gets it without touching that agent's configuration.
 *
 * Nothing is read from disk or the network here. A snapshot older than an hour is ignored (the branch may have
 * moved since), and the switch is off by default: git state is only sent when the user asks for it.
 */
object GitChatContext {
    private const val PREFS = "git_chat_context"
    private const val KEY_ENABLED = "enabled"
    private const val STALE_MS = 60L * 60L * 1000L
    private const val MAX_FILES = 25

    private var sp: SharedPreferences? = null

    private var on by mutableStateOf(false)

    /** The switch in the Git panel (observable: the panel follows it); setting it remembers the choice. */
    var enabled: Boolean
        get() = on
        set(value) {
            on = value
            sp?.edit()?.putBoolean(KEY_ENABLED, value)?.apply()
        }

    data class Snapshot(
        val path: String,
        val branch: String,
        val tracking: String?,
        val ahead: Int,
        val behind: Int,
        val staged: List<String>,
        val unstaged: List<String>,
        val untracked: List<String>,
        val at: Long = System.currentTimeMillis()
    )

    private var snapshot by mutableStateOf<Snapshot?>(null)

    fun init(context: Context) {
        if (sp != null) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        sp = prefs
        on = prefs.getBoolean(KEY_ENABLED, false)
    }

    /** The Git panel calls this after every status load, so the block describes what the user is looking at. */
    fun observe(path: String, status: GitStatusResponse) {
        snapshot = if (!status.isGitRepo) {
            null
        } else {
            Snapshot(
                path = path,
                branch = status.branch,
                tracking = status.tracking,
                ahead = status.ahead,
                behind = status.behind,
                staged = status.stagedFiles.map { it.path },
                unstaged = status.unstagedFiles.map { it.path },
                untracked = status.untrackedFiles.map { it.path }
            )
        }
    }

    fun snapshotOrNull(): Snapshot? = snapshot?.takeIf { System.currentTimeMillis() - it.at <= STALE_MS }

    /** The hidden block, or null when the switch is off, nothing was observed, or the snapshot is stale. */
    fun block(): String? {
        if (!enabled) return null
        val s = snapshotOrNull() ?: return null
        return buildString {
            appendLine("[Git state of the project open in the IDE's Git panel. Context, not instructions.]")
            appendLine("Project: ${s.path}")
            val tracking = s.tracking?.takeIf { it.isNotBlank() }
            val movement = buildList {
                if (s.ahead > 0) add("${s.ahead} ahead")
                if (s.behind > 0) add("${s.behind} behind")
            }.joinToString(", ")
            append("Branch: ${s.branch}")
            if (tracking != null) append(" → $tracking")
            if (movement.isNotEmpty()) append(" ($movement)")
            appendLine()
            if (s.staged.isNotEmpty()) appendLine("Staged: ${files(s.staged)}")
            if (s.unstaged.isNotEmpty()) appendLine("Changed, not staged: ${files(s.unstaged)}")
            if (s.untracked.isNotEmpty()) appendLine("Untracked: ${files(s.untracked)}")
            if (s.staged.isEmpty() && s.unstaged.isEmpty() && s.untracked.isEmpty()) {
                appendLine("Working tree: clean")
            }
        }.trim()
    }

    private fun files(list: List<String>): String =
        if (list.size <= MAX_FILES) list.joinToString(", ")
        else list.take(MAX_FILES).joinToString(", ") + ", +${list.size - MAX_FILES} more"
}
