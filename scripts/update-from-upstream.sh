#!/usr/bin/env bash
# update-from-upstream.sh — pull new upstream *stable* updates and rebase AntiDev onto them.
#
# Upstream (the real repo): https://github.com/antigem/antigem  (default branch: standalone)
# This fork (AntiDev):      https://github.com/geniuscr8/AntiDev (branch: main)
#
# What it does, in order:
#   1. verifies a clean working tree and the `upstream` remote (adds it if missing)
#   2. fetches upstream/standalone (the stable line — beta branches/tags are never used)
#   3. if upstream has not moved since your last rebase, exits with "already up to date"
#   4. creates a local backup branch (antidev-backup-YYYYMMDD-HHMMSS) before touching anything
#   5. rebases AntiDev's main onto upstream/standalone, replaying every AntiDev commit
#      (a README.md-only conflict is auto-resolved in favour of AntiDev — the rewritten
#       AntiDev README wins over upstream's, which is purely cosmetic divergence)
#   6. optionally runs unit tests, pushes with --force-with-lease, and dispatches/waits
#      for the APK Verify workflow on AntiDev
#
# Usage:
#   scripts/update-from-upstream.sh [--dry-run] [--push] [--ci] [--tests]
#
#   (default)        fetch + rebase only; nothing is pushed
#   --dry-run        fetch and report what would happen, change nothing
#   --tests          run ./gradlew :app:testDebugUnitTest when an Android SDK is present
#                    (skipped with a warning otherwise — use --ci on GitHub Actions instead)
#   --push           after a successful rebase, git push --force-with-lease origin main
#   --ci             after pushing, dispatch APK Verify on AntiDev and wait for the result
#                    (implies --push)
#
# If the rebase stops on a conflict other than README.md, the script stops, leaves the
# rebase in progress, and prints the files to resolve. Finish manually with:
#   git add <files> && GIT_EDITOR=true git rebase --continue
# or roll everything back with:  git rebase --abort
# Your pre-rebase state is always recoverable from the antidev-backup-* branch.

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

UPSTREAM_REMOTE="${UPSTREAM_REMOTE:-upstream}"
UPSTREAM_URL="https://github.com/antigem/antigem.git"
UPSTREAM_BRANCH="standalone"
TARGET_BRANCH="${TARGET_BRANCH:-main}"
ORIGIN_REMOTE="${ORIGIN_REMOTE:-origin}"
ANTIDEV_REPO="geniuscr8/AntiDev"

DRY_RUN=0
DO_PUSH=0
DO_CI=0
RUN_TESTS=0

usage() {
    sed -n '2,40p' "$0" | sed 's/^# \{0,1\}//'
}

while [ $# -gt 0 ]; do
    case "$1" in
        --dry-run) DRY_RUN=1 ;;
        --push) DO_PUSH=1 ;;
        --ci) DO_CI=1; DO_PUSH=1 ;;
        --tests) RUN_TESTS=1 ;;
        -h|--help) usage; exit 0 ;;
        *) echo "unknown option: $1" >&2; usage >&2; exit 2 ;;
    esac
    shift
done

log() { printf '[update] %s\n' "$*"; }
die() { printf '[update] ERROR: %s\n' "$*" >&2; exit 1; }

version_of() {
    # "2.0.7 (159)" from version.json, best-effort
    if command -v python3 >/dev/null 2>&1; then
        python3 -c 'import json; d=json.load(open("version.json")); print(d.get("version_name","?"), d.get("version_code","?"))' 2>/dev/null \
            || grep -m1 '"version_name"' version.json || echo "unknown"
    else
        grep -m1 '"version_name"' version.json || echo "unknown"
    fi
}

# --- preconditions -----------------------------------------------------------
[ -d .git ] || die "not a git repository root: $REPO_ROOT"
[ -f version.json ] || die "version.json not found — run this from the AntiDev/AntiGem repo"

if ! git remote get-url "$UPSTREAM_REMOTE" >/dev/null 2>&1; then
    log "adding remote $UPSTREAM_REMOTE -> $UPSTREAM_URL"
    git remote add "$UPSTREAM_REMOTE" "$UPSTREAM_URL"
fi

if [ -n "$(git status --porcelain)" ]; then
    die "working tree is dirty — commit or stash your changes first, then re-run"
fi

