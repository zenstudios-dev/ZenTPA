# ZenTPA Migration Guide (v1 -> v2)

## Requirements

1. Install **ZenLib** alongside `ZenTPA-2.0.0-*.jar` in `plugins/`.
2. Keep the existing `plugins/ZenTPA/` data directory intact.

## Automated Migrations

### Configuration (`config.yml`)
- On first startup with a v1 `config.yml` (missing `schema-version`), ZenLib automatically creates a backup at `plugins/ZenTPA/config.yml.v1.bak` and migrates your settings to **schema v2**:
  - `request-timeout`, `cooldown` -> `request-cooldown`, `default-accepting`, `allow-multiple-incoming` (`false` -> `max-incoming-requests: 1`), `warmup-seconds`, `cancel-on-move`, `currency-cost`, `hunger-cost`, `xp-cost`, effects, titles, and sounds are preserved.
  - New v2 defaults (`movement-tolerance`, `cancel-on-damage`, `cancel-on-death`, `action-bar-countdown`, `fail-closed-economy`, `refund-on-failure`, `allow-cross-world`, `destination-safety-check`, `enable-gui`, `allow-auto-accept`) are added without overwriting existing values.

### Persistent Preferences (`data.db`)
- Legacy v1 SQLite databases (`PRAGMA user_version = 0` with `preferences(uuid, accepting)`) are backed up to `plugins/ZenTPA/data.db.v1.bak` before upgrading in-place to schema v2:
  - Existing `accepting` rows are preserved.
  - Adds `auto_accept` (default `0`), `notifications` (default `1`), and the `ignored_players` table.

### Messages (`messages/en_US.yml`)
- v2 stores localized message bundles under `plugins/ZenTPA/messages/en_US.yml` using ZenLib's `MessageService` and MiniMessage. Legacy `plugins/ZenTPA/messages.yml` is left untouched for reference if you need to port custom wording.

### Breaking API Changes
- Package namespace migrated from `me.maybeizen.zentpa` to `com.zenstudios.zentpa`.
- Public developer API is now exposed via `com.zenstudios.zentpa.api.ZenTpaApi` through Bukkit's `ServicesManager` and ZenLib's `ServiceRegistry`.
