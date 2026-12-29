<div align="center">

<img src="./assets/zentpa.png" alt="ZenTPA" width="128"/>

# ZenTPA

[![Build](https://github.com/zenstudios-dev/ZenTPA/actions/workflows/build.yml/badge.svg)](https://github.com/zenstudios-dev/ZenTPA/actions/workflows/build.yml)
[![Minecraft](https://img.shields.io/badge/Minecraft-1.21–26.4.1-brightgreen)](docs/COMPATIBILITY.md)
[![Platforms](https://img.shields.io/badge/Platforms-Paper%20%7C%20Purpur%20%7C%20Folia-004F8C)](docs/COMPATIBILITY.md)
[![Java](https://img.shields.io/badge/Java-21%2B-orange)](https://adoptium.net/)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

A modern, Folia-safe teleportation request plugin for **Paper, Purpur, and Folia** (`1.21` – `26.4.1`), built on **[ZenLib](https://github.com/zenstudios-dev/ZenLib)**.

</div>

---

## Status

**Active rewrite (`2.0.0-alpha.1`)** — migrated to `com.zenstudios.zentpa` on top of ZenLib's shared scheduling, versioned YAML configuration, MiniMessage localization, lifecycle, cooldown, economy, and async teleportation services.

## Implemented Features

- Bidirectional teleportation requests (`/tpa` and `/tpahere`) with clickable request-ID `[Accept]` and `[Deny]` chat actions.
- Atomic single-execution request lifecycle (`PENDING`, `ACCEPTED`, `DENIED`, `CANCELLED`, `EXPIRED`, `COMPLETED`, `FAILED`) preventing duplicate acceptance or double charges.
- Configurable outgoing/incoming request limits, duplicate prevention, request expiration, and separate request/teleport cooldowns.
- Warmup countdowns with configurable movement tolerance, damage/death/disconnect cancellation, optional action bars, titles, and sounds.
- Destination safety validation on the destination's owning region thread and cross-world/world-list controls.
- Persistent player preferences (SQLite v2 with automated v1 migration): toggle incoming requests, personal ignore lists (`/tpignore`, `/tpunignore`), and optional opt-in auto-accept (`/tpauto`).
- Optional inventory request GUI (`/tparequests`) and fail-closed Vault economy integration with automatic refund on teleport failure.
- Granular permissions, PlaceholderAPI placeholders (`%zentpa_requests_pending%`, `%zentpa_cooldown_remaining%`, `%zentpa_requests_enabled%`), and a documented Java Developer API (`com.zenstudios.zentpa.api.ZenTpaApi`).

## Requirements & Installation

- **Platform:** Paper, Purpur, or Folia (`1.21` – `26.4.1`; Spigot/Bukkit unsupported).
- **Java:** Java 21 for Minecraft `1.21.x`; Java 25 for Minecraft `26.x`.
- **Required Dependency:** **[ZenLib](https://github.com/zenstudios-dev/ZenLib)** (installed alongside `ZenTPA-*.jar` in `plugins/` — never shaded).
- **Optional Integrations:** Vault (for currency costs), PlaceholderAPI.

1. Place `ZenLib-*.jar` and `ZenTPA-*.jar` into your server's `plugins/` directory and restart.
2. Edit `plugins/ZenTPA/config.yml` and `plugins/ZenTPA/messages/en_US.yml`.
3. Run `/zentpa reload` to apply changes transactionally without restarting.

Upgrading from ZenTPA v1? See [Migration Guide](docs/MIGRATION.md) — `config.yml` and `data.db` migrate automatically with `.v1.bak` backups.

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [Commands & Permissions](docs/COMMANDS_AND_PERMISSIONS.md)
- [Configuration Reference](docs/CONFIGURATION.md)
- [Migration Guide (v1 -> v2)](docs/MIGRATION.md)
- [Developer API](docs/DEVELOPER_API.md)
- [Compatibility Matrix](docs/COMPATIBILITY.md)

## Building from Source

ZenTPA uses a Gradle composite build against a sibling `../ZenLib` checkout:

```bash
git clone https://github.com/zenstudios-dev/ZenLib.git
git clone https://github.com/zenstudios-dev/ZenTPA.git
cd ZenTPA
./gradlew clean check build --no-daemon
```

Distributable JAR: `build/libs/ZenTPA-2.0.0-alpha.1.jar` (bundles only SQLite JDBC; ZenLib and Paper API are never shaded).

## License

[MIT License](LICENSE) · Part of [Zen Studios](https://github.com/zenstudios-dev)
