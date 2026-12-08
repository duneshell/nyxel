# Nyxel fix list (audit of min22 against docs/SODIUM-LESSONS.md)

Source audited: nyxel-source-322.252-min22. Paths are relative to `ornithe/src/main/java/dev/apex/`. Row numbers refer to `SODIUM-LESSONS.md`.
✔ = confirmed by reading the code a second time. Unmarked = found by one reviewer; confirm it before fixing, and if the code does not do what the item says, write "not reproduced" in the PR and skip it.

## Status on main (2026-12-08)

- Merged: Stage 0b gates (#2), Stage 0c tests (#3), P0.1-P0.5 + PR.2 + P0.2 step 1 (#4), ratchet tests baseline (#5), P1.3-P1.6 + shader-failure ordering (#6), GPL-3.0-or-later (#7). P1.1 and P1.2 were not reproduced (already fixed in min29).
- Merged in #2: P1.22, P1.23, P1.25, P1.26 (all reproduced; not verified in game, see `reviews/p1-entities-request.md`). P1.24 was merged in #2 and reverted in `claude/p1-24-revert`: deferred (plan, Rule 2). P1.23's removal of `Tableau.admit`/`admitPlayer` stays.
- Open next, in the plan's order: P1.27 and P1.28, then the vanilla oracle and the parity harness, then PR.1-PR.10.

## Status after min29 (checked against the min29 source)

- **Fixed in min23–29:** P1.1 (stained glass back in translucent), P1.2 (glass faces drawn as vanilla), P1.7 (OIT removed, sections drawn back to front; per-section GPU sort kept), P1.19 (stale builds now installed, then rebuilt), Investigate 5 (client light engine and sky-column mixins removed, vanilla lighting), Investigate 10 (fog start/end no longer rounded).
- **Partly fixed:** P0.2. The Nyxel-Voxel thread no longer copies the live world. The cull thread still reads it (`cull/OpacityCache.java:61`), and the chunk-map mixin still lets other threads read the vanilla map unlocked.
- **Still open, unchanged:** P0.1, P0.3, P0.4, P0.5, P1.3 (SectionLod still used, `mc/McHost.java:287`), P1.4, P1.6, P1.8 (`Shaders.java:279`), P1.9, P1.12, and every item not listed above. Line numbers in `terrain/Terrain.java` moved by about +20; re-find by the quoted code, not the number.
- **New in min24–29, owner decision needed (not vanilla behaviour):** other entities are drawn at the newest server position with a spring instead of vanilla's 3-tick interpolation; boats and minecarts snap to packet positions; hits play the hurt flash and sound before the server confirms them (a hit the server rejects still flashes). These change what the player sees, so under R1 they need either the owner's explicit exception in `docs/RULES.md` or removal.

## How to work this list

- One item per commit: `fix(<area>): <what>` with `Refs FIX <id>, SODIUM-LESSONS <row>` in the body.
- Every fix gets a test that fails on the old code and passes on the new one (type from the lesson's Check column). Show both runs.
- Order: P0, then P1, P2, P3, P4. Do not start a tier before the previous one is green in CI.
- Rule for every fix: the picture equals vanilla. Where an item removes a speed-up that changes the picture, remove it or replace it with a version that keeps the picture exact. Do not add an option to keep the old behaviour.
- After P4, run the "Investigate" section: for each item either prove it with a failing test and fix it, or write why it is fine in `docs/PARITY.md`.

## P0: corruption and crash

| ID | Where | Problem | Fix | Row |
|---|---|---|---|---|
| P0.1 ✔ | terrain/Terrain.java:971-993, terrain/Arena.java:118-120 | `install` frees an arena page with `discard` right after `write` queued a GPU copy into it. The next install in the same `upload()` can get the same page, and both copies run in one dispatch with no order. | A page whose copy is queued goes to limbo, like retired pages, and is only reusable after the copy's fence. Alternatively, remove the queued job when discarding. | 3.26, 2.8 |
| P0.2 ✔ | mixin/ClientChunkCacheMixin.java:36-38, misc/VoxelWorld.java:257-438, cull/OpacityCache.java:57-66, cull/CullEngine.java:189,215 | The `Nyxel-Voxel` worker and the `Apex-Cull` thread read the live client world (chunk hash map, block states, light, biome colours, models) while the game thread loads and unloads chunks. The vanilla hash map is not safe for a concurrent reader. | Workers read only main-thread snapshots: copy the block/light data they need on the client thread (the terrain mesher already does this with `WorldSnapshot`) and hand the copy over. No worker calls into `ClientWorld`. Add an `R` assertion in debug builds that `getChunkAt` runs on the client thread. | 8.15, 8.14, 8.19, 8.22, 8.39 |
| P0.3 ✔ | mc/McHost.java:223-225, 273-275 | The thread-local `BufferBuilder` is begun and ended with no try/finally. If a model throws, the builder stays in drawing state and every later block on that thread fails with "Already building". `fluid()` swallows the throw and then calls `begin` again. | Wrap every begin/tessellate/end in try/finally that resets the builder. `U`: a model that throws, then a normal block on the same thread, builds correctly. | 2.80 |
| P0.4 ✔ | terrain/Terrain.java:1191-1201, mixin/TerrainMixin.java:76-111 | If the terrain shaders fail to compile or link, nothing draws the world (vanilla's chunk renderer is already cancelled). | On shader failure, turn off the Nyxel terrain path and let vanilla's chunk renderer run (stop cancelling it, restore its storage distance). Log the full compile log once. `H`: force a compile failure, the world still renders. | 6.6, 6.37 |
| P0.5 ✔ | Overdrive.java:75, 145-150 | Sets `__GL_THREADED_OPTIMIZATIONS=1` for every Linux user who has not set it. On NVIDIA's driver this crashes or slows Minecraft. | Set it to `0` (the NVIDIA rule), still leaving a user-set value alone. | 6.1 |
| P0.6 | terrain/Shaders.java:26,31 (`const int CORNER[6]`), :358 (`const int IDX[36]`) | `const` arrays in shaders failed to link on Intel in Celeritas. With P0.4 unfixed this means a blank world. | Replace with vector constants or arithmetic on `gl_VertexID`. | 6.33, 6.23 |
| P0.7 | misc/Legion.java:2107-2110 | Entity vertex attributes at unaligned offsets (offset 25) and a packed 2_10_10_10 attribute (also misc/HitchShadow.java:1174). Some drivers, possibly Zink, misread unaligned attributes. | Align every attribute offset to 4 bytes; pack small fields into one 32-bit attribute; use byte/short/float types. | 6.31, 6.18 |
| P0.8 | terrain/Oit.java:48,253, terrain/Terrain.java:1496,2059, misc/Hitchless.java:1829 | Draws with an empty VAO (no attribute 0 enabled). Undefined on compatibility-profile drivers. | Enable attribute 0 with a small placeholder buffer, as the main terrain VAO already does (Terrain.java:1412-1414). | 6.35 |
| P0.6.1 | terrain/GpuMesher.java:25-28 | `const` arrays (`DIR`, `FACING`, `CORN`, `REMAP`) in the compute mesher, the same pattern as P0.6. **Open** (not part of the P0.6 row; whether it fails on Intel is unknown). | Replace with packed integer constants as in `Shaders`, with a decode test. | 6.33 |

## P1: the picture differs from vanilla (breaks docs/RULES.md)

| ID | Where | Problem | Fix | Row |
|---|---|---|---|---|
| P1.1 ✔ | mc/McHost.java:259-262 | Stained glass is forced from the translucent layer to cutout, found by comparing `Block.toString()`. Semi-transparent texels lose blending. | Remove. Stained glass stays translucent. | 4.26, 12.22 |
| P1.2 ✔ | misc/BlockMesh.java:190-205, 314, 386 | `glassBehindGlass` culls faces between clear and stained glass and between different colours. Vanilla culls only between equal states. Also uses `toString()` matching. | Remove; cull only where vanilla's `shouldRenderFace` says so. `O`: random glass arrangements, face set equals vanilla's. | 5.38, 5.4, 5.43 |
| P1.3 ✔ | misc/SectionLod.java, mc/McHost.java:290-361, mc/Renderer.java:109 | Far sections are built without plants, sugar cane, torches, rails, ladders, redstone wire and cobwebs. Always on. | Remove `SectionLod`. If its speed matters, measure and find a lossless saving instead. | 12 (parity) |
| P1.4 ✔ | cull/CullEngine.java:105, mixin/EntityRenderDispatcherMixin.java:19 | Entity occlusion culling exempts only players. Named mobs and named armor stands (Hypixel holograms) behind walls lose their name tags. | Never occlusion-cull an entity whose name tag vanilla would draw (custom name visible, or name shown on look). `H`: hologram behind a wall stays visible. | 10.10, 1.10 |
| P1.5 | misc/Visibility.java:60-65, mc/Renderer.java:132-146, mixin/TerrainMixin.java:119-130 | The Hi-Z entity mask has the same gap as P1.4: entities hidden by it are skipped whole, name tag included. | Same exemption in the Hi-Z path. | 1.10 |
| P1.6 ✔ | mc/WorldSnapshot.java:33-36, 139 | At most 64 block entities per section are collected; the rest are silently dropped. | Growable list, no cap. `U`: a section with 300 chests renders all 300. | 7.x (silent drop) |
| P1.7 | terrain/Terrain.java:2805-2850, terrain/Oit.java | Translucent sections (except flat sheets) use weighted-blended OIT instead of back-to-front blending. Own docs admit error; coplanar quads at the same depth lose one; 4+ layers unmeasured. | Draw translucent geometry sorted back to front (the GPU sort already exists). Keep OIT only if `/nyxelshot` diffs against vanilla are exactly zero on a test scene with stacked glass and water. | 4.5, 4.22 |
| P1.8 ✔ | terrain/Shaders.java:327-330 | Sections with more than 4096 translucent quads are not sorted. | Sort them too (multi-pass or a global-memory sort). `P`: random sections up to 20 000 quads come out back to front. | 4.50 |
| P1.9 | terrain/Terrain.java:1180-1185, 2079-2100, Shaders.java (`uFogCull2`) | Sections beyond fog end + 2 are culled, but the sky behind is not fog-coloured, so sky shows where vanilla showed fog. docs/PARITY.md:28 says this is not done. | Remove the fog cull (matches PARITY.md), or set the clear colour to the fog colour for those pixels and prove equality with `/nyxelshot`. | 11.10 |
| P1.10 | terrain/Shaders.java:38, 80-96 | Fog always uses radial distance. Vanilla 1.8.9 uses radial only when `GL_NV_fog_distance` exists; on Mesa/Zink it fogs by eye depth. | Pick the metric the same way vanilla does (check the extension). `O`: fog factor per pixel equals vanilla's on llvmpipe. | 11.24, 11.2 |
| P1.11 | mixin/TextureAtlasMixin.java:80-106 | When the animation budget runs out, `tick()` is skipped up to 3 times, so animations fall behind vanilla. | Always tick (advance frame and time); only skip the upload. AnimSpriteMixin.java:40-55 already does it right. | 9.4, 9.24 |
| P1.12 | misc/ParticleCull.java:36-62, mixin/ParticleManagerMixin.java:63-79 | Particles beyond 48 blocks or 0.75 blocks behind the camera plane are not drawn, and beyond 60 blocks are removed from the world under load. | Cull only outside the frustum with a box grown by the particle's size (lesson 1.11). Never remove particles from the world. | 10.11 |
| P1.13 | mixin/EntityMixin.java:39-56, mixin/ParticleRenderMixin.java:36-82 | Entity light cached for 4 ticks and particle light per tick, ignoring partial ticks and block changes. Flame and spell particles get the wrong brightness. | Call the entity's own brightness method; cache only when the class does not override it. | 10.6 |
| P1.14 | mc/Renderer.java:93-100, terrain/Terrain.java:1539-1541, 2568-2575, Shaders.java:251-252, mixin/TerrainMixin.java:75-84 | In third person the cave flood, per-facing cull and fog cull use the eye or feet, not the real camera (up to 4 blocks away). Faces near the camera can be dropped. | Use the real camera position (with the third-person offset) as the origin for every cull. | 1.53, 1.55, 1.13 |
| P1.15 | terrain/Terrain.java:1532-1563, cull/CullEngine.java:227-296 | No handling for a camera inside an opaque block (spectator, no-clip). Terrain and entities beyond walls vanish. | When the camera's block is opaque or the player is in spectator mode, turn off occlusion culling (flood treats all faces as open; ray cull off). | 1.57, 1.21 |
| P1.16 | terrain/Terrain.java:2991-3023, mixin/TerrainMixin.java:88-112 | Beacons, end portals and end gateways are drawn only if their section passes frustum and Hi-Z. A beam whose base is off-screen or behind a hill disappears. | Keep a global list of block entities with unbounded render boxes and draw them without section culling. | 1.33, 1.40, 1.44 |
| P1.17 | terrain/Terrain.java:617-623, 328-361, 1575-1580 | A section that becomes empty keeps its old connectivity, so it still blocks the flood. | On release to empty, set `conn` to all-open and mark the flood dirty. | 1.4, 1.25 |
| P1.18 | terrain/Terrain.java:445-458, 641-646, 824-831, 148, 629-636 | The snapshot reads all 9 chunks, but readiness and re-dirty check only the 4 orthogonal ones; the hold is skipped within 2 chunks and expires after 250 ms. A late diagonal chunk leaves corner light/AO seams. | Check and re-dirty on all 8 neighbours; when a held section builds early, re-dirty it when the missing chunk arrives. | 2.19, 2.24, 2.36 |
| P1.19 | terrain/Terrain.java:958-966, 603-640 | A section re-dirtied faster than its build time never gets a new mesh (finished meshes with an old version are discarded). Only sections within 12 blocks escape. | Install the newest finished mesh even if newer changes are pending, then rebuild again. | 8.9 |
| P1.20 | terrain/Mesh.java:75-83, terrain/GpuMesher.java (`enc`) | Positions packed into [-4, 28) with a silent clamp; oversized modded/tessellator geometry is distorted. | If any vertex is outside the range, keep that section's geometry in full floats (or split it). | 4.17, 4.2 |
| P1.21 | terrain/Merge.java:15-17, terrain/Shaders.java:47-48 | Translucent vertex alpha cut to 16 levels by truncation. | Keep full 8-bit alpha, or round; only matters for non-vanilla geometry but is cheap. | 5.56, 4.45 |
| P1.22 ✔ | misc/Legion.java:660-672, ApexConfig.java (`legionLodBlocks = 40`, `playerLayerLodDistance = 48`, `playerOverlayLodDistance = 14`, `npcMid = 48`) | Distance LODs on entities, on by default: Legion zeroes model parts beyond 40 blocks; player armour, held item and cape layers are dropped beyond 48; player overlay beyond 14. Vanilla draws all of them at any distance. | Remove every entity LOD. If a distance saving is wanted, it must be exact (e.g. sub-pixel parts proven invisible by projected size and tested with `/nyxelshot`). | 12 (parity), rule "vanilla is the oracle" |
| P1.23 | misc/FirstSight.java | New entities are withheld from drawing under a per-frame budget, so they appear later than in vanilla. | Never withhold drawing; budget only work that does not change the frame (e.g. preparing a cached path while vanilla's path draws the entity). | 12 |
| P1.24 | misc/Tableau.java, docs/APEX-ornithe.md:706-743 | Pose-and-replay keeps records and re-poses them with Nyxel's own maths for up to 8-12 s, skipping vanilla's model walk and other mods' render hooks. | Vanilla's own render code runs for every entity every frame; Nyxel may only record and replay its output for that same frame, or reuse it when the inputs are bit-identical. Fall back to vanilla for any entity class whose render methods another mod transforms (with P3.3). **Deferred (plan, Rule 2):** not removed; the pose-and-replay stays until an oracle test or parity scenario shows whether it differs from vanilla, then it is fixed or removed with the failing case in the commit. | 12, 7.21 |
| P1.24.1 | Pose oracle: sheep | Sheep pose needs the entity (`renderMobAnimation`); `PoseKindsOracleTest` skips it. | Extend the oracle to sheep with a null-world entity. **Open** (not verified in #9, #10, #11). | 12 |
| P1.24.2 | Pose oracle: creeper, spider, other tree models | `EntityEngine.poseTree` kinds are not compared with vanilla. | Oracle per tree model against vanilla `setAngles`, adult and baby. **Open** (not verified in #9, #10, #11). | 12 |
| P1.24.3 | Pose oracle: zombie/skeleton sneak shift | The 0.2 shift reads the entity (`entity.isSneaking()`); the oracle passes a null entity. | Oracle with an entity. **Open** (not verified in #9, #10, #11). | 12 |
| P1.24.4 | Oracle scope: GPU path and meshes | Oracles compare bone matrices only; `Legion` GPU skinning and vertex meshes (need the mixin accessors) are not compared with vanilla. | Parity scenario (screenshot diff) or an in-game oracle. **Open** (not verified in #9, #10, #11). | 12 |
| P1.24.5 | Look hash: player path | `playerLook` shares `extras` with `mobLook`, but `LookHashTest` only builds mobs (no player without a world). | Test with a player built over a stub world. **Open** (not verified in #9, #10, #11). | 12 |
| P1.24.6 | Look hash: inputs reached through helpers | The audit lists getters the render classes call directly; an input read through a helper they do not name directly may be missing. | Parity scenario: change each entity state in game, compare the replayed frame with vanilla. **Open** (not verified in #9, #10, #11). | 12 |
| P1.27.1 | Cull margin: frame time unmeasured | P1.27 was verified by property tests only; the culling gained while moving and the loss from the conservative test are not measured. | `/nyxelbench` before/after in game. **Open** (not verified in #9, #10, #11). | 12 |
| P1.25 | cull/CullEngine.java (visibility from 2-3 frames ago) | A cached "occluded" result is used after the camera has moved, so an entity can stay hidden while it is already visible. | Trust a cached result only while the camera and the entity box stay within what the test measured; otherwise draw it this frame. | 1.10, 1.9 |
| P1.26 | cull/CullEngine.java, mc/Renderer.java (`entityVisible`), cull/NameTag.java (after PR #6) | PR #6 stops culling any entity whose name tag vanilla draws, so the whole model is drawn behind walls although only the tag is visible there (vanilla draws tags see-through). | Cull the model as before, but still draw the name tag of a culled entity exactly as vanilla's `renderNameTag` would. Replace the P1.4/P1.5 exemption with this. Test the decision (model hidden, tag drawn) as a pure function; parity harness: hologram and named mob behind a wall. | 1.10 |
| P1.27 | cull/CullTrust.java (after P1.25) | Occlusion results are trusted only for a bit-identical camera in the same tick, so entity and block-entity occlusion culling is effectively off while the camera moves. | Make the test conservative: test the box enlarged by a margin and trust the result while the camera stays within that margin of where it was tested (and the entity box within its enlarged box). Never hides a visible entity; works while moving. Property test: random camera moves within the margin never flip a visible entity to hidden. | 1.10, 1.9 |
| P1.28 | misc/Tableau.java and Legion.capture/requeue/Pose | Dead code, only if P1.24 ends in removal. | Delete only if P1.24 ends in removal; otherwise nothing to do. | 13 |
| P1.29 | misc/StillCache.java, misc/NpcPose.java, misc/HitchShadow.java, ReplayGame, mixin/NpcTickMixin.java | Replay and tick-skipping paths not yet checked against Rule 2. | After the oracle and parity tools exist: test each; keep if identical to vanilla, else fix or remove. | Rule 2 |

## P2: leaks (all ✔ confirmed)

| ID | Where | Problem | Fix | Row |
|---|---|---|---|---|
| P2.1 ✔ | terrain/Staging.java:29-38, 305-322 | `delete()` polls each gate once and then drops it; fences that have not signalled yet are never deleted. Same for `oldRanges`. | On delete, wait (`glClientWaitSync` with a short timeout) or move pending fences to a list deleted once signalled. | 3.37 |
| P2.2 ✔ | terrain/Staging.java:205-236 | The persistent ring (up to 32 MB) and the visibility ring go into a static 16-entry `LATER` list that is only swept by a live `Staging`. After leaving a world they stay allocated; when the list is full the oldest buffer is deleted without waiting. | Sweep from the frame loop, not only from a live `Staging`; at renderer close wait for the GPU and delete everything. Never delete without the wait. | 3.13, 3.20 |
| P2.3 ✔ | cull/CullEngine.java:25-29, 86-91, 169-175, cull/OpacityCache.java:17-25 | After leaving a world, snapshot arrays and `OpacityCache.world` keep the old world in memory until the next world. | Clear them on world change. | 2.30, 2.31 |
| P2.4 ✔ | terrain/Mesh.java:26-50 | Each worker's scratch arrays double and never shrink; one huge section pins the peak size. | At the start of a build, shrink arrays that are far above the last N builds' need. | 3.18 |
| P2.5 | mixin/TextureAtlasMixin.java:68 | `apex$late` IdentityHashMap keeps sprites across atlas reloads. | Clear on reload. | 9.x |

## P3: compatibility

| ID | Where | Problem | Fix | Row |
|---|---|---|---|---|
| P3.1 | mixin/GlHookPlugin.java, apex.mixins.json | About 190 mixins, all required, none can be turned off. | Group mixins by feature; `shouldApplyMixin` checks the feature's kill switch (Stage 2 of the main prompt). | 7.1 |
| P3.2 | mixin/FrustumTestMixin.java:19-27 | `@Overwrite` of `FrustumCuller.isVisible`, which other mods hook. | Replace with an inject or `@WrapOperation` that keeps the result for others. | 7.16 |
| P3.3 | mixin/ModelPartBatchMixin.java:13-33, misc/EntityEngine.java:1103 | The GPU entity path cancels `ModelPart.render` with no check whether another mod hooks it. | Detect other transformers of the bypassed methods at startup and turn the fast path off for them. | 7.21 |
| P3.4 ✔ | mc/McHost.java:260, misc/BlockMesh.java:194-199 | Blocks identified by `toString()` text. | Removed by P1.1/P1.2; add an `A` rule banning `toString()` comparisons on blocks. | — |

## P4: maintainability

| ID | Where | Problem | Fix | Row |
|---|---|---|---|---|
| P4.1 | terrain/Arena.java:50,52,185,187 | Arena buffers allocated with a static hint but sub-updated on every remesh. | Dynamic hint. | 3.23 |
| P4.2 | misc/Hitchless.java:605 | `glMapNamedBufferRange` result not null-checked (all other sites check). | Check and fail with a clear message. | 3.38 |
| P4.3 | mc/McHost.java:79-92 | `classOf` is get, classify, put without a lock; two threads can register duplicate GPU classes. | `computeIfAbsent` or re-check under a lock. | 8.5 |
| P4.4 | terrain/Terrain.java:731-748 | Build failures log only `toString()` and section coordinates. | Log block, position and stack trace once per distinct failure. | 8.8, 8.24 |
| P4.5 | terrain/Terrain.java:938-950 | On GPU-mesher failure, every batch parent is snapshotted in one frame, bypassing the per-frame budget. | Route through `wantBuild`/`drainSnaps`. | 8.30 |
| P4.6 | 11 call sites (terrain/Gpu.java:104, misc/LabelGpu.java:94, misc/GuiEngine.java:97, …) | Shader source and compile code duplicated. | One `ShaderProgram` helper; `A` rule: one call site for `glShaderSource`. | 6.3 |

## PR: performance regressions since v22_1 (all entered in the v22_1 → min21 cut)

v22_1 drew ~2–3k fps where min31 draws ~1k (same scene, Hitchless off). Fix in this order, measuring frame time on Zink and on a native driver after each item (presented frames only, MangoHud or the restored bench).

| ID | Where (min31) | Problem | Fix |
|---|---|---|---|
| PR.1 ✔ | `gl/` (v22_1 `gl/GlThread.java:765-776`), `Overdrive.java:66-67` | The GL thread was off by default in v22_1 (`GlThread.java:765-776` reads `gl.thread`, default false), so its removal is not the cause of the ~2× drop and it is not coming back. The cause is unknown. | Find the cause by measurement: restore the profiling tools (Stage 4 `Bench`, per-pass timing) and compare v22_1 and current main in the same scenes; fix what the numbers show. |
| PR.2 ✔ | `misc/Hitchless.java:1407-1414`, called from `mixin/MinecraftMixin.java:68` | `skipFrame()` waits until 0.4 ms after the previous frame **even with Hitchless off** (no on/off check before the wait). Caps the game at about 2,500 fps on any PC. | Return immediately when Hitchless is inactive; when active, only pace frames that are actually skipped. |
| PR.3 ✔ | `terrain/Terrain.java:180` (`BANDS = 4`), `drawIndirectAt` | 4 indirect-count draws per opaque layer (12 per frame instead of 4), each through a MethodHandle and a state sync; the cull shader writes 4× the commands. | One draw per layer, unless measurement shows the bands win; record the measurement in `docs/COSTS.md`. |
| PR.4 ✔ | `terrain/Terrain.java:2044-2048` | The occlusion box pass re-arms after 600 *frames* idle, not a fixed time. At 1k fps it turns on every 0.6 s and runs most of the time, drawing a cube per section with an SSBO write per fragment, even where it hides nothing. | Gate it by time, and keep it on only while it measurably removes sections. |
| PR.5 | `misc/GpuClock.java:100-165`, started at `Hitchless.java:398` | On AMD cards with Hitchless on: a background thread dispatches compute and calls `glFinish` in a loop to hold the GPU clock up, competing with the game's frames. Absent in v22_1. | Remove, or prove a net gain in frame time and list it in `docs/COSTS.md`. |
| PR.6 | `terrain/Terrain.java` `preCull` (~1805-1869), `HitchlessWorldMixin` | A separate per-frame pre-cull: counter reset, up to 3 compute dispatches with barriers, a pre-sort, a visibility copy and a fence. It is repeated in `drawGpu` when the camera moved. | Cull once per frame. |
| PR.7 | `mixin/FirstPersonHandMixin.java:14,19`, `MiningOverlayMixin.java:17`, `Tableau.java:570`, `misc/Legion.java:1736-1741` | Extra Legion flushes per frame (dozens of GL calls each); `PASSES` went from 4 to 10, and each flush now hashes every record float. | Fold these into the existing flushes; drop the per-flush hash or prove it saves more than it costs. |
| PR.8 | `terrain/Terrain.java:2759` | `compactStep` calls `arena.fragmentation()` every frame (v22_1 gated it to every 8th frame). | Restore the gate. |
| PR.9 | `gl/LazyRewriter.java:143-153`, `gl/LazyState.java:1555` | `invFilters()` after every `glBindBufferRange` resets the state-dedup caches several times per frame, so redundant binds go through to the driver again. | Invalidate only the binding that changed. |
| PR.10 | `misc/NetLerp.java`, `FrameEntityMixin`, `HeadYawMixin`; `HoldGate` in `FrameHold`/`HudHold`; `GlStateManagerMixin` blend injections; `fogKey()` twice per frame; `pathTune()` | Small per-frame costs, about 20–100 µs together with many entities. | Measure, then cache or remove each. |

## Investigate (unproven; prove with a test or document as fine)

1. `mc/McHost.java:156-159`: if `isChunkLoaded` is always true on the 1.8.9 client, missing neighbours come back as `EmptyChunk` and the neighbour hold never fires (affects P1.18).
2. `terrain/Merge.java:34-135`: merged base and overlay quads are coplanar but share no vertices; possible z-fighting on grass sides.
3. `mc/McHost.java` `enclosed`: skips blocks surrounded by opaque cubes without asking `shouldRenderFace`; wrong only for modded blocks.
4. `misc/BlockMesh.java:371`, `misc/PlantMesh.java:143`: flat path offset hash without y; compare with vanilla 1.8.9.
5. `mixin/ChunkSkyColumnMixin.java:35-82`, `misc/LightEngine.java`: client sky-light handling replaces vanilla's; check chunk-edge sky light against vanilla with the oracle.
6. `terrain/Terrain.java:1238`: translucent discard at 0.004; check vanilla's alpha-test state in its translucent pass.
7. `terrain/Terrain.java:1930`: stale GPU sort if a rebuild lands on the old page before a sort ran.
8. `terrain/Terrain.java:1540-1552`: old flood used for a frame or two after entering a new section.
9. `mixin/SkyMixin.java:98-155`: whole sky pass skipped underwater and under blindness; vanilla may still draw sun/moon/stars.
10. `terrain/Fog.java:21-41`, `terrain/Terrain.java:1269`: fog start rewritten; `Fog.stretch` never written.
11. `mixin/AnimSpriteMixin.java:34-36`, `misc/Extras.java:8-26`: animation kind chosen by sprite name containing "water"/"lava".
12. `misc/Vblank.java:270-292`, `misc/GpuClock.java:57-70`: DRM card chosen independently of the GL device (hybrid laptops).
13. `misc/EntityEngine.java:159-162`: fast cuboid path without exact-class check on boxes.
14. Thread safety: no render-thread assertion on `markDirty`/`rebuild` (Terrain.java:648); live `BlockEntity` refs in `WorldSnapshot`; `FluidMesh.sprites()` reads the atlas from workers after reload; worker shutdown by `interrupt()` only (Terrain.java:3106-3118); plain `Sect.dead` read by workers.
15. `misc/Legion.java:2104`: static-hint VBO with rewritten slots; batcher scratch buffers that only grow (EntityEngine, BeBatch, ChestBatch, LabelBatch, GuiEngine, ModelBatch).
16. `misc/Hitchless.java:406-440`: presenter thread on its own shared GL context; audit fence ordering.
17. `terrain/Terrain.java:971-975, 1000-1045`: when the arena hits its 1 GB cap, the section is emptied with no retry.

## Checked and fine

Rows the auditors checked and found Nyxel already handles correctly include 1.1, 1.2, 1.6-1.8, 2.6, 2.8-2.10, 3.1, 3.4, 3.7-3.12, 3.22, 3.29, 6.2, 6.5, 7.2, 8.4, 8.7, 8.12, 8.16, 8.17, plus fluid maths, AO and flat-light rules, snapshot light, UV/lightmap packing and translucent sort keys. Do not change these.