# Rebase needs a committer identity; set a repo-local one only if none exists.
if ! git config user.email >/dev/null 2>&1; then
    git config user.name "geniuscr8"
    git config user.email "geniuscr8@users.noreply.github.com"
    log "set repo-local git identity (geniuscr8) — none was configured"
fi

CURRENT_BRANCH="$(git branch --show-current)"
if [ "$CURRENT_BRANCH" != "$TARGET_BRANCH" ]; then
    log "switching to $TARGET_BRANCH (from ${CURRENT_BRANCH:-detached HEAD})"
    git checkout "$TARGET_BRANCH"
fi

# --- fetch upstream stable ---------------------------------------------------
log "fetching $UPSTREAM_REMOTE/$UPSTREAM_BRANCH (upstream stable line)…"
git fetch "$UPSTREAM_REMOTE" "$UPSTREAM_BRANCH"

UPSTREAM_SHA="$(git rev-parse "$UPSTREAM_REMOTE/$UPSTREAM_BRANCH")"
LOCAL_SHA="$(git rev-parse HEAD)"
BASE_SHA="$(git merge-base HEAD "$UPSTREAM_REMOTE/$UPSTREAM_BRANCH")"
NEW_COUNT="$(git rev-list --count "HEAD..$UPSTREAM_REMOTE/$UPSTREAM_BRANCH")"
FORK_COUNT="$(git rev-list --count "$UPSTREAM_REMOTE/$UPSTREAM_BRANCH..HEAD")"

log "upstream/$UPSTREAM_BRANCH : ${UPSTREAM_SHA:0:12}  ($(version_of))"
log "local $TARGET_BRANCH      : ${LOCAL_SHA:0:12}"
log "merge-base                : ${BASE_SHA:0:12}"
log "new upstream commits      : $NEW_COUNT"
log "AntiDev commits preserved : $FORK_COUNT"

if [ "$NEW_COUNT" -eq 0 ]; then
    case "$(version_of)" in
        *beta*) log "WARNING: HEAD version looks like a beta build — upstream/standalone should be the stable line" ;;
    esac
    if [ "$DO_PUSH" -eq 0 ] && [ "$DO_CI" -eq 0 ]; then
        log "already up to date with upstream — nothing to do"
        exit 0
    fi
    log "already up to date with upstream — continuing to push/verify current HEAD as requested"
fi

if [ "$DRY_RUN" -eq 1 ]; then
    log "dry-run: would create a backup branch, rebase $TARGET_BRANCH onto $UPSTREAM_REMOTE/$UPSTREAM_BRANCH"
    [ "$DO_PUSH" -eq 1 ] && log "dry-run: would then push --force-with-lease to $ORIGIN_REMOTE/$TARGET_BRANCH"
    [ "$DO_CI" -eq 1 ] && log "dry-run: would then dispatch APK Verify on $ANTIDEV_REPO and wait"
    exit 0
fi

# --- backup + rebase (only when upstream actually moved) -----------------------
if [ "$NEW_COUNT" -gt 0 ]; then
BACKUP_BRANCH="antidev-backup-$(date +%Y%m%d-%H%M%S)"
git branch "$BACKUP_BRANCH" HEAD
log "backup branch created: $BACKUP_BRANCH (recover with: git checkout $BACKUP_BRANCH)"

log "rebasing $TARGET_BRANCH onto $UPSTREAM_REMOTE/$UPSTREAM_BRANCH…"
GIT_EDITOR=true git rebase "$UPSTREAM_REMOTE/$UPSTREAM_BRANCH" || true

iterations=0
while [ -d "$(git rev-parse --git-path rebase-merge)" ] || [ -d "$(git rev-parse --git-path rebase-apply)" ]; do
    iterations=$((iterations + 1))
    [ "$iterations" -gt 20 ] && die "rebase looped unexpectedly — inspect with: git status (backup: $BACKUP_BRANCH)"
    UNMERGED="$(git diff --name-only --diff-filter=U)"
    if [ "$UNMERGED" = "README.md" ]; then
        log "README.md conflict only — keeping AntiDev README (in favour of the fork's rewritten readme)"
        git checkout --theirs README.md
        git add README.md
        GIT_EDITOR=true git rebase --continue || true
        continue
    fi
    echo
    echo "[update] rebase stopped on conflicts in:" >&2
    printf '  %s\n' $UNMERGED >&2
    echo "[update] resolve them, then run:" >&2
    echo "    git add <files> && GIT_EDITOR=true git rebase --continue" >&2
    echo "[update] or roll back everything with: git rebase --abort" >&2
    echo "[update] your pre-rebase state is safe on branch: $BACKUP_BRANCH" >&2
    exit 1
