> **Historical notes.** This file was written during the earlier builds that still used a third-party terrain renderer; the terrain parts of it no longer apply. See `docs/TERRAIN.md` for the current terrain engine.

# Apex (Ornithe 1.8.9), historical build notes

One project, one jar. These notes describe how the Apex modules sit in the `ornithe` module:

- `ornithe/src/main/java/dev/apex/**`  : Apex (async culling, batched text, detail reduction, frame pacer)
- `ornithe/src/main/resources/apex.mixins.json` and the `mixins` / `entrypoints` entries in `fabric.mod.json`

Apex's own files are original code and are released under the same LGPL-3.0 as the tree they sit in.

## Build

From this folder (JDK 17+ for Gradle):

    ./gradlew packageJar

The jar appears in `build/libs/`. Use only that one jar (not a sources jar), and do not run it together with
the separate Apex jar or with Argentum.

If it fails, send the whole output saved to a file:

    ./gradlew packageJar > build-log.txt 2>&1

## Untested

I could not run any of this. the terrain engine has no official 1.8.9 release and its own README warns about limited
testing, and I have not seen this tree build for 1.8.9. Expect build errors in the first round; the log tells
me what to fix. Apex's own part is the code you already ran as `apex-feather`.

## Compact block states (memory)

`dev/apex/state/*` and the two `*StateDefinitionMixin` / `BlockStateImplMixin` classes replace the per-state
neighbour tables of every block with one shared lookup per block (the idea of FerriteCore's FastMap, MIT,
Copyright malte0811, rewritten for 1.8.9). It checks itself at startup and leaves a block as vanilla if
anything does not line up. Switch: `memory.compactStates` in config/apex.properties. The log line
"Compact block states: N blocks compacted" tells you whether it ran.

## Renderer changes (Nyxel)

- **Mesh upload budget** (`RenderSectionManager.uploadChunks`): finished section builds are uploaded in batches of 8
  until 2.5 ms have passed; the rest wait for the next frame. A burst of finished sections (world join, teleport) is
  spread over a few frames instead of landing in one. Rebuilds the render thread waited on are never deferred.
  Constants `UPLOAD_BUDGET_NS` / `UPLOAD_BATCH`.
- **Renderer phase timers** (`terrain/Phases.java`): terrain setup, chunk events, build scheduling, mesh upload, graph
  update and terrain draw, timed on the render thread. The separate FastProf mod reads them and prints them in its log.
- The FastSwitch held-picture link (`SwitchBurst`) was removed; FastSwitch no longer uses it.

## Build without git

The root `build.gradle.kts` no longer applies the TauGradle versioning/publishing plugins (they need a git checkout and
publish to Discord/Gitea). The version is fixed at `1.8.9` in the root `build.gradle.kts`; the jar appears in `build/libs/1.8.9/`.

### HUD text (Nyxel)
- A whole `TextRenderer.draw(String,float,float,int,boolean)` call (drop shadow + main layer) is now one batch and one draw instead of two.
- Glyph colours are converted to integers only when they change between quads.

### Particle light cache and chunk-age uniform (Nyxel)
- `particles.lightCache=true`: a particle's light level is looked up once per client tick instead of every frame.
- The terrain chunk-fade age uniform is not re-uploaded while every section of a region is past the fade (only matters with chunk fade-in on).

### Reflex fence (Nyxel, optional)
`reflex.fence=false` by default. Set it to `true` in the Apex config to replace the Reflex mod's per-frame `glFinish()` with a wait on the previous frame's fence, so the CPU and GPU overlap by one frame. Costs about one frame of latency. Log line when active: "Reflex glFinish replaced by a one-frame-in-flight fence wait".

### Profile-driven fixes (Nyxel)
- `world.chunkCache=true`: 8-slot cache in front of `ClientChunkCache.getChunk` (was 2 % of the frame as hash lookups); client thread only, cleared on every chunk load/unload.
- `text.lookups=true`: TextRenderer no longer lower-cases the whole string per formatting code and no longer scans the glyph string linearly per character (about 1.3 % + 1.2 % of the frame).
- `textures.animBudgetMicros=1200` (0 = off): animated block textures upload within a per-tick time budget; a sprite that does not fit is updated one tick later, at most 3 ticks late. Targets the 30-70 ms hitches from the resource pack's animated textures.
- `reflex.fence=false`: see above.

### Raster occlusion culling for 1.8.9 (Nyxel)
`terrain.rasterOcclusion=true` (default). The occlusion culler in the shared renderer rasterises opaque sections into a small depth buffer and hides sections behind them (hills, cave ceilings, buildings) on top of the usual cave-connectivity search. It was switched off for 1.8.9 because the 1.8.9 mesh builder never produced the occluder boxes it needs and the viewport had no view-projection matrix. Both are now supplied: the mesh task marks renderable and opaque blocks (`SectionVisibilityBuilder`) and the viewport carries `projection * modelview`. If chunks appear missing or pop in, set `terrain.rasterOcclusion=false` and restart; that restores the old behaviour exactly.

## Terrain vertex format (compact)
Terrain meshes now use `ChunkMeshFormats.COMPACT` (24 B/vertex, 16-bit packed position/UV) instead of the 32 B float format, cutting chunk VRAM and vertex bandwidth by 25%. Same encoder path (`ChunkVertexEncoder`), same triangulated quads. Toggle: `terrain.compactVertices=false` in the apex config if you see wobbling/shimmering blocks or texture seams (e.g. with exotic resource packs).

## Skins, text drawing, signs
- `textures.fastSkins` (default true): cached skin PNGs are decoded with a ready PNG reader (`SkinFast`) instead of `ImageIO.read`'s format probing, and image decoding is warmed up on a background thread at start (targets the 30–200 ms hitches when players appear).
- `text.direct` (default true): `FontBatch` writes glyph quads into one native buffer and issues one `glDrawArrays`, skipping `BufferBuilder`/`BufferUploader`. Falls back to the tessellator on any error. Set false if text looks wrong.
- `blockEntities.signCache` (default true): the wrapped text of a sign is reused while the sign's text component is unchanged.
- `terrain.compactVertices` / `terrain.rasterOcclusion` as before.

Note on chests/skulls: in the profile they are ~0.5% of render-thread time (signs are ~70% of block-entity cost), so they were not rewritten; the sign text path is cached instead (`blockEntities.signCache` also caches `getFormattedString`).

## Glyph cache (name tags, holograms)
Name tags took ~8% of render-thread time in the profile (nearly all of it text drawing), and armor stands themselves only ~0.05%, so holograms are fixed on the text side: `GlyphCache` stores the quads of every `drawLayer` call (relative position, colours, ending style state, advance) and replays them when the same string is drawn again with the same colour/style state. Strings with `§k`, `§m` or `§n` (random, struck, underlined) are never cached. Cache is 768 entries (LRU) and is cleared when the font data changes. Toggle: `text.glyphCache=false`.

## Name tags
`EntityRendererMixin` replaces vanilla's `renderNameTag(Entity, String, x, y, z, maxDistance)` (the label under every player / hologram): identical GL state sequence and picture, but cached text width (`NameTags`), the translucent backdrop as one immediate-mode quad, no per-call allocation. Together with the glyph cache the text is replayed instead of re-laid-out. Toggle: `nameTags.fast=false`.

## Memory: texture uploads (RAM filling up in F3)
FastProf showed 117 frames allocating 9.3 GB of the 13.5 GB created in 85 s: every `TextureUtil.upload(BufferedImage…)` (a player skin appearing, etc.) allocated a 16 MB `int[]` (vanilla chunk size 4194304 px), which G1 puts straight into the old generation as a humongous object. `TextureUtilMixin` uploads in 65536-px chunks (256 KB array, same result). Toggle: `memory.smallUploadChunks=false`.
Also: `DataTrackerMixin` caches entry objects for entity flag ids 0–31 (`DataTracker.getByte` was ~3% of the render thread, mostly armor stands/holograms). Toggle: `entities.fastDataTracker=false`.
Note: with `-Xms=-Xmx=14 GB` the JVM lets garbage pile up until a large part of the heap is used before collecting, so F3 shows high memory use even when little is live. 3–6 GB is plenty for 1.8.9.

## Player overlay LOD
`PlayerRendererMixin`: players further than `lod.playerOverlaysDistance` (default 14 blocks) skip the five second-layer parts (sleeves, pants, jacket) — 5 of a player model's 12 display-list draws. Toggle `lod.playerOverlays=false`.

## Display-name cache (name tags)
Profile: `LivingEntityRenderer.renderNameTag → Entity.getDisplayName → getHoverEvent → NbtCompound.toString` ≈ 0.7% of the render thread (the hover event serialises the entity to NBT, every frame, for every tag). While a name tag is being drawn, `getDisplayName()` of the same entity is reused within a tick (`NameCache`). Toggle: `nameTags.nameCache=false`.

## Robustness rewrite (build 2026-11-09-e)
- `TextureUtilMixin` now replaces `TextureUtil.upload(BufferedImage,int,int,boolean,boolean)` entirely (small reusable buffer, INT_ARGB fast path) instead of patching a constant that may not match.
- `DataTrackerMixin` no longer names `DataTracker.Entry`; it remembers byte values per id and forgets them on `update`/`add`/`put`.
- `PlayerRendererMixin` hides the overlay through an interface implemented by `PlayerModelMixin` (shadowed fields) instead of touching model fields directly.

## Build 2026-11-09-f

* `reflex.fence` is now **on by default** (config migration: `configVersion=2` forces it on once for existing config files). Reason: in the last FastProf log 37-42 % of the render thread was blocked in the Reflex mod's `glFinish`, i.e. the CPU idled while the GPU finished the frame and the GPU idled while the CPU prepared the next. With the fence at most one frame is in flight (about one frame of extra latency, ~3 ms at 300 fps). Turn off with `reflex.fence=false` to compare; FastProf 3.0's `VERDICT` line and the fps/1 % low numbers show the difference.
* `world.tickThrottle` (on): `World.purgeTickingChunks()` is rebuilt every 4th tick on the client instead of every tick (HashMap.putVal under it was ~2 % of the render thread).
* `Apex.active(...)` lines in `latest.log` confirm which of these attached.

## Build 2026-11-09-g: ModelBatch

`models.batch` (on). Humanoid models (players with sleeves/pants/jacket, zombies, skeletons, every armor layer) used to cost one display-list draw per body part: 12+ `glCallList` per player and about 7 matrix calls per part. Now `HumanoidModel.render` and `PlayerModel.render` open a batch scope:

* `GlStateManager` push/pop/translate/rotate/scale are applied to a CPU matrix stack instead of OpenGL while the scope is open (`GlMatrixBatchMixin`);
* `ModelPart.render` is replayed on that stack (`ModelPartBatchMixin` -> `ModelBatch.part`), transforming each part's baked box vertices and normals;
* at the end of the model's `render` everything is drawn with one client-array `glDrawArrays(GL_QUADS)` with the GL matrix untouched.

Checked against the real vanilla `ModelPart`/`Box`/`Quad` sources in a harness (300 random models: pivots, rotations, children, flipped boxes, baby scale, sneak shift): same vertex count and order, max difference 8e-7 in position, UV and normal. Capes, ears and held-item arms render through the vanilla path. If anything throws, or a scope is left open, the batch switches itself off and logs it. `Apex.active` prints `humanoid models drawn in one call per model` when it is working.

## Build 2026-11-09-h: labels, holograms, chunk lists
- `nameTags.batch` (LabelBatch): name tags are positioned on the CPU from one read of the camera matrix; backdrops, see-through text and normal text of all labels are drawn together at the end of the entity pass (about a dozen GL calls per label removed).
- `entities.fastStands`: invisible, unequipped armor stands (holograms) skip the whole model pipeline and only draw their label.
- `world.noChunkLists`: no vanilla display lists are allocated for chunk slots (removes the world-change hitch; the terrain engine draws the terrain). Turn off if you see GL errors.
- Fixed: the lower-case redirect in TextRendererMixin never applied (wrong descriptor, require=0).
- Expected `Active:` lines: label batching, hologram armor stands, no vanilla chunk display lists.

## Build 2026-11-09-i: end portals, sound polling
- `blockEntities.portalBatch` (EndPortalBatch): vanilla draws each end portal as 16 layers, each with its own matrix push/pop, texture matrix, four texgen planes, texture bind and blend change. In a profiled scene 42 portals were 55% of the frame (about 760 draws, 1430 texture binds, 8300 matrix calls and 80 MB/s of allocation per frame). The texgen and texture-matrix result is a closed form of the vertex position, so the coordinates are computed on the CPU (checked against a full OpenGL texgen/texture-matrix emulation, difference 5e-13) and all portals are drawn in two draws at the end of the entity pass: the sky layer, then the 15 additive layers.
- `sound.throttle`: the sound engine's per-tick "is this channel still playing" poll takes a lock the sound thread holds while loading sounds (30-75 ms stalls in profiling). It now runs every 4th tick; finished channels are freed up to 150 ms later.
- Expected `Active:` lines: end portals batched, sound channel polling every 4th tick.
- JVM argument for the GC pauses in your log (all "Metadata GC Threshold", 44-49 ms each, at startup): add `-XX:MetaspaceSize=512m` to the launcher's JVM arguments.

## Build 2026-11-09-j: chat and scoreboard HUD
- `hud.batch` (ChatGuiMixin, GameGuiMixin, FillBatch, FontBatch.hold): in stack samples chat and the sidebar scoreboard were 64% of the HUD time because every background rectangle and every string was its own draw (about 3 draws per chat line, 3 per scoreboard row). Now all rectangles of the element are drawn in one draw, then all its text in one batch; the GL state afterwards is what vanilla leaves (texture on, blend/alpha as vanilla, colour of the last draw). Chat line formatting is cached per message; the scoreboard looks each row's team up once instead of twice.
- Rectangles are drawn before text. Lines and rows never overlap, so the picture is identical.
- Expected `Active:` lines: chat HUD batched, scoreboard HUD batched. If a mod that changes these two HUDs misbehaves, set `hud.batch=false`.

## Build 2026-11-09-k: world border
- `world.borderCache` (WorldBorderMixin, BorderGeometry): near a world border vanilla emits every wall quad through the tessellator every frame (2% of the render thread in stack samples). The quads are now built when the visible part of the border changes and drawn from a cached array, the texture scroll via the texture matrix. Checked against vanilla's loops over 4000 random cases (border sizes up to +-30,000,000, difference 1e-7).
- Expected `Active:` line: world border wall cached (only appears near a border).
- From the build-i profile (472 fps average over 942 s): the CPU side is no longer the limit in most scenes. Remaining time is the GPU (terrain GPU 0.3-2.8 ms with mipmaps 0 and a high-resolution pack), the buffer swap, Reflex's pacing sleep, and GC pauses. See the settings notes in the chat.

## Build 2026-11-09-l: rain and snow

`GameRenderer.renderSnowAndRain` redid the biome lookup, precipitation height, temperature, light level and a reseeded
`Random` for each of the 121 columns around the camera on every frame. `RainMixin` replicates the method and caches
those per-column results (and the random draws, which never change) in a 32x32 table. A column is looked up again when the
player's height changes or after 5 ticks. Vertices, texture scrolling, alpha and state calls are the same as vanilla.
Config: `weather.cache` (default true). It switches itself off after any runtime error.

## Build 2026-11-09-m: status bars, block entities, string widths

- `StatusBarMixin`: armor, hearts, food and air icons (up to ~60 one-quad draws) are queued and drawn with one draw when
  `renderStatusBars` returns. Nothing changes GL state between them; vertices and order are vanilla's. Gated by `hud.batch`.
- `BlockEntityRenderDispatcherMixin`: the per-block-entity render entry does the distance test inline and looks up the
  light value at most once per 4 ticks per block entity. Breaking-progress renders keep the vanilla path.
  Config: `blockEntities.fast`.
- `TextRendererMixin`: `getWidth(String)` results are cached per String object and font mode (512 slots, cleared on
  resource reload). Config: `text.widthCache`. Reload also clears the glyph cache.

Build 2026-11-09-m2: fixed a startup crash in `StatusBarMixin` (it shadowed `drawOffset`, which belongs to the parent class
`GuiElement`; the mixin now extends `GuiElement` and reads the field directly).

## Build 2026-11-09-n: streaming vertex buffer for immediate-mode draws

