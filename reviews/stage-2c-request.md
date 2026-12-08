# Stage 2c: driver workarounds

Branch `claude/stage-2c-workarounds`, **stacked on `claude/stage-2-features` (PR #16)** -> #15 -> #14 -> #13. `tools/gate.sh full`: ok. **Not verified: nothing was run in game, and on no real driver**: the variables that are set, and when, are checked by unit tests of the decision only. The Overdrive rewrite changes status wording and one behaviour (below).

## Done
- `dev.apex.compat`: `Reference` enum (six entries: the NVIDIA threaded-optimisations workaround, Mesa GL thread, Zink descriptor buffer, Zink request, Zink present mode, X11 image count), each with javadoc (bug, who, evidence, action, and "not measured" where it is) and the `-Dnyxel.workaround.<name>=false` override; `Workarounds.decide(Inputs)` (pure) and `on(Reference)`; `detectVendor` from `/sys/class/drm/card*/device/vendor`; `NativeEnv` (libc `putenv`, moved out of `Overdrive`).
- `Overdrive` builds the inputs, applies the steps, records what was applied; the steps are logged in the status string (also printed by `/nyxel status`).
- `WorkaroundsTest`: NVIDIA is 0 and never 1, user value left alone, AMD/Intel get no NVIDIA entry, Zink entries, Zink not re-requested when the user set it, user override disables an entry, vendor detection (hybrid GPUs resolve to NVIDIA).
- `EnvDefaults` and `EnvDefaultsTest` removed: the test is covered by `WorkaroundsTest`.
- `docs/DECISIONS.md`: the NVIDIA decision.

## Behaviour change
`__GL_THREADED_OPTIMIZATIONS=0` is now requested only for NVIDIA or an unreadable vendor; AMD and Intel no longer get it (no effect on them).

## Not done
- Detection is only before the context (`/sys/class/drm`). The "finalise from GL_VENDOR/GL_RENDERER after context creation" step is not implemented. Windows detection is not implemented (Overdrive is Linux-only, as before).
- `driverStep` (the native/Zink path choice and its `MESA_LOADER_DRIVER_OVERRIDE`/`LIBGL_KOPPER_DRI2`/`mesa_glthread` handling, `DriverPath`) is still in `Overdrive`, so not all environment handling moved. Moving it needs the path choice made pure first.
- The "unit tests in `core`": there is no `core` module here; the tests are in `ornithe/src/test`.
- `Workarounds.on` has no caller yet outside tests; nothing else in the code asks for a workaround.