done

git merge-base --is-ancestor "$UPSTREAM_REMOTE/$UPSTREAM_BRANCH" HEAD \
    || die "rebase finished but upstream is not an ancestor of HEAD — check git log"
FORK_COUNT="$(git rev-list --count "$UPSTREAM_REMOTE/$UPSTREAM_BRANCH..HEAD")"
log "rebased onto ${UPSTREAM_SHA:0:12} — version now: $(version_of); AntiDev commits preserved: $FORK_COUNT"
case "$(version_of)" in
    *beta*) log "WARNING: rebased HEAD reports a beta version_name — verify upstream/standalone is the stable line" ;;
esac
fi

# --- optional local tests ------------------------------------------------------
if [ "$RUN_TESTS" -eq 1 ]; then
    if [ -n "${ANDROID_HOME:-}" ] || [ -n "${ANDROID_SDK_ROOT:-}" ] || [ -f local.properties ] || [ -d "$HOME/Android/Sdk" ]; then
        log "running unit tests…"
        ./gradlew :app:testDebugUnitTest
    else
        log "WARNING: no Android SDK found here — skipping local tests (use --ci to test on GitHub Actions)"
    fi
fi

# --- optional push -------------------------------------------------------------
if [ "$DO_PUSH" -eq 1 ]; then
    log "pushing rebased $TARGET_BRANCH to $ORIGIN_REMOTE with --force-with-lease…"
    git push --force-with-lease "$ORIGIN_REMOTE" "$TARGET_BRANCH"
else
    log "not pushing (re-run with --push, or push manually: git push --force-with-lease $ORIGIN_REMOTE $TARGET_BRANCH)"
fi

# --- optional CI -----------------------------------------------------------------
if [ "$DO_CI" -eq 1 ]; then
    command -v gh >/dev/null 2>&1 || die "--ci needs the GitHub CLI (gh)"
    log "dispatching APK Verify on $ANTIDEV_REPO ($TARGET_BRANCH)…"
    gh workflow run apk-verify.yml --repo "$ANTIDEV_REPO" --ref "$TARGET_BRANCH"
    sleep 5
    RUN_ID="$(gh run list --repo "$ANTIDEV_REPO" --workflow apk-verify.yml --branch "$TARGET_BRANCH" --limit 1 --json databaseId --jq '.[0].databaseId')"
    [ -n "$RUN_ID" ] || die "could not determine the workflow run id"
    log "workflow run: https://github.com/$ANTIDEV_REPO/actions/runs/$RUN_ID (waiting…)"
    start="$(date +%s)"
    while true; do
        STATUS="$(gh run view "$RUN_ID" --repo "$ANTIDEV_REPO" --json status,conclusion --jq '"\(.status) \(.conclusion)"' 2>/dev/null || echo 'api-error ')"
        case "$STATUS" in
            completed\ success) log "CI passed: https://github.com/$ANTIDEV_REPO/actions/runs/$RUN_ID"; break ;;
            completed\ failure)
                log "CI failed: https://github.com/$ANTIDEV_REPO/actions/runs/$RUN_ID"
                gh run view "$RUN_ID" --repo "$ANTIDEV_REPO" --log 2>/dev/null \
                    | grep -E 'FAILED|tests completed' | tail -20 || true
                die "fix the failures above, push again, and re-run this script with --ci (note: a lone UsageStoreTest/MavenArtifactFetcher failure is usually a Robolectric download flake — gh run rerun $RUN_ID --repo $ANTIDEV_REPO)"
                ;;
        esac
        [ $(( $(date +%s) - start )) -gt 1800 ] && die "timed out waiting for CI (run $RUN_ID) — check it in the Actions tab"
        sleep 45
    done
fi

log "done. AntiDev $TARGET_BRANCH is based on $UPSTREAM_REMOTE/$UPSTREAM_BRANCH ${UPSTREAM_SHA:0:12} ($(version_of))."
