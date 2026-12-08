# P0 fixes: review request

Branch `claude/p0-fixes`. Verified for every commit: `./gradlew :ornithe:1.8.9:test` green, `tools/gate.sh full` ok (includes red-green: each `fix(` test fails on its parent, passes on the commit). **Not verified:** the game was not launched (no harness exists, no GPU here), so no change was seen running.

All items were re-read in current code first; all were reproduced (none "not reproduced"). Line numbers in FIX-LIST were stale, found by quoted code.

| Commit | Item | Change | Test |
|---|---|---|---|
| f26f8a2 refactor | - | `PagePool` (free extents + limbo) extracted from `Arena`, no behaviour change | - |
| 7880f31 | P0.1 | `install()` freed a page with `discard` after `write()` had queued a GPU copy into it (two sites, after `addTwin` failure). Now `Arena.abandonWritten` puts it in limbo. The pre-write `discard` sites stay (nothing queued). | `PagePoolTest` |
| 0c0be6f | P0.5 | `__GL_THREADED_OPTIMIZATIONS` set to `0` instead of `1`; user-set value still left alone. Not GPU-gated (that is Stage 2c). | `EnvDefaultsTest` |
| c4315c5 | P0.3 | Both begin/tessellate/end sites in `McHost` (`fluid`, `emit`) reset the builder on throw (`SafeDraw.abort`). | `SafeDrawTest` (fake builder; does not run `McHost`) |
| fb1672d | P0.4 | Shader init failure is final (`InitOnce`), logged once with the throwable. `TerrainMixin` then stops cancelling vanilla `render`, `setupRender`, `markDirty`, `compileChunksUntil`. No storage distance was altered anywhere, so nothing to restore. | `InitOnceTest` |
| 5f1ca9b | PR.2 | `skipFrame` no longer waits when Hitchless is off/dead (`FramePacing.waitNs`). | `FramePacingTest` |
| df87612 | P0.2 step 1 | Cull thread reads `ChunkIndex.LOADED` (concurrent map fed by `ClientChunkCacheMixin` on generate/unload, cleared on setWorld) instead of `world.getChunkAt`. | `ChunkIndexTest` |

## Not done / risks
- **PR.2 second half** ("when active, only pace frames that are actually skipped"): not done; changes frame-gate timing, needs a measurement.
- **P0.2 remaining:** `OpacityCache` still reads block data from the chunk objects off-thread (array reads, no structural race, but unsynchronised); the cull thread still holds a `World`. Needs a main-thread snapshot like `WorldSnapshot`, and the R `getChunkAt` thread assertion. Assumes `generateChunk` is the only path that inserts chunks into the client map (unverified); a missed chunk reads as non-opaque.
- **P0.4:** the fallback frame hands over to vanilla mid-session: frame 1 draws no terrain; chunks dirtied before the failure were not marked in vanilla's renderer, so it may show stale chunks until they change. Untested with a forced compile failure (`H` check needs the harness).
- Tests for P0.1/.3/.4/.5 cover the extracted pure decision, not the call sites; wiring is verified by compile only.
- New catch-all in `InitOnce` replaces the one removed from `Terrain.draw` (banned baseline unchanged, gate ok). No new threads, GL passes or buffers.
