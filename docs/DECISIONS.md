
## Stage 2: crash rollback disables every feature of the current build

`Feature.since` is the build id (`Apex.BUILD`) for every feature, because the history of which build introduced what was not recorded. A leftover `config/nyxel-session.lock` therefore turns all five features off for one launch, then the next clean launch has them on again. Narrow `since` per feature when the history is known. Clean exit is detected at `Display.destroy()` unless `Minecraft.printCrashReport` ran first; the lock only survives a hard crash or a reported one when that injector applies (a required injector: a mismatch fails the launch instead of silently disabling the detection).

## Stage 2c: `__GL_THREADED_OPTIMIZATIONS` is never set to 1

Nyxel sets it to `0` before the GL context exists, unless the user set it (then it is left alone and the status line says so). Evidence: Sodium issue #1486 (the driver's threaded mode is its top documented cause of crashes and severe slowdowns with Minecraft). It may only be set to 1 again with a measured NVIDIA gain. It was already `0` before this stage (`EnvDefaults`); the change is that it is now only requested for NVIDIA or an unknown GPU (read from `/sys/class/drm/card*/device/vendor`), not for AMD or Intel, where the variable has no effect.