Profiles showed 10.8% of active frame time inside `glDrawArrays`, almost all of it for draws from client-side arrays
(the driver, zink here, re-analyses and copies the vertices on every call). `StreamVbo` is one 8 MB ring-buffered VBO.
`BufferUploaderMixin` (every tessellator draw), `FontBatch.drawDirect` and `ModelBatch` now upload their vertices once
into it and draw from there, with exactly vanilla's state calls. The caller's `ARRAY_BUFFER` binding is saved and
restored. Any failure or an oversized draw falls back to client arrays. This is an experiment on the driver path:
`gl.streamVbo=false` switches it off for an A/B comparison. The mixin runs after FastProf's draw counter (priority 1500).

## Build 2026-11-09-o: entity light and armor textures

- `EntityMixin`: `Entity.getLightLevel` (called for every rendered entity every frame: block position, chunk check, two
  light reads) is now remembered per entity for up to 4 ticks while the entity stays in the same block, as it already
  was for particles. Entities that override the method (magma cubes, XP orbs) are unaffected. Config:
  `particles.lightCache`.
- `ArmorLayerMixin`: the armor texture path (two `String.format` calls and a map lookup per worn piece per player per
  frame) is looked up in a small array after vanilla computes each distinct one once. Config:
  `entities.armorTextureCache`.

## Build 2026-11-09-p: item models as display lists

`ItemRenderer.render(model, color, stack)` rebuilt every item's quads vertex by vertex through the tessellator on every
draw: the nine hotbar slots, the held item of every visible player, item frames, dropped items and both enchantment glint
passes. `ItemModelListMixin` compiles a model's quads into an OpenGL display list the second time the model is drawn with
a given colour and replays it with one `glCallList`, then resets the tracked colour exactly as vanilla's tessellator
end does. Models whose colour depends on the stack (any tinted quad drawn with the stack colour: leather, potions,
spawn eggs) keep the vanilla path. Streaming-VBO draws are suspended while a list is compiled. 1536-model cap with a
full flush; a circuit breaker turns the cache off if models are created per draw (more than 4000 distinct models with a
hit rate under 6 per model). Config: `items.displayLists`.

## Build 2026-11-09-q: fix dark signs, heads and chests

Bug in the block-entity light cache (builds m to p): a block entity that had never been looked up carried the "never"
marker `Long.MIN_VALUE`, and `now - MIN_VALUE` overflows to a huge negative number, so the first render counted as a cache
hit and returned light 0 (dark) forever. The stamp is now an int client-tick counter (`Apex.tick`) with -1 meaning
"never", checked explicitly (`stamp >= 0 && 0 <= now - stamp < 4`).

## Build 2026-11-09-r: player heads and sign text

- `SkullRendererMixin`: a player head asked the skin manager for its textures on every frame (Guava cache lookup that
  hashes the whole game profile, plus a blocking session-service call whenever the entry expired) and then built a new
  `skins/<hash>` Identifier string and looked it up. Both results are remembered per profile / per texture object for
  200 ticks, then vanilla is asked again (skin changes and resource reloads still go through). Config:
  `blockEntities.skullCache`.
- `SignRendererMixin`: the four text lines of a sign (drawn back to back with no GL state change between them) are held
  with `FontBatch.holdBegin/holdEnd` so they are one draw instead of four. Config: `blockEntities.signCache` (existing).

## Build 2026-11-09-s: retained chat mesh (first piece of the retained HUD)

The chat HUD replays the same glyphs and rectangles every frame although they only change when a message arrives, the
scroll changes, or (while lines fade) once per tick. `FontBatch` can now record the finished vertex bytes of a held
batch (`startRecording`/`stopRecording` -> `Mesh`) and replay them (`replay`) with the same GL sequence, including the
colour the batch leaves current. `ChatGuiMixin` keys the last build on tick (0 while chat is open), scroll, message
count, first visible message, line count, width, opacity, scale, font generation (bumped on resource reload), unicode
mode and focus; on a match it replays the rectangles (`FillBatch.snapshot/addAll`) and the text mesh instead of
rebuilding them. Anything unrecordable (tessellator fallback, label capture) is simply not cached. Config:
`hud.chatMesh`.

## Build 2026-11-09-t: vertex array objects for every immediate-mode draw

Builds n/s still set up client arrays for each draw (a gl*Pointer plus enable and disable of the client state per
attribute: about 14 GL calls for a coloured, textured, normal-carrying format) and made the driver re-validate its
vertex input each time. `ImmediateVao` keeps one VAO per vertex layout (every tessellator `VertexFormat`, plus the
fixed layouts of `FontBatch` and `ModelBatch`), set up once against the shared `StreamVbo`. A draw is now: upload into
the ring, bind VAO, `glDrawArrays(mode, offset / stride, count)`, restore the previous VAO and buffer. The ring hands
out offsets that are multiples of the vertex size so the first vertex index is exact (checked over 2 million random
draws: no violations, 9,099 wraps). Client-state enables live in the VAO, so the default state is untouched; the
tracked colour is still cleared after draws that carry a colour attribute. Falls back to the n path, then to client
arrays, on any failure; suspended while an item display list compiles. Config: `gl.immediateVao` (needs
`gl.streamVbo`).

## Build 2026-11-09-u: retained sidebar scoreboard

Same mechanism as the chat mesh (build s). `ScoreboardVersionMixin` bumps `Apex.hudVersion` on every scoreboard change
(objectives, scores, teams, team members). `GameGuiMixin` keys its last sidebar build on objective, that version, window
size, font generation and unicode mode; on a match it replays the row rectangles and the recorded text mesh, and sets
the one GL state vanilla's text code leaves behind (alpha test on, colour of the last string). Config: `hud.chatMesh`
(covers both).

## Switches for bisecting (all default on)

| Switch | Since | Turn off if |
|---|---|---|
| `gl.immediateVao` | t | text/items/GUI flicker or vanish |
| `gl.streamVbo` | n | same, after turning off immediateVao |
| `hud.chatMesh` | s, u | chat or sidebar wrong |
| `items.displayLists` | p | an item looks wrong |
| `blockEntities.fast` | m | chests/signs/heads dark |
| `blockEntities.skullCache` | r | heads show wrong skin |
| `entities.armorTextureCache` | o | armor texture wrong |
| `weather.cache` | l | rain/snow wrong |

