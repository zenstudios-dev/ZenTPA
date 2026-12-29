# ZenTPA Commands & Permissions

## Commands

| Command | Aliases | Permission | Description |
|---|---|---|---|
| `/tpa <player>` | — | `zentpa.tpa` | Request to teleport to `<player>`. |
| `/tpahere <player>` | — | `zentpa.tpahere` | Request `<player>` to teleport to you. |
| `/tpaccept [player\|id]` | — | `zentpa.accept` | Accept a pending incoming request (supports exact request-ID clickable buttons). |
| `/tpdeny [player\|id]` | — | `zentpa.deny` | Deny a pending incoming request. |
| `/tpcancel [player\|id]` | — | `zentpa.cancel` | Cancel an outgoing request. |
| `/tpatoggle` | `/tptoggle` | `zentpa.toggle` | Toggle accepting incoming teleport requests. |
| `/tparequests` | `/tplist` | `zentpa.requests` | List pending incoming/outgoing requests (opens optional GUI if enabled). |
| `/tpignore <player>` | — | `zentpa.ignore` | Ignore teleport requests from `<player>`. |
| `/tpunignore <player>` | — | `zentpa.ignore` | Remove `<player>` from your ignore list. |
| `/tpauto` | — | `zentpa.auto` | Toggle automatic acceptance of incoming requests (when enabled in config). |
| `/zentpa help` | — | `zentpa.use` | Show ZenTPA command help. |
| `/zentpa version` | — | `zentpa.admin.version` | Display ZenTPA and ZenLib version info. |
| `/zentpa reload` | — | `zentpa.admin.reload` | Transactional reload of `config.yml`, messages, and economy hooks. |
| `/zentpa debug` | — | `zentpa.admin.debug` | Display live pending request and active teleport counts. |

## Permissions

| Permission | Default | Purpose |
|---|---|---|
| `zentpa.use` | `true` | Base player command access. |
| `zentpa.tpa` | `true` | Send `/tpa` requests. |
| `zentpa.tpahere` | `true` | Send `/tpahere` requests. |
| `zentpa.accept` | `true` | Accept incoming requests. |
| `zentpa.deny` | `true` | Deny incoming requests. |
| `zentpa.cancel` | `true` | Cancel outgoing requests. |
| `zentpa.toggle` | `true` | Toggle incoming request acceptance. |
| `zentpa.requests` | `true` | View pending requests / open request GUI. |
| `zentpa.ignore` | `true` | Manage personal ignore list. |
| `zentpa.auto` | `true` | Toggle personal auto-accept preference. |
| `zentpa.bypass.cooldown` | `op` | Bypass request and teleport cooldowns. |
| `zentpa.bypass.warmup` | `op` | Bypass teleportation warmup delay. |
| `zentpa.bypass.cost` | `op` | Bypass currency, hunger, and XP costs. |
| `zentpa.bypass.world` | `op` | Bypass world blacklist/whitelist and cross-world restrictions. |
| `zentpa.bypass.requestlimit` | `op` | Bypass outgoing/incoming pending request limits. |
| `zentpa.admin` | `op` | Umbrella admin permission. |
| `zentpa.admin.reload` | `op` | Reload ZenTPA configuration. |
| `zentpa.admin.debug` | `op` | View runtime diagnostics. |
| `zentpa.admin.version` | `op` | View plugin version details. |
