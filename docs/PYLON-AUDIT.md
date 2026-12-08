# Pylon audit (2026-12-08)

Three read-only reviews of Pylon and of how Nyxel binds to it. Line numbers refer to the Pylon copy reviewed and to Nyxel main at that date.


# P1: Is Pylon's design sound for a renderer mod (Nyxel)?

Sources: Pylon 0.3.1 at `/tmp/p/pylon-main/src/main/java` (abbreviated `P:`), Nyxel at `/home/claude/nyxel/ornithe/src/main/java/dev/apex` (abbreviated `N:`). Pylon has no .git, so I cannot tell how old the copy is. Nyxel's `fabric.mod.json` requires `pylon >=0.2.7`.

Every finding below is marked **[confirmed]** (read in the code) or **[possible]** (inferred, not run). I ran nothing. Everything is from reading source.

## Verdict: fixable in Pylon (fork-level change)

The core design is sound for a game thread that owns the window:
- One game thread, no event thread.
- SDL events are pumped only inside `Display.update()` / `processMessages()`.
- Input queues are plain bounded ring buffers with no locks (`P:pl/tomgirl/pylon/window/BoundedQueue.java`).
- LWJGL2 `Keyboard`/`Mouse` are thin facades over those queues.
- GL function linking is plain LWJGL3 `GL.create(SDL_GL_GetProcAddress)`, so nothing is emulated at the call level.
- A `GpuSurface` interface already exists (`P:pl/tomgirl/pylon/window/GpuSurface.java`).
- `DisplaySdl.setSurface(...)` is public (`P:DisplaySdl.java:94`).

Nothing here forces a replacement. The problems are:
- Pylon is single-window and single-thread by construction, and Nyxel's presenter thread and helper window break those assumptions.
- It exposes no context-creation control.
- It has a handful of LWJGL2 semantic gaps.

**Findings that decide the verdict:**
1. Pylon's event loop ignores window ids, and Nyxel depends on private Pylon internals (finding 1).
2. The context is fixed: 3.2 compat, no flags, no MSAA, no `ContextAttribs` (finding 2).
3. Display destroy then create leaves dangling event views (finding 3).

---

## Ranked findings

### 1. Pylon is hard-wired to one window and one thread. Nyxel works around it by reflecting into private fields and by mixins that go silent when a name changes.

**Window events are not filtered by window id. [confirmed]**
- `pollEvents` (`P:DisplaySdl.java:413-482`) handles every `SDL_EVENT_WINDOW_*`, key and mouse event as if it belonged to the game window.
- `FOCUS_LOST` clears `focused` and releases all keys and buttons (lines 422-432).
- `HIDDEN`/`MINIMIZED` set `minimized` (lines 433-441).
- `CLOSE_REQUESTED` sets `closeRequested` (lines 415-418).
- A second SDL window therefore corrupts game state. `N:docs/APEX-ornithe.md` section "nyxel_171" documents exactly this: a "minimised" helper window throttled the game, and its focus loss released all keys.
- Nyxel's fix is a global `SDL_SetEventFilter` installed through a `java.lang.reflect.Proxy` (`N:gl/PylonGl.java:169-220`).
- Cost of the workaround **[possible]**: every SDL event, including every mouse-motion event from a high-rate mouse, passes through a reflective proxy with boxing. Pylon's README advertises fixing high-polling-rate lag. I did not measure this.

**Nyxel reaches into Pylon by name. [confirmed]**
- Private fields read by reflection: `surface`, `context`, `window` (`N:gl/PylonGl.java:19, 103, 174, 225, 242`).
- Methods called by name: `makeCurrent`, `releaseCurrent`, `swapBuffers`, `setVSyncEnabled` (`N:gl/PylonGl.java:42-45`).
- The mixin into `pl.tomgirl.pylon.window.DisplaySdl` injects into `update()`, `swapBuffers()`, `setVSyncEnabled`, `processMessages()`, `makeCurrent()` and `destroy()`. Every injection uses `require = 0` (`N:mixin/PylonDisplayMixin.java:307-361`).
- If a Pylon release renames any of these, the mixin silently does nothing and the field lookup warns and returns null. There is no hard failure.
- The `pylon >=0.2.7` constraint in `fabric.mod.json` has no upper bound.
- Pylon already has a supported seam for this: `DisplaySdl.setSurface(GpuSurface)` (`P:DisplaySdl.java:94`). `GlSurface`'s `window` and `context` fields are private with no getters (`P:GlSurface.java:185-186`).

**SDL from other threads. [possible, platform-dependent]**
- Pylon marshals window creation, destruction and window property changes through `MainThread`. On non-macOS the call just runs inline on the caller (`P:MainThread.java:432-434`).
- Nyxel bypasses `MainThread` for:
  - `SDL_CreateWindow` for the helper window (`N:gl/PylonGl.java:129`).
  - `SDL_GL_SetAttribute` and `SDL_GL_CreateContext` for shared contexts (`N:gl/PylonGl.java:250-255`).
  - `SDL_GL_SwapWindow` and `SDL_GL_SetSwapInterval` from the presenter thread (`N:misc/Hitchless.java` around lines 3330 and 3477, and the vsync path).
