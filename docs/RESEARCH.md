> **Historical notes.** This file was written during the earlier builds that still used a third-party terrain renderer; the terrain parts of it no longer apply. See `docs/TERRAIN.md` for the current terrain engine.

# Optimisation techniques: what exists, what Nyxel does with it

Compiled from: NVIDIA/AZDO "approaching zero driver overhead" material, RE Engine and Capcom GPU-driven renderer write-ups, the ImmediatelyFast and Lunar Client "Turbo Entities" pages, and general engine-optimisation guides (links in the build notes). Status: **done** = in Nyxel, **db** = added in build db, **no** = evaluated and left out, with the reason.

## Classic techniques (still work)
| technique | status | where / why |
|---|---|---|
| Static geometry in VBOs / display lists | done | chunks (the terrain engine), signs, chests, decor |
| Redundant state elimination, state sorting | done | GlStateManager cache, GuiEngine mirror; LEGION sorts by (pass, texture array, mesh) |
| Frustum culling, distance culling | done | `Visibility` (cheap distance test first) |
| CPU occlusion culling | done | the terrain engine section graph + Apex-Cull verdict in `Visibility` |
| Batching of immediate-mode draws (the ImmediatelyFast idea) | done | GuiEngine, LabelBatch, ChestBatch, BeBatch, ParticleEngine, ExplosionBatch |
| Depth pre-pass / early-Z | done | only when the last frame was heavy (build cw) |
| Level of detail | db | LEGION drops pants/sleeves/jacket of players beyond `entity.legion.lodBlocks` (40); `PlayerLod` tiers the animation rate |
| Temporal coherence | done + db | NPC tick skipping, frame-sliced light solve, F3 caches; build db memoises bone matrices within a frame (armour layers re-pose the same entity 4-6 times) |
| Lazy evaluation / caching of derived data | done | name tags, armour texture ids, F3 strings |
| Allocation avoidance (pooling, scratch arrays) | done + db | LEGION flush no longer allocates per frame |
| Asynchronous loading and decoding | done | SkinFast, TexturePredecode, SoundAsync, packet draining |
| Frame pacing | done | Pacer / Reflex sleep |
| Texture atlases | done | vanilla block atlas; LEGION uses arrays for entity textures |
| GL error checking off | done | vanilla only checks with `--checkGlErrors` (RunArgs.Display); nothing to remove |

## Modern techniques
| technique | status | where / why |
|---|---|---|
| Instancing + GPU skinning | done | LEGION |
| Vertex pulling from shader storage buffers | done | LEGION, TerrainGpu |
| Persistent mapped ring buffers with fences | done | LEGION (build da), label and indirect buffers |
| Multi-draw indirect, base instance | done | terrain, name tags, LEGION (one call per texture array and pass) |
| Texture arrays | done | LEGION (per size, filter, wrap) |
| GPU compute culling | partly | terrain yes. Entities no: the CPU already culls before posing, and an entity is ~300 vertices |
| Hi-Z occlusion culling | no | the depth pyramid costs more per frame than the vertex work of a few hundred 300-vertex entities; CPU occlusion already removes hidden ones before the pose |
| Bindless textures | no | Mesa zink support is unreliable; texture arrays already give one draw per size |
| Mesh shaders / meshlets | no | not in OpenGL 4.3 |
| Variable rate shading | no | not in the OpenGL 4.3 core; pixel-art content |
| Dynamic resolution, upscalers | no | would blur the pixel-art look; an opt-in could use the existing FBO later |
| Half precision data | no | records are bandwidth-trivial (a player is ~700 bytes) |
| Job systems, structure-of-arrays, SIMD | partly | light engine buckets are array based; the entity pose cannot be parallel because model instances are shared mutable state |
| Render-thread decoupling | no | needs a game-state snapshot; `MESA_GLTHREAD=true` gets part of it for free (try it) |
| Rendering straight to the window (no FBO + blit) | no | the blit is one call; drawing to framebuffer 0 touches post effects, screenshots and every mod that binds the main target |

