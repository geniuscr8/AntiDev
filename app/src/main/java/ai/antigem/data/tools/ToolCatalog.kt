package ai.antigem.data.tools

import ai.antigem.domain.model.AgentKind
import ai.antigem.i18n.L

/**
 * What each agent can do on its own, as the settings page explains it. This is a readable catalogue, not a switch:
 * the real permissions live in each agent's own settings (Claude's permissions, Codex's approval mode, OpenCode's
 * approvals…), and the tools an MCP server adds are listed live from [ai.antigem.domain.model.McpServerState].
 *
 * The wording stays at the level that does not go stale with every CLI release ("run commands", not every flag).
 */
data class BuiltInToolGroup(
    val agent: AgentKind,
    val tools: List<String>
)

object ToolCatalog {
    fun agentName(agent: AgentKind): String = when (agent) {
        AgentKind.AGY -> L.common.antigravity
        AgentKind.CLAUDE -> L.common.claudeCode
        AgentKind.OPENCODE -> "OpenCode"
        AgentKind.CODEX -> L.common.codex
        AgentKind.DSH -> L.common.deepseekHarness
        AgentKind.LOCAL -> L.common.onDevice
    }

    /** Agent by agent, the tools that ship with it. Local models have none: they are chat-only. */
    fun builtIn(): List<BuiltInToolGroup> = listOf(
        BuiltInToolGroup(
            AgentKind.AGY,
            listOf(
                L.tools.screen.agyFiles,
                L.tools.screen.agyCommands,
                L.tools.screen.agyWeb,
                L.tools.screen.agyMcp,
                L.tools.screen.agySkills
            )
        ),
        BuiltInToolGroup(
            AgentKind.CLAUDE,
            listOf(
                L.tools.screen.claudeFiles,
                L.tools.screen.claudeShell,
                L.tools.screen.claudeSearch,
                L.tools.screen.claudeWeb,
                L.tools.screen.claudeSubagents,
                L.tools.screen.claudeMcp
            )
        ),
        BuiltInToolGroup(
            AgentKind.OPENCODE,
            listOf(
                L.tools.screen.opencodeFiles,
                L.tools.screen.opencodeShell,
                L.tools.screen.opencodeSearch,
                L.tools.screen.opencodeWeb,
                L.tools.screen.opencodeSubagents,
                L.tools.screen.opencodeTodos,
                L.tools.screen.opencodeMcp
            )
        ),
        BuiltInToolGroup(
            AgentKind.CODEX,
            listOf(
                L.tools.screen.codexShell,
                L.tools.screen.codexPatch,
                L.tools.screen.codexPlan,
                L.tools.screen.codexMcp
            )
        ),
        BuiltInToolGroup(
            AgentKind.DSH,
            listOf(
                L.tools.screen.dshShell,
                L.tools.screen.dshFiles,
                L.tools.screen.dshMcp
            )
        ),
        BuiltInToolGroup(
            AgentKind.LOCAL,
            listOf(L.tools.screen.localNone)
        )
    )
}