- This is fine on X11/GLX, which is the user's setup. On macOS, `dispatch_sync_f` to the main queue is required, and Nyxel's calls would break there. Whether Wayland/EGL tolerates it, I have not verified.
- `SDL_GL_SetAttribute` is process-global state. Nyxel's share-attribute toggling races with any concurrent Pylon context creation. In practice both happen on the game thread at start-up.

**Game-thread gating. [confirmed]**
- `processMessages` silently returns if `!MainThread.DISPATCH && !SDL_IsMainThread()` (`P:DisplaySdl.java:367-369`).
- If a mod ever calls `Display.update()` from the thread that did not call `SDL_Init`, input and window events stop with no error.
- Nyxel's old "Nyxel-GL" thread design (`N:docs/APEX-ornithe.md:3-5, 87`) moved the swap to another thread. The document says a `GlThread.WINDOW` lock was needed to serialise Pylon's `processMessages` against the swap.

### 2. Context creation is a fixed recipe with no hook for a renderer mod.

All of the following are **[confirmed]** (`P:GlSurface.java:278-293`):
- The context is always `3.2` with `SDL_GL_CONTEXT_PROFILE_COMPATIBILITY`. There is no core profile, no forward-compat flag, no `SDL_GL_CONTEXT_FLAGS`, so no debug context, no robustness, and no no-error.
- There is no `getSamples()`/MSAA request. `PixelFormat.getSamples`, sRGB, `getBitsPerPixel`, float formats and aux buffers are all ignored. A grep in Pylon shows no reader of them.
- `Display.create(PixelFormat, ContextAttribs)`, `create(PixelFormat, Drawable)`, and the `ContextAttribs` class do not exist (`P:org/lwjgl/opengl/Display.java:68-79`). A mod written against LWJGL2 that asks for a debug or core context will not compile or link against Pylon.
- macOS requests no version, so it gets whatever SDL gives (`requestsVersion()` returns false there, `P:GlSurface.java:249-251`). In practice that is a 2.1 legacy context. Nyxel's 4.3/4.4 paths would be off there.
- If the 3.2-compat request fails or the context lacks 3.2 or `glClientActiveTexture`, Pylon retries as a plain 2.1 context (`P:GlSurface.java:208-221, 243-247, 283-287`). On a driver that gives only a legacy 2.1 or 3.0 context, Nyxel's gates `OpenGL32/43/44` silently turn the optimisations off. No log says why beyond Pylon's own retry.
- Nyxel's own GL error finder, `FrameLean`, enables `GL_DEBUG_OUTPUT` on a context that has no debug flag (`N:misc/FrameLean.java:69-72`). **[possible]** Whether the driver delivers messages without the debug flag differs by vendor. Nyxel has no way to request the flag through Pylon. A mod could call `SDL_GL_SetAttribute(SDL_GL_CONTEXT_FLAGS, ...)` before `Display.create`, because Pylon never resets or sets that attribute. That is an accident, not an API.

**`ContextCapabilities` mismatches. [confirmed]**
- It has fields only up to `OpenGL45` (`P:ContextCapabilities.java:296-303`) and no `OpenGL46`.
- Nyxel's `IndirectCount.has("OpenGL46")` therefore always returns false (`getField` throws, caught, returns false). That is `N:terrain/IndirectCount.java:18-26, 29-36`. It falls back to `GL_ARB_indirect_parameters`, which 4.6 drivers also expose, so there is no functional loss today.
- It is a one-time reflective snapshot per thread (`P:ContextCapabilities.java:381-402`, cached in `P:GLContext.java:8-23`) and is never invalidated.
- After a display destroy and re-create, the cached copy is stale.
- `GLContext.getCapabilities()` on a thread with no context throws `IllegalStateException` from `GL.getCapabilities()`. LWJGL2 threw `RuntimeException("No OpenGL context found")`. Callers that catch `RuntimeException` still work.

### 3. Display destroy then create leaves dangling event views. [confirmed by code; trigger needs a second `Display.create`]

- `MouseSdl` and `KeyboardSdl` are singletons that capture `DISPLAY.getEvent().button()/motion()/wheel()` and `.key()/.text()` in **final instance fields**, once (`P:MouseSdl.java:21-23`, `P:KeyboardSdl.java:325-326`).
- `DisplaySdl.destroy()` frees the `SDL_Event` and sets `event = null` (`P:DisplaySdl.java:922-926`). The next `getEvent()` callocs a new one (`P:DisplaySdl.java:109-116`).
- `pollEvents` polls into the new event, but `processMouseEvent`/`processKeyboardEvent` read from the old sub-views, which point at freed memory.
- The result is use-after-free or zeros: dead input or a crash after any `Display.destroy(); Display.create()`.
- Vanilla 1.8.9 does not re-create the display, so this is latent. Mods that do (for example a mod that re-creates the window to change MSAA, which Pylon cannot do natively, see finding 2) will trigger it.
- **[possible]** `destroy()` also frees the Java callbacks that were registered as SDL's memory functions (`P:DisplaySdl.java:928-941`) after `SDL_Quit`. Any SDL allocation between `destroy()` and the next `initSdlVideo` would call freed code. Nyxel's helper window is destroyed with the game, so I see no concrete trigger.

---

## Other LWJGL2 semantic gaps (lower impact)

