# Stage 2 (partial): features, kill switches, crash rollback

Branch `claude/stage-2-features`, **stacked on `claude/stage-1b-format` (PR #15) -> #14 -> #13**. `tools/gate.sh full`: ok. **Not verified: nothing was run in game**; the rollback and the status command are unit-tested only for the file logic.

## Done
- `Feature` enum (HITCHLESS, TERRAIN, LEGION, NET_LERP, CULL): `live()`, `fail(Throwable)` (logs once), `status()`, kill switch `-Dnyxel.off=TERRAIN,LEGION` (any case). Defaults stay all on. `ApexConfig` and `Apex.onInitializeClient` apply the switch to the existing config booleans and to the cull engine start, so no call site changed.
- `SessionLock`: `config/nyxel-session.lock` written at launch, removed at `Display.destroy` unless `Minecraft.printCrashReport` ran (new required injector in `MinecraftMixin`; the method name was checked in the game jar, not by running). A leftover lock disables the features whose `since` is the current build for that launch. `SessionLockTest`: clean exit, crash, unreadable lock, other build, property parsing.
- `/nyxel status` (chat line, handled in `Bench.command`) and the same lines in the log at startup.

## Not done
- **The 359 catch-all blocks were not converted** (count unchanged: 359 `catch (Throwable|Exception)` in 91 files). Replacing them with one guard per entry point is a per-subsystem rewrite that cannot be checked without running the game.
- **`require = 0` was not removed** (395 injectors keep it; the ratchet counts it). Removing it turns a silently skipped injector into a launch failure; that needs a run against the real game to find which ones are really optional.
- No per-mixin "applied" report (`GlHookPlugin.postApply`), no ArchUnit check on mixin classes, no `Feature` guard in the subsystems' entry points (the features only gate via the config booleans and the cull start), `since` is the same build id for every feature (see `docs/DECISIONS.md`), the crash/clean detection of a Java crash depends on `printCrashReport` being the path vanilla takes.
- Crash twice: the second launch behaves like the first (a lock is still there, the same features are off); there is no escalation.
