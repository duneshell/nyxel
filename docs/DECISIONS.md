
## Stage 2: crash rollback disables every feature of the current build

`Feature.since` is the build id (`Apex.BUILD`) for every feature, because the history of which build introduced what was not recorded. A leftover `config/nyxel-session.lock` therefore turns all five features off for one launch, then the next clean launch has them on again. Narrow `since` per feature when the history is known. Clean exit is detected at `Display.destroy()` unless `Minecraft.printCrashReport` ran first; the lock only survives a hard crash or a reported one when that injector applies (a required injector: a mismatch fails the launch instead of silently disabling the detection).
