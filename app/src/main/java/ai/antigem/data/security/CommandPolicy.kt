package ai.antigem.data.security

import ai.antigem.data.model.Message

/**
 * Shell command safety policy for tool approvals: classifies a command string before it runs.
 *
 * - [Decision.HARD_BLOCK]: never runs (piping a download into a shell, `git filter-branch`,
 *   force-deleting the filesystem root). Approval UI and bulk-approve must refuse these.
 * - [Decision.NEEDS_CONFIRMATION]: runs only after an explicit per-command confirmation
 *   (`rm -rf`, `sudo`, `git reset --hard`, `git push --force`); bulk-approve skips these.
 * - [Decision.ALLOW]: no policy objection.
 *
 * Matching is token-aware (whole shell words), so ordinary prose that merely contains a blocked
 * substring ("format the document", "search for information") is allowed.
 */
class CommandPolicy {

    enum class Decision { ALLOW, NEEDS_CONFIRMATION, HARD_BLOCK }

    data class Verdict(val decision: Decision, val reason: String? = null)

    fun evaluate(command: String): Verdict {
        val raw = command.trim()
        if (raw.isEmpty()) return Verdict(Decision.ALLOW)
        val lower = raw.lowercase()

        // Piping anything into a shell executes whatever the left side produces.
        if (PIPE_TO_SHELL.containsMatchIn(lower)) {
            return Verdict(Decision.HARD_BLOCK, "Piping a command into a shell executes remote code")
        }

        val tokens = lower.split(TOKEN_SPLIT).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return Verdict(Decision.ALLOW)

        if (hasSequence(tokens, "git", "filter-branch") || hasSequence(tokens, "git", "filter-repo")) {
            return Verdict(Decision.HARD_BLOCK, "git filter-branch/filter-repo rewrites history destructively")
        }

        val rmAt = tokens.indexOf("rm")
        if (rmAt >= 0) {
            var i = rmAt + 1
            var recursive = false
            var force = false
            while (i < tokens.size && tokens[i].startsWith("-")) {
                val flag = tokens[i]
                if (flag == "--recursive") recursive = true
                if (flag == "--force") force = true
                if (!flag.startsWith("--")) {
                    if ('r' in flag) recursive = true
                    if ('f' in flag) force = true
                }
                i++
            }
            if (recursive && force) {
                val targets = tokens.drop(i).filter { !it.startsWith("-") }
                return if (targets.any { it == "/" || it == "/*" }) {
                    Verdict(Decision.HARD_BLOCK, "rm -rf of the filesystem root")
                } else {
                    Verdict(Decision.NEEDS_CONFIRMATION, "rm -rf deletes recursively with force")
                }
            }
        }

        if (hasSequence(tokens, "git", "reset") && "--hard" in tokens) {
            return Verdict(Decision.NEEDS_CONFIRMATION, "git reset --hard discards uncommitted changes")
        }
        if (hasSequence(tokens, "git", "push") &&
            tokens.any { it == "--force" || it == "--force-with-lease" || it == "-f" || it == "--force-if-includes" }
        ) {
            return Verdict(Decision.NEEDS_CONFIRMATION, "git push --force rewrites the remote branch")
        }
        if ("sudo" in tokens) {
            return Verdict(Decision.NEEDS_CONFIRMATION, "sudo runs the command with root privileges")
        }

        return Verdict(Decision.ALLOW)
    }

    /** True only for [Decision.ALLOW] commands (confirmation-required commands are not allowed outright). */
    fun isCommandAllowed(command: String): Boolean = evaluate(command).decision == Decision.ALLOW

    fun isCommandAllowed(message: Message): Boolean = isCommandAllowed(message.text)

    private fun hasSequence(tokens: List<String>, vararg parts: String): Boolean {
        if (parts.isEmpty() || tokens.size < parts.size) return false
        for (start in 0..tokens.size - parts.size) {
            var match = true
            for (offset in parts.indices) {
                if (tokens[start + offset] != parts[offset]) {
                    match = false
                    break
                }
            }
            if (match) return true
        }
        return false
    }

    private companion object {
        val PIPE_TO_SHELL = Regex("\\|\\s*(?:sudo\\s+)?(?:sh|bash|zsh|fish|dash)\\b")
        val TOKEN_SPLIT = Regex("[^a-z0-9_./\\-]+")
    }
}
