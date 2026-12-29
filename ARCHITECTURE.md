# Architecture

ZenTPA is a single-module native Paper plugin. `paper-plugin.yml` is its sole production descriptor; the name `ZenTPA`, data directory, commands, permissions, and SQLite schema remain stable. The Java entrypoint is `me.maybeizen.zentpa.ZenTPA`.

## Boundaries

- `domain`: immutable request data, indexed request transitions, the operation state machine, and clock-driven cooldowns. No Bukkit, Paper, SQL, or application dependencies.
- `application`: request acceptance, teleport orchestration, payments, preferences, and placeholder values. Constructor-injected ports describe scheduling, player operations, presentation, persistence, and economy access.
- `paper`: lifecycle composition, Brigadier commands, listeners, scheduling, player operations, atomic configuration/message loading, and Adventure presentation.
- `persistence`: the SQLite adapter. Its single executor exclusively owns connection initialization, reads, writes, and closing. No connection escapes the adapter.
- `integration`: optional Vault and PlaceholderAPI adapters. Paper dependency declarations provide their classpath access; the core remains usable without either plugin.

`PluginRuntime` owns construction and shutdown. Commands and listeners receive services directly. The plugin has no static singleton, public manager registry, or reflective test initialization.

## Concurrency and lifecycle

Player state, destination capture, payment checks/charges, teleport initiation, effects, and presentation run on the player's owning entity scheduler. A UUID/name reference or immutable destination may cross region boundaries; a live player location may not. Completion callbacks re-enter the owning scheduler before applying arrival effects or charging.

Request mutations and non-blocking journal submissions share a short lock, preserving database submission order. The database executes those submissions later. Player access, database execution, and message formatting never occur under the request lock.

Acceptance claims and teleport leases carry identities. Cancellation and late completion can retire only their own operation. Reservations last through asynchronous completion. Affordability is checked before warmup and again before departure; successful arrival charges once using the captured quote. Failed withdrawals do not deduct hunger or XP.

Shutdown closes preferences and request admission, cancels expiry/warmups, unregisters optional integrations, then drains accepted database work and closes the connection. Pending requests remain persisted for restart. Initialization failure cleanup is safe for partially constructed runtimes.

## Request indexes and costs

Requests have a sender hash index, recipient indexes ordered by creation time, and a removable ordered expiry set. Outgoing lookups and incoming counts are O(1). Listing touches only that recipient's requests. Insertion/removal is O(log n); expiry examines due entries instead of scanning unrelated requests and processes at most 512 per asynchronous sweep. Entries are removed from the expiry set when cancelled, so no tombstones accumulate.

Configuration and message files are parsed and validated together before one immutable snapshot is published. Invalid reloads leave the old snapshot active. Static message components are cached in that snapshot; parameterized messages are rendered with their values when sent. User files are not rewritten to insert new defaults.

## Tests and measurements

Domain/workflow tests use fake clocks, schedulers, player gateways, economies, and persistence stores. Adapter tests use isolated Paper mocks or temporary SQLite/YAML files. Architecture tests prevent platform and SQL dependencies from entering the core. JaCoCo enforces 90% domain line coverage and 80% domain branch coverage; broader coverage remains visible without a blanket threshold.

JMH compares indexed counts and expiry with a scan reference at 100, 1,000, and 10,000 requests. Results are local microbenchmarks, not server TPS claims. The separate outgoing-lookup comparison is calibration; outgoing requests already used a sender index before this overhaul. Results are in `verification/benchmarks.json`.
