# Progress

## Done
- Stage 0: `./gradlew :ornithe:1.8.9:assemble` builds `nyxel1.8.9.jar` (JDK 25; 39 s cold with caches). Repo is min31.
- Stage 0b: gates (see `reviews/stage-0b-request.md`).

## Next
- Owner reviews and merges Stage 0b, then sets the GitHub settings in `USER-CHECKS.md`.
- Then FIX-LIST P0/P1 (plan: right after Stage 1), Stage 1 onwards.

## Open problems
- Planned checks that do not exist yet (named `planned:` in `docs/RULES-ENFORCED.md`): spotless, ArchUnit, PIT mutation score, coverage ratchet, harness, parity, `Feature` default test. No test source set or JUnit exists in the repo (0 tests).
- `../nyxel-original` does not exist: Stage 4 (restore Bench/Shot/Diff/Parity) and the DECISIONS.md/postmortem material need another source.
- `docs/RULES.md` has only Rule 1. Plan rules R5-R8 are enforced but not written there; the owner should add them in his own commit.
- Debt recorded as baselines in `analysis/` (may only shrink): `@Overwrite` 1, `require = 0` 395, `catch (Throwable)` 346, empty catch 99, block literals 18, block identity checks 9, thread starts 31, 55 files with GPU-pass/buffer/thread sites, 7 suppressions, 593 lesson/fix rows without status.

## Found, not fixed
- Environment only: Gradle's daemon-JVM criteria need JDK 25; the cloud container has 21, so JDK 25 was supplied from an upload and registered in `~/.gradle/gradle.properties` (not in repo).

## Metrics
| | |
|---|---|
| Java files | 372 |
| Tests | 0 |
| Gate (`tools/gate.sh full`, warm) | 15 s |