## Build v: underline / strikethrough text (name tags, holograms, any HUD text)
Vanilla `TextRenderer.drawLayer` flushes the pending glyphs and does a tessellator draw (`disableTexture`, 4 vertices,
`Tessellator.end`, `enableTexture`) for every single character of underlined or struck-through text. Profiling showed
hologram labels with such codes costing ~2.7 % of active time (`beforeLines` flush, `Tessellator.end`, `begin`).
Now such text runs through `apex$layerLines` (port of vanilla's loop, same glyph placement, colours and advance); the bars
join the glyph batch (`FontBatch.addRect`) and are drawn with one untextured draw per batch. Labels with these codes
are also batched by `LabelBatch` now (`captureRects`). Obfuscated (`§k`) text still takes the vanilla path.
Switch: `text.fastLines=false` in the Apex config.
Active line: "underline and strikethrough text batched".

## Build w: terrain draw statistics (no behaviour change)
Every ~10 s the log gets one line: `terrain per frame: N multi-draws, N draw commands, N k triangles (N fps over N s)`.
Purpose: terrain GPU time is 0.6-2.7 ms per frame in the profiles (about half of all GPU time). Comparing it with the
triangle count of the same moments shows whether terrain is vertex-bound (reduce geometry) or fill-bound (reduce overdraw).
Cost: one loop over the draw-command counts per multi-draw.

## Build x: optional terrain depth prepass (off by default)
`terrain.depthPrepass=true` draws the opaque + cutout terrain layer twice: first depth only (colour writes off), then
colour with depth test EQUAL. It removes fragment-shader work for hidden surfaces (fill-bound GPU) but doubles vertex
work (vertex-bound GPU), so it is a net win only when overdraw is the bottleneck. Compare the "terrain GPU" line of
FastProf with it on and off. The terrain statistics line ignores the depth-only pass.
Not done on purpose: a distance LOD for sections. Region batches are cached and only rebuilt when the camera crosses a
chunk boundary, so a per-section distance filter would go stale; the safe equivalent is render distance 7.

## Build y: hooks for FastProf 4
`TerrainStats.totalCommands/totalIndices` (never reset) and `Apex.activeFeatures()` let FastProf 4 put terrain draw size per frame
and the list of hooks that actually ran into its one-file report. No behaviour change.

## Build z (2026-11-09-z)

Cumulative; everything from v-y is still in.

- **Display-list compile guard** (`ModelPartCompileMixin`, `StreamVbo.compileDepth`): the streaming-buffer/VAO draw path is bypassed while `ModelPart.compile` records a display list. The v-x builds ran it there, which caused the 100-600 ms first-use hitches (villager, armor stand, chest, banner models).
- **Cache capacities**: sign cache 256 -> 8192 slots, text-width cache 512 -> 4096, `GlyphCache` 768 -> 6144. The old sizes thrashed with ~150 signs in view.
- **Entity gather cache** (`EntityEpochMixin`, `entities.gatherCache`): the per-frame walk over every loaded chunk is skipped while no chunk entity list changed (add/remove/load/unload bump `ApexFlags.entityEpoch`).
- Bisect switch: `entities.gatherCache=false` restores the per-frame gather.

## Build aa (2026-11-09-aa)

Cumulative; everything from v-z is still in.

- **Fast PNG decoder** (`FastPng`, `textures.fastPng`): every `TextureUtil.readImage` decodes 8-bit RGB/RGBA/palette PNGs straight into a TYPE_INT_ARGB image. ImageIO returned BGR/indexed images, and `getRGB` on those (a ColorModel call per pixel) was ~60% of the 60-190 ms first-use hitches (`TextureUtil...apex$upload`). Verified pixel-identical to ImageIO on 100 generated images (all types, odd sizes); ~2.2x faster warm. Grey, 16-bit, interlaced and sub-8-bit files fall back to ImageIO.
- **Texture pre-decode** (`TexturePredecode`, `textures.predecode`): the ids of all lazily loaded textures are recorded in `config/apex-textures.txt`; after each resource reload a low-priority thread decodes the ones not loaded yet, and `SimpleTexture.load` takes the finished image. The first run has an empty list (it learns); from the second run on the first-use hitches (paintings, sheep, inventory, particles, title screen) should be mostly gone.
- **Cull worker rewrite** (`cull.budgetMicros`, default 5000): the worker was at ~20% of a core (peak 72%) with passes up to 23 ms. Now: (1) the voxel opacity cache survives ~100 ms instead of being rebuilt every pass (consecutive passes walk nearly the same voxels); (2) passes run under a time budget and continue round-robin where they stopped; (3) the "nothing changed" skip compares the real camera position (the old per-frame counter never matched).
- FastProf 4.0.1 (separate zip): ZGC's "ZGC Cycles" bean (concurrent) is no longer counted as pauses.

## Build ab (2026-11-09-ab)

Cumulative on aa. Found by reading the build-z stack samples (render thread, 64.9 k samples):
- `glGetIntegerv` in `StreamVbo.begin`/`ImmediateVao.start` (a synchronous driver query before every streamed draw, ~0.6%): bindings are assumed 0 and checked every 512th call; the first non-zero answer disables the shortcut (`gl.assumeBindings`, `Bindings`).
- `DataTracker.getFloat`/`getInt` (health read through isAlive/isDead several times per living entity per frame, ~0.5%) now use the same invalidated cache as `getByte`.

## Build ac (2026-11-09-ac)

`terrain.depthPrepass` is off by default again (set it to true in `config/apex.properties` to test it); the briefly added default-on and config migration were reverted. Otherwise identical to ab.

## Build ad (2026-11-09-ad): crowd-proof players

Cumulative on ac (which includes ab's `Bindings` and DataTracker float/int caches).

- **`PlayerLod`** ranks players by distance every frame (using the previous frame's distances). The nearest `lod.crowdFull` (12) players and anyone within `lod.crowdNear` (8) blocks use the full pipeline. Every other player is a crowd member.
- **Crowd members** skip all layers (armour, held item, cape, head) and are drawn from **`RestPose`**: the rest-pose player model (no second skin layer) recorded once per model into a display list, drawn with a single `glCallList` after the normal skin bind. No animation, no per-frame vertex batching. Position, body yaw, lighting and colour state still come from the vanilla renderer.
- The list is only recorded from a standing, unarmed, non-baby, non-sneaking player whose parts already have their own lists; until then crowd members take the normal path. Any failure disables the feature for the session (`lod.crowd=false` switches it off).
- Visible differences: crowd members stand stiff (no limb swing, head looks straight ahead), show no armour/held item/cape. Tune with `lod.crowdFull` and `lod.crowdNear`.
- New hooks: `LivingEntityRenderer.renderHand` (HEAD), `EntityRendererBind` (invoker), `ModelPartCompileMixin` now exposes `compiled` via `PartState`; `ModelBatch.hold` makes batching a no-op while recording.

## Build ae (2026-11-09-ae): NPC lite

Cumulative on ad.

- **`NpcCheck`**: a remote player without a tab-list entry for more than 2 s is an NPC (servers add the entry so the client can build the player, then remove it; real players always have one). Cached per entity for 1 s.
- **Rendering (tier 3):** NPCs always use the rest-pose display list (no animation, no cape/held item/skull layers); only the armour layer is drawn. They are not counted in the crowd ranking. Name tags are unchanged.
- **Logic (`NpcTickMixin`):** a standing-still NPC runs its entity tick only every 4th tick; any movement or turn (seen after a tick) switches it back to every tick. Position/rotation packets can therefore take up to 3 ticks to start an NPC moving.
- Switch: `npc.lite=false`. Heuristic caveat: a real player who is missing from the tab list (some servers hide it) is treated as an NPC.

## Build af (2026-11-09-af): NPC distance zones

NPCs keep their features near you: within `npc.fullBlocks` (20) they use the full pipeline (animation, held item, cape, head layer, armour). From 20 to `npc.midBlocks` (48) they are drawn from the rest-pose list with all layers; beyond that, rest pose with armour only. The 4th-tick throttle for standing NPCs applies at every distance. (A full-NPC display-list cache was considered and rejected: GlStateManager mirrors GL state in Java, and a recorded list that changes state would desynchronise it.)

## Build ag (2026-11-09-ag): NPC state caching

Cumulative on af.

- **Tick:** `NpcCheck.signature` (position, rotation, head/body yaw, hurt/death time, hand item, four armour pieces, sneaking/invisible/riding) is checked every tick for a standing NPC. While it is unchanged the full tick runs once in 20 ticks; a change wakes the NPC for 3 full ticks. (Was: every 4th tick.)
- **Model:** close NPCs (inside `npc.fullBlocks`) keep their real pose, but the model is drawn from a per-NPC display list (`NpcPose`) keyed on head yaw/pitch, limb swing, sneaking/vehicle/baby/bow flags, hand-item ids and visible skin layers. While the key is unchanged the model costs one glCallList. Idle arm sway is fixed at zero for these. A pose that keeps changing (more than 6 re-recordings in 120 frames) is drawn normally for 120 frames. Lists of NPCs not drawn for 600 frames are freed.
- Layers (armour, held item, cape, head) are still drawn the normal way: they change GL state, which a recorded list would desynchronise from GlStateManager's mirror.

## Build ah (2026-11-09-ah)

Fix: the game crashed on start in ad-ag ("dev.apex.mixin.PartState is in a defined mixin package ... cannot be referenced directly"). A plain interface must not live in the mixin package; `PartState` moved to `dev.apex.model`. Rule for this codebase: only `@Mixin` classes and `@Accessor`/`@Invoker` interfaces (like `BoxAccessor`, `EntityRendererBind`) belong in `dev.apex.mixin`.

## Build ai
- Rest-pose recording no longer waits for a plain, empty-handed player: it records a neutral standing pose (held items, sneaking, baby, riding forced off during the recording, restored afterwards). Build ah never logged the rest-pose or NPC-cache features, most likely because nearly every sampled player held an item.
- Logs "Rest pose recorded" / "waiting for the player model parts" once, so the next report shows what happened.

## Build aj
- "Still player" detection: besides players without a tab entry, any remote player whose signature (position, rotation, held item, armour, hurt time, sneak/vehicle) has been unchanged for 3 s (AFK players, or NPCs that keep their tab entry) gets the NPC treatment in rendering (cached pose, distance tiers, out of the crowd ranking). Any change makes it a normal player on the same frame. Tick skipping still applies only to tab-less NPCs. Switch: `npc.idle`. Logs the first 12 detections ("Still player drawn cheaply").

## Build ak
- Profile (ah, 50k render-thread samples): the render thread is ~27% swapBuffers, 6% glClear, ~10% Reflex sleep; the CPU work left is spread thin. Hash lookups that ran for every entity every frame: scoreboard team lookup in name tag drawing (0.24%), the local player's spectator check via the tab list (0.16%), both now cached.
- `PlayerTeamCacheMixin`: `PlayerEntity.getScoreboardTeam` reuses its answer for 10 ticks, only while a name tag is being drawn. `SpectatorCacheMixin`: `ClientPlayerEntity.isSpectator` is kept for the tick. Switch: `entities.lookupCache`.

## Build am
- Removed the framesInFlight experiment of build al (it could only add latency). The Reflex fence wait is back to exactly one frame in flight.

## Build an (entity pipeline rewrite)
Targets the entity pass (26% of the render thread in build ah). Four parts, each with its own switch:
1. **Visibility pass** (`misc/Visibility`, `entities.fastVisible`): the per-entity "draw at all?" test no longer goes through the dispatcher. The renderer is looked up once per entity class; vanilla renderers that don't override the test are evaluated inline (cheap distance test first, then frustum), mobs keep the leash rule, modded/guardian renderers are asked as before; the occlusion culler's verdict is applied in the same place.
2. **Name tag meshes** (`LabelBatch.labelText`, `nameTags.meshCache`): the glyph quads of a label are recorded once per text (label-local space, both passes, underline bars) and replayed with a copy + transform, skipping text layout, glyph lookups and colour work. Cleared on font reload.
3. **Still-player layer lists** (`misc/StillCache`, `misc/GlMirror`, `lod.stillCache`): the layer pass (armour, held item, cape, head) of a player that has been unchanged for 3 s is recorded into a display list (compile-and-execute) and replayed with one call. This is possible because `GlMirror` reflects over every primitive field of GlStateManager's state objects: the whole mirror must equal the snapshot taken at recording start, and after the replay the fields the recording changed are written back (plus FontBatch's colour). Recording is aborted (nothing is lost, it was drawn for real) when a model part or item list is about to compile (nested list), a texture is created (`genTextures`), or at frame start if a recording was left open. Enchantment glint disables it (animated). Lists expire after 2 s and on font/resource reload; three mirror mismatches re-record after 120 frames.
4. **Placed heads** (`SkullRendererMixin.apex$headList`, same switch): each distinct head shape (facing, rotation, type, profile) is recorded once at the origin; every head of that shape is a translate + list call. Heads being mined bypass it.
Log lines: "entity visibility test inlined", "name tag meshes cached", "still players: armour, item and cape layers replayed from a display list", "GL state mirror: N slots".
If rendering glitches (wrong colours, missing/stuck layers), bisect with: `lod.stillCache=false`, `nameTags.meshCache=false`, `entities.fastVisible=false`.

## Build aq: load governor
`misc/LoadGovernor` smooths the frame interval (EMA). At >= `load.level1Ms` (6.0) the load level is 1, at >= `load.level2Ms` (9.0) it is 2; it rises after 150 ms and falls after 1.5 s. Level 1/2 cut the particle draw distance to 36/24 blocks, and particles beyond 1.25x that distance are removed instead of ticked (`ParticleCull.dropFar`, hooked on `ParticleManager.tickParticle`). Level 0 is identical to before. Render distance and all video options are never changed. Switch: `load.governor=false`. Log lines: "load governor level N".

## Build ar: window clear skipped
`MinecraftMixin.apex$clear` redirects the single `GlStateManager.clear(16640)` in `Minecraft.runGame` (the window framebuffer, cleared before the render target is bound). With FBO on, `RenderTarget.draw` overwrites the whole window with an opaque quad and depth is unused there, so the clear is dropped (was `glClear` 4.4 % of the render thread on zink). The world pass still clears its own FBO in `GameRenderer`. Switch: `gl.skipWindowClear=false`.

## Build as: new cape / head / held-item paths (`misc/FastLayers`)
- `CapeLayerMixin`: vanilla conditions and maths, matrix chain evaluated on the CPU inside a ModelBatch scope -> one draw, no GL matrix calls.
- `HeadLayerMixin`: returns at once unless the helmet slot holds a block item or a skull (vanilla pushed/translated/popped for every armour piece).
- `HeldItemCacheMixin` (on `HeldItemRenderer.render`, THIRD_PERSON/HEAD only): the item draw is recorded once per item id / damage / tint / local-player flag into a display list via `StillCache.shape` and replayed. Never cached: glint, bow, fishing rod, using an item (blocking), skull, banner; skipped while a still-player recording is open.
- Switches: `layers.fast` (cape, head), `layers.heldCache` (held item). Vanilla layer classes stay in the layer list, so other mods' hooks on them keep working.

## Build at: Rig, a from-scratch humanoid/player model renderer (`model/Rig`)
Replaces the part-by-part draw of `HumanoidModel.render` and `PlayerModel.render` (players, armour, zombies, skeletons) inside the open ModelBatch scope. `setAngles` still runs (all poses and mod overrides apply); each part's matrix `base * T(translate+pivot) * Rz*Ry*Rx` is built in closed form (no trig for zero angles; pants/sleeves/jacket reuse the limb they copy), applied to the pre-baked quads with one normal transform per quad, and written to the same one-draw buffer. Baby models, parts with children and display-list recordings (`ModelBatch.hold`) use the vanilla path. Switch: `model.rig=false`.

## Build au: faster GL-state check, particle quads, sign lists
- `GlMirror` reads the GlStateManager state through `sun.misc.Unsafe` offsets (falls back to reflection if the JVM refuses). Every still-player, skull, held-item and sign replay compares the whole mirror first, so this speeds all of them.
- `ParticleRenderMixin` (on `Particle.render`): the four corners go into the builder as one finished 28-int array (`BufferBuilder.vertices(int[])`) instead of ~20 builder calls; only used when the builder format is PARTICLE. Switch `particles.quad`.
- `SignRendererMixin.apex$signList`: each distinct sign (block, direction, font, text objects) is recorded once at the origin into a display list (`StillCache.shape`, cap raised to 2048 shapes); signs being edited or mined are drawn normally. Switch `signs.list`.
- Not rewritten, because the profile shows nothing to gain: lightmap (0.3 %), rain/snow (already a column cache, 0.03 %).

## Build av: terrain meshing skips enclosed blocks
`ChunkBuilderMeshingTask` (1.8 branch, inside the Stonecutter comment block) first marks every opaque cube in the section's 18x18x18 neighbourhood in one pass. A block that is itself opaque with six opaque neighbours has no visible face, so it is no longer sent to the vanilla block renderer (its block entity, occlusion and raster-occluder bookkeeping still run). Border cells of unloaded chunks count as not opaque, so those blocks still go through vanilla. Switch: `terrain.enclosedSkip=false`.

## Build aw: from-scratch terrain block mesher (`misc/BlockMesh`, `misc/AoMath`)
- Replaces vanilla `BlockModelRenderer` for baked-model blocks (render type 3): smooth (AO) and flat paths, same face order, tints, offsets as vanilla.
- Cell store of 20^3 lazy lookups per section instead of repeated world queries; AO math in `AoMath`.
- Tested: `sim/t/AoTest` vs literal vanilla transcription, 400000 random cases, 0 mismatches. Rest is stub type-checked only, not run in game.
- Falls back to vanilla for liquids, other render types, blocks overriding the light lookup, and on any exception.
- Bisect with `terrain.fastMesh=false`.

## Build ax: map texture upload cache (`mixin/MapTextureMixin`)
- Cause (from the aw logs): 42 item frames with maps cost 12-23 ms per frame; vanilla converts and uploads 16384 pixels per map per frame.
- Now a map is uploaded only when its colour bytes changed since the last upload. Switch: `maps.cache=false`.
- Review of build aw against vanilla source: the flat (AO off) path matches `tessellateWithoutAmbientOcclusion` step for step (face order, light source, offset hash, tint, `postPosition` with builder offset).

## Build az: batched light engine, Starlight-style (`misc/LightEngine`, `mixin/LightEngineMixin`)
- Client worlds only. `World.checkLight(LightType, BlockPos)` (priority 500, ahead of other mods' hooks) now just queues the position; `World.tickEntities()` flushes the queue once per tick.
- The flush solves everything queued together with two flood fills, as Starlight does: all decreases first, then all increases, no radius limit, long-packed queues, a small chunk cache, and one renderer notification per changed cell. Fixpoint = max(own source, brightest neighbour - opacity), which is what vanilla ends at.
- Design taken from Starlight's README/technical notes; no Starlight or ScalableLux code is copied (they target modern chunk/section storage), so no LGPL obligations arise.
- Tested: the same algorithm in `sim/lt.py` against a brute-force fixpoint, 40 random grids x 30 random edit batches, all equal. NOT tested: the Java glue in game, and the sky-light special case (open-sky cells count as 15) is not covered by that grid test.
- Not done (vs a full Starlight): own light storage, async threads, chunk-load relight, heightmap/sky column propagation. Chunk storage and the chunk's own sky-column update stay vanilla.
- Phosphor legacy: leave it disabled. Switch: `light.engine`.

## Build ba: sky column update moved into the engine (`mixin/ChunkSkyColumnMixin`)
- Client chunks only. `WorldChunk.resetLightAt` now just updates the height map and queues the cells between the old and new height; `recheckGaps` is skipped. A column's sky light is a function of the height map (cells at/above it are sources of 15), so the engine's decrease/increase passes solve the column, the attenuation through translucent blocks, and the neighbour columns.
- Tested: `sim/sky.py` (height-map driven sky source incl. the "open sky = 15" rule) vs brute-force fixpoint, 40 grids x 30 edit batches, all equal. Java glue untested in game.
- Storage is still the vanilla nibble arrays on purpose: they already are the compact form, and the client reads light on the render thread only.
- Switch: `light.engine=false` restores vanilla for all of builds az/ba.

## Build bb: prop renderers from display lists (`misc/Props`, 4 mixins)
- Item frames (`ItemFrameRendererMixin`): frame model and item model each recorded once and replayed; no ItemEntity allocated per frame; map data lookup remembered per frame for 1 s. Compass and enchanted/skull/banner items, and maps' draw itself, stay vanilla (map pixels already cached since build ax).
- Paintings (`PaintingRendererMixin`): when all 16x16 cells share one light value (re-read ~6x/s) the painting is one list per picture size with the light set once; uneven light uses vanilla.
- Arrows (`ArrowRendererMixin`): the 6 quads recorded once; shake/rotation per frame.
- Thrown items (`ProjectileRendererMixin`: snowball, egg, pearl, potion, ...): record/replay, fixed in build eg, see below.
- Fishing bobber and the held fishing rod were left as they are (one quad plus a 17-point line; the rod is excluded from the held-item cache because of the rod bobber/animation state).
- Switch: `props.cache=false`. Uses the same StillCache record/replay (state check against GlMirror) as the player layers. Type-checked against stubs only; not run in game.

## Build bd: combat review, no Nyxel code change
- The per-frame attack click (`combat.frameClick`) written in bc was removed again on request; Nyxel combat behaviour is vanilla.
- Vanilla path for reference: click -> `Minecraft.tick` (<=50 ms late) -> `doAttack` with the previous frame's crosshair -> ATTACK packet sent at once -> local prediction.
- Zeroping (separate jar) now adds its prediction lead only when drawing, not to the entity's real position.

## Build be: crash guard for a click with no crosshair target
- Crash seen: NPE in AxolotlClient old-animations' redirect inside `Minecraft.doAttack` (`this.crosshairTarget` is null right after joining a world, before the first frame has aimed). Vanilla tolerates that case; Axolotl's wrapper does not.
- `MinecraftMixin.apex$noTarget` drops an attack click when `crosshairTarget == null`.

## Build bf: every mob model drawn as one batch (`mixin/MobBatchMixin`, `ModelBatch.rotateZYX`)
- The batching that humanoids already had (matrix calls + part draws replayed on the CPU, one draw at the end of `render`) now also covers: armor stand, bat, blaze, chicken, creeper, endermite, ghast, guardian, horse, iron golem, magma cube, ocelot, quadruped (pig/cow/sheep/sheep wool), rabbit, silverfish, slime, snow golem, spider, squid, villager/witch, wither, wolf. Left out: ender dragon (cull state changes inside render), boats, minecarts, leashes.
- Part rotations in the CPU stack are now one closed-form `M * Rz * Ry * Rx` step instead of three generic rotates (same maths as `Rig`).
- Rig (closed-form per part, no matrix stack) still only covers humanoids/players; the other models go through the batch stack.
- Not run in game. Switch: `models.mobs=false` (and `models.batch=false` for all batching).

## Build bg: name tags from a GPU-resident glyph mesh (`misc/LabelGpu`, hooks in `LabelBatch`)
- Each distinct text is turned into triangles once (backdrop, see-through pass, normal pass, underline/strike bars, all label-local, 20 bytes a vertex) and kept in one 5 MB buffer. A frame writes only 36 bytes per label (the 2D part of its modelview matrix) into an instance buffer.
- A small shader (`#version 330 compatibility`) places the mesh with that matrix, projects with the fixed pipeline's projection and applies its linear fog. Backdrops, text (split by font page texture) and bars are each one `glMultiDrawArraysIndirect`, label index as base instance. Triangles, not quads, because indirect quad draws are emulated or slow on some drivers (Mesa zink).
- Same order, blend and depth state as vanilla and the CPU path: backdrops, see-through text with depth off, normal text with depth on. Labels still show through walls.
- Needs OpenGL 4.3. If the context lacks it, the shader fails, the buffer is full, or the first draw reports a GL error, it switches itself off (log line) and the CPU batch from earlier builds takes over for that label or frame.
- Mesh buffer is cleared at 512 texts or on a font reload, at the start of a frame.
- Armor stands: invisible stands with no equipment already skip everything but the label; stands with equipment still run the vanilla setup, but their model goes through the mob batch (build bf). Not rewritten: that setup itself.
- Not run in game. Type-checked against GL stubs only. Switch: `nameTags.gpu=false`.

## Build bh: GUI engine (`misc/GuiEngine`, `GuiElementMixin`, `GuiStateMixin`, `GuiScopeMixin`)
- A new 2D renderer under the HUD and every vanilla screen. Instead of one tessellator round trip per rectangle / texture quad / text run, each primitive is **recorded**: corners transformed on the CPU by the current modelview matrix, packed (24 bytes a vertex) with the GL state it would be drawn with (bound texture, blend on/off + function, alpha test). Equal neighbours merge into one run. A flush uploads the stream once and draws each run with `glDrawArrays` through a small shader (`#version 330 compatibility`, fixed-function projection, alpha test and depth state stay the game's).
- Recorded: `GuiElement.fill`, `fillGradient`, all `drawTexture` variants, `drawSprite`, the font batcher's glyph quads and underline bars, `FillBatch` (chat, scoreboard) and the status bars.
- **Order stays vanilla's.** Only state the engine mirrors is deferred (texture bind, texture/blend/alpha enable, blend function, colour, matrix calls; the real calls still execute). Every other `GlStateManager` call (list generated from its public methods), every tessellator draw (`BufferUploaderMixin`), model batch draw and still-cache replay flushes first, then the real GL state is set back to the mirror.
- Scope: `GameRenderer.render` around `GameGui.render` and `Screen.render`. Only `net.minecraft.*` screens (not the title screen, which copies the framebuffer with raw GL) and the HUD are recorded; screens from mods run vanilla.
- Self-check: at the end of each scope the real GL state (blend, alpha test, texture, bound texture, colour) is compared with the mirror; any difference (raw GL calls outside GlStateManager) switches the engine off for the session and logs why.
- Needs OpenGL 3.3 compatibility (shader + VAO). If it cannot start, vanilla drawing stays.
- Not done: items, entity previews and tooltips' item icons still use their own draws (they flush the stream, order stays right). Text drawn through the tessellator fallback is not recorded.
- Not run in game; type-checked against GL/Mixin stubs only. Switch: `gui.engine=false`.

## Build bi: liquids meshed by BlockMesh (chunk mesher now fully from scratch)
- Water and lava no longer go through vanilla `LiquidRenderer`. `BlockMesh.liquid` produces the same vertices (top with flow-angle texture and the second reversed quad when a neighbouring gap exists, bottom, four double-sided sides, same 0.001 inset, same shading factors 1.0 / 0.5 / 0.8 / 0.6, same colour truncation and position arithmetic) straight into the int array the terrain engine takes.
- Differences from vanilla's code path: no `BlockPos` objects per query (about 30 per liquid block before); material, liquid level, opacity and the light with a minimum of 0 come from the section's cell store; the four corner heights are cached per section (a corner is shared by four blocks and vanilla recomputed it each time).
- Kept from vanilla on purpose: `LiquidBlock.getFlowAngle` (flow vector; only the top face of a liquid block calls it) and `getColor` (biome-blended water colour).
- Only vanilla liquid classes (`net.minecraft.*`, water/lava) are handled; anything else, and any exception, falls back to vanilla (exception also switches the liquid path off for the session).
- With this, every terrain block render type is meshed by BlockMesh (model blocks since aw, liquids now); the remaining vanilla step is the block-entity-only type, which draws nothing in the chunk.
- Terrain drawing itself is unchanged: the terrain engine region buffers, multi-draw and the raster occlusion culler.
- Type-checked against the decompiled sources (no errors in BlockMesh); not compared byte-for-byte with vanilla output, not run in game. Switch: `terrain.liquidMesh=false` (`terrain.fastMesh=false` turns off all of BlockMesh).


## Build bj: GPU-driven cutout pass (Hi-Z)
`TerrainGpu` (Apex) + `TerrainDrawHook` (common) take over the **cutout_mipped** terrain pass, on top of the terrain engine's region buffers.
- When the pass starts, the depth buffer (solid terrain etc.) is copied and reduced to a max-depth pyramid by a compute shader (OpenGL 4.3). Rebuilt on every pass call, so it is never stale.
- Each region gets a cached indirect command buffer (one command per section, whole section, no face culling) and a bounds buffer. A compute shader projects every section box (+1 block padding), picks the pyramid level covering ~2 texels and sets the command's instance count to 0 when the box is entirely behind the stored depth (bias 2e-5). Culled sections would fail the depth test anyway, so the picture cannot change; there is no temporal reprojection.
- One `glMultiDrawElementsIndirect` per region replaces the CPU multi-draw. The solid and translucent passes are untouched.
- Any GL error or exception: logs a warning, switches off for the session, the pass is drawn the the terrain engine way. The log line `Terrain GPU cull active` appears on success.
- Switch: `terrain.gpuCull=false`. Not compiled against LWJGL here, not run in game; cost/benefit unmeasured.

## Build bk: cloud display lists
`CloudMixin` + `CloudLists`: fancy and fast clouds are recorded once per (8-bit) colour as display lists; each frame only translates the geometry, translates the texture matrix for the scroll and calls the lists. Position, scroll and colour maths are vanilla's. Vanilla re-tessellated ~4300 quads (fancy, two passes) or 256 quads (fast) every frame.
- Switch: `clouds.lists=false`. Any exception switches it off for the session (logs "Cloud display lists switched off").
- Looked at and left alone: sky/stars/dark sky already use VBOs or lists in vanilla (the sun/moon quads and the sunset fan are a few vertices); rain/snow already cached by `RainMixin`; world border, mining progress and block outline are one-off small draws. GameRenderer's frame structure, fog, lightmap and hand are untouched.
- Not compiled or run in game.

## Build bl: direct sky and outlines
- `SkyMixin`: overworld `renderSky` without the Tessellator. Sun and the eight moon phases are display lists; the sunset fan and the below-horizon box are written with glBegin. Same GL state sequence, colours and geometry as vanilla; vanilla's own star / light-sky / dark-sky buffers are still used. End sky and other dimensions untouched. Exception => switches off, vanilla runs.
- `OutlineMixin`: `WorldRenderer.renderOutlineShape(Box)` (block selection and hitbox lines) straight to OpenGL. The coloured overload (used by debug hitboxes) is vanilla.
- Switch for both: `sky.direct=false`.
- Already done earlier and unchanged: rain/snow (`RainMixin`), world border (`WorldBorderMixin`), clouds (bk).
- Not touched: GameRenderer (lightmap is already tick-gated, fog/hand/bobbing are small per-frame state setup), mining-progress overlay (needs the block renderer).
- Not compiled or run in game.

## Build bm: entity engine (own model pipeline), first models
`EntityEngine` draws entity models with Apex's own pipeline: own flattened mesh (from the model's boxes), own pose maths (vanilla's setAngles is not called), own per-part matrices, CPU-transformed vertices in one interleaved buffer, one glDrawArrays from client arrays. No display lists, Tessellator or GlStateManager inside the draw. `EntityEngineMixin` is the single dispatch line (priority 500, before the older MobBatch hook, which it replaces for these models).
- Covered (exact classes only, adult and baby): QuadrupedModel / PigModel / CowModel (pig, cow, mooshroom, pig saddle layer), ChickenModel, and (build bn) HumanoidModel (the armor layer models) and PlayerModel (players: body, arms, legs, hat, sleeves, pants, jacket).
- Everything else (the other ~45 renderers, sheep, wolves, humanoids, armor, ...) still goes through vanilla + the older batching. Each further model needs its own pose maths written into `EntityEngine.pose`; models with part children (humanoids) also need child transforms.
- Switch: `entity.engine=false`. Any exception switches it off for the session (log: "Entity engine switched off").
- Not compiled or run in game.

## Build bn: players in the entity engine
`EntityEngine` now also draws `PlayerModel` and plain `HumanoidModel`. HumanoidModel.setAngles / PlayerModel.setAngles are re-implemented in `EntityEngine.humanoid` (swing, sneak, riding, bow, held-item arm angles, idle sway, overlay copies, cape pivot on sneak) and still written into the ModelPart fields, because the held-item, cape, head and arm layers read those. Sneak offset (0.2) and the baby scales (head 0.75, body 0.5) are applied in the CPU transform. Parts hidden with `visible = false` (Apex's overlay LOD, armor layers) are skipped. Zombies, skeletons and other HumanoidModel subclasses still run vanilla. `PlayerCapeAccessor` reads the private cape part.

## Build bo: more entity models, particle engine, chest batching
**Entity engine, kinds 4/5/10.** `EntityEngineMixin` now also targets BatModel, BlazeModel, CreeperModel, EndermiteModel, GuardianModel, IronGolemModel, MagmaCubeModel, SilverfishModel, SlimeModel, SnowGolemModel, SpiderModel, SquidModel, VillagerModel, WitherModel, plus HumanoidModel subclasses (zombie, skeleton, villager-zombie, enderman, witch via their own setAngles) and sheep. For these the engine owns the mesh, per-part matrices (parent-composed for part trees), vertex transform, buffer and draw; the animation maths is still vanilla's `setAngles` (calling it is cheap, the cost was the draw). Not covered: ArmorStand, Boat, Minecart, Leash, EnderDragon, Ghast, Horse, Ocelot, Rabbit, Wolf.

**Particle engine (`ParticleEngine`, own code; Particle Core was used as a reference for what to cut).**
- `ParticleMoveMixin`: particle movement no longer runs `Entity.move`. Own version: block collision boxes only (no entity scan), Y then X then Z, same onGround / collidingX flags, same velocity zeroing and `beforeCollision`. Skipped on purpose: step-up, sneak edge, fall bookkeeping, block-touch callbacks (cobweb), fire-source scan, rain check. Particles with `stepHeight > 0` or `noClip` use vanilla.
- `ParticleTickMixin`: finished particles removed in one linear pass instead of `removeAll` (O(n^2) with 4000-particle lists).
- `ParticleRenderMixin`: packed light cached per particle per client tick and block position (the particle's own `getLightLevel` is still what is called on a miss, so overrides keep working).
- Existing: culling, far-drop under load, whole-quad writes.
- Switches: `particles.engine=false`, `particles.lightCache=false`. Any exception switches the engine off ("Particle engine switched off").

**Chest batching (`ChestBatch`, own code; idea from BetterBlockEntities).** BBE bakes block entities into chunk meshes, which needs their textures in the block atlas; on 1.8.9 chest textures are separate files, so that is not possible. Instead: each chest is CPU-skinned (lid angle, facing, double-chest shift) into one array per texture (6: normal, double, trapped, trapped double, christmas, christmas double) with its light written per vertex, then drawn once per texture from `ChestFlushMixin` right after the block-entity loops, while the lightmap is on. Single, double, open/closed, trapped, christmas all handled. Left to vanilla: chests being mined, ender chests, signs, skulls, beds, banners. If the flush point is not reached the batch switches itself off.
- Switch: `blockentity.batch=false`.
- Not compiled or run in game.

## Build bp: remaining entity models and ender chests
- `EntityEngine` part-tree path now also covers GhastModel (0.6 block lift), BoatModel, MinecartModel (inner floor pivot from age, as vanilla), OcelotModel, RabbitModel, WolfModel (head and tail use Ry*Rx*Rz like `ModelPart.renderRotation`), ArmorStandModel (humanoid parts + the four sticks) and LeashModel. Animation maths stays vanilla's `setAngles`.
- (superseded by build br: baby and sneak variants are now in the engine.)
- `ChestBatch` also batches ender chests (7th texture slot).
- Still vanilla, on purpose: horse (render() is ~100 lines of per-variant GL matrix and visibility logic), ender dragon (per-segment GL transforms inside render()), signs (text), skulls, banners (layered pattern textures), beds are plain blocks in 1.8.9 (chunk mesh, nothing to batch).
- Not compiled or run in game.

## Build bq: signs, skulls, banners, ender dragon
- `BeBatch` (own code, same scheme as `ChestBatch`): signs, mob/player heads and banners are CPU-skinned into per-texture arrays with per-vertex light and drawn after the block-entity loops in a few calls. Sign text is baked once per distinct sign (lines compared by identity, block, direction, font): the real text renderer is run once with colour and depth writes masked, and its glyph quads are tapped (`FontBatch.tapStart/tapStop`) and mapped into sign space; layout, wrapping and colour codes are the game's own. Per frame a sign is a board, an optional pole and its glyph quads grouped per font page and colour. Heads use the skin texture (resolved at most every 2 s per head), banners the pattern texture from the vanilla cache (`BannerTexAccessor`) with the flag wave computed per banner.
- Left to the old path: signs being edited, signs with underline/strikethrough, a sign whose glyph tap came back empty, anything being mined. Any exception or an unreached flush point switches the batch off.
- Ender dragon: now in the mob batch like the other models. Face-culling changes inside the model (`enableCull`, `disableCull`, `cullFace`) first draw what has been collected so far, so the body/neck (no culling) and the wings (back culling, mirrored second wing with front culling) are drawn with the same GL state as vanilla.
- Horse, baby ocelot/rabbit/wolf/armor stand and the sneaking armor stand: not in `EntityEngine`; they already go through the older single-draw mob batch (`MobBatchMixin`), which replays the vanilla matrix calls on the CPU. That is the same cost class as an engine port would give.
- Switch: `blockentity.batch=false` (covers chests too). Not compiled or run in game.

## Build br: horse, baby and sneak variants in the engine
`EntityEngine`'s part-tree path got per-frame groups (a scale + translate applied to a set of root parts, exactly the `scalef` / `translatef` pairs the vanilla render() code wraps around them) and per-frame part visibility. With that:
- Baby ocelot, rabbit, wolf: head group and body group as in the vanilla render() (0.75 / 0.5 scales, 10/24-pixel lifts).
- Armor stand: baby (head 0.75 + 16 px, everything else 0.5 + 24 px incl. sticks) and sneaking (everything lifted 0.2).
- Horse (`HorseModel`, also its armor layer): per-frame visibility from the entity (saddle set, reins only with a rider, donkey chests, mule vs donkey ears) and the foal groups (legs / body+neck+mane+tail / head+ears, with the grass-eating offset). The leg, neck and head animation is still vanilla's `renderMobAnimation` + the part fields.
- Normals are renormalised for scaled groups.
- Not compiled or run in game.

## Build bt: GPU-driven terrain draw (solid + cutout, per-facing, two-phase Hi-Z)
`TerrainGpu` now draws **every non-sorted terrain pass** (supersedes bj, which only did cutout).
- Commands: one indirect command per non-empty (section, facing) run (`BatchAssembler.fillIndirectFaces`), cached with the region batch; camera-independent, so the cache only rebuilds when the section list changes. The CPU no longer builds per-facing masks for these passes.
- The cull compute shader applies the terrain engine's own facing rule (POS faces if section min in camera space <= 2, NEG faces if > -19, UNASSIGNED always; 0.5 block slack), then a clip-space frustum test, then a Hi-Z test.
- Solid pass = two phases. Phase 0 draws commands flagged visible last frame (persistent per-command flag SSBO, frustum + facing only). The depth it left is reduced to a max pyramid. Phase 1 tests all commands against it, draws only the newly visible ones and rewrites the flags. Cutout (and any other non-sorted pass) = one phase tested against the depth already present.
- Translucent (sorted) pass is untouched and still uses the terrain engine's draw loop.
- Any GL error or exception: logs "Terrain GPU draw switched off", the whole pass is drawn the the terrain engine way for the rest of the session. Success line: `Terrain GPU draw active`. Needs OpenGL 4.3.
- Switch: `terrain.gpuDraw=false` (`terrain.gpuCull=false` removes the hook entirely).
- Not compiled, not run in game; gains unmeasured.
- Deliberately NOT replaced: chunk build executor (`ChunkJobQueue` is already a priority queue with job stealing), region arenas (the GPU path reads them as they are), visibility traversal, translucent sorting, terrain shader (already minimal).

## Build bu: queue, sort and shader rewrites (profiler removed)
- `ChunkJobQueue`: synchronized PriorityQueue replaced by a lock-free ConcurrentSkipListSet (same order: priority, then sequence). Stealing a job is O(log n) instead of O(n) under a lock; workers no longer block the render thread. `ChunkBuilder`: adaptive scheduling on, workers at NORM-1.
- `TranslucentSorter`: distance sorts pack (inverted float key, index) into one long and use Arrays.sort; same result as the stable merge sort (farthest first, ties in original order), no float[] and no merge buffers. Static/partition-tree sorting untouched.
- `block_layer_opaque.vsh`: `P * (MV * v)` instead of `(P * MV) * v` (two mat-vec instead of a mat-mat per vertex). `invariant gl_Position` still holds because every pass uses this same line.
- Not rewritten: section traversal (OcclusionCuller / SectionLattice), region arenas. Mesh profiler removed again.
- Not compiled, not run.

## Build bv: disasters (falling blocks, TNT, entity fire, explosions, invisible block updates)
FastProf (bu run) showed the world pass dominated by per-entity tessellator draws and by chunk rebuilds; this build removes the ones a collapse/fire map produces. Switch: `disaster.render=false` turns all of it off.
- `FallingBlockListMixin`: a falling block's model is recorded once per (block state, light) into a display list and replayed under the entity translation (vanilla tessellated it every frame per block). Tinted models and render types other than 3 stay vanilla. AO is taken from the first sighting of that state/light, which only differs from vanilla right next to other blocks.
- `TntListMixin`: both TNT model draws are recorded per brightness (1/32 steps) and replayed.
- `EntityFireListMixin`: the flame stack on burning entities is recorded per entity size (1/1000 block); no sprite lookups by name any more. Camera turn stays per frame.
- `ExplosionBatchMixin` / `ExplosionFlushMixin` + `ExplosionBatch`: LargeExplosionParticle no longer does bind + state + tessellator draw per particle; corners are appended and one draw is emitted when the lit-particle pass ends.
- `QuietBlockMixin` + `BlockQuiet`: on the client, a block change from one state of fire / cactus / sugar cane / leaves to another whose baked model is quad-for-quad identical (fire age, growth stage, leaf decay flag) no longer schedules a chunk re-mesh. The state is still stored.
- Log line `invisible block state changes ... skip chunk rebuilds` appears when the last one fires the first time.
- Not compiled, not run in game. Dropped items already replay display lists since build p; their remaining cost was not changed.

## Build bw: retained chat/scoreboard text appended in bulk
FastProf: replaying the retained chat and scoreboard meshes cost ~2% of samples (per vertex: ByteBuffer reads through `bytes()`, a state check per quad, a copy into a staging buffer first).
- `FontBatch.Mesh` now decodes each run once into flat `float[] x,y,u,v` and `int[] rgba`. `FontBatch.replay` hands them to the new `GuiEngine.meshRun`, which checks state once per run and writes the transformed vertices straight into the GUI stream. Same vertices, same state runs as before. If the engine is inactive or declines, the old path runs.
- Not compiled, not run. The upload itself (one buffer per frame for the whole GUI) is unchanged.

## Build bx: GPU-resident chat / scoreboard text
Retained text meshes (`FontBatch.Mesh`, used by the chat and the sidebar scoreboard) are no longer copied into the GUI stream every frame.
- On the second replay each run of 32+ vertices is uploaded once into its own buffer (`GuiEngine.upload`). `GuiEngine.retainedRun` adds it to the run list in order with everything else, remembering texture, blend, alpha and a snapshot of the modelview matrix; the GUI shader got a `uMV` matrix (identity for ordinary runs). The draw binds a second VAO, points it at the mesh buffer and draws; ordinary runs continue from the stream VAO afterwards.
- Buffers are freed when the mesh is garbage (`Cleaner` -> queue -> deleted at the next GUI flush).
- Runs under 32 vertices, a failed upload, or `text.retained=false` use the bulk path from build bw.
- Not compiled, not run.

## Build by: light engine time-sliced (the biggest hitch source in the bu profile)
The bu hitch report: 82 long frames, 42 of them "tick"; in those, `LightEngine.spread / candidate / flush / set` plus the chunk-rebuild scheduling it triggers were about a quarter of all hitch time (explosions and collapses queue thousands of light checks that were solved in one go on the client tick, 30-80 ms).
- `LightEngine.flush` now works for at most 2.5 ms per tick and resumes next tick (state machine: darken pass, drain, brighten pass, spread; queues persist). Positions queued meanwhile wait in a second list and start the next job. After 40 ticks a job runs to the end without a budget, so light never lags for ever. Renderer notification happens once when the job completes. While a big job is unfinished, some cells show stale light for a few ticks.
- Notification: cells away from a section's faces notify the renderer once per section instead of once per cell (a cell inside a section can only dirty that section); cells on a face still notify individually.
- Not compiled, not run. Switch: `light.engine` (off = vanilla light).

## Build bz: plants and other cross blocks meshed from templates; plant changes re-mesh one section
Dense plant fields (tall grass, flowers, crops, saplings, mushrooms, sugar cane, cobwebs, and the torch / rail / ladder / redstone-dust families when their models qualify) were the most expensive blocks to mesh per vertex: model lookup per block, six face lists, face-shape test and a biome tint per quad (grass asked the biome 4 times per tuft), and the quad copied through three arrays. Every block change next to a meadow then re-meshed up to eight sections of it.
- `PlantMesh` (new, `terrain.fastPlants`): the model of a block state is read once into flat arrays (positions, UV bits, base colour, face extents, flat-light direction). A block is then one hash lookup, one light read (flat) or `AoMath` on the shared cell store (smooth), one tint call per tint index, and the template written straight into the the terrain engine vertex layout. Same offset hashes as vanilla (smooth and flat differ), same colour arithmetic as `BufferBuilder.multiplyColor`. Templates are dropped when the block atlas is re-stitched (resource reload).
- Only vanilla classes of those families with the model render type and a model made purely of un-culled quads are taken. Per-face quad lists, weighted alternatives, anaglyph, differing vertex colours, tint index above 1: the old path (BlockMesh, then vanilla) runs unchanged. An exception switches the path off for the session.
- Hook: `ChunkBuilderMeshingTask` tries `mesh.plants.mesh(...)` before `BlockMesh.mesh`.
- `PlantDirtyMixin` + `BlockQuiet.local` + `QuietBlockMixin` (`terrain.narrowDirty`): when a client block change swaps air and/or plant blocks (neither opaque, lit or full, same translucency and AO factor), only the changed block's own section is marked dirty, not the 3x3x3 block area. Light changes still mark their own areas through the light engine.
- Log lines: `plant meshing from templates ...`, `plant changes re-mesh only their own chunk section`.
- Compile-checked PlantMesh / AoMath / BlockQuiet against the decompiled sources with stubs for the the terrain engine types; the mixins and the task hook are not. Not run in game.

## Build ca — Decor (item frames, maps, paintings) and light hitches

* `misc/Decor.java`: item frames (frame model, held item model, filled maps) and paintings are baked once into world-space
  GPU vertex buffers (one per 1024x1024 block tile, 28-byte vertices: position, uv, colour with the entity-pass GL lighting
  already multiplied in, packed lightmap coordinates). Per frame a record costs a field read and two list entries; at the
  end of the block-entity loop everything visible is drawn with one `glMultiDrawArrays` per texture group (frame models,
  items, paintings), plus one small draw per map. Records rebuild only when item / rotation / yaw / world change; light is
  rewritten in place every 8-15 frames. The matrix chain and the item FIXED transform mirror vanilla (`ItemFrameRenderer`,
  `ItemRenderer.renderHeldItem`); the item lights are re-fixed in the item-local frame as vanilla does.
* Not handled (stay on the vanilla path): compasses, enchanted items, skulls, banners, custom-rendered items, maps showing a
  frame marker. Anaglyph mode too.
* Map texture ids are learned by running the vanilla map draw once with its draw swallowed (`Decor.swallow/grab`,
  `DecorBindMixin`, `BufferUploaderMixin`).
* Hooks: `ItemFrameRendererMixin`, `PaintingRendererMixin` (HEAD), `ChestFlushMixin` (begin / flush / end), `DecorHolderMixin`
  (per-entity record slot), `NameTags.reset` (resource reload drops the buffers). Config `entities.decor` (default true).
  Any exception switches the engine off for the session and logs a warning.
* `LightEngine`: time checks every 16 steps instead of 128; the "finish in one go after 40 ticks" mode is gone (now 10 ms
  slices after 40 ticks, 30 ms after 120); renderer notifications (`notifyLightChanged`) are time-sliced across ticks too.

## Build cb — sound calls off the game thread

* `misc/SoundAsync.java` + `SoundListenerAsyncMixin` + `SoundPlayingAsyncMixin`: the listener position / orientation updates and the
  per-channel "still playing?" polls no longer wait for the sound library's global lock on the game thread (profiles: 12-90 ms
  stalls in `SoundEngine$System.playing` and `SoundSystem.setListenerPosition`). A daemon helper thread does the calls; listener
  updates are latest-wins, `playing` answers come from a cache refreshed every ~100 ms (unknown channel = playing). Gated by
  `sound.throttle`.
* Not changed: join-time ArmorStand / RemoteClientPlayer "worst call" values are one-off first-call costs (class loading, skin
  setup), not repeating work; per-entity averages in the log are 2-40 us.

## Build cc — sound gate and audio-device auto-reload (own implementation)

* `SoundGateMixin` (`sound.gate`): at most 5 identical non-looping sounds per block per tick; when the channel pool fills, categories
  stop being admitted in order ambient/weather (50%), animals (60%), blocks (80%), mobs (90%), players (95%). Music, records and
  master are never dropped. Idea only from the descriptions of other mods (README of audio_priority, LGPL; AudioThrottle is
  CC BY-NC-ND and ModernSound was not read): no code taken.
* `AudioDevice` + `SoundGateMixin.tick` (`sound.autoReload`): a helper thread asks OpenAL for the default output device name every 3 s
  (reflection, works with LWJGL 2 or 3 bindings); a change seen twice in a row restarts the sound system on the game thread.
  Limit: if the OS keeps one virtual device name (e.g. PipeWire/Pulse "default"), there is nothing to detect.

## Build cd — sound library fully off the game thread, Linux device detection

* `SoundListenerAsyncMixin` now also moves newSource / newStreamingSource / setPitch / setVolume / setPosition / play / pause /
  stop / removeSource to the helper thread as one in-order command queue (listener stays latest-wins). The game thread no longer
  takes the sound library's lock at all except `cleanup`. `playing` answers: "finished" is believed only while < 250 ms old,
  otherwise it is re-asked (the library may not have started the channel yet).
* `AudioDevice`: on Linux asks `pactl get-default-sink` (PulseAudio / PipeWire-pulse) every 3 s, so a default-output change is
  seen even though OpenAL reports a fixed name; other OSes keep the OpenAL name check. No `pactl` -> falls back to OpenAL.

## Build ce — the sound engine, rewritten (`dev/apex/audio/Audio.java`, `SoundCoreMixin`)

* Vanilla's paulscode SoundSystem is no longer used for playback. `SoundCoreMixin` hands the whole public surface of `SoundEngine`
  (reload, tick, play, play-delayed, stop, isPlaying, pause/resume, setVolume, updateListener, close) to `Audio`.
* Game thread: plain objects only. A play request builds a `Voice` (vanilla's volume / pitch / range / looping formulas) and
  passes it over a lock-free queue; gain, pitch, position are volatile fields; "playing" is a flag the audio thread sets.
  Vanilla's tick rules are kept: tickable sounds follow their instance, repeating sounds re-queue after their period, delayed
  sounds, category volumes, master volume.
* Audio thread `Apex-Audio` (only thread that calls OpenAL): own device (`AL.create`), 64-source pool, listener, per-voice property
  updates only when changed, pause/resume, source stealing (least important category first) when the pool is full.
* Decoding on two `Apex-AudioDecode` threads with paulscode's `CodecJOrbis` as the Ogg decoder; decoded sounds are kept in an LRU
  cache of OpenAL buffers (64 MB) so a repeated sound costs nothing. Music / records stream through 4 queued buffers fed by a
  decoder thread.
* The default output device is watched (`AudioDevice`: `pactl` on Linux, OpenAL name elsewhere); a change re-opens the device
  inside the engine.
* Fallback: `sound.engine=false`, or any start-up failure (no OpenAL, < 4 sources), leaves the vanilla engine in charge (the
  `cb`..`cd` mixins still apply to it). `SoundGateMixin` reads the pool fill from `Audio.fill()`.
* Untested in game; the OpenAL calls are LWJGL 2 API (what paulscode used), so it also works through the LWJGL 3 legacy layer
  if that layer provides it.

## Build cf — tornado / pit lag
- `LightEngine` hot path rewritten (per-chunk context arrays, 64-slot ctx cache, table-driven opacity/luminance, batched decrease+increase passes, time-sliced). Same API.
- `FallingBlockListMixin` rewritten: one display list per block *state* (no light key, no tessellator, no neighbour light lookups; lightmap comes from the entity's own coords). Tinted/offset/odd models stay vanilla. Shadows only for the first 16 falling blocks of a burst (each shadow scans a block region). `disaster.render` toggles it.
- `FallingCollisionMixin`: client-side falling blocks skip the entity-vs-entity query inside `World.getCollisions`.

## Build cg — chunk rebuild debounce, sign LOD, block-entity range
- `ChunkDebounce` + `ChunkDebounceMixin` + `RenderChunkMixin` (`chunks.debounce`): async rebuilds of a render chunk built <180 ms ago are absorbed and merged into one rebuild when the window ends (re-queued from `WorldRenderer.compileChunksUntil`). Near chunks use the sync path and are never delayed. Cleared on `setWorld`.
- Signs past 40 blocks draw board only (cached in its own display list); text kept up close.
- Default-range block entities (64 blocks) are trimmed to 54 on the fast path.

## Build ch — distance LODs (from the build-cd stacks: renderEntities = 55% of world render)
- Worn head items / skulls: not drawn on entities >20 blocks away (`FastLayers.headNeeded`). WornSkullLayer was ~2.8k samples.
- Held/head item replay (`FastLayers.heldBegin`): skipped on entities >32 blocks away.
- Block entities (everything except beacons): not rendered beyond 48 blocks (`blockEntities.fast`).
- Not changed: terrain draw (GPU compute cull + multidraw, driver-bound), swap time.
- Entity visibility (`Visibility.box`): exact vanilla frustum result, but 6 plane evaluations (nearest-corner test) instead of up to 48 per entity. Was ~2.2k samples in the entity pass.
- `BeBatch.draw` (signs/skulls/banners): uploads through `StreamVbo` instead of client-side arrays (`gl.streamVbo`); the glDrawArrays-from-client-memory copy was ~1.1k samples.

## Build ci — no hiding
- Reverted the distance LODs of ch (worn heads, held items, block entities, far signs, 54-block trim): everything is drawn again.
- `ItemVbo` (`items.vbo`): item models (held, worn, dropped, frames) are baked once into a static 28-byte-vertex arena (colour override + face normals baked) and drawn with one glDrawArrays; display lists remain the fallback inside list recordings.
- Kept from ch (exact, no visual change): 6-plane frustum test, VBO upload for the sign/skull/banner batch.

## Build cj — resource reload
- `ReloadBoost` (`resources.fast`): on a reload every atlas sprite PNG and every plain registered texture is decoded on a worker pool (one thread per core) before vanilla's sequential loop, which then finds each image in `TexturePredecode`'s ready map (48 Mpixel budget); mipmap generation of all sprites runs on the pool and is awaited before the stitch. Needs `textures.predecode`.
- `Reload.done()` (end of `Minecraft.reloadResources`): bumps `Reload.gen` and clears StillCache, Decor, label meshes, item VBO arena; item display lists and falling-block lists flush when they see the new generation. Before this, those caches kept UVs/models of the previous pack.
- Not parallelised: `ModelBakery` (registry/linked-map order dependent), stitching, GL upload.

## Build ck — LightEngine crash fix
- `LightEngine.set`: when `WorldChunk.setLight` leaves the section array entry null (seen on Hypixel: NPE at `s.getBlockStates()`), the section is now created directly and the value written to it.

## Build cl — from the ck lobby profile (47.6k samples)
- `light.trustServer`: client `WorldChunk.checkLight()` (8 columns/tick/chunk of background re-checks of every air cell) is skipped on client worlds. It was the whole of `LightEngine` in a lobby (2.9k samples, 6%) and the source of the 10-30 ms light slices behind the "tick" hitches.
- `gl.blitPresent`: the end-of-frame copy of the off-screen target to the window (`RenderTarget.draw`, 2.2k samples in a full-screen quad draw) is now a `glBlitFramebuffer`. `gl.blitAlpha=true` re-forces window alpha to 1 if a compositor shows a transparent window.
- `LabelGpu`: instance and indirect-command buffers use `glBufferSubData` into persistent storage (indirect commands in a ring) instead of re-allocating with `glBufferData` per pass (561 samples).
- Seen but not changed: sky (`SkyMixin.apex$draw`, 1.8k) is display-list replay + driver draw cost; terrain `renderLayer` (4.3k) is already GPU-driven; swap wait (12.5k) is GPU time.

## Build cm — stutter fix
- `LightEngine` time slices no longer escalate to 10/30 ms for long jobs (cap 6 ms; 2.5 ms for the first 40 ticks, 4 ms to 400). In the ck run 80+ consecutive ticks took 30-33 ms inside `LightEngine.relax` (86 s and 105 s marks), which is the "chopping".

## Build cn: packet task budget (`misc/TaskBudget`, redirect in `MinecraftMixin`)
Found by comparing 1.7.10 and 1.8.9: 1.8 hands every packet's work to the client thread and the frame loop runs the whole queue before drawing, with no limit, so a burst (chunk data, a crowd spawning) is one long frame. The drain now stops after `net.budgetMs` (3.0) and continues next frame, in order. At least one task runs per frame; no limit while no world is loaded; 3x limit when more than 256 tasks wait; limit lifted after 24 deferred frames in a row so packets never fall far behind. Logs "packet budget: N frames spread, backlog peak M" every 10 s while it is working. Switch: `net.budget=false`. Original code; nothing from either Minecraft version is copied.

## Build co: client collision query (`mixin/CollisionMixin`)
Every moving entity runs `World.getCollisions` each tick. On the client it is replaced by an equivalent that looks up each chunk once per 16x16 instead of once per column, reads blocks directly from the chunk, skips air without a virtual call, does the world-border bookkeeping once per query (and the per-column border test only when the area's corners are not both inside), and skips the entity-against-entity query unless a boat, a minecart or an entity class from outside the base game is in the world (then it runs for good). Falling blocks keep skipping that query. Results and their order are unchanged. Switch: `world.fastCollisions=false`. Server worlds use the original method.

## Build cp: per-entity block scans (`mixin/BlockScanMixin`, `mixin/EntityTouchMixin`)
Four more scans every client entity runs each tick, rewritten with the same results: `World.containsFireSource`, `World.containsMaterial` (lava check), `World.applyLiquidDrag` (water) and `Entity.checkBlockCollisions` (block-touch after every move). Each chunk is looked up once per scan, blocks are read straight from the chunk, and air is skipped without a material lookup or a block handler call; non-air blocks get the same calls as before (touch handlers still get a position of their own). A scan for the air material and everything on server worlds use the original methods. Switch: `world.fastScans=false`.

## Build cq: remote players skip the pickup scan (`mixin/PlayerScanMixin`)
`PlayerEntity.tickAi` asks the world for every entity near the player so it can pick things up. Pickup, experience and arrow collection are server-only (their handlers return at once on a client), so for the other players a client sees the query could never do anything; it now returns an empty list for `RemoteClientPlayerEntity`. The local player is unchanged. Switch: `world.fastScans=false` (same switch as build cp).

## Build cr: hitch log (`misc/HitchLog`)
For "choppy in places": when a frame takes at least `hitch.ms` (30) and more than 2.5x the running typical frame time, one log line says what it was made of: `HITCH 58 ms (typical 6.2): tick 3.1, packet drain 4.0, gc 41, other 9.9 | load level 0`. `tick` = client tick time, `packet drain` = time running queued packet work (build cn), `gc` = JVM garbage-collection time since the previous frame, `other` = rendering, swap, driver. At most 300 lines per session. Changes nothing in the game. Switches: `hitch.log=false`, `hitch.ms=30`.

## Build cs: GPU texture animation, hash entity removal, rebuild fairness
- `AnimGpu` / `AnimSpriteMixin` (`textures.animGpu`): animated sprites (water, lava, fire, portal, HD packs) keep every frame as a GPU texture once, and each animation step is a GPU-side copy into the atlas instead of a CPU-to-GPU upload of the frame pixels. Look-ahead of 2 frames, 192 MB cap on resident frames; sprites over the cap, or any failure, fall back to the normal upload. Frames are released when a sprite's frames are cleared or reset (resource reload).
- `EntityRemovalMixin` (`world.fastRemoval`): `World.tickEntities` removes dead entities with `List.removeAll(Collection)`, which is quadratic in the list size. With 8+ removals and 32+ entities it now uses a hash set and one pass; order of the remaining entities is unchanged.
- `RenderSectionManager.updateChunks`: deferred rebuild submission interleaves 2 re-builds of existing sections for every 1 first-time build, so a flood of new chunks cannot starve edits and block updates near the player (and the reverse). Immediate (player-edit) rebuilds are unchanged.
- Not done: cross-entity draw batching. Entities would have to be recorded and merged with baked matrices, per-vertex light, overlays and layered passes; players have unique skins so only same-texture mobs merge. FastProf 5.0 now measures how much of a frame that could actually save (batch census) before anyone writes it.
- `misc/Fp` (FastProf 5 bridge): if FastProf 5 is installed, Nyxel reports `apex.packetDrain` (span per packet-drain stretch), `apex.packetFramesDeferred`, `apex.animBlits`, `apex.animFramesUploaded` and a timeline marker for every `HITCH` line, so they appear in FastProf's report, trace and bench files. Without FastProf each call returns on a final flag.

## Build ct: light spreading queue
From the cs report: three ticks of 72-93 ms, all inside `LightEngine.push/relax/spread`, allocating 128, 256 and 512 MB in one tick. The spread step kept its pending cells on one LIFO stack, so a cell was reached first through a long dim path and then raised again and again (the stack doubled to 64 M entries). The queue is now one stack per light level, brightest first: a cell is reached first from its brightest neighbour and queued once. Same results, bounded memory.

## Build cu: light engine v2 (frame-paced), F3 cache
The cs stack profile showed 82 % of all frames slower than 6 ms were tick frames, and 79 % of tick time was `LightEngine.flush`. A tick happens in one frame out of ~20, so the whole light solve landed in those frames and set the p99 (11 ms against a 2.2 ms median).
- **Frame pacing** (`LightEngine.frameSlice`, called from `Minecraft.updateDisplay` return): the solve is no longer done in the tick. Every frame, right after the buffer swap while the GPU presents, it works for about 5 % of the time since the previous slice (9 % for a job older than 2 s, 15 % older than 8 s, never more than 3 ms in one frame). The same total work is spread over ~20 frames, so no frame carries it. The tick hook only works if frames have not sliced for 150 ms (menus, a stalled loop), so work is never done twice. Results are identical to build ct: only *when* the cells are solved changes (within the same few ticks as before).
- **Level-bucketed spreading** (build ct, kept): one stack per light level, brightest first, each cell queued once.
- **Cheaper change tracking**: a cell inside a section (not on a face) marks only its own section and skips the hash set when the previous cell was in the same one.
- **F3 screen**: the chunk-renderer debug lines are rebuilt twice a second instead of every frame (the 21 ms frame with F3 open).
- **Not rewritten, with the evidence**: entity batching (the FastProf census says at most 0.22 ms/frame in the busiest window), signs (already display lists; the stack samples are first-time recordings), armor stands and item frames (3-9 ms spikes are first-sight bakes; steady cost is 2-4 us per call). The remaining per-frame cost is the present/blit wait (21 % of samples), Reflex pacing (12 %), entities (20 %) and GUI (7 %).

## Build cv: light engine numbers
- Why the ticks were 70-90 ms: the 128/256/512 MB allocations in one tick were the old LIFO spread stack being doubled (`Arrays.copyOf` of a 256 MB array and zeroing 512 MB takes longer than the 6 ms time slice allows for, because the slice is only checked between cells). The level-bucketed queue (ct) removes the growth; the frame pacing (cu) removes the 1-in-20 concentration.
- New: every 10 s while light is being solved the log shows `light engine: N positions queued, N cells spread, N cells changed, X ms busy in N slices, backlog peak N positions`. Under FastProf the same appear as scopes `apex.light.solve`, `apex.light.cellsSpread`, `apex.light.cellsChanged`, `apex.light.positionsQueued`. If a later report still shows light work, these say whether it is many changes or many cells per change.

## Build cw: depth prepass only when it pays
`terrain.depthPrepass` draws the solid terrain twice (depth, then colour where depth is equal). In the cs run the terrain was 9 k triangles in 21 commands and still cost 0.86 ms of GPU per frame, which is mostly the fixed cost of the extra pass (on Mesa zink every pass has submission overhead); overdraw savings only exist when a frame has a lot of geometry. The prepass now runs only while the previous frame drew more than `terrain.prepassMinKtris` (default 150) thousand triangles, with hysteresis (off again below 60 % of that). `TerrainStats.lastFrameIndices` counts the colour pass only. Set `terrain.prepassMinKtris=0` for the old always-on behaviour.

## Build cx: LEGION phase 0 (entity engine hot path)
- `EntityEngine.draw` no longer reads the array-buffer binding and client-active texture per entity (two `glGetInteger`, 670 samples in the cs profile). Vanilla's own client-array draws assume buffer 0 and texture unit 0, so the state is read at most every 2 ms, and every draw while it was last seen unusual (then it is restored as before).
- `EntityEngine.pose` folds sneak and baby adjustments and the model scale into one affine per part, so the vertex loop is 9 multiplies and 9 adds per vertex instead of scale, rotate and several branches. Same output.
- LEGION itself (deferred, GPU-skinned, vertex-pulled entities in multi-draw-indirect batches) is not built yet. It needs a shadow of the fixed-function state (bound texture, colour, lightmap coordinates, lighting/fog/alpha flags, hurt overlay, glint matrix) to defer a draw and still match vanilla, and reading that state with glGet per entity would cost more than the CPU transform it removes. That tracker (GlStateManager and lightmap hooks) is the next step; `LEGION.md` phases 1-2 follow once it exists.

## Build cy: LEGION phase 1 (players as GPU instances; extended to all engine models in cz)
- **What happens**: during the entity pass a player (plain `PlayerModel`) no longer issues GL calls. `Legion.tryQueue` (first line of `EntityEngine.render`) records the modelview matrix (one `glGetFloat`, answered from Mesa's copy), lightmap coordinates, colour, a texture-array layer and one 3x4 matrix per body part (`EntityEngine.bones`, same animation code as before). After the block entities (`ChestFlushMixin`, lightmap still on) `Legion.flush` uploads the records to a shader storage buffer and draws every queued player of a model with one `glDrawArraysInstanced`. The vertex shader skins the shared rest-pose mesh, applies the entity lighting (GL light 0/1 and the light-model ambient), the fragment shader the lightmap (unit 1 and its texture matrix), alpha test and fog (linear, exp, exp2).
- **Skins**: 64x64 skins are copied once into a 192-layer `GL_TEXTURE_2D_ARRAY` (`glCopyImageSubData`, refreshed every 2 s); other sizes use the normal path.
- **State mirror**: `LegionState` is fed by argument-reading hooks on `GlStateManager` (`LegionStateMixin`) and `GLX.multiTexCoord2f` (`LegionGlxMixin`): bound texture, colour, lighting, blend, cull, lightmap coordinates, active unit. A sample of players is compared with the driver (`glGet`); three mismatches switch LEGION off with a log line.
- **Not taken (normal path)**: hurt, dying, burning or invisible players; any draw with blend on, cull on, lighting off, a non-zero texture unit; skins that are not 64x64; GL below 4.3; more than 1,024 players in a frame; any exception (switches LEGION off for the session). Armour, cape, held item and name tags are still drawn by their normal code, immediately, which is fine because they are opaque and depth-tested.
- **Switch**: `entity.legion=false` in the config returns to the build-cx path. Every 10 s the log shows `legion: N players in N frames, N draws; not taken: ...`; under FastProf `legion.instances`, `legion.draws` and the span `legion.draw` appear.
- **First things to look at if it looks wrong**: players too dark/bright (lighting or lightmap), wrong skin (layer refresh), fog colour, hat layer transparency (alpha ref), a `state checks (N mismatches)` count above 0, and the "not taken" counters: if `state` is high, one of the assumed switches (cull off, lighting on) is not what the game sets while drawing the player model.

## Build cz: LEGION for every entity model
- LEGION now takes every model `EntityEngine` covers, not only players: quadrupeds, chickens, sheep and fur, humanoid mobs and armour models, and all part-tree models (creeper, spider, villager, horse with saddle/baby groups, wolf, ocelot, rabbit, armor stand, boat, minecart, ...). `EntityEngine.pose` has a second output mode that writes one 3x4 matrix per part (baby, sneak, group scales and visibility folded in), so the animation code is the same one the CPU path uses.
- Records are variable length (24 floats + 12 per part); entities are grouped by (model, texture size) and each group is one instanced draw (`uBase`/`uStride` address the shader storage buffer). Textures go into one `GL_TEXTURE_2D_ARRAY` per size (16..512 px, up to 12 MB each, created on first use, copy checked with `glGetError`, a size that fails uses the normal path).
- New reasons for the normal path: the unit-2 overlay is enabled (creeper flash, hurt tint), and an entity wearing any enchanted armour piece (the glint pass draws with depth func EQUAL against fixed-function depth, which a shader cannot reproduce bit for bit).
- The log line now reads `legion: N entities in N frames, N draws (N meshes, N texture sizes); not taken: ...`.

## Build da: LEGION, GPU-driven
- **Enchant glint is taken now.** The glint pass (blend src_color/one, depth func EQUAL, no depth writes, scrolling texture matrix) is queued from the same data and drawn by the same shader in a second multi-draw, so its depth equals the base pass bit for bit (`invariant gl_Position`). A glint is accepted only right after the base pass of the same entity and model was queued; otherwise both stay on the normal path. Entities with enchanted armour are no longer excluded.
- **One multi-draw per texture array and pass.** Draw commands carry a base instance that points at the run of record offsets in a per-instance integer attribute (divisor 1); the vertex shader reads its record from the shader storage buffer. No uniforms per mesh, no per-group draw call.
- **Persistent mapped ring** (ARB_buffer_storage, 3 frames, fence-guarded): records, instance offsets and indirect commands are written straight into GPU-visible memory with bulk copies. Without buffer storage the same layout goes through `glBufferSubData`.
- **Smaller records**: modelview as 3x4, 28 floats of header, 12 per part. Texture arrays are keyed by size, filter and wrap, so skins (nearest) and the glint texture (its own filter) do not share one.
- **Still the normal path, on purpose**: hurt, dying, burning, invisible entities and the creeper flash. Hurt/flash use a three-unit texture combiner whose exact result I did not want to guess, burning entities draw translucent fire quads that write depth between the model and LEGION's flush, invisible ones are translucent. All three are short-lived or rare, and the normal path is vanilla-identical.

## Build db: research round, LEGION extras
- `RESEARCH.md` lists the classic and modern techniques that were looked up, what Nyxel already does, and why the rest was left out.
- **Pose memo**: within one entity pass, bone matrices of armour-type humanoid models (kinds 2 and 4) are remembered per (model, entity, inputs); the second to sixth armour layer of the same player copies them instead of redoing the trigonometry. Hidden parts are masked after the copy, so per-slot part visibility still works.
- **LOD**: players beyond `entity.legion.lodBlocks` (default 40, 0 = off) skip pants, sleeves and jacket.
- **No per-frame allocation** in `Legion.flush`.

## Build dc: background throttle, research round two
- `fps.unfocused` (default 15, 0 = off): an unfocused window renders 15 frames a second, a minimised one 4; the 20 Hz tick is unchanged. `misc/Background`, called after the buffer swap.
- `RESEARCH.md` second round: Factorio (prefetching, shared animation state), DOOM 2016 (cached static work, late-read occlusion, streaming budgets, separate UI pass) and the Minecraft mod families, each mapped to what Nyxel already has (most of it: `CullEngine` is the Entity Culling technique, `GuiEngine` the separate batched UI pass).

## Build dd: LEGION geometry like the GPU vendors ask for, Java hygiene
- **Indexed meshes**: LEGION meshes are quads with 4 vertices and a shared 16-bit index buffer, drawn with `glMultiDrawElementsIndirect` (5-int commands: count, instances, first index, base vertex, base instance). The skinning shader runs once per vertex of a quad instead of six times. Vertices are 32 bytes (position, uv, 10:10:10:2 normal, bone byte, pad), as NVIDIA's guidance asks.
- **No boxing**: the texture-to-layer table is an open-addressing int table (it was a `HashMap<Integer, long[]>` and allocated per entity).
- **Warm-up**: `Legion.warmup()` runs after the first frames on the title screen, so the shader compile, ring allocation and element buffer are not paid in the first entity pass.
- `RESEARCH.md` third round: Java-specific techniques and the NVIDIA/AMD list, each with its status and the reason when it was left out.

## Build de: CADENCE (shared AIMD budget controller)

`misc/Cadence.java`. Deferrable work (packet drain, texture animation, light solver slices, visibility scan) used fixed
per-frame budgets. CADENCE scales all of them with one factor, using the TCP congestion rule: slow additive growth
(+0.0025 per calm frame, up to 2.5x) while frames stay near their reference time, and an immediate 0.6x cut (down to
0.4x) when a frame runs long, at most one cut per 40 ms. The reference is a self-tuning estimate, so no target FPS is
needed. Loading and lighting finish sooner when there is headroom and back off the moment a frame stretches.
Switch: `cadence=false`. Log: `cadence: scale ...` every 10 s when it moved. Wired into `TaskBudget`,
`TextureAtlasMixin`, `CullEngine`, `LightEngine.frameSlice`; ticked from `MinecraftMixin.apex$afterPresent`.
Not touched: video options, render distance, game rules.

## Build df: SECTION LOD (far detail reduction, zoom-safe)

`misc/SectionLod.java`, hooked into `ChunkBuilderMeshingTask` (1.8+ branch) and `the terrain engineWorldRenderer.drawChunkLayer`.
A section built farther than `lod.sectionBlocks` (112, capped at 70 % of the render distance, min 48) from the camera
leaves out thin small blocks: plants and crops, sugar cane, torches, rails, ladders, redstone dust, cobwebs. Cubes,
liquids, slabs and stairs are untouched. Reduced sections go back to full detail through the normal rebuild queue when
the camera is within (far - 24) blocks, 6 per frame x Cadence scale. **Zoom**: detected from the projection matrix
(`m11 > 1.3 x slow baseline`), works with any zoom mod and FOV; while zoomed no section is built reduced and all
reduced ones are rebuilt at 24 per frame x scale. Switch: `lod.section=false` (everything is rebuilt to full detail).
Log: `section lod: ...` every 10 s. Not done yet: async tick offload.

## Build di: still armor stands
Stationary armor stands (age 40+, no vehicle/rider, no movement or turn) run their client tick every 2nd tick instead of every tick (config `entities.fastStands`). Based on FastProf: 1600 stands cost ~18-84 ms/frame; the tick share was ~0.8%, the rest is the batched draw path.

RENDER SCALE and the temporal upscaler (build dh) were removed again: the world is always drawn at native resolution.

## Build dk: plane-coherent entity frustum test
The entity visibility test remembers, per entity, the frustum plane that rejected it last and tests that plane first (plane coherence, the temporal half of Sykora/Jelinek plane masking, see Cesium "Fast Hierarchical Culling"). Results are identical to before; culled entities usually cost one plane evaluation instead of up to six. Motivation: Visibility.defaultTest was ~8% of entity-pass samples in FastProf.

## Build dl: LEGION capacity
FastProf showed armor stands still reaching the CPU draw path (EntityEngine.draw) in a scene with ~1,600 of them: LEGION queued at most 2,048 entities and 1M floats of records per frame, the rest fell back. Limits are now 8,192 entities and 2M floats per ring slot (8 MB x 3 slots, persistent). This is the "one instanced draw, per-instance matrices" technique from the Light Acorn write-up, which LEGION already implements.

## Build dm: cheaper Hi-Z (terrain GPU time)
FastProf: terrain GPU cost was 1.0-2.0 ms per frame at only 9-35k triangles, so it is fixed pass overhead, not geometry: every hooked pass copied the full-resolution depth buffer and ran one reduce dispatch plus a barrier per pyramid level (about 10), and the cutout passes did that again after the solid pass. Now (1) cutout passes reuse the pyramid built in the same frame by the solid pass (phase 1): it was reduced from less geometry than the depth buffer holds later, so its depths are farther or equal and it can only cull less, never wrongly (reuse requires the same frame, view-projection and viewport); (2) the pyramid stops at about 8 texels (3 fewer tiny dispatches per build). Culling results for the solid pass are unchanged apart from the coarser top levels.

## Build dn: fewer driver round trips in the terrain hook
The viewport is read once per frame instead of per terrain pass, and glGetError is polled only during the first frames (the GPU-draw hook still switches itself off on an error there) instead of every pass of every frame.

## Build do: hitchless class loading, firework budget, no terrain passes when empty
- `ClassPreload` (`preload.classes`, default on): a low-priority thread loads (does not initialise) every class of this mod, the previous terrain renderer and the game client/entity/world/block packages during the title screen, skipping Mixin packages, and initialises a short list of pure-library classes (JOML MemUtil, fastutil LongSets, Netty allocator/recycler) whose static initialisers appeared in FastProf hitches (374 ms at world join, 230 ms at the server list).
- `FireworkStarterMixin` (`particles.fireworkBudgetMicros`, default 6000, 0 = vanilla): firework starters share a per-tick time budget; the first always runs, the rest wait a tick. FastProf showed 30-37 ms ticks (4,000 spark entities) in a firework show.
- Terrain hook: when no region has any geometry, no depth copy, pyramid or dispatch runs (0.44 ms of GPU was spent per frame with nothing to draw).
- FastProf 6.0 suite: also tests the terrain settings (prepass off / always / from 15k triangles, raster occlusion) and reports terrain GPU ms per variant.

## Build dp: F3 overlay
The the terrain engine F3 lines are rebuilt 4 times a second; the per-frame JMX non-heap memory query was ~1% of the render thread with F3 open (FastProf stacks). Whole F3 overlay was 7.5% of render-thread samples, mostly other mods (Reflex latency lines, AxolotlClient) and text drawing.

## Build dq: terrain tuner
`TerrainTuner` measures the terrain pass with GL timestamp queries (read back 2+ frames later, no stalls) and interleaves four configurations frame by frame: Hi-Z on/off x depth prepass on/off. After 20 rounds it holds the cheapest one for 10 s (only if it beats the default by 5 %), logs the result ("Terrain tuner: ..."), then re-probes so the choice follows the scene. Hi-Z off = new cull mode 3 (frustum + facing only; no depth copy, pyramid or occlusion test). Config: `terrain.autotune` (default true). Any GL error disables it and restores defaults.

## Build dr: class preload fix
ClassPreload called methods on the loader's package-private implementation classes (IllegalAccessException, 0 classes preloaded in dq). It now looks the methods up on the public ModContainer / ModMetadata interfaces.

## Build ds: hitches and per-frame query cost
- Vanilla `RenderChunk.glTransform` (a modelview matrix with a glGetFloat read-back per chunk slot, about 4600 slots, 23k matrix ops, 30-45 ms) no longer runs when `world.noChunkLists` is on; it only served the vanilla display lists. This was the world-join / chunk-builder-rebuild hitch.
- the terrain engine's per-pass TIME_ELAPSED queries ran every frame (4 passes); they now run only while F3 is open. The terrain tuner reports terrain GPU time (Phases.setGpu) from its own timestamps.
- The tuner only issues timestamps on probe frames (about 90 frames per 20 s hold).

## Build dt: in-game settings page
(Superseded by the settings screen of build 247, dev.apex.ui.SettingsScreen.) The "Performance Engine" tab of the old video settings screen with the options people change, in five groups (terrain, entities, GUI and text, frame smoothness, audio). Tick boxes and sliders edit the same values as config/apex.properties; ApexConfig.apply() syncs the terrain flags and writes the file. Options read only at startup carry the "requires restart" flag.

## Build du: renamed to Nyxel
Mod name Nyxel, id `nyxel`, version 1, jar `nyxel-mc*.jar`, F3 line "Nyxel Renderer". The old CAPEX name is gone from docs and metadata. Internal package names (dev.apex) and config file (config/apex.properties) are unchanged.

## Build dv: no hooks into other mods
Removed: the Reflex glFinish-to-fence patch (ReflexClientMixin, `reflex.fence`), the AxolotlClient crash guard in `doAttack`, and the FastProf probe bridge (`Fp` and its 26 call sites). Nyxel now contains no code that targets another mod. The leftover `reflex.fence` key in an old apex.properties is ignored.

## Build dw: old-animations crash guard restored (conditional)
The `doAttack` no-target guard is back, but only acts while `axolotlclient-oldanimations` is installed (checked once at class load). Without that mod it does nothing.

## Build dx: Reflex fence restored (inactive without Reflex)
`ReflexClientMixin` and `reflex.fence` (default on) are back. The mixin targets Reflex's class by name, so it is never loaded and does nothing when Reflex is not installed.

## Build dy: extra switches and credits
- Settings page (and apex.properties keys): per-category texture animations (water, lava, fire, portal, other, master), particles (master, block break, block mining, and a percentage per group: smoke, flames, explosions, water, rain splashes, redstone, crits, other), sky (sky, stars, sun, moon, clouds, rain and snow), and a frame limit while minimised (`fps.minimized`, default 4 as before).
- Mechanics: animations freeze on their current frame (TextureAtlasSprite.tick gate); particles are dropped in WorldRenderer.tryAddParticle by type id (the one path every world particle takes); sky/cloud/weather toggles hook the existing sky, cloud and rain renderers.
- CREDITS.md and licenses/ added; the Reese's Sodium Options MIT notice ships inside the jar (licenses/rso.txt).

## Build dz: config renamed
Settings live in `config/nyxel.properties` (was `apex.properties`) and the texture list in `config/nyxel-textures.txt`. An existing `apex.properties` is read once, written out as `nyxel.properties` and renamed to `apex.properties.migrated`. The logger and the log lines say "Nyxel". Internal package and class names (`dev.apex`) are unchanged.

## Build ea: the settings screen exists
Cause of "no video settings": the Ornithe module never had a screen. The page was registered on the terrain engine's option controller, but nothing on 1.8.9 ever opened that controller (Forge 1.12.2 has `the terrain engineVideoOptionsScreen` and a hook on the options menu; Ornithe had neither).
Now: `OptionsScreenMixin` replaces vanilla's "Video Settings..." button (id 101 in the Options menu) with `NyxelOptionsScreen`, a Screen that hosts the Sodium-style controller. Tabs: General (render distance, brightness, GUI scale, fullscreen, VSync, frame limit, view bobbing), Quality (fancy graphics, clouds, particles, smooth lighting) and Performance Engine (everything Nyxel adds, including the animation, particle, sky and minimised-FPS switches). The language file is `assets/nyxel/lang/en_us.lang`. Compiled only for 1.8.9 (excluded for the other Ornithe targets).
Left out for now: the terrain engine's own Performance and Advanced pages (their options are not wired to the Ornithe renderer yet), mipmap level, entity shadows.

## Build eb: renderer settings wired, more options
- New Performance tab with the the terrain engine renderer settings that the Ornithe renderer now reads (stored in `config/nyxel-options.json`, loaded by `the terrain engine.options()`): chunk update threads, always defer chunk updates, fog occlusion, translucent face sorting (applies after restart). Defaults equal the previous hardcoded values (threads auto, defer on, fog occlusion on, sorting on).
- Quality tab: entity shadows (the unnamed boolean `f_15580670` in GameOptions, i.e. vanilla's entityShadows) and mipmap levels (apply sets the block atlas mip level and reloads resources).
- Not added: the terrain engine's Advanced page (its only option, CPU render-ahead limit, is replaced by Nyxel's own frame pacing), compact vertex format, weather/leaves quality, biome blend and chunk fade-in (the Ornithe renderer has no hook for them yet).

## Build ec: jar names
The Ornithe 1.8.9 build now produces `nyxel1.8.9.jar` and `nyxel1.8.9-sources.jar` (archive version dropped from the file names). The intermediate remapped jar is `nyxel1.8.9-thin.jar`; it is not the one to distribute.

## Build ed: version 1.8.9
The mod version is now `1.8.9` (was `1`; the `2.5.0-dev` that appeared in older builds came from upstream's `project_base_version` and is no longer used anywhere). The jar is copied to `build/libs/1.8.9/nyxel1.8.9.jar`. Any `build/libs/2.5.0-dev/` or `build/libs/1/` folder is a leftover from earlier builds.

## Build ee: repository cleanup
Removed everything the 1.8.9 build does not use: the `modern`, `forge122` and `forge1710` modules, the TauGradle/MDG plugin, `mapping-patches`, `idea`, `scripts`, upstream's CONTRIBUTING.md and CLAUDE.md, the stale `ornithe/versions` folder, `common`'s JMH benchmarks, tests and Maven publishing. `settings.gradle.kts` now defines only `:common` and `:ornithe` (version 1.8.9 only): `./gradlew :ornithe:1.8.9:assemble`. The root project is named `nyxel`. Design notes and this log moved to `docs/`. The README is Nyxel's own.

## Build ef: thrown items visible again
Report: eggs and other thrown items were invisible. `ProjectileRendererMixin` replaced vanilla's draw for every `ProjectileRenderer` (snowball, egg, ender pearl, potion, experience bottle) with a display-list record/replay, written in build bb and never run in game. The saving was close to nothing (a handful of thrown items on screen at a time), so the mixin is removed and those entities draw through vanilla's own code again (the item model itself still goes through `ItemModelListMixin`). If thrown items are still invisible with this build, the cause is elsewhere (entity culling or the entity light cache are the next suspects); send `logs/latest.log`.

### Build eg

Thrown items (eggs, snowballs, pearls, potions) were invisible. The build ef answer (removing `ProjectileRendererMixin`) is reverted; the cached path stays and the fault in it is fixed. A recording opened by `Props`/`StillCache` could capture a `glCallList` of an item model list owned by `ItemModelListMixin`; when that mixin rebuilt or flushed its lists (resource reload, 1536-model cap, circuit breaker) the recorded list called deleted or reused list names and drew nothing. Fixes: `ItemModelListMixin` now draws raw quads while a `StillCache` recording is open (recordings are self-contained and no longer abort when an item list would compile), and its `apex$flush()` calls `StillCache.reset()`. `ProjectileRendererMixin` logs `DIAG thrown items: ...` in `latest.log` showing whether the replay or the live path ran. If items are still invisible, send `logs/latest.log` (next suspects: entity culling, entity light cache).

### Build eh

Video settings: new Extra tab with Dynamic FOV (off holds the FOV multiplier from sprinting, speed effects and bow drawing at 1, so the FOV slider value is always used) and Player Hurt Camera (on by default; off cancels the damage jolt and tilt, the death tilt is kept). Both are stored in `config/nyxel-options.json` (`extra`: `dynamicFov`, `hurtCamera`), implemented in `CameraEffectsMixin`. The Performance Engine tab is now added by `NyxelOptionsScreen` directly instead of through the event bus (it was registered at startup but did not show up); a failure in either extra tab is logged and does not hide the other pages. Also fixes the private-access errors in the settings screen (`MinecraftAccessor`).

### Build ei: FRAMEHOLD (terrain restored from a copy while the view is still)

`misc/FrameHold.java`, hooks in `WorldRendererMixin.render` (the terrain engine), `SkyMixin`, `CloudMixin`, `FrustumMixin`, `MinecraftMixin`; `TerrainEpoch` in the shared terrain code. Switch: `terrain.frameHold` (default true), "Frame hold" on the Performance Engine tab.

Technique: render caching by temporal coherence (Nehab et al. 2007, Scherzer et al. 2010 survey), in its exact form: no reprojection, a frame is reused only when it would be identical.

- While the view does not change, the sky, the clouds below the camera and the SOLID / CUTOUT_MIPPED / CUTOUT terrain layers are not drawn. After the cutout layer of a normally drawn frame the render target's colour and depth are copied to an off-screen framebuffer (one `glBlitFramebuffer`); on the following frames the copy is blitted back at the same point. Entities, block entities, particles, the translucent layer, weather, the hand and the HUD are drawn every frame and depth-test against the restored depth.
- A copy is valid only while all of these are unchanged: projection and modelview matrices (bit for bit, taken from vanilla's own per-frame read-back in `Frustum.compute`), interpolated camera position, fog colour, render target id and size, world, client tick (light map and texture animation are per tick) and `TerrainEpoch` (bumped on mesh upload, section removal, a new visible-section list, renderer reload). Resource reload and world change drop it. So a copy lives for at most one tick: 20 terrain draws per second while standing still, whatever the frame rate.
- A copy is taken only when the previous frame already had the same view and epoch, so a moving camera pays for the comparison only (no blit). Four copies in a row that were never reused (frame rate at or below the tick rate) pause copying for 240 frames.
- On skipped sky/cloud calls the GL state that `renderSky` / `renderClouds` leave behind is set by hand (blend function and enable, alpha test, fog, lighting, texture, depth mask, cull, colour). The terrain call still runs its light-map enable/disable; only `drawChunkLayer` is skipped. The End sky is not skipped (it is drawn and then covered by the copy).
- Off automatically: anaglyph, framebuffers disabled, chunk fade-in on, a GL error or an unexpected framebuffer binding during the first uses (logged as "Frame hold switched off: ..."). The copy assumes the vanilla render target formats (RGBA8, 24-bit depth); a depth blit between different formats raises a GL error and trips that check.
- Known difference from vanilla: the sun, moon, stars and clouds move once per tick instead of every frame while the view is still (under half a pixel per tick). Terrain pixels are identical. A chunk that finishes meshing while a copy is in use appears one or two frames later.
- No gain while the camera moves or turns. `SectionLod` and `TerrainTuner` advance only on drawn terrain frames.
- Log: `Active: frame hold ...` once, `frame hold: N terrain frames reused, M drawn and copied` every 10 s while it changes.

### Build ej: no driver read-backs in the terrain passes

Switch: `gl.noReadback` (default true).

- **Fog** (`fog/FogMirror`, `GlFogMixin`, `GLStateManagerFogService`): the terrain engine asked the driver for fog start, end, density, mode and enable with `glGet*` for every terrain pass of every frame (about five synchronous queries per pass, plus one per frame for the fog cutoff). The values are now recorded when the game sets them through `GlStateManager` and read from there. A value is used only after its setter was seen; every 2048th read is compared with the driver, and one mismatch (fog set with raw GL calls) switches the mirror off for the session with a log line. Start and end keep the integer rounding the old `glGetInteger` query applied, so the shader gets the same numbers as before.
- **Matrices** (`PrimitiveChunkMatrixGetter`, `the terrain engineWorldRenderer.drawChunkLayer`): projection and modelview were read back for each of the four terrain layers. The solid layer's read is now shared with the two cutout layers that vanilla draws directly after it with no matrix change; the translucent layer still reads its own. Four `glGetFloat` calls per frame instead of eight.
- Why: a `glGet` is answered synchronously; on drivers that run OpenGL on a second thread (Mesa glthread, NVIDIA threaded optimisation) each one waits for that thread to drain.

### Build ek: driver queries removed from the GUI, entity, label and block-entity paths

Switch: `gl.noReadback` (default true; `gl.assumeBindings` still governs the binding shortcuts).

- **`misc/MatrixMirror`, `GlMatrixMirrorMixin`**: a Java-side copy of the modelview matrix stack, kept from the arguments of GlStateManager's matrix calls (push, pop, loadIdentity, translate, scale, rotate, multMatrix, ortho, matrixMode). Calls that `ModelBatch` cancels are skipped the same way. Known from a loadIdentity in modelview mode until a pop below that level, an overflow or a matrix call during display-list compilation; unknown means the driver is asked. The first 512 reads and every 1024th are compared with `glGetFloat` (tolerance 1e-3 relative); three mismatches switch it off for the session with a log line. Used by `Legion` (was one `glGetFloat` per queued entity), `GuiEngine` (was one after every matrix change before the next recorded quad) and `LabelBatch.begin`.
- **`GuiEngine.begin`**: the 13 state queries per scope (HUD, screen) are answered from `LegionState` / `MatrixMirror` / the "nothing bound" assumption. The first 8 scopes and every 64th still query, compare and correct the mirror; three differences after warm-up end the shortcut. The end-of-scope check (5 queries) runs on those same scopes only.
- **`LegionState`**: now also mirrors the alpha test, the separate alpha blend factors and deleted textures, and restores its switches on `popAttributes` (glPopAttrib restores them in the driver behind GlStateManager's back).
- **`Bindings`**: `program()` and `clientTexture()` added (expected 0 / unit 0, audited every 512th call as before). `BeBatch`, `Decor`, `ChestBatch` (two queries per flush each) and `LabelGpu.draw` (three, plus two fog queries now read from `FogMirror`) use them.
- Left as they are: one-time queries at object creation, Legion's sampled self-check and glint texture matrix, `SectionLod`'s projection read (one per frame), `TerrainGpu`'s program/unit save per terrain pass (the terrain engine changes those with raw GL, which no mirror sees).

### Build em

ZEROPING (build el: socket options and the keep-alive latency meter) was removed again in full; no network code is changed by Nyxel beyond what earlier builds list.

### Build en: FRAMELEAN (fixed per-frame costs of the vanilla game loop)

Switch: `frame.lean` (default true). `misc/FrameLean`, two hooks in `MinecraftMixin`.

- **GL error polling**: vanilla's `logGlError` ("Pre render", "Post render") calls `glGetError` twice per frame, a synchronous driver query each time. Now every call is polled for the first 2000 calls, then every 64th. The error flag is sticky until read, so errors are still logged, up to 32 frames later.
- **Thread.yield()**: vanilla yields after every buffer swap. The call is redirected to nothing; with chunk-build and network threads runnable, a yield gives the render thread's core away for up to a scheduler slice.
- **Terrain modelview** (the terrain engine, `PrimitiveChunkMatrixGetter`): read from `MatrixMirror` instead of `glGetFloat` (follows `gl.noReadback`). Two driver queries per frame remain in the terrain passes: the projection matrix for the solid and the translucent layer.

### Build eo

With GL errors polled less often (build en), an old error from unrelated code could have been read by one of Nyxel's own first-use checks and blamed on it. `FrameLean.clearStale()` now empties the error flags right before each checked operation: `AnimGpu.frame` (first 6 uploads), `TerrainGpu.begin` (once per frame during the first 120 pyramid checks), `TerrainTuner.init`, `Legion.init` and `Legion.copy` (first copy per texture class). `LabelGpu`, `FrameHold` and `TerrainGpu`'s first cull already did this.

### Build ep: duplicate matrix read-back removed (vanilla `Frustum.compute`)

Vanilla reads projection and modelview from the driver in `Camera.setup` and again a few lines later in `Frustum.compute`. `CameraReadbackMixin` keeps the first read (`misc/CameraMatrices`), `FrustumReadbackMixin` hands it to the second when `MatrixMirror.ops` (a count of every GlStateManager matrix call) has not moved in between; otherwise the driver is asked as before. Identical numbers, two driver queries fewer per frame. Follows `gl.noReadback`.

### Build eq: terrain culling in one dispatch per pass (shared command storage)

`misc/TerrainGpu` (storage and cull stage rewritten), `TerrainDrawHook.indirectOffset`, `DrawCommandList.multiDrawElementsIndirect(long offset, ...)`, `DefaultChunkRenderer.renderHooked`.

- Before: every region batch owned three GL buffers (commands, bounds, visibility flags); each pass and phase did, per region, three `glBindBufferBase`, two uniforms and one `glDispatchCompute`. With R regions, four passes and two phases for the solid pass that is about 5R dispatches and 25R other calls per frame.
- Now: all batches live in three shared buffers. A batch is an index range (`base`, `count`) handed out by a first-fit range allocator with neighbour merging (64-item granularity; the buffers double with `glCopyBufferSubData` when full, starting at 32,768 commands). `prepare` only queues (offset, count, base) into a small list; `endCull` uploads that list and runs **one** dispatch for the whole pass. The shader gives every batch a fixed work span of 1,792 items (256 sections x 7 facings) and returns early past its real count.
- A new batch (the visible-section list of a region changed) is three `glBufferSubData` calls into the shared buffers instead of three buffer objects created and filled.
- Drawing is still one indirect multi-draw per region, now with a byte offset into the shared command buffer.
- The culling rules, the two-phase scheme and the visibility flags are unchanged, so the same commands are drawn as before. Failure handling is unchanged: any exception or first-use GL error switches the hook off and the terrain engine draws the pass.

### Build er: terrain draw loop trimmed (the terrain engine `DefaultChunkRenderer.renderHooked`, chunk shader interface)

- Per region and phase the GPU path made six driver calls: region-offset uniform, vertex array bind, indirect buffer bind, multi-draw, vertex array unbind, plus the section-age upload check. Now three: the vertex array is not unbound between regions (unbound once after the loop), and the hook binds the shared indirect buffer once per cull.
- `ChunkShaderInterface.setSectionAges(timestamp, loadTimes, newest)`: the "nothing is fading, uniform already says so" case is decided from `RenderRegion.getNewestSectionLoadTime()` instead of scanning the region's 256 load times, for every region of every pass (all three call sites).
- Not done (one draw call for the whole pass): it needs every region's vertices in one buffer and the region offset per draw command. With the terrain engine's arena that means copying the entire world's vertex data whenever the buffer grows, and either unordered compaction of the commands or a multi-draw over roughly 100,000 mostly empty records per pass. Without sparse buffers and `glMultiDrawElementsIndirectCount` on the target driver it is likely slower than three calls per region.

### Build es: first build written against a real run of the mod (profile and log of build er)

Build er was profiled on the target machine (Mesa 26.2 zink on RADV, RX 6600, 4 cores): 568 fps average, 181 fps in the heaviest 15 s. What the run showed, and what this build does about it:

**Where the frame goes.** Average frame 1.76 ms: 1.19 ms of work on the render thread, 0.47 ms in the buffer swap (constant, unrelated to anything drawn; R² 0.02 against every counter), 0.10 ms after it. Of the work: entities and block entities 0.43 ms, GUI 0.18, terrain 0.135 (setup 0.036 + draw 0.099), the rest spread thin. In the heaviest window the work is 4.73 ms and entities are 3.70 ms of it: 283 armor stands at 7 µs (1.86 ms) and 37 zombies at 27 µs (1.02 ms). All of the terrain engine's terrain code on the render thread is 4 to 8 % of a frame, so no terrain rewrite can move the frame rate by more than that.

**LEGION never drew anything on this driver.** The log reads `legion: 0 entities ... not taken: 46303 mesh/skin` every ten seconds, after `texture copy into a 64x64 array failed`. Cause: the game creates its textures with the unsized internal format `GL_RGBA`; Mesa keeps that name and refuses `glCopyImageSubData` between it and the `GL_RGBA8` arrays LEGION allocated (`GL_INVALID_OPERATION`). Every skin was therefore rejected and every model went through the CPU engine, one draw each.
- `misc/TexCopy` (new): `toLayer` and `toBound` try the image copy and, when the driver refuses it, copy through a read framebuffer (`glCopyTexSubImage3D` / `glCopyTexSubImage2D`), which converts between any two colour formats. The mode is decided once and logged.
- `Legion.layerFor` / `newClass`: a texture class now includes the internal format, and the array is created with the game texture's own format (`glTexImage3D` with `GL_RGBA`, one level) so the image copy is legal; `copy` goes through `TexCopy`.
- `Legion.tryQueue` returns false while a display list is being recorded (`StreamVbo.compileDepth > 0`): a queued model is drawn later, so it would be missing from a still-player, NPC-pose or TABLEAU list. This could not show up before because nothing was ever queued.
- `Legion.flush` sets the state each pass was queued under (base pass: no blend, depth LEQUAL with writes) and restores depth, blend switch and both blend factor pairs exactly (`glBlendFuncSeparate`); it used to draw the base pass under whatever the block entities left.
- `StillCache` replays now bring `LegionState` up to date as well (`LegionState.snapshot` / `put`): a replayed list runs none of the GlStateManager hooks that feed it.

**GPU animated textures were off** (`Animated textures on the GPU switched off (GL error 1282)`): same cause. `AnimGpu` creates its helper texture with the atlas's internal format and copies through `TexCopy.toBound`.

**TABLEAU: armor stands as retained draws** (`misc/Tableau`, `StillCache.wholePlan/wholeReplay/wholeRecord/wholeFinish`, `ArmorStandHolderMixin`, `LivingEntityRendererMixin.apex$tableau`). Switch `entities.standCache` (default true), "Armor stand cache" in the Performance Engine tab.
- A stand whose look signature (yaw, pitch, six pose rotations, size/visibility flags, five equipment slots by item, damage and NBT content) has been unchanged for 20 frames is recorded once: the normal render runs at the origin inside a matrix holding the stand's position (the pattern placed skulls and signs already use), into one compile-and-execute display list. Afterwards a stand is `bindTexture(0)`, push, translate, `glCallList`, pop, name tag. Position and light are not in the list, so moved stands and changing light keep it.
- Normal path instead: hurt, burning, half-visible stands, enchanted equipment, a look that changed in the last 20 frames, the outline pass.
- At most three recordings per frame; lists live 12 to 18 s (staggered per stand) and are freed 600 frames after the stand was last drawn.
- A recording is kept only if it is still the open one when the render returns and the modelview stack depth is what it was before (`GL_MODELVIEW_STACK_DEPTH`); otherwise the list is deleted. `apex$lodEnd` now calls `StillCache.endLayers()` and `Props.done()` closes only its own recording: both used to close whatever was open, which would have cut a whole-stand list off before its final `popMatrix`.
- `bindTexture(0)` before the cache check: the texture the previous entity left bound was the one piece of mirrored state that differs from frame to frame at that point. `FastLayers.heldBegin` does the same for held and worn items by binding the block atlas first (what the item draw does first anyway).
- Log line every 10 s: `tableau: N stands replayed, N recorded, N drawn normally (state differed: Class.field), N waited for recording budget, N recordings aborted`.
- A mismatch counter is now consecutive (reset by every successful replay) for all `StillCache` entries: a list used in two alternating states keeps serving one of them instead of being thrown away and blocked for 120 frames.

**Terrain tuner.** The log shows the tuner measuring Hi-Z off at half the GPU time (0.28 vs 0.54 ms, 0.16 vs 0.32 ms) and then `Hi-Z on ... n/a n/a n/a n/a`: a probe during frame hold measured nothing and `evaluate` fell back to the default. A probe with fewer than two measured configurations now changes nothing and is repeated after 3 s; a new choice replaces the current one only when it is 5 % better than the current one (it used to be compared with the default).

**GUI mirror.** `GUI engine: the state mirror differed from the driver three times` now lists the differing values (driver/mirror) so the cause can be read from the next log.

Checked: all changed files type-check against Feather-named 1.8.9 sources with stubbed libraries. Not run.

### Build et

Build es log: TABLEAU recorded stands and then refused the replay (`0 replayed, 281 recorded, 1662 drawn normally`) because the current colour (`GlStateManager$Color.r`) or the blend factors (`GlStateManager$Blend.dfactorRGB`) differed from the recording. `Tableau.begin` now sets white and blend factors 770/771/1/0 before the cache check, next to the texture binding. LEGION (20,000 to 100,000 models per 10 s, 0 mismatches), GPU animated textures and the terrain tuner worked in that run.

### Build eu

The build es stack profile put 7.7 % of the render thread inside `glClientWaitSync` in `Legion.flush`, the wait for the entity ring region of three frames ago. That fence is almost always signaled; the call used the flush bit, which on Mesa zink submits the command stream mid-frame each time. It now polls first (no flush, no wait) and only does the flushing wait when the fence is still pending. Also found while reading the profile: the report's "terrain GPU ms" averages only frames where terrain is drawn (Frame hold reuses the rest, about 89 % of frames), so it overstates terrain's share of the frame.

Checked: type-check of `Legion.java`. Not run.

### Build ev

NUKE: a lowest-detail preset (`nuke.enabled`, default off, tick at the top of the Nyxel video page). While on it forces, in memory only: Legion LOD 16 blocks, section LOD 48, particle distance 16, player layer LOD 16, overlay LOD 6, particles at 25 % (rain splashes off), clouds, weather and texture animations off. The file keeps the player's own values for those keys, also after nuke is turned off. Turning it on applies at once; turning it off needs a restart. Gains are the small LOD and particle costs, not a new renderer.

Checked: type-check of `ApexConfig.java` and `ApexOptions.java`. Not run.

### Build ew

NUKE (build ev) removed.

OVERDRIVE (`dev.apex.Overdrive`, `gl.overdrive`, default on). The build es stack profile has about 37 % of the render thread inside OpenGL calls other than the swap. Mesa can move that work to a driver thread of its own (glthread: each call is queued, the driver drains the queue while the game keeps going). Mesa enables it by itself only for an executable named `minecraft-launcher` (driconf, 2021, "+30 %"), and the FastProf report shows it was not set in this setup. A new `preLaunch` entrypoint sets `mesa_glthread=true` in the process's C environment with libc `putenv`, called through the Java foreign function API (the game runs on Java 25; reflection keeps the mod compiled for 17), before the window and GL context exist. It does nothing outside Linux, when the player already set `mesa_glthread`, or with `gl.overdrive=false`. Other drivers ignore the variable. The startup log has an `OVERDRIVE:` line with what happened; Mesa may also print "ATTENTION: default value of option mesa_glthread overridden by environment." to the console, which means it was off before.

Checked: the putenv call was run on this machine (Java 21 preview API path; getenv reads back `true` afterwards); type-check of the changed files. Not run in the game.

### Build ex

SYNCLESS, the companion of OVERDRIVE. With Mesa's GL thread on, every state query (glGet*, glIsEnabled) makes the game wait until the driver thread has worked through all queued commands. LEGION's flush runs after the whole entity pass and asked the driver about 20 values each time, and its mirror check queried 6 more values every 32 models. The flush now takes program, vertex array, array/storage/indirect buffer bindings and the active texture unit from `Bindings` (assumed, real query on every 512th call, trust dropped at the first difference), and cull, blend, depth func and depth mask from `LegionState`, which the mirror check validates. The mirror check runs for the first 64 models, then every 512th. Still read from the driver: fog switch/mode, alpha test/ref, and the four blend factors before the glint pass (the alpha factors in the mirror are known to be unreliable).

Checked: type-check of `Legion.java` and `Bindings.java` (only the known missing `ARBBufferStorage` stub). Not run.

### Build ey

HUD HOLD (`misc.HudHold`, `HudHoldMixin`, `HudBlendMixin`; `hud.hold`, default on; `hud.holdFps`, default 60, 10 to 240). The HUD walk was 13 % of the render thread in the build es profile (18 % with the debug screen open). The whole of `GameGui.render` now runs into an offscreen target with a transparent background 60 times a second; every frame the vignette and crosshair are drawn live (they multiply / invert the world and cannot be stored) and the picture is pasted with one quad. During a capture the alpha blend factors are forced to (ONE, ONE_MINUS_SRC_ALPHA) so the picture is premultiplied with real coverage; the paste uses (ONE, ONE_MINUS_SRC_ALPHA). Redrawn at once when the hotbar slot, open screen, debug screen, hidden-HUD switch, perspective or window size changes. Below about 96 fps (1.6 times the hold rate) the HUD is drawn normally. The open screen is not part of it.

Known limits: a HUD element that needs the world behind it (other than vignette and crosshair) or a stencil buffer will draw wrongly in the picture; a mod that replaces the vanilla crosshair inside `GameGui.render` loses it to the vanilla one. `hud.hold=false` turns it off.

Checked: type-check of the new and changed files. Not run.