All **[confirmed]** unless marked.

- **`Display.isCurrent()` always returns false** (`P:DisplaySdl.java:1007-1010`). LWJGL2 returns true on the owning thread. Nothing in Nyxel calls it (grep).
- **`Display.setVSyncEnabled` before `create` is dropped** (`P:DisplaySdl.java:959-963`, `P:GlSurface.java:349-353`). LWJGL2 stored the swap interval and applied it on create. Vanilla 1.8.9 calls it after create, so it works.
  - `check(SDL_GL_SetSwapInterval(...))` throws `IllegalStateException` if the driver or window system rejects the interval. LWJGL2 never threw there.
  - It requires the context to be current on the calling thread. There is no adaptive vsync (-1).
  - Nyxel cancels this call when Hitchless owns the window (`N:mixin/PylonDisplayMixin.java:329-334`).
- **`Display.setDisplayMode` does not resize an existing window.** It only records width and height and sets resize flags (`P:DisplaySdl.java:226-238`). Vanilla's fullscreen toggle goes through `setFullscreen`, which does resize.
- **`processMessages` calls `Keyboard.poll()` and `Mouse.poll()` unguarded** (`P:DisplaySdl.java:385-386`). `Keyboard.poll` throws if the keyboard was destroyed (`P:Keyboard.java:400-403`). LWJGL2 guards with `isCreated()`. A mod that destroys `Keyboard` itself would crash the next `Display.update`.
- **Desktop refresh rate is truncated.** `getDesktopDisplayMode` uses `(int) mode.refresh_rate()` (`P:DisplaySdl.java:304`). `getDisplayMode` rounds (line 221-223). For a 74.97 Hz panel it gives 74. Nyxel's `Pacer.refreshHz` reads this (`N:misc/Pacer.java:122-131`) and compares `fps >= r`. The effect is a one-Hz error in the pacing decision.
- **`Cursor`, native cursors and `Display.setParent` are stubs** (`P:org/lwjgl/input/Cursor.java`, `P:Mouse.java:285-294`, `P:Display.java:155`). Mods that set custom cursors silently get nothing.
- **Mouse motion coalescing.** Ungrabbed motion events are coalesced only when the 512-entry queue is at least half full (`P:MouseSdl.java:56-72`). Grabbed deltas are always merged into the last event. Per-event semantics for relative motion are therefore not one event per SDL event. I think this is harmless for 1.8.9, but I did not test it.
- **Text input is stopped while the mouse is grabbed** unless the game patch is available (`P:MouseSdl.java:139-141`; `screenPatchAvailable` comes from `MinecraftPatch`). If the patch does not match, characters are missing during gameplay.
- **Keyboard queue size is 100** (`P:KeyboardSdl.java:320`). Events beyond that are dropped, though the key-state buffer stays right.
- **Keyboard class static init** sizes arrays from `SDL_GetKeyboardState()` (`P:Keyboard.java:333`). **[possible]** If that returned null before SDL was initialised, `KEYBOARD_SIZE` would be 1 and `register()` would overflow. I did not check SDL3's behaviour.

## What is not a problem

- **GL linking.** Standard LWJGL3 `GL.create(SDL_GL_GetProcAddress)` plus `GL.createCapabilities` once, with `GL.setCapabilities` on make-current (`P:GlSurface.java:213-218, 319`). The LWJGL2-signature overloads are baked into the LWJGL3 jar at build time (`build-logic/.../BakeLwjglTask.kt`), not emulated per call. This is cheap and correct. The `glGetString` guard only returns "" instead of crashing when no context is current.
- **Shared contexts.** Pylon's `SharedDrawable` saves and restores the previous context (`P:SharedDrawable.java:53-75`). Nyxel reuses the main context's `GLCapabilities` object for its own shared contexts (`N:gl/PylonGl.java:260-264`), which is valid because shared contexts have identical capabilities.
- **Input threading.** There is none: events are queued and read on the same thread, so no locks are needed.
- **Fullscreen and resize.** Borderless fullscreen by default with window-state restore, and a resize flag that matches `wasResized()` semantics (`P:DisplaySdl.java:371-373, 974-977`).

## Suggested fork-level changes, in order

1. Check `windowID` in `pollEvents` and drop events for other windows. Pylon's own `SDL_EventFilter` is not needed.
2. Expose a supported hook for the surface, context and window handles, and for extra GL attributes (flags, MSAA) before create. Add `OpenGL46` to `ContextCapabilities`. Remember a vsync request made before create.
3. Make `MouseSdl`/`KeyboardSdl` re-fetch their event views per event, or keep the event allocation for the process lifetime.
4. In Nyxel, lower the dependency on private names: use the new hook, and make the mixin `require = 1` so a rename fails loudly.

# p2: How tightly is Nyxel coupled to Pylon?

Scope: /home/claude/nyxel/ornithe/src/main/java/dev/apex (58,772 lines of Java). Pylon: /tmp/p/pylon-main (may be weeks old).
Paths below are relative to dev/apex unless absolute.

## Verdict: fixable in Pylon (fork-level change)

