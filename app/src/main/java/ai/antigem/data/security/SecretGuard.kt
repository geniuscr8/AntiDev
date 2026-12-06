package ai.antigem.data.security

import android.content.Context
import ai.antigem.data.model.Message
import ai.antigem.data.model.User

/**
 * Outgoing secret guard: scans outgoing text for credential-shaped values before a chat is dispatched.
 *
 * Modes ([Mode], persisted in app-private prefs, default [Mode.BLOCK] — the behaviour this app always had):
 * - [Mode.OFF]: never scan, sends go through untouched.
 * - [Mode.WARN]: the matched secrets are replaced with `[REDACTED:<kind>]` and the redacted text is sent.
 * - [Mode.BLOCK]: a text with a finding is not sent at all (The caller shows the block message).
 *
 * [hasSecrets] stays a raw detection check (mode-independent) for existing callers and tests.
 */
class SecretGuard(private val modeProvider: () -> Mode = { Mode.BLOCK }) {

    enum class Mode { OFF, WARN, BLOCK }

    /** One detected secret: [kind] names the pattern, [start]/[end] span the secret value in the scanned text. */
    data class Finding(val kind: String, val start: Int, val end: Int, val value: String)

    fun mode(): Mode = runCatching { modeProvider() }.getOrDefault(Mode.BLOCK)

    fun scan(text: String): List<Finding> {
        val found = ArrayList<Finding>()
        for (rule in RULES) {
            for (match in rule.pattern.findAll(text)) {
                val group = rule.valueGroup.takeIf { it in match.groups.indices }?.let { match.groups[it] }
                val span = group?.range ?: match.range
                val value = match.groupValues.getOrNull(rule.valueGroup)?.takeIf { it.isNotEmpty() } ?: match.value
                if (isPlaceholder(value, match.value)) continue
                found += Finding(rule.kind, span.first, span.last + 1, value)
            }
        }
        if (found.isEmpty()) return emptyList()
        // Prefer the earliest, longest match when two patterns hit the same secret (e.g. sk-ant- and sk-).
        val ordered = found.sortedWith(compareBy<Finding>({ it.start }, { -(it.end - it.start) }))
        val accepted = ArrayList<Finding>(ordered.size)
        for (finding in ordered) {
            if (accepted.any { finding.start < it.end && it.start < finding.end }) continue
            accepted += finding
        }
        return accepted
    }

    /** [text] with every finding in [findings] replaced by `[REDACTED:<kind>]` (the WARN mode sending form). */
    fun redact(text: String, findings: List<Finding> = scan(text)): String {
        if (findings.isEmpty()) return text
        val out = StringBuilder(text.length)
        var at = 0
        for (finding in findings.sortedBy { it.start }) {
            if (finding.start < at) continue
            out.append(text, at, finding.start)
            out.append("[REDACTED:").append(finding.kind).append(']')
            at = finding.end
        }
        out.append(text, at, text.length)
        return out.toString()
    }

    fun hasSecrets(message: Message): Boolean = scan(message.text).isNotEmpty()

    fun hasSecrets(user: User): Boolean = scan(user.name).isNotEmpty()

    fun hasSecrets(text: String): Boolean = scan(text).isNotEmpty()

    private data class Rule(val kind: String, val pattern: Regex, val valueGroup: Int)

    companion object {
        private const val PREFS = "antigem_secret_guard"
        private const val KEY_MODE = "mode"

        fun loadMode(context: Context): Mode {
            val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_MODE, null)
            return Mode.entries.firstOrNull { it.name == stored } ?: Mode.BLOCK
        }

        fun saveMode(context: Context, mode: Mode) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_MODE, mode.name).apply()
        }

        private val RULES: List<Rule> = listOf(
            Rule("private-key", Regex("-----BEGIN [A-Z ]*PRIVATE KEY-----"), 0),
            Rule("anthropic-key", Regex("sk-ant-[A-Za-z0-9_\\-]{16,}"), 0),
            Rule("openai-key", Regex("sk-(?:proj-|svcacct-)?[A-Za-z0-9_\\-]{16,}"), 0),
            Rule("google-api-key", Regex("AIza[0-9A-Za-z_\\-]{35}"), 0),
            Rule("github-token", Regex("(?:gh[pousr]_[A-Za-z0-9]{16,}|github_pat_[A-Za-z0-9_]{16,})"), 0),
            Rule("aws-access-key", Regex("AKIA[0-9A-Z]{16}"), 0),
            Rule("slack-token", Regex("xox[baprs]-[A-Za-z0-9-]{10,}"), 0),
            Rule("bearer-token", Regex("(?i)\\bBearer\\s+([A-Za-z0-9._=+\\-/]{8,})"), 1),
            Rule(
                "generic-secret",
                Regex("(?i)\\b(password|passwd|pwd|secret(?:\\s+key)?|api[_\\-]?key|apikey|access[_\\-]?token|auth[_\\-]?token)\\b\\s*(?:is\\s+|=|:)\\s*[\"']?([^\\s\"']{4,})"),
                2
            ),
            Rule(
                "generic-secret",
                Regex("(?i)\\b(password|secret|api[_\\-]?key|token)\\b\\s+[\"']([^\\s\"']{4,})[\"']"),
                2
            )
        )

        /** Placeholder-looking values never count as secrets (docs examples, env references, masks, redactions). */
        private fun isPlaceholder(value: String, wholeMatch: String): Boolean {
            val v = value.trim().trim('"', '\'').lowercase()
            if (wholeMatch.lowercase().contains("sk-test")) return true
            if (v.startsWith("[redacted:")) return true
            if (v.startsWith("your_") || v.startsWith("<") || v.startsWith("$")) return true
            if (v.startsWith("sk-test") || v.startsWith("example") || v.startsWith("placeholder")) return true
            if (v in PLACEHOLDER_VALUES) return true
            return v.isNotEmpty() && v.all { it == 'x' || it == '*' || it == '.' }
        }

        private val PLACEHOLDER_VALUES = setOf("test", "example", "dummy", "placeholder", "changeme", "redacted")
    }
}
