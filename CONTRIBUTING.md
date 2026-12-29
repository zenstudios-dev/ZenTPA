# Development

Use the Gradle wrapper with Java 21 or 25. Production bytecode remains Java 21 and the minimum compile API remains Paper 1.21. Minecraft 26.x servers require Java 25. Node.js is only needed for the optional external gameplay clients.

```bash
./gradlew spotlessApply                  # Explicitly format source and Gradle scripts
./gradlew spotlessCheck                  # Read-only formatting validation
./gradlew clean build verifyApiLinkage   # Tests, lint, coverage, packaging and API checks
./gradlew benchmark                      # Optional JMH measurements; no timing assertions
./gradlew serverTestJar                  # Separate test-only economy/placeholder verifier
```

Normal `check` and `build` do not rewrite source files. Spotless uses pinned Google Java Format and ktfmt versions. All Java source sets compile with `-Xlint:all -Werror`. SpotBugs analyzes production classes at maximum effort and medium confidence. JaCoCo reports live under `build/reports/jacoco/`; other reports are in `build/reports/tests/` and `build/reports/spotbugs/`.

Keep application and domain logic independent of Paper and SQL. Add interfaces only at real platform boundaries and inject clocks or services rather than looking up a plugin singleton. Test time-dependent behavior by advancing a fake clock or scheduler, not by sleeping. Add concurrency tests for shared-state transitions and use real temporary databases for persistence ordering and corrupt-row handling.

Formatting and bug detection serve different purposes. Fix compiler and SpotBugs findings. An unavoidable false positive needs a narrowly scoped annotation with a concrete justification. Current suppressions document intentionally shared constructor-injected services and immutable Adventure components; there is no general findings baseline.

Keep plugin data and user-facing commands compatible unless a deliberate migration is specified. Preserve the invariant that failed teleports never charge and late callbacks cannot affect replacement operations. Do not block one region waiting for another. Database writes must enter the single writer in transition order.

The release artifact contains `paper-plugin.yml`, never a production `plugin.yml`. Optional dependencies need explicit Paper load/classpath declarations. Test-only fixtures use their own Paper descriptor and Brigadier registration; they must stay out of the production JAR.

See `COMPATIBILITY.md` for API/server matrices and the six gameplay endpoint suites. To keep their downloaded servers and evidence while doing a clean build, use `-PbuildOutput=/tmp/zentpa-check`.