Nyxel's hard dependency on Pylon is narrow in code, about 400 lines. It is deep in behaviour. The Pylon surface is reached by name (reflection, mixin target strings, field names, a bytecode rewrite). Every one of these bindings degrades or fails soft: `require = 0`, try/catch, "Hitchless off". So a Pylon change is unlikely to crash Nyxel. It is likely to silently switch off its biggest feature. Replacing Pylon would not be a redesign. It would mean writing a small "window/surface" adapter (about 300 lines) and re-checking the LWJGL2-to-LWJGL3 API gaps. A stable surface API in a Pylon fork would remove most of the fragility.

Decisive findings:
1. Hitchless (the present thread, 5132 lines) is bound to Pylon internals by private field names and a mixin on `DisplaySdl`, with no public API. It falls back cleanly.
2. The helper-window event filter (`PylonGl.installEventFilter`) exists only because Pylon's `pollEvents` ignores window ids. This is a bug-workaround and is fixable in Pylon.
3. Nyxel is compiled against LWJGL2 signatures and run on LWJGL3 through Pylon's shim. Missing or different methods fail only at run time (`NoSuchMethodError`, seen in nyxel_276).

## Confirmed by code

### A. Mixins that patch Pylon (4 sites, 82 lines)

- `mixin/PylonDisplayMixin.java:8` targets `pl.tomgirl.pylon.window.DisplaySdl` with `remap=false`. Every injector has `require=0`, so a rename of any method means the hook is silently dropped.
  - `update()V` HEAD and RETURN (lines 11-21): flushes LazyDraw, then calls `Hitchless.afterUpdate(this)`.
  - `swapBuffers()V` HEAD, cancellable (26-31): cancels Pylon's swap when Hitchless owns the window.
  - `setVSyncEnabled(Z)V` (33-38): redirected to Hitchless.
  - `makeCurrent()V` (54-59) and `destroy()V` (61-65).
  - `processMessages()V` HEAD, cancellable (40-52): drops the event poll depending on timing (700 us gap, or 50 ms / 8 ms around the late poll). This changes input-event latency and cadence. It rests on Pylon running `SDL_PollEvent` inside `processMessages`, which holds at `DisplaySdl.java:366-413`.
- `mixin/PylonProjectMixin.java:8` targets `org.lwjgl.util.glu.Project`, `gluPerspective(FFFF)V`. That class is a Pylon shim (`/tmp/p/pylon-main/src/main/java/org/lwjgl/util/glu/Project.java`). It feeds `MatrixMirror.perspective`. If Pylon changes how it implements this, the mirror goes wrong, silently.
- `mixin/MinecraftMixin.java:27` redirects the `Lorg/lwjgl/opengl/Display;sync(I)V` call in `runGame` (shim class, `require=0`). It also rewrites the 30 fps menu limiter to 120.

### B. Reflection into Pylon private state (`gl/PylonGl.java`, 297 lines)

- `PylonGl.java:19`: `DisplaySdl.class.getDeclaredField("surface")` plus `setAccessible`. The field is private at `DisplaySdl.java:48`, and its type was `GpuSurface` in the checked copy.
- `:41-44`: public methods looked up by name on the surface object: `makeCurrent`, `releaseCurrent`, `swapBuffers`, `setVSyncEnabled`. These match `GlSurface.java:152-191`.
- `:103`: private field `context` (long) on `GlSurface` (`GlSurface.java:28`).
- `:174, 225, 242`: private field `window` (long) on `GlSurface` (`GlSurface.java:27`).
- `:46-50`: `org.lwjgl.opengl.GL.getCapabilities` and `setCapabilities`, used to hand a context to another thread. It relies on Pylon's `GlSurface.makeCurrent` calling `GL.setCapabilities(capabilities)` (`GlSurface.java:160`).
- Only `GlSurface` is assumed. `GpuSurface` is an interface (`window/GpuSurface.java:3`) and `GlSurface` is its only implementer in the checked copy (confirmed by grep). A second surface type, such as a Vulkan or macOS-specific one, would break the private-field lookups. The failure is caught (`:25-30`, `hiddenBinding` returns null) and Hitchless goes off.

### C. String-linked LWJGL3 (SDL3 and GL) functions

- `PylonGl.java`: `org.lwjgl.sdl.SDLVideo` (`SDL_CreateWindow`, `SDL_GL_MakeCurrent`, `SDL_GL_CreateContext`, `SDL_GL_SetAttribute`, `SDL_SetWindowPosition`, `SDL_GetWindowID`, `SDL_GetWindowProperties`), `SDLProperties`, `SDLEvents.SDL_SetEventFilter`, `SDL_EventFilter(I)`, and `MemoryUtil.memGetInt`. Line 115 picks `SDL_CreateWindow` by arity 4 with a `CharSequence` first parameter, which breaks if LWJGL's SDL binding changes. The path `SDL.window.x11.window` (`:230`) is X11 only.
- LWJGL3 GL by method handle, because the code compiles against LWJGL2: `gl/Sync.java:16` (GL32), `gl/QueryHook.java:254-260` (GL33C, GL15C, MemoryUtil), `misc/HitchTerrain.java:25` and `misc/BeamGame.java:21` (`h(cls, name, ...)` for GL15C, GL20, GL30C, GL33C, GL45C and others), and `terrain/IndirectCount.java:20` (reflective `GLContext` and `ContextCapabilities` fields). There are about 60 `GL4x`/`GL3xC` mentions across the tree.
- `GL30.glClearBuffer(int,int,FloatBuffer)` is an example of the LWJGL2 and LWJGL3 gap. It threw `NoSuchMethodError` at run time (nyxel_276, docs/APEX-ornithe.md:2775). Other LWJGL2-only signatures could still exist in the 20-plus files that import `org.lwjgl.opengl.GL*`. I did not enumerate them.

