# AntiDev

AntiDev is a modified fork of **AntiGem** — an AI coding workspace for
Android with Antigravity, Claude Code, OpenCode and Codex agents, a real
Linux terminal, a code editor and an agent-controlled browser.

- **Original author:** Santosh Kurmi
- **Upstream (real) repository:** <https://github.com/antigem/antigem>
  (default branch: `standalone`)
- **This fork:** <https://github.com/geniuscr8/AntiDev>
- **License:** GPLv3 or later — see [`LICENSE`](LICENSE) and [`NOTICE`](NOTICE).
  All upstream credit and history are preserved.

## AntiDev additions

On top of upstream AntiGem, AntiDev adds:

- Safety guards: configurable SecretGuard (OFF/WARN/BLOCK + redaction) and
  CommandPolicy (ALLOW / NEEDS_CONFIRMATION / HARD_BLOCK), with a
  Data Protection settings page.
- Usage metering with an optional daily request cap, plus OpenAI- and
  Anthropic-compatible free provider presets (Kilo Gateway, Pollinations).
- Browser console-error badge with **Fix-with-AI** (sends the page URL and
  recent console errors to the chat).
- Editor accessory row (quick-insert symbols, Tab, Esc) in the IDE.
- Telegram remote control (`/prompt`, `/approve`, `/deny`, `/status`) and a
  `telegram_send_message` MCP tool.
- Memory MCP tools for the existing agent-memory/history system.
- An in-app **Doc** page (Settings → Doc) with Overview, How to use,
  Features, Functions, Debugging and Updates & credits tabs.
- A debug-only `APK Verify` GitHub Actions workflow for compile + unit-test
  verification.

## Following upstream while keeping AntiDev changes

Remotes used by this fork:

| remote     | URL                                        | purpose                          |
|------------|--------------------------------------------|----------------------------------|
| `origin`   | `https://github.com/geniuscr8/AntiDev`     | this fork (push target)          |
| `upstream` | `https://github.com/antigem/antigem`       | the real repo (read/fetch only)  |

One-time setup:

```bash
git remote add upstream https://github.com/antigem/antigem.git
git fetch upstream
```

Regular update (keeps every AntiDev commit, replays them on new upstream):

```bash
git fetch upstream
git checkout main            # AntiDev's branch: upstream + AntiDev commits
git rebase upstream/standalone
# resolve any conflicts intentionally, favouring upstream behaviour (except README.md, where AntiDev's rewrite wins)
# unless an AntiDev feature depends on the older code
./gradlew :app:testDebugUnitTest   # or dispatch the APK Verify workflow
git push --force-with-lease        # rewrites only this fork's history
```

Rules that keep this safe:

- Never commit AntiDev work directly on a pristine copy of upstream; keep
  fork changes as small, single-purpose commits on top of
  `upstream/standalone` so rebases/cherry-picks stay tiny.
- `git fetch upstream` never touches your working tree — only rebase or
  cherry-pick when you are ready, and update frequently (weekly beats one
  huge rebase).
- `--force-with-lease` is only for your own fork branches, never upstream.

### Automated update script

[`scripts/update-from-upstream.sh`](scripts/update-from-upstream.sh) does the
whole flow above in one command:

```bash
scripts/update-from-upstream.sh --dry-run   # report only, change nothing
scripts/update-from-upstream.sh             # fetch + backup branch + rebase
scripts/update-from-upstream.sh --push --ci # rebase, push, and wait for APK Verify
```

It fetches the upstream **stable** line (`antigem/antigem:standalone`, never
beta branches), exits cleanly when upstream has not moved, saves an
`antidev-backup-*` branch before rebasing, auto-resolves a README-only
conflict in favour of upstream, and stops with instructions on any other
conflict. `--tests` additionally runs the unit tests when an Android SDK is
present locally; otherwise use `--ci` (GitHub Actions) to verify.

### Automated sync on GitHub Actions

[`.github/workflows/upstream-sync.yml`](.github/workflows/upstream-sync.yml) runs
the same flow on CI, so upstream fixes arrive without a manual rebase. Every day
at 05:23 UTC (and on demand from **Actions → Upstream Sync**):

1. fetches `antigem/antigem:standalone` (the stable line, never beta branches);
2. exits without touching anything when upstream has not moved;
3. rebases the AntiDev commits onto the new upstream tip, keeping the AntiDev
   `README.md` on a README-only conflict;
4. pushes the result to `sync/upstream-standalone` and builds it with
   **APK Verify** (unit tests + debug APK — nothing is built locally);
5. only when that build is green, force-updates `main` and re-checks that
   nobody else pushed to `main` while the build was running.

If the rebase hits a conflict anywhere else, nothing is pushed and nothing is
built: the run aborts and opens (or comments on) an issue titled *"Upstream sync
needs attention"* with the conflicting files. Resolve them with
`scripts/update-from-upstream.sh`, push, then re-run the workflow.

Manual runs take an `auto_push` input: with it **off**, the verified result is
offered as a pull request instead of updating `main` directly.

## Credits

Original AntiGem © 2026 Santosh Kurmi, GPLv3 — see `README.md` and
`LICENSE`. AntiDev is a derivative work distributed under the same GPLv3
terms; see `NOTICE`.
