# Stage 0b: hard gates

## What changed
`tools/gate.sh fast|full|<check>` is the single entry point (hooks, pre-commit, pre-push, CI call it). Checks:
- `banned`: `tools/banned-patterns.txt` over `ornithe/src` (`@Overwrite`, `require = 0`, `defaultRequire` 0, empty catch, `catch (Throwable`, block-name literals, `toString()` matching, block identity checks, thread starts, `@Disabled`, `assume*`, NOSONAR). Counts may not exceed `analysis/banned-baseline.txt`.
- `costs`: files with more `glDraw*`/`glDispatch*`/`glBufferStorage|Data`/thread sites than `analysis/cost-baseline.txt` fail unless listed in `docs/COSTS.md`.
- `protected`: protected paths changed vs merge-base fail unless `OWNER_APPROVED` (CI sets it from the label `owner-approved`).
- `coverage`: every `## Rule N` in RULES.md has a row in `docs/RULES-ENFORCED.md`; every row's check exists, is `reviewer-only` or `planned:<stage>`.
- `compile`, `tests`: Gradle.
- `ratchet` (`tools/ratchet.sh`): test count, per-file assertions, suppression count, rows without status, and baselines (may not rise vs merge-base, no new entries).
- `redgreen` (`tools/red-green.sh`): each `fix(` commit needs test files that fail on the parent and pass on the commit.
- `selftest` (`tools/gate-tests/run.sh`): 31 cases, one fixture per rule, plus clean controls.

Also: `.claude/settings.json` (deny rules, PostToolUse `fast`, Stop `full`), `.githooks/`, `.github/workflows/ci.yml`, `CODEOWNERS`, `docs/RULES-ENFORCED.md`, `docs/COSTS.md`, SODIUM-LESSONS and FIX-LIST copied to `docs/`, `PROGRESS.md`, `USER-CHECKS.md`.
No source code changed.

## Verified
- `./gradlew :ornithe:1.8.9:assemble`: success, `nyxel1.8.9.jar` (JDK 25).
- `tools/gate.sh full`: ok (15 s warm), including all 31 self-test cases. The self-test found one real bug in my first version (awk `NR==FNR` with an empty baseline), fixed in the same series.
- `.github/workflows/ci.yml`: parses as YAML. It has never run on GitHub.

## Left out or not verified
- Planned, not built (no test source set, no JUnit, no harness exists): spotless, ArchUnit (R7 only has the thread-start count), PIT, coverage ratchet, harness, parity, `Feature` default test (R4). They are `planned:` rows in RULES-ENFORCED.md.
- `red-green.sh` was only tested with a stub test command (`RG_TEST_CMD`), not with Gradle/JUnit; compile errors in the parent count as "fails".
- Not done: Gradle-run PostToolUse/Stop hooks in a fresh Claude session; hook behaviour unverified.
- Actions are not pinned to SHAs (Stage 6d).
- R1 is reviewer-only. `../nyxel-original` does not exist, so nothing needing it was done.
- Limits: deny rules cannot stop shell edits (`sed -i`); CI plus branch protection are the real barrier. `OWNER_APPROVED` and `RG_TEST_CMD` are env switches; they matter only if the CI workflow (protected) is altered.
- Baselines are by file path; Stage 3 moves will need an owner-approved update of `analysis/cost-baseline.txt`.
- The local gate skips `protected` only while `tools/gate.sh` is absent on the base (this bootstrap); CI does not skip, so this PR needs the `owner-approved` label.

## Risks
Hooks run `compile` on every edit and `full` on stop; a red gate blocks the session by design.

## Commits
- 3d1f00f docs: add SODIUM-LESSONS and FIX-LIST
- dc6537b build: gate script, ratchets, red-green, self-tests, baselines
- 41e67e0 build: hooks, CI, CODEOWNERS, Claude deny rules
- ce36273 docs: PROGRESS and USER-CHECKS
