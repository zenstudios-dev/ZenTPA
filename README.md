<div align="center">

<img src="./assets/zentpa.png" alt="ZenTPA" width="128"/>

# ZenTPA

[![Build](https://github.com/zenstudios-dev/ZenTPA/actions/workflows/build.yml/badge.svg)](https://github.com/zenstudios-dev/ZenTPA/actions/workflows/build.yml)
[![Minecraft](https://img.shields.io/badge/Minecraft-1.21–26.3-brightgreen)](https://www.minecraft.net/)
[![Paper](https://img.shields.io/badge/Platforms-Paper%20%7C%20Purpur%20%7C%20Folia-004F8C)](https://papermc.io/)
[![Java](https://img.shields.io/badge/Java-21%2B-orange)](https://www.java.com/)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

A native Paper plugin for **Paper, Purpur, and Folia**, supporting published server releases from **Minecraft 1.21 through 26.3**. Release: **v1.1.0-alpha.1+mc1.21-26.3**. Players send `/tpa` or `/tpahere` requests, the recipient gets clickable **[Accept]** and **[Deny]** buttons in chat, and the teleport fires after an optional warm-up countdown.

</div>

---

## Installation

**Server Java:** Java 21 for Minecraft 1.21.x; Java 25 for Minecraft 26.x. Use the Java version required by your server distribution.

1. Download the latest `ZenTPA-*.jar` from [Releases](https://github.com/zenstudios-dev/ZenTPA/releases) once published (or build from source below).
2. Drop it in your `plugins/` folder and restart.
3. Edit `plugins/ZenTPA/config.yml` and `messages.yml` to your liking.
4. Run `/zentpa reload` to apply changes without a full restart.

---

## Commands

| Command | Description |
|---|---|
| `/tpa <player>` | Request to teleport yourself to `<player>`. |
| `/tpahere <player>` | Request that `<player>` teleports to you. |
| `/tpaccept [player]` | Accept a pending request. |
| `/tpdeny [player]` | Deny a pending request. |
| `/tpcancel` | Cancel your outgoing request. |
| `/tptoggle` | Toggle whether you accept incoming requests. |
| `/tplist` | List all pending requests with action buttons. |
| `/zentpa reload` | Reload `config.yml` and `messages.yml`. |

---

## Permissions

| Permission | Default | Description |
|---|---|---|
| `zentpa.use` | everyone | Access to all player-facing TPA commands. |
| `zentpa.admin` | op | Use `/zentpa reload`. |
| `zentpa.bypass.cooldown` | op | Skip cooldown. |
| `zentpa.bypass.cost` | op | Skip costs. |

---

## Configuration

All settings live in `plugins/ZenTPA/config.yml` with inline comments. Key areas:

- **Requests** — timeout, cooldown, default accept state, allow multiple incoming
- **Warm-up** — delay in seconds (0 for instant), cancel-on-move
- **Costs** — hunger, XP, or Vault money (charged to the teleporting player)
- **Effects** — post-teleport blindness, nausea, invulnerability, fire resistance
- **Sounds & titles** — six individually configurable sounds, title fade timings

Edit `messages.yml` to customize all chat messages, including the clickable accept/deny buttons (pure MiniMessage — no Java changes needed). Both MiniMessage (`<red>…</red>`) and legacy (`&c`) formats are supported.

---

## Optional Dependencies

- **Vault** (or a compatible Vault implementation such as VaultUnlocked) and an economy provider — required when using `currency-cost`. If a currency cost is configured without a working provider, paid teleports are blocked with an explanatory message.
- **PlaceholderAPI** — enables `%zentpa_accepting%`, `%zentpa_incoming_count%`, `%zentpa_outgoing_count%`, and `%zentpa_cooldown%`

---

On Folia, optional dependencies and the economy provider must also support Folia and calls from player region threads. A plugin declaring Folia support cannot make an incompatible dependency safe. Currency withdrawal failures after arrival are reported to the player and server log; hunger and XP are not deducted when withdrawal fails.

Accepting an unaffordable request leaves it pending so it can be retried before expiry. Warm-ups recheck costs before teleporting; successful teleports charge once using the cost and provider captured before departure. An in-flight asynchronous teleport keeps its reservation until completion. Quitting or shutdown retires the operation and suppresses late callbacks.

ZenTPA uses **`paper-plugin.yml`** and Paper’s plugin loader. Spigot and Bukkit server distributions are unsupported. Keep the same plugin name and data directory when upgrading; configuration files and the SQLite schema remain compatible.

## Building

```bash
git clone https://github.com/zenstudios-dev/ZenTPA.git
cd ZenTPA
./gradlew clean build verifyApiLinkage
```

The wrapper supports Java 21 and Java 25. The release compiles against Paper 1.21 and targets Java 21 bytecode; server runtimes still need the Java version above.

Output: `build/libs/ZenTPA-v1.1.0-alpha.1+mc1.21-26.3.jar`. The `-plain.jar` is a development artifact and does not bundle SQLite.

`check` enforces Spotless formatting, compiler lint, SpotBugs analysis, domain coverage thresholds, and artifact validation in addition to running the regression suite. `verifyApiLinkage` checks the built JAR’s actual API member references. CI builds and runs tests on Java 21 and 25.

Developer commands: `./gradlew spotlessApply` formats Java and Gradle files; `./gradlew spotlessCheck` checks without rewriting; `./gradlew benchmark` runs the separate JMH suite. Normal builds require Java/Gradle only; Node.js is used solely by the optional gameplay test clients.

See [CONTRIBUTING.md](CONTRIBUTING.md) and [ARCHITECTURE.md](ARCHITECTURE.md) for development and threading contracts.

See [COMPATIBILITY.md](COMPATIBILITY.md) for the tested version matrix and reproducible server/client checks. Future releases beyond 26.3 are unverified.

---

**Author:** [maybeizen](https://maybeizen.space) · [MIT License](LICENSE) · Companion plugin: [ZenRTP](https://github.com/zenstudios-dev/ZenRTP)