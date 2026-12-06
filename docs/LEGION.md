# LEGION: a GPU entity pipeline for Nyxel (design)

Status: built (Nyxel builds cy, cz, da): players and all engine models, glint, persistent ring, multi-draw indirect. Not built: compute culling, Hi-Z occlusion, worker-thread pose (see APEX.md build da). Numbers marked (measured) come from the build-cs FastProf run (154 k in-world frames, 89.8 k stack samples); numbers marked (estimate) are predictions to be checked with FastProf scopes.

## 1. What 1.8.9 does to draw one entity

Read from `LivingEntityRenderer.render` and `ModelPart.render` (1.8.9 source, Feather names):

1. Per entity: `pushMatrix`, `disableCull`, a dozen `translate/rotate/scale` calls to place and orient it, the animation (`setAngles`), then `renderHand` (the model) and `renderLayers` (armour, held item, cape, head item, each re-running the model with another texture).
2. Per `ModelPart` (a player has 7-12): `translatef(translate)`, `pushMatrix`, `translatef(pivot)`, up to three `rotatef`, `callList(part)`, children, `popMatrix`. The geometry is a display list compiled once per part (`ModelPart.compile`), so the CPU cost is not the vertices but the fixed-function matrix stack: ~10 GL calls per part per layer per entity. This is the 700 matrix ops and 1,000 state changes per frame seen in the busy scenes (measured).
3. Per entity: a texture bind through the resource manager (hash lookups), the lightmap on texture unit 1, hurt/death overlay set-up (`setupOverlayColor`: another texture unit), blend and alpha state, name tag.
4. Nothing is shared between entities: no instancing, no batching, no sorting by texture, so GPU state is rebuilt for every one.

Nyxel already replaced the biggest part of this (`EntityEngine`): the skeleton is flattened once, the pose is computed on the CPU, every vertex is transformed on the CPU into a client array, and the entity is one `glDrawArrays`. What remains per entity (from `EntityEngine.draw` and the stacks):

| remaining cost | evidence |
|---|---|
| CPU transform of ~290 vertices per player, copy into a FloatBuffer, upload through client arrays | `EntityEngine.draw/pose` 1,641 + 579 samples |
| two `glGetInteger` per draw (array buffer and client-active texture) to restore state | `GL11C.nglGetIntegerv` 670 samples, 0.7 % |
| one draw call, one texture bind, one state set per entity | `glDrawArrays` 3,120 samples (3.5 %), `glBindTexture` 601 |
| vanilla layers (armour, held item, cape) still go through the matrix stack | `renderLayers` 3,941 samples (4.4 %), `renderHand` 2,380 |
| vanilla block entities (beacon beams, signs not yet recorded, chests) | `renderBlockEntities` 3,929 (4.4 %) |

Entity rendering as a whole is 20.3 % of all samples (`renderEntities` 18,264), which is ~31 % of the time the render thread is actually working (the rest of the samples are waiting: buffer swap 21 %, Reflex pacing 12.5 %, parking 2.8 %).

## 2. What the rest of the frame is (measured)

| part | share of samples | state |
|---|---|---|
| waiting (swap 21 %, Reflex sleep 12.5 %, park 2.8 %) | 36 % | present cost; the GPU is 75 % busy, so partly real GPU work |
| entities + block entities | 20 % | **largest CPU item left** |
| client tick | 11 % (79 % of it light) | fixed in cu/cv |
| terrain (draw, culling, setup, frustum) | ~15 % | GPU-driven already |
| GUI | 7 % | hotbar item icons 2 %, OneConfig 1 %, scoreboard 1 % |
| FastProf itself | 2.4 % | fixed in 5.0.1 |

Average frame 2.2 ms, p99 11 ms (the p99 was the tick), 177 fps in the heaviest 12 s window (381 entities, 44 terrain commands, 2.0 ms terrain GPU).

Consequence: **no single change can multiply the average frame rate any more**; a perfect entity renderer is worth about 0.4-0.6 ms of a 2.2 ms frame in this lobby. What can still change by a large factor is how the frame *scales*: 100 or 500 players, holograms and NPC crowds, big item-frame walls. That is what 1.8.9 servers are known for and where the cost is per entity, so that is where the wonder weapon should aim.

## 3. What modern engines do (and what applies to a GL 4.3 target)

Sources: NVIDIA GPU Gems 3 ch. 2 "Animated Crowd Rendering"; NVIDIA GameWorks multi-draw-indirect sample; the AZDO ("approaching zero driver overhead") feature set.

