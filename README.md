<div align="center">

<img src="docs/readme/icon.png" alt="AntiDev app icon" width="160">

# AntiDev

*An AI coding workspace for Android — agents, a real Linux terminal, a code editor, and a browser the agent can control, all in one app. Now with offline installs, safety guards, Telegram remote control and a local model router.*

[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Go](https://img.shields.io/badge/Bridge-Go-00ADD8?style=flat-square&logo=go&logoColor=white)](https://go.dev)
[![License](https://img.shields.io/badge/License-GPLv3-blue?style=flat-square)](LICENSE)
[![Releases](https://img.shields.io/github/v/release/geniuscr8/AntiDev?style=flat-square&label=Download)](https://github.com/geniuscr8/AntiDev/releases)

[Download](https://github.com/geniuscr8/AntiDev/releases) · [AntiDev additions](ANTIDEV.md) · [Upstream AntiGem](https://github.com/antigem/antigem) · [Docs & guides](https://antigem.github.io/docs/) · [User Guide](user_docs/README.md) · [Plugin SDK](extension_docs/README.md)

</div>

> **Fork notice:** AntiDev is a modified fork of **AntiGem**, created by **Santosh Kurmi** — upstream repository: [antigem/antigem](https://github.com/antigem/antigem), © 2026 Santosh Kurmi, licensed under the GNU GPLv3 (see [`NOTICE`](NOTICE) and [`LICENSE`](LICENSE)). All upstream credit and history are preserved; AntiDev adds the features marked below. Maintained at [geniuscr8/AntiDev](https://github.com/geniuscr8/AntiDev).

---

## What is AntiDev?

AntiDev is a modified fork of AntiGem, the Android coding workspace that puts real AI coding agents on your phone: instead of scraping terminal text, it reads each agent's structured output directly and renders live streaming replies, thinking blocks, tool cards, diffs, approvals, multiple-choice questions and token/cost breakdowns as native chat UI.

On top of upstream AntiGem, AntiDev adds:

- **Safety guards** — configurable secret scanning (OFF/WARN/BLOCK with redaction) and a command policy (`ALLOW` / `NEEDS_CONFIRMATION` / `HARD_BLOCK`) enforced in tool approvals, plus a daily request cap (Settings → Data Protection).
- **Usage metering** — on-device record of accepted sends (provider + size, 14-day retention) feeding the daily cap; dual OpenAI/Anthropic provider kinds with free Kilo Gateway and Pollinations presets.
- **Browser Fix-with-AI** — console-error badge in the browser toolbar; one tap sends the page URL + recent console errors to the active chat.
- **Editor accessory row** — quick-insert symbols, Tab and Esc above the code editor.
- **Telegram remote control** — pair a Telegram chat (one-time code), then `/prompt`, `/approve`, `/deny`, `/status` from anywhere; agents can also send summaries via the `telegram_send_message` MCP tool.
- **Memory MCP** — agents can list/search/save/delete memories and chat history through MCP tools.
- **CodeGod Router** — an optional on-device gateway (`127.0.0.1:4000` API + `127.0.0.1:4001` control GUI) with one-tap provider presets in the OpenCode, Claude and Codex screens (see [`codegod-router/`](codegod-router/README.md)).
- **In-app Doc page** — Settings → Doc: how to use the app, feature/function reference, debugging, and update/credit notes, in tabs.
- **Offline APK variants** — Rootfs-bundled and Full-offline builds (below), signed with a dedicated AntiDev keystore.

## Features

### Inherited from AntiGem (upstream)

- **Agents & chat** — Antigravity (`agy`), Claude Code, OpenCode, Codex, DeepSeek Harness (beta) and on-device local models; structured transcripts with approvals, diffs, subagent progress and plan mode.
- **Bring your own models** — official subscriptions or any OpenAI/Anthropic-compatible endpoint, with preset providers and model fetching.
- **Real Linux environment** — Termux packages run at native speed without proot (byte-for-byte relocation, see *How it works*), a full terminal, code editor with syntax highlighting, and Git.
- **Agent-controlled browser** — open/read/click/inspect pages, capture console logs, screenshot and evaluate, all through the Browser MCP.
- **MCP servers, skills & plugins** — built-in and custom MCP tools (files, browser, memory, terminal, Android automation, …), Google plugins/skills, WebView extensions and mini-apps.
- **Jarvis voice assistant, Teams, notes, pets, themes and community languages.**
- **Extras** — Network Interceptor (traffic inspection/replay), Android development & APK analysis (REA), X11 desktop, Termux:API support, Ubuntu chroot on rooted phones, server mode, and Connect-to-PC via the VS Code companion bridge.

### AntiDev additions

Safety guards and daily cap · usage metering · free dual-protocol presets (Kilo, Pollinations, CodeGod Router) · browser Fix-with-AI · editor accessory row · Telegram remote control + MCP · Memory MCP exposure · in-app Doc page · offline APK variants · dedicated AntiDev signing keystore for consistent update signatures.

## How it works

```
┌────────────────────────────── AntiDev app (Kotlin / Jetpack Compose) ──────────────────────────────┐
│  Chat UI (structured transcripts)   Editor   Terminal   Browser   Settings (Doc, Telegram, …)       │
│        │  approvals/questions/diffs      │         │         │            │                          │
│        └────────────── Go bridge (agy_ide_bridge, localhost) ──────────────┘                       │
│                    HTTP + WebSocket MCP endpoints: /browser /memory /telegram /terminal /files …   │
└──────────────────────────────────────────────────────────────────────────────────────────────────┘
        │ structured protocols (stream-json / app-server / HTTP)        │ MCP tools
        ▼                                                              ▼
  Agent CLIs in the Linux env: agy · claude · codex · opencode · dsh    Browser WebView, files, shell
```

- **Agents** run their real CLIs inside the app's Linux environment. The Go bridge spawns and supervises them and translates each agent's native protocol (Claude Code `stream-json`, Codex `app-server`, OpenCode HTTP/SSE, Antigravity CLI) into the chat UI — no terminal scraping. The same bridge serves the phone and the VS Code companion.
- **Linux environment without proot:** Termux packages are built for `/data/data/com.termux`; the release package `ai.antigem` has the same length (10 bytes), so every `com.termux` string inside package files is rewritten byte-for-byte on install (`TermuxRelocation`) — binaries don't move and run at native speed. Later-installed packages are handled by an apt dpkg hook/wrapper. Glibc binaries (Claude Code, OpenCode) run through the bundled glibc loader.
- **First launch** downloads the full rootfs zip (GitHub or Hugging Face mirror, SHA-256 verified), unpacks and relocates it. The **offline variants** bundle that zip (and, for Full, agent binaries fetched at build time by `scripts/fetch_offline_agents.sh`) inside the APK instead — the installer verifies the bundled copy the same way and falls back to downloading if it’s ever missing.
- **Memory:** agents keep memories in files with a scope (`global`/`project`) and mode (`always`/`passive`); the Memory MCP exposes list/search/save/delete/context/history tools to any agent.
- **Safety in the approval path:** outgoing text is scanned by SecretGuard (Block by default; Warn redacts to `[REDACTED:<kind>]`; placeholders like `example`/`sk-test…` are ignored), and shell commands are classified by CommandPolicy before they can run. The daily cap (UsageStore) is checked before provider calls; metering is record-only — chats never silently fail over mid-conversation.
- **Providers & routing:** custom providers are either OpenAI- or Anthropic-kind (chains can't mix kinds). The optional **CodeGod Router** is a local Node gateway: the app talks to `127.0.0.1:4000` like any OpenAI/Anthropic endpoint, while its control GUI (`127.0.0.1:4001`, key-protected) manages provider credentials in a `0600` vault that the router hot-loads into its routing pools.
- **Telegram** polls the Bot API from the app process: `/prompt` goes to the open chat, `/approve`/`/deny` answer pending tool approvals through the same CommandPolicy-checked paths as the UI, and agents can post summaries back via MCP.

## Variants & downloads

| Variant | Asset | First launch | Notes |
|---|---|---|---|
| **Online** (base) | `AntiDev-v<version>.apk` | Downloads rootfs on first run | Smallest APK (~23 MB release) |
| **Offline-Rootfs** | `AntiDev-v<version>-offline.apk` | Rootfs bundled in APK — works offline | ~423 MB; agents/packages on demand |
| **Offline-Full** | `AntiDev-v<version>-full-offline.apk` | Rootfs + agent binaries bundled | ~1.6 GB; first launch fully offline |
| Chroot | `AntiDev-v<version>-chroot.apk` | — | For rooted phones (Ubuntu chroot runtime) |
| x86_64 | `AntiDev-v<version>-x86_64.apk` | — | Emulators / Intel Chromebooks |
| Debug | `antidev-debug-<sha>` CI artifact | — | `ai.antidev` package, installs beside the release app |

For one transition release, `AntiGem-v<version>*.apk` legacy-named copies are published alongside, so installs from before the rename keep updating; new builds look for `AntiDev-v<version><suffix>.apk`. Every variant is signed with the same AntiDev keystore, so updates install over previous AntiDev builds.

## Getting started

1. Install an APK above (debug builds are `ai.antidev` "AntiDev Dev" and install next to the release app).
2. First launch installs the Linux environment (bundled in offline variants).
3. **Settings → Agents**: enable an agent, sign in or add a provider (one-tap presets include Kilo Gateway free, Pollinations free, and the local CodeGod Router).
4. Create/open a project, start a chat, describe the task, approve tools as they come up.
5. Optional: pair Telegram (Settings → Agents → Telegram), install the CodeGod Router GUI (`scripts/install-codegod-router-gui.sh`), and read **Settings → Doc** for the full reference.

## Building from source

Prerequisites: JDK 21, Go (bridge), Android SDK/NDK (the GitHub runners provide them; local machines need `ANDROID_HOME`).

```bash
# Unit tests
./gradlew :app:testDebugUnitTest

# Debug APK (arm64)
./scripts/build_all_apks.sh

# Signed release variants
./scripts/build_all_apks.sh --release                  # online
./scripts/build_all_apks.sh --release --offline=rootfs # rootfs bundled
./scripts/build_all_apks.sh --release --offline=full   # rootfs + agents bundled
./scripts/build_all_apks.sh --release --chroot         # Ubuntu chroot bridge included
./scripts/build_all_apks.sh --release --x86_64         # x86_64
```

Signing: set `ANTIDEV_KEYSTORE_*` environment variables or copy `keystore.properties.template` to `keystore.properties` (gitignored). Generate a keystore outside the repo with `scripts/generate-signing-keystore.sh`; on GitHub Actions the same values come from repository secrets (`ANTIDEV_KEYSTORE_BASE64`, `ANTIDEV_KEYSTORE_PASSWORD`, `ANTIDEV_KEY_PASSWORD` — PKCS12 uses one password for store and key). Without them, builds fall back to upstream behaviour (default debug key / `release.jks`).

The **APK Verify** workflow (`.github/workflows/apk-verify.yml`) runs unit tests + a debug build on every push to `ci/apk-verify` and on manual dispatch; **Build & Publish Release** (`.github/workflows/release.yml`) builds and publishes all variants when `version.json` changes.

Offline builds fetch the pinned rootfs (`scripts/offline-rootfs.json`) and, for Full, agent binaries (`scripts/fetch_offline_agents.sh`) at build time — nothing large is committed.

## Keeping up with upstream

AntiDev is a fork that rebases onto AntiGem frequently. Remotes in a normal clone:

| Remote | Repository | Purpose |
|---|---|---|
| `origin` | `geniuscr8/AntiDev` | this fork (push target) |
| `upstream` | `antigem/antigem` | the real repo (fetch only) |

```bash
scripts/update-from-upstream.sh --dry-run   # report only
scripts/update-from-upstream.sh             # fetch + backup branch + rebase onto upstream/standalone
scripts/update-from-upstream.sh --push --ci # …then push (force-with-lease) and wait for APK Verify
```

The script never touches upstream, saves an `antidev-backup-*` branch before rebasing, and stops with instructions on conflicts (README.md conflicts resolve in AntiDev’s favour so this readme survives). See [`ANTIDEV.md`](ANTIDEV.md) for the full workflow.

## Debugging & support

- **Settings → Doc** (in-app): how-to, features, functions, debugging and update notes, in tabs.
- **Settings → Troubleshoot**: runs built-in environment/server/account checks; copy/share a report (secrets are redacted) when asking for help.
- **Settings → Diagnostics**: live connections/streams/performance (optional floating HUD).
- Browser console errors are counted in the toolbar; **Fix-with-AI** sends them to the chat.
- AntiDev issues: [geniuscr8/AntiDev](https://github.com/geniuscr8/AntiDev/issues) · upstream AntiGem issues/features: [antigem/antigem](https://github.com/antigem/antigem/issues).

## Project structure

```
app/                  Android app (Kotlin/Jetpack Compose): chat, editor, terminal, browser, settings
agy_ide_bridge/       Go bridge: agent CLIs (agy/claude/codex/opencode/dsh), MCP servers, local server
netcap/               Network Interceptor engine (Go, downloaded/bundled per variant)
codegod-router/       CodeGod Router gateway (router.mjs) + control GUI (gui.mjs)
docs/                 Website sources and assets (incl. readme images)
extension_docs/       Plugin SDK documentation
extensions/           Built-in extensions & skills
mini_app_docs/        Mini-apps guide/SDK
scripts/              Build/packaging (build_all_apks.sh), upstream updater, signing, offline fetches
user_docs/            User guide sources
version.json          Stable + beta version pins (single source of truth for releases)
```

## Credits & license

**Original AntiGem created by Santosh Kurmi** — © 2026 Santosh Kurmi, upstream at [github.com/antigem/antigem](https://github.com/antigem/antigem). AntiDev is a derivative work maintained at [geniuscr8/AntiDev](https://github.com/geniuscr8/AntiDev); see [`NOTICE`](NOTICE) for the full attribution statement.

Licensed under the **GNU General Public License v3.0** (or later) — see [`LICENSE`](LICENSE). Third-party components retain their own licenses (see `app/src/main/assets`, `agy_ide_bridge/go.mod`, and `extensions/`).
