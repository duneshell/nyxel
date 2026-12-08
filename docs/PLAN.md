# Nyxel: 5/10 → 9/10 — engineering pass

You are working in a Claude Code session on **Nyxel**, a performance engine for Minecraft 1.8.9 (Ornithe + Fabric, Java 25, runs on Pylon = LWJGL3 + SDL3). Repo root = the current directory (the "min21" tree, ~60k lines in `ornithe/src/main/java/dev/apex`). The older, larger tree is at `../nyxel-original` (reference only, never build it).

Your job is not new features or new optimisations. It is to make the codebase **verifiable, structured and reviewable** without changing what the game draws or how fast it draws it.

## Order of work (overrides the stage numbers)

Done: Stage 0b (gates, #2), Stage 0c (tests, #3), fix-list P0 (#4), ratchet baseline (#5), P1.3–P1.6 (#6; P1.1/P1.2 not reproduced), GPL-3.0-or-later relicense (#7), P1.22–P1.26, the proof tools (oracle; P1.24 replay and kind oracles) and P1.27. Then, in this order:
1. P0.6–P0.8 (shader `const` arrays, unaligned entity vertex attributes, empty-VAO draws: blank world or garbled entities on real drivers).
2. Stages 1, 1b, 2, 2c, 2d, 3 as numbered; one PR per stage, each branched from the previous stage's branch, `gate full` green, nothing visible changes.
3. PR.5–PR.10 (need the in-game bench).
4. Remaining P1 items.
5. P1.24 rest (open rows P1.24.1–P1.24.6, P1.27.1) and the picture parity harness.
6. Stage 8b, OneClient compatibility, is the first compatibility target; then Stage 9 (after Stage 8), where 9a (the Forge build) comes after 8b. Closed clients stay out of scope.

## Principle: vanilla is the reference

Proposed text for `docs/RULES.md` (the owner adds it in his own commit; protected path):

> **Rule 2: vanilla is the reference.** Nyxel may compute anything its own way and skip any work, as long as the result is identical to vanilla's for the same input. Identity is proven by oracle tests (vanilla's own code from the game jar vs Nyxel's, same inputs, outputs compared exactly, with randomised property tests) for computed data, and by the parity harness (pixel diff against vanilla) for the final picture, never by eye. Anything not yet proven stays as it is until it can be tested; anything that fails is fixed or removed. Where another mod changes vanilla's code for an object, Nyxel falls back to vanilla's path for that object.

Consequences for every session:
- Do not remove a working speed feature only because it *might* differ from vanilla. Write the oracle test or parity scenario for it; keep it if it passes, fix or remove it if it fails, with the failing case in the commit.
- Do not add a new shortcut without its oracle test or parity scenario in the same PR.
- Until the owner adds Rule 2, treat it as binding anyway. After it lands, add its row to `docs/RULES-ENFORCED.md` (checks: `oracle`, `parity`).

## 0. Non-negotiable process (the reason this pass exists)

The project's root failure is changes that were never compiled or measured (47 of 179 PATCHES entries say "parse-checked only"). You must not repeat it.

1. **Before stage 1**: run `./gradlew :ornithe:1.8.9:assemble` (and `build`). If it does not build, or you have no network/JDK to build, **stop and report exactly why**. Do not write code you cannot compile.
2. **After every stage**: full build + all tests green, then `git commit -m "stage N: <what>"`. Never start a stage on a red build. Never commit red.
3. **Refactor commits change no behaviour.** Same GL calls, same order, same defaults, same fallbacks. If you find a bug, write it into `PROGRESS.md` under "Found, not fixed" and fix it in a separate, clearly labelled commit at the end.
4. **Never write "parse-checked only", "should work", or claim a gain you did not measure.** Things you cannot verify (GPU, picture, fps) go into `USER-CHECKS.md` as exact steps for the owner.
5. **Keep `PROGRESS.md` updated after every stage** (done / next / open problems / metrics), so a fresh session can resume from it if this one runs out of context. Read it first if it already exists.
6. Read `docs/RULES.md` first. It stays in force: picture identical to vanilla, every feature on by default, every cost justified.
7. **A real headless test harness exists** (it launches the client, loads a world and reads logs/crashes): `tools/headless-test.sh` (adjust path if different). Run it at the end of every stage, after the build and tests. A stage whose harness run crashes, logs new errors, or reports a feature as failed is not done. Use the same harness for Stage 6's parity job.
8. Style: minimal code, no new dependencies except those listed here. Comments only where a non-obvious trick needs one line of *why* (target: a few hundred lines total, never narrations of *what*).
9. **Small commits, separate review.** Work on a branch per stage (`stage-N-<name>`), never on `main`. Inside a stage, commit in small steps that each do exactly one thing (aim ≤ ~200 changed lines of logic; pure moves/renames may be larger but must contain nothing else). When a stage is done, write `reviews/stage-N-request.md`: what changed, why, how it was verified (build/tests/harness output), risks, and the list of commits. **You never review or merge your own stage.** The owner runs a separate reviewer session (`REVIEWER-PROMPT.md`); only after its verdict is APPROVE, and its findings are fixed, may the branch be merged. Fix review findings in new commits, never by rewriting history.

## Stage 0b — Hard gates (installed before any other code change)

Goal: code that breaks the owner's rules cannot reach `main`, whoever writes it (human, this session, a sub-agent). Prompts are not enforcement; only these gates are. Build them first, on branch `stage-0b-gates`, and get them reviewed and merged before Stage 1.

**One gate script.** `tools/gate.sh fast|full` is the only entry point; hooks, pre-commit and CI all call it, so nothing can be checked in one place and skipped in another. `fast` (seconds): spotless, compile, ArchUnit, banned patterns, protected paths, rule coverage. `full`: `fast` + all tests + ratchets + red-green + mutation testing + harness + parity. Exit code non-zero on any failure, with one line per failure saying which rule and which file.

**The owner's rules, each with a check.** Copy every rule from `docs/RULES.md` into `docs/RULES-ENFORCED.md` as a table `id | rule | check | where`. `tools/gate.sh` fails if any rule in RULES.md has no row or its check does not exist. A rule nobody can check is written as "reviewer-only" and goes into the reviewer prompt; there must be few of these. At least:
- **R1 picture identical to vanilla:** vanilla-oracle tests (Stage 5) and harness screenshot parity (Stage 4b) with tolerance constant **0**, defined once in a protected file. Until the harness exists, R1 is reviewer-only and every PR that touches rendering lists it in `USER-CHECKS.md`.
- **R2/R3 draw as little as possible, every cost justified:** `docs/COSTS.md` lists every GPU pass, buffer, thread and per-frame CPU job with its measured cost and why it is needed. A check finds GL passes (`glDraw*`, `glDispatch*`), `new Thread`/executors and `glBufferStorage`/`glBufferData` call sites and fails on any site not listed there.
- **R4 every feature on by default:** a unit test asserts every `Feature` default is on; no option may exist whose only effect is to disable a fix.
- **R5 fixes are general:** banned in render, mesh and cull code: string literals naming blocks, mods, servers or players (`"minecraft:`, `Block{`, `hypixel`, …), `toString()` comparisons, and identity checks against single block instances; use block classes or properties. Allow-list file is protected.
- **R6 no silent failure:** banned: `require = 0`, `defaultRequire` 0, empty `catch`, `catch (Throwable)` that does not log and call the subsystem's failure guard, `@Overwrite`.
- **R7 threading:** ArchUnit: worker packages may not reference `ClientWorld`, `World`, `Minecraft`, GL classes; only one class may start threads.
- **R8 every lesson handled:** every row of `docs/SODIUM-LESSONS.md` and `docs/FIX-LIST.md` must have a Status (`checked`/`fixed`/`not applicable` with test name, commit or reason) by the end of Stage 5b; before that, the count of rows without status may only go down.

**Ratchets (nothing may get worse).** `tools/ratchet.sh` compares the branch with its merge-base on `main` and fails if any of these got worse: number of test methods; number of assertions in each changed test file; line coverage; PIT mutation score; count of `@SuppressWarnings`, `@Disabled`, `assume*`, `// NOSONAR`-style markers (must not rise; `@Disabled` is banned outright); entries in every baseline (Infer, NullAway counts, sentrux, `analysis/*`) (may only shrink); rows without status (R8). Numbers live in `analysis/ratchet.json`, rewritten only by the script and only downward.

**Red-green proof.** For every commit whose subject starts with `fix(`, CI checks out the parent commit, applies only the commit's test files, and requires those tests to **fail**; then requires them to pass on the commit. A fix whose test passes on the old code is rejected. Script: `tools/red-green.sh`.

**Mutation testing.** PIT on `core` and every pure package: build fails below the score in `analysis/ratchet.json` (start at the measured value, ratchet up). This catches tests that pass whatever the code does.

**Protected paths.** `docs/RULES.md`, `docs/RULES-ENFORCED.md`, `tools/`, `.github/`, `.githooks/`, `.claude/`, `analysis/`, the ArchUnit and banned-pattern rule files, the parity tolerance file, `CODEOWNERS`.
- `.claude/settings.json`: permission `deny` for Edit/Write on all of them, and for `git commit --no-verify*`, `git push --force*`, `git push * main`, `git config core.hooksPath*`, `git reset --hard*`, `rm -rf .git*`.
- CI job `protected-paths`: fails if a PR changes any protected path, unless the PR carries the label `owner-approved` (only the owner has the permission to add labels).
- `CODEOWNERS`: the owner for every protected path; branch protection requires code-owner review (listed in `USER-CHECKS.md`).
- The only way to change a rule: the owner edits RULES.md and RULES-ENFORCED.md in his own commit. Agents propose rule changes in `reviews/rule-proposals.md`, nowhere else.

**Hooks (run without anyone deciding to run them).**
- Claude Code `PostToolUse` on Edit/Write: `tools/gate.sh fast` for the changed project; its failures are fed back.
- Claude Code `Stop` hook: `tools/gate.sh full`; while it fails, the session may not end (exit code 2 returns the failure to the model).
- `.githooks/pre-commit`: `tools/gate.sh fast`; `pre-push`: `tools/gate.sh full`.
- CI on every push and PR: `tools/gate.sh full` plus `protected-paths`. This is the barrier that cannot be bypassed: add to `USER-CHECKS.md` that the owner must enable branch protection on `main` with these jobs required, code-owner review required, no bypass, including administrators.

**Order of introduction.** Rules that the current code already breaks (it does: see `docs/FIX-LIST.md`) start as a recorded baseline in `analysis/` that may only shrink, so the build is green on day one and every fix makes the number smaller. No new violation can be added.

**Self-test.** For each check, add a tiny fixture under `tools/gate-tests/` that violates it, and a test asserting the gate rejects it (one fixture per rule: a `toString()` block match, an `@Overwrite`, an empty catch, a deleted test, a raised suppression count, a fix commit whose test passes on the parent, an edit to RULES.md without the label). A gate that has never been seen to fail is not trusted.

## Stage 1 — Compile against LWJGL3 instead of strings

Today ~1,270 call sites call LWJGL3 through `MethodHandle` fields looked up by string (`h("GL45C", ...)`), with a private `h()` helper copied into ~22 files. Replace them with direct calls.

- Find the LWJGL version Pylon bundles (inspect the Pylon jar / its `libs.versions.toml`; expected 3.4.x). Add `org.lwjgl:lwjgl`, `lwjgl-opengl`, `lwjgl-sdl` at that version as `compileOnly`, placed **after** Minecraft's LWJGL2 on the compile classpath. Print the classpath once to confirm order.
- With `javap`/`unzip -l`, list FQCNs present in **both** LWJGL2 and LWJGL3 jars. Rule: code may use from LWJGL3 only `org.lwjgl.opengl.*C` core classes, `org.lwjgl.system.*`, `org.lwjgl.sdl.*`, and LWJGL3-only extension classes. For any LWJGL3 method whose class name collides with an LWJGL2 class, keep one tiny shim `dev/nyxel/gl/Gl3Shim.java` (the only file allowed to use `MethodHandle`, all fields `static final`).
- If Pylon is on Maven (`https://maven.cloverclient.com/releases`, `pl.tomgirl:pylon`), use `modCompileOnly` and replace reflection into Pylon (`PylonGl`, `PylonDisplayMixin`, `Hitchless` surface/event filter) with direct calls where its API is public.
- Delete every now-unused handle field, `link()` boilerplate and `h()` copy.
- Done when: `grep -rn "MethodHandle\|Class.forName(\"org.lwjgl" src` matches only `Gl3Shim`.

## Stage 1b — Formatting (one commit, nothing else in it)

- Root `build.gradle.kts`: plugin `com.diffplug.spotless` (latest, 8.12.0 at time of writing); `spotless { java { target("ornithe/src/**/*.java"); googleJavaFormat("<latest>").aosp(); removeUnusedImports() } }`. In `ornithe/build.gradle.kts`: `tasks.named("check") { dependsOn(":spotlessCheck") }`.
- If google-java-format fails on the Gradle daemon's JDK, use `palantirJavaFormat()` instead and note it.
- Run `spotlessApply`, build, tests, harness. Commit only the reformat: `format: google-java-format AOSP`. Then add its hash to `.git-blame-ignore-revs` in a second commit.

## Stage 2 — One failure guard per subsystem

Today: ~379 `catch (Throwable|Exception)` blocks, many setting a private `failed`/`broken` flag. Replace with:

```java
public enum Feature { TERRAIN, HITCHLESS, LEGION, NET_LERP, CHUNK_DIGEST, PARTICLE_FORK, /* one per subsystem */ ;
    volatile boolean dead;
    public boolean live() { return !dead && /* its config switch, if any */ true; }
    public void fail(Throwable t) { if (!dead) { dead = true; Nyxel.LOG.warn("{} disabled, falling back to vanilla", this, t); } }
}
```

- Each subsystem's entry points: `if (!F.live()) return vanilla; try { ... } catch (Throwable t) { F.fail(t); return vanilla; }`. Exactly one such catch per entry point, not per helper.
- Remove inner catch-alls that only hid errors. Keep narrow catches of specific exceptions that are real control flow (file not found etc.).
- At startup and in a `/nyxel status` client command, print each feature: live / off by config / failed (with first stack line).
- Done when: catch-alls outside `Feature`-guarded entry points = 0 (count and record in PROGRESS.md).

**No silently skipped mixins** (min22 found six mixins that never loaded, unnoticed for many builds):
- 403 of 474 injectors use `require = 0`, so a missed target is silently skipped. Remove `require = 0` everywhere except injectors that are genuinely optional (e.g. other mods' classes); each kept one gets a one-line reason. Keep `"required": true` in the mixin config.
- `GlHookPlugin.postApply` records every applied mixin; at the end of startup compare against the config list and against `MixinEnvironment.getCurrentEnvironment().audit()` results. Any mixin or injector not applied is reported by `Feature`/`/nyxel status` and makes the headless harness and CI fail.
- Unit/ArchUnit check: no nested, anonymous or enum-switch classes inside `dev.nyxel.mixin` (they break at `JAVA_8` compatibility level); lambdas are fine.

**Kill switches and crash rollback** (same stage, separate commits):
- Every `Feature` can be turned off without a rebuild: its config switch (if it has one) **and** `-Dnyxel.off=TERRAIN,LEGION` (comma list, any feature). Defaults stay all on.
- Crash rollback, like a canary that rolls itself back: at launch write `config/nyxel-session.lock` listing the live features; delete it on clean shutdown. If the lock still exists at the next launch, the last session crashed: log it, and for that one launch disable the features that were introduced or changed in the current version (keep a `Feature.since` version field), print which in `/nyxel status`, and re-enable them on the launch after if this one exits cleanly. Never disable anything silently.
- Unit-test the lock logic in `core` (clean exit, crash, crash twice, unreadable file).

## Stage 2c — Driver workarounds (modelled on Sodium's `compatibility/` package)

Reference: Sodium's `common/src/boot/java/net/caffeinemc/mods/sodium/client/compatibility/` (clone `https://github.com/CaffeineMC/sodium`, read only; Polyform Shield licence, so copy the design, not the code).

- `dev.nyxel.compat.Workarounds` with `enum Reference`. Every entry has javadoc: the bug, affected vendor/driver/OS, the evidence (issue link or measurement), and what Nyxel does instead.
- Detection once at startup, **before the GL context exists** (drivers read env variables at context creation): GPU vendor and driver version from `/sys/class/drm/card*/device/vendor`, `glxinfo`-free probing where possible, OS; finalise after context creation from `GL_VENDOR`/`GL_RENDERER`/`GL_VERSION`. Rest of the code only calls `Workarounds.on(Reference.X)`.
- One log line listing applied workarounds, plus a section in `/nyxel status`. Each can be overridden with `-Dnyxel.workaround.<name>=false`.
- Move all environment-variable handling out of `Overdrive` into this package, so driver settings live in one place.
- **First entry, `NVIDIA_THREADED_OPTIMIZATIONS_BROKEN`:** Nyxel currently sets `__GL_THREADED_OPTIMIZATIONS=1` on Linux. Sodium sets it to `0` because that driver mode is its top documented cause of crashes and severe slowdowns with Minecraft (Sodium issue #1486). Change: never set it to 1; if the user has not set it and the GPU is NVIDIA, set it to `0`; if the user set it, leave it alone and log that. Record this in `docs/DECISIONS.md` with the evidence; it may only be re-enabled with a measured NVIDIA gain.
- Keep the existing Mesa paths (`mesa_glthread` on native Mesa, not on Zink; Zink descriptor/present settings) as entries in the same enum, each with its measured justification from PATCHES (e.g. item 11), or mark "unmeasured" honestly.
- Unit tests in `core` for the decision logic (vendor/OS/driver/user-override → set of workarounds).

## Stage 2d — Own the platform layer (fork Pylon into the repo)

Decision (owner): Nyxel does not depend on an external Pylon. The window, input, GL context and present are the heart of the renderer, so Nyxel owns that code. Evidence: `docs/PYLON-AUDIT.md` (design sound, ~1–5 µs per frame; risks are Nyxel's private-field coupling, an unbounded version range, and five small Pylon bugs).

**1. Import (one commit, no changes):**
- Clone `https://github.com/notdevcody/pylon` at its latest release tag (or `main` if none), record the exact commit hash.
- Copy it into a new Gradle subproject `platform/` unmodified: same package names, same files, its `LICENSE.md` (LGPL-3.0) kept in `platform/`. Commit: `chore(platform): import Pylon <hash> unmodified (LGPL-3.0)`.
- `platform/README.md`: where it came from (repo, hash, author), that it is LGPL-3.0, and that Nyxel maintains it from here on. Credit the original author in Nyxel's README and CREDITS.md.

**2. Trim (separate commits, each still building and running):**
- Keep only what Ornithe 1.8.9 needs on Linux and Windows: the Fabric/Ornithe entry, `DisplaySdl` and the window/input classes it uses, `GlSurface`, the LWJGL2 API shims Nyxel calls, and the build step that bakes LWJGL2 methods (`BakeLwjglTask` and patches) while Nyxel still compiles against the LWJGL2 API.
- Remove: Forge/FML and launchwrapper support, Java-agent mode, game patches for other Minecraft versions, pre-1.6 code. macOS: remove its special paths and document "macOS unsupported" in `docs/DECISIONS.md`.
- Record before/after line counts in the PR.

**3. Fix (one `fix(platform):` commit each, red-green tests where the logic can be tested without a window):**
1. `pollEvents` ignores events whose window id is not the game window. Then delete Nyxel's process-wide SDL event filter.
2. Keyboard/mouse event views stay valid after `Display.destroy()` + `create()`.
3. A vsync request made before `create()` is remembered; a failed `SDL_GL_SetSwapInterval` is logged, not thrown.
4. `ContextCapabilities.OpenGL46`.
5. `getDesktopDisplayMode` rounds the refresh rate (it casts with `(int)`, 74.97 Hz becomes 74).
6. When the 3.2 compatibility context request falls back to 2.1, log one clear warning naming the GPU and driver.

**4. A real API instead of reflection:**
- Add a small public class in `platform` (e.g. `PlatformHandles`) that exposes the SDL window, the GL context and the surface, and lets Nyxel set context attributes (flags, MSAA) before creation.
- Nyxel uses that API; delete every reflective field read (`PylonGl` `surface`/`context`/`window`). Mixins into the platform code become plain code changes in `platform/` or `require = 1` injections.
- Move all of Nyxel's remaining SDL calls into `platform/`. Rule (banned pattern, later ArchUnit): outside `platform/`, nothing references `org.lwjgl.sdl.*`.
- List every SDL call made off the game thread and keep only those Linux/X11 and Windows allow; record them in `docs/DECISIONS.md`.

**5. Ship one jar, no external dependency:**
- Nyxel bundles `platform` (jar-in-jar or merged into the Nyxel jar, whichever Ornithe/Fabric loads before the game window opens; measure that it does).
- `fabric.mod.json`: remove the `pylon` dependency. The platform mod `provides: ["pylon"]` so mods that require Pylon still load; if the player also installs upstream Pylon, the loader must fail with a clear duplicate-mod message, never load both.
- The LGPL text and a link to the source of `platform/` ship inside the jar and in README.

**6. Gates (owner commit, protected paths):** add `platform/src` to `GATE_SRC` scanning, baselines for it, and `platform` tests to `tools/gate.sh full`. Tell the owner exactly which lines to change; do not edit protected paths yourself.

Done when: the game starts and plays with only the Nyxel jar installed (harness, not by hand), every fix above has its test, no reflection into platform classes remains, and `platform/` builds under the gates.

## Stage 3 — Structure

- Rename package `dev.apex` → `dev.nyxel` everywhere (sources, `apex.mixins.json` → `nyxel.mixins.json`, `fabric.mod.json` entrypoints, refmap names, docs). Rename `Apex*` classes to `Nyxel*`.
- Split `misc/` (113 files) into subsystem packages, e.g. `frame/ terrain/ entity/ net/ particle/ gui/ font/ audio/ input/ gl/ world/ util/`. Choose by what each class serves; record the mapping in PROGRESS.md.
- No class over 800 lines. Split `Hitchless` (~5.1k), `Terrain` (~3.2k), `Legion` (~2.2k), `HitchShadow`, `Tableau`, `LazyState`, `ScanOut`, `EntityEngine` along real seams (e.g. presenter / frame generation / GL setup / fallback). Pure moves of code, no rewrites.
- Mixins become thin: collect arguments, call into the subsystem, return. Target ≤30 lines of logic per mixin; move the rest into the subsystem class.
- `@Redirect` → MixinExtras `@WrapOperation` (already a dependency) where the semantics are identical. List any you could not convert and why.
- **Names that explain themselves.** Rename cryptic subsystem classes to what they do (e.g. `Hitchless` → `FramePresenter`, `Legion` → `EntityInstancer`, `Tableau`, `ScanOut`, `Snap`, `Lead`, `Decor`, `Quiet`: decide from what the code actually does; record old → new in PROGRESS.md and in `docs/ARCHITECTURE.md`). Keep config keys and log prefixes stable, or migrate config keys with a read-old/write-new step.
- Every package gets a `package-info.java`: one paragraph on what the package does, which thread(s) its code runs on, and its entry points. Every public type gets one or two sentences of javadoc: what it does and its thread. ArchUnit (Stage 5) enforces both.
- Config: replace reflective `ApexConfig.get/set(getField)` with an enum of switches backed by a `boolean[]`, same keys, same file `config/nyxel.properties`, same defaults. README's switch count must match the enum (generate the README table from it or check it in a test).

## Stage 4 — Restore the verification tools (command-only, zero cost when idle)

The min cut deleted the tools that prove Rule 1 and the "identical picture" promise. Port them back from `../nyxel-original/ornithe/src/main/java/dev/apex` into `dev.nyxel.verify`:

- `ui/Bench.java` (`/nyxelbench`: fixed 30 s camera path, logs fps, p50/p99/worst frame time, terrain GPU time, cull stats to `config/nyxel-bench.txt`)
- `ui/Shot.java` (`/nyxelshot`: same view 3×, real pixel differences above the noise floor, PNGs to `config/nyxel-shots`)
- `ui/Diff.java`, `ui/Parity.java`, plus only the helpers they truly need.
- Adapt to current APIs; keep their original javadoc (it is good).
- Zero cost when not running: no per-frame work beyond one `static boolean` check; prove it by listing every hook they add.
- **Gap report: how far each subsystem is from its floor.** Optimality cannot be proven, but the distance to the hardware limit can be measured. Extend `Bench`:
  - **Per-pass timing:** GPU timer queries (`GL_TIME_ELAPSED` via query objects, read back a few frames later so nothing stalls) and CPU `System.nanoTime` around every subsystem pass (terrain cull, terrain draw, entities, particles, GUI, presenter, chunk upload, tick). Same zero-cost-when-idle rule: queries exist only while a bench runs.
  - **Work counters per frame:** visible faces/quads drawn, draw calls, bytes uploaded, chunks rebuilt, entities and particles rendered, allocations (`ThreadMXBean.getThreadAllocatedBytes`) and GC pause time (`GarbageCollectorMXBean`).
  - **Hardware speed, measured once per machine** (`/nyxelbench calibrate`, cached in `config/nyxel-calibration.json` with GPU, driver and Mesa/Zink version): microbenchmarks for triangles per ms at Nyxel's vertex format, draw calls per ms, upload MB per ms, and the cost of an empty frame (present + driver overhead).
  - **Floor per pass** = counted work ÷ calibrated speed (+ fixed cost for the frame floor). **Gap** = measured − floor, in ms and in percent.
  - Output: a gap table in `config/nyxel-bench.txt` and in the autotest `report.html`, sorted by gap in ms, with a line *"biggest remaining gap: <pass>, <x> ms (<y> % above floor)"*. Also report frame-time consistency (p50, p99, stddev) against the monitor's refresh interval, since past the refresh rate steadier frames and lower latency matter more than more fps.
  - Rule added to RULES.md: optimisation work targets the pass with the biggest gap; a pass within ~15 % of its floor (or within run-to-run noise) is "done" and needs a measured reason to touch again.
  - Document the method and its limits in `docs/PERFORMANCE.md` (floors are estimates from microbenchmarks; driver behaviour differs per GPU; the tick floor depends on what the server sends).
- Move the reasoning from `../nyxel-original/.../misc/NyxelTest.java` (what was built / not built and the measured percentages) into `docs/DECISIONS.md`. Do not restore the class.

## Stage 4b — Autotest: the game tests itself, nobody plays

Goal: every check in this plan runs without the owner touching or opening the game. One command, one report.

**Test mode in the mod** (`dev.nyxel.verify.AutoTest`, inert unless `-Dnyxel.autotest=<scenario.json>` is set; zero hooks otherwise):
- Creates or loads a singleplayer world from the scenario (seed, spawn, world type), then freezes it: `doDaylightCycle false`, fixed `/time`, clear weather, `randomTickSpeed 0`, `doMobSpawning false`, a fixed RNG seed where the game allows it.
- Runs steps from the scenario: teleport/look, wait N frames, place or summon things (`/summon`, `/setblock`, `/fill`, fireworks, TNT, particles), run `Shot` captures, run `Bench` segments, inject input through Pylon/SDL (key presses, mouse motion) and measure frames until the camera/HUD reacts.
- Writes `autotest/<run>/results.json` (per step: frame-time p50/p99/stddev, terrain GPU ms, cull stats, input-to-photon frames, `/nyxel status`, errors) and PNG captures, then exits with code 0, or 1 on any failed feature, crash, or error log line.
- Rendering with the window hidden must work (Minecraft draws to its own framebuffer); verify on the harness and document if a driver needs a visible window.

**Scenarios** (`autotest/scenarios/*.json`, at least): plains spawn; cave/ravine (occlusion); ocean + ice (translucency sorting); a village at render distance 16; an entity crowd (100 mobs, armour stands, item frames, signs, banners, chests); fireworks + TNT burst; GUI-heavy (inventory, chat spam, scoreboard, tab list); fast flight across new chunks (meshing/digest under load).

**Parity against true vanilla** (`tools/autotest.sh parity`): run each scenario twice in the same Ornithe instance, once **without the Nyxel jar** and once with it, same resolution/settings, capture at the same steps; compare with `Shot`'s noise-floor rule (a pixel counts only if it differs with vs. without Nyxel and not between two vanilla captures). Any real difference fails and saves the three images + a highlighted diff.

**Multiplayer without a real server** (`tools/autotest.sh mp`): start a local vanilla 1.8.9 server (download the official jar once into `tools/cache/`), connect the client plus 10–20 **mineflayer** bots (Node.js, supports 1.8) scripted to walk, sprint, jump, fight, and join/leave; run the crowd/combat scenarios over the network so NetLerp, Legion, entity culling and the chunk digest see real packets.

**Performance on the owner's GPU** (`tools/autotest.sh bench`): run all scenarios on the real GPU, hidden window, under both Zink and radeonsi (`MESA_LOADER_DRIVER_OVERRIDE=zink` vs default), 3 runs each, for the current build and the previous release jar; fail on p99 or per-pass GPU time worse than 3 % beyond run-to-run noise. Must work without systemd (plain shell script; document running it from cron or the GitHub self-hosted runner started from the owner's session).

**Report**: `autotest/<run>/report.html`, a single static file: pass/fail per scenario and check, diff images, frame-time charts against the previous release, Zink vs radeonsi table. CI runs `parity` and `mp` on llvmpipe; `bench` runs only on the owner's machine.

## Stage 5 — Pure core + tests

- Create a Gradle source set/module `core` with **no Minecraft or LWJGL imports**. Move into it the pure logic you can extract without behaviour change: NetLerp interpolation maths, AO maths, `Fork`, `DigestTable`, frustum/plane maths, any packing/encoding of vertices, the config enum. Minecraft-facing code calls core.
- Tests: JUnit 5 + jqwik (property-based). Minimum:
  - core maths vs a straightforward reference implementation (property tests over random inputs)
  - `Fork.parallelFor`: results identical to a sequential loop; exceptions propagate; helpers stop
  - vertex packing round-trips bit-exact
  - config: load/save round-trip, unknown keys ignored, defaults all on
- **Vanilla as the oracle** (differential tests). Reference design: Ferrocraft (`https://github.com/i098/ferrocraft`, MIT), `crates/oracle` and `java/oracle/Harness.java`, which run the real 1.8.9 client classes headless, remapped with Ornithe Calamus + Feather (the mappings Nyxel uses), with `Bootstrap.init()` registering every block and item without a window. Nyxel is Java on the same mappings, so no separate process is needed: in plain JUnit the named, **unmixed** vanilla classes from the Loom/Ploceus classpath are the oracle, and Nyxel's replacement code is called directly beside them.
  - `@BeforeAll` calls vanilla's bootstrap (use the Feather name the mixins already use). If the test classpath lacks the named Minecraft jar, add it from Loom's configuration; print the classpath once to confirm.
  - Where vanilla needs a world, write a minimal stub (block state, light, biome lookups over an array). Study Ferrocraft's harness for the approach. If any Ferrocraft code is copied, keep its copyright line and MIT notice in `THIRD_PARTY.md`.
  - Compare **exactly** by default (floats and doubles by raw bits). Any tolerance gets a comment saying why. Random inputs come from jqwik with a fixed seed, so failures reproduce.
  - Required parity tests, each against the vanilla method Nyxel replaces: **ChunkDigest** vs vanilla chunk-packet unpacking (random packets, every block state, light and biome byte equal); **CPU mesher** vs vanilla's block renderer over fixed and random sections in a stub world (same quads, positions, UVs, colours, light); **AO** vs vanilla's ambient-occlusion face calculation; **frustum/culling** vs vanilla `Frustum` (no box vanilla shows may be culled); **NetLerp** non-predicting path vs vanilla's entity position interpolation.
  - An oracle setup error, timeout or missing class is a test **failure**, never a skip.
- **Port, don't guess.** Every Nyxel replacement of vanilla behaviour names the vanilla method it replaces (javadoc `@see`) and has a parity test, or is listed under "Not parity-tested" in its subsystem README with the reason (GPU-only paths are covered by the headless harness and `/nyxelshot` instead).
- ArchUnit tests enforcing: `core` imports nothing from `net.minecraft`/`org.lwjgl`; only `Gl3Shim` uses `MethodHandle`; no class > 800 lines; mixin package depends only on subsystems, not the reverse; no `catch (Throwable)` outside guarded entry points.

## Stage 5b — Lessons from Sodium, Embeddium and Celeritas

`docs/SODIUM-LESSONS.md` (provided by the owner; copy it into the repo unchanged) lists 539 lessons from the bugs that Sodium (up to 0.5.11), Embeddium and Celeritas (which supports Ornithe 1.8.9) had to fix, from a review of all 2270 of their commits, each as a rule for Nyxel and the check that proves it. Each row cites the original commit; read it there when the description is not enough. All three are LGPL-3.0: read and learn freely, but write every check and fix yourself; copy no code. Do not read or use Sodium 0.5.12+ or 0.6+ code (Polyform Shield).

`docs/FIX-LIST.md` (also provided by the owner) is the audit of the current code against these lessons: concrete Nyxel bugs with file and line. Its P0 and P1 items are fixed right after Stage 1, before Stage 3 moves the files, re-checking every line reference first. The rest is fixed in this stage.

- For every row: find the Nyxel code it applies to. If Nyxel does that thing, add the check of the stated type (P/U/O/H/A/R, defined in the file) and fix Nyxel if the check fails, in a separate `fix(...)` commit that cites the row number (`Refs SODIUM-LESSONS 3.4`). If Nyxel does not do that thing, mark the row "not applicable (Nyxel does not …)" in a status column; do not add dead code.
- Runtime assertions (R) run in debug builds and in the headless harness only, never in release play, and cost nothing when disabled.
- Add a `Status` column to the table in the repo copy: `checked` (with the test name), `fixed` (with the commit), or `not applicable` (with the reason). The final report counts each.
- Priority order: section 3 (GPU memory and sync: these corrupt or crash), then 8 (threading), 2 (lifecycle), 1 (culling), 12 (vanilla parity), 4, 5, 9, 10, 11, 6, 7, 13.
- Rows marked *(medium)*: read the cited commit first; if the lesson turns out wrong or does not generalise, mark it `not applicable (lesson unclear: …)` instead of guessing.
- Many rows overlap in what they check. Write one test that covers several rows where it can, and list every row it covers in its Status cell.
- Work section by section, one commit series per section. Do not try to finish all rows in one session; record progress in the Status column so the next session continues where this one stopped.
- Where a lesson reveals a real bug in Nyxel, add a regression test that fails on the old code and passes on the fix; show both runs in the review request.

## Stage 6 — CI, release channels, guardrails

`.github/workflows/ci.yml`: JDK 25 (Temurin), Gradle cache, `./gradlew build` (includes tests, ArchUnit, Spotless), upload `build/libs/1.8.9/nyxel1.8.9.jar` as artifact. Runs on every push and pull request. Validate the YAML.

**Bug filters in the build** (each its own commit):
- javac `-Xlint:all -Werror` (fix or narrowly suppress existing warnings; list suppressions in PROGRESS.md).
- Error Prone (latest, with the `--add-exports` javac flags it needs) at default severity; fix real findings, suppress false positives one by one with a reason.
- JaCoCo on `core`: build fails below 80 % line coverage.
- **Structural score (optional CI job): sentrux** (`https://github.com/sentrux/sentrux`, MIT core; Java via its tree-sitter language pack). Pin the release version and its checksum in the workflow, and pin the language pack the same way if the tool allows it. Run `sentrux gate --save .` once on the refactored tree and commit `.sentrux/baseline.json`; the job runs `sentrux gate .` and fails if the score falls below the baseline (cycles, depth, duplication, oversized files). The baseline only moves up: re-save it only in a commit that improves the score. ArchUnit stays the required gate inside the Gradle build; if sentrux cannot analyse the Java sources or its pack cannot be pinned, document that in PROGRESS.md and leave the job out rather than running it unpinned.

**Release channels** (staged rollout):
- Version from the tag: `v1.2.0-alpha.1` → alpha, `v1.2.0-beta.1` → beta, `v1.2.0` → release. Workflow on tag `v*`: build, test, create a GitHub release (marked pre-release for alpha/beta) with the jar and the CHANGELOG section.
- Prepare Modrinth upload with the matching version type (`alpha`/`beta`/`release`) using the Modrinth API or the `minotaur` Gradle plugin, reading the token from a repository secret `MODRINTH_TOKEN`; skip the step when the secret is absent. Do not invent a project id: read it from `gradle.properties` (`modrinth_id=`, empty by default).
- `docs/RELEASING.md`: every change goes alpha → beta → release, at least a few days per step; a beta crash report with a feature listed in the crash lock blocks promotion; how to cut each tag.

**Rules for humans and AIs**:
- `CLAUDE.md` and `AGENTS.md` (same content, ≤25 lines): the loop *compile → tests → harness → `/nyxelshot` → `/nyxelbench` → CHANGELOG entry*; never commit red; never `--no-verify`; refactors change no behaviour; small commits; separate reviewer; link to RULES.md.
- Hooks, deny rules, pre-commit and protected paths already exist from Stage 0b; add every new check of this stage (Error Prone, JaCoCo, sentrux, NullAway, Infer) to `tools/gate.sh` and to `docs/RULES-ENFORCED.md`, never as a separate command. Document `git config core.hooksPath .githooks` in CONTRIBUTING.md.
- `CONTRIBUTING.md`: the same loop, PR template (`.github/pull_request_template.md`: what / why / verified how / bench numbers / parity result).
- **Issue forms** (`.github/ISSUE_TEMPLATE/`): *Bug report* (crash, hang, error) and *Parity difference* (Nyxel draws or acts differently from vanilla: a vanilla picture and a Nyxel picture of the same scene, and how to measure that the difference is gone). Title format `[area] Sentence`.
- **Pull request rules** in CONTRIBUTING.md (after Ferrocraft's): start from an open issue; one issue per PR, about 10 hand-written files at most; tests for logic, boundary inputs and integration flows, not for wiring or text; commit subjects `type(scope): … (Refs #N)`; PRs say `Refs #N`, never `Closes`/`Fixes` — an issue is closed only after the headless harness or a live check against vanilla confirms it.
- **Subsystem READMEs** (one per top-level package, beside `package-info.java`): what it does, entry points, which thread it runs on, which vanilla methods it replaces, which are parity-tested and which are not (with the reason).
- Add to `USER-CHECKS.md` the GitHub settings only the owner can set: branch protection on `main` (require PR, require the CI checks, require linear history, no force push, **do not allow bypassing**, include administrators).

Optional, only if everything above is green: a headless parity job (Xvfb + Mesa llvmpipe, GL 4.5) using HeadlessMC or equivalent to start the client, load a fixed-seed singleplayer world and run `/nyxelshot` at fixed positions, failing on real pixel differences. If Ornithe 1.8.9 cannot be launched this way, document the blocker in PROGRESS.md and stop there.

## Stage 6c — Big-tech static analysis (baseline, then burn down)

Rule for this stage: **existing findings are recorded, new findings fail the build.** Never mass-suppress; never let a red build sit.

- **NullAway + JSpecify** (via the Error Prone plugin from Stage 6, `net.ltgt.nullaway` DSL; versions: latest compatible with the Error Prone version used and JDK 25). `core`: `@NullMarked`, NullAway at ERROR from day one. Rest of the code: WARNING, with a per-package list of counts in PROGRESS.md; a package becomes ERROR once its count is 0.
- **Meta Infer** (Linux CLI or its Docker image; no Gradle plugin needed: `infer run -- ./gradlew :ornithe:1.8.9:compileJava --rerun-tasks`). Enable RacerD (`--racerd`) and Pulse (null dereference, resource leaks).
  - Annotate every class whose state is touched by more than one thread with `@ThreadSafe` (Infer's annotation or `javax.annotation.concurrent`), and thread-confined code with `@ThreadConfined`/main-thread annotations where it applies. Start with: `Fork`/`ParticleFork`, `ChunkDigest`/`DigestTable`, the `Hitchless` presenter, async sound, skin loading, `NetLerp`, every class starting a `Thread` or using an executor. List them in PROGRESS.md.
  - Commit the current report as `analysis/infer-baseline.json`. CI job (`tools/infer-check.sh`): run Infer in differential mode against `main`, fail on any **new** issue. Infer is not run on Windows; the CI job runs on Linux.
  - Burn-down: fix baseline findings subsystem by subsystem, threaded code first. Every RacerD fix gets a test or a comment-free explanation in `docs/DECISIONS.md` of which thread owns which field. Re-generate the baseline only by removing fixed entries, never by adding new ones.
- **Burn-down lists** in PROGRESS.md: NullAway warnings per package, Infer findings per subsystem, each with a count and the date it reached 0.
- If Infer cannot analyse the Loom/Stonecutter build directly, analyse the compiled classes or a plain `javac` invocation with the same classpath (print it from Gradle), and document the exact command in `tools/infer-check.sh`.

## Stage 6d — Trust & supply chain

- **No binaries in the repo.** Remove `ornithe/feather28-gen2.jar` from git: generate it in the build, or download it in a Gradle task with a pinned SHA-256 and cache it outside the repo; add the path to `.gitignore`. Build must still work from a clean clone.
- **Reproducible jar.** Gradle 9 archives are reproducible by default; verify Loom's `remapJar` keeps that (set `isPreserveFileTimestamps = false`, `isReproducibleFileOrder = true` explicitly on it if needed). CI job: build twice from clean, compare SHA-256 of `nyxel1.8.9.jar`, fail if different. Publish the SHA-256 with each release.
- **Dependencies:** Gradle dependency locking (`dependencyLocking { lockAllConfigurations() }`, commit lockfiles); Renovate config (`renovate.json`, grouped, weekly) or Dependabot for Gradle + GitHub Actions; pin GitHub Actions to commit SHAs.
- **Gradle wrapper validation** in CI (`gradle/actions/wrapper-validation`) and `distributionSha256Sum` in `gradle-wrapper.properties`.
- **OpenSSF Scorecard** GitHub Action (weekly + on push to main), results published, badge in README. Record the score in PROGRESS.md and fix what is reasonable for a mod; document any check deliberately not met.
- **`SECURITY.md`**: how to report issues privately (GitHub private vulnerability reporting), supported versions, and what Nyxel does that touches the system (libc `putenv` before context creation, native GL, threads, files it writes under `config/`).
- **No personal leftovers** in build files (e.g. the "personal build" / Discord / Gitea comment in `build.gradle.kts`); version comes from the git tag.
- **Commit messages:** Conventional Commits (`fix(terrain): …`, `perf(entity): …`, `refactor: …`, `docs: …`), checked in CI on PR titles/commits (a small script is enough; no Node dependency required).
- **No stale markers:** CI fails on `TODO`/`FIXME` without an issue number (`TODO(#123)`), and on commented-out code blocks (ArchUnit or a grep script).
- **README "How this is built"**, written honestly: AI-assisted; every change goes through a separate reviewer session, compile, tests, static analysis, headless parity and benchmarks before merging; tested on AMD + Mesa (Zink and radeonsi) only, NVIDIA/Intel unverified. No superlatives, no "first", no claims without numbers.
- **README badges** only for things that are real and green: CI, coverage, Scorecard, latest release.
- Optional (only if all above is done): Jazzer fuzz target for the chunk digest path, run for a fixed time in CI.

## Stage 7 — Docs

- `README.md`: what it does, requirements, install, build, a benchmark table with placeholders the owner fills from `/nyxelbench` (never invent numbers).
- **Status and parity table** in README (Ferrocraft's format): one row per subsystem, status `Works` (with the test or harness scenario that proves it), `Partial` (linked to a live GitHub issue search for that area's open issues, so it never goes stale) or `Not yet`.
- `docs/ARCHITECTURE.md` (one page): modules, subsystems, frame flow, where each mixin hooks in, the `Feature` guard.
- `docs/DECISIONS.md`: from NyxelTest notes, plus a postmortem of the removed GL thread (why built, what was measured — see PATCHES item 11 and `../nyxel-original/docs`, why removed).
- `CHANGELOG.md`: condense `docs/APEX-ornithe.md` and PATCHES into versions; keep `docs/RULES.md` and `docs/PARITY.md`. Delete docs that only describe removed code.
- New rule in RULES.md: *A change is merged only after: compile → tests → `/nyxelshot` parity → `/nyxelbench` against the previous build, with the numbers in its CHANGELOG entry, and an APPROVE from a reviewer session that did not write it.*
- `docs/postmortems/`: a template (what happened, impact, contributing causes in the process, which automatic check now prevents a repeat; no blame) and the first one: the GL thread.

## Stage 8 — Release readiness (after Stage 7)

- **Courtesy upstream:** offer the platform fixes from Stage 2d back to the original Pylon project as small pull requests, each saying it was written by Claude under the owner's review. Nyxel does not wait for or depend on the answer.
- **Release process:** version numbers (SemVer), `CHANGELOG.md` entry per release, release notes listing known differences from vanilla, a crash-report section in README (where logs are, what to attach), release builds only from tagged commits on `main` through CI.

### 8b: OneClient compatibility (first distribution target)

OneClient (Polyfrost, GPLv3, open source) is Nyxel's first distribution target.
- Target: OneClient's 1.8.9 Ornithe instance with its default bundles. Source: github.com/Polyfrost/OneLauncher; bundle metadata comes from data-v2.polyfrost.org (`META_URL_BASE` in `packages/oneclient_common/src/constants.rs`).
- Reconstruct the exact 1.8.9 Ornithe bundle mod list and configs. If the proxy blocks that host, record it as an open row; the owner will provide the mod list from an installed instance.
- Compatibility test: launch that bundle plus Nyxel in the dev run. No crash, no mixin conflicts, no visible difference (parity rule). Any conflict found is a fix-list row.
- Benchmark against Argentum in the same bundle: average fps, 1% lows, frame-time spikes, and picture parity against vanilla. Report the numbers as measured. No claims without numbers.
- Release: Modrinth (Ornithe 1.8.9) first, so OneClient users can add Nyxel themselves. A bundle proposal to Polyfrost only after Nyxel measurably beats Argentum there and passes parity.

## Stage 9 — OptiFine replacement (after Stage 5 and the first release)

- Scope: Nyxel replaces OptiFine for PvP players. OptiFine must not be installed alongside Nyxel.
- Out of scope, permanently: closed clients (Lunar, Badlion, Feather, etc.) and coexisting with OptiFine. They change the game in undeclared ways that cannot be tested. Do not spend time on them.
- 9a: Forge 1.8.9 build sharing the Stage 5 core with the Ornithe build; only the hooking layer differs. Decide 9a by measured demand: compare download counts of Forge 1.8.9 and Ornithe 1.8.9 performance mods before starting. It comes after 8b.
- 9b: OptiFine resource-pack features, one PR each, in order: CIT, CTM, custom sky, emissive textures, zoom. Then the rest by demand.
- Proof: vanilla features are proven against vanilla (Rule 2, unchanged). Each pack feature gets a parity test against OptiFine's rendered output on the same pack and scene, with the same noise-floor rule.

## Final report (in PROGRESS.md and as your last message)

Table, before → after, measured by script: total Java lines, code lines (no blanks/comments), files, largest class, catch-alls, `MethodHandle` uses, `@Redirect` count, mixins over 30 logic lines, test count, CI status. Then "Found, not fixed", and the contents of `USER-CHECKS.md`:

1. Run `tools/autotest.sh all` (do not open the game; it runs hidden and exits by itself).
2. Open `autotest/<run>/report.html`. Everything green = done; paste the bench table into README and CHANGELOG.
3. Anything red: send the report folder to the next session; do not test by hand.
4. GitHub settings only the owner can set (branch protection, secrets), listed exactly.
