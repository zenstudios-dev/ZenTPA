# ZenTPA — Architectural Review, ZenLib Migration Strategy, and Ecosystem Roadmap

> **Audit Scope:** Read-only architectural review of the current ZenTPA working tree (`v1.1.0-alpha.1+mc1.21-26.3`, package `me.maybeizen.zentpa`). No source files, build scripts, verification harnesses, or uncommitted Git changes were modified during Phase 0 ecosystem initialization.

---

## 1. Current State Summary

| Property | Current State |
|---|---|
| Release version (working tree) | `v1.1.0-alpha.1+mc1.21-26.3` (last tagged commit: `v1.0.0-alpha.1+mc1.21-26.1.2`) |
| Package namespace | `me.maybeizen.zentpa` (planned migration to `com.zenstudios.zentpa`) |
| Build system | Gradle 9.1.0 Kotlin DSL with Spotless, SpotBugs, JaCoCo, Shadow, ArchUnit, JMH |
| Descriptor | `paper-plugin.yml` (`api-version: "1.21"`, `folia-supported: true`) |
| Bytecode & API | Java 21 bytecode (`--release 21`), `paper-api:1.21-R0.1-SNAPSHOT` |
| License | MIT (`Copyright (c) 2026 maybeizen`) — preserved |
| Git status | Existing repository on `main` (2 commits, `origin` configured) with substantial **uncommitted overhaul changes** preserved intact |
| Dependencies | Bundles `org.xerial:sqlite-jdbc:3.47.1.0`; optional `Vault` and `PlaceholderAPI`; does **not** yet depend on `ZenLib` |
| Automated tests | 37 JUnit 5 tests (domain, workflow, architecture, persistence, scheduler, absence), `verifyPluginJar`, `verifyApiLinkage`, `scripts/api-matrix.py`, `scripts/compatibility.py`, `scripts/two-player.py` |
| Verified MC range | 1.21–26.3 (37 server startup checks, 23 API linkage checks, 6 two-player gameplay suites); **26.4 and 26.4.1 unverified** |

---

## 2. Architectural Strengths Observed

ZenTPA's in-progress working tree already exemplifies many Zen Studios engineering standards and serves as a strong reference architecture for the ecosystem:

1. **Strict Hexagonal Boundaries:** `domain` is pure Java (verified by ArchUnit and 100% line / 96.8% branch JaCoCo coverage); `application` depends only on constructor-injected ports; `paper`, `persistence`, and `integration` implement adapters.
2. **Folia-Safe Cross-Region State Machine:** `RequestService` and `TeleportWorkflow` use lease identities (`OperationRegistry.Lease`), capture immutable destinations on the target player's entity scheduler, and charge/apply effects on the teleporter's entity scheduler upon arrival.
3. **Indexed Request Store:** O(1) outgoing/count lookups and ordered expiry sweeps (`<= 512` per sweep) verified by JMH benchmarks.
4. **Atomic Configuration Validation:** `Configuration` validates `config.yml` and `messages.yml` together before publishing an immutable snapshot.
5. **Comprehensive Quality Gates:** `-Xlint:all -Werror`, Spotless, SpotBugs, JaCoCo, ArchUnit, bytecode classfile checks, and binary API linkage verification.

---

## 3. Modernization & Redesign Recommendations

Although ZenTPA's core architecture is already mature, several ecosystem alignment items and planned features remain for its next major phase:

### 3.1 ZenLib Consolidation (Eliminating Duplicated Infrastructure)
- **Current duplication:** ZenTPA currently bundles its own `sqlite-jdbc` driver (~12 MB shaded JAR), implements its own `PaperScheduler`, `Configuration` loader, `MessageUtil`, `VersionAdapter`, and `VaultBridge`.
- **Recommendation:** Once ZenLib Phases 1–3 are complete:
  - Declare `ZenLib` as a required server dependency (`load: BEFORE`, `required: true`, `join-classpath: true`) in `paper-plugin.yml`.
  - Adapt `TaskScheduler`, `PersistenceStore`, `EconomyBridge`, configuration loading, and localization adapters to ZenLib's shared APIs.
  - Eliminate shading `sqlite-jdbc` into `ZenTPA.jar` once ZenLib provides the shared SQLite persistence runtime, dramatically reducing artifact size and preventing duplicate native library extraction across plugins.