### D. Dependence on Pylon's LWJGL2 shim classes

- `GLContext.getCapabilities().OpenGLxx` is used at 14 sites: `gl/LazyState.java:228`, `terrain/Terrain.java:1439/1451/2241`, `terrain/GpuMesher.java:190`, `terrain/Gpu.java:55`, `terrain/Staging.java:66`, `misc/PersistRing.java:45`, `misc/Legion.java:2076` and others. LWJGL3 has no `GLContext`, so this is the Pylon shim (`/tmp/p/pylon-main/src/main/java/org/lwjgl/opengl/GLContext.java:10`). `ContextCapabilities` is filled by reflecting over `GLCapabilities` (`ContextCapabilities.java:393-400`). If the shim leaves a flag `false`, for example OpenGL43 or 44, the terrain GPU path, persistent mapping and the GPU mesher quietly turn off.
- `Display`: `misc/Pacer.java:49,126`, `misc/Hitchless.java:1047` (all reflective: `sync`, `isCreated`, `processMessages`, `getDesktopDisplayMode`), and `misc/Background.java:4,17-18` (direct `isVisible`, `isActive`). These are the Pylon `Display` shim (`org/lwjgl/opengl/Display.java:52,111,119`).

### E. Bytecode-hook coupling (`gl/QueryHook.java`, `mixin/GlHookPlugin.java`)

- `GlHookPlugin.java:30-37` reaches into Fabric/Knot internals by name (`delegate`, `mixinTransformer`) and wraps the transformer. `QueryHook.java:127` explicitly skips classes named `pl.tomgirl.pylon...` and `org.lwjgl...`. The docs say this replaced a hook in Pylon's `GameTransformer` ("no longer depends on Pylon's `GameTransformer`", docs/APEX-ornithe.md:87). This is not Pylon-specific, but it is fragile against Fabric/Knot, not Pylon.

### F. Declared dependency
- `resources/fabric.mod.json:22` has `"pylon": ">=0.2.7"`, an open upper bound. `build.gradle.kts:55` states LWJGL2 is the compile target and Pylon serves LWJGL3 at run time.

## Workarounds that exist because of Pylon behaviour (confirmed)

1. Helper-window event filter (`PylonGl.java:172-221`, docs nyxel_171, APEX-ornithe.md:1211-1222). Hitchless moves the context onto a hidden 16x16 window, and Pylon's `pollEvents` then treats its events as game-window events. Pylon's `DisplaySdl.java:413-440` handles `SDL_EVENT_WINDOW_HIDDEN` and `SDL_EVENT_WINDOW_MINIMIZED` (sets `minimized`) and `SDL_EVENT_WINDOW_FOCUS_LOST` (calls `releaseAll`) with no window-id check. Nyxel installs a global `SDL_SetEventFilter`. Pylon installs none. That is a process-wide filter in a library Nyxel does not own, so any other mod or Pylon feature that also wants a filter will collide.
2. Swap and vsync interception. Pylon's `update()` is `swapBuffers(); processMessages();` (`DisplaySdl.java:361-364`), so Nyxel cancels `swapBuffers`, `setVSyncEnabled`, `makeCurrent` and `destroy` from outside. The cancel logic lives in Nyxel, but the hook points are Pylon's internal method names.
3. Event-poll throttling in `processMessages` (above). It is tuned to Pylon's poll cost and to X11 (the comment cites SDL_PollEvent on X11 at 5.5% of samples).
4. Linux/X11 only paths that go around Pylon: `misc/RawMouse.java` (libX11 and libXi through FFM, XInput2 raw motion), `misc/ScanOut.java` and `misc/BeamRace.java` (Vulkan, X11 window id from `x11Window()` at `PylonGl.java:227`). `Native.LINUX` gates 8 sites. These do not depend on Pylon classes except through the X11 window id, but Hitchless uses them (`Hitchless.java:382, 1957, 3592, 4156`). Raw mouse reads therefore bypass Pylon's `MouseSdl`.
5. Stale docs: docs/APEX-ornithe.md (lines 3-5) still describe `PylonTransformerMixin`, `GlRewriter`, `GlGen` and `GlThread.WINDOW`. None of these exist in the current tree (grep found only `PylonDisplayMixin` and `PylonProjectMixin` in `mixin/`). PATCHES-314.md item 29 describes an EventPump (`Pylon's pollEvents reads the ring`). `EventPump` is not in the current source. I did not check where that code went.

## Size estimate

