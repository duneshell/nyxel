# Stage 1: LWJGL 3 `*C` classes called directly (partial)

Branch `claude/stage-1-lwjgl3`, **stacked on `claude/p0-6-8` (PR #13), not on main**: merge #13 first, or this PR's diff includes it. `tools/gate.sh full`: ok. **Not verified: nothing was run in game** (no GPU, no client). Every changed call site is a draw, state or buffer call in the Hitch* renderers, so the first in-game run of each is its first test.

## What changed
- `ornithe/build.gradle.kts`: LWJGL 3.4.1 `lwjgl` and `lwjgl-opengl` in a `lwjgl3` configuration appended to the END of the compile classpath (both LWJGL versions define `org.lwjgl.opengl.GL11`; the code uses the LWJGL 2 one, verified by a probe that compiled `GL11.glUniformMatrix4` and a `GL45C` call). Compile-only: the game supplies LWJGL 3 at run time, as before.
- A script (not hand edits) turned `name = h("GL45C", "glFoo", ...)` plus every `name.invoke(args)` into `GL45C.glFoo(args)` where the handle was only ever invoked: `HitchTerrain` (all), `HitchWorld` (all), most of `Hitchless`, `HitchShadow`, `BeamGame`, `GpuClock`. About 170 handles removed. `bindFb` (a handle folded with `LazyState.fbForget`) became a method doing the same two calls.

## Not done, and why
48 `h("GL..")` sites and every non-LWJGL `MethodHandle` remain:
- Handles that are null-checked or created inside `try`/`catch` as capability probes (`blit`, `copyImage`, `texSubImage`, `namedDrawBuffer`, `clearNamedFb`, `clearBufferfv`, `scissorH`, `uniform4fH`, `createBuffer`...). Converting them means replacing "handle is null" by a `GLCapabilities` check; that changes fallback behaviour, so it was not done in a mechanical stage.
- `QueryHook`, `Sync`, `Indexed`, `IndirectCount`, `QueryMirror`, `FrameLean`, `AudioDevice`, `Pacer`, `PylonGl`: reflection/bytecode-hook design, not `h()` handles; `Native`/`RawMouse`/`Vblank`/`ScanOut`/`ThreadNice` use Java FFM downcalls to libc/X11/Windows, not LWJGL (Gl3Shim does not apply to them).
- The plan's "done when" (`grep MethodHandle` only in Gl3Shim) is therefore not met; no `Gl3Shim` was needed (no name collision: the `*C` classes do not exist in LWJGL 2).
- The Pylon Maven artifact could not be reached (`maven.cloverclient.com` is blocked in this environment), so **the LWJGL version Pylon bundles is unknown**; 3.4.1 is the plan's expected 3.4.x. If Pylon bundles an older LWJGL that lacks a method used here, the failure is a `NoSuchMethodError` at the first call instead of the old link-time exception.

## Behaviour risk
Before, a missing LWJGL 3 class failed inside `link()` (`catch Exception`); now it is a `NoClassDefFoundError` at the first call. Callers of those paths already catch `Throwable` (the handles declared `throws Throwable`); I did not audit each one.
`docs/COSTS.md`: four rows added. The gate's cost count rose because calls that were hidden in handles are now visible `glDraw*`/`glBufferData` text; no pass or allocation was added.