| technique | what it is | applies here? |
|---|---|---|
| **GPU-driven rendering**: compute culling, indirect draws (`glMultiDraw*Indirect`) | the CPU stops issuing draws; the GPU builds its own command list | already used for terrain (`TerrainGpu`, `glMultiDrawElementsIndirect` in the stacks); not yet for entities |
| **Skinned instancing**: all bone matrices in one buffer/texture, per-instance offsets, the vertex shader skins | GPU Gems 3 drew ~9,500 animated characters with 160 draw calls instead of 59,726 (the non-instanced path), at 34 fps on 2007 hardware | **yes, the core of the proposal**: 1.8.9 models are rigid boxes on a bone tree, the easiest possible skinning |
| **Vertex pulling** (SSBO, `gl_VertexID`) | no vertex format, no VAO changes, any layout | yes (GL 4.3 SSBOs; compute dispatch is already used) |
| **Persistent-mapped ring buffers** | write per-frame data straight into GPU-visible memory, no `glBufferData` | yes (already used for the label and indirect buffers) |
| **Texture arrays / bindless textures** | one draw covers many textures | arrays: yes (every entity texture is small); bindless: optional, driver-dependent (zink support varies) |
| **Meshlets / mesh shaders** (Nanite-style) | cluster culling on the GPU | no: not in GL 4.3, and entity meshes are 300 vertices |
| **Temporal upscaling / frame generation** | render fewer pixels or fewer frames | a pixel-art game loses its look; at 390 fps pointless. Only as an opt-in later |
| **Render-thread decoupling / job systems** | game state snapshot, render on another thread | the right idea but a rewrite of the whole client; `MESA_GLTHREAD=true` gets part of it for free (not set in the cs run) |
| **Data-oriented update (SoA, parallel)** | animate thousands of entities on all cores | the pose math can be parallel because entities are independent; see phase 3 |

## 4. LEGION

**Idea**: an entity stops being "a sequence of GL calls". It becomes ~100 bytes of data in a buffer. A frame draws all engine entities with a handful of `glMultiDrawArraysIndirect` calls, and the GPU does the vertex work.

### Data

* **Model library (static, uploaded once)**: for every model class `EntityEngine` already knows (`Skel`), the rest-pose vertices of every box, each vertex carrying `(x y z, u v, normal, bone index)`, in one big shader storage buffer. A model is `(firstVertex, vertexCount, boneCount)`.
* **Bone buffer (per frame, ring)**: for every visible entity, one `mat3x4` per bone (48 bytes), written by the existing CPU pose code, which already computes each part's rotation and pivot. The pose chain (hierarchy) stays on the CPU: it is a few dozen multiplies per entity, the cheap part. Only the ~290 vertex transforms, the copy and the upload go away.
* **Instance buffer (per frame, ring)**: `struct { uint model, boneBase, texLayer, light; uint tint, flags; float yawSin, yawCos; vec3 origin; }` (about 48 bytes): model id, where its bones start, texture layer, packed block/sky light, hurt/death tint, flags (translucent, glow, baby, ...), position relative to the camera.
* **Texture array**: entity skins and mob textures are 64x32, 64x64, 128x64, 256x256 and so on. One `GL_TEXTURE_2D_ARRAY` per size class, a layer per texture, filled with `glCopyImageSubData` from the game's own texture when it is first seen (the `AnimGpu` code already does this kind of copy). Player skins are registered the same way when `SkinManager` finishes loading one; the existing "fast skin decode" path is the hook. Texture arrays work on every GL 3+ driver, no bindless needed.

### Frame

1. **Collect** (CPU, replaces `EntityEngine.render`): for each entity that passes the existing culling, write one instance record and its bones. No GL call. This is the only per-entity cost left, estimated at 1-3 us for a player (the pose math and ~600 bytes of writes).
2. **Optional compute pass**: frustum/distance culling and LOD selection per instance, writing an indirect command list (the same pattern as `TerrainGpu`). First version skips this; the CPU already culls with `Apex-Cull`.
3. **Draw**: per render state (opaque/cutout, translucent in vanilla order, emissive "eyes" layers, armour with glint), one `glMultiDrawArraysIndirect`. The vertex shader pulls the vertex, reads its bone, applies `origin + yaw * bone * vertex`, looks up the lightmap itself. The fragment shader samples the array layer, applies hurt tint and fog like the fixed-function path.

