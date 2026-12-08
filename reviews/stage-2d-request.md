# Stage 2d (import only): Pylon into `platform/`

Branch `claude/stage-2d-platform`, **stacked on `claude/stage-2c-workarounds` (PR #17)** -> #16 -> #15 -> #14 -> #13. `tools/gate.sh full`: ok (the gate does not scan `platform/`). **Only step 1 of 6 is done.**

## Done
- `platform/`: Pylon v0.3.2, commit `f0e0b00bc88701ffc97673bfc41ff6d898875e1f` (notdevcody/pylon, cloned with the session's read-only git proxy), copied unmodified (`git archive`), `LICENSE.md` (LGPL-3.0) kept. 103 Java files, 8,987 lines, plus its `build-logic` (Kotlin Gradle plugin, LWJGL baking).
- Provenance note in `platform/README.md`, credit in `CREDITS.md`.
- Found: Pylon bundles **LWJGL 3.4.3**. Stage 1 compiles against 3.4.1; bump `lwjgl3` in `ornithe/build.gradle.kts` to 3.4.3 (not done here, to keep this PR an import).

## Not done (and why)
- **The imported project was never built.** `cd platform && ./gradlew build` failed on dependency resolution: Maven Central answered HTTP 429 (the proxy's rate limit) for the Kotlin DSL, Shadow and plexus artifacts, over six retries across ~6 minutes. It is not wired into the Nyxel Gradle build either.
- Steps 2-6 of Stage 2d: trimming (Forge/FML, launchwrapper, Java agent, macOS), the six `fix(platform):` commits with tests, the `PlatformHandles` API replacing `PylonGl` reflection, one-jar shipping with `provides: ["pylon"]`, and the gate lines for `platform/src` (protected paths: owner line needed later).
- The wording "the game starts with only the Nyxel jar" is not met: Nyxel still depends on upstream Pylon (`fabric.mod.json`).
