# Compatibility verification

Release: **v1.1.0-alpha.1+mc1.21-26.3**. Verified on **2026-10-24**.

The production JAR uses `paper-plugin.yml` exclusively, with optional dependencies ordered before ZenTPA and shared through Paper’s classloader. Spigot is no longer supported. Clean builds and regression tests passed on Java 21 and Java 25. The release targets Java 21 bytecode and the Paper 1.21 API. Minecraft 26.x servers run on Java 25.

- **37 regression tests passed**: request races/claims, cancellation, cost checks, asynchronous completion and charging, persistence, reload snapshots, and placeholders.
- **23 binary API checks passed**: every published Paper/Folia API in the range. The verifier resolves member references from the built plugin JAR against each target API and its dependencies.
- **37 startup/reload/shutdown checks passed** across all published platform/version combinations below.
- **Six two-player gameplay suites passed**, covering the oldest available supported release and 26.3 on each platform.

`Passed` below means a real server launched, enabled ZenTPA, processed `/zentpa reload`, and shut down cleanly. `Unavailable` means the official download service publishes no server build for that combination.

| Minecraft | Paper | Purpur | Folia |
|---|---|---|---|
| 1.21 | Passed | Passed | Unavailable |
| 1.21.1 | Passed | Passed | Unavailable |
| 1.21.3 | Passed | Passed | Unavailable |
| 1.21.4 | Passed | Passed | Passed |
| 1.21.5 | Passed | Passed | Passed |
| 1.21.6 | Passed | Passed | Passed |
| 1.21.7 | Passed | Passed | Unavailable |
| 1.21.8 | Passed | Passed | Passed |
| 1.21.9 | Passed | Passed | Unavailable |
| 1.21.10 | Passed | Passed | Unavailable |
| 1.21.11 | Passed | Passed | Passed |
| 26.1.1 | Passed | Unavailable | Unavailable |
| 26.1.2 | Passed | Passed | Passed |
| 26.2 | Passed | Passed | Passed |
| 26.3 | Passed | Passed | Passed |

## Gameplay coverage

| Platform | Oldest endpoint | Newest endpoint |
|---|---|---|
| Paper | 1.21 | 26.3 |
| Purpur | 1.21 | 26.3 |
| Folia | 1.21.4 | 26.3 |

Each suite exercised TPA, TPAHERE, clickable chat actions, hunger charges, denial, cancellation, expiry, toggles, movement cancellation, cross-world teleportation, and disconnect cleanup. Players were placed 1,024 blocks apart to exercise different Folia regions. Failed teleports, repeated callbacks, payment failures, and shutdown cleanup also have regression tests.

The 26.3 suites additionally exercised live PlaceholderAPI 2.12.3 expansion and one successful Vault withdrawal using VaultUnlocked 2.20.1 plus the separate test economy. This verifies ZenTPA’s bridge; it does not certify every economy provider.

The test library did not implement native 26.3 client packets. Those suites used full 26.1 clients, with the physics sender disabled and explicit movement packets, through ViaVersion/ViaBackwards 5.12.1. This is real gameplay on 26.3 servers; native 26.3 clients remain a coverage limitation. Earlier failed client-harness attempts were superseded by the passing suites.

All six gameplay suites used the same archive checksum as the delivered JAR. All startup copies contain the same plugin class fingerprint. Startup checks ran without optional dependencies; the 26.3 gameplay suites also verified their presence. Exact builds, results, logs, class fingerprints, and artifact checksum are recorded in [verification/compatibility-results.json](verification/compatibility-results.json). Downloaded servers, worlds, and logs stay under ignored `build/compatibility/`.

## Quality and performance

Both JDK builds run Spotless (Google Java Format and ktfmt), compiler warnings as errors, production SpotBugs, architecture boundary tests, artifact validation, and JaCoCo coverage gates. The domain core has **100% line coverage (129/129) and 96.8% branch coverage (91/94)**, exceeding the required 90%/80%. Broader coverage is reported without an overall threshold.

The separate JMH task compares indexed lookups with a scan reference at 100, 1,000, and 10,000 pending requests. At 10,000 requests, this local run measured incoming counts at approximately **5.85 ns indexed / 21,722 ns scanned**, and idle expiry checks at **13.18 ns indexed / 14,280 ns scanned**. These short diagnostic runs establish scaling behavior; they are not server TPS guarantees or CI timing assertions. Outgoing lookup was already indexed before this overhaul. Raw measurements are in [verification/benchmarks.json](verification/benchmarks.json).

See [ARCHITECTURE.md](ARCHITECTURE.md) for service boundaries and concurrency contracts, and [CONTRIBUTING.md](CONTRIBUTING.md) for formatting, linting, coverage, and benchmark commands.

## Reproducing checks

```bash
./gradlew clean build verifyApiLinkage
python3 scripts/api-matrix.py

# Discover available builds without starting servers:
python3 scripts/compatibility.py

# Launch disposable local servers after explicitly accepting their EULA:
python3 scripts/compatibility.py --startup --accept-eula \
  --java21 /path/to/java21/bin/java --java25 /path/to/java25/bin/java

# Gameplay clients use minecraft-protocol 1.68.0; full clients also use mineflayer 4.39.0.
# Install them outside the repository and set NODE_PATH to that node_modules directory.
NODE_PATH=/path/to/node_modules python3 scripts/two-player.py paper 1.21

# Optional test economy / placeholder verifier, excluded from the release JAR:
./gradlew serverTestJar
```

`two-player.py --extra-plugin PATH` accepts official dependency JARs in the disposable server directory. Use `--integrations` with Vault, PlaceholderAPI, and `build/verification/ZenTPAVerifier-1.0.0.jar` to check live placeholders and currency charges. For the 26.3 suite, set `ZENTPA_FULL_CLIENT=1`, select `--client-version 26.1`, and supply the ViaVersion/ViaBackwards JARs. `scripts/verification-summary.py` collects results after the matrices and gameplay suites finish.

For clean builds without deleting server evidence, use `-PbuildOutput=/tmp/zentpa-check`. CI builds/tests with both JDKs and runs the API matrix.

Folia requires compatible versions of every optional dependency and economy provider. Later Minecraft versions beyond 26.3 are unverified.