### 3.2 Package Namespace & Configuration Migration
- **Package migration:** Rename `me.maybeizen.zentpa` to `com.zenstudios.zentpa` in a planned major release (preserving plugin `name: ZenTPA`, `plugins/ZenTPA/` data folder, commands, permissions, and SQLite tables `requests` and `preferences` for seamless upgrades).
- **Config schema versioning:** Add a `config-version` key and explicit schema migration pipeline when introducing new sections (world restrictions, safety checks, damage cancellation, GUI settings) so existing `v1.x` server configs upgrade cleanly without losing admin customizations.
- **SQLite schema migrations:** Introduce a `schema_version` / migration runner table in `SqlitePersistence` (or via ZenLib's database service) before adding new persistent player preferences (e.g., per-player blocklists or auto-accept rules).

### 3.3 Planned Feature Gaps vs. Ecosystem Specification
The following planned features are not yet implemented in the current working tree:
- **World-specific restrictions:** Configurable disabled worlds, cross-world rules, and per-world permissions.
- **Teleportation safety validation:** Optional destination safety checks (avoiding lava/void/suffocation when accepting requests) run on the destination region scheduler.
- **Additional cancellation conditions:** Configurable cancellation on player damage or combat state (currently movement and disconnect are handled).
- **Permission-based limits:** Per-rank/permission overrides for cooldowns, warmups, costs, and request limits.
- **Optional request management GUI:** Interactive inventory menu for inspecting and accepting/denying pending requests (candidate for ZenLib GUI infrastructure).
- **Expanded player preferences:** Per-player ignore/block lists in addition to global `/tptoggle`.

### 3.4 Compatibility & Build Alignment
- **Minecraft 26.4.1:** Extend `scripts/api-matrix.py` and `scripts/compatibility.py` to test against `paper-api:26.4.1.build.93-beta`, Paper `26.4.1`, and Purpur `26.4.1` (noting Folia currently stops at `26.3`).
- **Gradle Wrapper:** Upgrade Gradle wrapper from `9.1.0` to `9.9.4` (and `googleJavaFormat` to `2.0.0` / `ktfmt` to `0.64`) so builds work on JDK 21, JDK 25, and JDK 27 host environments.
- **Git hygiene:** Review and commit the existing uncommitted overhaul changes on `main` (or a feature branch) before beginning the next development phase.

---

## 4. Prioritized Development Roadmap

- **Phase 0 — Ecosystem Review & Documentation (Current):** Review working tree, preserve uncommitted work and passing verification suites, and document ZenLib/package migration strategy.
- **Phase 1 — Stabilization & 26.4.1 Verification:** Commit and tag the `v1.1.0` overhaul, upgrade Gradle wrapper to 9.9.4, and run API linkage + server startup/gameplay checks on Paper/Purpur `26.4.1`.
- **Phase 2 — Core Feature Expansion:** Add world-specific restrictions, configurable damage cancellation, destination safety validation, and permission-based cooldown/warmup/cost overrides with versioned config migrations.
- **Phase 3 — ZenLib Adoption & Package Migration (`v2.0.0`):** Migrate package to `com.zenstudios.zentpa`, wire `ZenLib` as a required dependency for scheduling, config, localization, SQLite persistence, and economy/PAPI bridges, and remove shaded SQLite from the ZenTPA JAR.
- **Phase 4 — Interactive UX & Preferences:** Add optional request management GUI (built on ZenLib GUI primitives) and per-player block/preference storage with SQLite schema migrations.
- **Phase 5 — Multi-Version Certification & Release:** Re-run full 1.21–26.4.1 Paper/Purpur/Folia verification matrices, JMH regression checks, and publish `v2.0.0`.