## Second round: shipped games and Minecraft mods
Sources: Factorio Friday Facts #204 (software prefetching, shared animation offsets, entity size experiments), Adrian Courreges' DOOM (2016) frame study, the Entity Culling / Dynamic FPS / Lithium / Starlight / FerriteCore mod families.

| technique | origin | status | where / why |
|---|---|---|---|
| Update only what is active / asleep | Factorio, Lithium | done | `NpcCheck` (idle NPC ticks), packet drain budget, light solve only for queued cells |
| Software prefetch in the update loop (9-13 % in Factorio) | Factorio | no | not expressible in Java; arrays of primitives (LEGION records, bone arrays, light nibbles) give the hardware prefetcher sequential access instead |
| Share per-object state instead of copying it (one offset for all animations, 2 % in Factorio) | Factorio | done | LEGION: one mesh per model shared by all instances; skins in one array |
| Shrink objects to save bytes | Factorio | no | Factorio itself measured no gain |
| Async visibility culling by ray casting on a worker thread | Entity Culling mod | done | `cull.CullEngine` (entities and block entities, voxel opacity grid) |
| Occlusion results read a frame late, never stalling | DOOM (GPU queries) | done | the cull worker publishes a volatile flag per object, the render thread only reads it |
| Cache the static part, redraw only what moved | DOOM (shadow maps), Starlight | done | chunks, F3 strings, name tags, signs, chests; light solve touches only changed cells |
| Depth pre-pass then EQUAL shading | DOOM | done | terrain, only when heavy (build cw) |
| Streaming with per-frame upload budgets | DOOM (mega texture) | done | `AnimGpu`, `TaskBudget`, `LoadGovernor`, texture pre-decode |
| UI drawn separately from the world and batched | DOOM | done | `GuiEngine` records the GUI and draws it in a few calls |
| GPU particle simulation (compute) | DOOM | no | particles are batched on the CPU (`ParticleEngine`) at a few thousand per frame; a compute port needs the particle state on the GPU and costs more to maintain than it saves |
| One-pass post effects, half-resolution passes | DOOM | no | no post chain in 1.8.9 |
| Lower the frame rate when the window is in the background | Dynamic FPS | db (dc) | `fps.unfocused` (default 15; minimised 4) |

## Third round: Java-specific and GPU-vendor techniques
Sources read: "Dirty Java" (Game Developer), the JVM-Gaming "Taming Java GC" thread, NVIDIA's "OpenGL Performance" (GDC 2003, still the clearest list of what drivers like), the AZDO talk. Searched but not read in full: GPUOpen's performance pages, "FFM vs Unsafe" and the JDK 24/26 performance notes (inside.java).

### Java
| technique | status | where / why |
|---|---|---|
| No allocation in per-frame loops (no `+` on strings, no boxing, no temporary vectors) | done + dd | LEGION's texture table was a `HashMap<Integer, long[]>` (an allocation per entity); now an open-addressing int table. Scratch arrays instead of `new` in flush. |
| Pool or reuse direct buffers; never create them per frame | done | LEGION ring, mesh uploads, `GuiEngine`, `LabelGpu` |
| Unsynchronised containers on the hot path | done | arrays and identity maps on the render thread; the worker threads publish through volatile flags |
| Final classes, class-switch instead of virtual dispatch | done | `Visibility` classifies by entity class once |
| Mutable primitives instead of small value objects | done | bone matrices, light queue entries are packed longs |
| No finalizers or reference objects | done | none used |
| Do expensive set-up at loading, not in the first frame that needs it | dd | `Legion.warmup()` builds the shader, the 12 MB ring and the element buffer on the title screen |
| Escape analysis / scalar replacement | no | left to the JVM; code does not depend on it |
| Collect garbage during loading screens | no | ZGC collects concurrently; a forced collection would only add a pause |
| Vector API, FFM/MemorySegment | no | the Vector API is an incubator module that needs a launch flag; LWJGL 2 takes `ByteBuffer`s, so FFM adds nothing; `Unsafe` is already used for one-nanosecond field reads (`GlMirror`) |

