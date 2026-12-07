package ai.antigem.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.BuildConfig

private data class DocEntry(val heading: String, val bullets: List<String>)

private data class DocTab(val title: String, val entries: List<DocEntry>)

/**
 * Settings → Doc: the in-app guide. Everything here is static text (plus a few shortcuts into the
 * relevant settings pages), so the page never needs the network or the linux environment.
 */
@Composable
internal fun DocScreen(
    cardBg: Color,
    cardBorder: BorderStroke,
    onNavigate: (SettingsSection) -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    val tabs = remember { docTabs() }

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollableTabRow(
            selectedTabIndex = tab,
            edgePadding = 8.dp,
            containerColor = Color.Transparent
        ) {
            tabs.forEachIndexed { i, t ->
                Tab(
                    selected = tab == i,
                    onClick = { tab = i },
                    text = { Text(t.title, fontSize = 13.sp, maxLines = 1) }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "doc-header") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = cardBg),
                    border = cardBorder
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Doc",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "AntiDev v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) — how to use the app, what every feature does, and how to debug problems.",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "AntiDev is a modified fork of AntiGem. Original app © Santosh Kurmi (github.com/antigem/antigem), GPLv3.",
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            items(tabs[tab].entries, key = { it.heading }) { entry ->
                DocCard(entry, cardBg, cardBorder)
            }

            if (tabs[tab].title == "Debugging") {
                item(key = "doc-debug-links") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = cardBg),
                        border = cardBorder
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Open the right tool",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row {
                                TextButton(onClick = { onNavigate(SettingsSection.TROUBLESHOOT) }) { Text("Troubleshoot") }
                                TextButton(onClick = { onNavigate(SettingsSection.DIAGNOSTICS) }) { Text("Diagnostics") }
                            }
                            Row {
                                TextButton(onClick = { onNavigate(SettingsSection.ABOUT) }) { Text("About") }
                                TextButton(onClick = { onNavigate(SettingsSection.DATA_PROTECTION) }) { Text("Data Protection") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DocCard(entry: DocEntry, cardBg: Color, cardBorder: BorderStroke) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = cardBorder
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = entry.heading,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            entry.bullets.forEachIndexed { i, bullet ->
                if (i > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                }
                Text(
                    text = "•  $bullet",
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun docTabs(): List<DocTab> = listOf(
    DocTab(
        "Overview",
        listOf(
            DocEntry(
                "What this app is",
                listOf(
                    "AntiGem is an AI coding workspace for Android: coding agents, a real Linux terminal, a code editor, and an agent-controlled browser in one app (package ai.antigem).",
                    "This build is AntiDev, a modified fork. It keeps all upstream AntiGem features and adds the safety, provider, browser/editor and Telegram additions described in the Functions tab.",
                    "Agents run locally on this phone by default; server/PC modes can be configured under Settings → Servers and Settings → Connect to PC."
                )
            ),
            DocEntry(
                "The agents",
                listOf(
                    "Antigravity (agy): Google's CLI inside the app's Linux environment.",
                    "Claude Code: Anthropic's CLI over its stream-json protocol, one process per chat.",
                    "OpenCode: open-source agent with 200+ providers, local models and free models.",
                    "Codex: OpenAI's CLI over its app-server protocol.",
                    "DeepSeek Harness (dsh, beta) and on-device local models are also supported."
                )
            ),
            DocEntry(
                "Credits and license",
                listOf(
                    "Original AntiGem created by Santosh Kurmi — upstream: https://github.com/antigem/antigem (default branch: standalone).",
                    "Licensed under the GNU General Public License v3.0 (see the LICENSE file in the repository).",
                    "AntiDev modifications are maintained at https://github.com/geniuscr8/AntiDev and are also GPLv3; upstream credit is kept in NOTICE and in this page."
                )
            )
        )
    ),
    DocTab(
        "How to use",
        listOf(
            DocEntry(
                "First steps",
                listOf(
                    "1. Open Settings → Agents and enable the agent you want (Antigravity, Claude Code, OpenCode, Codex, DSH or on-device).",
                    "2. Sign in or add a provider/model: each agent page has its account, models and custom OpenAI/Anthropic-compatible endpoints.",
                    "3. Create or open a project/folder, start a chat, describe the task, and approve tool calls when the agent asks.",
                    "4. Watch work happen live: streaming replies, thinking blocks, diffs, command output and token usage appear as native chat cards."
                )
            ),
            DocEntry(
                "Everyday workflow",
                listOf(
                    "Chat is the control centre: ask, answer choice cards, and approve or deny commands and file edits.",
                    "Use the Terminal page to run real Linux commands in the app's environment; the editor accessory row inserts symbols at the cursor.",
                    "Use the Browser to preview what the agent built; if the page logs console errors, the toolbar badge counts them and Fix-with-AI sends them to the chat.",
                    "Use Milestones/checkpoints and Backups before risky changes so you can go back (Settings → Project Checkpoints / Backups).",
                    "Use Agent Memory (Settings → Agents → Agent Memory) to keep facts across chats, globally or per project, always-on or passive."
                )
            ),
            DocEntry(
                "Settings map",
                listOf(
                    "Servers: where agents run — this phone, Ubuntu chroot, or a remote server; also Connect to PC for VS Code agents.",
                    "MCP / Skills & Plugins: built-in and custom MCP servers (browser, memory, Telegram, files and more) plus plugins.",
                    "Commands: the auto-run/approval policy for shell commands; Data Protection: secret guard mode and daily request cap.",
                    "Terminal, Themes, Language, Appearance, Pets and Home Screen control look, feel and shortcuts.",
                    "Diagnostics and Troubleshoot help when something is wrong; About shows version, package and bridge status."
                )
            )
        )
    ),
    DocTab(
        "Features",
        listOf(
            DocEntry(
                "Agents and chat",
                listOf(
                    "Streaming replies with collapsible thinking, to-do lists, coloured diffs with line numbers, tool cards and cost/token breakdowns.",
                    "Tool approvals, multiple-choice question cards, subagent progress and plan mode.",
                    "Bring your own models: official subscriptions or any OpenAI/Anthropic-compatible endpoint, including free Kilo Gateway and Pollinations presets."
                )
            ),
            DocEntry(
                "Workspace tools",
                listOf(
                    "Real Linux terminal (Termux packages rewritten to run natively, no proot), code editor with tabs and syntax highlighting, and Git support.",
                    "Built-in browser the agent can open, read, click and inspect, with console-log capture.",
                    "Android development and APK analysis (REA), X11 desktop apps, and Termux:API commands handled by AntiGem itself or the Termux:API app.",
                    "Network Interceptor for inspecting and replaying app traffic; mini-apps with their own console/screenshot tooling."
                )
            ),
            DocEntry(
                "Assistants and extras",
                listOf(
                    "Jarvis hands-free voice assistant with wake phrase, voice output and task announcements.",
                    "Teams: multiple AI members with notifications and quiet hours.",
                    "On-device local models, Ubuntu chroot on rooted phones, server mode for running on a VPS, and Connect-to-PC via the VS Code extension.",
                    "Themes, community languages, pets, home-screen widgets, notes, STEM/diagram rendering and slash commands."
                )
            )
        )
    ),
    DocTab(
        "Functions",
        listOf(
            DocEntry(
                "Safety guards (added in AntiDev)",
                listOf(
                    "SecretGuard scans outgoing text for API keys/secrets. OFF sends untouched, WARN replaces them with [REDACTED:<kind>], BLOCK (default) stops the send. Placeholder values such as example/test values and environment-variable references are ignored.",
                    "CommandPolicy classifies shell commands as ALLOW, NEEDS_CONFIRMATION (rm -rf, git reset --hard, force-push, sudo) or HARD_BLOCK (curl|sh, git filter-branch, rm -rf /), and the approval UI enforces it.",
                    "Settings → Data Protection controls the guard mode and the daily request cap; the cap is enforced before a provider call is made."
                )
            ),
            DocEntry(
                "Providers, metering and the daily cap",
                listOf(
                    "FallbackRouter knows both provider kinds (openai and anthropic), rejects mixed-kind chains, and provides free defaults: Kilo Gateway and Pollinations for each stack.",
                    "UsageStore meters accepted sends on-device (provider + prompt/reply size, 14-day retention). This is Scope A metering only: chats do not auto-fail-over to another provider mid-chat.",
                    "needs_key lets a preset be used with an empty API key where the endpoint works anonymously; endpoints that require a key say so in the provider page.",
                    "CodeGod Router (local): Settings → CodeGod Router documents the on-device gateway at 127.0.0.1:4000 with its control GUI at 127.0.0.1:4001 (see codegod-router/ and scripts/install-codegod-router-gui.sh in the repo)."
                )
            ),
            DocEntry(
                "Browser and editor helpers",
                listOf(
                    "Browser Fix-with-AI: the toolbar badge counts console ERROR messages; the menu item sends the page URL plus the last 10 errors to the active chat.",
                    "Editor accessory row: quick-insert symbols { } ( ) [ ] ; : < > / quotes at the cursor, Tab for indentation, Esc to hide the keyboard.",
                    "insertAtCursor goes through the editor's input connection, so undo/redo and selection behave normally."
                )
            ),
            DocEntry(
                "Telegram and memory",
                listOf(
                    "Telegram: save a BotFather token under Settings → Agents → Telegram, generate a 10-minute pairing code, then send /start <code> from your chat. Commands: /prompt <text>, /approve, /deny, /status.",
                    "telegram_send_message (Telegram MCP, /telegram endpoint) lets agents send summaries and alerts to the paired chat.",
                    "Memory MCP exposes memory_list/search/save/delete/context/sync/undo and chat-history tools with global/project scope and always/passive mode."
                )
            )
        )
    ),
    DocTab(
        "Debugging",
        listOf(
            DocEntry(
                "Start here",
                listOf(
                    "Settings → Troubleshoot runs the built-in checks (server, bridge, environment, accounts) and can copy or share a report with secrets hidden — send that report when asking for help.",
                    "Settings → Diagnostics shows live connections, active streams and performance; the floating HUD overlays the same numbers while you work.",
                    "Settings → About shows app version, package and whether the IDE bridge version matches the app."
                )
            ),
            DocEntry(
                "Common problems",
                listOf(
                    "Agent will not start: open Servers, confirm the local environment/server is online, then re-run Troubleshoot; restarting the server is offered there.",
                    "Send blocked or redacted: a secret was detected. Remove the credential, or consciously choose WARN/OFF under Data Protection — never paste real keys into docs or issues.",
                    "Command waits for confirmation or is blocked: that is CommandPolicy. ALLOW runs immediately, NEEDS_CONFIRMATION waits for you, HARD_BLOCK never runs by design.",
                    "Daily cap reached: raise or clear the cap under Data Protection; the meter resets at day rollover.",
                    "Provider errors: check the endpoint URL and kind (OpenAI vs Anthropic are not interchangeable), whether the preset needs a key, and the model id.",
                    "Telegram ignores you: pairing is one-time and chat-specific — regenerate the code, send /start <code> from the exact chat, and confirm the bot token is saved."
                )
            ),
            DocEntry(
                "Browser and build debugging",
                listOf(
                    "Console errors in the built-in browser are counted in the toolbar; tap Fix-with-AI to send the URL and recent errors to the chat instead of copying them by hand.",
                    "For mini-apps and web previews, the dev console/screenshot tools iterate faster than manual reloads.",
                    "Building from source needs the Android SDK/NDK and Go for the bridge; the APK Verify workflow (.github/workflows/apk-verify.yml) builds a debug APK and runs unit tests on GitHub Actions."
                )
            )
        )
    ),
    DocTab(
        "Updates & credits",
        listOf(
            DocEntry(
                "Following upstream without losing AntiDev changes",
                listOf(
                    "Remotes: origin = this AntiDev fork (github.com/geniuscr8/AntiDev), upstream = the real repo (github.com/antigem/antigem, default branch standalone).",
                    "Fetch first: git fetch upstream — this never touches your working tree.",
                    "Keep AntiDev-only work on its own branch/commit series made from upstream, and rebase that branch onto upstream/standalone (or cherry-pick the fork commits onto a fresh branch from upstream/standalone). Resolve conflicts deliberately, favouring upstream behaviour unless a fork feature depends on the old code.",
                    "After rebasing, run the unit tests / APK Verify workflow before pushing; use git push --force-with-lease for your own fork branch only, never on upstream.",
                    "Small frequent updates beat one huge rebase: update weekly, and keep fork commits small and single-purpose so conflicts stay tiny."
                )
            ),
            DocEntry(
                "Keeping credit intact",
                listOf(
                    "Original AntiGem © Santosh Kurmi, https://github.com/antigem/antigem — copyright notice in README.md and the GPLv3 LICENSE file.",
                    "AntiDev is a derivative work under GPLv3: keep LICENSE and NOTICE unchanged, keep upstream history (do not squash away authorship), and credit the original author in release notes.",
                    "Third-party components keep their own licenses (see app/src/main/assets and the Go bridge modules)."
                )
            )
        )
    )
)
