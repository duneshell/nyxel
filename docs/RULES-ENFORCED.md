# Rules and how each is enforced

Owner-edited only (protected path). `check` names are gate checks (`tools/gate.sh <check>`), `reviewer-only`, or `planned:<stage>` (the check does not exist yet; `tools/gate.sh coverage` prints how many rows are planned). The last column says which rule of `docs/RULES.md` a row implements; R5-R8 and G* come from the plan, not from RULES.md yet.

| id | rule | check | where | RULES.md |
|---|---|---|---|---|
| R1 | Picture identical to vanilla; tolerance 0 | planned:stage-4b, reviewer-only | vanilla-oracle tests, harness `/nyxelshot` parity; until then every PR touching rendering lists it in USER-CHECKS.md | Rule 1 |
| R2 | Draw and compute as little as possible | costs | `tools/gate.sh costs`: GPU passes, buffers, threads per file may not exceed `analysis/cost-baseline.txt` unless the file is justified in `docs/COSTS.md` | Rule 1 |
| R3 | Every cost justified by a measured number | costs, reviewer-only | `docs/COSTS.md`; reviewer checks the numbers | Rule 1 |
| R4 | Every feature on by default | planned:stage-2 | unit test over `Feature` defaults (class does not exist yet) | Rule 1 |
| R5 | Fixes are general: no block, mod, server or player names; no `toString()` matching; no block identity checks | banned | `tools/banned-patterns.txt` ids `R5-*`, counts only fall | plan |
| R6 | No silent failure: no `@Overwrite`, `require = 0`, empty or blanket `catch` | banned | ids `R6-*`, counts only fall | plan |
| R7 | One class starts threads; workers touch no world or GL | banned, planned:stage-5 | `R7-thread` count only falls; ArchUnit rules come with Stage 5 | plan |
| R8 | Every lesson and fix-list row gets a status | ratchet | `unstatused` in `analysis/ratchet.txt` only falls | plan |
| G1 | Protected paths change only with the owner's approval | protected | `tools/gate.sh protected`, CI job `protected-paths`, CODEOWNERS | plan |
| G2 | A `fix(` commit ships a test that fails before and passes after | redgreen | `tools/red-green.sh` | plan |
| G3 | Tests, assertions, suppressions, baselines never get worse; `@Disabled` and `assume*` banned | ratchet, banned | `tools/ratchet.sh`, ids `G-*` | plan |
| G4 | Every check has a fixture it rejects | selftest | `tools/gate-tests/run.sh` | plan |
| G5 | The tree compiles and tests pass | compile, tests | Gradle | plan |
