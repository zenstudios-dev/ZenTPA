# ZenTPA Architecture

ZenTPA (`com.zenstudios.zentpa`) uses a pragmatic layered/hexagonal architecture built on **ZenLib**:

```text
com.zenstudios.zentpa
├── api/                         # Public developer API (ZenTpaApi, views, 6 lifecycle events)
├── domain/                      # Pure-Java core (TpaRequest, PlayerPreferences, RequestStore, OperationRegistry)
├── config/                      # Versioned YAML schema (v2) + automated v1 -> v2 migration
├── application/                 # Orchestration (TpaService, PreferenceService)
├── infrastructure/
│   ├── persistence/             # Single-writer async SQLitePreferenceStore (schema v2 + v1 -> v2 migration)
│   └── integration/             # Optional PlaceholderAPI expansion (isolated from core)
├── paper/                       # Paper Brigadier commands, listeners, and optional RequestGui
└── ZenTpaPlugin.java            # Composition root & ZenLib PluginLifecycle coordinator
```

## Architectural Boundaries

- **Pure Domain Layer:** Enforced by ArchUnit (`ArchitectureTest`). Classes in `com.zenstudios.zentpa.domain` have zero dependencies on `org.bukkit`, `io.papermc`, or `java.sql`.
- **Single-Execution Concurrency:** `RequestStore` performs atomic `claim()` transitions so a request can never be accepted, denied, or completed more than once under concurrent clicks, expiry, or disconnects. `OperationRegistry` tracks active warmups/teleports via explicit `TeleportState` leases.
- **Folia Thread Safety:** All player/entity state mutations run on `zenLib.scheduler().runEntity(...)` / `runEntityRepeating(...)`. Destination safety checks run on `zenLib.scheduler().runRegion(...)`. SQLite I/O runs on a dedicated single-thread daemon executor.
- **Fail-Closed Economy:** Currency charges occur before final departure and automatically refund if the async teleport fails or the player disconnects mid-flight. Missing economy providers block paid teleports by default (`fail-closed-economy: true`).
- **ZenLib Dependency:** ZenLib is a required standalone plugin (`load: BEFORE`, `required: true`, `join-classpath: true`) and is never shaded into `ZenTPA-*.jar`.