### What stays vanilla at first

Held items, block entities, items on the ground, projectiles, vehicles, name tags (already a GPU path), fire. They are drawn by their normal renderers, depth-tested, so ordering with LEGION is not an issue for opaque geometry. Translucent entities (slime outer layer, ghost-like) keep vanilla draw order inside their own pass.

### Parity risks (what has to be checked, with FastProf `capture` and screenshots)

* light level and smooth lighting on entities (sample the same lightmap, same coordinates);
* fog (linear/exp, same as the fixed pipeline), hurt/death flash, enchant glint (scrolling UV in the shader), leather armour dye;
* mipmapping and filtering of the skin textures (the array uses the same filter state);
* `mipmaps 0` and `mipmapAllBlocks`-style resource-pack texture settings;
* mods that hook entity rendering (AxolotlClient's old-animation mixins appear in the stacks: they wrap `ItemRenderer` and `LivingEntityRenderer`; LEGION must leave their hook points alone for the parts it does not replace);
* GL features: needs GL 4.3 (SSBO, multi-draw indirect, compute). The machine in the report has them (compute and multi-draw indirect are already running). Without them the current `EntityEngine` stays as the fallback, so nothing is lost on old GPUs.

## 5. Expected gain (estimates, to be replaced by measurements)

| scene | now | with LEGION |
|---|---|---|
| lobby, 250 entities | entities 0.55 ms | 0.15-0.2 ms (collect + 6 draws) |
| 500 entities (the heaviest window) | 1.3 ms | 0.3-0.4 ms |
| 2,000 entities (hub with holograms) | likely 5 ms+ | ~1 ms; CPU cost grows ~linearly but at 1-3 us/entity |
| average frame in the cs lobby | 2.2 ms | 1.7-1.8 ms (-20 %) |
| heaviest 12 s window | 177 fps | 250-300 fps |
| draw calls and GL state calls per frame | 700 matrix ops, 1,000 state | -80 % of both |

The gain is mostly CPU, and the frame is partly GPU bound, so the fps number moves less than the CPU number. The honest headline is *flat cost under crowds*, not a bigger number in an empty field.

## 6. Build order (each step measurable, each step ships alone)

1. **Phase 0, a day of work, no LEGION**: remove the two `glGetInteger` per draw in `EntityEngine.draw` (0.7 %); test `MESA_GLTHREAD=true`; make the present path draw straight to the window when no post effect is active (the `glBlitFramebuffer` is 4 % of samples); A/B `terrain.prepassMinKtris=0` against the default on terrain GPU time.
2. **Phase 1**: model library + instance/bone rings + vertex-pulling shader for **remote players only** (they are the crowd; the model has one skeleton and a handful of layers). FastProf scopes `legion.collect`, `legion.draw`, counters `legion.instances`, `legion.bytes`; the GL `capture` command compares draws and state calls before/after.
3. **Phase 2**: the other `Skel` models (zombies, villagers, armor stands, quadrupeds) and the armour/cape layers as extra instances with another texture layer.
4. **Phase 3**: parallel pose collection on worker threads (entities are independent; double-buffered instance rings), and the optional compute culling/LOD pass.
5. **Phase 4**: the same instance/bone scheme for item frames and signs, which are static and already baked.

## 7. What this does not solve

* The buffer-swap/GPU wait (21 % of samples) is GPU work, not CPU. If the GPU is the limit in a given scene, LEGION moves the vertex work onto it, which is small (a player is ~300 vertices).
* Terrain GPU time (0.5-2.0 ms for 9-24 k triangles) is not triangle bound; it points at fixed per-pass cost or pixel fill. That needs its own measurement (the depth prepass A/B, the FBO blit) before any rewrite.
* Anything the server does (packet volume, entity count) stays the same; LEGION only makes each entity cheap.

## 9. The entity lane (nyxel_262)

Posing the kept records again each frame (section 4) moved the model work off the entity, but the entity still went through
vanilla's dispatcher and renderer before the replay was reached. The lane (`Tableau.lane`) takes the replay decision at the entity
loop: for a kept player or mob it repeats vanilla's light and colour prefix, poses, queues and draws the name tag, nothing else.
Entities that are not kept, are being captured, or whose animation another mod changes (`strict`) use the normal path.
Sneaking and sword-blocking players are kept as well (see APEX-ornithe.md, nyxel_262).