### NVIDIA and AMD
| technique | status | where / why |
|---|---|---|
| Indexed draws, vertices shared through the post-transform cache | dd | LEGION meshes are 4 vertices per quad plus a shared 16-bit index buffer, drawn with `glMultiDrawElementsIndirect`; the skinning vertex shader runs 4 times per quad instead of 6 |
| Vertex size a multiple of 32 bytes, native types | dd | LEGION vertex: position, uv, packed 10:10:10:2 normal, bone byte, pad = 32 bytes |
| Batches of at least ~100 triangles; fewer draw calls and state changes | done | one multi-draw per texture array and pass |
| Persistent mapped buffers, no `glBufferData` per frame | done | LEGION ring |
| Compute per-object values on the CPU, pass as constants | done | bone matrices and modelview are built on the CPU; the shader only multiplies |
| Few lights (3 or fewer), no texgen, identity texture matrices | done | entity lighting is the two standard lights |
| Occlusion queries to skip invisible work | done | CPU ray casting on a worker thread (`CullEngine`), no GPU round trip |
| Depth-only first pass when shading is heavy | done | terrain prepass when the last frame was heavy |
| Sort opaque draws front to back | no | entities are tiny; terrain is drawn near to far by the terrain engine |
| Avoid `glGet*` | partly | removed from the entity draw (build cx) and the texture lookup; LEGION still reads the modelview once per entity (the driver answers from its own copy). Tracking it with a shadow matrix stack would save ~0.3 % and break on any raw GL matrix call |
| Driver-side threading | user side | `MESA_GLTHREAD=true` (Mesa) or `__GL_THREADED_OPTIMIZATIONS=1` (NVIDIA proprietary) before launch |
| Reflex, Anti-Lag style pacing | done | `Pacer` |
| `KHR_no_error` context | no | any GL error becomes undefined behaviour; vanilla emits a few harmless ones |
| Unified-memory and bindless extensions (NV), pinned memory (AMD) | no | not exposed by Mesa zink |
| DLSS / FSR / NIS, dynamic resolution | no | blurs a pixel-art game; FSR 1 (EASU/RCAS shaders) would also need a resizable main target, which every mod that binds it would see |
| Texture compression (DXT/BC) | no | block artefacts on pixel art; the 2003 advice was for bandwidth that today's GPUs have |

## Round 4 (build dg)

Sources read: Vercidium "Voxel World Optimisations" (meshing 5.15 -> 0.89 ms/chunk: flat power-of-two arrays, cached neighbour chunks, writing straight into the vertex buffer, no per-chunk reallocation), thenumb.at "Voxel Meshing in Exile" (8-byte vertices, instanced quads), nickmcd.me "Vertex Pooling" (persistent-mapped bucket pool 27-33 % faster meshing, one multi-draw-indirect 41 % faster, per-orientation back-face masking 23-36 % faster), hannomalie "squeezing MemorySegment" (precomputed segments, GC-free parallel ECS update, Unsafe ~10x MemorySegment in that workload), the Aokana paper (SVDAG LOD, tile Hi-Z with temporal correction), radfast's 1.8 allocation post (50-200 MB/s of garbage, GC is the stutter).

| Technique | Status | Note |
|---|---|---|
| Per-orientation back-face masking, multi-draw indirect, compact vertices, persistent-mapped pool | already in the terrain engine (facing-mask multidraw) / Nyxel | nothing to add |
| Flat arrays, neighbour caching, direct vertex writes in the mesher | done earlier (`BlockMesh` cell cache, `PlantMesh`) | |
| Voxel LOD / SVDAG / Hi-Z tiles | no | needs a second renderer for far terrain; section LOD (df) is the cheap version |
| Allocation is the 1.8 stutter source | no | diagnostic tools removed at the user's request |
| Archive.org copies of dead pages | blocked | the sandbox allowlist refused web.archive.org; not worked around |
