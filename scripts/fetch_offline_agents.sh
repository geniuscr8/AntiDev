#!/usr/bin/env bash
# fetch_offline_agents.sh — download current agent binaries for the AntiDev full-offline
# APK (-Poffline=full) and pack them (paths relative to the app home dir) into agents.tar.gz.
# Best-effort per agent: a failed download warns and continues; the build fails only if
# nothing at all could be fetched. Layout mirrors where the bridge installs each agent:
#   .local/share/claude/versions/<version>   (Claude Code native binary, bridge-managed)
#   .local/bin/codex                         (static binary)
#   .opencode/bin/opencode                   (OpenCode glibc build)
#   .local/bin/agy                           (Antigravity CLI, Android arm64 build)
set -uo pipefail

OUT="${1:?usage: fetch_offline_agents.sh <output agents.tar.gz>}"
STAGE="$(mktemp -d)"
trap 'rm -rf "$STAGE"' EXIT
FETCHED=0

warn() { echo "[fetch-offline-agents] WARNING: $*" >&2; }

# --- Claude Code (downloads.claude.ai) ---
fetch_claude() {
    local ver manifest sum
    ver="$(curl -fsSL https://downloads.claude.ai/claude-code-releases/latest | tr -d ' \n\r')"
    [ -n "$ver" ] || return 1
    manifest="$(curl -fsSL "https://downloads.claude.ai/claude-code-releases/$ver/manifest.json")" || return 1
    sum="$(printf '%s' "$manifest" | python3 -c 'import json,sys; print(json.load(sys.stdin)["platforms"]["linux-arm64"]["checksum"])')" || return 1
    mkdir -p "$STAGE/.local/share/claude/versions"
    curl -fsSL -o "$STAGE/.local/share/claude/versions/$ver" \
        "https://downloads.claude.ai/claude-code-releases/$ver/linux-arm64/claude" || return 1
    [ "$(sha256sum "$STAGE/.local/share/claude/versions/$ver" | cut -d' ' -f1)" = "$sum" ] || return 1
    chmod +x "$STAGE/.local/share/claude/versions/$ver"
    echo "claude-code $ver OK"
}

# --- Codex (static musl binary from GitHub releases) ---
fetch_codex() {
    local url
    url="$(curl -fsSL https://api.github.com/repos/openai/codex/releases/latest \
        | python3 -c 'import json,sys; d=json.load(sys.stdin); print(next(a["browser_download_url"] for a in d["assets"] if a["name"].startswith("codex-aarch64-unknown-linux-musl") and a["name"].endswith(".tar.gz")))')" || return 1
    curl -fsSL -o "$STAGE/codex.tar.gz" "$url" || return 1
    mkdir -p "$STAGE/.local/bin"
    tar -xzf "$STAGE/codex.tar.gz" -C "$STAGE/.local/bin" --strip-components=0 \
        $(tar -tzf "$STAGE/codex.tar.gz" | grep -E '(^|/)codex$' | head -1) || return 1
    # the tarball may nest the binary in a folder: flatten to .local/bin/codex
    if [ ! -f "$STAGE/.local/bin/codex" ]; then
        find "$STAGE/.local/bin" -name codex -type f -exec mv {} "$STAGE/.local/bin/codex" \;
    fi
    chmod +x "$STAGE/.local/bin/codex"
    echo "codex OK"
}

# --- OpenCode (official glibc build from GitHub releases) ---
fetch_opencode() {
    mkdir -p "$STAGE/.opencode/bin"
    curl -fsSL -o "$STAGE/opencode.tar.gz" \
        "https://github.com/sst/opencode/releases/latest/download/opencode-linux-arm64.tar.gz" || return 1
    tar -xzf "$STAGE/opencode.tar.gz" -C "$STAGE/.opencode/bin" \
        $(tar -tzf "$STAGE/opencode.tar.gz" | grep -E '(^|/)opencode$' | head -1) || return 1
    if [ ! -f "$STAGE/.opencode/bin/opencode" ]; then
        find "$STAGE/.opencode/bin" -name opencode -type f -exec mv {} "$STAGE/.opencode/bin/opencode" \;
    fi
    chmod +x "$STAGE/.opencode/bin/opencode"
    [ "$(stat -c%s "$STAGE/.opencode/bin/opencode")" -gt 1000000 ] || return 1
    echo "opencode OK"
}

# --- Antigravity CLI (Android arm64 build from Google's release server) ---
fetch_agy() {
    local base="https://antigravity-cli-auto-updater-974169037036.us-central1.run.app"
    local manifest url sha
    manifest="$(curl -fsSL "$base/manifests/android_arm64.json")" || return 1
    url="$(printf '%s' "$manifest" | python3 -c 'import json,sys; print(json.load(sys.stdin)["url"])')" || return 1
    sha="$(printf '%s' "$manifest" | python3 -c 'import json,sys; print(json.load(sys.stdin)["sha512"])')" || return 1
    curl -fsSL -o "$STAGE/agy.tar.gz" "$url" || return 1
    [ "$(sha512sum "$STAGE/agy.tar.gz" | cut -d' ' -f1)" = "$sha" ] || return 1
    mkdir -p "$STAGE/.local/bin"
    tar -xzf "$STAGE/agy.tar.gz" -C "$STAGE/.local/bin" antigravity || return 1
    mv "$STAGE/.local/bin/antigravity" "$STAGE/.local/bin/agy"
    chmod +x "$STAGE/.local/bin/agy"
    echo "agy OK"
}

for agent in claude codex opencode agy; do
    echo "[fetch-offline-agents] fetching $agent…"
    if "fetch_$agent"; then FETCHED=$((FETCHED + 1)); else warn "$agent fetch failed (continuing without it)"; fi
done

rm -f "$STAGE"/*.tar.gz
if [ "$FETCHED" -eq 0 ]; then
    echo "[fetch-offline-agents] ERROR: no agents could be fetched" >&2
    exit 1
fi
tar -czf "$OUT" -C "$STAGE" .
echo "[fetch-offline-agents] packed $FETCHED agent(s) into $OUT ($(stat -c%s "$OUT") bytes)"
find "$STAGE" -type f -printf '%p %s bytes\n' | sort
