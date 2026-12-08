# Stage 1b: formatting

Branch `claude/stage-1b-format`, **stacked on `claude/stage-1-lwjgl3` (PR #14)**, which is stacked on `claude/p0-6-8` (PR #13). Merge in that order. `tools/gate.sh full`: ok. Nothing visible changes; **not verified in game** (a formatter does not change semantics, but no client was run).

- Commit 1: `com.diffplug.spotless` 8.12.0 in the root build, `googleJavaFormat("1.30.0").aosp()` and `removeUnusedImports()` over `ornithe/src/**/*.java`; `check` depends on `:spotlessCheck`. Version 1.30.0, not 1.28.0: the Gradle daemon runs on JDK 25, which Spotless refuses below google-java-format 1.30.0.
- Commit 2: only the reformat (346 files). Its hash is in `.git-blame-ignore-revs` (commit 3).
- Not done: `spotlessCheck` is not in `tools/gate.sh` (protected path). Owner line: add `./gradlew :spotlessCheck` to the `compile` check or a new `format` check.
- Not verified: `tools/headless-test.sh` does not exist in this repo, so no harness run.
