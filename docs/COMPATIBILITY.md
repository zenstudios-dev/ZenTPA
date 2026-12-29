# ZenTPA Compatibility Matrix

ZenTPA (`2.0.0-alpha.1`) compiles against Paper API `1.21-R0.1-SNAPSHOT` with Java 21 bytecode (`options.release = 21`) and uses `paper-plugin.yml` (`api-version: "1.21"`, `folia-supported: true`).

## Live-Server Integration Matrix

Verified with the same universal JAR (`ZenTPA-2.0.0-alpha.1.jar`) running alongside `ZenLib-0.1.0-SNAPSHOT.jar` and `ZenRTP-2.0.0-alpha.1.jar`:

| Platform | Minecraft | Build | Channel | Java Runtime | Startup, Commands, Reload & Shutdown |
|---|---|---|---|---|---|
| Paper | `1.21` | `#130` | STABLE | OpenJDK 21 | **PASS** (0 fatals) |
| Paper | `26.3` | `#278` | STABLE | OpenJDK 25 | **PASS** (0 fatals) |
| Paper | `26.4.1` | `#93` | BETA | OpenJDK 25 | **PASS** (0 fatals) |
| Purpur | `26.4.1` | `#2669` | experimental | OpenJDK 25 | **PASS** (0 fatals) |
| Folia | `26.3` | `#31` | STABLE | OpenJDK 25 | **PASS** (0 fatals) |

### Live v1 -> v2 Migration Verification
- **Paper `26.3` (`#278`, Java 25):** Seeded legacy v1 `config.yml` and v1 SQLite `data.db` (`user_version = 0`) prior to boot. Confirmed automatic creation of `config.yml.v1.bak` and `data.db.v1.bak`, preservation of legacy rows, clean plugin enable, `/zentpa reload`, and clean shutdown.

## Verification Scope & Limitations

- **Verified live:** Plugin load order (`ZenLib` before `ZenTPA`), `ServicesManager` registration, SQLite v2 initialization & v1 migration, MiniMessage template validation, Brigadier command registration (`/zentpa version`, `/zentpa debug`, `/zentpa reload`), transactional reload, and clean shutdown on Paper, Purpur, and Folia.
- **Verified via unit tests:** Request lifecycle atomicity, duplicate prevention, incoming/outgoing limits, expiry ordering, lease-based `OperationRegistry`, v1 -> v2 config/SQLite migration, bundled MiniMessage validation, and ArchUnit pure-domain enforcement.
- **Not yet live-tested with multi-client bots:** Multi-player cross-region Folia teleportation and live Vault/PlaceholderAPI runtime interactions (tested via unit tests/reflection isolation; requires live player clients for end-to-end gameplay verification).
- **Folia `26.4.1`:** Not yet published upstream by PaperMC; latest verified Folia release is `26.3` (`#31`).
- **Spigot / CraftBukkit:** Unsupported.
