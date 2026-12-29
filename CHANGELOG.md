# Changelog

## v1.1.0-alpha.1+mc1.21-26.3

### Paper migration and architecture overhaul

- Adopt Paper's plugin loader with a sole `paper-plugin.yml` descriptor and explicit optional dependency classpath/load ordering; remove Spigot loading support.
- Move to lowercase packages and constructor-injected domain, application, Paper, persistence, and integration boundaries; remove the plugin singleton and manager registry.
- Index incoming requests and expiry deadlines; remove command-time full-store scans and cache static Adventure messages.
- Add fake-clock/scheduler workflow tests, architecture rules, corrupt-row/reload tests, and direct Paper scheduling adapter tests.
- Enforce Spotless, Google Java Format, ktfmt, compiler lint, SpotBugs, and domain coverage gates; add separate JMH measurements.
- Preserve commands, permissions, user files, SQLite schema, and release version.

### Compatibility foundation

- Support published Paper, Purpur, and Folia releases from Minecraft 1.21 through 26.3 using one Java 21 plugin JAR.
- Replace Bukkit timers and cross-region player access with entity scheduling and asynchronous request expiry.
- Make request transitions atomic, keep acceptance claims retryable after affordability failures, and prevent stale callbacks from removing replacement operations.
- Reserve teleporters through asynchronous completion, recheck costs before departure, and apply successful arrival charges and effects on the owning entity thread.
- Implement the four documented PlaceholderAPI placeholders; isolate optional Vault and PlaceholderAPI classes.
- Block configured currency payments when the economy provider is missing and report failed withdrawals without charging hunger or XP.
- Publish immutable configuration/message snapshots and supply new message defaults to existing installations.
- Accept namespaced and legacy sound names across the Sound API's enum-to-interface change.
- Package SQLite services and native libraries, restore the wrapper bootstrap to version control, and upgrade to Gradle 9.1 for Java 25 builds.
- Add regression tests, release-JAR API linkage checks, CI for Java 21/25, and disposable server/client verification harnesses.