| Piece | Lines | Notes |
|---|---|---|
| `PylonGl.java` | 297 | whole file is Pylon/SDL glue |
| `PylonDisplayMixin.java` | 68 | |
| `PylonProjectMixin.java` | 14 | |
| `gl/Surface.java` | 25 | adapter interface (this is the seam a replacement would implement) |
| **Direct Pylon-name coupling** | **about 400** | 0.7% of the code |
| Hitchless call sites using `surface.*` / PylonGl | about 14 mentions in 5132 lines | the 5132-line class is the *consumer*; most of it is present-thread logic, not Pylon code |
| `Pacer`, `Background`, `MinecraftMixin` (`Display` shim) | about 10 call sites | |
| `GLContext` shim | 14 call sites over 10 files | |
| LWJGL2 API drift | unknown (not measured) | 20-plus files use LWJGL2 signatures against LWJGL3 |

Features that go away if the Pylon hooks fail: Hitchless / present thread / ScanOut / BeamRace (about 5.1k + 1.5k + more lines of dependent features), vsync handling, the processMessages throttle, and `gluPerspective` mirroring. The rest of Nyxel (terrain, entities, batching, LazyDraw) stays active, but the OpenGL43/44 gates (`GLContext`) decide which GPU paths it can use.

## What would break

- Pylon renames `DisplaySdl` or its methods, or moves it: all four hooks silently drop (`require=0`). Nyxel no longer receives `afterUpdate`, so Hitchless never starts. No crash.
- Pylon renames or hides `surface`, `context` or `window`, or adds a second `GpuSurface`: `PylonGl.surface()` or `hiddenBinding()` returns null and Hitchless stays off (`PylonGl.java:25-30`, `:98-104`, `:157`).
- Pylon starts filtering events itself or calls `SDL_SetEventFilter`: two filters collide. Nyxel's `installEventFilter` runs once per process and replaces any earlier one (`:213-216`).
- Pylon stops being the window layer (a plain LWJGL3 or GLFW port): `DisplaySdl`, the SDL3 helper window and event filter, and the X11-window-id lookup all have to be redone. `Surface` already abstracts make/release/swap/vsync/shared/hidden, so about 300 lines of adapter code, plus the shim classes (`GLContext`, `Display`, `Project`) that Nyxel assumes exist.
- Pylon changes the GL or `Display` shim behaviour (a capability flag, `getDesktopDisplayMode` returning a wrong frequency): the Pacer falls back to 60 Hz (`Hitchless.java:~1060`, `Pacer.java:126-129`) and GPU paths switch off. No error is shown.

## Possible, unverified

- The `processMessages` throttle could delay or batch input events when a Pylon version adds work to that method (resize, IME, AppKit tracking at `DisplaySdl.java:372-373`). I did not test input latency under it.
- Other LWJGL2-only method signatures may exist in the unmeasured set (a compile-time-only check). Only the `glClearBuffer` case is documented.
- On macOS or Windows, `x11Window()` returns 0 and `RawMouse`/`ScanOut` stay off, which looks safe. I did not read their off-paths in full.

## Suggested Pylon-fork changes (small)

1. Add public accessors on `DisplaySdl` for the surface, native window handle and GL context, and a "present on another thread" hook, so the private-field reflection goes away.
2. Make `pollEvents` ignore events whose window id is not the game window. This removes the need for the global SDL event filter.
3. Add a documented API for Pylon's `GL`/`GLContext` capability handoff to another thread.

# P3: What does Pylon cost per frame?

Scope: Display.update/swap, event polling, input processing, the org/lwjgl/opengl shim, and Nyxel work wrapped around them.
Sources: Pylon at /tmp/p/pylon-main (paths below relative to it), Nyxel at /home/claude/nyxel/ornithe/src/main/java/dev/apex (shown as `apex/...`).
Labels: CONFIRMED = read in code. UNVERIFIED = inference about code outside these trees (SDL3, LWJGL 3.4.3 internals, drivers). No LWJGL or SDL jar was available locally, so those parts are not measured.

## Verdict: no problem

Pylon adds no per-GL-call layer. Its per-frame work is a few microseconds. Everything heavy per frame (full-frame blits, fences, extra threads) is Nyxel's own work, not Pylon's.

## 1. GL calls: no shim, no wrapper (CONFIRMED)

- `src/main/java/org/lwjgl/opengl/` contains only Display, DisplayMode, Drawable, GLContext, ContextCapabilities, OpenGLException, Pbuffer, PixelFormat, SharedDrawable, Sync and Util. There are no GL11/GL15/GL20 classes in the Pylon source tree.
- GL11, GL20, AL, ARB* and others are the real LWJGL 3.4.3 classes (`gradle/libs.versions.toml:5`). They are patched at build time. `build-logic/src/main/kotlin/pl/tomgirl/pylon/build/BakeLwjglTask.kt:112-120` lists the patched classes, and `merge()` at lines 56-98 copies the LWJGL2-signature methods into them.
- Most stubs are `@CompatStub("glX")`, which `delegate()` (BakeLwjglTask.kt:101-117) turns into a plain `invokestatic` forward to the real method. Examples in `build-logic/src/baked-patches/java/.../GL11Patch.java:41-50` and `GL20Patch.java:17-27`. After JIT inlining that costs nothing. A direct call in LWJGL3 form pays nothing at all.
- A few stubs do extra work:
  - `glDrawElements(ByteBuffer)` calls `nglDrawElements(memAddress(indices))` (GL11Patch.java:24), so it skips the buffer checks.
  - `glShaderSource(int, ByteBuffer)` copies to a byte[] and builds a String (GL20Patch.java:12-18). That happens only at shader compile.
  - `glGetString` has an inserted `pylon$assertContext()` (BakeLwjglTask.kt:85-96, GL11Patch.java:18-25). It does a `GL.getCapabilities()` lookup with try/catch. It is not a per-frame call in vanilla 1.8.9. In Nyxel it is reached only from the F3 mixin (`apex/mixin/DebugGlStringMixin.java:17`).
