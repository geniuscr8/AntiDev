# CodeGod Router (control-plane GUI)

The CodeGod Router is a small local AI gateway that runs on this device:

| Piece        | Address               | Role |
|--------------|-----------------------|------|
| Router API   | `http://127.0.0.1:4000/v1` | OpenAI-compatible endpoint (`/v1/models`, `/status`); point AntiDev/OpenCode/Codex custom providers here |
| Control GUI  | `http://127.0.0.1:4001`    | Web console (`gui.mjs`): live status, provider registry, custom-provider vault — requires `LOCAL_API_KEY` from `~/.codegod-router/.env` |

Both bind to **127.0.0.1 only** — nothing is exposed to the network.

## Install / upgrade the GUI

The GUI (`gui.mjs`, in this folder) is installed into an existing CODEGOD V3
installation (`~/.codegod-router/router.mjs` + `.env`):

```bash
scripts/install-codegod-router-gui.sh
codegod-gui   # launcher: starts the GUI if needed and opens http://127.0.0.1:4001
```

The installer backs up any previous `gui.mjs`, keeps `gui-config.json`
(the custom-provider vault) at mode `0600`, syntax-checks with
`node --check`, and restarts **only** the GUI process — the production
router on `:4000` is never touched.

In the app: **Settings → CodeGod Router** has the endpoints, an “Open GUI”
button, and a copyable router base URL. To use the router from AntiDev, add
a custom OpenAI-compatible provider with base URL
`http://127.0.0.1:4000/v1` and the `LOCAL_API_KEY` from the router's `.env`.

Notes:

- Custom providers registered in the GUI are stored in `gui-config.json`
  (0600, only a key hint is ever shown). They enter the production routing
  pool only when the router's routing engine is explicitly integrated with
  them — see the callouts in the GUI itself.
- Logs: `~/.codegod-router/logs/gui.log`. Old GUIs are kept in
  `~/.codegod-router/backups/`.
