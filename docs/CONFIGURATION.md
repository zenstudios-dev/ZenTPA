# ZenTPA Configuration Reference

All settings live in `plugins/ZenTPA/config.yml` (schema v2) and `plugins/ZenTPA/messages/en_US.yml`. Reloads via `/zentpa reload` are **transactional**: invalid YAML or out-of-range values never replace the active valid configuration.

## Core Settings

- **Requests:** `request-timeout`, `request-cooldown`, `teleport-cooldown`, `default-accepting`, `max-outgoing-requests`, `max-incoming-requests`, `allow-auto-accept`, `enable-gui`.
- **Warmup & Cancellation:** `warmup-seconds`, `cancel-on-move`, `movement-tolerance`, `cancel-on-damage`, `cancel-on-death`, `action-bar-countdown`.
- **Worlds & Safety:** `allow-cross-world`, `destination-safety-check`, `world-blacklist`, `world-whitelist`.
- **Costs & Economy:** `currency-cost`, `hunger-cost`, `xp-cost`, `fail-closed-economy`, `refund-on-failure`.
- **Effects, Titles & Sounds:** `blindness-duration`, `nausea-duration`, `invulnerability-seconds`, `fire-resistance-seconds`, `enable-titles`, `title-fade-in/stay/fade-out`, `enable-sounds`, `request-sound`, `accept-sound`, `deny-sound`, `teleport-sound`, `cancel-sound`, `expire-sound`.