- No method-handle indirection, no per-call allocation, no per-call glGetError. `Util.checkGLError` (`src/main/java/org/lwjgl/opengl/Util.java:12-21`) is the only shim code that calls glGetError, and nothing in Nyxel references it. (Oddity: `ContextCapabilities.DEBUG` is hard-coded false, and the code reads `if (DEBUG) return;`, so the check is always live. It is unused, so it does not matter.)
- LWJGL's own per-call checks stay on. Nothing sets `org.lwjgl.util.NoChecks`; grep over Pylon and Nyxel finds no use of it. UNVERIFIED: buffer overloads therefore pay a capacity check per call. I would expect this to be in the noise (low tens of ns) next to the driver call. A launcher flag would remove it if wanted, with no Pylon change.
- `GL.setCapabilities` is used only on makeCurrent/releaseCurrent (`GlSurface.java:150-168`), not per call.

## 2. Display.update per frame (CONFIRMED)

`Display.update()` -> `DisplaySdl.update()` = `swapBuffers()` then `processMessages()` (`DisplaySdl.java:361-364`).

| Step | Code | Cost / note |
|---|---|---|
| swap | `GlSurface.java:177-182` -> `SDL_GL_SwapWindow`. `forceOpaqueAlpha` is Windows-only (`GlSurface.java:75-77`), so on Linux there is no extra GL work. | One native call. Driver/compositor time dominates, not Pylon. |
| processMessages | `DisplaySdl.java:366-388` | Resets 3 flags, calls `awaitAppKitTracking` (returns immediately off macOS). |
| `MainThread.run(this::pollEvents)` | `MainThread.java:24-43` | On Linux `DISPATCH` is false, so it runs inline. It still allocates a bound method ref plus a wrapper lambda per call and takes a `synchronized` lock. UNVERIFIED size: roughly 50-100 ns. Not worth a fix. |
| `pollEvents` | `DisplaySdl.java:404-488` | `SDL_PollEvent` loop and a switch. Input events are read straight from the native struct with no JNI per field. |
| `updateTextInputState` | `DisplaySdl.java:164-183` | Early return when state is unchanged. |
| `Keyboard.poll` | `KeyboardSdl.java:70-74` | One small byte-array copy. |
| `Mouse.poll` | `MouseSdl.java:102-117` | Seven field updates plus `arraycopy` of the button array. |

Per-event cost:
- Mouse motion is coalesced when grabbed (`MouseSdl.java:56-72`).
- The queues are preallocated ring buffers (`BoundedQueue.java:7-61`, capacity 512). There is no allocation per event.
- A full queue drops events silently (`claim()` returns null). Motion deltas still accumulate in `accumDx/accumDy` (`MouseSdl.java:214-221`), so camera input is not lost.

Estimate (my arithmetic, not measured): Pylon CPU per frame is about 1-5 µs. The upper end assumes an X11 event pump syscall inside `SDL_PollEvent` (UNVERIFIED: SDL3 internals, not in this tree).
- At 1 ms/frame (1000 fps): 0.1-0.5%.
- At 0.33 ms/frame (3000 fps): 0.3-1.5%.
- This is not meaningful frame-time cost.

## 3. Nyxel work around update/swap (CONFIRMED)

Nyxel mixes into `DisplaySdl` (`apex/mixin/PylonDisplayMixin.java`) and redirects Minecraft's loop (`apex/mixin/MinecraftMixin.java`).

- **Event polling is throttled** (`PylonDisplayMixin.java:41-58`).
  - Outside `update()`, `processMessages` is cancelled if less than 0.7 ms has passed since the last poll.
  - Inside `update()`, it is cancelled if a late poll happened in the last 50 ms and the last poll was under 8 ms ago.
  - At 1000-3000 fps this cuts SDL pumping to roughly 1-1.4 kHz at most. Per-frame Pylon cost is therefore mostly amortised away.
  - Side effect: Keyboard.poll/Mouse.poll are also skipped on cancelled frames. State accumulates and is delivered on the next poll.
