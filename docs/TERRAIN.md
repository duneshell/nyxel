# Nyxel terrain engine

Original code, GPL-3.0-or-later. Everything is under `ornithe/src/main/java/dev/apex/{terrain,mc,lod,ui}`.

## Near terrain (`terrain`, `mc`)
- **Meshing**: worker threads (`Nyxel-Mesh-n`) turn 16³ sections into quads through `McHost`; `Merge` greedily joins equal faces
  (tile-repeat encoded in the alpha byte, `textureGrad` in the shader), `Extents` tracks bounds.
- **Storage**: one arena of 32-quad pages with a page→origin table (`Arena`), 16-byte vertices, 64-byte quads, filled through a
  persistent-mapped, fenced upload ring (`Staging`, `GL_ARB_buffer_storage`).
- **Draw**: vertex pulling from the arena; with OpenGL 4.3 a compute pass culls per section (frustum, facing, Hi-Z against the
  last frame's depth pyramid) and writes indirect commands drawn by one `glMultiDrawArraysIndirect` per layer; without it the CPU
  builds a `glMultiDrawArrays`. Translucent sections are CPU-sorted and re-sorted when the camera moves.
- **Hitches**: `HitchTerrain` redraws the same arena on the present thread while the game thread is stuck.

## Distant terrain (`lod`)
- **Data**: when a client chunk loads or unloads, `mc.Surface` samples its 256 columns (highest solid block, liquid above it,
  colour) into `lod.Store`. Level-0 tiles are chunks; tiles of level 1–4 (cells of 2–16 blocks) are sampled from level 0.
- **Mesh**: `lod.Mesher` builds height-field tiles on one thread: merged top quads, water quads, walls where a neighbour is lower.
- **Draw**: all meshes live in one 160 MB buffer (`Heap` allocator); each frame the visible tiles of five rings are collected
  (frustum-tested), and one `glMultiDrawArraysIndirect` draws them with the tile origin taken from `gl_DrawID` (GLSL 4.60).
  The shader discards fragments inside the real terrain's square, and the fog of both shaders is stretched to the range
  (`Fog.terrainEnd`) so the two meet without a seam.
- **Persistence** (`lod.Disk`): the store is saved per 32 x 32-chunk region under `config/nyxel-lod/<server>_dim<id>/` (heights as
  varint deltas, colours as a palette, deflated, written to a temp file and moved into place) every 30 s and on exit, and read
  back on a background thread when the world opens. If six of the last eight freshly loaded chunks disagree with the stored data
  by at least half their columns, the data belongs to another world and is dropped.
- **Seamless inner edge**: the distant rings start where the loaded square ends (checked ring by ring every 32 frames), so a
  server that sends fewer chunks than the client asks for leaves no hole.
- **Batch cache**: while the camera, matrices and tile set are unchanged, the indirect-command and origin buffers are reused and
  nothing is collected or uploaded.
- **Limit**: the client only ever sees chunks the server sends, so the distant terrain covers places loaded in this or an
  earlier session. Distant tiles are occlusion-culled on the CPU with an azimuth horizon (`lod/Horizon.java`): tiles are taken nearest first, each complete tile raises the horizon in the angles it fully covers, and a tile whose highest point stays under that horizon in every angle it spans is skipped. It is conservative, so the picture is unchanged (`lod.occlusion`).

## GPU meshing (`terrain/GpuMesher.java`, `terrain/GpuClasses.java`, `mc/McHost.java`)
Plain opaque cubes (stone, dirt, grass, ores, ...) are meshed by a compute shader (OpenGL 4.3 and 4.4, `terrain.gpuMesh`):

1. A build thread classifies each block: full opaque cube, solid layer, vanilla class, default face rule, no offset, and a model
   whose six faces are one or two full quads (two for grass: top and overlay). Each distinct baked model becomes a *class* with
   its quad templates (the model's own 28 vertex ints, so vertex order and shade come straight from the game).
2. The thread leaves those blocks out of the CPU mesh and exports the 20x20x20 cells around the section (packed light, opacity,
   translucency, ambient-occlusion factor, class, tint colour). It counts the visible faces per facing with the same rule the
   shader uses (neighbour is not an opaque cube).
3. On the render thread the counts reserve exact room in the arena and the cells are written into the staging ring. All sections
   installed in one `upload()` (up to 24) share one dispatch, one barrier and one zeroing of the counters
   (`glClearBufferData`); the cells reach a cell buffer allocated once by a GPU-side copy. The shader runs vanilla's
   smooth-lighting maths (corner light blend, AO averages, the translucent-neighbour fallbacks), tints, packs the quad in the
   arena format and writes it in place. Nothing is read back. The result is a *twin* section at the same origin.
4. The mesher program is checked once when it is created. After that a Java exception is the only failure signal (there is no
   `glGetError` on the per-section path); one switches GPU meshing off and the affected sections are built again entirely on the
   CPU. A full arena (above 60 %) leaves cubes to the CPU mesher. Anaglyph mode and blocks with custom light, offsets or face
   rules stay on the CPU.

The shader is checked against vanilla's code path (`AoMath` + `Mesh.push`) on random worlds, smooth and flat lighting, tinted
and two-quad faces, and in batches of several sections: the output is bit-identical. Limits: GPU quads are not greedy-merged (the
CPU path merges flat areas), which is why the arena headroom guard exists, and non-cube blocks, liquids and translucent layers are
still built on the CPU.

## World snapshot, failures, uploads (`mc/WorldSnapshot.java`, `terrain/Staging.java`, `terrain/Terrain.java`)
- **Workers never touch the world.** When a section is queued the render thread copies what meshing needs: block state ids of
  the section plus a one-block border (20x20x20, the `BlockMesh.cellIndex` layout), block and sky light, the biome ids of the
  3x3 columns, and creates the block entities of the blocks that have one (`hasBlockEntity()`; a section whose scan found none is
  not scanned again until a block changes in it). The arrays are pooled and copied with `System.arraycopy` from the chunk
  section's own arrays; an empty section costs almost nothing. The worker meshes a read-only `WorldView` over that copy.
- **A failed build keeps the old mesh.** The section is tried again after 4, 8, 16, 32, 64, then 120 frames; after eight failures
  in a row it is built without the GPU mesher. The first failure of a section is logged, the rest are counted in the 10-second line.
- **Uploads never wait.** Meshes and sorted translucent quads go through a persistently mapped ring (8 MB, grows once to 32 MB)
  and a GPU-side `glCopyBufferSubData`. When the ring is full the call returns "full", `upload()` stops for the frame and the
  result is offered again first thing next frame. The ring only releases ranges whose fence has passed (a poll with timeout 0).
  The draw tuples and slot origins use the same ring; when their buffer must grow a new buffer is filled first.
- **Pages are not reused at once.** A released page stays out of the free list for four frames and until the frame fence has
  passed; arena growth keeps the old buffers and textures for the same time. While the present thread draws a `Snap`
  (`Snap.acquire()`/`release()`), nothing is freed at all.
- **Chunk bursts.** A chunk arriving only dirties the neighbouring sections that have been meshed or are queued with their copy
  already taken; a first build waits up to 250 ms for its neighbours.

## Translucent sorting
A visible translucent section whose quads were sorted for a camera more than one block away gets a sort job (nearest sections
first, at most four jobs per worker in flight). The worker sorts a copy of the section's translucent quads; the render thread
copies the result into the arena through the staging ring when it arrives (about one frame later) and drops it if the section
was rebuilt meanwhile. Until then the previous order is drawn. The order is by distance to the camera position only: turning the
view without moving does not change it, which is exact for a distance key.

## Visibility for entities and block entities
After culling phase 1 of the solid layer the visibility stamps (`visA`/`visB`) are copied on the GPU into a persistently mapped
read-back ring of four entries, each marked with a `FrameFence` mark. Each frame the render thread reads the entries whose fence
has passed (never waits), oldest first. A slot's mask keeps one bit per entry read; a section counts as visible when it was
visible in any of the last three entries. `Terrain.blockEntities` skips sections hidden that way, `Renderer.entityVisible` (called
from `Visibility.test`) does the same for entities by the sections their box covers. Always drawn: the player, what the player
rides and anything riding with them, anything within two blocks of the camera (entities) or 24 blocks (block entities), anything
in a section without a solid mesh or slot, and everything while fewer than three entries have been read or the CPU path draws
(there the frustum test is the visibility). The result is two to three frames old. The frustum planes the block-entity test uses
are those of the last terrain draw and are taken relative to the position that draw used (the eye position was compared with
planes built from the feet position before).

## Hitchless and BeamGame
The present thread redraws the terrain from a `Terrain.Snap` (origins, pages and per-facing ranges of every live section,
including the GPU-meshed twins, which carry valid 28-entry range arrays) with the arena's own buffer textures and the same shader
plus a hole test. A `Snap` stays valid while it is used: `Arena.pin()` holds back every free and every buffer deletion, pages are
reused four frames after their release at the earliest, and a grown arena keeps its old buffers. `Tap.section` tells the voxel
world which sections were rebuilt or removed (twin-only sections included).

## Multiplayer: map changes and chunk bursts
- **Stored distant terrain is checked before it is drawn.** Tiles read from disk are *stale* until a freshly loaded chunk in
  their region (32 x 32 chunks) matches what was stored; that confirms the region and its eight neighbours. Two contradicting
  chunks in a region drop that region's stored tiles. A server that swaps maps (lobby, minigames) therefore never shows the old
  map as ghost terrain, whether the new map reuses the coordinates or sits somewhere else, and returning to a known map brings
  its tiles back as soon as its first chunks match (`lod/Store.java`, `Lod.vote`). Edge case: a different map within one
  region of a confirmed one is not told apart until a chunk there loads.
- **Chunk bursts are meshed once and in a sensible order.** A section of a chunk that just arrived waits up to 250 ms for its
  four neighbour columns (instead of being built again as each neighbour shows up); sections near the camera never wait.
  Build order is nearest first with what is behind the camera after what is in front (`Terrain.prio`, `Terrain.releaseHeld`).
- Already present before this: network-thread chunk unpacking (`ChunkDigest`), entity instancing (`Legion`) and asynchronous
  entity/block-entity visibility culling (`CullEngine`).

## Not included
Chunk fade-in is not implemented. Mesh shaders are not used (vendor-specific).
