#!/usr/bin/env bash
# install-codegod-router-gui.sh — install/upgrade the CodeGod Router control-plane GUI
# (codegod-router/gui.mjs from this repo) into an existing CODEGOD V3 installation.
#
# Requirements: an existing CodeGod V3 router install at $HOME/.codegod-router
# (router.mjs + .env with LOCAL_API_KEY). The GUI is only the control plane on
# 127.0.0.1:4001 — the production router itself keeps running untouched on :4000.
set -Eeuo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
APP="${CODEGOD_ROUTER_DIR:-$HOME/.codegod-router}"
SRC_GUI="$ROOT_DIR/codegod-router/gui.mjs"
STAMP="$(date +%Y%m%d-%H%M%S)"

[[ -f "$SRC_GUI" ]] || { echo "GUI source not found: $SRC_GUI" >&2; exit 1; }
[[ -f "$APP/router.mjs" && -f "$APP/.env" ]] || {
  echo "CODEGOD V3 installation not found at $APP (needs router.mjs + .env)." >&2
  echo "Install the CodeGod Router V3 first, then re-run this script." >&2
  exit 1
}
command -v node >/dev/null 2>&1 || { echo "node not found" >&2; exit 1; }

mkdir -p "$APP/backups" "$APP/logs"
[[ -f "$APP/gui.mjs" ]] && cp -p "$APP/gui.mjs" "$APP/backups/gui-$STAMP.mjs"

cp "$SRC_GUI" "$APP/gui.mjs"
chmod 600 "$APP/gui.mjs"

# The custom-provider vault must not be readable by other local apps/users.
if [[ ! -f "$APP/gui-config.json" ]]; then
  printf '{\n  "providers": [],\n  "settings": {}\n}\n' > "$APP/gui-config.json"
fi
chmod 600 "$APP/gui-config.json"

# Correct the stale startup label without changing routing behavior.
if [[ -f "$APP/start.sh" ]]; then
  sed -i 's/CODEGOD AI ROUTER V2 is running/CODEGOD AI ROUTER V3 is running/' "$APP/start.sh" || true
fi

node --check "$APP/gui.mjs"

# Restart only the GUI process, not the production router.
GUI_PIDS="$(pgrep -f "^node $APP/gui.mjs$" || true)"
if [[ -n "$GUI_PIDS" ]]; then
  while IFS= read -r pid; do kill "$pid" 2>/dev/null || true; done <<< "$GUI_PIDS"
fi
sleep 1
nohup node "$APP/gui.mjs" >> "$APP/logs/gui.log" 2>&1 </dev/null &
sleep 2

if curl -fsS http://127.0.0.1:4001/ >/dev/null; then
  echo
  echo "CODEGOD ENTERPRISE CONTROL CENTER installed."
  echo "GUI:       http://127.0.0.1:4001 (sign in with LOCAL_API_KEY from $APP/.env)"
  echo "Router API: http://127.0.0.1:4000/v1 (use as an OpenAI-compatible provider base URL)"
else
  echo "GUI did not start. Check: tail -n 80 $APP/logs/gui.log" >&2
  exit 1
fi

# Launcher: $PREFIX/bin when a Termux-style prefix exists, else ~/.local/bin.
if [[ -n "${PREFIX:-}" && -d "$PREFIX/bin" ]]; then
  BIN_DIR="$PREFIX/bin"
else
  BIN_DIR="$HOME/.local/bin"
  mkdir -p "$BIN_DIR"
fi
cat > "$BIN_DIR/codegod-gui" <<'LAUNCHER'
#!/usr/bin/env bash
APP="${CODEGOD_ROUTER_DIR:-$HOME/.codegod-router}"
if ! pgrep -f "^node $APP/gui.mjs$" >/dev/null 2>&1; then
  nohup node "$APP/gui.mjs" >> "$APP/logs/gui.log" 2>&1 </dev/null &
  sleep 2
fi
if command -v termux-open-url >/dev/null 2>&1; then
  termux-open-url "http://127.0.0.1:4001" 2>/dev/null || echo "Open http://127.0.0.1:4001"
elif command -v xdg-open >/dev/null 2>&1; then
  xdg-open "http://127.0.0.1:4001" 2>/dev/null || echo "Open http://127.0.0.1:4001"
else
  echo "Open http://127.0.0.1:4001"
fi
LAUNCHER
chmod +x "$BIN_DIR/codegod-gui"
echo "Launcher: $BIN_DIR/codegod-gui"