- **Extra polls through reflection.** `Pacer.lateInput()` runs every frame via the Display.sync redirect (`MinecraftMixin.java:39-46`). It is gated to 1 ms (`apex/misc/Pacer.java:112-130`). It uses `Method.invoke`, and `mCreated.invoke` boxes a Boolean. That is under 100 ns per call and negligible.
- **Pacer.sync** (`Pacer.java:15-35`) returns immediately for fps >= 1000 or when vsync paces. Pylon's own `Sync.java` is only a fallback after Pacer fails.
- **Swap is taken over.** When Hitchless is active, `swapBuffers()` is cancelled (`PylonDisplayMixin.java:26-31`) and a separate present thread swaps (`apex/misc/Hitchless.java:1834-2000`). Hitchless starts after 120 `update()` calls (line 330-333). The present thread swaps at about 0.95 x the vblank period (`Hitchless.java:3302-3311`), so on the user's 75 Hz monitor the window swaps at roughly 79 Hz while the game thread runs uncapped.
- **`GlSurface` access** goes through reflection and unreflected `MethodHandle`s held in non-static-final fields (`apex/gl/PylonGl.java:36-110`). Cost is tens of ns once per frame; not a concern.
- **GL call rewriting.** `LazyRewriter` (`apex/gl/LazyRewriter.java:94-168`) rewrites every `invokestatic` on `org/lwjgl/opengl/*` in non-LWJGL classes, on by default (`apex/gl/LazyConfig.java:5-30`). Deferred calls (glEnable, glBindTexture, matrix ops, uniforms, etc.) go to `LazyState` and are applied only when a draw needs them. Most other GL calls get a preceding `LazyState.sync()` (`apex/gl/LazyState.java:1576-1586`): a `FramePasses.pending()` check, a `LazyDraw.n` check, and a thread compare. UNVERIFIED size: a few ns per call. It deduplicates redundant driver calls, so it is likely a net saving. Cost-per-call is not measured.

## 4. Per-frame work that costs real time or forces sync (all Nyxel, not Pylon)

1. **Hitchless full-frame copy every game frame** (`apex/misc/Hitchless.java:1264-1330`, called from `apex/mixin/MinecraftMixin.java` via `apex$present`). It does `glBlitFramebuffer` of the whole render target into a ring slot, then `glCopyImageSubData` or `glClearTexSubImage`, then `glGetTexSubImage` into a PBO (bound `GL_PIXEL_PACK_BUFFER`, so no CPU stall). I did not measure it. At 1080p RGBA8 that is about 8 MB written and 8 MB read per frame (~16 MB of VRAM traffic, ignoring depth). My arithmetic: at 2000 fps that is ~32 GB/s of extra traffic per extra full-screen pass. On an iGPU or low-bandwidth card this could matter; on a discrete card it is small. No sync is forced on the game thread.
2. **FrameFence** (`apex/gl/FrameFence.java:44-120`, `MinecraftMixin.java:75-87`): one `glFenceSync` per frame when wanted, plus `limitQueue(100 ms, 128 frames)` after present. It blocks the game thread (`clientWait`) only when more than 128 frames or more than 100 ms are queued. At 3000 fps, 128 frames is about 43 ms of queue, so the age limit is the one most likely to bite. It is a deliberate throttle, not an accident. Whether it hits in practice is UNVERIFIED (needs a profile).
3. **GpuClock thread** (`apex/misc/GpuClock.java:36-56, 113-195`). On AMD GPUs only (vendor 0x1002 and a readable `gpu_busy_percent`, lines 61-90), it starts a second shared-context thread that runs a compute shader plus `glFinish` in a loop to keep GPU clocks up. It targets 30% busy, or 95% while boosting (line 150-163). Boost triggers when `clockShare` is below 0.8, and it uses `pp_dpm_sclk` and `gpu_busy_percent` sysfs reads every 100 ms. Boost lasts 8 s at start and 1.5 s per trigger, with a 4 s cooldown. This is deliberate GPU load that competes with the game for GPU time. It adds nothing on non-AMD cards. Real cost is UNVERIFIED.
4. **glGetError / glGetInteger throttling is already done.** `Minecraft.logGlError` is cancelled and redirected to `FrameLean.poll` (`MinecraftMixin.java:52-62`), and `skipErrorPoll()` stops polling after 2000 calls (`apex/misc/FrameLean.java:62-64`). This removes the main vanilla 1.8.9 glGetError sync points. `Bindings.query` caches glGetInteger and re-reads only every 8192 calls (`apex/misc/Bindings.java:56-80`). `FrameHold.snapshot` does `glGetInteger(36006)` and `glGetError` only for the first few checks (`apex/misc/FrameHold.java:241-265`). I found no other unconditional per-frame sync in the paths I read.
5. **Reflex hook** replaces `glFinish` with a fence wait (`apex/mixin/ReflexClientMixin.java:16-36`) and only exists if `io.tythee.ReflexClient` is present.

## 5. Top 3

1. **Pylon itself is cheap per frame.** No GL wrapper layer, no per-call allocation or MethodHandle, and 1-5 µs of event/input work per `update()`, further throttled to about 1 kHz by Nyxel. At 0.3-1 ms frames that is well under 2% (`DisplaySdl.java:361-388`, `PylonDisplayMixin.java:41-58`, `GL11Patch.java`, `BakeLwjglTask.kt`).
2. **The real per-frame overhead is Nyxel's Hitchless full-frame blit/copy plus PBO readback every frame** (`Hitchless.java:1264-1330`). It adds roughly 16 MB of VRAM traffic per frame at 1080p with no CPU sync. Worth a measurement if low-end GPUs matter.
3. **Two deliberate background loads can steal GPU time at very high fps**: GpuClock (AMD only, `GpuClock.java:113-195`) and FrameFence throttling (`FrameFence.java:44-120`). Neither is Pylon's.

Minor, no action needed: `MainThread.run(...)` allocates two small objects and takes a lock per `processMessages` call even on Linux (`MainThread.java:24-43`, `DisplaySdl.java:375`).
