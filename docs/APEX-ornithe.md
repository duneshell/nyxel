> **Historical notes.** This file was written during the earlier builds that still used a third-party terrain renderer; the terrain parts of it no longer apply. See `docs/TERRAIN.md` for the current terrain engine.

## GL thread (`dev.apex.gl`, `PylonDisplayMixin`, `PylonTransformerMixin`) - on by default
Correction (2026-12-08): the code read gl.thread with default false, so the GL thread was off unless enabled in config; the GL thread was later removed.
On unless `gl.thread=false` is set in `config/nyxel.properties` (or `-Dnyxel.glthread=false`). It moves every OpenGL call onto a thread of its own, "Nyxel-GL". The game thread writes each call as a record into a ring buffer; Nyxel-GL owns the context, plays the records back in order and does the buffer swap and vsync.
How it gets there: `PylonTransformerMixin` runs every class through `GlRewriter` inside Pylon's per-class bytecode pass, which sends each call to an OpenGL function to a generated wrapper (`dev.apex.gl.Gx`, one per function of the LWJGL GL/ARB/EXT classes, written at start-up by `GlGen`). `PylonDisplayMixin` starts the thread at the first `Display.update()`, queues the swap and vsync, and stops it in `destroy()`. Pylon's surface is reached by reflection; if anything fails the GL thread stays off.
What waits: calls that return a value or fill a buffer (glGet*, glGen*, glReadPixels, glMap*, glFinish), and draws that read vertex data from Java memory (client arrays: a pointer call with a buffer marks the array, a pointer call with an offset or glDisableClientState clears it; client-side index data always waits). What is queued: everything else; data a call only reads (glBufferData, glTexImage2D, glUniform*, glLoadMatrix ...) is copied into a 64 MB arena (`-Dnyxel.glthread.arenaMb`) when the call is made. The game thread may be `-Dnyxel.glthread.lag` frames (2) ahead. Calls from other threads go straight to the driver.
The win depends on how much of the frame already draws from buffer objects (StreamVbo, ImmediateVao, Legion, terrain): tessellator draws that use client arrays still wait. With Mesa glthread or NVIDIA threaded optimisation also on (OVERDRIVE) there are two queues; compare once with `gl.overdrive=false`.

## GPU thread (OVERDRIVE)
OVERDRIVE now also requests the NVIDIA proprietary driver's threaded optimisation (`__GL_THREADED_OPTIMIZATIONS=1`) next to Mesa's `mesa_glthread=true`, both set through libc `putenv` before the GL context exists (Linux only, `gl.overdrive=false` turns both off, a variable you set yourself is left alone). With either one the driver runs the OpenGL calls on a thread of its own and the game thread only queues them. The startup log's `OVERDRIVE:` line says what happened for each. A GL thread inside the mod itself was not written: vanilla and other mods call LWJGL directly from everywhere, so a mod-side command queue would miss calls, and every `glGet` would have to stall on it; the driver-side thread has none of those holes.

## Particle fork (`misc/Fork`, `misc/ParticleFork`, `mixin/ParticleTickMixin`, `misc/ParticleEngine`)
The client tick of the particle list now runs on the game thread plus up to two helper threads ("Nyxel-Fork-n"). It is thread-safe by construction, not by locks: the game thread is inside the tick and waits for the helpers (`Fork.parallelFor` returns only when every part has finished, and the latch makes everything they wrote visible), so the world and every other game object are frozen while they run. A particle's tick only writes the particle itself and reads the world, so the parts never write the same thing. The one shared thing a particle tick can write is the particle list (a particle that spawns more): during the parallel part `ParticleManager.addParticle(Particle)` is caught per part, and the additions are made afterwards on the game thread, in part order; the new particles in that list tick once, like vanilla's single pass.
Only vanilla's simple effect classes are ticked in parallel (list in `ParticleFork.SAFE`). Every other particle (firework particles, emitters, pickup, lava, drips, all particles of other mods) is ticked afterwards on the game thread in list order. `ParticleEngine`'s scratch lists are per thread now. Lists under 576 particles are not split. A crash inside a helper is rethrown on the game thread after all parts finished, and the fork then stays off for the session. Config `particles.threads=false` = one thread as before. Needs 3 or more cores (`-Dnyxel.forkHelpers=N` overrides, for testing).
`Fork` is the general tool for further systems that are loops over independent items; each needs the same audit (what does one item write besides itself?) before it is used.

## Chunk digest (`mixin/ChunkDigestMixin`, `mixin/ChunkDigestHandlerMixin`, `misc/ChunkDigest`, `misc/DigestTable`)
Unpacking a full chunk packet (blocks, light, biomes, non-air counts, height map) ran on the game thread, so a burst of chunks (joining, teleporting, flying fast) cost a few milliseconds of one frame. A chunk packet is handled twice, first on the network thread and then on the game thread. On the first pass the handler hook hands the packet's bytes to two worker threads ("Nyxel-Chunk-n"), which run the game's own unpacking on a scratch chunk that is never added to the world. On the second pass `WorldChunk.update` takes the finished sections, biomes, height maps, lowest height and the two populated flags from the scratch chunk and skips its own unpacking. Same result as vanilla, because it is vanilla's unpacking, only run earlier on another thread.
Guards: only full chunks (the game builds those fresh, so nothing is merged), the array must be the same object and the section mask equal, the world must be the same object, array sizes must match, and a result that is not ready at that moment is never waited for (the game unpacks it itself). At most 384 unclaimed results are held, so memory is bounded (about 60-80 MB at worst, only while the game thread is stalled). Config `chunks.digest=false` restores vanilla. The log shows `Active: chunk digest ...` once it has really been used, and a line every 500 chunks with how many were adopted and how many the game unpacked itself.


## Diagnostics
logs/latest.log now has `Apex build <id>` at start and one `Active: <feature>` line the first time each hook really runs (texture upload chunks, DataTracker cache, player overlay LOD, name tag renderer, display name cache, fast skin decode, sign text cache). A feature that never prints did not apply.

## Build ap
- Found why the rest-pose crowd and the NPC pose cache never ran (builds ah-ao): both required every model part to have its own display list already, but humanoid models are drawn by the model batcher, which never builds those lists. They are now built on demand (`PartState.apex$ensure`) before a recording opens.
- Still-player lists expire after 10 s instead of 2 s (a profile showed the re-recording snapshots costing ~0.7% of the render thread).
- "DIAG ..." entries in the report's ACTIVE MOD FEATURES list show which branch was taken (parts not compiled, recorded, mismatch, aborted).

## Build cq: remote players skip the pickup scan (`mixin/PlayerScanMixin`)
`PlayerEntity.tickAi` asks the world for every entity near the player so it can pick things up. Pickup, experience and arrow collection are server-only (their handlers return at once on a client), so for the other players a client sees the query could never do anything; it now returns an empty list for `RemoteClientPlayerEntity`. The local player is unchanged. Switch: `world.fastScans=false` (same switch as build cp).

## GL thread: upload thread, parallel recording, statistics

**Statistics.** Every 10 s the log gets one line `GL thread: ... frames/s, calls/frame, GL thread busy %, queue peak, game thread waited X ms/s for answers and Y ms/s for the frame lag; waits: <the five functions the game thread waited longest for>`. The "waits" list shows which GL calls still force the game thread to stop (queries that return a value).

**Upload thread ("Nyxel-GL-Upload").** At start a second OpenGL context sharing objects with the main one is created (SDL `SHARE_WITH_CURRENT_CONTEXT`) and given to a thread of its own. When the GL thread reaches a `glTexImage2D`/`glTexSubImage2D` (2D texture, no pixel unpack buffer) or `glBufferData`/`glBufferSubData` (array buffer) with at least 256 KB of data, it reads the bound object and the unpack state, makes a fence and hands the call over. The upload thread waits for that fence on the GPU, runs the same call on the same data, and makes its own fence; the GL thread waits for that fence on the GPU before the next call that may touch the data (draws, copies, deletes, further uploads, queries, buffer swaps). Uploads below the size, other targets, or any failure run on the GL thread as before; a failure switches the upload thread off for the session.
- `-Dnyxel.glthread.upload=false` turns it off; `-Dnyxel.glthread.uploadKb=N` changes the size threshold.
- The log line `GL upload thread started` and the `uploads:` part of the statistics line show whether it is in use.
- Some drivers serialise contexts internally; compare with the property off.

**Parallel recording.** `GlThread.parallelRecord(fork, n, minPerPart, body)` runs a loop on the fork's threads; GL calls made by the helpers are recorded into their own buffers and played by the GL thread right after the game thread's own part, in part order (the order a serial loop makes them). Only valid for loops that call GL functions only: no GlStateManager, no matrix mirror, no calls that return a value (those throw). Nothing in Nyxel calls it yet.

## Particle light prefill (`particles.lightPrefill`, on by default)
After the parallel particle tick, the same helper threads look up the light of every parallel-ticked particle (`getLightLevel`, which only reads the world) and store it in the particle's per-tick light cache. Rendering then finds the value cached instead of reading the world during the frame. Applies to the same whitelist as the particle fork; needs `particles.threads`, `particles.engine` and `particles.lightCache`. Particles from other mods and the non-whitelisted vanilla ones are not touched.

## GL compression (on by default, `-Dnyxel.glthread.compress=false` turns it off)
The GL thread keeps a table of the state it has set and does not make a call that would set it to what it already is. Covered: glEnable/glDisable (per texture unit for the texture capabilities), glEnableClientState/glDisableClientState, glBindTexture (per unit and target), glBindBuffer, glBindFramebuffer, glBindVertexArray, glUseProgram, glActiveTexture, glClientActiveTexture, glMatrixMode, glBlendFunc/glBlendFuncSeparate, glDepthMask, glColorMask, glDepthFunc, glCullFace, glFrontFace, glShadeModel, glAlphaFunc, glPolygonOffset, glViewport, glScissor, glLineWidth, glClearColor, glClearDepth, glColor*.
The table starts empty, so the first call of every kind runs. Deletes, glPopAttrib/glPopClientAttrib, glCallList(s), glPushAttrib and vendor-suffixed (ARB/EXT/...) state functions clear it; glBindVertexArray clears the buffer-binding and client-state entries; draws forget the current colour; between glNewList and glEndList nothing is dropped, because those calls are being recorded into the list. A dropped call would have changed nothing, so the picture is the same.
The same table also runs on the game-thread side, in the queue's end-of-record step: a call that repeats state is not queued at all, so it costs the game thread one table lookup instead of a queue record, and the GL thread never sees it. Calls with an answer clear the table where they could change state, a failed call resets it, and a parallel recording section resets it when it is spliced in. The statistics line shows `compression: X of Y state calls were never queued`.

## Idle helper threads
The fork helper threads ("Nyxel-Fork-n") end after 5 s without work and are started again by the next parallel loop.

## Draw merging (on by default, `-Dnyxel.glthread.merge=false` turns it off)
When the GL thread finds a glDrawArrays (points, lines, triangles or quads) directly followed in the queue by more glDrawArrays of the same kind over the range that continues where the last one ended, it makes them one draw with the summed count. Nothing between them (any other call, even a state call that was not dropped, ends the run), and strips and fans are never merged. Because repeated state calls are removed before queuing, draws that vanilla separated by redundant binds and enables become neighbours. The statistics line shows `N draws merged into their neighbours`.

## Compression, second set
glFogi/glFogf, glPixelStorei/f, glHint, glLightModeli/f, glStencilFunc/Op/Mask (and the Separate forms), glColorMaterial, glTexParameteri/f (per bound texture: only when the table knows which texture is bound on the active unit) and glTexEnvi/f (per texture unit) join the table. An integer setter and a float setter of the same state never mistake each other's value (the call is part of the remembered value).

## Parallel packing (`Par`, helpers "Nyxel-Par-n", `-Dnyxel.parHelpers=N`, 0 = off)
Loops that copy vertex data into a direct buffer, each vertex into its own slot, are split over up to three helper threads while the game thread takes the first part and waits for the rest. Used for: GuiEngine retained text runs (append and upload) and the label batch's text and line packing, from 2048 vertices up. They read arrays nobody changes meanwhile and write absolute offsets that differ per part, so no part can see or disturb another's data. Helper threads end after 5 s idle.

## Compression, third set (everything the table can hold)
Added: shader uniforms (per program and location; the vector/matrix forms and a relink clear them), vertex attribute array enables, indexed buffer binds (glBindBufferBase/Range), samplers and renderbuffers, glLight/glMaterial/glTexGen, the current normal and texture coordinates (forgotten after every draw, as the standard says), and the remaining blend/polygon/stencil/depth setters. Every setter of a kind the table holds that is not itself tracked (array forms, indexed forms, DSA forms, vendor-suffixed forms) clears the table, so a state change is never missed. A fix since nyxel_34: records that carry data (arrays, buffers) used to bypass the game-thread side of the table, so a call such as glUniform4(loc, FloatBuffer) did not clear it there; every record now goes through it and only calls without data can be dropped.

## Parallel packing threshold
`-Dnyxel.parMin=N` (default 256): a packing loop is split once it has at least 2N items (2 x 256 = 512 vertices), so it applies to every sizeable frame, not only extreme ones.

## Lazy matrices (`-Dnyxel.glthread.matrix=false` turns it off)
The GL thread does the model-view and projection matrix calls (push, pop, load, multiply, translate, rotate, scale, ortho, frustum, matrix mode) as arithmetic on the CPU and sends the GPU one glLoadMatrix of the result just before something that can see the matrix: a draw, glBegin, a display list, a light position or clip plane, a call that returns an answer. A matrix is either unknown (every call on it is passed on, so the GPU and this class agree) or known (this class holds the numbers; it becomes known by glLoadIdentity/glLoadMatrix and unknown again after a display list ran, a pop of a matrix pushed while unknown, or a glPopAttrib). The texture and colour matrices, and everything between glNewList and glEndList, are always passed on. The statistics line shows `matrices: X calls done on the CPU, Y loads sent`.
Checked against a reference implementation with 300 random call sequences (54 thousand draws): every draw saw the same matrices.

## Multi-draw
Draw calls that sit next to each other in the queue with the same primitive kind are folded: ranges that continue each other become one range, and ranges that do not are made into one glMultiDrawArrays call (also for strips and fans, which are never joined, only listed). Checked with 100 random sequences of 300 draws: the vertices drawn, in order, are identical, in a third of the calls. The statistics line shows `N draws joined to their neighbours, M folded into multi-draw calls`. Off with `-Dnyxel.glthread.merge=false`.

## OpenGL on Vulkan (Zink), only when asked for
`-Dnyxel.zink=true` sets `MESA_LOADER_DRIVER_OVERRIDE=zink` before the GL context is created (Linux, Mesa with a Vulkan driver; the NVIDIA proprietary driver ignores it). Zink is Mesa's OpenGL-on-Vulkan driver: it records the game's GL calls into Vulkan command buffers and submits them from its own threads. It is not on by default because a machine without a working Vulkan driver would fail to start the game with it.

## State queries answered without waiting
glGetInteger / glGetBoolean / glIsEnabled for state the game-thread table follows are answered on the game thread, with no round trip to the GL thread: bound 2D and 2D-array texture (per active unit), active texture unit, array and element-array buffer, vertex array, shader program, draw/read framebuffer, blend functions, depth function, depth mask, matrix mode (the one the game set), fog mode, and glIsEnabled of any capability the table has seen. Anything the table does not know (nothing set yet, cleared by a delete, a display list or a pop of attributes) is asked of the GPU as before. Before this, GuiEngine (about 12 queries each time it starts), Legion (about 15 a frame), AnimGpu (one per sprite update) and TexCopy each made the game thread wait for the whole queue to drain on every query. The statistics line shows `N state queries answered without waiting`.

## GL thread self-test
Right after the GL thread takes the context, the game thread asks it for the OpenGL version. If the answer is missing or the call fails, the log gets `GL thread self-test failed ... it is not used`, the thread is stopped, the context goes back to the game thread and the game draws as before. On success the log shows `GL thread self-test: OpenGL <version>`.

## Class hook for the GL thread
Every OpenGL call in the game has to go through the wrappers once the GL thread owns the context; a call that stays direct runs on the game thread, which has no context then, and returns 0 or null (this was the `glCheckFramebufferStatus returned unknown status:0` crash). Nyxel installs its own class hook (`GlHookPlugin`, set by `apex.mixins.json`) in front of Mixin's transformer inside Fabric's class loader, the same place Pylon puts its hook, so it no longer depends on Pylon's `GameTransformer`. The log shows `GL thread: class hook installed` and `GL thread: the first class with OpenGL calls was rewritten (<class>)`. Before it takes the context the GL thread checks that classes were rewritten and none failed; otherwise the log says `GL thread not used: N classes were rewritten, M failed` and the game keeps drawing on its own thread.

## Shader failures
When the GUI, label or Legion shader does not compile, the warning in the log now carries what the driver holds: shader type, source length as the driver reports it and as it was sent, info log length, the GL error, the first 80 characters of the source and the GLSL version and renderer strings. An empty or short driver source length with a full sent length means the source was lost on the way to the driver.

## Mesa's GL thread and Nyxel's GL thread
While Nyxel's GL thread is on, OVERDRIVE does not ask Mesa for its own GL worker thread (`mesa_glthread`); two queues on one context add nothing. A `mesa_glthread` set by the player is left as it is. With `-Dnyxel.glthread=false` Mesa's thread is requested as before.

## Upload thread: mapped staging buffer, second context issues the copies
One buffer object, the staging ring (`-Dnyxel.glthread.uploadRingMb`, default 128 MB), is mapped persistently. For a `glTexImage2D` / `glTexSubImage2D` (2D texture) or `glBufferData` / `glBufferSubData` (array buffer) of 256 KB or more (`-Dnyxel.glthread.uploadKb`) the GL thread reserves a piece of the ring and goes on; the upload thread copies the data into the ring.

Who issues the copy from the ring into the texture or buffer:
- **Second context (default, `nyxel.glthread.upload.context`)**: the upload thread has its own context, sharing objects with the first, and issues the copy itself (texture call with the ring as pixel unpack buffer, `glCopyBufferSubData` for buffers). Rules that keep the two contexts apart: the second context never gives an object new storage (the GL thread allocates without data at the moment of the call, after finishing any upload still on its way to the same object; the second context only fills); it starts only after the GPU has finished what the GL thread issued before (fence + `glClientWaitSync`); it unbinds everything afterwards; the GL thread waits for the second context's fence before the next call that could use the data and attaches the object again. If the second context cannot be created, fails or does not answer, the GL thread issues the copies from then on.
- **One context (`-Dnyxel.glthread.upload.context=false`)**: the GL thread issues the copy before the next call that could use the data and puts bindings and unpack state back. No object is shared between contexts.

**Several upload workers** (`-Dnyxel.glthread.upload.contexts`, default 2, 1 to 4): each worker is a thread (`Nyxel-GL-Upload-1`, `-2` ...) and, in second-context mode, has a context of its own, so the default is three contexts in total. Uploads to different objects run at the same time; an object always goes to the same worker, so uploads to it keep their order. In one-context mode the workers only copy into the ring in parallel.

A piece of the ring is reused only after the GPU has finished the copies that read it. The log line `GL upload thread started: ...` ends with `a second context issues them` or `one context, the GL thread issues them`. `-Dnyxel.glthread.answer=false` makes every GL state query go to the driver.

## GL trace (crash diagnosis)
`logs/nyxel-gl-trace.txt` holds the last 8192 OpenGL calls the GL thread made, in a memory-mapped file, so the content is still there after a crash inside the driver. One line per call: sequence number (hex), source (`Q` queued call, `S` call with an answer, `M` merged multi-draw, `U` upload issued from the staging ring), function, first five arguments as hex words. The line with the highest sequence number is the last call before the crash. Off by default since the cause of the swap crash was found; `-Dnyxel.glthread.trace=true` turns it on.

## Buffer swap and window events: one at a time
The trace of the driver crash (`libvulkan_radeon.so`, on a Mesa queue thread) ended at the point of the frame where the buffer swap runs. With the GL thread, the swap (present) runs on "Nyxel-GL" while the game thread handles window events (resize, focus, input) at the same moment; before, both were on one thread. `GlThread.WINDOW` is a lock the GL thread holds during `swapBuffers` / vsync changes and the game thread holds during Pylon's `processMessages`. The trace has `T swap: begin` / `T swap: end` lines.

## GLU calls
Classes under `org.lwjgl.util.` (GLU: `Project.gluPerspective`, `GLU.gluProject` ...) are rewritten as well; their matrix calls ran on the game thread without a context before and were lost.

## The crash at the buffer swap: OpenGL calls inside mixins were not rewritten
Cause of the driver crash at the buffer swap (`libvulkan_radeon.so`, null read below `kopperSwapBuffersWithDamage`, on Zink): the class hook rewrote each class before Mixin applied its mixins. Code that lives in a mixin is merged into the target class by Mixin afterwards, so every OpenGL call written in a mixin, Nyxel's and other mods', stayed a direct call on the game thread, which has no context once the GL thread runs; those calls did nothing. One of them is the `glDrawArrays` of every tessellator draw (`BufferUploaderMixin`): the trace showed about 390 buffer uploads per frame with no draw behind them, and not one draw into the window. Zink was then asked to present a window image that had only been read from, never drawn to, and passed a null semaphore to the Vulkan driver.

The hook now lets Mixin transform the class first and rewrites the result, so calls from mixins go to the GL thread like all others.

Zink options that remain, both off by default: `-Dnyxel.zink.flushsync=true` (sets `ZINK_DEBUG=flushsync`), `-Dnyxel.zink.finishBeforeSwap=true` (`glFinish` before each swap), `-Dnyxel.glthread.windowLock=true` (swap and window events one at a time).

## Lazy binds (GL thread)
On the GL thread, `glBindVertexArray`, `glBindBuffer(GL_ARRAY_BUFFER)` and `glBindTexture(GL_TEXTURE_2D)` are held back instead of sent. A held bind is sent right before the first call that could depend on it; a later bind of the same kind replaces it, and when the binding that is finally needed is the one the driver already has, nothing is sent. Calls known not to depend on these bindings (enable/disable, colour, blend/depth state, uniforms, program, the other two binds; buffer uploads only need the array buffer, texture parameters only the texture) pass without forcing them out; every other call forces all three. Deletes, pops and display lists make the table forget what the driver has.

Why: the GL trace of the title screen showed about 390 immediate-mode draws per frame, each bracketed as bind buffer, upload, bind vertex array, draw, unbind vertex array, unbind buffer; the unbind/rebind pairs between two draws carry no information. In the test with 400 such draws, bind calls reaching the driver go from 2002 to 271 with identical results. `-Dnyxel.glthread.lazy=false` turns it off. Held binds count as "never queued" in the compression part of the stats line once they turn out not to be needed.

## LWJGL 3 core classes and raw-address calls
The terrain renderer (the terrain engine) calls LWJGL 3's core-profile classes (`GL11C` ... `GL46C`) and its raw-address forms (`nglBufferData`, `nglMultiDrawElementsBaseVertex` ...), which were not wrapped: with the GL thread on, those calls ran on the game thread without a context and returned 0 (`IllegalStateException: Handle is not valid` when a world loaded, because `glGenBuffers` gave 0). Now:
- `GL11C` ... `GL46C` are wrapped like `GL11` ... `GL46`;
- `ngl...` functions are wrapped and always wait for the GL thread, because their arguments are addresses of memory the caller owns;
- a call written against a subclass (`GL20C.glEnable`, declared in `GL11C`) is found through the class it inherits from.
The compression table treats an `ngl...` call as a draw, a query, or "may change any state".

## Why the first working run was slow (72 fps), and what changed
FastProf's stack samples of that run: 69% of the game thread's time was inside `GlThread.callSync`, 60% of it asleep in `Unsafe.park`. A call that needs an answer from the driver (state queries, timer queries, fences, draws from client arrays, raw-address draws) made the game thread sleep in 10 µs timer steps (about 60 µs each on Linux) while the GL thread, asleep itself in 50 µs steps, noticed the question late. Dozens of such calls per frame added up to most of the 12 ms frame; neither thread was busy (27% and 24% of a core).

- **Handoff**: the GL thread stays awake for 0.3 ms after its last work (`-Dnyxel.glthread.hotUs`) and is woken directly when a question arrives; the game thread waits hot for the answer first and is woken by the GL thread if it had to sleep. In the test here a question costs about 1.5 µs back to back and about 20 µs after a pause, on a 2-core machine.
- **The state table is no longer wiped by query and fence calls**: `glDeleteQueries`, `glQueryCounter`, `glFenceSync`, `glClientWaitSync`, `glDeleteSync`, buffer mapping and similar calls hold no state the table tracks, but each one cleared it, several times a frame, so `glGetInteger` / `glIsEnabled` questions could rarely be answered without the driver.
- **The table learns from answers**: when the driver had to answer a `glGetInteger` (active texture unit, texture / vertex array / program / buffer / framebuffer bindings) or `glIsEnabled`, the answer goes into the table and the same question is answered locally until that state changes.
- **Client arrays belong to vertex array object 0**: a vertex pointer into Java memory made every draw wait, including draws with another vertex array object bound (GUI engine, labels, terrain). Draws now wait only while object 0 is bound and such a pointer is set.

Still waiting for the driver each time (next candidates): matrix read-backs (`glGetFloat`), the Reflex mod's timer queries and fence, entity draws from client arrays, and the terrain's raw-address multi-draw.

## Waits removed after the first profile (second round)
- **Matrix read-backs** (`glGetFloat` / `glGetDouble` of the model-view or projection matrix): `GlMirror` computes both matrices on the game thread from the calls it records (same arithmetic as the GL thread's lazy matrices) and writes the answer into the caller's buffer. A matrix is known after `glLoadIdentity` / `glLoadMatrix` or after one answer from the driver; a display list call makes the current one unknown, a pop restores what was pushed. In the fuzz test 12,051 read-backs led to 411 driver questions, all values equal. `-Dnyxel.glthread.mirror=false` turns it off.
- **Object names** (`glGenTextures()`, `glGenBuffers()`, `glGenQueries()`, `glGenVertexArrays()`, `glGenFramebuffers()` ...): made sixteen at a time and handed out in the order they were made (`-Dnyxel.glthread.genPool=false` turns it off).
- **Reflex's per-frame fence** (Nyxel's replacement for its `glFinish`): the fence and the wait for the previous frame's fence run as a queued task on the GL thread (`GlThread.frameFence()`); the game thread no longer waits twice a frame.
- **Entity draws** (`EntityEngine.draw`): vertices go into the shared streaming buffer and are drawn through the model vertex array object, like the humanoid batch. The client-array path (three pointer calls and a draw, each waiting for the GL thread) is the fallback.
- **Terrain multi-draw** (`nglMultiDrawElementsBaseVertex` in the terrain engine's LWJGL 3 service): the count, offset and base-vertex arrays are copied and the draw is queued (`GlThread.queueDraw`), run in call order after held binds, uploads and lazily kept matrices.

Still waiting each time: the Reflex mod's own timer-query read-backs (a few per frame), Legion's ring fences, and whatever state question the table cannot answer yet.

## Third round: what the 500 fps profile still showed
With the waits above removed the same world ran at about 500 fps (72 before; 572 on 13 Nov without the GL thread). The stack samples still had 51% of the game thread's time in `GlThread.callSync`, now real waiting for a busy GL thread (70% of a core), led by two callers:
- **Reflex's timer-query read-backs** (`GpuTimeCollector.checkQuery`, 18.8%): `glGetQueryObject*(id, GL_QUERY_RESULT_AVAILABLE)` is answered from what the GL thread last found out; when nothing is known the answer is "not yet" and a queued task makes the GL thread look, and fetch the result if the query is finished. `GL_QUERY_RESULT` of a query known to be finished is answered from that. Starting a query on the same name again (`glQueryCounter`, `glBeginQuery`) voids what was kept. The caller learns that a query finished one poll later than the driver could have said, and does not wait. `-Dnyxel.glthread.queryCache=false` turns it off.
- **Legion's ring fences** (`Legion.flush`, 14.2%): `GlThread.fenceToken()` has the GL thread make the fence (queued, no answer needed) and `GlThread.awaitToken(token)` is a read of a number once the GL thread has seen the fence pass, which it checks at every buffer swap; the ring is three frames deep, so the wait path is rare.
- **`glGetInteger(GL_VIEWPORT, buffer)`** (camera setup) is answered from the last `glViewport`.

## Fourth round: the waits moved, display lists were why
With the Reflex and Legion waits gone (nyxel_66) the game thread still spent 47% of its time in `GlThread.callSync`: the same waiting had moved to the next calls that need the driver, early in the frame (`TerrainGpu.begin` 11.2%, `GuiEngine.begin` 9.4%, `SectionLod.frame` 7.6%). Those are state and matrix questions the tables should answer; they could not, because every `glCallList` wiped the state table and made the current matrix unknown, and entities are drawn from display lists all frame long.

Now both the state table (`GlCompress`, on both threads) and the matrix mirror (`GlMirror`) look at each display list while it is compiled:
- a list that holds only vertex data and matrix calls leaves the state table as it was (only the current colour, normal and texture coordinate are forgotten);
- a list whose matrix calls all sit inside push/pop pairs leaves both matrices known; one that changes the current matrix makes only that matrix unknown; anything else (unbalanced push/pop, a mode change, a nested list, a list compiled before the GL thread started) makes matrices, their stacks and the mode unknown.
`glPushAttrib` no longer clears the state table (`glPopAttrib` still does), `glDeleteLists` forgets what was known about those lists.

Known side effect of nyxel_66's query cache: Reflex logged three discarded GPU timestamp samples in 110 s ("span=0.00ms"); with nothing forcing the GL thread to catch up between Reflex's two timestamp queries they can land in the same batch. Reflex reports this as "game not affected".

## GL thread: lighter GL thread, fog/light calls keep the state table (nyxel_68)

Measured with nyxel_67 (644 fps): the game thread still waited about half its time, and the GL thread was the busy side (72 % of a core).
Two causes were found in the profile and the allocation samples.

* **Fog and light setters emptied the state table.** `glFog(pname, buffer)`, `glLight(light, pname, buffer)`, `glLightModel`,
  `glMaterial`, `glTexGen` (buffer forms) were treated as "may change anything". They run every frame (fog colour before terrain, the
  two entity lights), so the next state question always went to the driver. They now forget only the one entry the scalar form of the
  same parameter may have stored (`FORGET2` / `FORGET3`). `gl*Pointer` calls no longer clear the table either.
* **Display lists compiled through vertex arrays count as clean.** Calls OpenGL does not store in a list (client state, buffer and
  vertex-array binds, queries) no longer mark the list as "may change anything" (vanilla sky lists).
* **Answered calls no longer build a method adapter each time.** `invokeWithArguments` was used for every call that needs an answer;
  it creates a new spreader per call (about a third of the GL thread's garbage). One adapter per function is kept.
* **Matrix tracking and data views allocate far less** (`GlMatrix` scratch matrices and a pool for the stack; one kept buffer view per
  thread instead of a duplicate per call).
* **`glGetError` does not wait** (`-Dnyxel.glthread.lazyError=false` restores the wait): the question is queued, the answer given is
  what the previous question found, so an error is reported one question late.
* **Object names are refilled in the background**: batches of 32, and the next batch is made by the GL thread before the current one
  runs out.

## GL thread: statistics file, the terrain engine fences without a wait (nyxel_69)

* **`logs/nyxel-gl-stats.txt`** is written every 10 seconds (the last 30 blocks): the usual statistics line, then every question
  that had to wait for the GL thread (function, first argument, ms per second), which functions emptied the state table, and why
  matrix read-backs were not answered (which call last made the matrix unknown).
* **the terrain engine's fences** (`glFenceSync` / `glGetSynci` / `glClientWaitSync` / `glDeleteSync` in `LWJGL3Service`) are marks in the
  queued call stream (`GlThread.fenceToken`), not calls that wait. The GL thread looks at them after each swap.

nyxel_70: `LWJGL3Service.glGetSynci` on a fence mark now writes 1 into the `length` buffer; `GlFence.isCompleted` checks it and
threw "glGetSync returned more than one value" in nyxel_69.

## GL thread: display lists no longer empty the state table (nyxel_71)

`logs/nyxel-gl-stats.txt` (nyxel_70 run) showed the table emptied 6000 to 10000 times a second by `glCallList` and
`glNewList`/`glEndList`, and the projection matrix made unknown by `glEndList` of compile-and-execute lists (StillCache, NpcPose).

* `GlCompress`: while a list is compiled, the state-setting calls are kept as the list's program (up to 1024 slots). `glCallList`
  runs the program through the table. `glNewList`/`glEndList` no longer clear. GL_COMPILE lists change nothing at compile time;
  compile-and-execute lists are followed call by call; calls OpenGL never stores in a list take effect at once.
* `GlMirror`: calls in a compile-and-execute list are followed; `glEndList` no longer makes the matrices unknown; read-backs are
  answered inside a list too.
* `glGetString` answers are kept (the F3 overlay asked for the vendor string every frame).

## GL thread: uniforms no longer wipe the enable flags; texture matrix mirrored (nyxel_72)

From the nyxel_71 statistics (waits 300 to 470 ms per second, `glIsEnabled(GL_TEXTURE_2D)` first):

* `GlCompress`: a uniform call in a buffer or matrix form used to empty every keyed entry (enable flags, bindings, texture
  parameters) because "any uniform may have changed". Uniform entries now carry a generation number; such a call moves on to the
  next generation and leaves the rest alone. `glBindBufferRange` forgets its one binding point; the buffer form of `glTexEnv`
  forgets one entry of the current unit.
* Answered from the table as well: `GL_CLIENT_ACTIVE_TEXTURE`, `GL_SHADER_STORAGE_BUFFER_BINDING`, `GL_DRAW_INDIRECT_BUFFER_BINDING`.
* `GlMirror` follows the texture matrix of unit 0 (the glint asks for it per item). As that matrix is only ever pushed, changed and
  popped, its resting value is fetched from the GL thread without a wait (`GlThread.texBase`) and used if nothing touched the
  matrix in between. Calls on matrices that are not followed no longer count as "unknown mode".

## GL thread: glPopAttrib, client-array pointers, colour check (nyxel_73)

* `glPushAttrib` / `glPopAttrib` (`GlCompress.pushAttrib/popAttrib`): entries that have the same value at the pop as at the push
  stay known, entries that differ are forgotten (keyed entries through a journal of writes since the push). The pop no longer
  empties the table. Nesting up to 16; anything unusual falls back to emptying.
* `glVertexPointer` / `glColorPointer` / `glNormalPointer` / `glTexCoordPointer` with a buffer are queued with their own view of the
  buffer instead of waited for (`-Dnyxel.glthread.lazyPointers=false` restores the wait). The draw that follows still waits, and
  that is when the memory is read.
* `GuiEngine.verify` compares the current colour on every 64th check.

## nyxel_74 (from the nyxel_73 statistics: 692 fps, GL thread 88 to 94 % busy)

* World border wall (`WorldBorderMixin.apex$draw`): drawn through `ImmediateVao` (POSITION_TEX) instead of client arrays; the
  client-array draw waited for the GL thread every frame (20 % of the game thread's samples).
* `GlCompress`: `glBindBufferBase/Range` leave the general binding known for `GL_SHADER_STORAGE_BUFFER_BINDING` and
  `GL_DRAW_INDIRECT_BUFFER_BINDING` questions; `glBindImageTexture` no longer empties the table.
* The statistics file says why a `glPopAttrib` fell back to emptying the table.

## nyxel_75: GL thread sampler

Every 2 ms a daemon thread (`Nyxel-GL-Sampler`) looks at the stack of `Nyxel-GL`. Each block of `logs/nyxel-gl-stats.txt` ends
with the share of samples that were idle, inside an OpenGL call (by function) and in Nyxel's own code (by method and line).
`-Dnyxel.glthread.sample=false` switches it off.

## nyxel_76 (from the GL thread sampler in nyxel_75)

The sampler showed the GL thread is not saturated by call volume: in busy scenes 20 % of its samples are the idle spin
(`GlThread.loop`, the hot wait), 14 to 23 % `swapBuffers`, 8 to 15 % `glFenceSync`.

* **One fence per frame.** `fenceToken()` only hands out a number; the GL thread makes one fence right after each swap for all marks
  of that frame (`fenceUpTo`). A mark that is waited for in the frame it was made in gets its fence then. Reflex's one-frame-in-flight
  wait (`frameFence`) waits for the fence of the swap before last and makes none of its own.
* **Binding a vertex array no longer empties the keyed state entries.** Only what belongs to the vertex array (element buffer
  binding, client array and vertex attribute switches) moves to a new key generation (`vkey`). This was the remaining reason
  `glIsEnabled(GL_TEXTURE_2D)` kept reaching the driver and `glPopAttrib` fell back.

## nyxel_77: client-array draws without a wait

`GlThread.captureDraw`: a `glDrawArrays` that reads Java memory (chests, the entity fallback, tessellator draws while a display
list is recorded) copies the arrays named by the tracked pointer calls into pooled scratch buffers and queues one task: point at
the copies, draw, point back at the game's memory. Falls back to the wait when an array's pointer call was not seen, a texture
coordinate pointer was set with an unknown client unit, or more than 4 MB would be copied.
`-Dnyxel.glthread.captureDraws=false` restores the wait. Test: `/tmp/glt4/Test9` (the game overwrites its buffer right after each
draw call; 500 of 500 draws see the right content).

## nyxel_78: fix for the slowdown in nyxel_76 / nyxel_77

nyxel_76 kept vertex-array state and uniform values in the main state table under a generation number. Dead generations piled
up (a new one per vertex array bind), the table grew towards a million entries, and its hash used only 10 bits, so every lookup
walked long chains: `GlCompress.get/put` took half of the GL thread and caused hitches up to 700 ms. Now those entries live in
two small tables of their own (`Tab`), emptied with one short fill, and the hash uses 24 bits.

## nyxel_79: the waits the nyxel_78 run still showed

Run on nyxel_78: 494 fps average, 560 to 640 in the quiet windows, the table slowdown gone. The game thread still waited 90 to
320 ms per second for answers. Causes and fixes:

* **Client-array draws (chests, armour) waited every time, up to 275 ms/s.** The copy-and-queue path from nyxel_77 switched
  itself off for the rest of the session the first time a texture-coordinate pointer arrived while the client texture unit was
  unknown, and every `glDelete*` made it unknown. Now the unit is asked for once and kept (`GlThread.clientUnitNow`), and
  deletes no longer forget it. The stat line lists how many such draws were queued and why the others were not.
* **Deletes emptied the whole state table** (`glDeleteTextures`, `glDeleteBuffers`, `glDeleteVertexArrays`,
  `glDeleteFramebuffers`, `glDeleteShader`, `glDeleteProgram`, `glLinkProgram`, `glPopClientAttrib`): 20 to 60 times a second
  with chunks and skins loading. Each now forgets only what it can change (`GlCompress.forgetSome`).
* **Fog mode (`glGetInteger(2917)`), up to 195 ms/s.** The game sets it once and keeps its own copy, so after the table lost it
  once it never saw it again. The driver's answer is now kept. Same for the alpha reference (`glGetFloat(3010)`).
* **`glPopAttrib`** now restores what the mask of the push covers to the value at the push (enable flags with GL_ENABLE_BIT,
  bindings with GL_TEXTURE_BIT, and so on) instead of forgetting whatever changed inside the pair, and leaves alone what the
  mask does not cover.
* **Matrix read-backs after display lists** ("unknown since glCallList", up to 80 ms/s). The matrix mirror keeps each list's own
  matrix calls and runs them when the list is called (mode switches, pushes, pops, nested lists), instead of giving up.
* **Model-view stack depth (`glGetInteger(2979)`)** is answered from the pushes and pops seen. The driver's answer was also
  wrong: pushes that the lazy matrices keep on the CPU were missing from it, so the still cache saw a "changed" depth and
  re-recorded lists. The driver's answer now includes them (`GlMatrix.held`).
* The GL thread sampler counted the short hot wait on an empty queue as work (`GlThread.loop:2429`, 15 to 27 %); it is idle now.

Not changed: `swapBuffers` plus the frame blit are 40 to 50 % of the GL thread; unbalanced pushes inside a display list are
still not followed by the lazy matrices (GL thread side).
Tests: `/tmp/glt4 Test10` (attribute masks, deletes, learnt answers), `/tmp/glt5 TestM` (matrix lists, stack depth).

## nyxel_80: Nyxel's GL thread is off by default

Report on nyxel_79: the picture glitches, and looking at NPCs / armour stands in a lobby still drops the frame rate hard, while
nyxel_22 (the last build before the GL thread) ran fine. Both problems come from the GL thread (`dev.apex.gl`), which is all that
nyxel_23 to nyxel_79 added on the drawing side.

`GlThread.wanted()` now returns false unless `-Dnyxel.glthread=true` or `gl.thread=true` (config/nyxel.properties) is set. With
it off, no class is rewritten, the game thread keeps the context, and `Overdrive` requests Mesa's own GL thread
(`mesa_glthread=true`) again, exactly as nyxel_22 did. Everything else added since nyxel_22 (chunk digest, particle fork, the
vertex-array paths in EntityEngine / WorldBorder, GUI engine changes) stays on.

Why it lost: a queue outside the driver has to stop and drain whenever the game asks OpenGL a question or draws from Java
memory. A crowd of armour stands does that hundreds of times a frame. Builds 67 to 79 removed those stops one kind at a time; the
remaining ones still cost more than the thread saved, and the last round (nyxel_79) broke drawing. Mesa's thread sits inside the
driver and does not have that problem.

## nyxel_81: GL thread on again; the drawing glitch of nyxel_79 fixed

nyxel_80 switched the GL thread off by default; that is taken back (`GlThread.wanted()` is on by default again).

The glitch: client-array draws that are queued with a copy of their data (chests, armour, held items; written in nyxel_77, but
it only started to run for real in nyxel_79) run as a task on the GL thread. The lazy matrices (`GlMatrix`) are sent to the
driver before a draw that waits (`beforeSync`), but nothing sent them before a task. So those draws used whatever matrix the
driver last had. The task now calls `matrix.beforeSync()` before it draws. The fake-GL test for this path has no matrices, which
is why it passed.

## nyxel_82: terrain GPU culling stays on; armor stands as GPU instances

**Terrain.** With the GL thread, `glGetError` answers with what the previous question found (so the game's own check costs no
wait). `TerrainGpu` clears the error state, runs its compute passes and asks whether they failed; it was handed errors other
code had caused earlier and switched itself off for the session ("Terrain GPU draw switched off", 3 s after joining in the
nyxel_78 run: 197 terrain commands per frame instead of 5 to 40). `GlThread.errorNow()` is a real, waited-for check;
`TerrainGpu` and `TerrainTuner` use it (first frames only).

**Armor stands.** `Tableau.instanced`: a stand that draws nothing but models (its body, armour pieces, a skull on its head) is
drawn normally once while its look is unchanged; the records it queued for LEGION are kept relative to the stand's origin
(`Legion.capture`). On later frames the stand makes no OpenGL call and its renderer is not walked: the kept records are queued
again under that frame's matrix and light (`Legion.requeue`) and drawn by the frame's one multi-draw per texture array. Kept
for 8 to 12 s, then captured again (late skins). Worn skulls (`SkullModel`, `HumanoidSkullModel`) go through `EntityEngine`
only during such a capture. A stand that draws an item model (held item, block or item on the head) or anything LEGION turns
away is not kept and stays on the display-list path. Switch: `entities.standInstances` (on). Log line every 10 s:
"stands as instances: N queued from kept records, N captured, N captures refused".

## nyxel_83: stands with items and with enchantment glint are instances too

nyxel_82 kept only stands made of models. Now:

* **Item models** (held item, block or item on the head). While a stand is captured, `ItemRenderer.render(model, colour,
  stack)` hands the model to `Legion.itemQueue`: the model's quads become a LEGION mesh (one per tint index, so leather, eggs,
  potions and grass keep their colours through the record colour), queued under the matrix of that moment.
* **Enchantment glint** (armour and items). The glint passes are captured too. Their texture scroll moves every frame, so
  such a stand is captured twice, 0.4 s apart; the difference gives the scroll speed (`Cached.measure`) and later frames
  move the offset on by that speed. No formula is assumed, so a mod that changes the glint (OldAnimations) is followed.
  `Legion.tryQueue` also takes the second of the two glint draws of a piece now (it used to turn it away).
* What makes a capture unusable is detected generally: any tessellator draw (`BufferUploader.end`) or direct
  `ModelPart.render` during the capture, outside the name tag, counts as "something else was drawn".

Still not instances (display-list or normal path): see-through blocks on the head (stained glass, panes, ice, slime: they
need blending), items with their own renderer (banners, chests), stands that are hurt or burning.
`MAXMESH` 96 -> 512, mesh buffer 4 -> 16 MB.

## nyxel_84: banner and chest items (and any directly drawn model part) on stands are instances

Items with their own renderer draw `ModelPart`s directly. While a stand is captured, `ModelPart.render(scale)` hands the
part to `EntityEngine.partQueue`: the part and its children become a small tree (`partSkel`), its boxes a LEGION mesh, and
`Legion.tryQueue` queues it under the matrix, texture and light of that moment. The same hook covers any model the engine
does not know. If LEGION turns the part away, the capture is refused as before.

## nyxel_85: from the nyxel_84 run (719 fps average, 950 to 1045 in the quiet windows)

* **Client-array draws stopped being queued again** ("texture unit unknown 35357" in the last windows, 240 to 360 ms/s of
  waiting). Something does a `glPushClientAttrib` / `glPopClientAttrib` pair about 144 times a second; every pop made the client
  texture unit, the vertex array binding and the array buffer binding unknown. `GlCompress.pushClient/popClient` now remember
  them at the push and bring them back at the pop. The capture also recovers by itself now (`tcHeal`): the draw that met an
  unknown unit waits, the next batch is followed again, instead of off for the rest of the session.
* **Terrain GPU culling still switched itself off.** Its check in `reduce()` ran for 120 frames but the error state was only
  cleared once, before the first; any OpenGL error from anywhere in the game in those frames counted. `reduce()` now clears
  before its passes each of those frames.

## nyxel_86: switches to find the drawing fault (terrain blocks missing since nyxel_79)

Report: blocks are sometimes not drawn (the block outline is there, the block is not). Cause not found by reading the code.
Switches, all on by default, to find which nyxel_79 change does it:
`-Dnyxel.glthread.forgetSome=false` (deletes empty the whole state table again), `-Dnyxel.glthread.listReplay=false` (matrix
mirror gives up after display lists again), `-Dnyxel.glthread.learnMore=false`, `-Dnyxel.glthread.captureDraws=false`,
and `entities.standInstances=false` in the config.

## nyxel_87: missing terrain pieces (element buffer binding of the state table)

Symptom (nyxel_79 on): a whole 16x16x16 piece of terrain (half an island) is not drawn; the block outline is still there.

Cause, found with a new random-sequence test (binds, deletes, links, viewport, push/pop against a fake driver that models vertex array
objects): the keys of the state table keep a marker in bit 55, and the "argument" field of a key is read back with a 24-bit mask, so
bit 55 was read as part of the argument. The check that sends the element array buffer binding to the small per-vertex-array table
(`tabFor`) compared against 34963 and never matched; the entry stayed in the main table and survived a vertex array change. After
`glBindVertexArray(A); glBindBuffer(ELEMENT, X); glBindVertexArray(B); glBindBuffer(ELEMENT, X)` the second bind was dropped as a
repeat, although B has its own element binding. An indexed draw of that region then has no index buffer and draws nothing. The same
mask error made `pixelStore(...)` and `groupOfKey(...)` never match (client pixel-store entries were not forgotten on glPopClientAttrib,
and attribute-pop groups for them were wrong).

Second fault found by the same test: the array buffer, shader-storage and draw-indirect bindings were filed under a key that depended on
whether the vertex array was known. After a vertex array delete an old answer stayed under the other half of the key and came back.
They are context state, so their key no longer depends on it; only the element binding does.

Fix: decode with a 23-bit mask everywhere (`key()`, `tabFor`, `forgetSome`, `groupOfKey`); `vkey` uses one key for everything but the
element binding. Test: /tmp/glt6 Test11 (300 sequences) went from 297 failing to 0; all earlier tests pass.

Not built against Minecraft.

## nyxel_88: fewer waits for the GL thread (state table, big client arrays, list names, focus grace)
From the nyxel_87-era run (`nyxel-gl-stats.txt`): at 600 fps the game thread waited 90 to 110 ms of every second for answers from the GL thread, and every wait is as long as the queue in front of it, so these waits were also what the sampler showed in the long frames (`GlThread.callSync0` 25 to 50 %).
- **Deletes forgot every binding.** `glDeleteBuffers`, `glDeleteVertexArrays` and `glDeleteTextures` with one name now forget only entries that hold that name (`GlCompress.forgetOne`). Before, each one emptied all array / element / texture bindings, so `glGetInteger(34964)` waited 107 to 127 times a second (45 to 62 ms/s) after region buffers and skins came and went. The stats line "state table emptied by" now also lists `[glDeleteBuffers of a bound name xN]` when a delete really hit a binding.
- **Client-array draws above 4 MB waited.** `glDrawArrays(first, count)` now copies only `(first + count)` vertices of each array's stride instead of the whole rest of the pointer's buffer (`GlThread.needBytes`); draws from a large scratch buffer were counted as "too big" 340 times a second (148 ms/s). Draws that are not `glDrawArrays` keep the old rule.
- **`glGetFloat(GL_CURRENT_COLOR)`** is answered from the last `glColor3f/4f` (22 a second, 3 to 26 ms/s). It survives array draws (Mesa keeps the current colour there) and ends at `glBegin/glEnd`, vertex-data display lists and a pop that changes it.
- **`glGenLists(1)`** takes names from a block of 64 (6 to 13 waits a second).
- **JOML `MemUtil`** is initialised by the class preload (a 150 ms class-init inside the first world frame, hitch list 5.0 s).
- **Background throttle** waits 1.5 s after the focus is lost before dropping to 15 fps: a focus flicker no longer shows as a run of 66 ms frames (the 70 to 88 s block in the hitch list was this limiter, `Background.pace` 70 to 87 % of the samples).
Test: `/tmp/glt6` fuzz now also sets colours, binds and deletes textures and reads `GL_CURRENT_COLOR` (300 sequences, 0 differ; a deliberately wrong texture forget gives 51 differ); `Test13` is `Test9` with 6 MB pointer buffers (500 of 500 draws queued).

## nyxel_89: fewer waits at the world join (HUD state answers, entity binding reads, class preload)

From the run after nyxel_88 (stats and hitches):

- `glIsEnabled(GL_BLEND)` / `(GL_ALPHA_TEST)` waited 45 to 58 times a second (15 to 43 ms/s). The HUD asks inside glPushAttrib/glPopAttrib; the answer was filed as a change from "unknown", so the pop put "unknown" back. An answer from the driver is now filed as the state at the push too, when nothing in the scope changed that entry and no wholesale forget happened since the push (`epoch`). Fuzz tests (Test10, Test11) cover it.
- `glGetInteger(34964)` / `(34017)` waited 120 to 170 times a second (up to 130 ms/s) from the entity renderer. It now uses `Bindings.arrayBuffer()` / `clientTexture()`, the same cached reads the other batchers use.
- ClassPreload now loads every client class under `net/minecraft/` (not the server, realms or datafixer packages) on the background thread; the 30 to 340 ms frames at the world join were first-time class loads and static initialisers (crafting, menus, entities).

Not built against Minecraft here; the GL tests ran against the fake GL.

### nyxel_90: leftovers from the same run

- Menus and the title screen were capped by vanilla at 30 fps (33 ms frames, read as hitches); the pacer now uses 120 there.
- `Background.pace`: the unfocused throttle starts after 10 s instead of 1.5 s; a launcher window keeping the focus while the game starts caused a 66 ms park (the 100 ms hitch at 7 s).
- `Tableau`: the armor stand look signature is computed once per game tick instead of every frame (it only reads tick-updated state); with 180 to 300 stands this was the per-frame cost before the instanced replay.
- Not changed: the Nyxel-GL thread's time in swapBuffers/blit (Zink driver), and OneConfig's own preloader thread. Our ClassPreload already runs at minimum priority with sleeps.

Not built against Minecraft (Tableau, MinecraftMixin and Background need the game classes).

### nyxel_91

- `lod.crowdFull` default 12 -> 8: only the eight nearest players (and anyone within `lod.crowdNear` blocks) get the full render pipeline; with 25 players in view this was about 0.8 ms each.
- Looked at and left as is, because the cost is a wait and not work: swapBuffers and glBlitFramebuffer on the GL thread (the present copy and the Zink swap wait for the GPU; the render thread only waits for it through the two-frame lag, 3 to 43 ms/s in the stats). OneConfig's preloader thread is not ours; Java thread priorities have no effect on Linux.

Not built against Minecraft.

### nyxel_92: OneConfig's preloader paced from here

OneConfig's `ClassPreloader` (source read) loads about a thousand classes with `getDeclaredMethods()` and rasterizes menu glyphs on its own thread, flat out (73 % of a core in the run, on 4 cores), then `OneConfigUIScreen.warmStep` draws a hidden copy of its menu for six frames in a row on the render thread while the title screen is up. Two optional mixins (`require = 0`, nothing happens if OneConfig is absent or different):

- `OneConfigPreloadMixin`: a 1.5 ms park after every 4 classes, and the glyph loop re-run through reflection with a 1 ms park between glyphs. Same work, spread out.
- `OneConfigWarmMixin`: at most one warm step per 400 ms (it returns "not finished" in between, as the original does), so the six steps are not six hitches in a row.

The compile check used stubs for the Mixin annotations; the mixins are untested against the real OneConfig jar. Not built against Minecraft.

### nyxel_93: the 15 fps title/connecting screen, and the HUD's driver questions

From the server-join run (frames.csv, 5 to 59 s):

- **15 fps for 27 s.** Frames of exactly 66.8 ms with 53 ms of "rest" from the connecting screen until the first click, and the same on the title screen in the run before (6 to 26 s). A game started from a launcher on X11 often does not get the focus, `Display.isActive()` is false, and `Background.pace` slowed the window to `fps.unfocused` (15). Now only a minimised (invisible) window is slowed; an unfocused but visible one never is. `fps.unfocused` is no longer used.
- **GuiEngine mirror trust** (55 `glIsEnabled(3042/3008)` waits a second at 60 HUD scopes a second means every scope was audited): a program, VAO or buffer left bound by the caller no longer counts as a wrong mirror, and the "ask the driver every time" mode that three differences switched on for the whole session now ends after 512 scopes (strikes reset).
- Seen, not changed: the first world frame parks in `glGenQueries` (TerrainTuner.init) behind the GL thread's backlog (335 ms), Reflex's own TimerQuery readbacks in the trace, `Apex-ClassPreload` triggering OneConfig's mixin transforms (that is the mixin cost of loading their classes at all).

Not built against Minecraft.

### nyxel_94: query names from a pool (the 335 ms first world frame)

The first world frame parked in `glGenQueries` (TerrainTuner.init makes 192 timer queries one at a time, each a wait for everything queued before it; Reflex makes more). `glGenQueries()` is now answered from a pool of names the GL thread makes ahead (`GlThread.QPOOL`, 256 at the first call, refilled in 128s below 96 left, queued without a wait). Only the very first call waits, once. Test6 (500 unique names) covers it.

### nyxel_95: more first-seconds waits

- `Legion.layerFor`: the first sight of a texture asked the driver six questions in a row (size, filters, wrap, internal format), each a wait for the GL thread, for every new texture at a world join (about 80 waits, 76 ms in the first 10 s). The GL thread now reads them by texture name with direct state access (`GL45C`, no binding touched) in a posted task (`GlThread.post`); until the answer is there that texture is drawn the normal way. If GL45C is not available the old questions are asked again.
- `Pacer.lateInput`: the extra SDL event poll before each frame (a round trip to SDL's main thread through JNI, the biggest block in the join hitch samples) runs at most once per millisecond.

Not built against Minecraft (Legion and Pacer need the game classes).

### nyxel_96: still armor stands tick every 4th tick

`NpcTickMixin`: a still armor stand (older than 40 ticks, not riding, not moved or turned) ran its tick every 2nd tick; now every 4th, and every time while its hurt or death timer is running. A lobby with 180 to 1700 entities cost 8 to 35 ms per game tick right after the join (`LivingEntity.tickStatusEffects` -> `DataTracker` reads under `ArmorStandEntity.tick` in the 233 ms hitch).

Looked at, nothing to change in code: `FrameHold.same` (39 float compares; the samples are the JVM still running cold code right after the join), `GlThread.awaitToken` (the one-frame-in-flight fence: it waits for the GPU, which is busy with first-time pipeline compiles and uploads), the 86 ms first terrain draw (Zink builds its pipelines at the first draw of each shader).

### nyxel_97: terrain shaders made ahead and kept

The first frames of every world compiled and linked the terrain shaders (an 86 to 335 ms frame, again on every server hop, because each world builds a new `ShaderChunkRenderer`).
- `ShaderChunkRenderer` keeps its linked programs in a static map (`SHARED`) that the next renderer reuses; `delete()` no longer deletes them, a resource reload does (`dropShared`).
- `dev.apex.misc.TerrainPrewarm`: while a screen is up and there is no world (title screen, server list), one program is made every 10 frames: every terrain pass with the fog modes linear (SMOOTH), none and exp. It stops when the first world starts; what is missing is built as before.

Not built against Minecraft (cannot compile here: the terrain engine and Minecraft classes). The Zink pipeline creation at the first real draw is not covered by this (it needs a draw).

### nyxel_98: zink pipelines built on the title screen, JIT warm-up

- `DefaultChunkRenderer.warmDraw(commandList, pass, fog)`: binds the program of a pass and fog variant (the renderer's `forcedFog` replaces the fog read from GL state), draws one quad of zero vertices through the real vertex layout, shared index type and `glMultiDrawElementsBaseVertex` (every matrix is zero, so it is clipped; no pixel is touched). Mesa zink builds its Vulkan pipeline at this first draw (80 to 130 ms in the first world frame before).
- `TerrainPrewarm.draw()` (called from `GuiScopeMixin` just before the screen is rendered, game frame buffer bound): one warm draw every 3 frames for each of the 9 programs (solid, cutout, translucent × linear, none, exp fog), with depth test/LEQUAL/mask/cull on, blend on for translucent; `glPushAttrib/glPopAttrib` (enable, depth, colour, polygon bits) puts the state back. `frame()` keeps making the programs one per 10 frames. Any exception ends the warm-up and logs one line.
- `JitWarm` (thread `Nyxel-JitWarm`, min priority, starts 4 s after launch, 3 ms of work per 15 ms, stops at the first world): runs private-data kernels of code the join and first frames use (JOML matrices and frustum tests, fastutil long maps, `AoMath` quad helpers, UUID/CRC/StringBuilder, Deflater/Inflater) so HotSpot has compiled them before the world starts. A kernel that throws turns itself off.
- JDK 25 can also start from an AOT cache with recorded method profiles (JEP 515): run once with `-XX:AOTCacheOutput=<dir>/nyxel.aot`, join a lobby for a minute and quit, then use `-XX:AOTCache=<dir>/nyxel.aot` in Prism's Java arguments. The log says at start whether the JVM has an archive. (The game's own classes come from Fabric's class loader, which the archive does not cover; the JDK and library classes and their profiles are.)

Not built against Minecraft; none of this could be compiled here.

### nyxel_99: join window

Run of 18:30 (frames.csv): the title screen is fine (1 ms frames), the first 4 to 6 s after the join run at 15 to 45 ms (frames without a tick 15 ms, with a tick 30 to 45 ms; warm: 2 ms and 1.5 ms ticks), i.e. 6 to 7 times slower in every section (world 9.4 vs 1.7, entities 4.8 vs 0.9, gui 3.4 vs 0.2): cold JIT plus the real work of the join (1,700 entities, 289 chunks).
- `HudHold.warm()`: the HUD picture's render target is created on the title screen (frame 40, after the swap). Its creation in the first world frame was the 305 ms frame at the join (gui 121 ms, 150 ms in `glTexParameterf` behind the GL thread).
- `Bindings`: the shortcut for "which array buffer is bound" was lost for the whole session after the first non-zero answer, and then every entity draw asked the GL thread (942 samples, the largest single warm cost on the render thread). 256 matching answers in a row now give it back.
- `NpcTickMixin`: still armor stands more than 32 blocks from the camera are ticked every 8th tick instead of every 4th (the join tick cost 8 to 20 ms with 1,700 stands loaded).
- The JVM arguments of that run (ZGC, no compile tuning) are the other lever; see the reply: `-XX:+UseParallelGC` (frees the concurrent GC threads on 4 cores) and `-XX:CompileThresholdScaling=0.25` (methods compile after a quarter of the calls, so the interpreted phase after the join is shorter), plus the AOT cache from nyxel_98.

### nyxel_100: join probe (the helper-thread cut was reverted)
Cutting chunk digest and particle fork to one thread would have made those features slower for a guess, so it is back to 2 and 2 helpers.
`JoinProbe` (thread `Nyxel-JoinProbe`): when a world appears, every 500 ms for 15 s one log line `JOIN PROBE +t s: <thread> <cpu %>, ... | jit <ms>`: the CPU share of the busiest threads and the time the JIT compilers worked. The next run shows whether the extra threads (GL thread, uploads, digest, fork), the JIT or the render thread take the time after a join.

### nyxel_101: startup work moved out of the way (JOIN PROBE, run 18:46)
JOIN PROBE for 15 s after the join: the JIT compilers worked 0.5 to 2.8 s of CPU per 0.5 s (2 to 3 of the 4 cores) for the whole time, the game thread 33 to 70 %, the GL thread 23 to 60 %, `Apex-Cull` 11 to 17 %, and OneConfig's class preloader still 49 % at +2 s. Title screen choppiness and slow launch were not in build 22; this build starts 3,400 class loads, a JIT warm-up, a shader prewarm and the GL thread during them.
- `ClassPreload` starts after the first screen has been up for 1.2 s (4 s at most), and sleeps 3 ms every 16 classes (was 2 ms every 64).
- OneConfig preloader: one class in two waits 3 ms; while a world exists every class and glyph waits 20 ms.
- `JitWarm` starts after 20 s on the title screen (it only adds compile work right before the JIT is busiest).

### nyxel_102: GUI mirror drift, preload pacing (run 18:51, build 101)
- Log: `GUI engine: the state mirror differed from the driver three times` came once a second after the join. The driver had blend factors 770,771,770,771, the mirror 770,771,1,0: a direct `glBlendFunc` is not seen by GlStateManager's hooks. Each time the engine went back to driver queries (`glGetInteger` 500 ms and `glIsEnabled` 150 to 350 ms per 10 s in the GL thread report). `GuiEngine` now reads the four blend factors from the GL thread's table (answered without waiting) at every scope and no longer counts them as a mirror difference.
- `ClassPreload` loads nothing for 12 s after a world appears (it ran straight into the join: 3362 classes, ended the second the join began), and sleeps twice as long as each slow class took.
- Not changed: the `Error executing task` NPEs at quit (packet tasks run with no world after leaving the server; they only appeared once, at the moment the game was closed).

### nyxel_103: binding queries inside display-list recording (gl-stats of build 102)
- 102 removed the GUI mirror waits (glGetInteger(34964) 45 to 100 ms/s, glIsEnabled(3042) 20 to 35 ms/s are 0 to 1 ms/s now). Two windows still showed `glGetInteger(34964)` and `(34017)` 128 times a second at 0.8 ms each (100 ms/s): armor stands being recorded into display lists. `GlCompress.answer` returned "unknown" for every query inside a list. Buffer, vertex array, program and client-unit bindings are not compiled into lists, so those four are answered from the table there too.
- `GL thread busy` mostly counts `swapBuffers` (40 to 50 %) and `glBlitFramebuffer` (12 %), the present path, not game work.
- Left: `glGetInteger(2915)` (fog start) 5 to 9 times a second, about 1 ms each; the table does not follow glFogf.

### nyxel_104: fog start/end, quit-time packet tasks
- `GlCompress.answer`: `glGetInteger(2915/2916)` (fog start/end, 5 to 9 waits a second at about 1 ms) is answered from the table when the setter was `glFogf`; the float is rounded as the driver does.
- `TaskBudget.pending`: on the frame the world goes from loaded to null, the queued tasks are dropped. They were packet tasks for a world that no longer exists (the `Error executing task` NPEs when leaving a server).
- `GL thread busy` is the present path (`swapBuffers` 40 to 50 %, `glBlitFramebuffer` 12 %): the thread waits for the GPU/compositor there; draw and state calls are 5 to 10 % of its samples.
- `TerrainPrewarm.all()` (end of the resource reload, `MinecraftMixin.apex$reloaded`, after `dropShared`): all 9 terrain programs are compiled and their zink pipelines drawn once while the game is still loading. Before, one program or one draw every few frames on the title screen made 18 visible hitches of about 100 ms (frames.csv 6.97 s: 104 ms, 7.11 s: 97 ms with the time in `afterPresent` = `TerrainPrewarm.frame` -> `precompile`). If anything throws, the step-by-step path runs as before. Launch gets longer by the time the log line "Terrain shaders and pipelines made ahead during loading: 9 programs in N ms" gives, behind the splash screen.

## nyxel_105

- FogMirror: the self-check (`verify`) asked the driver for fog start, end, mode and enable, which drains the whole GL queue (3-7 ms each). It ran about 2-4 times a second at 300-600 frames/s (gl-stats of build 104: glGetInteger(2915) 3-7 ms/s). It now runs once after 2048 reads and then every 262144 reads.
- ClassPreload: the preload list is ordered so that this mod's classes, the previous terrain renderer and every game `render`, `entity`, `model` and `particle` class load first, and those are not held back by the 12 s pause after a join (the rest still are). In the frames.csv of build 104 the join was 4 s after the title screen appeared; ents_ms was 10-36 ms for about 100 entities in the first 3 s (2 ms later), the pattern of classes still being loaded on the render thread.

## nyxel_107

- ClassPreload: the game's classes in the Ornithe build have intermediary names (`net.minecraft.unmapped.C_...`), so the `render`/`entity` name test of nyxel_106 matched almost none of them and the 12 s pause after a join still held back the classes the first world frames draw (JOIN PROBE of the 106 run: no Apex-ClassPreload CPU until +12 s; entity frames of 10-36 ms in the first 3 s). Every `net.minecraft.` class is now loaded without the join pause (still at the duty-cycle limit of a third of one core).
- ThreadNice (new): the JOIN PROBE of the 106 run showed the JIT compilers working 1.0 to 2.5 s of CPU per 0.5 s for 15 s after a join on 4 cores, next to the render thread (60 %), GL thread (45 %), chunk building, culling and graph search: more runnable threads than cores. Linux keeps a nice value per thread and an unprivileged process may lower it for any of its own threads (`setpriority(PRIO_PROCESS, tid, n)`, called through the foreign function API by reflection, no JVM flag). A scanner thread (every 100 ms for 3 minutes, then every second, since compiler threads start on demand) sets: C1/C2 compiler threads 12; JFR (FastProf), JitWarm, JoinProbe 19; ClassPreload, the OneConfig preloader, texture predecode, warm-up, Kotlin dispatcher workers 15; chunk builders, graph search, digest workers, culling 5. They still use every free core, but a render or GL thread that wakes up takes a core from them at once. The Client thread and Nyxel-GL are untouched. Log line: "Background threads (JIT compilers, profiler, warm-ups) run at a lower priority than the game threads". Tested on Java 21 in the sandbox: nice 12/12/5/19 read back from /proc.
- ClassPreload: starts at once (while resources load, before any frame) instead of 1.2 s after the first screen; holds back 1.2 s when the first screen appears; this mod, the terrain engine and the terrain engine classes first, then the game; no pause after a join.
- OneConfig preloader pacing: 4 ms per class while a world is loaded (was 20 ms), 1 ms otherwise (was 2-3 ms); its first HUD/compose frame was 162 ms on the render thread in the 106 run because the preloader was still working through its list 40 s later.
- WorldRendererMixin: the game's setWorld calls reload() (which built the terrain renderer for the old world and started a chunk builder thread) and then Nyxel's setWorld handler built it again (destroy + new ChunkBuilder, each waits for its worker thread to end). The log of the 106 run had 6 to 10 "Stopping/Started worker threads" pairs per lobby change and two 34-47 ms hitches (RenderChunk.cancelCompile, ChunkBuilder.<init>). reload() is now skipped while setWorld runs; if setWorld built nothing (same world) the reload is done after it.
- FogMirror verify rarer (nyxel_105).

## nyxel_108
- Armor stands (Tableau): the join hitch log of the 107 run shows 742 stands drawn normally in the first frames of a lobby (71 ms, 54 ms and 32 ms of entity time in three frames in a row; 14 878 matrix calls in one frame). Every stand had its first draw as soon as it came into view. Now at most 16 stands (and holograms) get their first draw per frame (`Tableau.admit`, return value `SKIP`; the mixin cancels the render for that frame). A stand that was drawn once is never skipped, so nothing flickers; a lobby fills in over about 45 frames, a fraction of a second at the frame rates it has. After the first draw the stand is captured and drawn as an instance as before.
- Terrain tuner: its GPU timer queries were read every frame during a probe (463 driver questions a second, each draining the GL thread's queue: 40 to 100 ms per second of waiting in the gl-stats). It now asks every sixth frame, with one availability question for all finished frames (12 slots instead of 8), and probes less often once the same choice came out twice (20 s, 40 s, 80 s, 160 s, 320 s apart). Every probe frame in a bad configuration is a slow frame, so fewer probes are fewer slow frames.
- OneConfig warm scene: one step every 100 ms instead of 400 ms. The run joined three seconds after the first title frame, so the six steps (2.4 s) had not finished and the HUD built its compose state in the first world frame (162 ms).

## nyxel_109
- Lobby hops: the stacks of the 107 run show the game's own chunk storage (`RenderChunkStorage`, about ten thousand `GlListRenderChunk` objects with a display list each at render distance 12) being built (`RenderChunk.setOrigin`) and released (`RenderChunk.cancelCompile`, a lock per chunk) under `WorldRenderer.reload` at every world change: the 34-47 ms frames. Nothing draws from it (the terrain engine renders the terrain). New `VanillaChunkStorageMixin` keeps it at distance 1 (3 x 3 columns) in `<init>` and `setViewDistance`; a lookup outside answers null as at the edge of the loaded area.
- First draws of remote players: `Tableau.admitPlayer`, at most 3 players are drawn for the first time per frame (the 107 run: 15 ms for 14 players in one frame); a player drawn before is never skipped.
- Game chunk code warmed before the join (`JitWarm.gameKernels`): packet handling in the first seconds had `WorldChunk.populateHeightmap` (27 samples) and `WorldChunkSection.validateBlockCounters` (22) as its biggest blocks (49 of 201), both interpreted. Once the title screen is up they are run on private sections for 5 ms every 13 ms until the join, so they are compiled when the first chunk packet arrives. Log line "JIT warm-up of the game's chunk methods".

## nyxel_110
- JOIN PROBE now also prints, per half second, how long the Client thread and Nyxel-GL were ready to run and had no core ("waited for a core N %", from /proc/self/task/<tid>/schedstat). The 106 run's probe: Client thread 55-75 % of a core, Nyxel-GL 30-50 %, chunk builders 10-50 %, culling 13 %, JIT 1.0-2.5 s of compiler work per 0.5 s (2 to 5 cores' worth) for 15 s. The GL thread was not the limiter (about 40 % busy; the game thread waited for it 7 % of the time); the compilers are the largest user of the machine. The new lines show whether the Client thread's missing 40 % is lost to the scheduler.

## nyxel_112 (the game thread's waits for the GL thread)
The folded stacks of the 107 run (42 349 samples of the Client thread) show where it parks: 12 241 samples in Unsafe.park, 5 333 of them the Reflex frame limiter (meant), 7 237 in GlThread.callSync / callSync0, which is the game thread waiting for an answer while the GL thread drains its whole queue. Largest callers: Legion.flush glGetInteger 3 326, ChestBatch.flush glDrawArrays 1 497, GuiEngine.verify glIsEnabled 668, SectionLod.frame glGetFloat 289, EntityEngine.draw glDrawArrays 231 (the fallback when the vertex array path says no), Legion.flush glGetFloat 166, GuiEngine.verify glGetFloat 144, StillCache.wholeRecord glGetInteger 144 and wholeFinish 101. That, not the GL thread's own load (30-50 % busy), is why the Client thread was on a core only 60 % of the time.
- Legion.flush: fog on/mode from FogMirror, alpha test from LegionState, the reference from the GlStateManager.alphaFunc calls (the driver is asked the first time and every 256th flush; a difference makes it ask every flush until it agrees), the four glint blend factors from LegionState (checked by verify()).
- ChestBatch: draws from the shared streaming buffer (StreamVbo, same layout and offsets as BeBatch) instead of client memory.
- GuiEngine.verify: the first 64 scopes, then every 32nd. SectionLod.frame: projection read every 4th frame.
- Not changed: EntityEngine's client-array fallback, StillCache's matrix depth queries, Reflex's own GPU timer queries (another mod).

## nyxel_113
- VanillaChunkStorageMixin crashed the game at the first world load (109 to 112): "@ModifyVariable handler before super() invocation must be static"; the constructor handler is now static (the setViewDistance handler stays an instance method).

## nyxel_114
- StillCache: the matrix stack depth check of a recording (glGetInteger(2979) at the start and the end, two GL-queue drains per recording, 245 samples in the 107 run's stacks) now compares pushes minus pops seen through GlStateManager (`MatrixMirror.net`); a recording that leaves the stack deeper or shallower is still dropped.
- EntityEngine client-array fallback: the state of the array buffer and client texture unit is read every 25 ms instead of every 2 ms.
- Reflex's GPU timer query (glGetQueryObjecti64, 113 samples): GlThread's query cache already answers the availability question and the result of a query it has looked at without waiting; what is left is the first RESULT question for an id nobody asked about before, which has to be answered by the driver. Left as it is: answering it with a made-up value would feed Reflex wrong GPU times.

## nyxel_115 (superpatch after the 114 run)
Evidence from the 114 run: fps per second after the join 15, 44, 56, 81, 111, 156, 220 (10 s to reach 200); the folded stacks (11 463 samples); the launch JFR; the JOIN PROBE scheduler lines (Client thread waited for a core 0 %, Nyxel-GL 20-35 %); a 469 ms freeze two seconds after a lobby hop with four "Stopping/Started worker threads" pairs.
- LEGION ring 3 -> 8 regions. `Legion.flush -> GlThread.awaitToken` was 851 samples, 7.4 % of the whole run: with three regions the region to reuse was the one of three flushes ago, which the GL thread (one to two frames behind the game thread) had often not even reached, so every such flush made the game thread wait for the GL thread and the GPU, a full sync in the middle of the frame. Eight regions (about 67 MB of mapped memory) are always done by the time they come round again.
- Chunk builder shutdown no longer blocks the render thread (ChunkBuilder.shutdownThreads): the queue is stopped, the worker ends after the job it has, and what that job delivers into the old section manager is freed on the render thread by `RenderSectionManager.reapDestroyed()` (called from runAsyncTasks) once the workers have ended. Every lobby hop rebuilt the terrain renderer up to four times (two respawn packets, each world change), and each rebuild waited for a worker.
- Class preload waits for the first screen again (as build 23 did) and pauses 12 s after a join: the launch JFR shows the Client thread blocked 10-37 ms at a time in `MixinTransformer.transformClass` (one global lock) while Apex-ClassPreload held it; that is the slower launch.
- OneConfig's class preloader: nothing while the game loads (same lock), nothing for 25 s after a world appears (it took 27 % of a core on average in the world), paced as before otherwise.
- FirstSight (new): at most 16 entities drawn for the first time per frame and at most one of a kind never drawn before; the hitch log after the join had a skeleton at 17 ms, a creeper at 10 ms, 35 item frames at 9.9 ms in single frames. Applied in the inlined visibility test and in EntityRenderDispatcher.shouldRender; the local player is never held back; an entity drawn once is never held back.
- End portal batch: integer colour per vertex (BufferBuilder.color(float) was 99 of the pass's 259 samples).

## nyxel_116
- The 469 ms freeze (114 run, two seconds after a lobby hop) was the garbage collector. frames.csv: the heap grew steadily to 6044 MB of the 6500 MB maximum, the freeze frame ran a collection, and the heap was 1114 MB right after. ZGC let the heap fill up before collecting, so the game thread waited inside an allocation (an allocation stall; the profiler's own thread stalled too, which is why that frame had only seven samples, spread over ordinary code). New `GcTune`: with ZGC it sets HotSpot's SoftMaxHeapSize at run time through the JVM's management interface (a "manageable" setting, no command-line flag) to half the maximum heap, at least 2 GB, at most 3 GB, so ZGC collects with gigabytes of headroom. A value set by the user is kept; if more than 60 % of the soft limit is still in use after a collection, the limit is raised. Log line "GC: ZGC starts collecting at ...". Tested on Java 21: the option reads back as set (origin MANAGEMENT).
- JitWarm's chunk kernels allocated 750 MB in the two seconds before the join (a new chunk and new sections every round, JFR allocation samples); they now reuse one chunk and one section.
- JIT compiler threads are no longer lowered in priority. Until they are through their queue the game's code runs interpreted: with them at nice 12 (107 to 115) fps after a join took 7 s to reach 200, without it (106) 3 s; five skeletons cost 6 to 11 ms in every frame for 1.5 s. Chunk meshing threads go to nice 10 instead (they only decide how soon new terrain appears).
- EntityWarm (new): on the title screen every common kind of entity (31: the mobs, animals, villagers, golems, two players with the default skins; armor stands and the boss mobs left out) is made in a private client world that is never shown, given armour and a weapon where lobbies give them one, and drawn the way the inventory screen draws the player, with colour and depth writes off. First one kind every sixth frame (class set-up, textures, linking: the one-time part of a first sight), then all of them round-robin for at most half a millisecond every second frame until each was drawn 400 times or the player joins, so their code is compiled before it is needed. A renderer that throws is skipped and the matrix stack put back; three failures end the warm-up. Log line "Entity renderers warmed on the title screen".
- Section rebuild marks deduplicated per frame (SimpleWorldRenderer.scheduleRebuildForChunk): the light engine changed 2.6 million cells in ten seconds after a join and every change marked the 3 x 3 x 3 box around it again; a section already marked in this frame is skipped until the rebuild tasks are submitted.

## nyxel_117 (steady-state frame time, from the 114 run's folded stacks: 11 457 render-thread samples)
- Window events read once per frame instead of up to three times (PylonDisplayMixin): SDL_PollEvent on X11 was 626 samples (5.5 %), 470 of them in the poll right after the swap. When a late input poll (Reflex, the frame limiter) ran in the last 50 ms, the poll after the swap is skipped; the late one reads every queued event before the tick, and the window is never left unread for more than 8 ms.
- Matrix mirror (gl/GlMirror, game thread, 677 samples): translate, scale and rotate update the current matrix in place (12, 12 and 36 multiply-adds) instead of building a 4 x 4 matrix and multiplying (64 plus two new arrays each); a push takes a spare array left by an earlier pop instead of clone(). Checked against numpy for all three.
- GUI text runs (GuiEngine.bytes, 254 samples): one state check, one capacity check and a straight loop for the whole run instead of one per quad and a call per vertex.
- Light engine share of the frame lowered to 3 / 6 / 10 % (job age under 2 s / 2-8 s / over 8 s; was 5 / 9 / 15 %), at most 2 ms a frame (was 3): it was 9 % of the render thread, almost all for lamps that switch on and off in lobbies.

## nyxel_118 (presentation on Zink)
The GL thread statistics of the 114 run: the buffer swap took 0.7-0.9 ms per frame whatever the frame rate (9 % of the GL thread at 112 fps, 48 % at 718 fps), plus 13 % in the blit that copies the frame to the window (the blit is the first use of the window image, which waits for one to be free). With the game's vsync off Zink's Vulkan swap chain runs in immediate mode, and Mesa's X11 swap chain then presents on the calling thread and waits for the X server there. Overdrive (pre-launch, before the GL context) now sets, when Zink is in use and the player has not set them:
- `MESA_VK_WSI_PRESENT_MODE=mailbox`: the swap chain hands every frame to its own present thread and the swap returns at once; the newest finished frame is shown at each screen refresh, without tearing, and the frame rate stays unlimited. `-Dnyxel.present=immediate` keeps immediate mode (tearing), `-Dnyxel.present=default` leaves it to the driver. Note: the game's vsync setting no longer limits the frame rate while this is set.
- `vk_x11_override_min_image_count=4`: spare window images, so the blit never waits for the X server to give one back.
Both appear in the OVERDRIVE log line.

## nyxel_119 (present thread)
- The buffer swap leaves the GL thread. At start a second OpenGL context sharing everything with the game's one is made (the same way as the upload contexts) and made current on the same window by a new thread, "Nyxel-Present". To Zink that is just another thread with a context on the window, which OpenGL allows; it does the swap (SDL_GL_SwapWindow) there, under the same window lock as before. The GL thread, in the swap task, submits the frame (glFlush, so the copy into the window image is on the GPU queue ahead of the swap), hands the swap over and goes on with the next frame's calls. The next copy into the window (RenderTarget.draw, the frame loop's blit, loading screens) first waits for that swap (GlThread.beforeWindowWrite, a queued wait), so a window image is never written while it is being presented; a frame that reached the window without such a copy is swapped on the GL thread as before. One swap in flight at a time. If the second context cannot be made or a swap throws, swaps go back to the GL thread and the log says so. -Dnyxel.present.thread=false keeps the swap on the GL thread. GlThread compiles (javac, sourcepath); not run on Zink here.

## nyxel_120
- 119 crashed in Zink (SIGSEGV in libgallium-26.2.5.so) about a second after the title screen's first frames, right after "buffer swaps run on Nyxel-Present". Zink's window images (kopper) belong to the context that draws into them; a swap issued from a second context on the same window is not something it survives. The present thread is now opt-in (-Dnyxel.present.thread=true), the swap is back on the GL thread. The mailbox present mode and the four swap-chain images from 118 stay: with them the swap no longer waits for the X server, which was the point.

## nyxel_121 (present pacing)
- Why the second-context swap of 119 cannot work on Zink: in Mesa's kopper swap path the context that swaps flushes the window image for presentation (flush_resource: it records the image as "to present" and makes its batch signal the semaphore the present waits for). Only the swap does that; no OpenGL call lets the drawing context do it on its own. A swap from a second context therefore presents an image that context never prepared, and Zink crashed (libgallium SIGSEGV, 119). A frame can only be presented by the context that drew it, on the thread that holds that context. The present thread stays opt-in (-Dnyxel.present.thread=true) for drivers where it works.
- What 121 does instead: in mailbox mode (118) the display shows one frame per refresh and drops the rest unseen, yet every frame still paid the window copy and the swap on the GL thread. Now frames are still made at full rate, but copied to the window and swapped at most 3 times per refresh (refresh rate from SDL_GetCurrentDisplayMode); the other frames skip both and only do their bookkeeping (fences, frame count). The newest frame on screen is at most a third of a refresh older than with a swap every frame. -Dnyxel.present.perRefresh=N changes the factor, 0 presents every frame. Log line "mailbox present at ... Hz".

## nyxel_122 (pipelined submission, no present pacing)
- Present pacing (121) is off by default again: it added up to a third of a refresh of latency. -Dnyxel.present.perRefresh=3 brings it back.
- Where the swap time goes on Zink: with Zink's threaded submit, the swap (flush_frontbuffer) ends the frame's command batch, hands it to Zink's submit thread and then waits until that thread has submitted it. Upstream Mesa removed that wait after 26.2.5 ("zink: remove extra fence wait in flush_frontbuffer", 33f0fecca0); Mesa 26.2.5, the version here, still has it. With one batch per frame, the wait is the submission of the whole frame.
- Now the frame is flushed twice before the swap: at the start of renderEntities (the opaque terrain is drawn) and at its end (the entities are drawn), ChestFlushMixin. Each glFlush is queued like any game call; on the GL thread it hands that part of the frame to Zink's submit thread and returns, so the submission runs while the GL thread issues the rest. The swap then only waits for the hand, the GUI and the copy into the window. Nothing waits for the GPU and no latency is added. -Dnyxel.glthread.midFlush=false turns it off.

## nyxel_123 (checked against the Zink sources of 26.2.x the user sent)
- zink_screen.c, zink_flush_frontbuffer (the swap): `pctx->flush(PIPE_FLUSH_END_OF_FRAME)` and then, with threaded submit, `util_queue_fence_wait(&bs->flush_completed)`: the GL thread waits until Zink's flush thread has submitted the frame's last batch. The flush thread works in order, so this also waits for everything queued before it, including the previous frame's present job (kopper_present, vkQueuePresentKHR).
- zink_kopper.c, zink_kopper_present_queue: on X11 (cdt->async) the present itself runs on the flush thread; RADV has no implicit-sync workaround (no fence wait in kopper_present). In immediate mode vkQueuePresentKHR does the X11 work inside that job; in mailbox mode Mesa's WSI hands it to its own thread, so the job is short.
- zink_context.c, zink_flush / flush_batch: a flush with work ends the batch, queues it on the flush thread and starts a new one, with no wait (zink_end_batch only appends and queues). A flush with no work waits for the last batch (sync_flush), so a flush is only placed where something has been drawn.
- So 122's split holds: with flushes after the opaque terrain, after the entities and (new in 123) before the HUD, the batches are submitted by the flush thread while the GL thread issues the rest, and the swap's wait covers only the HUD and the copy into the window.
- The second-context swap of 119: zink_flush_frontbuffer asserts the image was acquired and presents res->obj->present, the semaphore set by the batch of the context that drew and acquired the image; a swap from another context presents with that context's state, which is what crashed. Confirmed in the source; the present thread stays opt-in.
- vk_x11_override_min_image_count does not add spare images for Zink: kopper asks for exactly caps.minImageCount, and max_acquires = images - minImageCount + 1. Harmless, left in.

## nyxel_124 (present thread, second design: the game's context never touches the window)
Zink's swap (zink_flush_frontbuffer, 26.2.5 source) makes the swapping thread wait for Zink's driver thread (threaded_context_unwrap_sync) and its submit thread (flush_completed). 119 crashed because a second context swapped a window image the first context had drawn and acquired; the present semaphore belongs to the context that drew it.
Now the roles are split like two separate programs:
- At start-up, once "Nyxel-Present" is running with its shared context on the real window, a hidden 16 x 16 SDL window is made on the main thread and the game's context is moved onto it (a queued task on the GL thread, after the last frame swapped the old way). From then on the game's context never draws to, acquires or swaps the real window.
- Per frame, in place of the copy into the window (MinecraftMixin's present redirect, and RenderTarget.draw for loading screens), the GL thread copies the game's target into one of three shared textures with a direct-state-access blit (glBlitNamedFramebuffer: no binding the game or GlCompress relies on is touched; the scissor test, the only state a blit sees, is switched off around it), drops a fence, flushes and goes on. The swap task does only the frame's bookkeeping.
- "Nyxel-Present" takes the newest frame, makes its GPU wait for that fence (glWaitSync: the thread itself does not wait), copies the texture into its own window, drops a read fence and swaps. Zink's waits in the swap hold only this thread, and its queue holds one copy. A texture is written again only after the GPU has done the present thread's read of it (glWaitSync on the read fence in the GL thread's context). A frame overtaken before it was shown is skipped, as in mailbox mode.
- The game's vsync setting goes to the present thread's window. If the present thread stops or a hand-over fails, the next swap task moves the game's context back to the real window and swaps it there.
- LWJGL 3 functions are called by method handle (the mod compiles against the LWJGL 2 API). GlThread and PylonGl compile (javac, sourcepath); nothing of this has run on Zink. -Dnyxel.present.thread=false keeps the old swap.

## nyxel_125 (the handover no longer waits, title screen, hitches)
- 124 moved the swap wait instead of removing it. The gl-stats show it: GL32C.glFenceSync (the handover fence) took 29 % and the game's own fences (GL32.glFenceSync) 7.8 % of the GL thread, against 0.3-0.6 % in 123. Mesa creates a fence with a deferred flush only while no other context shares objects (main/syncobj.c, `Shared->RefCount == 1`); with the present thread's shared context every fence is a full flush through Zink's threaded context, which waits for that thread to run everything queued. Zink's glWaitSync on such a fence does nothing (zink_fence_server_sync returns at once without a semaphore): cross-context order comes from submit order on Zink's one queue.
- So Overdrive now sets GALLIUM_THREAD=0 on Zink while the present thread is on (only if you did not set it; -Dnyxel.zink.tc=true keeps the threaded context). Nyxel's own GL thread already is the API thread; Zink records on it directly, a glFlush is a submit in queue order, a fence is a submit, nothing waits for a second driver thread. The handover then uses no fences: the GL thread copies the frame and flushes (its submit), the present thread reads after it (its submit is queued later) and gives the texture back only after its swap has submitted the read. With the threaded context on, the fences stay as in 124. The log says which ("Present thread: ... no fences" / "... with fences").
- Title screen background: the panorama is drawn into the window's own frame buffer and copied back for the blur; the game's context is on the hidden 16 x 16 window now, so the copy read nothing. TitleScreenPanoramaMixin gives the panorama its own 256 x 256 target.
- GlCompress: a delete (glDeleteTextures, glDeleteBuffers) scanned the whole state table (up to 1 M entries): forgetOne was 60-78 % of 40-65 ms frames. The table now keeps an index (binding keys, texture-parameter keys per texture name); a delete touches only those.
- GlMirror.write used Field.setX; the first call per field made the JVM define an accessor class (283 ms in the frame where the first player's armour layers were replayed). Unsafe, like the reads.
- gl-stats file written on a background thread (66 ms frame).
- Map art: at most two map textures converted and uploaded per frame (110 ms frame when a lobby's maps arrived at once); the rest follow in the next frames.

## nyxel_126 (toward 0.5 ms frames: the GPU is the limit)
- What the 124 log says about the 1.5 ms frame: 58 % of the render thread is io.tythee.ReflexScheduler.sleep (Reflex holds the frame start until the GPU is free, one frame in flight). The game thread's own work is about 0.55 ms; the frame time follows the GPU, about 1.0 ms a frame (66 % busy at 650 fps). In a lobby window (240-270 s) the terrain alone took 0.57 ms of GPU for 2.2 k triangles in 4 commands: the GPU-driven path's fixed cost (full depth copy, an 11-level Hi-Z reduce with a barrier per level, two culling phases, every one a render pass break on Zink) for almost no geometry.
- The terrain tuner now also measures the terrain engine's own CPU-built multi-draw (configurations 4 and 5: no compute, no depth copy, no pyramid, with and without the depth prepass) next to the four GPU-culling configurations, with the same GPU timestamps (DefaultChunkRenderer brackets the normal path through TerrainDrawHook.plainBegin / plainEnd). The cheapest one wins, as before only by 5 % or more, and the choice is measured again after the hold time, so dense terrain goes back to GPU culling by itself. The log line "Terrain tuner: ..." lists all six times.
- Audio: the listener update no longer unparks the audio thread every frame (1.5 % of the game thread); that thread runs every 7 ms and picks it up.

## nyxel_127 (the rest of the GPU frame: measured, and one full-screen copy less)
- Render ring (PresentRing): the game's render target draws into one of four textures in turn. At the present the texture with the finished frame goes to the present thread as it is (GlThread.ownWindowPresentTexture) and the next one is attached to the render target (colour attachment and colorTextureId). The full-screen copy from the render target into a slot texture (one blit per frame on the GPU, one call on the GL thread) is gone; the present thread's copy to the window is the only one left. The next texture is the one of four frames ago; a queued GL-thread task (GlThread.ringReuse) makes sure the present thread has submitted its read of it before the frame's first command, and drops a frame of it still waiting to be shown. A render target rebuild (resize) rebuilds the ring. Loading screens keep the copy. -Dnyxel.present.ring=false keeps the copy for everything.
- GPU time per part of the frame (GpuSections): timestamps at frame start, entities start/end, HUD start/end, present start/end, issued and read back on the GL thread only (read four frames later after an availability check, never waited for). nyxel-gl-stats.txt gets one line every 10 s: "GPU ms per frame (timestamps, game context): frame start to entities (sky, terrain, clouds) ...; entities and block entities ...; after entities to HUD (particles, water, hand, outlines) ...; HUD ...; after HUD to present ...; copy for the present thread ...", plus the present thread's own copy to the window and the counts of frames handed over and shown. -Dnyxel.gpu.sections=false turns it off.

## nyxel_128 (joins and lobbies)
From the join and lobby windows of the 124 run:
- Skins: a cached skin was read, decoded and processed (SkinImageProcessor) on the render thread in HttpTexture.load, one player at a time as they came into view: frames of 30-60 ms after a join with SkinManager.register / SkinImageProcessor.process / the upload copy in them. HttpTextureMixin now hands the read and the processing to a worker (SkinAsync, "Nyxel-SkinDecode"); the result is handed back on the render thread, at most two per frame, through vanilla's setImage (uploaded at the next bind, the skin manager is told as before). Until then the player wears the default skin, as with a skin still downloading. A bad cache file is downloaded again, as vanilla does.
- Name tags: at most eight new label meshes per frame (162 ms with 133 hologram armor stands, all in the label path); a label over the budget appears a frame or two later. The mesh cache holds 2048 texts in a 4x bigger buffer (it was emptied at 512, i.e. every few seconds in a lobby whose holograms change, and every label was rebuilt after that).
- Chunk graph: when last frame's search is still running, the frame draws with the lists it has and does the terrain setup next frame instead of waiting for the search (RenderListManager.finishPreviousGraphUpdate, 3 % of the render thread in the join window). Nothing that needs the lattice to itself runs during the search, as before; after eight skipped frames in a row it waits. -Dnyxel.graph.noWait=false waits every frame.
- End portals: the texture coordinates are solved once per quad and stepped across the corners (identical to 1e-13; it was the whole texgen and texture matrix chain per vertex, 6 % of the render thread in a lobby with portals).
- Light engine: its slices take 3/4/5 % of the frame time (was 3/6/10 %) and never more than 0.8 ms in one frame (was 2 ms); lobby lamps that never stop toggling kept a job "old" for good (7 % of the render thread in the join window).
- Map art: two map uploads per frame (from 125).

## nyxel_129
- Title screen: the panorama's own 256 x 256 target (125) is cleared (colour and depth) every frame before the panorama is drawn. Its depth buffer started out as leftover memory, so the cube faces failed the depth test in random places: torn, then gone.

## nyxel_130 (cache sizes x3)
Every bounded cache is three times as big; tables indexed by a hash mask need a power of two and are four times as big.
- x3: chat line formatting 768 lines, item model lists 4608, skull textures/ids 1536, glyph runs 18432, animated textures on the GPU 576 MB, decoded sounds 192 MB, async sound cache 3072, still-pose shapes 6144, texture predecoding 72 M pixels, name-tag GPU meshes 6144 texts in a 3 M-vertex buffer, CPU label meshes 1536, Legion meshes 1536 in a 48 MB buffer, name-tag widths 1536.
- x4: sign text 32768 slots, display names 1024 slots, GL state table up to 4 M entries (journal slab 16 M).

## nyxel_131 (lobby spikes)
- The 124 frames over 8 ms after a lobby join (25-30 s) are not single slow calls: everything in them is slow at once (world 3-12 ms, entities 2-11 ms, HUD redraw 2-4 ms, tick up to 5 ms) while the JIT compiles 33 s of CPU in 15 s on 4 cores. One wait inside them is avoidable: every first draw of a model part or item allocates a display list, and the name pool for glGenLists(1) was refilled 64 names at a time with a wait for the whole GL queue. Now 1024 names per block, and the GL thread makes the next block in the background while a quarter of the current one is left: the game thread no longer waits for display list names.

## nyxel_132 (cache sizes x6 of the original)
Every bounded cache is six times its original size (twice 130's); hash-indexed tables, which need a power of two, eight times: chat formatting 1536 lines, item model lists 9216, skull textures/ids 3072, glyph runs 36864, animated textures on the GPU 1152 MB, decoded sounds 384 MB, async sound cache 6144, still-pose shapes 12288, texture predecoding 144 M pixels, name-tag GPU meshes 12288 texts in a 6 M-vertex buffer (120 MB), CPU label meshes 3072, Legion meshes 3072 in a 96 MB buffer, name-tag widths 3072; sign text 65536 slots, display names 2048 slots, GL state table up to 8 M entries (slab 32 M). These are limits: memory grows only as far as a scene fills them.

## nyxel_133 (from the 132 lobby-hopping run)
- Skins: 128 moved the decode off the render thread but left vanilla's "is the cache file there" (File.isFile) on it; on this machine one stat cost up to 25 ms (HttpTexture...cached / UnixFileSystem.getBooleanAttributes0 at 29-75 % of frames of 33-191 ms, also for player heads on armour stands). The check now runs on the worker too; a file that is not there is downloaded as before.
- GL thread questions that waited (nyxel-gl-stats of the 132 run): GL_TEXTURE_BINDING_2D_ARRAY (32 ms in 19 calls) is no longer asked (only Legion binds texture arrays and it always unbinds them: the answer is 0); glCheckFramebufferStatus (24.5 ms in 12 calls) is answered as complete at once, the real check runs on the GL thread in order and a different answer is logged (-Dnyxel.glthread.fbStatusLocal=false asks the driver).
- Mid-frame flushes (entities, HUD) are off while Zink runs without its threaded context: there every glFlush is a real submit (glFlush was 13 % of the GL thread), and with the GPU 26-36 % busy the pipelining is not needed.

## nyxel_134 (first seconds in a new lobby)
- FirstSight limited first draws by count (16 a frame); in the 132 run 16 players seen for the first time took 47 ms in one frame (about 3 ms each: model, skin, label, still-pose recording, code not compiled yet), 109 armour stands 37 ms. The budget is now time: first draws may use 1.5 ms of a frame (each first draw is timed around EntityRenderDispatcher.render), at least one per frame, at most 32, at most one of a kind not drawn before. A lobby's crowd appears over a few dozen frames instead of in a handful of 30-190 ms frames. -Dnyxel.firstSight.budgetUs=N sets the budget.

## nyxel_135 (game ticks in a lobby)
In the 132 run a tick took 1.8 ms at the median with 230-440 entities and 5-25 ms in the seconds after a join; 43 % of it was World.tickEntities.
- Entities nobody sees: a living entity that was not drawn in the last few frames (behind the camera, culled, out of range) is ticked every 2nd tick beyond 8 blocks and every 4th beyond 48 (NpcTickMixin; FirstSight records the frame each entity was last drawn in). Players within 24 blocks always tick every tick (hitboxes in a fight), as does anything hurt or dying and anything riding or ridden; as soon as an entity is drawn again it ticks every time.
- LivingWallCheckMixin: on the client, entities other than the local player no longer run the "inside a solid block" check (eight block lookups per entity per tick) in their base tick; its only use there is suffocation damage, which the client discards.

## nyxel_136
- The slower ticking of entities nobody sees (135) never applies to an entity in water or lava: being pushed by flowing water, floating and sinking stay vanilla for every entity.

## nyxel_137
- Overdrive turns off Zink's threaded context (GALLIUM_THREAD=0, 125) only while Nyxel's GL thread is on (it then does that work). With -Dnyxel.glthread=false or gl.thread=false in config/nyxel.properties, Zink keeps its own driver thread as in the builds before the GL thread; before this the combination left no driver threading at all.

## nyxel_138 (GL thread latency)
- The game thread may run 0 frames ahead of the GL thread (was 2): at the end of a frame it waits until the GL thread has carried that frame out, so no frame sits queued between input and the driver. The threads still overlap inside a frame (the game records while the GL thread carries out what came earlier). In lobbies, where the GL thread is the busier one, the queue of two frames was always full: the latency builds 22-23 did not have. The wait spins briefly and then parks; the GL thread wakes it the moment the frame is done (was: a 20 us park loop). -Dnyxel.glthread.lag=N allows N frames ahead again.

## nyxel_139 (worn player heads)
- From the 132 run's stack samples of the entity pass: WornSkullLayer (player heads worn by NPCs and armour stands) was 18 % of it. Each frame it built a new GameProfile from the item's NBT (UUID.fromString, the properties list), and the skull renderer's skin cache (SkullRendererMixin) is keyed by the profile object, so for worn heads it never hit: every head went to the skin manager's Guava cache every frame, and the cache filled up and was emptied over and over. HeadLayerMixin now keeps one profile per NBT object (and per owner name string), so the skull cache hits for worn heads as it does for placed ones. The server replaces the NBT when a head changes; nothing on the client changes it in place.

## nyxel_140 (NPC tableau: still players as GPU instances)
- Tableau's instanced path, so far for still armor stands, now also takes players (Tableau.beginPlayer, LivingEntityRendererMixin.apex$playerTableau, PlayerHolderMixin). A player that is completely still (no leg movement, no swing, no item in use, not sneaking, hurt, dying, burning, invisible, a spectator, riding or asleep; body, head and pitch settled) is drawn normally once; what it queued for Legion is kept relative to its origin, and from then on it costs a re-queue under the frame's matrix and light plus its name tag (the player renderer's own, with the score below it). The vanilla walk, its layers (armour, held item, worn head, cape) and other mods' hooks on the living renderer are skipped for it: in the 132 run's entity samples that walk was most of the entity pass in a lobby.
- The look signature: facing, equipment (item, metadata, NBT), skin, cape, model type, visible skin parts, PlayerLod tier, and the entity age in steps of two ticks (the idle arm sway keeps moving: one recapture every 100 ms). Any change is a new capture; a player that moves, swings or is hit takes the normal path in that same frame. Kept captures are renewed every 8-12 s as for stands.
- While a capture runs, NpcPose, RestPose and the StillCache layer lists stand aside (they replay display lists, which Legion cannot keep); anything else that is not drawn through Legion (an item model from a list, a CPU-drawn label, ...) refuses the capture and that player keeps the normal path.
- entities.playerInstances=false in config/nyxel.properties turns it off.

## nyxel_141 — crash after ~10 min: "radv/amdgpu: Not enough memory for command submission", VK_ERROR_DEVICE_LOST

- GuiEngine.draw re-specified its whole vertex buffer with glBufferData on every flush (hundreds per second at 600–1300 fps).
  On Zink a glBufferData on a buffer the GPU still reads allocates new storage; it was also the GL thread's largest driver cost
  (10.3 % of its samples). It is now one fixed buffer (4 MB, doubles if a flush needs more) written as a ring with
  glBufferSubData; it is orphaned only when the ring wraps. Draw offsets are shifted by the ring position.
- The GL thread's 10 s report line ends with "GPU memory: VRAM x MB, GTT y MB" (read from /sys/class/drm/cardN/device),
  so a growing GTT is visible long before a submit fails. VRAM stayed flat at 1280 MB in the crashing run and the Java
  process (RSS ~4.5 GB, direct buffers ~300 MB) did not grow, so if this repeats, the GTT figure is the one to look at.

## nyxel_142 — tableau, expanded

Kept entities (GPU instances captured once by Tableau) are now **posed again every frame** instead of being kept only while
nothing about them moves. `Legion.requeuePosed` re-computes each posable model draw's bones with `EntityEngine.bonesFor`
(the same maths the normal LEGION draw uses), so the result is what a full draw would give:

1. **Idle arm sway** — from the age argument `h = time + partialTicks`; no recapture every 2 ticks any more.
2. **Head yaw/pitch and body turn** — head bones from the new arguments; the whole entity is turned by
   `Ry(capturedBodyYaw − bodyYaw)` about its origin. Worn heads / blocks on the head (marked while `WornSkullLayer` runs) and
   held items (marked in `FastLayers.heldBegin`, THIRD_PERSON) follow their part: `body ∘ newPart ∘ oldPart⁻¹ ∘ body⁻¹`.
3. **Mobs** — villagers, blazes, cows and pigs (`EntityEngine.posable == 2`: animation is setAngles from its arguments
   only) via `Tableau.beginMob`. A mob capture must consist of posable model draws only (no mushrooms, pumpkins, items).
4. **Walking players** (`entities.walkInstances`) — legs and arms from the limb arguments. The limb angle is the capture's
   plus `limbAmount × ticks` since; players with a visible cape fall back while moving (the cape swings with speed).
   Arm swings are posed too (`swing` = interpolated swing progress).
5. **Hurt** — red overlay in the LEGION fragment shader (`mix(texel·light, red, 0.3)` before the lightmap, record float 26),
   on the body and armour only, as vanilla's combiner does. Fire still takes the normal path (its quads need vanilla order).
6. **First sight** — captured in the first frame an entity is drawn (was the third): crowds are drawn the full way once.
7. **Minecarts** (`entities.cartInstances`) — still carts kept via `EntityRenderDispatcher` HEAD/RETURN; renewed every 8 ticks
   (a hit cart wobbles). Item frames and dropped items stay on the normal path: the frame is drawn through the tessellator
   (capture refused) and dropped items spin, bob and face the camera every frame.

Safety: the first capture's own arguments (h, head yaw, pitch, limb amount) are compared with the ones Tableau works out; on a
mismatch (another mod animates differently) that entity is kept the old way, only while completely still
(`tableau: ... posing checks failed` in the 10 s log line). New config keys, all on: `entities.posedInstances`,
`entities.walkInstances`, `entities.mobInstances`, `entities.cartInstances`.

## nyxel_143 — the GTT leak behind "Not enough memory for command submission"

The GPU-memory field added in 141 showed it: VRAM flat at ~1350 MB, **GTT rising in a straight line** (686 MB → 16 GB in about
four minutes, ~100 MB/s at ~650 fps, i.e. ~150 KB per frame) until the submit failed. 150 KB per frame is what Nyxel's
streaming paths wrote each frame by re-specifying a buffer (glBufferData orphaning) or by glBufferSubData into a buffer the
GPU still reads: both make the driver allocate new storage, and with Zink in this setup (no threaded context, a second
context presenting) that storage was never given back. 141's GUI ring only moved the orphaning to every few dozen frames,
so the leak (and the crash, at ~220 s instead of ~590 s) stayed.

`PersistRing`: one immutable buffer (ARB_buffer_storage), mapped once persistent + coherent, written as a ring from the
render thread; eight segments, each fenced with a GL-thread fence token when left and checked before it is written again
(many frames later, a number read). No driver storage is created after the first frame. Used by:
GuiEngine (16 MB), StreamVbo (16 MB; tessellator/model/font/chest/sign draws), LabelGpu commands and instances (8 MB),
TerrainGpu's cull list (4 MB, bound with glBindBufferRange, 256-byte aligned). Each keeps its old path as fallback for
uploads larger than a segment. Expected in the 10 s line: GTT flat after the first seconds.

## nyxel_144 — thick white haze close to the camera

Screenshot from 143: terrain drawn but fogged from a few blocks out, increasing with distance (fog that starts at 0). That is
the sky's linear fog (setupFog(-1): start 0, end far plane) being current when the terrain shader reads the fog state.
`GLStateManagerFogService.getFogStart` now gives the terrain the start vanilla's terrain fog uses (0.75 × end) whenever linear
fog with a start of exactly 0 is read (no other vanilla case sets exactly 0), and logs once ("Terrain fog: the sky's fog ...").
If that line never appears and the haze stays, the cause is elsewhere.

## nyxel_145 — the frame pipeline of builds 22–23 by default; item crash

**Pipeline.** The frame spreading of 22–23 (Pacer: park then spin to the deadline, late input pump; Cadence: AIMD budget
scale; TaskBudget: packets spread over frames) is unchanged code. What changed after 23 was the pipeline around it: Nyxel's
GL thread (with a frame-lag handover), a separate present thread, Zink without its threaded context and mailbox present mode.
Those decouple the moment the game finishes a frame from the moment it is shown. Default now is the 22–23 pipeline:
the game thread draws and swaps, Mesa's own GL thread queues for the driver (mesa_glthread=true, as in 23), Zink keeps its
threaded context and presents in its default mode. Everything else stays on (LEGION, tableau and posing, persistent
rings, caches, culling, budgets). The GL-thread pipeline stays available: `frame.pipeline=glthread` (or `gl.thread=true`,
`-Dnyxel.glthread=true`).

**Crash "Rendering item".** An item with a damage value no block state has (log/leaves item, data 2) was turned into a block
state by AxolotlClient's custom models; BlockState.with threw (vanilla throws too). Nyxel's compact state table now keeps the
state unchanged and logs once.

## nyxel_146 — 22–23 pacing, all in; text in one draw per page

**Cadence everywhere.** In 22–23 the even feel came from Cadence (AIMD scale on deferrable work), the packet budget and the
light-engine slices; the frame limit is "unlimited" at 260, so the Pacer itself does not run. Now every per-frame budget goes
through Cadence (`Cadence.budget(n)` / `Cadence.scaled(ns)`): first draws of stands and players (Tableau), still-player
recordings (StillCache), skin uploads (SkinAsync), label mesh builds (LabelBatch), map uploads, the first-sight time budget,
and the terrain engine's chunk upload time budget (`RenderSectionManager.uploadScale`). A long or rising frame shrinks all of them at
once; calm frames let them grow back. Controller: growth is per second (0.3/s), not per frame (it grew ten times faster at
600 fps than at 60 and swung several times a second); three frames in a row above the calm band cut by 0.8 before a long frame
happens (a long frame still cuts by 0.6).

**Text.** FontBatch keeps glyphs per (texture, layer) and draws each page once per batch, shadow layer before text layer.
Mixed-page text (unicode pages, symbols) was drawn glyph by glyph: ~600 driver calls a frame in the lobby trace.

**GPU memory** is logged on the 10 s cadence line in every pipeline (`| GPU memory: VRAM x MB, GTT y MB`).

## nyxel_147 — frame rate stuck at 240

145 left Zink's present mode at its default in the 22–23 pipeline; on X11 with KWin compositing that mode waits for the
refresh, so the game ran at the monitor's 240 Hz. Mailbox (plus four swap-chain images) is set again in every pipeline:
the newest finished frame is shown at each refresh and the game is never held. `-Dnyxel.present=immediate|default` as before.

## nyxel_148 — removing what 22–23 did not have in the frame

Compared file by file with 23: the frame loop is the same in the 22–23 pipeline; what was added since and runs inside frames is
fork-join parallelism (GUI vertex fill, label builds, particle ticks on "Nyxel-Par"/"Nyxel-Fork" helpers) and the terrain
tuner's probe.
- **Fork:** the caller's wait for its helpers after its own part is measured; when it is regularly over a quarter of that part
  (helpers not scheduled in time on 4 cores shared with the driver threads, chunk building and culling), loops run on the calling
  thread alone for 10 s, as in 23, then helpers are tried again. Idle helpers live 60 s instead of 5 s, so no thread is created
  inside a frame.
- **TerrainTuner:** a probe holds each configuration for 8 frames in a row instead of switching the terrain pipeline every frame
  (the probe's frame times alternated), and runs every 60 s instead of 20 s.

## nyxel_149 — Cadence, all in: one pool for all deferred work

Each kind of deferred work had its own per-frame budget and none knew about the others (packets 2 ms × scale, chunk uploads
2.5 ms × scale, light up to 0.8 ms, texture animation, first draws 1.5 ms ...): a frame in which several fired was long even
though each kept to its budget. Now every frame has **one pool**: 60 % of the calm frame time (Cadence's reference) × the
scale, between 0.15 and 6 ms. Packets (TaskBudget), chunk uploads (the terrain engine, through `RenderSectionManager.uploadBudget` /
`uploadSpent`), the light engine, texture animation, first draws (FirstSight), skin uploads and every count budget
(`Cadence.budget`, which gives its floor of 1 once the pool is spent) take from it and report what they used
(`Cadence.allowance(min, max)` / `Cadence.spent(ns)`). Each keeps a small floor (0.05–0.3 ms or one item) so nothing stops,
and none can take more than its old cap. The 10 s cadence line reports how much of the pool deferred work used.

## nyxel_150: Cadence, all in (frame deadline, slack pool, learned costs)

- **Slack pool.** Each frame is split into its base cost (frame time minus deferred work) and its deferred work. Cadence
  keeps a calm estimate of the base cost and gives every frame the same target, base x (1 + 0.6 x scale). The pool is the
  target minus the base this frame is predicted to have (calm base + 70 % of the last frame's excess). Heavy frames get
  less deferred work, light frames more, so frame lengths even out. Clamp 0.15–6 ms as before.
- **Debt.** Overshoot past the pool (an item bigger than predicted) is taken out of the next pools, halving each frame.
- **Deadline.** Once a frame passes 1.1 x its target (+0.3 ms), `Cadence.late()` is true for the rest of it: `allowance`
  returns the caller's floor, `budget` returns 1, `exhausted` is true, chunk uploads do one batch only.
- **Learned item costs (`Cadence.Cost`).** Packet tasks, chunk upload batches, skin uploads and first draws learn their
  cost per item (rises fast, falls slowly) and do not start an item predicted to end past the allowance. Before, they
  noticed only after running over.
- Texture animation now reports its time to the pool. SectionLod rebuild scheduling uses `Cadence.budget`.
- Count budgets shrink with what is left of the pool (full until half is used, then down to 1).
- Report: `cadence:` line adds base ms, average pool, late frames, callers held to their floor, and frame evenness
  (mean, median, 1 % worst, standard deviation).
- No added latency: nothing waits or sleeps; only deferred work is moved between frames.

## nyxel_151: refresh lock (even frames like 22–23, without the 240 cap)

150 felt less smooth than 22–23. With the limit at "unlimited" and mailbox, the screen shows the newest frame at each
refresh; at ~600 fps on 240 Hz that is 2.5 frames per refresh, so the age of the shown frame alternates (0.4 / 2 ms) and
motion steps unevenly. 22–23 ran under Zink's default present mode: one frame per refresh, every shown frame the same age.
- **`Pacer.refreshLock`** (end of `updateDisplay`, after all post-frame work): frames start at an exact multiple k of the
  monitor's refresh rate (k frames per refresh, 1..`pacer.refreshMultiple`, default 4). The shown frame is always the same
  number of slots old. k is the highest that holds the frame's base work (an upper-biased estimate, deferred work left
  out) with 15 % headroom. It drops at once when it no longer fits or after 4 missed slots in a second, and climbs one step
  after 3 s of fitting. The wait is park then spin, then the late input poll.
- Refresh rate from `xrandr --current` (highest current mode) on a background thread, else the LWJGL display mode;
  `pacer.refreshHz` overrides it.
- It stands aside when the game's own frame limit is set (menus, a chosen cap: the old Pacer runs then).
- **Cadence** leaves the lock's wait out of the frame's work (`Cadence.idle`). Under the lock the pool is the slack up to
  85 % of the slot (scaled by the AIMD scale) and the deadline is 95 % of the slot, so deferred work uses time the lock
  would have waited away.
- Report: `Refresh lock: <Hz> x k = <fps>, frame work, slot, waited per frame, missed slots`.
- Latency: frames start on a slot and input is polled right before; versus uncapped, the shown frame is on average up to
  half a slot older (≈0.5 ms at 4 × 240, ≈1 ms at 2 ×, ≈2 ms at 1 ×).
- Settings page (Performance Engine, under "Frame pacing"): **Refresh lock** (on/off), **Refresh lock speed** (1x–8x, shows
  the fps for the detected rate; 1x = one frame per refresh), **Monitor refresh rate** (Auto or 1–360 Hz). All take effect
  on Apply, without a restart.

## nyxel_152: refresh lock on the screen's vblank; one frame per refresh by default

- **Why 151 could still stutter:** its frame grid ran on its own clock, which drifts against the screen. Each time the
  drift crosses a refresh, one refresh gets no new frame and the next gets two: a small stutter at regular intervals,
  most visible at 1x. The swap in 22–23 waited for the refresh, so it never drifted.
- **`misc/Vblank`:** reads the last vblank's sequence and CLOCK_MONOTONIC time from the kernel
  (`DRM_IOCTL_WAIT_VBLANK`, relative 0, does not wait) through the foreign function API, called by reflection. Card: the
  one with amdgpu VRAM statistics first. Pipe: the one whose measured period matches the refresh rate (within 3 %).
  Calibration runs on a background thread; then one ioctl every 50 ms on the render thread refines the period.
  If the clock differs from System.nanoTime, or there is no access or no match, it falls back to the 151 own-clock lock
  and logs why.
- **Grid:** frames start at vblank + `pacer.phaseMicros` (default 250 µs) + n × period / k. After a missed grid point the
  frame waits for the next one, as FIFO did, instead of starting off-grid.
- **Default `pacer.refreshMultiple=1`** (one frame per refresh, as in 22–23). Configs written by 151 with 4 are moved to 1
  once (`config.revision=152`).
- Settings page: new **Frame start after refresh** slider (0–4000 µs).
- Log: `Refresh lock: <measured Hz> x k = <fps> (on the screen's vblank | own clock) ...` and once at startup
  `Refresh lock: frames follow the screen's vblank (/dev/dri/cardN, pipe P, X Hz measured)`.
- Latency at 1x: as in 22–23, the frame starts right after the refresh it will be shown at the next one of (≈ one refresh,
  4.2 ms at 240 Hz, from frame start to scan-out; ~1–2 ms more than uncapped on average).

## nyxel_153: super smoothing (the world's frame clock)

- **Cause:** vanilla `TickTimer.advance` reads the time in whole milliseconds (`System.nanoTime() / 1000000`). At 240 fps
  (4.17 ms frames) the world advanced 4 or 5 ms per frame (±12 % uneven motion of entities, camera interpolation, block
  breaking, anything using partial ticks), and 2 or 3 ms at 480 fps (±20 %). That happened even with perfectly spaced frames.
- **`mixin/TickTimerMixin` + `misc/SmoothClock`:** the clock is in nanoseconds and, on the refresh lock's vblank grid,
  is the grid point itself (`Pacer.frameTimeNs`), so each frame advances by exactly one slot. A phase-locked loop on top:
  each frame the world advances by the smoothed frame interval and is pulled 15 % toward real time. Uneven frame times
  (uncapped, a missed slot) become even steps within a few ms of real time. More than 6 ms off (a real hitch) snaps to
  real time at once. Vanilla rules kept: step clamped to 0..1 s, at most 10 ticks per frame, tps and its scale honoured,
  a partial tick written by another mod is taken over. Long-run rate is exactly real time (game speed unchanged).
- Simulation with uniform 1.2–2.5 ms frames: step spread (sd) 0.375 → 0.16 ms, at most 2.9 ms off real time.
- Config `pacer.superSmooth` (default on); settings page **Super smoothing** under Frame pacing.
- Log every 10 s: `Super smoothing: world steps X ± Y ms per frame (frame times A ± B ms), snapped to real time N times`.

## nyxel_154: mouse look smoothing and the freshest mouse read

- **Cause:** the mouse reports every 1 ms, the camera reads the counts once per frame (`MouseInput.tick`). At 240 fps a
  frame holds 4 or 5 reports, so a steady hand turns the camera about 20 % unevenly frame to frame.
- **`misc/MouseSmooth` (`mixin/MouseInputMixin`, TAIL of tick):** per axis, the velocity over the last 4 frames, the
  position advanced by velocity × frame time and pulled toward the true position by alpha = 1 − 0.7 × strength. It is
  never moved past the true position and is never more than ¾ frame of motion + 1.5 counts behind. When the mouse stops,
  the rest is shown that frame. Integer counts with the remainder carried, so the total motion is exactly vanilla's
  (test: 12 505 counts in, 12 505 out). Reset when the mouse is grabbed or released.
- Test with the real class (1000 Hz reports, 240 fps, direction changes): frame-to-frame unevenness 8.7 % → 4.0 %, mean
  lag 0.8 counts. Simulation at 5 counts/ms: lag 0.13 ms of motion while moving, about 1 ms in the first frames of a movement.
- **Freshest read:** `Pacer.inputNow()` pumps the event queue right before the camera reads the counts (after the tick),
  at most every 0.25 ms. This *removes* latency: the counts no longer wait for the tick to finish.
- Config `input.mouseSmooth` (on), `input.mouseSmoothStrength` (0–100, default 100); settings **Mouse smoothing** and
  **Mouse smoothing strength** under Frame pacing.
- Log every 10 s: `Mouse smoothing: frame-to-frame unevenness of turning X % raw -> Y %, mean lag Z counts`.

## nyxel_155: mouse smoothing to under 1 %

- **Tracker:** MouseSmooth is now an alpha-beta tracker per axis (position + velocity). Each frame the shown position moves
  by velocity × the frame's shown time, then takes alpha of the residual to the true position and beta of it into the
  velocity (strength s: alpha = 1 − 0.95 s, beta = 0.02 s). No lag at a steady hand speed. It may lead the true position
  by at most ¼ frame of motion + 0.5 count. When the mouse stops, the rest is shown that frame. Lag cap as before
  (¾ frame + 1.5 counts).
- **Shown time:** dt is the world clock's step (`SmoothClock.takeStepNs`: the vblank grid slot under the refresh lock),
  not the time between mouse reads. The read on tick frames comes ~1 ms late; that burst is absorbed, not shown.
- **Fractional counts to the camera:** `mixin/GameRendererLookMixin`, two `@ModifyArg` (yaw, pitch) on
  `LocalClientPlayerEntity.updateLocalPlayerCamera` in `GameRenderer.render(FJ)V`. The factor comes from vanilla's own
  argument (or the options when the whole count is 0). Whole counts with carry still go to `MouseInput` for anyone else.
  Cinematic camera is left to vanilla. ModifyArg (not Redirect) so freelook/zoom mods on the same call still apply.
- **End-to-end test** (real classes; 240 Hz grid, tick-frame late reads, 1000 Hz mouse, varying hand speed): camera
  unevenness **0.53 %** (raw 13.2 % in that scenario, 154: ~4 %); total turn identical to vanilla (222 419.00 in, out).
- Latency: steady motion ≈ 0 (slight lead allowed); start of a movement ≈ 0.7 ms; fast flicks trail ≈ 0.9 ms of motion
  on average while moving. The stop is shown in the same frame.
- Log: `Mouse smoothing: ... raw -> Y %, mean distance to the hand ...`, plus a note if the camera hook was not reached.

## nyxel_156: mouse smoothing to 0.1 %

- After the alpha-beta tracker, two output stages per axis (the same idea as SmoothClock): each stage's step is an average
  of its recent steps (g1 = 1 − 0.85 s) and the stage is pulled toward its input (g2 = 1 − 0.92 s), never more than half
  a frame of motion + 1 count away from it. When the mouse stops, every stage lands on the true position in that frame.
  Strength 0 is a passthrough as before.
- What was left at 0.5 % was the tracker's own noise: one mouse report landing just before or just after the read moves the
  measurement by ±5 counts. The stages filter that; real speed changes pass.
- End-to-end test (real classes, same scenario as 155): camera unevenness **0.10 %** (155: 0.53 %); the ideal for that
  scenario (the hand's own speed change) is 0.03 %. Total turn identical (222 419.00 in, out).
- Simulation: steady lag −0.05 ms (slightly ahead); fast flicks trail ≈ 0.7 ms of motion (155: ≈ 0.8–1.0 ms); stop in
  the same frame.

## nyxel_157: just-in-time frames on the refresh grid (lower latency, same smoothness)

- Refresh lock, mouse smoothing and super smoothing all stay (on by default, switchable in the settings).
- **Just in time** (`pacer.phaseMicros=-1`, the new default; 152's fixed 250 µs is moved to it once, `config.revision=157`):
  the vblank grid is placed so a frame starting on it is finished `pacer.latchMicros` (default 2000 µs, the compositor's
  pick-up) before the next refresh, with 25 % headroom on the frame's work. Before, frames started 0.25 ms after the
  refresh and then waited, finished, for the next one. Now the wait happens before the input is read, so the frame shown
  is as new as it can be. For k > 1 the grid is placed so the last frame before the pick-up is the just-in-time one.
- Spacing stays exactly even: the phase follows the frame's work only when it is off by more than 0.2 ms, and then slews
  at 5 µs per frame (world steps change by ≤ 0.12 % while it moves). No room (heavy frames): 0.25 ms after the refresh,
  as in 152.
- Settings: **Frame start after refresh** now starts at "Auto (just in time)"; new **Finish before refresh** (0.5–5 ms).
- Log: the `Refresh lock:` line adds the frame start after the refresh and the estimated input age at pick-up next to
  the uncapped estimate (work + half a frame).
- Mouse tracker unchanged (0.10 %). An alpha-beta-gamma variant was tested and rejected: flick trail ~0, but
  0.5–2.4 % unevenness and 20–33 ms of overshoot past the hand at the end of flicks.
- Risk: if the compositor picks frames up earlier than 2 ms before the refresh, just-in-time frames are shown one
  refresh later (+1 refresh of latency, or stutter if it is borderline). Raise "Finish before refresh" if that is seen.

## nyxel_158: ticks and packets before the slot, the frame renders on it

- **Before:** the refresh lock waited at the end of the frame, then the next frame ran packets, its 20 Hz world tick and
  rendering. A tick frame (a few ms in a busy lobby) either missed its slot (a repeated frame, 20 times a second) or, with
  just in time, forced every frame to start earlier by the tick's time (latency on every frame).
- **Now:** at the end of a frame the next slot is only planned (`Pacer.refreshLock`); the world clock of the coming frame is
  that slot. The game then runs its packets and ticks in what used to be waiting time, and waits for the slot right
  before rendering (`Pacer.awaitSlot`, injected before `GameRenderer.render(FJ)V` in `runGame`), then reads the input
  again. Just in time now only has to hold the rendering, so frames start later (newer) on every frame.
- Before the slot, deferred work stops 0.3 ms ahead of it (`Pacer.nearSlot` → `Cadence.late`).
- Frames that never reach the render call (no world drawn) wait at the end of the frame, as before.
- Frame work for k and just in time is the rendering only (from the slot to the end of the frame, deferred work left out).
- Timing test (own clock, 240 Hz, render 1.2 ms, ticks 0.3 ms with a 2.5 ms tick every 12th frame, on a 2-core VM):
  render start deviation from the grid median 0 µs, 90th percentile 2 µs, 99th 0.1 ms.
- Log: `ticks past the slot` counts frames whose packets and ticks ran past their slot.

## nyxel_159: the refresh lock follows whatever screen the game is on

- Nothing in the lock assumed 240 Hz (rates are measured), but on multi-monitor setups it took the highest rate of all
  screens, and the vblank pipe was found by matching that rate.
- **`misc/Screens`:** a background thread reads `xrandr --verbose --current` every 5 s. Per connected output it reads
  position, size, the current mode's exact rate (`v: ... clock 239.96Hz`; the plain `239.96*` form also works) and its
  CRTC. The lock follows the output holding the game window's centre (window position sampled on the render thread once a
  second through LWJGL 2 `Display.getX/Y/Width/Height`), else the primary, else the fastest. Moving the window to
  another screen or changing a mode re-targets the lock within 5 s (`Vblank.restart`). A rate set in the settings still wins.
- **Vblank:** calibration tries the screen's own CRTC first (accepted within 3 % of its rate), then every pipe; a newer
  screen cancels an older calibration.
- **Variable refresh (FreeSync / G-Sync):** detected when the measured refresh wanders (> 1 %) or sits > 2 % away from the
  mode's rate. The screen then refreshes when a frame arrives, so the lock paces frames evenly on its own clock at 97 % of
  the screen's maximum, one per refresh (the usual VRR practice; multiples do not apply).
- Test with a two-screen xrandr output (DP-1 2560×1440 @ 239.96 Hz CRTC 0 primary, HDMI-A-1 1920×1080 @ 60 Hz CRTC 1): window
  on the left → DP-1, on the right → HDMI-A-1, unknown → DP-1.
- Without xrandr (no X tools, some Wayland setups) it falls back to the LWJGL display mode and the fastest vblank pipe.
- Log: `Refresh lock: following screen <name> at <Hz> (pipe <n>, <count> screens found)`, and a line when variable
  refresh is detected.

## nyxel_160: refresh lock on Windows and macOS

- **`misc/Native`:** a reflective door to the foreign function API (C library, named libraries, global-arena memory), used
  by the lock on every OS. Missing library or symbol → null → fallback.
- **Windows:** `DwmGetCompositionTimingInfo` (dwmapi) gives the exact refresh rate (rational) and the last vblank in
  QueryPerformanceCounter ticks, converted with `QueryPerformanceFrequency` onto System.nanoTime's base (HotSpot builds it
  on QPC; checked: the time must be within 1 s of now). The struct is tried as byte-packed (292 bytes, dwmapi.h) and
  then naturally aligned (320). The frame grid then follows DWM's vblank like the DRM path on Linux; it is polled every
  50 ms. The watcher takes the rate from DWM. `timeBeginPeriod(1)` (winmm) is requested once, as games do.
- **macOS:** the main display's exact rate from CoreGraphics (`CGDisplayCopyDisplayMode` + `CGDisplayModeGetRefreshRate`);
  0 (some built-in panels) → the display mode. No vblank times: the lock paces on its own clock at the exact rate.
- **Adaptive wait (all OSes, also the old frame-cap Pacer):** each park's late wake-up is measured (upper estimate) and the
  wait spins `max(pacer.spinMicros, 1.5 × late wake-up + 50 µs)` before the deadline. Linux stays at ~0.3 ms;
  Windows covers its 1 ms (or 15.6 ms) timer.
- Linux (DRM vblank, xrandr screens) unchanged. Log: which system source is used, the timer resolution request on Windows,
  and `late wake-ups up to X ms` on the `Refresh lock:` line.
- Tests here (Linux VM): helper calls libc correctly (getpid), a missing library returns null, the Windows and macOS
  paths return 0 off their OS; slot timing unchanged (median 0, 90th percentile 1–2 µs). The Windows and macOS paths
  themselves have not run (no such machine here).

## nyxel_161: ultra smoothing (motion along a curve)

- **Cause:** every position changes only at the 20 Hz tick and is drawn on a straight line between two ticks, so speed
  changes (jump arcs, falls, sprint starts, strafing, knockback) land as 20 kinks a second.
- **`misc/MotionCurve`:** between two ticks the drawn position follows a monotone cubic Hermite curve through the same two
  tick positions, with the last tick's speed at the start (Fritsch–Carlson limited: dropped when it points the other way
  or the piece does not move, at most 3× the piece's slope) and the piece's own speed at the end. The next piece starts
  with that speed, so speed changes smoothly. No delay (only known positions). Exactly vanilla at every tick, a straight
  line at constant speed. Never outside the range between the two tick positions (no dip on landing, no swing past a
  stop). Capped at 10 cm. Teleport-sized steps, positions set between ticks (packets) and a broken history are drawn as
  vanilla. Per-entity history keyed by network id, cleared per world, swept after 30 s unseen.
- **Hooks:** entities through three `@ModifyArg` on the inner `EntityRenderDispatcher.render(Entity,DDDFFZ)` call in
  `render(Entity,FZ)` (the path the terrain engine's entity loop uses via `renderSecondPass`). The camera through one translation
  at the end of `GameRenderer.transformCamera` (everything in the world is drawn relative to it, so terrain, entities,
  particles and the outline stay consistent). Hit boxes, picking and game logic are untouched.
- Test (vanilla jump, 48 frames per tick): largest frame-to-frame speed change 0.00526 → 0.00242 blocks/frame (54 % less);
  0 frames outside the tick range. A plain (non-monotone) curve gave 92 % but dipped ~4 cm below the ground on landing.
- Config `pacer.ultraSmooth` (on); settings **Ultra smoothing** under Frame pacing.

## nyxel_162: ultra-super-duper smoothing (turning, view bobbing, FOV)

- **`misc/CurveN`:** MotionCurve's monotone Hermite curve (`MotionCurve.curve`) for scalar values with per-key tick
  history (unwrapped for angles, continuity-checked, reset when a value changes between ticks or jumps): exactly vanilla at
  every tick, never outside the two tick values, no delay, capped per kind (15° turning, 0.05 bob amplitude, 2° tilt,
  0.05 FOV factor).
- **Turning of every player and mob:** body and head yaw. Vanilla renderer path: MixinExtras `@WrapOperation` on both
  `LivingEntityRenderer.getRotatedAngle` calls in `render(LivingEntity,DDDFF)` (composes with other mods). GPU-drawn
  (posed) players: the same curve in `Tableau.livingPose`.
- **View bobbing** (`PlayerEntity.prevStrideDistance/strideDistance`, `LivingEntity.prevCameraPitch/cameraPitch`) and
  **FOV change** (`GameRenderer.lastFov/fov`, only with the FOV setting): the two values are shifted by the correction for
  the one call (`applyViewBobbing`, `getFov`) and put back at its RETURN. As a safeguard they are also put back at every
  tick start and frame end, so game state is never left shifted.
- Test (turn accelerating 10 → 40 °/tick, crossing ±180°): largest frame-to-frame turn-speed change 0.150 → 0.014 °/frame
  (90 % less), at most 0.89° from the straight line, wrap handled.
- Config `pacer.ultraSuperDuperSmooth` (on); settings **Ultra-super-duper smoothing** under Frame pacing.

## nyxel_163: frames timed by when the GPU has them ready (closed loop)

- The lock used to know only when the CPU finished a frame. The screen shows what the GPU has finished: a frame the GPU
  finishes after the screen's pick-up is a refresh showing the old frame again. 22–23 hid that with FIFO's queue (up to
  a few frames of latency); the lock had no view of it.
- **`misc/GpuReady`:** a `GL_TIMESTAMP` query right before the swap (`updateDisplay` HEAD, after the blit, so the swap's
  flush submits it; a query after the swap would sit in Zink's batch until the next frame). It is put on the CPU clock
  with an offset from `glGetInteger64(GL_TIMESTAMP)` bracketed by two `nanoTime` reads every 2 s; a sample is kept only
  if the read takes < 0.3 ms. If it stays slow, GPU timing stays off and is logged. Results are read later with an
  availability check (ring of 16), never waiting. Off with Nyxel's GL thread.
- **Start to ready** (frame start on its slot → GPU done), upper estimate: the just-in-time start now uses
  `max(CPU work, start-to-ready) × headroom`. Each frame's **deadline** is the pick-up point (vblank − `latchMicros`) of
  the refresh it was planned for. A frame ready after its deadline is **late** (a repeated refresh).
- **Closed loop:** every late frame raises headroom by 0.05 at once (max ×2.0); 10 s without a late frame lowers it by
  0.03 (min ×1.1). The just-in-time phase follows (slewed, as before). Start ×1.25.
- Log (`Refresh lock:` line): headroom, and "frames ready for their refresh X % (late N of M), start to ready A ms avg /
  B ms upper".

## nyxel_164: hitchless rendering (asynchronous reprojection)

- **`misc/Hitchless`:** "Nyxel-Hitchless" owns the window and shows a picture at every refresh, whatever the game thread
  does. Set-up as in nyxel_124 (which runs on Zink), now without Nyxel's GL thread. After the 120th `Display.update`
  (after a normal swap): a second context shared with the game's (`Surface.sharedContext`); the game's context moved to a
  hidden 16×16 window (`Surface.hiddenBinding`) so it never touches the real one again; the second context current on the
  real window on the new thread. Any failure: the game's context goes back to the window and presents as before.
- **Hand-over:** a ring of 4 frame textures. The game's render target draws straight into one; at the present
  (`MinecraftMixin.apex$present`, and `RenderTarget.draw` for loading screens) the frame gets a fence and the next
  texture is attached to the render target (DSA, no binding changed). At `updateDisplay` HEAD (after the GPU timestamp) the
  game flushes and publishes. The game's own swap is skipped (`PylonDisplayMixin`); vsync is forwarded. The thread waits
  on the fence on the GPU, copies to the window and swaps. Mailbox: a frame overtaken before it was shown is dropped.
  Reuse: a read fence per slot (the game waits on the GPU) plus a busy flag for the microseconds of the copy.
- **Hitch:** no new frame for 1.5 refreshes + 1 ms while the mouse looks around in the world. At each refresh's pick-up
  time the thread draws the last frame turned by the mouse motion since that frame read the mouse. Rotation-only
  reprojection `M = Rx(p0)·Ry(y0−y1)·Rx(−p1)` with the frame's own FOV, edges clamped. The world comes from a pre-HUD
  copy (`HitchlessHudMixin`, before `GameGui.render`, only while grabbed in a world); HUD HOLD's picture goes on top
  unturned. Math checked against ground truth: max error 8.9e-15 over 2000 random views; turning direction checked.
- **`misc/RawMouse`:** XInput 2 raw motion on its own X11 connection and thread (FFM: libX11, libXi), because SDL reads
  input only on the game thread. Tested on Xvfb with XTest: 150/100 counts sent, 150/100 read. Not X11 → no turning
  (logged), the rest still runs.
- **`misc/Native`:** layouts initialised statically (they were null when first passed as arguments); `at(addr,size)`,
  `address(seg)`; C strings for Java 21 too.
- Config `frame.hitchless` (on; restart); settings **Hitchless rendering**. Log every 10 s: frames from the game, turned
  frames, hitches, longest hitch.
- Cost: the game thread no longer swaps; it makes a fence and a flush per frame, plus one full-screen copy while
  grabbed. Normal frames reach the window through the thread (wake-up + one copy, about 0.1–0.3 ms).

## nyxel_165: hitchless only in worlds; makeCurrent guard; GL checks

- Reported: the main menu was broken with 164 (164 took the window over at the 120th update, i.e. in the menu).
- **Only in worlds now:** the second context, hidden window and thread are built once, at the first world (60 frames in).
  Entering a world hands the window to "Nyxel-Hitchless" (game context → hidden window, then the thread binds its context
  to the window). Leaving to the title screen or disconnecting hands it back (the thread unbinds, the game's context goes
  back to the window, pending hand-overs are dropped), and the game presents exactly as before. Both switches happen at the
  end of `Display.update`, after a normal swap; the thread acknowledges each (1 s timeout → off, presenting as before).
- **`DisplaySdl.makeCurrent` guard:** while Hitchless owns the window, a makeCurrent from the game side binds the game's
  context to the hidden window, never the real one (two contexts on one window is what broke Zink in 119).
- **Checks:** the window's context needs OpenGL 4.5 (DSA) and 3.2 (sync objects), else off with a log line.
- Raw input: Pylon's SDL3 (like GLFW's raw mode) delivers raw motion through the event loop on the game thread, the
  thread that is stuck in a hitch; RawMouse's own X11 connection stays.

## nyxel_166: hitchless fixed (torn frames, frozen window, false hitches); everywhere again

- Reported with 165: torn ("rippy"), laggy picture in game; after Esc the cursor appeared but the picture stayed frozen.
  165 had only moved Hitchless out of the menus, which hid the problem; 166 runs it everywhere again (from the 120th update).
- **Torn frames:** the hand-over used GPU-side waits across the two contexts (`glWaitSync`). With Zink's threaded
  context and Mesa's GL thread on (the 22–23 pipeline), they did not order the work: frames were copied half drawn, and
  the game drew into textures still being shown. Now "Nyxel-Hitchless" waits on the CPU, on its own thread
  (`glClientWaitSync`, 100 ms cap), until the game's frame is finished, and after its own copy until that copy is finished,
  and only then gives the slot back. The game thread never waits on a fence (it only checks the slot's busy flag; 50 ms cap).
- **Frozen window:** both contexts' queues waited on each other's fences, which can stall both, and nothing swapped the
  window again. With no GPU-side cross waits that cannot happen. Also: if the present thread dies, or puts no picture up for
  0.5 s while frames come, the game takes the window back (its context back on the real window) and presents as before;
  the error is logged with its stack trace.
- **Laggy:** a hitch was any gap over 1.5 refreshes, so a game running a little under the refresh rate got turned old
  frames between real ones. Now a hitch is a gap over max(20 ms, 2 refreshes, 3× the game's typical frame gap).
- 165's makeCurrent guard and GL checks stay.

## nyxel_167: hitchless hand-over by copy (as nyxel_124); tested on real OpenGL

- Reported with 166: a still picture like a screenshot, jumping back and forth, never updating. The window was swapped,
  but what reached it were ring textures nothing had drawn into.
- **Cause:** 164–166 drew the game's frames straight into the ring by swapping the colour attachment of the game's render
  target each frame (and `colorTextureId`). In plain OpenGL that is valid (tested, below), but in the game something keeps
  or re-applies the render target's own texture, so the frames went into one texture while the window was shown the others.
- **Now:** the game's render target is never touched. The finished frame is copied into a slot's texture (one DSA blit,
  ~0.05–0.1 ms GPU), as nyxel_124's present thread did, the design that ran on this machine. All slot textures are
  Hitchless' own (immutable RGBA8), with a copy FBO and a world FBO each. A slot is picked when the frame needs it (world
  copy at the HUD start, then the frame copy) and only once the present thread is not reading it.
- **Error checks:** `glGetError` and framebuffer completeness are checked on the game side (ring, first frame copies) and
  on the present side (first presents) and logged (up to 20 lines), instead of failing silently.
- **Tested here on real OpenGL** (Mesa llvmpipe 4.5 on Xvfb; two shared contexts on two threads, game context on a hidden
  window, present context on the visible one, fences with CPU waits, read back from the window): 58 frames shown, 58 with
  the right picture, 0 GL errors. The attachment-swap method of 166 also passed there (57/57), so the 166 failure came
  from the game side, which the copy no longer touches. The reprojection shader compiled and, with no turn, gave exactly
  frame + HUD (max difference 0). Zink itself could not be run here (no Vulkan driver).

## nyxel_168: hitchless shows the current frame (OpenGL's cross-context visibility rule)

- Reported with 167: in menus the picture flicked back to older screens (e.g. "Can't connect to server").
- **Cause:** the OpenGL spec's shared-object rules ("Shared Objects and Multiple Contexts", Propagating Changes to
  Objects, rule 4): when a texture's contents change in another context, it must be bound or re-attached in the reading
  context for the new contents to be guaranteed visible. The present thread attached each slot texture to its FBO once.
  Mesa llvmpipe showed the new contents anyway (167's test passed); Zink may give an overwritten texture new memory,
  and the old attachment kept reading earlier frames.
- **Fix:** after the CPU wait on the game's fence, the slot texture is detached and re-attached to the present FBO every
  frame (detached first because Mesa skips re-attaching the same texture). For the turned picture, the world and HUD
  textures are unbound and bound again each time. The real-GL hand-over test still passes (57/57 correct, 0 GL errors).

## nyxel_169: hitchless lock-up fixed (deferred fences, the game never waits)

- From the 168 run's files: hitches of 31 and 51 ms with `Hitchless.drawSlot` at 83–86 % of the samples; then a lock-up
  on the multiplayer screen.
- **Cause:** under Mesa's GL thread and Zink's threaded context a `glFenceSync` is deferred: it is only submitted with
  the context's next real flush, and the `glFlush` after it can sit in the GL thread's queue until the next frame's commands
  push it through. The present thread waited (CPU) for the game's fence, so it held the slot until the game's *next*
  frame; the game waited for that slot (168: up to 50 ms) → 31–51 ms frames. The ring rebuild waited with no limit → lock-up.
- **Fix:** right after the fence, a zero-timeout `glClientWaitSync` with `GL_SYNC_FLUSH_COMMANDS_BIT` submits it at once
  (returns immediately). The game never waits for the present thread: `drawSlot` picks the first slot that is neither
  being read nor the newest one waiting to be shown, once per frame for both the world copy and the frame copy; with none
  free the frame is not handed over (mailbox behaviour) and counted. The ring is rebuilt only when the size changes (another
  render target of the same size is copied as well), and the rebuild waits at most 0.1 s for a slot being read.
- Log line: frames shown, frames not handed over (no free slot), turned frames, hitches.
- Seen in the stacks (menu, 120 fps cap): `Hitchless.present → glFenceSync` was the largest item on the game thread
  (Mesa's GL thread has to catch up for the fence). To be measured in a world next.

## nyxel_170: hitchless without a fence on the game thread

- 169's profile: `Hitchless.present → glFenceSync` was the largest item on the game thread. Under Mesa's GL thread a
  fence makes the game thread wait until the GL thread has caught up with the whole frame.
- **Signal instead of fence:** each slot texture has one extra row. After the frame copy, the game clears one texel of
  that row to the frame's number (`glClearTexSubImage`, the slot's own texture) and copies that texel into a 64-byte
  persistently mapped coherent buffer (`glGetTextureSubImage` into a pixel-pack buffer). Each step reads what the previous
  one wrote, so Zink cannot move one ahead of the other. Since Mesa 22.3 Zink moves independent clears and copies into a
  reordered command buffer that runs first, which is why a plain buffer clear would not do. Nothing here waits: all
  of it goes through the GL thread asynchronously, and `glFlush` follows at the swap point as before. The present thread
  reads the mapped word (volatile) and shows the frame once it holds the frame's number (≤ 0.1 s, polled every 50 µs).
- The present thread's own read of a slot is still fenced and waited for on the present thread (its cost, not the game's).
- Real-OpenGL test (llvmpipe, two contexts, two threads, signal as above): 57/57 frames correct, 0 GL errors, no signal
  timeouts.
- Game-thread cost per frame now: the frame copy and the one-texel clear and copy (GPU, queued), one `glFlush` (queued),
  plus the world copy while the mouse looks around (GPU). No waits.

## nyxel_171: the helper window can no longer confuse Pylon

- Reported with 170: a small window appeared in the top-left corner, then everything was stuck.
- **Cause:** Hitchless moves the game's context onto a 16×16 helper window (`PylonGl.hiddenBinding`). Pylon's event loop
  (`DisplaySdl.pollEvents`) handles every window event as one for the game window without checking the window id:
  the helper window's hidden/minimised events set `minimized = true`, its focus-lost released all keys and set
  `focused = false`, and a close request on it would have quit the game. Nyxel then throttles a "minimised" window to a few
  frames a second. The helper window was also shown and could take the focus.
- **Fix:** before the helper window is made, an SDL event filter (`SDL_SetEventFilter`, an LWJGL callback through a
  proxy) drops every window (0x200–0x2FF), keyboard (0x300–0x3FF) and mouse (0x400–0x4FF) event whose window id is
  neither 0 nor the game window's. Pylon installs no filter of its own. The helper window is created hidden, not
  focusable (`SDL_WINDOW_NOT_FOCUSABLE`), as a utility window without a border, and moved to −32000, −32000.

## nyxel_172: Hitchless frames reach the screen sooner

- Reported with 171: big turns looked a little behind, as if the picture was not synced fast enough.
- **Cause 1, the refresh lock planned for the wrong swap.** Its just-in-time phase places each frame so the game's own swap
  lands right before the screen's pick-up. With Hitchless the swap happens later, on the present thread, after the hand-over
  (the GPU finishing the frame, the wake-up and the copy to the window). Frames could miss the pick-up and appear one refresh later.
  The present thread now measures that hand-over (an upper estimate, from hand-over to swap) and the pacer adds it to the frame's
  ready time (`Hitchless.handoffNs()`), so the swap lands before the pick-up again. The lock's log line shows it as
  "Hitchless hand-over … ms".
- **Cause 2, waiting before the swap.** The present thread waited on the CPU for its copy to finish on the GPU before swapping.
  It now puts in the swap first and gives the slot back after it.
- **Cause 3, oversleeping.** The ready-signal poll parked 50 µs per step, which oversleeps to about 0.1 ms. It now spins for the
  first 0.3 ms, then parks in 20 µs steps.

## nyxel_173: no start-up hitch from Hitchless, and the hitch log says whether a hitch was covered

- Reported: `HITCH 57 ms (typical 3.7): tick 1.0, packet drain 0.2, gc 0, other 55.7`. "Other" is everything outside the
  tick, the packet drain and GC: rendering, the driver, the swap, and Nyxel's own work on the game thread.
- **Start-up:** Hitchless's start waited on the game thread (`up.await`, up to 3 s) while the present thread made its context
  current and compiled its shader, a one-time stall of about this size. It no longer waits. The present thread sets itself up
  while the game keeps presenting as before, and the window is handed over on the first update after it is ready (log:
  "Hitchless: ready after … ms"). It gives up after 5 s.
- **Resize:** a ring rebuild (resize, fullscreen) ran `glCheckFramebufferStatus` per slot and `glGetError`. Each of these waits for
  the driver under Mesa glthread. They now run only on the first build.
- **Hitch log:** every HITCH line now ends with the Hitchless state: `covered by Hitchless (N turned frames)`, `not covered
  (too short or no raw mouse)`, `not covered (menu or mouse free: nothing to turn)` or `Hitchless not running`.

## nyxel_174: Hitchless late warp on every frame, and hitches that move with you

- **World copy before the hand** (`HitchlessWorldMixin`): `GameRenderer.render(IFJ)` is wrapped at `GlStateManager.clear(256)`,
  the depth clear right before the hand is drawn. There the world's colour and depth go into the slot (two blits; the depth
  format is read from the game's framebuffer once per ring build, so the blit formats match). The frame's model-view and
  projection matrices are read from `Camera`'s buffers (`CameraMatrixAccessor`; the game fills them every frame, no GL query),
  along with the camera's interpolated position and a smoothed velocity. The old copy at the start of the HUD stays as a
  fallback, without depth.
- **Hand and HUD stay still:** one shader compares the finished frame with the world copy. Pixels that differ are the hand or
  the HUD and are shown as they are; all others come from the turned or moved world.
- **Late warp (1, `frame.hitchlessLateWarp`, on):** every new frame is turned on the present thread by the raw mouse motion
  since the game read the mouse, right before the swap. The turn is capped at 4° per frame, so a flick stretches the leading edge
  by at most that much; the next frame takes the rest. First person, mouse grabbed, raw mouse available.
- **Movement during hitches (2, `frame.hitchlessMove`, on):** a grid over the old frame (2 px steps at 1080p) is put back into the
  world from its depth (inverse of P·MV) and drawn from the camera's new pose: P·Rd·MV, with Rd = Mᵀ the view turn and
  the camera moved by velocity × time since the frame (at most 0.25 s). It is drawn with a depth test into a present-thread
  framebuffer, over the turned world for edges the old frame never saw, then composited with the hand and HUD. Without depth
  it falls back to turning only. The math was checked numerically against a directly rendered camera.
- **Menu:** "Hitchless late warp" and "Hitchless movement".

## nyxel_175: moving things keep moving through hitches (minimal option 3)

- Each frame the game thread picks up to 16 of the nearest **moving** entities within 64 blocks: players, mobs, items, arrows,
  minecarts and so on. It stores each one's box where it is drawn (interpolated position, relative to the camera; 0.15 wider for
  held items, 0.6 higher for the name tag, lifted 0.02 off the ground under the feet) and its speed (tick motion × 20 per s).
  Entities standing still are skipped. Vehicles and riders are included, so a horse you ride stays with you.
- In the moving-picture mesh, each grid corner is put back into the world from the depth. If it falls inside one of those boxes,
  it moves on with that entity (velocity × time since the frame, at most 0.25 s) before the camera's own movement is applied.
  One loop of 16 box tests per vertex.
- **What it is and is not:** a rigid carry-on of each entity's last picture at its last speed. Limbs, swings, animations, new
  entities and particles stay as they were until the game's next frame. Behind a moving entity the background is stretched
  where the old frame never saw it. The entity loop is a few µs per frame and runs only when movement is on and the mouse is
  in the world.

## nyxel_176: Hitchless fills every missed refresh, cleaner edges, movement turns with you

- **Every missed refresh is filled.** A stand-in frame now goes up once a frame is 1.5 refreshes or 1.6× the game's usual gap
  late. Before, it took at least 20 ms and 2 refreshes, so at 144 Hz a frame late by one refresh still showed as a stutter. Now
  that the stand-in is late-warped, moved and carries moving entities, it fits between real frames. A game running steadily
  under the refresh rate is still left alone (the gap rule).
- **Edges cut open and filled from behind.** The moving-picture mesh has two layers, using a geometry shader.
  - Layer 1 is the picture itself, but triangles that span a depth jump (more than 0.3 blocks and 8 %, measured in the old
    view) are dropped instead of stretched.
  - Layer 0 is drawn afterwards with the depth test. Each corner takes the farthest depth, and its colour, from a 12-direction
    ring 8 px wide at 1080p, so the background extends in under each edge and shows through where the old frame never saw
    behind an object (the sky behind a hill, the wall behind a player).
- **Movement turns with you.** During a hitch, the horizontal camera motion is rotated by half of your yaw change (the path
  curves from the old heading to the new one). Holding W while turning now keeps you walking forward.

## nyxel_177: Hitchless draws the terrain for real during hitches

- **What:** in a hitch of 20 ms or more, the present thread draws the blocks itself from the camera's new pose. This is a real
  render from the chunk data already on the GPU, not a reshaped picture. It calls nothing of Minecraft's or the terrain engine'ss
  renderer, since the game thread may be frozen inside it. About 400 lines: `HitchTerrain` plus a tap in the terrain engine.
- **Tap (`HitchlessTerrainTap`, the terrain engine common):**
  - Shader sources are recorded when the terrain engine compiles them (`GlShader.compile`) and tied to their program (`attachTo`),
    because the terrain engine deletes shader objects after linking.
  - Per pass: the program handle, vertex format, primitive type and fetch mode (`DefaultChunkRenderer.render`).
  - The region manager (`RenderSectionManager` constructor).
  - The terrain draw's camera (`CameraTransform`) and matrices.
  - Two getters were added to `SectionRenderDataStorage`: the allocation of each section, and vertices per arena element.
- **Present thread (`HitchTerrain`):**
  - **Programs:** each game program is compiled again from the same sources in the present context. Its uniforms (fog,
    texture slots, material settings) are copied from the original with `glGetUniform*`, once per hitch. Chunk fade-in ages
    are set to "old". The matrices are this thread's: the model-view is Rd·MV0, with the projection unchanged.
  - **Regions:** every loaded region inside the new frustum is drawn with one `glMultiDrawElementsBaseVertex`, one command
    per section allocation, through a DSA vertex array bound to the region's shared vertex buffer.
  - **Index buffers:** one per primitive type, generated here with the terrain engine'ss own `generateSimpleIndexBuffer`.
  - **Region offsets:** origin − (terrain camera + velocity × t, the horizontal part turned with the yaw as in 176).
  - **Textures:** the block atlas and the lightmap are shared and bound to units 0 and 1, as the terrain engine'ss shader expects.
  - **Safety checks:** ranges past an arena's capacity are skipped, a region list that changes during the copy falls back to
    the moved picture for that refresh, and an exception switches the feature off.
- **Compositing in the warp framebuffer:**
  1. The turned old picture is drawn as the background (the sky).
  2. The real opaque, cutout and cutout-mipped terrain goes on top with depth.
  3. The old picture's mesh is drawn only where it lies in an entity or block-entity box (layer 2: a triangle is kept when
     all three corners are in a box and it spans no depth jump), depth-tested against the real terrain. Entities are now
     taken whether they move or not, plus up to 48 boxes for the nearest block entities within 32 blocks.
  4. Sorted passes (water, stained glass) are blended on top, unsorted.
  5. The hand and HUD are composited as before.
- **Not covered:** particles, the block outline, breaking cracks and clouds come only from the turned background. Pulled
  vertex-fetch passes fall back to the moved picture.
- **Setting:** `frame.hitchlessTerrain` (on), "Hitchless real terrain". Log: "Hitchless terrain: copied program …" and
  "terrain drawn for real during a hitch".

## nyxel_178: real terrain checks itself before use; Hitchless behind every screen

- **Self-test.** The real terrain (177) is only used once it has been shown to match the game. After a real frame goes up,
  while its slot is still held, the present thread draws that frame's terrain from the game's own camera and matrices
  (`HitchTerrain.draw` with the frame's `tMv`/`tPj`/camera). A small shader then compares it with what the game drew, at
  64 × 36 points:
  - its depth copy, converted to distance with the frame's projection;
  - its colour copy, taken before the hand.

  Readback is 9 KB with one `glReadPixels`. The test needs at least 200 points with terrain. It passes when at least 50 % are
  at the same distance (within 1 %), at most 8 % come out more than 2 % nearer than the game's (a shift, a wrong height or
  a wrong matrix shows up here), and at least 70 % of the matching points have the same colour (within 0.1 per channel:
  lighting, fog, textures, black terrain). Water, entities and particles in front only lower the match rate; they never
  count as an error.
  - On a pass, real terrain switches on; on a fail, it stays off and the moved picture from 176 is used. The log gives the
    numbers either way.
  - With too little terrain in view, the test runs again 3 s later, up to 20 tries.
  - The warp framebuffer's depth is now a texture, so the test can sample it. The test runs once per session and costs one
    terrain draw and one small readback on the present thread.
- **Behind every screen.** The world copy is now also taken while a screen is open (chat, inventory, chests, pause menu). In a
  hitch there, the world keeps moving: entities, and your own motion such as knockback or falling. The screen's pixels differ
  from the world copy, so they are shown unchanged. The mouse doesn't turn the camera then (`turnable`), and the late warp
  stays first-person in-world only. Screens that darken the whole world still show the frame as it was.

## nyxel_179: Hitchless inventories: slot hover and held item drawn at the pointer

- **What:** in every inventory screen (`InventoryMenuScreen` and its subclasses: player inventory, chests, furnaces, creative
  and so on), the slot hover highlight and the item on the cursor are no longer drawn by the game. Hitchless's present thread
  draws them right before each swap, at the pointer as it is at that moment. They follow the hand with no frame of delay,
  the way a hardware cursor does, and keep following it through hitches, which are filled as in 176–178.
- **Game side (`GuiLatchMixin`):**
  - At `render` HEAD it records the active slots' positions (`InventorySlot.isActive`), the GUI scale and the game's mouse.
  - The highlight's `fillGradient` (16×16, `0x80FFFFFF`) is skipped.
  - The first `drawItem` (the held stack) is drawn into a small texture of the frame's slot: 18 GUI px square, with depth for
    3D block items. The viewport is offset so the item lands there at its usual coordinates, and it is cleared with
    `glClearBufferfv`, so no cached GL state changes.
  - Clicks, tooltips and all other drawing are untouched.
- **Present side (`guiOverlay`):**
  - The pointer comes from `XQueryPointer` on the game window, on the present thread's own X11 connection. The window id comes
    from SDL's `SDL.window.x11.window` property. The pointer is converted to GUI pixels with the screen's scale.
  - The slot under it is found with the game's own test (`isMouseOverSlot`: the slot's 16 px square, 1 px wider on each side),
    and the half-white highlight is drawn there.
  - The held item's texture is drawn premultiplied at the pointer plus the item's offset from the mouse.
  - Without X11, the game's mouse position from that frame is used, so it looks as before.
- **Still the game's:** tooltips, button hover, typing and loading screens are drawn by the game, so they wait for it. A
  tooltip can trail the highlight during a hitch.
- **Setting:** `frame.hitchlessGui` (on), "Hitchless inventories".

## nyxel_180: tooltips and button hover follow the pointer too; screens keep reacting through hitches

- **Tooltips (inventory screens):** each slot's tooltip is drawn by the screen's own tooltip code (`Screen.renderTooltip`,
  called through `ScreenTooltipInvoker`, so mods' tooltip hooks still apply) into a texture cached per slot. The cache is
  keyed by the stack's identity, count and metadata.
  - The mouse is placed so the box starts at the texture's corner, and its inner size is worked out as the game does: the
    widest line, then 8 px, plus 2 and 10 px per extra line.
  - Each frame, the slot under the game's mouse comes first, then up to three more slots within about 0.6 ms, so a slot is
    usually ready before the hand reaches it.
  - Where the present thread has the hovered slot's tooltip, the game's own draw is skipped. The present thread places it at
    the live pointer with the game's clamping rules (`+12/−12`, flipped left at the right edge, pulled up at the bottom) and
    draws it last, only while the cursor holds nothing.
  - A tooltip that would be clamped at the probe position is left to the game.
- **Button hover (every screen):** plain buttons (`ButtonWidget`, `OptionButtonWidget`; sliders are excluded, since their
  drawing moves their value with the mouse) are drawn unhovered by the game. Their hovered look is drawn once into a texture by
  the button's own code, and again whenever the text or size changes. The present thread puts it over the button under the
  pointer. The button's `hovered` flag is set back to the game's mouse, so code that reads it is unchanged.
- **Hitches in screens:** when the game misses refreshes on a screen without a world to turn (main menu, server list,
  options), the present thread puts the last frame up again at each refresh with hover, held item and tooltip at the live
  pointer.
- **Clean-up:** cached textures are dropped when the screen changes, and deleted one second later, in case the present thread
  is still drawing them.
- **Still the game's:** typed text, text-field carets, sliders, scrolling lists, the main menu panorama and loading screens.

## nyxel_181: typing, carets, slider knobs and the title panorama through hitches

- **Typed characters (X11):** `RawMouse`'s XInput2 connection also takes raw key presses (`XI_RawKeyPress`). Each keycode is
  mapped with the current XKB layout group and Shift (`XkbGetState`, `XkbKeycodeToKeysym`), with Caps Lock for letters. Keysyms
  become characters: Latin-1, Unicode keysyms, Cyrillic including Ukrainian, keypad digits. Backspace and Enter/Escape are
  control codes, and Ctrl combinations are ignored. Keys get sequence numbers, and `Screen.handleInputs` RETURN marks how far
  the game has read.
- **Focused text field (`TextFieldLatchMixin`):** the caret position is worked out exactly as `TextFieldWidget.render` works it
  out: the visible substring, `x + 4` with a border, `drawWithShadow`'s end `x + 1 + width`, a bar when inside the text or the
  field is full, otherwise `_`. The field then draws without its caret (`focusedTicks = 6`, restored after).
  - The present thread draws the caret on its own clock (300 ms on, 300 ms off, as the game).
  - When the caret is at the end and nothing is selected, it first draws the characters typed since the game's last read,
    from a glyph atlas drawn once per colour and GUI scale by the game's own font (ASCII + Cyrillic + Ukrainian, with shadow).
    Each character advances by the font's own width, and the echo stops where the field would scroll. Typing shows at the
    next refresh instead of the next tick (1.8.9 reads screen keys 20 times a second), and keeps showing through hitches.
- **Sliders (`SliderLatchMixin`):** while an `OptionSliderWidget` is dragged, its two knob halves are not drawn by the game. The
  present thread draws the knob (one texture, drawn once by the widget's own `drawTexture`) at the pointer:
  `x + clamp(mouse - (x + 4), 0, width - 8)`. The value text follows when the game draws again.
- **Title panorama (`TitleLatchMixin`):** after the second full-screen gradient (before the logo), the background is copied. The
  gradients don't vary along x, so a horizontal shift is exact. The panorama's speed is measured on the GPU from two of the
  game's own frames at least a second apart: a sum of absolute differences at 256 points for shifts of −96…96 px, used only
  when the best match is under half the median. In a hitch on the title screen, the background moves on at that speed under
  the logo and buttons, kept unchanged by the same frame/background comparison. Capped at 3 s.
- **Not covered:** scrolling lists (their content outside the visible area and their scrolling dirt background exist only when
  the game draws them; 1.8.9 also scrolls them once per tick), and loading-screen progress (which is the game thread's own
  work, so there is nothing true to show ahead of it).

## nyxel_182: Hitchless lines up with what the game shows next

Each place where the stand-in could disagree with the game's next real frame was found and closed:

- **Turning after a hitch (`MouseSmooth`):** during a hitch the screen follows the raw motion. Afterwards, mouse smoothing used
  to spread the piled-up counts over several frames, so the camera fell behind what had been shown and snapped back. Once
  Hitchless has shown turned frames (`turnedTotal` changed), the next read takes the counts as they are and the smoother starts
  fresh.
- **Raw input during grabs (`RawMouse`):** XInput 2.2 is now requested. Under 2.0 rules, raw events stop while a grab is
  active, which is the case for SDL's relative mouse mode; from 2.1 they are sent regardless of grabs.
- **Typed text:**
  - Raw key presses only count while the game window has the input focus (`XGetInputFocus`). Raw events go to every client,
    and a held key gives exactly one press and one release (no autorepeat).
  - Each key the game reads (`Screen.handleKeyboard` → `keyPressed`, whatever screen overrides it) is matched by content among
    the next 16 raw keys (`RawMouse.consume`). The two streams cannot drift apart: a raw key the game never got is stepped over.
  - The frame records how far the game has read, so the echo begins exactly where that frame's text ends: no doubled and no
    missing letters for a frame.
  - Keys from before the field got the focus (the T that opened chat, walking keys) and keys older than 1.5 s are never echoed.
- **Slider knob:** placed with the game's own rounding, `option.normalize(option.denormalize(v))` as `OptionSliderWidget` does,
  so it sits on the same step the game will show.
- **Walking through a hitch:** the camera carries on only while a movement key is held, per the raw key state (X keycode =
  LWJGL 2 code + 8 for these keys). It stops where the last one was let go, as the game's catch-up ticks will. It carries on
  for at most 0.5 s, matching `TickTimer`'s 10-tick catch-up limit (0.25 s before).
- **Still a guess by nature:** other players and mobs during a hitch. Their real positions come from server packets the client
  hasn't processed yet, so their last speed is the best available prediction.

## nyxel_183: build fix

- `ButtonWidget.width` and `height` are protected in 1.8.9, so 180–182 did not compile (10 errors). They are now read through
  `ButtonHoverAccessor` (`nyxel$width()`, `nyxel$height()`) in `ScreenLatchMixin` and `Hitchless`.

## nyxel_184: the Hitchless thread no longer reads the terrain engine'ss live tables; stall stack dump

- Reported with 183: joining a server stays on the join screen. No block outline when pointing at blocks (cause not found yet).
- **Concurrent reads removed:** since 177, the present thread iterated the terrain engine'ss region list and each region's per-pass
  storage map (fastutil open-hash maps) directly, while the game thread changed them. That happens most when joining a busy
  server, with chunks streaming in. A read during a rehash can loop forever or return garbage.
  - Now `HitchTerrain.snapshot()` runs on the game thread, once per frame from `captureTerrain`. It copies each (region, pass)
    storage into an immutable `Draw`: VBO id, region origin, and per-section counts and base vertices, checked against the
    arena's capacity.
  - Only storages whose new `hitchVersion` has changed are copied again. The counter is bumped in
    `SectionRenderDataStorage.invalidateCachedBatches`, which every mesh, index or offset change goes through. The VBO id is
    also checked, since an arena resize gives a new buffer. A frame costs a few hundred map lookups.
  - The present thread draws only from the frame's snapshot.
- **The self-test (178) waits 10 s after the world changes,** so it never runs while a server join is still streaming chunks.
- **Stall dump:** if the game thread hands over no frame for 3 s while Hitchless has the window, the present thread logs the
  game thread's state and full stack once: "the game thread has produced no frame for N s".

## nyxel_185: no blur, no ripple on turns

- Reported with 184: blur, and the most ripple yet on turns (not tearing).
- **Cause:** 182 asked for XInput 2.2. Under 2.0, raw motion stopped while SDL's relative mode had the pointer grabbed, so the
  late warp (174) had effectively been turning by nothing. From 182 it really turned every frame, and two problems showed:
  - **Blur:** the world copy was sampled with linear filtering, so every turned frame was resampled and softened.
  - **Ripple:** 182 made `MouseSmooth` restart whenever Hitchless had shown a turned frame. With every missed refresh filled
    (176), that was constantly, so turning lost its smoothing again and again.
- **Fixes:**
  - The world copy is sampled pixel for pixel (`GL_NEAREST`), with no blending anywhere.
  - The late warp only runs when it would move the picture by at least half a pixel. Below that, the frame goes up exactly as
    the game drew it, with no resampling at all.
  - `MouseSmooth` only takes piled-up counts unsmoothed after a real hitch: one shown turned for more than 50 ms
    (`Hitchless.longHitches`).

## nyxel_186: 184 plus the blur fix only

- The user's 184 report: working really well, the only problem was the blur. 185's `MouseSmooth` change (restart only after
  hitches over 50 ms) is reverted to the 182–184 behaviour (restart after any turned frame).
- Kept from 185: pixel-for-pixel sampling (`GL_NEAREST`), and frames shown untouched when the late warp would move them by
  less than half a pixel.

## nyxel_187: frame generation (one frame per refresh), and no smear at the edges

- **Edge blur on fast turns (reported):** the late warp turned the picture further than the game drew it. At the leading
  edges and corners the sample fell outside the picture and was clamped, so the outermost pixels were stretched. In the late
  warp the turn now eases off towards the edges: the weight is `min(edge distance / (2 × shift), 1)`, so every sample stays
  inside the picture. All pixels shown are ones the game drew; nothing is stretched and no seam appears. Stand-in frames during
  hitches are unchanged: there, real terrain or the moved picture covers the view.
- **Frame generation (`frame.hitchlessFrameGen`, on; "Hitchless frame generation"):**
  - **One frame per refresh:** with the screen's vblank known, a real frame is no longer swapped the moment it arrives. It is
    put up at the refresh's pick-up time (`nextPickup`, latch + 0.6 ms before the vblank), and a newer real frame that comes in
    while waiting replaces it. Each refresh gets exactly one frame, turned with the mouse as it is at the pick-up. It waits no
    longer than it would have in the swap queue.
  - **Hand-over measurement:** the wait for the pick-up is left out of the measured hand-over (172), so the pacer's
    just-in-time phase is not pushed earlier.
  - **Filling:** any refresh that gets no real frame (shown frame older than half a refresh at the decision) gets a built one,
    as during hitches: turned, moved, entities carried on, real terrain in gaps over 20 ms. This happens at any frame rate,
    including a game running steadily below the refresh rate, which 176 left alone.

## nyxel_188: edge easing per axis

- Reported with 187: blur at the top of the screen during rapid camera movement. 187 eased the late warp by the distance to
  the nearest edge of any kind, so a sideways turn was also eased near the top and bottom. The picture was bent there, which
  looks like blur in motion.
- The easing is now per axis, and only towards the edge the samples move to:
  `w = clamp(edge distance in the shift's direction / (3 × |shift|), 0, 1)`, for x and y separately. A sideways turn leaves the
  top and bottom untouched. The side band is wider and gentler (3× instead of 2×), and samples still never leave the picture.

## nyxel_189: late warp capped at 3 px per frame

- A slight softness remained in the band at the side edge on very fast flicks: the warp runs out of picture there. The late
  warp now moves the picture at most 3 screen pixels per frame (measured at the centre, from the frame's projection), so the
  eased band (back to 2× the shift) stays about 6 px wide. Larger turns come with the next real or built frame. Hitch
  stand-ins are not capped.

## nyxel_190: built frames use the game's own tick interpolation; real terrain in every built frame

- **Exact positions within a tick:** Minecraft draws the camera and every entity at `prevTick + (current − prevTick) ×
  tickDelta`, with tickDelta advancing 20 per second until the next tick.
  - The camera's motion is now taken from exactly that: `(x − prevTickX) × 20` per second, with the frame's tickDelta stored.
    176–184 used a speed measured from frame to frame. Until the next tick (`(1 − tickDelta) / 20` s), a built frame puts the
    camera exactly where the game's next frame will.
  - Only the part after that is a guess: turned with the view (176), and stopped where the movement keys were let go (182),
    which now applies only beyond the tick.
  - Entities already moved by `(x − prevTickX) × 20` per second (175), which is the same interpolation, so they are exact within
    the tick as well.
  - Nyxel's Ultra smoothing curves can still put the drawn position about a centimetre off the straight interpolation.
- **Real terrain in every built frame** (when the self-test has passed), not only in gaps over 20 ms. Short gaps then look like
  real frames too.
- **Overscan (edge band on very fast flicks) is next**, as its own build.

## nyxel_191: overscan

- **What:** while Hitchless has the window, the world pass is drawn into a target a margin larger than the screen on every
  side: 3 % of the height, at least 8 px (32 px at 1080p), at the same pixel density. The screen gets the centre 1:1. Turned
  and built frames work from the whole larger picture, so the late warp's edge band is outside the screen, and the late warp
  may now move as far as the margin (3 px without overscan).
- **How (`Overscan`, `OverscanGlMixin`, `OverscanTargetMixin`):**
  - **Start:** at `GameRenderer.render(IFJ)` HEAD, the larger target (colour texture plus the game's own depth format) is
    bound with its viewport.
  - **Projection:** every projection reset in the world pass (`GlStateManager.loadIdentity` in `GL_PROJECTION`) gets
    `scale(screen / target)` on x and y first, so each perspective the pass sets (main, sky, clouds) is widened alike. It
    reads back the same way through `glGetFloat` (the terrain engine, frustum, Camera buffers).
  - **Viewport and binds:** `GlStateManager.viewport` with the screen's full size becomes the target's. `RenderTarget.bindWrite`
    on the game's target during the pass binds the larger one.
  - **End:** at the depth clear before the hand (after Hitchless's world copy), or at the pass's RETURN, the centre colour and
    depth are blitted into the game's target. The hand, HUD and screens go there as always.
  - **Safety:** a frame whose projection aspect does not match the target (the projection was not widened) turns overscan off
    for good, and that frame is not used.
- **Hitchless in world-picture coordinates:**
  - Slots hold world textures the size of the larger picture, plus `vrect`: the part drawn this frame (all of it when
    overscanned, the screen-sized centre otherwise, e.g. for the HUD-time fallback copy or the title panorama).
  - The composite, turn, edge easing, mesh grid, self-test and panorama SAD all address the world picture with the screen at
    `off` = margin. The warp target is the size of the larger picture.
  - TerrainGpu reads the viewport and depth from the bound framebuffer, so it follows the larger target automatically.
- **Setting:** `frame.hitchlessOverscan` (on), "Hitchless overscan". Log: "Hitchless overscan: the world is drawn at …".

## nyxel_192: built frames from the game's newest tick, entities turn, water sorted as the game sorts it

- **Newest tick:** at `GameRenderer.render(FJ)` HEAD, after the frame's ticks have run and before it is drawn, the game
  publishes a `TickSnap`: the time, the frame's partial tick, the camera's previous and current tick position, and for each
  entity in the last world copy its previous and current tick position, body yaw and head yaw (non-living: yaw).
  - Built frames use it as soon as it exists, while that real frame is still being drawn. For a built frame at time t, the
    partial tick is `partial + (t − at) × 20`, and the camera and every entity are placed at the game's own interpolation for
    that partial. That is exactly where a game drawing at any frame rate would put them.
  - Past the end of the newest tick (the game has not simulated further, e.g. it is stuck), motion is carried on linearly:
    for the camera, turned with the view and stopped on key release as before. A game stuck the same way at any frame rate
    would show nothing newer.
- **Entities turn:** in each entity's box, the old picture's points (rebuilt in 3D from depth) are turned about the entity's
  vertical axis by the change in its interpolated yaw: the head yaw above the neck (`eye height − 0.25`), the body yaw below.
  The model is turned by −yaw, so the points turn the other way. Limb animation is still not possible: it needs the model
  code, which is shared with the game thread.
- **Water and glass sorted (`HitchTerrain`):** sorted passes now draw with the terrain engine'ss own sorted index data, as
  `BatchAssembler` does: per section and facing, the element count, the base vertex (vertex offset) and the index offset in
  bytes into the region's index buffer (`SectionRenderDataUnsafe.Strategy.FULL`). Each range is checked against the index
  arena's capacity. Sections are drawn back to front (centres from `LocalSectionIndex`) across all regions in view.
- **Next:** server movement packets for other players and mobs, read on the network thread during hitches.

## nyxel_193: flying ripple fixed, harsh turns drawn for real, server packets during hitches

- **Ripple when flying (reported with 191):** built frames timed their movement from the world copy, which is taken late in
  the frame, while the game's partial tick belongs to the frame's start. Built frames ran a few ms of movement ahead of the
  next real frame, so fast flight went forward and back. Every built frame is now timed from the frame's start (`tf`, the
  time the newest-tick snapshot was published), which is the game's own clock.
- **Lag on very harsh turns (reported with 191):** the late warp is capped at the overscan margin per frame. When a turn needs
  more than that (`turnPixels`, uncapped), the real frame is no longer capped. It is drawn for real from the current view,
  the same way as built frames: real terrain, entities from the picture, hand and HUD unchanged. It keeps up with the hand,
  with no edge band. This only runs when the real-terrain self-test has passed.
- **Server packets (`PacketTrack`, `PacketTrackMixin`, accessors for the three packets):**
  - `handleEntityMove`, `handleEntityTeleport` and `handleEntityHeadAngles` run first on the network thread, which only
    queues them, and then on the game thread. Each packet is counted in on the first run (relative moves summed, teleports
    absolute, yaw and head yaw) and out on the second.
  - What remains is exactly what the server has sent and the game has not applied.
  - In a real hitch (picture older than 50 ms), an entity with pending movement goes from its last tick position to the
    server's position over 3 ticks, as the client moves other entities when it handles such a packet. Its head takes the
    server's head yaw, and its body turns towards the server's yaw.
  - The newest-tick snapshot carries each entity's network id and last applied protocol position (`packetX/Y/Z`). Pending
    data is dropped on world change.
- **Not possible, unchanged:** limb animation (Minecraft's model code is shared with the game thread, which is drawing at
  the same moment), and anything that does not exist yet, such as new particles, new entities or chat lines.

## nyxel_194: optical flow (after AMD FSR 3) for motion the game does not report; the shown frame is kept

- **Kept slot:** the frame on the screen used to be handed back to the game as soon as it was shown. During a hitch the game
  could then write a new frame into the very slot stand-ins were being built from, which tore them. It is now kept (`held`)
  until the next real frame replaces it, and handed back when the game takes the window back. A slot dropped by a ring
  rebuild is not reused.
- **Optical flow (`frame.hitchlessFlow`, on; "Hitchless optical flow"):** when a new real frame comes in while the game is
  slower than the screen (more than 1.2 refreshes, under 250 ms since the previous one):
  1. The previous real frame is moved to the new frame's camera and entity positions and turns, which are all known exactly
     (`moveFrame`: the same depth mesh, camera turn and translation, and per-entity motion and yaw matched by entity).
  2. Luminance pyramids of both, at half resolution with 4 levels (`glGenerateTextureMipmap`).
  3. Coarse-to-fine 8×8 block matching (SAD). Each finer level starts from the best of the 4 nearest coarser vectors (×2),
     then searches ±2, or ±6 at the top level. At the finest level no motion wins when it matches as well (within 2 %).
  4. A 3×3 vector median.
  - What is left is the motion the game does not report: limbs, swings, particles, animated textures.
  - In built frames from that slot, each mesh vertex moves on by `−vector × (time since the frame / frame interval)`, at most
    1.5 intervals and 64 px, applied after projection.
- **Attribution:** the method is adapted from AMD FidelityFX SDK, FSR 3 optical flow (`ffx_opticalflow_*.h`). Those files are
  under MIT, listed as such in the SDK's `docs/license.md`, a copy of which is in `docs/third-party/`. The GLSL is new; AMD's
  copyright and MIT notice are kept in `Hitchless.java` above the implementation. No other SDK files are used.

## nyxel_195: exact built frames (the game draws the in-between moments itself)

- **Exact layers (`frame.hitchlessExact`, on; "Hitchless exact frames"):** when the game is slower than the screen, the
  moments of the built frames to come are known in advance: the real frame's start plus whole refreshes
  (k = ⌈game gap / refresh⌉ − 1, at most 3, and never past the next tick, partial ≤ 2).
  - `HitchlessLayerMixin` wraps `WorldRenderer.renderEntities`, `ParticleManager.renderLitParticles` and `renderParticles` in
    `GameRenderer.render(IFJ)`. Before each of the frame's own calls, the same call runs once per moment, at that moment's
    partial tick, into a layer of the slot. The layer has its own colour, plus depth copied from the frame's terrain.
  - Everything is the game's own code: limbs, swings, held items, armour, chest lids, name tags, particles.
  - The frame's own call comes last, so the dispatchers' camera and the particles' interpolation are left as without layers.
  - `Lighting` and the lightmap are put back between passes as the game had them. `PlayerLod.frameStart` is not repeated for
    layer passes. A bind of the game's render target during a layer pass goes to the layer (`Overscan.bind`).
- **Built frames' moment:** a built frame now shows the moment as far after its real frame's start as it goes up after that
  frame went up: `s.tf + (due − s.shownAt)`. Before, it showed "now", ahead of the real frames, so the next real frame
  stepped back. Now every frame on the screen is the same time behind; the mouse turn is still applied at the pick-up.
  - When a layer exists for that moment (within 0.3 refresh), the built frame uses the layer's exact moment for the camera.
    It draws the real terrain (HitchTerrain), then the layer as a premultiplied, depth-tested mesh nudged in front of the
    terrain it was drawn on (`layer == 3`, no cut at depth jumps), then water.
- **Fallbacks:** without a layer (longer hitches, past the next tick, the terrain self-test not passed, overscan off), the
  entity boxes and the optical flow of 194 are used as before.
- **Cost:** one extra entity and particle pass per built frame, on the game thread, only while the game is slower than the
  screen. No input delay is added; real frames are not held back.

## nyxel_196: the shadow renderer (the next ticks, drawn on the present thread during a hitch)

- **Why:** in a hitch the game thread runs nothing. What the next ticks show still follows from the last state plus the packets
  that keep arriving on the network thread (PacketTrack). The game will apply exactly those once it catches up.
- **Entities** (`HitchShadow.drawEntities`; players and the posable mobs Tableau keeps as LEGION instances):
  - At each frame's capture, `Tableau.shadowOf` stores the kept records (`Legion.Cached`) and the posing state: limb angle at
    the current tick, limb amount (current and previous), age, pitch, arm swing ticks, hurt time, held-item pose, light.
  - On the present thread, `Tableau.shadowPose` runs the entity's tick rules on for the built frame's moment: the limb amount
    eases 0.4 of the way to 4 × speed each tick and the limb angle adds it; the swing counts to 6 ticks; the hurt time counts
    down; the age adds one per tick. Position and body/head yaw are where `entMotion` puts them, server packets included.
  - `Legion.poseInto` (split out of `requeuePosed`) poses the records with EntityEngine's bones, the same maths as the
    game's LEGION draw: skin, armour, held item, head.
  - They are drawn with LEGION's mesh buffer, index buffer and texture arrays (shared objects), through this thread's VAO, SSBO
    and indirect buffer. The shading matches LEGION's: two item lights fixed in the world, lightmap, fog (FogMirror plus the
    GameRenderer fog colour), alpha test, and the glint pass at its measured scroll speed.
  - Their boxes in the picture keep only the name-tag strip. Entities that cannot be posed (not kept, a texture not in an
    array, the model lock held) come from the picture as before.
  - `HitchShadow.MODEL_LOCK` is held by the game's entity pass (in `HitchlessLayerMixin`) and tried by the shadow, so models
    and LEGION's scratch are never posed by both at once.
- **Particles** (`HitchShadow.drawParticles`): at each frame, the quads of `renderParticles` are copied at each tessellator
  draw (28-byte particle format), with each particle's vertex range, motion, gravity, ground flag and remaining life
  (`ParticleShadowAccessor`). In built frames each quad moves on by the particle tick: gravity 0.04 × g, drag 0.98, ground
  friction 0.7, gone when its life runs out. It is drawn with its batch's texture and depth mask, blended, with lightmap and fog.
  Changes a particle class makes to its own size or colour over its life are not followed.
- **Where:** built frames on the real-terrain path with no exact layer for their moment (195 covers the moments within a
  tick). Order: real terrain, shadow entities, remaining boxes from the picture, shadow particles, water.
- **Setting:** `frame.hitchlessShadow` (on), "Hitchless shadow renderer". Outside hitches it only copies the frame's particles.

## nyxel_197: the shadow renderer covers every LEGION entity, whatever the game thread is doing; particles land

- **Pure posing (`EntityEngine.bonesPure`, `Legion.poseShadow`):** the vanilla humanoid and player maths (and the quadruped and
  chicken maths) are computed into local arrays, never into the model. Arm and leg pivots, sneak, riding, sword block, bow aim,
  swing and idle sway are worked out the same way; hat, sleeves, pants and jacket copy their parts. `poseShadow` uses its own
  scratch matrices. So players, humanoid armour, cows and pigs are posed even while the game thread is stuck inside its own
  entity pass. Other models (villagers, blazes, sheep, zombies, …) are posed by their own `setAngles` only when the model lock
  is free; otherwise they keep their captured pose and still move and turn. The lock is now only tried, never required.
- **Shadow-only captures (`Tableau.shadowCapture`):** an entity the kept path does not take (sneaking, using an item, riding,
  walking with a cape, turning, mobs not kept, captures refused) is captured about once a second during its normal draw. It
  looks the same, and its records are kept beside it (`Rec.shLg`), checked against the expected arguments (`shadowCheck`),
  with glint speed from two captures. The entity stays on the normal path.
  - `Tableau.shadowOf` takes the kept capture or the shadow one. The limb angle now comes from the entity itself
    (`handSwing`, the game's limb angle at its current tick), and the snapshot carries sneak, riding, sword block (right-arm
    pose 3) and bow aim.
  - Hurt entities: the last capture from before the hit is drawn with the red overlay for the hurt time left.
- **Dropped items:** boxes of item entities spin by 1/20 rad per tick and bob by 0.1·sin(age/10 + phase), as their renderer
  does (`ItemEntityAgeAccessor`).
- **Particles land:** a falling particle in a built frame looks up, once (on the present thread, from the client world as the
  game left it), the top of the first colliding block within 8 blocks under it. It stops there, as its own move would stop it,
  and then gets the 0.7 ground friction. A failed lookup means no floor.

## nyxel_198: burning and hurt entities in the shadow, flames, particles collide like the game's

- **Hurt and burning entities are captured too:** during a shadow-only capture (`Tableau.shadowCapturing`), LEGION also takes
  hurt and burning entities. A hurt entity's body and armour carry the red overlay (0.3, the posed path's value), so that frame
  looks as before. A burning entity's model is opaque and alpha-tested like its flames, which vanilla still draws,
  depth-tested against it. The capture flag is cleared in every `finishCapture`.
- **Flames in shadow frames:** for a burning shadow entity, `HitchShadow.flames` builds the stack of `Render.renderEntityOnFire`.
  Width ×1.4, a quad every 0.45 up, each 0.9 as wide and 0.03 further back, the two flame sprites alternating (sprite UVs
  refreshed from the blocks atlas each second), facing the view's yaw, full bright, alpha-tested, with fog.
- **Particles collide like EntityFX:** each particle's ticks run incrementally (every tick once per capture, at most 64).
  Gravity first, then the move clipped one axis at a time against the colliding block boxes (y, then x, then z, as
  `Entity.move`): landing on top of what it hits, its head stopping under a ceiling, a wall stopping that axis. Then 0.98 drag
  and 0.7 friction on the ground. It falls off edges, since the ground is tested every tick. World positions are in double.
- **Models no renderer of Nyxel knows** (other mods' entities or cosmetics): their pixels still come from the picture, moved
  and turned with the packets, with the optical flow (194) carrying their limb motion on.

## nyxel_199: the shadow keeps everything an entity draws (cosmetics, other mods' layers and models)

- **Before:** a shadow capture was refused as soon as the entity drew anything LEGION does not take. Those entities, mostly
  ones with other mods' cosmetics, fell back to the picture.
- **Now, inside a shadow capture** (`Tableau.shadowCapturing`), those draws are kept as geometry instead (`HitchShadow.Extras`):
  - tessellator draws (`BufferUploaderMixin`), quads and triangles in any vertex format (position, texture, colour, lightmap,
    normal read from the format);
  - model parts drawn on their own (`ModelPartBatchMixin`): their boxes and children, placed as the part's render places them
    (offset, pivot × scale, rotate Z, Y, X);
  - models the CPU engine poses (`EntityEngine.render`).
  - Each vertex goes into the entity's origin space through the model-view it was drawn with. The draw's texture, colour (when
    the format has none), lightmap, normal, lighting, blend function and depth mask are kept, plus what it hangs under
    (`Legion.attach`: head or held arm).
- **Shadow frames** draw them with the entity: through the posing just done for it (`Legion.shadowHead`, `shadowArm`), the
  body turn (`shadowTurn`) and its origin. Shading matches LEGION's (two item lights where the draw was lit, lightmap, fog),
  alpha-tested (blended draws with their own blend function), white where no texture was bound. They move, turn and follow
  the head or arm with the entity; a cosmetic's own animation stays as it was captured.
- Name tags are left to the picture, and so is anything drawn with raw OpenGL calls.

## nyxel_200: cosmetic animation, name tags, raw OpenGL, and everything the server has already sent

- **Raw OpenGL draws** (`GlGen.rawHook`): every generated GL wrapper for glBegin, glVertex*, glTexCoord*, glColor* and
  glNormal* starts with one static flag test (`HitchShadow.rawOn`). The rewrite sends every class's GL calls through these
  wrappers, mods included. While a shadow capture runs, the calls are handed to `HitchShadow.rawGL` on the capturing thread.
  At glEnd the primitive is kept as geometry like a tessellator draw: quads, quad strips, triangles, strips, fans, polygons;
  lines are not kept. The flag is cleared when every capture ends, failed or not.
- **Cosmetic animation** (`HitchShadow.animated`): an entity with geometry of its own within 24 blocks is shadow-captured
  20 times a second (at most 4 such captures a frame), into a ring of its last 32 captures with their times and body yaw. In a
  hitch, the latest capture is matched against older ones (aligned for the body turn): the closest at least 0.12 s back,
  with mean squared vertex error under 1e-5 and real motion in between, gives the loop length. A built frame shows the point of
  the loop its moment falls on, interpolated between the two captures around it. Without a loop, the last capture is kept.
- **Name tags:** in the picture's entity boxes, pixels above the bounding box (the name tag) now only move with the entity.
  They no longer turn with its head, so a tag stays facing the camera, as the game draws it.
- **What the server has sent but the game has not handled yet** (`PacketTrack`, counted in on the network thread and
  cleared on the game thread):
  - arm swings (animation 0): the shadow plays the 6-tick swing from the packet's arrival;
  - hits (animation 1, entity event 2): the red overlay for half a second;
  - the flags byte (entity data 0): sneaking and burning;
  - removals: the entity disappears from built frames, shadow and picture box alike.
  - Only what has not reached this computer yet stays unknown, as it does for the game.

## nyxel_201: build fix

- `VertexFormat.hasPositionElement()` is private: a tessellator draw is kept when its vertex is at least 12 bytes (every game format starts with the position).

## nyxel_202: the shadow renderer takes over the world around the entities

Built frames on the real-terrain path lost everything that is neither terrain nor inside an entity's box, and the atlas stood
still through a hitch. Now:

- **Animated textures** (`HitchShadow.snapAnims`, `animateAtlas`, `settleAtlas`):
  - At each frame, the blocks atlas's animated sprites are recorded (list refreshed every 5 s): frames, place, size, animation
    metadata, and where each stands, with the time of the game's tick.
  - Clocks and compasses are left out, since they are worked out from the world, and so is any sprite whose animation switch
    is off.
  - Before a built frame draws the real terrain, each sprite is run on by its own tick rule for the ticks since then, and the
    frame it reaches is uploaded into the atlas, every mip level. Water, lava, fire, portals and the like move on.
  - When the next real frame comes, the sprites this thread moved on are put back on the game's frame.
- **Block outline and cracks** (`snapWorld`, `drawWorld`):
  - At each frame, the outlined block's box is recorded (only when the game draws an outline, with no GUI hidden, grown by
    0.002 as the game draws it), and so are up to 8 blocks being broken, with their crack sprite.
  - Built frames draw the outline's twelve edges in 40 % black, 2 px wide where the context allows. The cracks go on every face
    of each broken block's box, multiplied in (DST_COLOR, SRC_COLOR) with a polygon offset.
  - This covers the exact-layer path too.
- **Entity ground shadows:** each entity's shadow radius and darkness come from its renderer (halved for babies, none when
  invisible), plus the shadow texture's id. The shadow texture goes on the top of every full block under the entity within
  its radius, at the entity's position now. Its strength is the darkness, less half the height above the block, times the
  light above it, as the game computes it. On the exact-layer path the shadows are already in the layer.
- **Rain and snow:** `HitchlessLayerMixin` also wraps `renderSnowAndRain`. While it rains, it is drawn into each exact layer
  at that layer's moment, and once more into the slot's rain layer, over the terrain depth. Built frames without an exact
  layer draw the rain layer after water, moved with the camera.
- **Not followed during a hitch:** the falling of rain in the rain layer itself, and a player's own block breaking. The game
  is not ticking, so neither moves on.

## nyxel_203: "Frames to add"

- `frame.hitchlessGenFrames` (0-8, default 0 = Fill): the most built frames shown between two real frames. 0 builds one for every refresh the game misses (as before). 1-8 stop after that many, and the last frame stays up until the next real one. Counted on the present thread (`builtSince`, reset when a real frame goes up). The exact layers planned per frame (195) are capped at the same number.

## nyxel_204: rain and snow keep falling; lit particles in built frames

- **Falling rain and snow:** the rain layer (202) is drawn as mesh layer 4. Each vertex shifts its texture lookup down by the
  distance fallen since the frame (rain 8 blocks a second, snow 1, by the camera's biome temperature < 0.15), turned into
  pixels at that vertex's depth (`0.5 · P[1][1] / z`). Rain columns are vertical strips, so the streaks run down inside
  their own columns. The lookup wraps (the layer repeats), and the terrain depth test still hides what falls below ground.
- **Lit particles** (explosions, pick-ups, foot steps and other `renderLitParticles` draws): each tessellator draw in the
  frame's own lit pass is kept in the particle format (`HitchShadow.litBatch`, from `BufferUploaderMixin`). Built frames
  draw them where they were in the world, for the first second of a hitch, since their own life is not known. They are
  reset when a frame has no particle pass.

## nyxel_205: changed blocks, chest lids, chat/action bar/titles, and the hand's bobbing in built frames

- **Blocks the server changes during a hitch** (`PacketTrack.block`, from block and multi-block updates; cleared when the game
  handles them):
  - Their cells are cut out of the terrain copy. HitchTerrain's copied programs pass each fragment's camera-relative
    position on (`nyx_wpos`, inserted after `position` in the vertex shader), and the fragment shader discards fragments inside
    any of up to 32 cells, 0.502 out from the centre. If the source does not match, the programs are left as they were.
  - `HitchWorld.drawBlocks` then draws each new block from its BakedModel quads: general quads, plus face quads where the
    neighbour, pending changes included, is not an opaque cube. It also draws the faces of the six neighbours towards the cell
    when the old block was an opaque cube and the new one is not.
  - Lighting: flat shade per face (up 1, down 0.5, N/S 0.8, E/W 0.6), tint from the block's colour, light from the world next
    to each face, translucent layers blended.
  - The holes are cleared after each built frame, so the terrain self-test never sees them.
- **Chest lids:** `ChestBatch` records every chest of the frame (position, turn, shift, single or double, texture, light,
  lid progress, viewers). Block event 1 (viewer count) packets update the viewers. In built frames the lid runs on by its own
  tick (±0.1 a tick) and is skinned by ChestBatch's own maths (`chestQuads`), only when it moved; the picture's box of that
  chest is left out.
- **Chat, action bar, titles** (`PacketTrack.chat`, `title`, from the chat and title packets):
  - Text is drawn with the game's font texture, glyph widths and colour table (section-sign colours, bold, shadow), at the GUI
    scale worked out from the options, as `GameGui` places it.
  - New chat lines: wrapped to the chat width and drawn at the bottom with the chat background and opacity. The frame's chat
    moves up by their height in the composite (`chatRect`, `chatShift`).
  - The action bar: centred 68 GUI pixels over the bottom, 60 ticks with the fade.
  - Titles and subtitles: ×4 and ×2 at the centre, with their fade-in, stay and fade-out.
  - When a new action bar or title replaces one on screen, the old one is cleared in the composite (the crosshair is kept).
- **Hand and view bobbing:**
  - At the HUD's start the frame is copied once more (`handTex`): the hand is where it differs from the world, the HUD where
    the final frame differs from it.
  - Built frames continue the view bobbing from the walked distance and bob amount. The distance walked carries on at the
    camera's ground speed past the tick. The bob's view translation is added to the whole view, and the hand layer moves by
    the same amount at its distance.

## nyxel_206: banners wave and enchanting books move in built frames; "Frames to add" up to 5000

- **Banners:** `BeBatch.addBanner` records each banner of the frame: position, standing or on a wall, turn, offsets, light,
  pattern texture, world time plus partial tick. In built frames the flag's angle is worked out for the new moment by the
  same formula, and the banner is skinned by BeBatch's own maths (`bannerQuads`, its emit into a plain array). Its box in the
  picture is left out.
- **Enchanting table books:** each table within 32 blocks is recorded: ticks, page angle and the last one, flip, spread, turn.
  In built frames the table's tick runs on: it opens (+0.1 a tick) and turns towards the camera within 3 blocks, and
  otherwise closes and drifts. It is then posed by the book model's own `setAngles`, on a model instance that belongs to this
  thread (so nothing of the game's is touched), and drawn part by part with the book texture: over the table, bobbing,
  turned, tipped 80°. Pages keep the turn they had, since new page flips are random.
- **Frames to add:** a stepped slider from Fill through 1 … 5000. With a count set, built frames go on as long as that many
  last (at least 3 s; Fill keeps its 3 s). The shadow renderer's own limit rose from 3 s to 10 minutes of ticks.

## nyxel_207: frame generation as added frames: up to 8 exact moments per real frame, the hand included

- **Up to 8 layers:** `LAYER_MAX` rose from 3 to 8, so a 240 Hz screen over a game at 30 fps still gets every in-between
  refresh drawn for its exact moment. The count is still capped by "Frames to add".
- **Hand layers** (`HitchlessLayerMixin` wraps `renderItemInHand`; `beginHandLayer` / `endHandLayer`): before the frame's own
  hand pass, the game draws the hand and held item once per layer's moment, at that moment's partial tick, into a
  screen-sized transparent layer with a depth buffer of its own. Swing, bobbing, equip and item animations come out as the
  game draws them then.
  - A built frame with an exact layer composes the HUD (where the frame differs from the after-hand copy) over that moment's
    hand layer, over the built world.
  - Without one, it falls back to 205's hand moved with the bobbing.
- With this, a built frame within the game's current tick is drawn the same way as a real one. The terrain is drawn
  for real from the new camera (HitchTerrain), the moment's entities, block entities, particles, rain and hand come from the
  game's own draw passes at that partial tick, and block outlines, cracks and animated textures come from the shadow
  renderer.
  - Only the HUD and sky are reused from the real frame.
  - The game thread pays the entity, particle, rain and hand passes once per added frame, not the terrain.
  - Memory: each layer is a picture-sized colour and depth pair, allocated when first used.

## nyxel_208: "Frame generation rate": past the refresh rate, up to uncapped

- **`frame.hitchlessGenRate`** (1-11, default 1): 1 = one frame per screen refresh, put up at the pick-up (as before).
  2-10 = that many times the game's frame rate: built frames every `game gap / N` after the real frame went up.
  11 = uncapped: built frames back to back, as fast as the GPU can build them.
- **In the unlocked modes:**
  - Vsync is switched off by the present thread (the player's own setting comes back with mode 1), and real frames go up at
    once instead of waiting for the pick-up. The screen tears: each refresh shows parts of several frames.
  - Exact layers are spaced by the mode's step instead of the refresh (uncapped: the game gap split into `LAYER_MAX + 1`), up
    to `LAYER_MAX`, now 16. A built frame takes the nearest layer within half a step.
  - A counter in the top left (the game's font) shows frames put up per second and the game's own.
- "Frames to add" still caps the count per real frame (Fill: no cap).

## nyxel_209: build fix

- `BlockRenderDispatcher.getModel(BlockState, BlockPos)` is private: the public `getModel(BlockState, WorldView, BlockPos)` is used for changed blocks (it also gives the block its actual state, fence connections and the like).

## nyxel_210 — more of the game hooked into the shadow renderer

- **Projectiles in flight:** arrows, snowballs, eggs, ender pearls and potions spawned by the server
  (`handleAddEntity`) keep flying in built frames. Arrows draw as crossed quads, throwables as billboards,
  and both follow vanilla gravity and drag from the spawn packet's position and velocity.
- **Server particles:** particle packets (`handleParticle`) that arrive during a hitch are created by the
  game's own `ParticleFactory`, ticked by `Particle.tick()` and drawn by `Particle.render` into Nyxel's own
  buffer. Crits, hearts and explosions from a hit show up even while the game thread is stalled.
- **Clouds:** `renderClouds` is wrapped into its own layer, with sky-only colour kept separately. Built
  frames drift the clouds at the vanilla speed (0.03 blocks a tick) over a sky that has no cloud baked in.
- **Beacon beams:** `BeaconRenderer.render` draws are kept relative to the camera
  (new `ShadowBeaconMixin` plus a BufferUploader hook). Built frames scroll the beam texture at 0.2 a tick
  and turn the inner beam 0.0375 rad a tick.
- Not built against Minecraft here; only a syntax check was run.

## nyxel_211 — HUD, spawns, end portals and setAngles mobs in the shadow renderer

- **Health, food and XP:** `handlePlayerHealth` and `handlePlayerXp` are tracked on the netty thread. When a value
  differs from the shown frame, built frames redraw the hearts, food and XP bar from `icons.png` using vanilla's
  layout. This covers poison, wither and hunger, hardcore, and absorption as of the frame. Vanilla's blink and
  low-health shake are not copied. A changed level number has its old digits cleared (composite `erase3`).
- **Sidebar:** objective, score, display and team packets are queued. At each frame capture the sidebar is kept
  (objective, title, scores, owners' team prefix and suffix). On a built frame the queued changes are replayed onto
  it. If the lines differ, the old and new sidebar area is cleared (`erase2`) and redrawn with vanilla's layout,
  backgrounds and colours. Switching to an objective the frame never kept is left to the next real frame.
- **Spawned mobs and players:** `handleAddMob` and `handleAddPlayer` are tracked. A spawned mob or player is drawn
  with a kept capture of the same kind (entity class, adult or baby), at the position, yaw and head yaw the server
  sent and later moves. A spawned player gets the default skin for its UUID when that texture has a LEGION layer.
- **Dropped items:** items spawned via `AddEntity` type 2 have their stack read from entity data (index 10). They fly
  with item gravity and drag, then drop. They are drawn with the item's own baked model: ground transform, spin and
  bob, tints, item lighting.
- **Handled spawns:** spawns the game has already handled stay drawn until a frame taken after that is shown. This
  also applies to 210's projectiles.
- **End portals:** `EndPortalBatch` publishes each frame's portals. Built frames rebuild all 16 layers with the same
  closed-form texgen, using the camera and game time of the built frame's moment.
- **Model twins:** models posed by their own `setAngles` (kinds 4, 5 and part trees: blazes, spiders, endermen,
  wolves, horses and so on) get a second instance of their class on the game thread. The shadow renderer poses
  that twin on its own thread, so these mobs keep animating even when the game is inside its entity pass. The
  memo is bypassed on the twin thread.
- Not built against Minecraft here; only a syntax check was run.

## nyxel_212 — unlocked generation: in-between frames are the real frame, warped

- Reported on 209: at 10x the whole picture flickered, and the counter showed about 409 fps with the game at 400.
- **Cause, flicker:** in the unlocked modes every added frame was a full shadow re-render: terrain, entities,
  particles, HUD edits. That rendering is close to the game's own but not identical. Real and added frames
  alternated hundreds of times a second without vsync, so the differences showed up as flicker everywhere.
- **Cause, few added frames:** a full re-render costs about as much as a game frame. At 400 fps (2.5 ms per frame)
  the next real frame usually arrived before an added one was finished. The extra GPU work also slowed the game.
- **Fix:** in modes 2 to 11, a frame between two real ones is the real frame itself. It is turned by the mouse motion
  since the game read it (the late warp), or shown as it is when the mouse hasn't moved. That costs one full-screen
  pass, so added frames fit between the game's own and look exactly like them.
- **Hitches:** only a real hitch (the frame older than 3 of the game's gaps and at least 8 ms) gets the full
  shadow renderer, as before. Refresh mode (1) is unchanged.
- Not built against Minecraft here; only a syntax check was run.

## nyxel_213 — more frames in the uncapped mode

- Reported: uncapped generation gave about 1500 fps with the game at 1000.
- **Cause:** every added frame waited on the CPU for the GPU to finish it before the next could start (a fence per
  frame). Every real frame also waited for its copy before the previous slot went back to the game. So the present
  thread spent most of its time idle and the GPU had at most one frame in flight.
- **Fix, added frames:** they keep two frames in flight. The wait is for the frame before the last, which has
  normally finished by then.
- **Fix, real frames:** they no longer wait. The previous slot is handed back to the game once its own fence has
  passed. That fence is polled each turn of the loop, with a forced wait only after 50 ms.
- Not built against Minecraft here; only a syntax check was run.

## nyxel_214 — toward 10k frames a second

- **New frames are picked up without waiting:** in the unlocked modes a new game frame whose copy the GPU hasn't
  finished is no longer waited for (that wait used to be a spin, up to 100 ms). Added frames keep being built from the
  frame on screen. The new one takes over on the first turn of the loop where its copy is done, and a newer frame
  replaces one still waiting. With no frame to build, the loop looks again after 20 µs, not 1 ms.
- **The fps counter is cheaper:** its text is built and uploaded into a buffer of its own only when its numbers
  change (once a second). Every other frame is a single draw. Before, the text was built and uploaded on every frame.
- With 212 (in-between frames are the real frame, warped by the newest mouse) and 213 (two frames in flight, slots
  handed back by fence), every frame on screen is in effect a generated one. The game's frames are only its sources.
  Nothing gets later: each frame is turned by the mouse as it is when that frame is made.
- Not built against Minecraft here; only a syntax check was run.

## nyxel_215 — added frames no longer swim

- Reported: at 2–3k generated fps the picture "looks like I'm on drugs" (swimming, not tearing).
- **Likely cause:** every added frame turns the last real frame by the raw mouse counts since the game read the mouse,
  at the gain the sensitivity formula gives (f³ · 8 · 0.15 degrees a count). If the game's own camera turns by a
  slightly different amount per count, each added frame is turned a little too far (or not far enough). The next
  real frame then puts it back, hundreds of times a second, which reads as the whole picture wobbling.
- **Fix:** the gain is measured from the game's own frames: the yaw and pitch each frame was drawn with against the
  raw counts read for it, by least squares over recent frames. Teleports and server turns are rejected as samples.
- **Use:** the measured gain drives both the warp and the decision whether to warp at all.
- **Log line:** every 10 s, "camera turn per mouse count measured at X (yaw) and Y (pitch) of the sensitivity's;
  frames differ from it by Z degrees on average". X and Y are 1.000 when the formula was right; Z is the leftover
  mismatch per real frame.
- The ApexOptions label "Fill (no limit)" is in this build too.
- Not built against Minecraft here; only a syntax check was run.

## nyxel_216 — the game keeps its frame rate; a game frame rate cap for the generator

- **Main cause of the real-fps drop:** in the unlocked modes `planLayers` had the game draw up to 16 exact layers
  per real frame (entities, lit particles, particles, rain, hand), one for each of uncapped's planned steps. Since
  212 the frames between real ones are the real frame turned, so no layer was ever shown, and a hitch's frames come
  after the layers' moments. The layers are no longer planned in modes 2 to 11; refresh mode keeps them.
- **Governor (uncapped):** every 8 s the generator stands aside for 250 ms and the game's frame time is measured on
  its own. Between those windows, the minimum time between generated frames grows by 25 % whenever the game is more
  than 7 % slower than alone, and shrinks by 5 % while it keeps up (20 µs to 4 ms). Hitch frames are never held
  back. The log shows "the game alone N fps, with the generator M fps; a generated frame at most every X us" every
  10 s.
- **New setting, "Game frame rate"** (unlocked modes only; Unlimited by default, or 60 to 1000 fps): caps the game's
  own frames on the game thread, at the end of its frame (park, then spin for the last 0.2 ms). With a cap the
  generator gets everything the game doesn't use. The world updates at the capped rate; every frame shown is
  turned with the newest mouse.
- Not built against Minecraft here; only a syntax check was run.

## nyxel_217 — frames between real ones move, not only turn

- In the unlocked modes a frame between two real ones is now the real frame moved for its own moment, on the
  existing mesh path (the picture's depth):
  - the camera's turn (raw mouse, measured gain from 215) and its travel (the tick-interpolated camera);
  - the view bobbing;
  - mobs and players moved along their motion.
- Timing: content time = frame start + (moment − shown time), the same spacing as the real frames, so there is no
  step back when the next real frame comes.
- **Kept cheap:** no terrain redraw and no shadow renderer (`lightGen` skips HitchTerrain and the HUD edits). The
  grid is 4 px apart instead of 2, and only the picture layer is drawn: a few ms of motion opens no gap the turned
  world under it doesn't fill.
- **Fallback:** the late warp from 212 where the frame has no usable depth, or a GUI is open.
- What still changes only at the game's own rate: limb swings, animated textures, particles' own animation, HUD
  text.
- Not built against Minecraft here; only a syntax check was run.

## nyxel_218 — feel: the compositor stands aside in the unlocked modes

- **The problem:** on KDE X11 a composited window's every frame waits for KWin's next repaint (one refresh, 4–17 ms)
  before it reaches the screen. That alone is more latency than everything Nyxel's generator adds or saves.
- **Fix:** in generation modes 2 to 11 the window sets `_NET_WM_BYPASS_COMPOSITOR = 1`, on a second X11 connection of
  the present thread. KWin suspends compositing while the window is up; that's its default for games, the setting
  "allow applications to block compositing". Generated frames then go from the swap straight to the screen.
- Back at Refresh rate it's set to 0 again.
- Log: "the window asks the compositor to stand aside".
- With 212–217 the camera then reaches the screen less than a millisecond after the mouse moved: each frame is turned
  by the mouse as of its own building, and two frames are in flight at most.
- Not built against Minecraft here; only a syntax check was run.

## nyxel_219 — generated frames line up with the game's own (218 removed)

- 218's compositor bypass is taken out again, at the user's request.
- **The game's camera runs behind the raw mouse.** The game reads its mouse from SDL's queued events, which lag the
  raw XInput2 stream. A frame's camera matches the raw total some time before the game read it, not at the read.
  Every frame on screen (real and generated) used to be turned from the raw total at the read, so each new real
  frame moved the picture by however far the mouse had travelled in that lag, and the world slid against the mouse.
- **Fix:**
  - RawMouse now keeps a history of its running totals (8192 events with times).
  - The lag (0–12 ms in 0.5 ms steps) is found from the game's own frames: the one whose raw motion best explains the
    turns the game drew, as errors kept over recent frames.
  - Every frame is turned from the raw total at (read − lag), with the gain fitted at that lag.
- **Real frames in modes 2 to 11** go up through the same moved-picture path as the generated ones, with the content
  time of their own start and the same unclamped turn from the same starting point. So a real frame never moves the
  picture against the generated frames before it.
- Log: "… the game's camera X ms behind the raw mouse; frames differ from it by Z degrees on average".
- Not built against Minecraft here; only a syntax check was run.

## nyxel_220 — generated frames reprojected per pixel (sharp)

- Reported on 218: still lag, and a "blurry mess". The lag is what 219 addresses (the game's camera behind the raw
  mouse). The blur came from 217's cheap mesh: a grid 4 px apart whose triangles stretched across every depth edge,
  with only the turned picture under the gaps, so edges smeared and doubled on every generated frame.
- **New pass for frames between real ones (and the real ones in the unlocked modes, from 219):** a full-screen
  per-pixel backward reprojection. Each pixel of the new view solves, by 5 fixed-point steps, which pixel of the
  picture lands on it, using the picture's own depth and the same matrices as the moved picture (old inverse
  view-projection, new view-projection, camera travel). It then takes that texel as it is: nearest, unfiltered.
- **Edges:** where the solve doesn't land (an edge the camera moved past), the farthest of five candidates along the
  residual is taken, i.e. what was behind.
- Exact for everything standing still; no grid, no stretched triangles, one pass, no underlay.
- Entities move with the camera only inside those 1–2 ms; their own motion comes with the next real frame.
- Not built against Minecraft here; only a syntax check was run.

## nyxel_221 — mobs and players move at the generated rate too

- The per-pixel generator (220) moves entity pixels for each frame's own moment, as the mesh did in hitches: along
  each entity's interpolated path, and turned about its vertical axis by its body turn (head turn above the neck;
  name tags not turned).
- **Moving entities:** each one gets a rectangle of the new view (its box moved, padded 0.35 for the turn), worked out
  on the CPU. Inside it the pixel solves once more for that entity, and the nearest landing wins.
- **The world under them:** world pixels that were an entity's are not taken where it stood. Where nothing lands (the
  ground an entity left, an edge the camera passed), the farthest non-entity candidate is used.
- Limb swings and other animation inside a model still come with the game's frames.
- Not built against Minecraft here; only a syntax check was run.

## nyxel_222 — real frames as the game drew them; added frames move from the frame's own moment

- Reported: "ever since real frames go through the generator it's been looking like someone's on drugs".
- **219's real-frame path is removed.** Real frames go up as the game drew them again (late warp for the mouse as
  before).
- **Cause of the shaking:** a generated frame moved the camera to where the ticks interpolate it now, measured
  against the frame's own render camera (`s.camX`). The game draws its camera a little away from that interpolation
  (eye and sneak smoothing, Nyxel's own super smoothing, other mods), so that offset went into every added frame. Each
  real frame then jumped back by it. Entities had the same flaw against their render positions; with Zeroping drawing
  other players and mobs ahead of their ticks, every added frame pulled them back to their tick position.
- **Fix for added frames (`lightGen`):** the same formulas are evaluated at the frame's own moment (`s.tf`) and taken
  off. Only the motion since the frame remains, for the camera (position) and for every entity (position, body and
  head turn).
- Hitch frames (shadow renderer, real terrain) are unchanged.
- Not built against Minecraft here; only a syntax check was run.

## nyxel_223 — short gaps get the moved picture, the shadow renderer only fills real hitches

- Reported: since the shadow renderer took on block changes, chests, the HUD and so on (205 on), the game looks
  glitchy and the fps dropped a lot.
- **Cause:** since 190 every refresh the game missed (Refresh rate mode) was a full shadow render: terrain drawn
  again, entities, changed blocks, chests, banners, the HUD rebuilt. Each added piece made those frames differ a
  little more from the game's own picture, and they alternated with real frames: glitches. Their GPU and CPU time
  (4 cores shared with the game) also came out of the game's frame rate.
- **Fix:** in every mode, Refresh rate included, a frame the game is only a little late with (under 3 of its usual
  gaps and 33 ms in Refresh rate, 8 ms in the unlocked modes) is the real frame moved per pixel (220–222). That's the
  same picture the game drew, turned and moved for its moment, with mobs and players moved: one cheap pass.
- The shadow renderer, with everything it carries, only fills a real hitch.
- The enchanting-table scan of the block entity list (hundreds of entries on a server) runs 4 times a second, not
  every frame.
- Not built against Minecraft here; only a syntax check was run.

## nyxel_224 — back to 207

- Reported: 207 (exact layers up to 8 per real frame) was the last build that looked and ran well; everything after
  went downhill.
- The source is 207's again, unchanged; only this documentation keeps the history of 208–223.
- 208–223's work (unlocked generation modes, the counter, the per-pixel generator, spawns, HUD and sidebar from
  packets, beacons, clouds, portals, model twins, the governor and so on) is kept aside in `nyxel_223_tree` and goes
  back in one step at a time, each tested on its own.
- Not built against Minecraft here.
- 224b: 207's two calls to the private `BlockRenderDispatcher.getModel(BlockState, BlockPos)` use the public
  `getModel(BlockState, WorldView, BlockPos)` (the same fix 209 made), so it compiles.

## nyxel_225 — plan step 2: no frame of the game is dropped (6 slots)

- Base: 224 (207's code). One change only.
- The ring of frame slots goes from 4 to 6. One slot is on the screen (kept for built frames), one waits to be shown,
  one may still be read by the present thread or its optical flow. With 4 slots the game sometimes found none free
  and its finished frame was dropped: the log's "N not handed over (no free slot)" (65 in the last log). Those
  dropped frames were the "few frames skipped".
- Cost: two more slots' textures in VRAM (the picture, world copy and depth at the overscan size; layers only when
  used). Nothing per frame.
- Check: the Hitchless 10-second line "… N not handed over (no free slot)" should read 0.

## nyxel_226 — the built-frame check (how far a built frame is from the real one)

- Base: 225. One addition, the measurement that the snapshot renderer is debugged with.
- **How it works:** every 3 s, when a real frame B arrives, the frame before it (A) is used to build the frame a
  hitch would show for B's moment (B's raw mouse, B's time). It goes through exactly the built-frame path (same
  layers, same shadow renderer), into a texture instead of the window (`checkOn`, `checkFbo`).
- **The comparison:** it is compared with B itself at 128 × 72 points: a point differs slightly above 6 % in any
  colour channel, strongly above 25 %. A itself, unbuilt, is compared with B too: that's what showing no built frame
  would look like.
- **Log line:** "Hitchless check (X ms apart): a built frame … differs from it at Y % of points (Z % strongly, average
  difference W %); the old frame unbuilt differs at V %. Running: …". Perfect built frames: Y and Z near 0. Built
  frames that help at all: Y well below V.
- Cost: one built frame and two small comparisons every 3 s on the present thread.
- Atlas animation is put back right after (`settleAtlas`).

## nyxel_227 — the voxel renderer's first piece: full blocks ray-marched and checked against the game

- Base: 226. Nothing of it is shown yet; it only measures.
- **`VoxelWorld`** (new, worker thread "Nyxel-Voxel", lowest priority) builds the world near the camera as a block
  grid: 64³ blocks around the terrain camera, rebuilt about once a second or after 8 blocks of movement.
  - Per cell: a material (which full block), its light (block and sky, as flat lighting reads the neighbour), whether
    it's opaque, and its tint.
  - A material is the block's own baked model: per face, up to two quads (the base and an overlay, like grass sides),
    each with its texture mapping solved from three corners, its baked shade, and whether it's tinted or cut out.
  - Only full cubes with a model and not on the translucent layer go in.
- **The present thread uploads it** as 3D textures (R32UI cells, RGBA8 tints) plus a 2D RGBA32F material table.
- **A full-screen pass ray-marches the grid** from the real frame's own terrain camera (DDA, cell by cell, up to 192
  steps). On the first full block it takes:
  - the face's texture from the game's atlas, with the grass overlay mixed on;
  - the baked shade and the tint;
  - the light of the cell in front through the game's lightmap;
  - linear fog from the frame's fog values.
  - Cut-out holes (glass, leaves with gaps) are passed through, and faces between two of the same non-opaque block
    are skipped, as the game culls them.
- **Every 3 s (with the 226 check), voxel depth and colour are compared with the real frame at 128 × 72 points.**
  Log: "Voxel check: the grid covers X % of the picture (N kinds of blocks); there Y % is the same surface as the
  game's, Z % has something nearer in the game (not in the grid yet: plants, slabs, water, entities), W % is wrong;
  of the same surfaces V % have the same colour. Running: …".
- Cost: the worker thread's rebuild (64³ cells read from the world, about once a second), one grid upload per
  rebuild, and two full-screen passes plus a comparison every 3 s. Nothing per frame on the game or present thread
  apart from checking whether a rebuild is due.
- Type-checked against the real 1.8.9 game classes (the kit with `mcsrc`); not run here.

## nyxel_228 — idea 1: the still-view renderer (FrameHold) under Hitchless

One change. FrameHold (while the view is bit-for-bit still, the sky, low clouds and the three opaque terrain layers are not
drawn: their colour and depth are put back from a copy with one blit, everything else is drawn on top as usual) has been
switching itself off for the whole session whenever Hitchless had the window: with overscan the world pass draws into
Overscan's larger target, and FrameHold expected the game's own target ("Frame hold switched off: the world is not drawn
into the game's own render target"). Now:
- FrameHold holds whichever target the world pass draws into (Overscan's while it is active, else the game's), with that
  target's size and the game's own depth format (depth-stencil attachment when the format has stencil).
- Hitchless's terrain capture for the shadow renderer accepts a held frame (no terrain pass ran, but the view is the one the
  terrain was last drawn with, so that draw's camera and matrices are this frame's); before, held frames would have had no
  terrain for the built frames.
- The 10 s log line now gives the share: "frame hold: X % of the last N frames reused the terrain (…) [Hitchless overscan
  target]".
Latency: none (same frame, the copy is put back before entities are drawn). A copy lives at most one tick (light map and
animated textures change per tick), so standing still at ~200 fps about 9 of 10 frames skip the terrain.

## nyxel_229 — idea 3: BEAM, the voxel world ray-marched for every built frame

Built on 228. The built frames' terrain no longer has to come from drawing the chunk meshes on the present thread: one
full-screen pass ray-marches a voxel copy of the whole loaded world from that moment's camera.
- VoxelWorld (rewritten): a window of 48 x 16 x 48 sections around the camera (768 blocks across, all 256 high). Each section
  that holds anything other than sky-lit air is a 16^3 brick in one 512 x 256 x 256 R32UI texture (8192 slots, 128 MB); an
  index texture says which brick each section is. Cells: material, block + sky light, opaque-cube bit. the terrain engine reports every
  section it rebuilds or removes (HitchlessTerrainTap.section, from RenderSectionManager), so the copy follows block changes,
  light changes and chunk loads like the meshes do; the window moves when the camera is 6 sections off its centre and reads
  the newly covered loaded columns. Worker thread, nearest sections first, 48 a round. Freed bricks are only reused once the
  GPU has an index without them.
- Materials from the game's baked models (resolved state, weighted variants): full cubes; boxes from the model's extent
  (slabs, carpets, snow, fences, stairs as their box); cross plants as their two diagonal planes; water and lava at their
  height. Up to two texture layers per face with their exact UV mapping and baked shade, cutout and mipmap flags, tint kind
  (grass / foliage per column from BiomeColors, water per column, or a constant).
- FS_BEAM: whole empty sections in one step, then cell by cell; smooth lighting + ambient occlusion on full cubes as the
  game's (four cells per corner in front of the face), flat light elsewhere; texture LOD from the pixel footprint; linear
  fog; depth written. Opaque pass before the entities, translucent pass (water, ice, stained glass) after them, depth-tested.
  Misses keep the turned old picture (sky, clouds, beyond the window). Checked with glslangValidator; DDA ported to Python
  and checked against brute-force ray sampling.
- Used for built frames when the check (every 3 s, 128 x 72 points against the real frame) averages >= 97 % same surface and
  >= 85 % same colour, else the meshes as before. Log: "Beam check: …" with both, coverage, bricks, blocks, sections left to
  read, and the terrain cost per built frame for beam and meshes. F7 cycles automatic / always on / off (shown above the
  hotbar).
- Not per scanline: X11 + Zink give no access to the scanout position or the front buffer, so a band-by-band camera would
  only show as skew. Each present traces the whole picture with the newest camera.

## nyxel_230 — fixes from the 229 log

- Voxel worker: Nyxel-Voxel ran at 70–98 % of a core the whole session, reading all 36,864 sections of its window ("36302
  sections still to read"): the client answers "loaded" for every chunk. Now only chunks that are really loaded (not the
  empty stand-in), only within the render distance + 1, and empty sections above the chunk's highest filled one are skipped
  without reading (sky-lit air).
- The beam no longer waits for the mesh terrain's self-test: in that log the mesh terrain failed ("no recorded shader
  sources for program 6/9", "could not be checked (nothing was drawn)"), so built frames had no real terrain at all and the
  beam could not be used either ("beam - ms, meshes - ms"). Built frames take the beam whenever its own check matches; the
  meshes stay behind their test.
- Beam check: the colour picture now includes the translucent pass (water, ice, stained glass) as the game's has it.
- Gate with hysteresis: on at >= 96 % same surface and >= 90 % same colour (256 sections or fewer left to read), off only
  below 94 % / 86 % (229 switched on and off again 3 s later around one line).
- Log: the brick texture size says 128 MB, not 131072 MB.
Seen working in the 229 log: frame hold 20–63 % of frames in pregame lobbies, 0 frames lost for want of a slot.

## nyxel_231 — the mesh terrain for built frames works again ("no recorded shader sources")

The present thread draws the real chunk meshes with copies of the terrain engine'ss terrain programs, compiled from the shader sources
recorded when the terrain engine compiled them. In the 229 log programs 6 and 9 had none, the self-test drew nothing 20 times and the
mesh terrain was off for the session. Four causes, all fixed:
- HitchlessTerrainTap.attach removed a shader from the record once it was attached to one program: the terrain programs made
  ahead at loading share compiled shaders, so every program after the first using one had nothing. Now kept.
- GlProgram.Builder.attachShader(GlShader) (the non-deferred path) never recorded the attachment. Now it does.
- A program id the game hands out again (after a delete, e.g. a resource reload) kept the old program's shaders on top of
  the new ones; now forgotten on create (programCreated), and HitchTerrain drops its copies when that happens (programEpoch).
- HitchTerrain cached "no sources" as a broken program forever: one look too early and it never came back. Now asked again.
Self-test: no longer off for the session after 20 tries or one mismatching moment; after that it is tried every 30 s.

## nyxel_232 — racing the beam (front-buffer bands), first try

From the 231 log: mesh terrain for built frames works again ("matches the game … on"), Nyxel-Voxel is down to short bursts,
and the beam switched on with 0.23 ms terrain per built frame against 1–3 ms for the meshes.

New: BeamRace. On X11 with no compositor the window is what is scanned out, so the present thread can draw straight into it.
- Self-test once in the world: a 16 x 16 square in the window's top-left corner cleared to magenta, then cyan, in the front
  buffer (glNamedFramebufferDrawBuffer(0, GL_FRONT), glFlush), each read back through X11 (own connection, XGetImage, only
  after checking the window is viewable and the point is on the screen, since a failed request would end the program through
  Xlib's default handler). Both seen: on. Log: "Beam racing: drawing into the front buffer reaches / does not reach the
  window (the window showed #RRGGBB)".
- Racing: each refresh drawn as N bands, no swap. Band k is a complete draw() (the built-frame path: terrain from the beam or
  meshes, entity layers, hand, HUD) into an off-screen target for the moment the monitor scans its middle line, with the mouse
  read right then, and its rows blitted into the front buffer just before the beam gets there. The beam's position: the
  kernel's vblank time (Vblank) + the period, the picture taking 96 % of it. The lead is the slowest band of the last refresh
  + 25 % + 0.3 ms; N = 70 % of the period / lead, 1–16. Every 10 s: "Beam racing: R refreshes, N bands each (fresh slices a
  second), % of bands late, lead, slowest band".
- Used for in-world first-person frames once the self-test passed; menus, inventories, third person and everything else swap
  as before. F8 cycles automatic / always on (even if the test failed, to look) / off.
- HitchWorld.drawHud and draw()'s final composite go to Hitchless.raceTarget (0 = the window as before).
Also: a beam check that sees under 5 % terrain (looking at the sky) no longer counts: 231 counted one as 100 % wrong and the
beam switched off.

## nyxel_233 — beam racing: when front-buffer drawing arrives, and immediate presentation

The 232 self-test said "does not reach the window (the window showed #FF00FF)": the magenta square did reach the window, the
cyan one had not 3 ms later. Zink turns a front-buffer flush into a present, and in mailbox mode that present waits for the
next refresh (up to 13 ms at 75 Hz): racing cannot work that way.
- Self-test v2: after each colour the window is polled every 0.5 ms for up to 40 ms and the delay logged ("magenta after X ms,
  cyan after Y ms"). Both under 2.5 ms: racing on.
- Both seen but later, in mailbox mode: config/nyxel-race.properties gets present=immediate, and Overdrive starts the next
  session in immediate presentation (MESA_VK_WSI_PRESENT_MODE=immediate, before the GL context; -Dnyxel.present still wins).
  There a flush goes up at once, wherever the beam is: the bands race. If immediate does not help either, the file goes back to
  mailbox for the start after.
Cost of immediate: Mesa's X11 swap chain presents on the calling thread, ~0.8 ms per present (measured in nyxel_147); the
band count follows the measured band time, so it fits.

## nyxel_234 — immediate presentation from the first start

No restart for beam racing: Overdrive starts Zink in immediate presentation by default, so the 233 self-test can find
front-buffer drawing reaching the window at once and racing goes on in the first session. Mailbox only if a self-test found
immediate does not help on that machine (config/nyxel-race.properties present=mailbox, for the start after). -Dnyxel.present
still wins. Frames that do not race (menus, inventories, third person) are swapped at Hitchless's pick-up time just before
the refresh, as before.

## nyxel_235 — two-tier racing bands (A1) + beam terrain in the game's own frames (B4)

**A1 — two-tier racing.** Each refresh is now split into two kinds of band:
- *Full bands* are a complete `draw()` for their moment (as in 232–234). They get at most 35 % of the refresh.
- *Re-aimed bands* fill the rest of 80 % of the refresh. Each one is a single full-screen pass (`reaim()`, late shader mode 6) that turns the last full band's world picture from its view (`aimYaw`/`aimPitch`) to the newest raw mouse. It puts the HUD and hand over it as the full band had them.
  - The turn is exact.
  - Movement and entities are as fresh as the last full band.
- Band count = full bands + however many re-aimed ones fit at their measured cost, capped at 256. Full bands are spread evenly among them.
- Each kind keeps its own lead: the slowest band of the refresh × 1.25 plus a margin. A lead goes up at once and comes down slowly.
- The log line `Beam racing:` now reports bands per refresh, how many were full, fresh slices a second, the share of late bands, and both leads.
- Limit: every band is still one flush/present through Zink (about 0.8 ms each by the nyxel_147 note). The real slices-per-second figure is in that log line.

**B4 — beam in the game's frames.** `BeamGame.layer()` sits in front of `drawChunkLayer` in WorldRendererMixin.
- When the beam check passes (or F7 is set to on), the SOLID pass draws the beam instead of the chunk meshes. The CUTOUT layers are then skipped. TRANSLUCENT always comes from the meshes.
- The beam pass runs on the game's context with its own program and VAO, on texture units 8–15 with DSA, and puts the game's GL state back afterwards.
- It waits on the GPU for the fence the present thread publishes after every voxel upload (`BeamGpu`).
- The index texture is now double-buffered, so the game never reads one that is being written.
- Once a second the game draws one frame from its meshes. Only those frames (`Slot.realTerrain`) are used for the beam check (every 3 s), so the check never compares the beam with itself.

Type-checked (javac on Hitchless, BeamGame, FrameHold; the WorldRendererMixin errors are only missing mixin libraries in the check kit) and GLSL-validated (FS, FS_BEAM). Not run.

## nyxel_236 — B5: the replay engine draws the kept entities of the game's own frames

- **Why:** every frame the present thread shows on the real-terrain path already has its kept players and mobs posed and drawn by the shadow renderer (same LEGION records, same bone maths, same texture arrays). So the game thread posing and queueing them as well was the same work done twice, on the thread that limits the real frame rate.
- **Game thread (`ReplayGame.skip`, from `Tableau.beginPlayer` / `beginMob`):**
  - An entity is not posed or queued when all of these hold:
    - it is kept and posed again each frame, and its look is unchanged since the capture;
    - for mobs, its model is posed by pure maths (humanoid, quadruped or chicken);
    - it is within 48 blocks;
    - the present thread drew it from the shadow in its last rebuild.
  - The game still draws its name tag.
  - The light the entity would have been drawn with is kept on its record, so the shadow uses this frame's light, not the capture's.
  - Once a second the game draws a whole frame itself, so its own records and checks stay current.
- **Present thread:**
  - A slot whose frame left entities out (`Slot.entSkipped`) is always rebuilt (`draw(s, false)`), never shown as the plain picture.
  - After each shadow pass the ids it drew go back to the game (`ReplayGame.publish`). An entity it could not draw drops out of the set and the game draws it again from the next frame.
  - If such a slot cannot be rebuilt, the set is cleared at once (`ReplayGame.cannot`).
  - The built-frame check and the mesh self-test skip those frames.
- **Log:** `Replay engine: N entity draws left to the present thread in X of Y frames`, every 10 s.
- **Limits:**
  - At most one frame may miss an entity when the shadow fails for it.
  - Entities with cosmetic geometry of their own (`extras`), mobs posed by `setAngles`, and anything not kept stay with the game.

Type-checked only (javac on Hitchless, ReplayGame and Tableau; the only errors are the known fastutil false positives in the check kit). Not run.

## nyxel_237 — D1 + C2 + C1 + C3: bands cut to their rows, flips measured, scan-out drawing, the GPU chaser

**D1, bands cut to their own rows.** Every racing band is now a complete frame for its moment, but scissored to its rows:
- in the world picture (shifted by the overscan margin), covering the background, terrain/beam, entities, layers, water and rain;
- in the final composite and in the HUD pass.

A band costs about 1/N of a frame on the GPU (its draw calls are still issued). Every band is full, so the re-aimed tier of 235 is gone from the CPU path. The number of bands per refresh follows from the measured cost: 80 % of the refresh divided by the lead.

**C2, flips measured against the front buffer.** When both the front buffer (self-test passed) and immediate presentation are there, racing uses the front buffer for 2 s and a flip per band (the whole band target blitted to the back buffer, then a swap) for 2 s. It keeps the one whose cost to put up a band is lower, and logs both: `Beam racing (C2): putting up one band costs X ms through the front buffer and Y ms as a flip`. With only immediate presentation, racing now runs on flips alone (automatic mode no longer needs the front-buffer test).

**C1, scan-out drawing (`ScanOut`).** Nyxel's own Vulkan device on the same GPU (device and driver UUIDs matched against OpenGL's):
- A child X window covers the game window and gets its own swap chain (B8G8R8A8, immediate). RADV_DEBUG gets `nodcc,nodisplaydcc` for this instance only, so its images carry no compression the display would need re-done.
- One present puts a frame up. Through the X11 Present extension (its own event queue on Nyxel's connection), CompleteNotify must report a **flip**. Then that image is what the monitor scans out.
- Each band goes straight into it: GL reads the band's rows into a buffer shared with OpenGL (GL_EXT_memory_object_fd), and Vulkan copies them into the image (one region per row, flipped to top-down) on the compute queue. There is no swap and no Zink present per band.
- Every 250 ms a fresh image is put up the same way. If the X server reports a copy (another window over it, not covering the screen), scan-out stops for 5 s.
- A window size change, or any failure, turns it off for the session with one log line, and racing goes on with C2 or the front buffer.

**C3, the GPU chaser.** A compute shader (SPIR-V built in, `chase.comp`) on the compute queue writes the bands itself:
- All bands of a refresh (about 7 rows each: 147 at 1024 rows, about 11,000 fresh slices a second at 75 Hz) are submitted at the refresh's start, one submission each, so each band's writes leave the GPU caches when it ends.
- Each band first waits on the GPU with one invocation (the shader's device clock, calibrated against System.nanoTime by probes 2 s apart, again every 30 s) until its deadline minus the GPU lead. The lead comes from the measured finish times.
- It then turns the newest full picture to the newest mouse (the same maths as the late warp's mode 6, eased at the edges). Pixels where the finished frame differs from the world picture (HUD, hand) stay where they are.
- Meanwhile the present thread draws up to 8 full pictures spread over the refresh (unscissored), copies the world picture and the finished frame into one of three slots, and publishes them with their turn. Every 0.1 ms it updates the turn to the mouse (seqlock in a host-visible buffer the shader reads).
- C3 needs shaderDeviceClock, 64-bit integers, format-less image stores and a window image the compute queue can write. Without those, C1's copies are used.

**Logs:**
- `Scan-out (C1): the X server flips the display ...` or `Scan-out (C1/C3): not available: <reason>`
- `Scan-out: the GPU's shader clock runs at N MHz; the GPU chaser (C3) is on`
- `Beam racing: bands go up through the <way>`
- every 10 s: bands per refresh, fresh slices a second, full pictures per refresh, lead, the cost of putting a band up
- `Beam racing (C3): ... % started late on the GPU, GPU lead ...`

Type-checked (javac: ScanOut, Native, Hitchless, ReplayGame, BeamGame) and validated (glslang + spirv-val for the chaser, glslang for the late-warp shader). Vulkan struct offsets and constants were generated from vulkan_core.h with a C compiler. Not run.

## nyxel_238 — racing actually starts (fixes from the 237 log)

The 237 log had no `Scan-out`, `Beam racing: bands go up` or `Replay engine` lines. Three reasons:

- **Vblank was never started.** The kernel's vblank times (`Vblank`) were started only by the refresh lock (`Pacer.refreshLock`). With the frame rate not limited, `Vblank.ready()` stayed false, so `raceUsable()` was false and no racing band, scan-out check or chaser ran in 232–237. The present thread now starts Vblank itself (the refresh lock's rate, else the desktop display mode's) and samples it each frame (`vblankKeep`). Log: `Beam racing: reading the screen's vblank times (N Hz)`, then the usual `Refresh lock: frames follow the screen's vblank ...` line from Vblank itself.
- **The present mode flipped every start.** config/nyxel-race.properties held `present=mailbox`, written in 233 when the front-buffer test failed with immediate. With mailbox the test then wrote `immediate`, and so on. The log showed `MESA_VK_WSI_PRESENT_MODE=mailbox` and the front buffer "only with the next refresh". Presentation is now always immediate (racing by flips and scan-out need it; `-Dnyxel.present` still wins), and the test no longer writes mailbox.
  - Cost: with immediate, each swap of the present thread waits about 0.8 ms for the X server (the 147 measurement), on the present thread, not the game's.
- **B5 never began.** 236 let the game leave out only entities the present thread had drawn in a rebuild, but a frame was rebuilt only when entities had been left out. Now:
  - the present thread says for every new frame whether it can rebuild it (`ReplayGame.rebuildable`);
  - the game leaves out kept entities it gathered for the shadow renderer in the frame before (`ReplayGame.gathered`), except those the present thread reported it could not draw (`notDrawn`, from each rebuild).

`Apex.BUILD` is now `2026-11-21-238`, so the log's `Nyxel build` line says which build runs (it had stayed at 2026-11-13-ey).

Type-checked only.

## nyxel_239 — racing off where it is worse; mailbox again

What the 238 log showed, the first time racing really ran:
- **The flips (C2):** `1.7 bands each on average (91 fresh slices a second) ... lead 10.54 ms, slowest full picture 10.17 ms, putting a band up 1.208 ms`. A band cut to its rows (D1) still costs the whole frame's CPU work on the present thread (mesh terrain draws, entities, HUD), about 10 ms here. Each band was predicted 10 ms ahead: the picture warped, and the bands' seams rippled. The player saw this as "warped and rippy, no performance improvements".
- **Scan-out (C1/C3):** `the X server copies the window instead of flipping to it`. Present's CompleteNotify said copy, so the display never scans out Nyxel's image on this setup. C1/C3 stay off.
- **The front buffer:** still does not reach the window in time with immediate presentation.
- **Immediate presentation** also tore every normal frame and cost about 0.8 ms per swap of the present thread.

Changes:
- Presentation is mailbox again, always (no saved choice; `-Dnyxel.present=immediate` still wins). Racing by flips is therefore off by default. Scan-out keeps its own swap chain and is unaffected.
- CPU-band racing (front buffer, flips, scan-out copies) is measured over its first 150 refreshes and kept only with at least 3 bands a refresh. Otherwise it is off for the session, with a log line giving the measured cost (F8 forces it on). The GPU chaser (C3) is not limited by this (its bands are not drawn on the CPU).

Type-checked only.

## nyxel_240 — B5 runs without the real terrain, and says why it does not

- **Why it did not run:** a frame the game leaves entities out of has to be rebuilt by the present thread, and 236–239 only allowed that on the real-terrain path. That path waits for the mesh-terrain test or the beam check. In the 238 run, the test passed only about 6 s before a menu opened, and the beam check never passed.
- **Now:** a frame can be rebuilt whenever the moved picture can be drawn (depth, matrices, the mesh shader). On that path the left-out entities are posed and drawn by the shadow renderer over the moved picture, depth-tested against the picture's own depth (the picture's grid writes it into the target). The real-terrain path draws them as before.
- **Log every 10 s:** `Replay engine: N of M kept entity draws left to the present thread (X of Y frames); drawn by the game: ...`. The reasons counted are:
  - Hitchless off;
  - the once-a-second whole frame;
  - frames the present thread could not rebuild;
  - farther than 48 blocks;
  - not gathered for the shadow renderer;
  - the shadow renderer could not draw it;
  - not kept and posed at that moment (`Tableau` reached, but no kept capture, a new look, or not posed by pure maths).

Type-checked only.

## nyxel_241 — B5 for every shadow-captured entity, Nyxel's own Vulkan present (idea 2), holes filled from the frame before (idea 4)

**B5 coverage.** The 240 log showed `0 of 0 kept entity draws` while LEGION drew tens of thousands: almost no entity takes the kept-and-posed path (a moving, sneaking or item-using player, a moving mob with a cape, ... are not kept). Every `shadowCapture` return in `Tableau.beginPlayer` / `beginMob` is now `shadowOrSkip`:
- When a shadow capture is due, it is made, and the entity is drawn normally as before.
- Otherwise, if its last shadow capture is under 1.5 s old, its look is unchanged (class, baby, equipment: `lookOf`, kept at each capture as `shLook`), it has nothing LEGION cannot pose (no extras), and it is posed by pure maths, it is left to the present thread's shadow renderer. The game draws only its name tag (REPLAYED).
- The once-a-second captures keep its records current.

**Idea 2, Nyxel's own Vulkan present.** It uses the device and child window made for scan-out, so it works whether or not the X server flips (init no longer gives the device up when it copies).
- A frame is blitted from the window's back buffer into a texture, and GL copies it into the shared buffer. There are three staging copies in turn, each written again only after the copy that read it is done.
- GL signals a semaphore shared with Vulkan (GL_EXT_semaphore_fd, VK_KHR_external_semaphore_fd), so the present thread never waits for the GPU. Without those extensions it falls back to a CPU wait.
- Vulkan waits for the acquired image and for GL on the GPU, copies the rows into the image, and presents it.
- **A/B:** for 3 s the present thread swaps through Zink, then 3 s through Nyxel's swap chain. The time each takes on the present thread is measured, and Nyxel's present is kept only if it is at least 10 % cheaper. Log: `Present (idea 2): putting a frame up takes X ms ... through Zink's swap and Y ms through Nyxel's own Vulkan swap chain`.
- An out-of-date window or three failures go back to Zink's swap.

**Idea 4, the cheap way.**
- When a new frame replaces the shown one, that one's world picture and depth are kept (one GPU blit, `keepPrev`) with its camera, matrices, viewport and entity boxes.
- A moved picture (the non-real-terrain path) first draws that previous frame as mesh layer 5: from its own camera into the new view, pushed back by 0.002 in depth so the current picture wins wherever it has something, cut open like layer 1, and with its entities' boxes dropped (they have moved since).
- Then comes the current picture, then the background. Where the current picture never saw something, the frame before fills in what it saw, instead of stretched background (the smears).

Type-checked (javac: Hitchless, ScanOut, Tableau, ReplayGame); the mesh shaders validated with glslang. Not run.

## nyxel_242 — fixes from the 241 log

- **Idea 2, measured:** `Zink's swap 0.241 ms, Nyxel's own Vulkan swap chain 2.859 ms (220 and 209 frames): Zink's swap stays`. With mailbox presentation Zink's swap returns almost at once. The ~0.8 ms of 147 was immediate mode. Nyxel's present has to copy the frame (window back buffer → texture → shared buffer → Vulkan image) before presenting, so it cannot win here. The A/B stays (3 s each at the start of a session, the cheaper kept), so a machine where Zink's swap is slow still gets the gain.
- **B5:** `3 of 467 ... 444 the shadow renderer could not draw`. `ReplayGame.notDrawn` was built from every living entity in a rebuild that had no shadow, including entities that had not been left out and simply had no capture yet. Rebuilds were rare, so the list stood for good and blocked nearly everything. Now:
  - the frame records which ids it left out (`Slot.skippedIds`);
  - a rebuild lists only those it then could not draw;
  - the list expires after 2 s.
- **GL error finder:** the 241 log has a new `GL ERROR @ Pre render 1281: Invalid value` every few seconds on the game context. Its source is not known yet. The error report is now Nyxel's own (same lines). On the first error the driver's debug output is switched on (synchronous) through LWJGL's GLDebugMessageCallback, made by reflection. The next 5 errors are logged as `GL error, as the driver reports it: <driver message>` with the Java stack of the call, then it is switched off again.

Type-checked only.

## nyxel_243 — back to the picture before 238: "a rippy mess" and "it looks like 20 fps whatever the frame rate"

- **The cause:** 238 started the kernel's vblank times on the present thread for every session (`vblankKeep`). Before that only the refresh lock started them, and with the frame rate not limited they never ran on this machine. Everything that waits for `Vblank.ready()` had been dormant since then, and it all came on at once:
  - the refresh-aligned presentation of nyxel_187: each frame held until the screen's pick-up (`nextPickup`);
  - the exact layers of nyxel_195 (`planLayers`): the game thread draws the entities for the coming refreshes' moments in every frame;
  - the moments built frames are timed by.
  These are the frame-generation steps from after 207, the ones the player found made it worse.
- **Now** `vblankKeep` runs only when racing is forced on with F8 (BeamRace.mode 1). Otherwise vblank times come only from the refresh lock, as before 238.
- **Idea 4 is removed:** the previous frame as hole fill (241) ghosted moving things. `keepPrev`, `drawPrevFill`, mesh layer 5 and its shader lines are gone.
- **B5 rebuilds** a frame it left entities out of only on the real-terrain path again, as in 236–239. 240's moved-picture rebuild turned every frame B5 touched into a reprojected one.

Type-checked; mesh and late-warp shaders validated. Not run.

## nyxel_244: one fence per frame, no allocating chunk-cache hook, fewer driver questions

Driven by the 241 FastProf session (Hypixel lobby, 233 fps in world, render thread 53 % of a core, whole CPU 89 % busy).

**Fences (the biggest cost).** `glFenceSync` was 15-18 % of the render thread and `glClientWaitSync` 7-17 %, from the Reflex frame
wait, Legion, the PersistRing stream buffers and the terrain engine's staging buffer, each with fences of its own. In the default pipeline Mesa's
GL thread is on and Hitchless' present context shares objects, so every fence is a real flush and waits for Mesa's thread to run
everything queued (main/syncobj.c). The GL-thread pipeline already shared one fence per frame (GlThread.fenceToken), but it is off by
default since nyxel_145, so that never applied. New `FrameFence` (common, render thread only): callers take a mark (a number), one fence
is made at the end of each frame (MinecraftMixin.beforeSwap, before Hitchless' flush) and covers every earlier mark. Legion, PersistRing,
the terrain engine (`GLRenderDevice.createFence` gives `GlFence.ofMark`, `RenderAheadManager`) and the Reflex wait (`awaitPreviousFrame`: the same
one frame in flight as before) use it. A wait for a mark of the frame being recorded still makes its own fence (old behaviour). Passed
marks are a number compare; the driver is asked at most once a frame. Off while Nyxel's GL thread runs (it has its own).
Latency: unchanged (one frame in flight as before). the terrain engine staging regions come back up to one frame later than before.

**Chunk cache.** `ClientChunkCacheMixin` was a cancellable HEAD inject plus a RETURN inject on `getChunk(II)`: a
`CallbackInfoReturnable` per call on every thread. JFR (fastprof-hitch-b): 213 MB of Nyxel-Voxel's 255 MB were these objects; ZGC's
threads ("thread #") used 31 % of a core. Now a `@Redirect` on the map lookup inside `getChunk`: same cache, no allocation.

**Driver questions** (each one waits for Mesa's GL thread):
- GuiEngine.begin asked the four blend factors at every GUI scope. The mirror's old mismatch (driver 770,771,770,771, mirror 770,771,1,0)
  was LegionState recording a `blendFuncSeparate` that vanilla's cache skipped (vanilla's `blendFunc` leaves the alpha half of its cache
  stale). `LegionState.blendFunc/blendFuncSeparate` now follow vanilla's cache; the factors come from the mirror and are part of the audit.
- Bindings: trust per binding instead of one switch for all seven; the first mismatch of each binding is logged once.
- the terrain engine's projection matrix: read once after each `matrixMode(GL_PROJECTION)` (MatrixMirror.projEpoch), audited every 256th use.
- FogMirror: density starts at GL's default 1.0 as known (vanilla sets it only for exponential fog), included in verify().

Logs to check: "Bindings: binding ... was ...", "Projection matrix cache switched off", "GUI engine: the state mirror differed".

## nyxel_245: fixes for 244 from its first log (Hypixel lobby and sumo duels)

- **Glint passes turned away (244 regression).** 244's LegionState kept its own copy of vanilla's blend cache to decide whether a
  blendFunc reached the driver. StillCache replays display lists and restores the state copies it knows, not that one, so after a replay
  the copy said a glint `blendFunc(768, 1)` was skipped when vanilla really made it. Legion then saw the wrong factors: "not taken:
  996864 state" per 10 s in the duels. Now no copy: LegionStateMixin injects at GlStateManager.blendFunc's own `glBlendFunc` call (made only
  when vanilla's cache differs) and the new GlxBlendMixin at `GLX.blendFuncSeparate` HEAD (which also catches callers that skip the cache).
- **SSBO binding left set.** "Bindings: binding 37075 was 27 where 0 was expected": TerrainGpu's `glBindBufferBase/Range` for its cull
  dispatch also set the general SSBO binding and never put 0 back, so Bindings asked the driver about it at every call. It puts 0 back now.

## nyxel_246: toward 4k fps: the blocking driver questions left in every frame, background priorities

With Mesa's GL thread on (the default pipeline) every glGet / glIsEnabled waits until that thread has run everything queued: about
35 us each in the 241 profile. At 4,000 fps a frame has 250 us, so one such question per frame is about 15 % of it. The ones that ran
every frame are gone or rare now:

- **SiteMemo** (new): state asked at a fixed point of every frame is asked on the first frame and then every 32nd; a check that
  differs makes that site ask every frame until it has stayed the same for 256 frames; a screen, world or window-size change forgets
  every memo. Used by the beam's terrain pass in game frames (BeamGame: 11 answers, viewport plus 7 state values to put back), the
  GPU terrain cull (TerrainGpu: program, texture unit, viewport) and vanilla's Camera.setup viewport.
- **MatrixMirror** follows three stacks now: modelview (as before), projection, and unit 0's texture matrix. The projection is
  followed through `PylonProjectMixin`, a soft-target hook on Pylon's `Project.gluPerspective` (a raw glMultMatrixf); until that hook
  has run the projection mirror stays off. Checks: projection every 64th answer, texture every 256th, modelview every 1024th (each
  after its first 512); three differences switch that stack off. Users: the terrain engine's terrain matrices (PrimitiveChunkMatrixGetter),
  SectionLod, vanilla's Camera.setup (modelview and projection; Frustum reuses them), Legion's glint pass (texture matrix, per
  enchanted piece per frame, back since 245).
- **AnimGpu**: the bound texture at each animation frame from LegionState (GlStateManager.bindTexture), checked every 256th use.
- **ThreadNice**: Nyxel-Voxel (24 % of a core in 241) at nice 12, FastProf's trace and summary writers at 19 (its sampler unchanged).

Not in this build: FastProf's per-frame hook (its source is not in this workspace), Reflex's own timer-query readback (another mod's
code), the game's per-frame Java work and the remaining matrix/state call count (need a duel profile), the own terrain renderer
(a project of several builds).

## nyxel_247: from the 241 stacks and the 244/246 logs

Measured first (241 flame-graph data, 5326 samples): GL matrix calls are 1.0 % of the render thread, state calls 1.6 %, draws 0.2 %;
cutting the GL call count is worth under 3 %, so no matrix-call rewrite. The 244 log's end (97 % of frames reusing the terrain, one
terrain draw) still took 0.9 ms a frame: the fixed per-frame cost is the wall for high frame rates.

- **Hitchless.flushAndPublish**: no glFlush after the frame's fence (FrameFence.fencedNow). With the present context sharing objects,
  Mesa makes the fence a real flush; with Mesa's GL thread the second flush waited for that thread again (3.3 % in 241).
- **ReplayGame.gathered**: the id list (allocation and sort every frame, 1.5 %) only while the present thread can rebuild frames;
  skip() turned every entity away before looking at it otherwise, which the logs show is nearly always.
- **ReflexQueryPoolMixin** (soft target io.tythee.GpuTimeCollector): Reflex's glGenQueries() per frame from a pool filled 64 at a time
  (each glGenQueries waits for Mesa's GL thread; 0.5 % in 241). Reflex still deletes its own queries; names are never handed out twice.
- **"Pre render 1281: Invalid value" found and fixed** (the 242 error finder, 246 log): Legion.copy -> TexCopy.toLayer ->
  glCopyImageSubData "srcY or srcHeight exceeds image bounds", from a cape. Vanilla reloads a texture by deleting it and binding the
  same name again (TextureUtil.allocateTexture), here at another size; Legion kept the name's layer and re-copied it every 2 s with
  the old size (an error, and a wrong picture in that layer). `Legion.forget` on GlStateManager.deleteTexture (LegionStateMixin): the
  name is registered again on its next use, its layer is reused from the next frame (queued records keep theirs until the flush).

## nyxel_255: six gaps of the terrain engine closed, Hitchless and BeamGame carried over from 254

Built on v6 (build 247). The tree of build 254 was the old terrain-renderer tree; its Hitchless, BeamGame, VoxelWorld, Legion,
QueryMirror, FrameFence, BeBatch and HitchLog changes are carried over, its terrain-renderer-specific parts (tuner, prewarm,
GPU-memory pages, the GlThread hook for the old renderer's fences, the old options tab) are not.

- **Snapshot for the workers** (`mc/WorldSnapshot`, `McHost.snapshot/build`): copied on the render thread when a section is
  queued; the worker never reads World, the chunk cache or a chunk. `Host.prepare` is gone (its 4096-block scan is part of the
  copy, only for sections that may have block entities). A build that fails keeps the old mesh and is retried with a capped
  backoff (the empty-mesh install, a permanent hole, is gone). Latency added: the copy is on the render thread at queue time.
- **Translucent sorting on workers**: sort jobs, results copied in with `Arena.rewrite`; the key array is reused. Latency: a
  sorted order arrives about one frame after the camera moved more than a block.
- **Entity and block-entity culling from GPU visibility**: read-back ring, no drain. Latency: 2-3 frames old.
  Option `terrain.gpuVisibility` (Engine page, on by default).
- **No glthread drains in the terrain**: `glGetError` and `Gpu.error` are gone from the per-section path; `GpuMesher` batches
  (one dispatch per `upload()`, `glClearBufferData`, no 128 KB `glBufferData`); `Staging.put` never waits (full -> the frame's
  uploads stop); tuples, origins and stamps go through the ring; the fog mirror no longer compares itself with the driver (that
  was a `glGet*` every 4096th read). The 10-second line ends with `D upload drains (must be 0)`.
- **Chunk arrival**: only meshed neighbours are dirtied, the duplicate `host.empty()` is gone, tuples and origins are rebuilt at
  most once per frame.
- **TerrainMixin**: `render`, `setupRender`, `markDirty`, `compileChunksUntil` and `getChunkDebugInfo` are cancellable
  `@Inject(at = HEAD)` with the same behaviour; there is no `@Overwrite` left. Not run against AxolotlClient.
- **Hitchless / BeamGame**: `FrameFence` has the frame signal (`Signal`) of 254, Hitchless uses its number texture and copy, BeamGame
  has its own voxel texture copy and GPU timing, `VoxelWorld` the game-side queues, `QueryMirror` + `ReflexQueryReadMixin` read
  Reflex's GPU timestamps from a mapped buffer (soft target, nothing happens without Reflex).


## nyxel_257 (2026-11-21): merge

This tree is the new terrain engine (v7: Nyxel's own terrain; world snapshot for the mesh workers,
translucent sorting on the workers, GPU visibility read-back for entity and block-entity culling, staging and GPU-mesher drain
fixes, injects instead of overwrites, Hitchless/BeamGame on the new Snap) with the work of builds 255 and 256 carried over:

- Legion pass 3 (AxolotlClient damage tint) - `misc/Legion.java`, its fog and FrameFence calls pointed at `dev.apex.terrain.Fog`
  and `dev.apex.gl.FrameFence`.
- QueryHook with the method-handle lookups - `gl/QueryHook.java`, `mixin/QueryHookTransformer.java`, `mixin/GlHookPlugin.java`,
  report from `misc/SiteMemo.java`.
- Light engine: already-right positions are not solved - `misc/LightEngine.java`.
- The 256 terrain-tuner fix is not needed: the tuner was part of the old terrain path and is gone with it.

The two sections below are those builds' notes as written for the old terrain tree.

## nyxel_255 (2026-11-21)

From the 254 log, FastProf report and stacks (Bed Wars duel, 158 k frames, 627 fps under FastProf):

- **254's beam GPU timing worked.** In the game's frames the beam costs 1.7-5.7 ms of GPU per frame against 0.3-0.7 ms for the
  meshes, so the controller kept the meshes (beam only for its re-probes). GPU waits of 20 ms or more: 0 in every report
  (253: 17-27 per 10 s). In-game hitches: longest 9-21 ms. Built frames on the present thread still use the beam (0.04 ms there).
- **Other mods' GPU timestamp reads (new, `gl/QueryHook`, `mixin/QueryHookTransformer`).** 68 % of the render thread's samples
  were in FastProf's own frame hook, inside `glGetQueryObjectiv`: with Mesa's GL thread a query read waits for that thread to
  send the whole frame. Every class (after Mixin, so merged mixin handlers count) has its `glQueryCounter` and
  `glGetQueryObject*` calls (scalar, buffer, array and `ngl` pointer forms, any `org.lwjgl.opengl` owner) pointed at hooks: a
  timestamp is also written by the GPU into QueryMirror's mapped buffer, and reads are answered from there. Anything not covered
  (other query types, other threads, unknown ids, results not there within 2 ms) goes to the real call. Nyxel, LWJGL and Pylon
  classes are not touched; classes without these calls are returned unchanged. Installed by GlHookPlugin when Nyxel's own GL
  thread is off. Log: "GPU query reads: <class> reads GPU timestamps ..." once, then every 10 s "GPU query reads of other mods:
  N answered from the mapped buffer, M left to the driver". Latency: none (a profiler reading a timestamp before the GPU wrote it
  gets the same answer as before, from the driver).
- **Legion pass 3: flat-colour layer.** AxolotlClient's second-layer damage tint (texture off, blend 770/771, depth EQUAL over the
  piece just drawn) was turned away 3 000-12 900 times per 10 s ("first draw turned away for its state ... tex0On=false
  ... depthFunc=514") and drawn by the CPU engine. It is now a fourth pass in the same multi-draw: drawn after the opaque passes
  and before the glint, alpha blend, depth EQUAL without writes, the colour the game set (lit when lighting was on), lightmap and
  fog as usual, no texture. It uses the base piece's texture array (sampled by nothing). The glint after it still belongs to the
  same piece.
- Not from Nyxel: "Item entity N has no item?!" (vanilla, item metadata after spawn on Hypixel), the netty LEAK warning (a
  custom payload buffer), FastProf's "MESA_GLTHREAD is not set" (it reads the launch environment; Nyxel sets mesa_glthread before
  the context, the log confirms it).

## nyxel_256 (2026-11-21)

From the 255 log (Bed Wars duel, then ~2 minutes in the lobby):

- **255 worked where it reached:** Legion's tint pass took every AxolotlClient damage-tint draw ("0 state" in every report, was
  3 000-12 900 per 10 s). In-game hitches stayed at 9-31 ms; GPU waits of 20 ms or more stayed at 0.
- **QueryHook did not reach FastProf.** The only class rewritten belonged to the old terrain build, and no "GPU query reads of other
  mods" report appeared: no rewritten call ran. FastProf's frame hook goes straight to `nglGetQueryObjectiv` with no frame in
  between, i.e. through a method handle. 256 also rewrites `MethodHandles.Lookup.findStatic` and `Lookup.unreflect` in classes that
  name these functions: a handle looked up for one of the LWJGL query functions is the matching hook (same type). Log once:
  "GPU query reads: a method handle to GL15C.nglGetQueryObjectiv is answered by Nyxel's hook". Reflection's `Method.invoke` is
  left alone (it checks access against its caller, which would change).
- **Terrain tuner regression.** In the lobby (frame hold reusing the terrain in ~96 % of frames) a probe measured only the two
  prepass configurations; the one in use (CPU multi-draw) had no number, the tuner fell back to "lowest of what was measured"
  and switched the prepass on: terrain GPU time 2.2-2.4 ms -> 4.8 ms for the rest of the session. A probe that did not measure
  the configuration in use now keeps it and probes again 3 s later.
- **Light engine: positions that need nothing are not solved.** The lobby queued ~100 positions per 10 s (the game's random
  light check near a player each tick, lamps) and each solve spread 30-40 thousand cells: 370-670 ms of the render thread per
  10 s. Like the game's own check, a position whose stored light equals what its block and six neighbours give is now skipped
  (not while a solve is half done; then it is queued as before). The report says how many: "N positions queued (M more already
  right, not solved)".

## nyxel_258 (2026-11-21): 257 builds

257 did not build: `JitWarm` imported JOML, which only came with the old terrain build (it was a dependency of that build, not
of Nyxel), and `processResources` read `project.version` while running, which Gradle's configuration cache refuses.

- `JitWarm`: the matrix and frustum warm-ups do the same work on plain float arrays (4x4 product, point transform, six planes,
  box tests). No JOML anywhere in the tree; the JOML class names were taken out of `ClassPreload` too.
- `ornithe/build.gradle.kts`: the version is read once while the build is configured and passed to `processResources`.

## nyxel_259 (2026-11-21): 258 builds against LWJGL 2

The tree now compiles against the game's own LWJGL 2 jars (the old build converted them to LWJGL 3 for compiling), and
LWJGL 2's sync functions take and return a `GLSync` object, not a `long`. Legion's ring fences, PersistRing and the Reflex
frame-cap fence used `GL32.glFenceSync`/`glClientWaitSync`/`glDeleteSync` with longs; they go through `dev.apex.gl.Sync` now
(method handles on the core functions, GL-thread tokens when that thread runs), which takes longs whatever LWJGL is compiled
against. Same waits, same flags.

Gradle: `processResources` reads the version into a local inside its own configuration block (a script-level value was still a
script reference for the configuration cache), and `org.gradle.configuration-cache.problems=warn` keeps a cache problem from
failing the build.

## nyxel_260 (2026-11-21): the new terrain engine draws

259 ran but showed no terrain. Two bugs in the terrain engine that came with v4 (it had never drawn anything before):

- **The terrain program did not compile:** `unpackUnorm4x8` is core GLSL only from 4.00 and the vertex shader said
  `#version 330 core` ("no function with name 'unpackUnorm4x8'"). It now asks for `GL_ARB_shading_language_packing`, which
  every Mesa driver has. A failed compile is no longer retried (and logged) every frame: 259 wrote 2913 such lines.
- **`Gpu.ARRAY` was 35962 instead of 34962 (`GL_ARRAY_BUFFER`).** Every bind of the arena, the page buffer and the distant-terrain
  buffers went to an invalid target (GL_INVALID_ENUM, seen through the driver's debug output in `Lod.upload`), so their storage
  was never made or filled. All other GL numbers in terrain/, lod/ and mc/ were checked against the spec.

All GLSL in terrain/, lod/ and Legion is now checked with glslangValidator before a build goes out (compile and stage linking).

## nyxel_261 (2026-11-21)

- **Settings from the old renderer are taken over once.** Dynamic FOV, Player Hurt Camera and the mesh thread count lived in
  `config/nyxel-options.json` up to build 256; the new settings in `config/nyxel.properties` started from the defaults, so Dynamic
  FOV came back on for someone who had switched it off. On the first start of 261 those three are read from the old file (it
  wins over the defaults that 257-260 wrote) and `settings.oldRendererTaken=true` marks it done; after that only nyxel.properties
  counts. Log: "Settings: camera.dynamicFov = false taken over from the old renderer settings".
- **The settings screen follows the GUI scale.** Its side bar and control columns were fixed at 92 and 150 GUI pixels, which ran
  off the screen at large GUI scales (GUI scale 4 on 1280x1024 leaves 320 GUI pixels). Their widths now follow the screen's
  size in GUI pixels, and the big title is drawn at normal size on narrow screens.

## nyxel_262 (2026-11-21): the entity lane

Legion turns away almost nothing, so the entity cost that is left is the vanilla code around each Legion draw: the dispatcher's
renderer lookup and try blocks, the render hooks of every mod on `LivingEntityRenderer.render`, and the entity pass around them.

- **Lane** (`Tableau.lane`, called from `TerrainMixin.apex$entities` in place of `renderSecondPass`; `entities.lane`, on by default).
  A player or mob that Tableau keeps as GPU instances is posed and queued from the entity loop, then its name tag is drawn. The
  vanilla prefix is repeated exactly (previous-tick fix-up, light to the lightmap unit, white colour), because the queue takes its
  light from it. A capture runs through the dispatcher with the capture on; everything else goes the normal way, and
  `Tableau.laneNone` stops the renderer's own hooks from asking a second time.
- **Other mods keep their path.** The first capture of every entity still runs the whole vanilla chain, so another mod's changes
  to the animation arguments are seen by `checkPose` (the entity is then `strict`: kept only while still, never lane-drawn). A mod
  that changes the draw without changing those arguments is not detected; set `entities.lane=false` to see whether a difference
  comes from the lane.
- **Sneaking and blocking players are posed too.** Before, they took the normal path. The renderer's sneak flag goes into the bone
  maths (`EntityEngine.bonesFor(..., sneak, aim, ...)`), a sword block is the arm pose 3, and a sneaking draw is 0.125 lower than a
  standing one: each record remembers the stance it was captured in (`Rec.capSneak`) and is moved by the difference. A sneaking
  player with a cape, a drawn bow, food being eaten, riding, burning or invisible still take the normal path. The shadow renderer
  leaves a record to the game thread while the stance differs from the capture's.
- `EntityEngine.bonesFor` no longer allocates per call (scratch arrays, guarded by a lock because the shadow thread calls it too).
- Log line every 10 s: `lane: N entities posed and queued without the renderer chain, M went through it`.

## nyxel_263 (2026-11-21): zombies kept as instances

`ZombieModel` (zombies, zombie pigmen, giants) is posed again from its arguments like the villager or the cow (its `setAngles` reads
nothing but them, the swing and the entity), so those mobs now take the kept path and the entity lane. A capture that holds a draw
by another model class (a zombie's armour, drawn by humanoid models that copy its raised arms, or a held item) fails the posing
check and the mob keeps the normal path (`Cached.sameModel`). Skeletons, endermen, zombie villagers and creepers are not touched.

## nyxel_273: entity pass, measured from the 261 stacks

Where the 5408 entity-pass samples (12 % of the run) went: `Legion.flush` 1404, of which `Bindings.query` / `glGetIntegerv` 1292;
held-item display-list replay 541 (inside `LivingEntityRenderer.render` 2768); name tags 439; `Legion.tryQueue` 270.

- **Binding queries gone.** The log line `Bindings: binding 37075 was 34 where 0 was expected` shows the generic shader-storage binding
  left non-zero by an indexed bind; from then on every flush asked the driver (a synchronous call with Mesa's GL thread). `Bindings.ssbo()`
  and `indirect()` now return 0 without asking; flush puts 0 back.
- **Held items as instances.** `ItemModelListMixin` hands every item model drawn inside the entity pass to `Legion.itemQueue` (before only
  armor-stand captures did). State that does not match (blend, other texture unit, see-through blocks, atlas not in an array) falls back to
  the display list per draw. `itemQueue` no longer allocates. 10 s line: `legion items: N ... queued as instances, M drawn the normal way`.
- Not measured in-game yet: the target is at least half less `LivingEntityRenderer.render` time; check the next FastProf stacks.

### nyxel_273, part 2: fluids, visible sprites, QueryHook

- **Fluid mesher (`mc/FluidMesh`, used by `McHost`).** Water and lava of the game's own liquid classes are meshed without the game's liquid renderer
  (which allocates a dozen block positions, a flag array and a lookup per neighbour for every liquid block). Same neighbours, same arithmetic
  (heights from the four corners with the 10x weight of source and falling cells, flow angle and texture rotation, 0.001 inset of the side faces,
  double-sided top over gaps, face shades 1.0/0.8/0.6/0.5, colour from the block's own `getColor`, light as the block's own rule), written as the
  game's block vertex words. **Check at run time instead of offline** (the game's classes are not available here to run the real renderer): the first
  3000 liquid blocks and every 64th after are also run through the game's renderer and compared word for word; the first difference switches the mesher off for
  the session and logs the vertex counts and the first differing word. 10 s line: `fluid mesher: N blocks meshed (Q quads), C of them compared ..., all identical`.
  Key `terrain.fastFluid`. Blocks of other mods' liquid classes, and anaglyph, take the game's renderer.
- **Visible-sprite animation (`terrain/AnimVis`, `mixin/AnimSpriteMixin`).** Water and lava (the sprites only terrain uses) skip their frame upload while no
  section containing them is in view (frustum + the GPU's late visibility read; 12-frame hold). The skipped frame is kept and uploaded in its current
  state as soon as the sprite is back in view, before the terrain draws (and by the next game tick at the latest if the atlas is not bound at that moment).
  Which sections hold liquid: `Mesh.push` tests the first vertex of every quad against the four liquid sprite rectangles, whichever mesher made the quad;
  a block model that uses a liquid sprite is kept off the GPU class table. Fire, portals and every other sprite stay animated all the time (entities,
  particles and items can use them where no section is known). Key `anim.visibleOnly`. 10 s line: `anim visibility: ...`.
- **QueryHook did not reach FastProf: cause found.** The class hook was put in front of Mixin's transformer when Mixin first read Nyxel's config, which
  happens while the first mixin-carrying class (the Minecraft class, where FastProf's frame hook is merged) is being transformed, so that class was defined
  without the hook: 22 078 of 44 091 samples in the 261 stacks are `fp$frame` -> `GL15C.nglGetQueryObjectiv` with no QueryHook frame between. The hook is now
  installed from the pre-launch entry point (`GlHookPlugin.install`, idempotent), before any game class loads, so a mod's query reads are covered
  whatever class they are merged into, without knowing its source. The messages of the hook never reached the log (`java.util.logging`); they now go through the
  game's logger from the frame end, and one line says when no class was rewritten.
  FastProf's own source is not among the files given: its ring size and own cost can only be judged from the next report (it should be under 2 % now that its reads are answered
  from the mapped buffer).
- **Fog occlusion:** unchanged, see above. A fragment shortcut for fully fogged fragments cannot skip the texture read (the output alpha comes from it) and the machine
  is CPU-bound, so it was not added.
- **Lightmap:** the game already rebuilds it only when its dirty flag is set (the tick), a 16x16 texture: nothing to gain there.

### nyxel_277

- **QueryHook, third form.** The 276 log named the class: `dev/fastprof/GpuTime names query functions only as text`: no call and no handle, so the Method is looked up by
  name (`Class.getMethod`) and invoked by reflection. `Class.getMethod` / `getDeclaredMethod` in such classes now return the hook's own static method for the LWJGL
  query functions (same parameter types); log: `GPU query reads: reflection on ... is answered by Nyxel's hook`.
- **Fluid line.** The 276 log had no `fluid mesher:` line. It now says every 10 s how many liquid blocks were seen and how many were left to the game's renderer and why.
- **Config `terrain.oit`** (default true): false draws the translucent sections far to near, to tell whether a picture problem comes from the unsorted translucency.
- The 276 run: OIT drew 956 and 1742 frames per 10 s with no fallback, no crash; held items: 46 946 of them queued as instances, 0 left to display lists; `legion cost` 1.2-1.5 us per model.

### nyxel_276: crash of 275 and the query hook, second try

- **Crash fixed.** 275 crashed at the first translucent frame: `NoSuchMethodError GL30.glClearBuffer(int, int, FloatBuffer)` in `Oit.draw` (Pylon's LWJGL 2 classes
  do not have it). `glClearBufferfv` and `glBlendFunci` are now looked up by name in the LWJGL 3 classes (`GL30C`, `GL40C`); if either is missing, or anything in the
  translucent draw throws, OIT switches itself off, the state the translucent layer starts with is put back, and the sections are drawn far to near
  (`terrain translucency:` line counts those frames). No crash is possible from this path any more.
- **QueryHook still did not rewrite FastProf's calls.** The 275 log shows the hook installed before the first game class and "1 classes naming query functions were
  examined, none rewritten"; the 275 stacks still have `fp$frame -> GL15C.nglGetQueryObjectiv` (295 186 of 519 444 samples). So the early install was not the (only) cause. The
  remaining suspect is a method reference (`GL15C::nglGetQueryObjectiv`): an invokedynamic whose argument is a method handle, with a hidden lambda class that does not show
  in stack traces. Those handles (invokedynamic arguments and `ldc` constants) are now pointed at the hooks too, and when a class names query functions and nothing is
  rewritten, the log says which class and which instructions it found (`GPU query reads: <class> names query functions, none rewritten; instructions ...`). If the
  FastProf wait is still there in the next report, that line names the exact call form.

### nyxel_274/275: what is left of phases 3 to 5, stated plainly

- **Value-returning GL calls still in the per-frame path** (all are audits or one-time reads; none runs at every draw any more): `GuiEngine.begin` asks the
  driver for 13 values on the first 8 scopes and every 64th (the rest come from the state mirror); `GuiEngine.verify` (blend, alpha test, texture, bound texture)
  on the same schedule; `Bindings.query` every 512th call for the five bindings that are still read (array buffer, vertex array, program, client texture,
  active texture; shader-storage and draw-indirect are not read at all since 273); `Legion` asks the alpha reference every 256th flush; `FrameLean` reads the
  error flag once per frame only in the first frames of a session (see its comment); `AnimGpu` reads the texture binding on a 20 Hz tick through its mirror.
  One-time reads (shader link status, framebuffer completeness, `glGetString`, capabilities) are not listed. Phase 3's prepared draws for sky, clouds, hand and
  weather are not written: they replace vanilla passes that other mods hook, and the stacks of build 261 show those passes below 1 % each, so there is no
  profile yet that says where an empty frame's time goes; take the next report (which no longer has the profiler's own query wait in it) and read the frames
  above 1 % from it.
- **Entities (phase 5).** The log has a new line, `legion cost: X us per model queued, Y us per flush`, next to the existing counts of models taken and turned away
  with the reason, so the time per entity can be read. Held items are instances since 273. Armor already goes through the queue as a model of its own; capes,
  name tags and the vanilla layer chain around the model are the remaining time in `LivingEntityRenderer.render`, and replacing that chain needs the extract
  state for every layer, which has to be compared against vanilla pictures in the game before it can be the default.

## nyxel_272 (driver path: gl.driver) / nyxel_271 (arena compaction) / nyxel_270 (translucent terrain without sorting) / nyxel_269 (benchmark, screenshot comparison, GPU timer) / nyxel_268 (urgent rebuilds, F3 line, GL watch) / nyxel_267 (GPU mesher merges cube runs) / nyxel_266 (flood on its own thread) / nyxel_265 (2026-11-21): terrain engine against Sodium-class numbers

Starting point: build 261 (Bed Wars 310-450 fps, p99 11.8 ms, lobby 1.87 M triangles / 11,365 tuples, terrain GPU 2.6-3.8 ms in the
lobby). Nothing here has been run in the game or timed. Every change is code that compiles (against the game sources; the LWJGL
calls were not type-checked), whose shaders validate, and whose pure parts have an offline test; effects are expectations.

What changed

CPU
- **LOD tables (`lod/LongMap`, `Store`, `Disk`, `Lod`).** Every `Store` map and set is a primitive long-keyed open-addressing table
  (murmur3 finalizer, lock-free reads, synchronized writers). `Lod.collect` keeps a cached tile list and rebuilds it only when the
  camera chunk, `inner`/`max`, or the store or mesh version changes (at most once per 4 frames); per frame it does the frustum
  test and an allocation-free in-place sort. LOD uploads go up in pieces of at most 64 KB, 256 KB per frame.
- **No driver questions after the cull pass.** `Terrain.cull` unbinds SSBO bases 0-5 and the generic SSBO binding, so the binding
  mirror does not ask the driver (the `binding 37075 was 34` line, `Bindings.query`).
- **Snapshots on a time budget, once per section (`wantBuild`, `drainSnaps`).** A changed section is listed once however often it
  changes before its turn; its snapshot (pooled arrays, `System.arraycopy`) is taken when the turn comes, nearest and in front first,
  for about 1.5 ms of the frame (at least four). One copy then holds every change made meanwhile.
- **Light engine.** The decrease pass does not clear a neighbour that is worth as much as its own block or open sky gives it.
- **Mesh workers** = `availableProcessors() - 1` (2 to 8), below normal priority; the queue serves the nearest first.
- **Copies per pass (D3).** Zink keeps every range copied into a buffer until the next barrier on it and warns above 100
  ("> 100 copy boxes"). Installs are limited to 36 and sort rewrites to 48 per pass (each install is one copy into the arena and
  one into the page table); the rest follows next frame.
- **Warm-up (A5).** A render hook that needs a local player (AxolotlClient's `addSneakTranslation` throws on the title screen)
  leaves out only its kind; the other kinds are still warmed. The wrapped exception is looked through.
- **AxolotlClient parity in the lane.** A sneaking player takes the full renderer chain while `axolotlclient-oldanimations` is
  loaded (its sneak translation replaces vanilla's 0.125, which the lane applies). Damage tint, its second layer and the overlay
  hooks were already matched in Legion (nyxel_249/255) and are unchanged.

GPU
- **Compacted command lists (`IndirectCount`, `Shaders.cull(compact)`).** On OpenGL 4.6 / ARB_indirect_parameters the cull pass
  appends only surviving commands and the draw is `glMultiDrawArraysIndirectCount`: facing groups that are culled never become
  commands. Without the extension the old path is used unchanged.
- **Per-reason counters.** The same pass counts tuples dropped by facing, by the frustum box and by the Hi-Z test (phase 1, solid
  layer) and the draws of phases 0 and 1; they are copied GPU-side into the visibility ring and read three or so frames late.
- **Tighter box.** The cull box is the section plus 0.25 block (it was plus 1 block). Hi-Z phase 1 was read through: the pyramid
  is built after phase 0 and holds the farthest depth per footprint; a box is hidden only when its nearest point is behind it.
- **Cave culling (`Visibility`, `Terrain.flood`).** Each mesh build records which faces of the section are joined by open space (a
  15-bit set, flood fill over the 16^3 cells; every block that is not an opaque cube is open). A flood fill over the section grid
  from the camera's section leaves out sections no way through open space reaches. It runs when the camera enters another section
  or a section may have gained a way through (at once), and a little late (8 frames) when ways only closed. Anything not built,
  not loaded or changing counts as fully open. `terrain.cullCaves`.
- **Phase 1, driver path (`DriverPath`, `Overdrive.driverStep`, `misc/DriverCheck`).** `gl.driver = auto | native | zink` in config/nyxel.properties
  (default auto; `-Dnyxel.driver=` wins). Three candidates: `zink`, `native` (the GPU's own Mesa driver with Mesa's GL thread on) and
  `native-nothread` (the same with `mesa_glthread=false`). Before the GL context exists Overdrive removes `MESA_LOADER_DRIVER_OVERRIDE` and
  `LIBGL_KOPPER_DRI2` from the process environment for the native ones (libc `putenv` of the bare name removes the variable) and sets
  `mesa_glthread`; for Zink it sets `MESA_LOADER_DRIVER_OVERRIDE=zink` when your launcher did not. `auto` measures one unmeasured candidate per
  start (order zink, native, native-nothread), then uses the lowest score; `native` chooses between the two native ones, `zink` stays on Zink.
  The check (`DriverCheck`): once a world is loaded and has been drawn for 6 s, a stand-in entity holds the camera still (the player is not touched, no
  packet is sent; the view stays put for 20 s, then it is yours again): 3 s to settle, 15 s measured (frame time, p99, terrain GPU time from the
  GPU timer), then 2 s looking straight up (the empty-sky frame). Score = frame avg + 0.25 * p99, in ms. Results go to
  `config/nyxel-driver.properties` with the build; they are dropped when the build, the Mesa version or the renderer differ. A start whose file
  still says `pending` at the next start (no context, or a crash) marks that path failed, and so does a check that saw more than 10 driver-reported
  GL errors; failed paths are not chosen again, so `auto` falls back to Zink (which is also the answer when nothing else is usable). The startup log
  says which path is active, the GL_RENDERER string (read once on the first frame, with the Mesa version) and why. Limit: the scenes of the
  different starts are not identical (you stand where you load in), so the scores compare the paths only as well as those spots are alike; the
  check holds the view still to take out camera movement, not the scene. Offline: `tools/verify/DriverPathTest.java` runs the chooser over
  simulated starts (measure each once, pick the lowest, new build re-measures, a crash marks a path failed). Not run: native radeonsi on a real
  machine; whether the Pylon / LWJGL 3 window creation honours the changed environment (it reads it when libGL loads, after this entrypoint).
- **Arena compaction (`Terrain.compactStep`, `Arena.relocate`).** Every 8th frame, when the free space is in more than one run, the section
  whose pages lie highest is moved into the first free run below it: two `glCopyBufferSubData` calls (the quads, and the page-table entries
  that give each page its section origin), nothing uploaded and nothing read back. At most two sections a frame, so at most four copies into
  the arena (Zink's "copy boxes" warning stays far away). The old run goes to limbo like any released run (four frames and the frame fence),
  so frames already queued and a Hitchless snapshot still read it; no move while the present thread pins the arena or while a section has a
  rebuild in flight. The draw tuples are rebuilt after a move. When nothing below fits the highest section the next lower one is tried;
  when nothing can move the step sleeps two seconds. The 10 s `terrain arena:` line gives MB used / allocated, free pages, free runs, the
  largest run, the share of free space outside the largest run, pages waiting in limbo, and the sections and pages moved.
  Offline (`tools/verify/CompactSim.java`, the real `Extents`): 12000 pages, 3000 sections of 1 to 6 pages, 1200 freed at random: 718 free
  runs became 58 (largest run 1581 to 5703 pages) in 700 moves, no overlaps; the 58 runs that are left are holes too small for any
  section that lies above them (the simulation only tries the highest section; the game also tries the next ones). The GPU copy itself was not
  run (no GL context with the real arena here).
- **Not done in this round (stated plainly):** the entity extract state for every layer (armor, capes, name tags as batches), the empty-frame
  floor with prepared sky/cloud/hand/weather draws (phase 3), the parity table and picture checks of phase 4 and the in-game FastProf reports. Items 2 and 5 and
  the FastProf query miss were taken in build 273 (see there).
- **Fog occlusion (item 3): analysed, not added.** A section beyond the fog end is drawn as flat fog colour. Skipping it shows what is behind
  it, and that is the sky dome (colour of the sky, not the fog colour: the game clears to the fog colour and draws the sky over it), so the
  silhouette of the far corner sections would change; that breaks the rule that the picture looks like vanilla. Fully fogged sections that sit
  behind other fully fogged ones are already dropped by the Hi-Z test, which is the part that is safe.
- **Translucent terrain without sorting (`terrain/Oit`).** The sort jobs, their results, the per-section copy of the translucent quads and
  `Arena.rewrite` are gone: nothing is ordered or rewritten when the camera moves. Two passes over the translucent quads and one composite:
  (1) the nearest translucent fragment of each pixel, exactly (depth test LESS, no blending) into an RGBA8 target whose depth texture starts as
  a blit of the picture's depth; (2) everything behind it, order-independent (weighted blended OIT, McGuire and Bavoil 2013: colour*alpha*weight
  added into RGBA16F, the product of (1-alpha) into R16F, per-target blending with `glBlendFunci`), against the picture's own depth through a
  renderbuffer shared with the main target (read only), skipping the pass 1 fragment (depth compare, `invariant gl_Position` makes the two passes agree);
  (3) one fullscreen triangle: nearest layer over the average of the rest, both over the picture (premultiplied, blend ONE, ONE_MINUS_SRC_ALPHA).
  Weight of a layer behind the nearest: alpha * 0.43^(blocks behind it), close to the transmittance ratio the exact blend needs (derivation in the
  class comment). Like vanilla's translucent pass nothing is written into the picture's depth (`depthMask(false)` there). The raw GL state the
  passes change (blend per target, depth func and mask, depth test, blend func, units 4 to 7) is put back to what `GameRenderer` leaves for this
  layer, because `GlStateManager` caches it. If the targets cannot be made (no frame buffer or depth renderbuffer on the main target, OpenGL
  below 4.0, an incomplete target) the sections are drawn far to near with the quads in meshing order, and the 10 s log says so; the completeness
  check runs once when the targets are made, never per frame.
  **Offline comparison** (`tools/verify/oit/oit.c`, real terrain vertex and fragment shaders on the software GL context, sorted painter's
  order as reference; screen-aligned layers 1 block apart at 3, 10, 40, 100 and 200 blocks; stained glass over water, water over glass, ice over
  glass over water, two glasses, two strong 0.9 layers, a weak 0.2 layer over water; rectangles overlap so one, two and three layers occur):
  every two-layer case differs by at most 1 of 255 (rounding), the three-layer case by at most 3 of 255 and 0 pixels over 8 of 255. Plain
  weighted blended OIT (first version, depth weights only) was off by up to 61 of 255 for layers one block apart at every distance (it averages
  them), which is why the nearest layer is taken exactly. Not covered offline: a real atlas, real light maps, fog (fog is in the same shading
  code as the sorted path), two translucent quads at the same depth (z-fighting: both count as nearest, one of them is lost), and what Zink does with
  per-target blending; the 10 s line shows whether the passes ran. Cost: two draws of the translucent quads, a depth blit and a fullscreen
  pass per frame in which translucent sections are visible; about 18 bytes per pixel of targets (37 MB at 1080p).
- **`/nyxelbench` (`ui/Bench`).** Chat command, never sent to the server. For 30 s the camera is a stand-in entity that is not in the
  world (the player does not move, no packet is sent): one full turn on the spot in 10 s, then a straight line at 8 blocks a second,
  6 blocks above the start, in the direction the player looked. Logs fps, frame ms p50 / p99 / worst, terrain GPU ms (avg / p50 / p99),
  drawn / loaded sections and triangles, what the cull shader dropped per frame (facing / frustum / Hi-Z, draw commands) and the settings;
  the same text is appended to `config/nyxel-bench.txt` with the build. Same scene, same path: builds can be compared.
- **Terrain GPU time (`GpuTimer`).** Each terrain draw is bracketed by two `glQueryCounter` timestamps; the GPU copies them into a
  persistently mapped buffer with `glGetQueryBufferObjectui64v(..., QUERY_RESULT_NO_WAIT, offset)` (ARB_query_buffer_object, looked up
  by name) two and three frames later, and they are read four frames after the frame. Nothing is read from the driver; a result that is
  not there yet is skipped. Only runs during the benchmark. Checked on the software context: the copy writes the right values once the
  timestamps are finished (`tools/verify/querybuf.c`); whether Zink finishes them in time was not testable here, which is why the copy
  is asked for twice and the read is four frames late. If the extension is missing the benchmark says so and reports no GPU time.
- **`/nyxelshot` (`ui/Shot`).** Holds the camera and draws the view three times: normal path, then the CPU multi-draw path with cave culling off,
  then the normal path again (5 frames to settle each). The first and third differ only by what moves, which is the noise floor; a pixel
  counts as a real difference when the first and second differ (more than 4/255 in a channel) and the first and third do not. Logs both
  shares and saves `config/nyxel-shots/<time>_normal.png`, `_cpu.png` and `_difference.png` (red where they differ). It reads the pictures
  with `glReadPixels`, which waits for the GPU: three frames, debugging only.
- **Urgent rebuilds (`Terrain.markDirty`, `rebuildNow`).** A change box of at most 4 blocks per axis within 12 blocks of the camera
  makes the sections within 2 blocks of it (that already have a build queued) get meshed on the render thread in `upload()` and installed
  first in the same frame: at most 4 sections and about 2 ms per frame, a section changed by several blocks is built once, the rest
  keep the normal queue (nearest first). A result made before the change is dropped by the existing version check. The rule is
  distance and size, not "caused by the player": the game gives no such flag at this hook. `terrain.urgentChanges`.
- **F3 line.** Sections drawn / loaded, queued, thousands of triangles of the drawn sections (before the GPU drops back-facing groups),
  arena MB used / allocated, mesh threads, which culling runs (GPU frustum + Hi-Z with counted indirect draw, or CPU multi-draw) and
  how many sections the cave flood leaves out. Built only while F3 is open.
- **GL watch (`debug.glWatch`, default off).** Switches the driver's synchronous debug output on at world start and logs each distinct
  GL error message once with the Java stack of the call that made it. The driver calls back; no glGetError is made by this code.
  (Other, older modules still call glGetError: FrameHold, TexCopy, LabelGpu, Hitchless, Gpu program creation.)

- **Cube merging in the GPU mesher (`GpuMesher` shader, `CubeFaces`, `GpuClasses`).** The mesher merges runs of identical flat faces
  itself, so no section is sent to the CPU for it any more. A face is merge-able when it has one quad, its class template is a
  unit-sized axis-aligned rectangle with equal corner colours (decided once in `GpuClasses.register`, flags `F_MERGE`/`F_UONA`) and,
  with shading on, light and shade bits are equal and nothing is translucent in the 3x3 cells around the cell in front of it, which
  makes its four corners equal. Along the run axis (x for faces looking along y or z, z for faces looking along x) the first face of a
  run of merge-able faces with the same class, tint, light and shade writes one quad covering the run (at most 16, the section width);
  the others write nothing. The quad's far corners are moved out and the alpha byte carries the repeat count in the same encoding the
  CPU merge uses, so the vertex and fragment shaders are unchanged. Because the mesher writes into places reserved before it runs, the
  host counts quads with the same rule (`CubeFaces.count`, mirrored line by line from the shader's `mrg`/`same`) and nothing is read back.
  Merging is along one axis only: a flat 16x16 floor becomes 16 quads, not 1. `terrain.cubeMerge`.

Log lines every 10 s: `terrain meshing` (sections with merged cube faces and the quads that left out, GPU quads), `terrain visibility` (flood reach, sections
left out), `terrain cull per frame` (tuples in, facing / frustum / Hi-Z culled, draw commands, mesh queue, waiting snapshots, threads).

Added latency: the counters are read three or so frames late and feed only the log. The flood lags by up to 8 frames only when
ways closed (so it can only show more than needed). Snapshots wait at most a few frames behind nearer sections during a join.
Merging on the CPU costs build-thread time per section. No new waits on the render thread; no value-returning GL calls.

Verification that was possible here
- glslangValidator 15.1: every terrain, LOD and GPU-mesher shader compiles; the cull shader in both variants; terrain and LOD
  programs link. Four runtime-assembled templates in `misc/` (HitchShadow `FS_E`/`FS_P`, Hitchless `GS_MESH`/`FS_BEAM`) do not
  compile on their own because their placeholders are filled at run time; they were not touched.
- GL numeric constants used by the new code checked against the spec (GL_PARAMETER_BUFFER 0x80EE, GL_R32UI 0x8236, GL_RED_INTEGER
  0x8D94, GL_UNSIGNED_INT 0x1405, COPY_READ/WRITE 0x8F36/0x8F37, SHADER_STORAGE 0x90D2, DRAW_INDIRECT 0x8F3F).
- Offline tests (compiled from the shipped sources): the greedy merge over 1,800 random sections (every unit quad covered once,
  nothing outside, one set of attributes per merged quad, repeat counts equal to the extent; 298,637 cells, 0 problems); the flood
  fill against cell-level reachability over 120 random worlds (0 sections missed); `LongMap` against `HashMap` over 2,000,000
  operations (0 mismatches); the merge estimator on a flat floor (320 quads, 40 after) and on a checkerboard of light.
- A software OpenGL 4.5 context (Mesa llvmpipe, `tools/verify`) runs the shipped cull shader: plain and compact variants over
  12 passes (3 modes, two Hi-Z depths) keep exactly the commands a CPU reference keeps (0 mismatches over 6,000 tuples); the
  compacted list holds each kept command once; the facing, frustum and Hi-Z counters equal the reference. `glMultiDrawArraysIndirectCount`
  draws exactly the first N commands the parameter buffer names.
- Build 266: the cave flood fill no longer runs on the render thread. Measured offline it takes 1.5 ms (8 chunks), 5.8 ms (16), 12 ms (24)
  and 22 ms (32), once per section crossing, which was a hitch. It now runs on a low-priority daemon thread ("Nyxel flood") over a copy of
  the section connectivities and is taken over a frame or two later. While the result is older than the camera's section, or a way opened in
  a section the result reached, nothing is culled (a way opening in a section the result did not reach cannot change it), so a late result
  can cost some extra draws but never hides a section. `terrain visibility` logs the sections reached as before.
- Pixel comparison with the real terrain vertex and fragment shaders on that software context: 40 random flat sections in all six
  facings, drawn once as unit quads and once as `Merge` made them, are identical pixel for pixel (nearest, 256x256: 10,485,760
  channel values, 0 differ; mipmapped linear, 64x64: 655,360 values, 0 differ). This covers the CPU merge's repeated tile and its mip selection.
- GPU mesher merging, tested with the real mesher compute shader and the real terrain vertex and fragment shaders on that software
  context (`tools/verify/Gen2.java`, `gm.c`): 48 random sections per seed (terraces, six block classes: plain cubes with random tile
  orientation, a tinted one, an inset one, one with two quads per face, one without smooth lighting; noise in light, shade, tint and
  translucent cells; shading on in every other section), six seeds. The shader's quad count per section and facing equals the host's
  (`CubeFaces`) in all of them; merged and unmerged output draw identical pictures in all six views of every section (nearest 256x256:
  75,497,472 values per seed, 0 differ; mipmapped 64x64: 4,718,592 values, 0 differ). About 31 % fewer quads in these noisy worlds.
  The test was checked to fail: moving a run's far corners by one block, an off-by-one repeat count, swapping u and v, and dropping the
  shade, light or tint comparison from the rule each made it report mismatches.
- `./gradlew assemble` could not run here: the project pins a JDK 25 daemon, and with that pin removed in a scratch copy the build still stops
  because the proxy refuses the Fabric/Ornithe plugin repositories. It has not been built in this environment. javac against the game sources reports only missing
  library classes (LWJGL, fastutil, mixin, Mojang libraries) in the changed files.

Picture parity (section C) - what is and is not established
- Merged quads use the encoding the CPU merge always produced, and the tests above show the merge keeps coverage and attributes. The
  mesher test uses templates built to the same layout as the game's; the game's own block models (`classOf`) were not available to it.
- Not established, because it needs the running game: screenshots or pixel comparisons for fluids, smooth lighting/AO, biome tint at
  chunk borders, translucency sorting, cutout/mipped layers, block entities, joins and world switches, teleport, block changes,
  unload/reload, arena-full retry, and fog/LOD seams. The things to look at after this build: a flat floor and a wall lit by
  torches (AO edges where runs of faces merge), water next to a cave wall, and a cave entrance while walking toward it
  (cave culling must never show a hole; `terrain.cullCaves=false` shows whether a hole comes from it).

Still behind Sodium / not done
- GPU merging is along one axis (runs up to 16); the CPU path's two-axis merge is no longer used for cubes. A flat floor costs 16 quads per
  section instead of 1.
- Entity lane and light engine targets (render time halved, under 50 ms per 10 s) are not measured.
- Frame times after a join (33 ms) are bounded by budgets (uploads, snapshots, copies per pass), not measured.

## nyxel_278: every setting in the game

The in-game settings screen (Options → Video Settings, which Nyxel replaces) now has a page called **Advanced** (`ui/AdvancedPage`) that holds one control for every `ApexConfig` switch and number that the other pages did not show: about 110 of them, grouped as terrain, entities and culling, block entities and items, particles, text and name tags, frame pacing, graphics driver and loading, and sound. That includes the newest ones (`terrain.oit`, `terrain.fastFluid`, `anim.visibleOnly`, `entity.legion`'s companions), so a picture problem can be traced to one feature from the screen, without editing `config/nyxel.properties`.

- Each control is bound to its `ApexConfig` field by name. If a name is wrong the page fails to build and is left out with a log line, rather than showing a button that does nothing.
- Numbers that must stay in order keep it: the NPC medium distance is never below the full distance, load governor level 2 is at least 0.5 ms above level 1.
- Settings that are read once at start (graphics driver path, GL error watch, assumed bindings, PNG, skin and resource loading, compact block states, sound auto reload) carry the "restart needed" mark; the fast liquid mesher carries "renderer reload". All others take effect at once.
- Every change is saved to `config/nyxel.properties` through `ApexConfig.apply()`, as on the other pages. The search box at the top of the screen searches this page too.
- Checked by script: every public static field of `ApexConfig` is either used by one of the pages or bound by name on this one.

## nyxel_279: the driver check no longer takes over the view

Cause of "the world looks rippy and then I freeze in place and can't move" (277/278 and earlier, found in the 276 log: `driver: measuring the zink path for 20 s (the view is held still meanwhile…)`): the first start with `gl.driver=auto` (and again for the second path) made a stand-in entity the camera for 20 s so that the frames were timed on a fixed view. The player's view and mouse did nothing for those 20 s, while Hitchless kept turning its picture by the raw mouse motion, which showed as stretched, torn terrain edges.

`misc/DriverCheck` now takes nothing over. It times only frames in which the player's own view is standing still (same position, yaw and pitch as the last frame, no screen open, unchanged for 1 s), adds them up until 15 s are timed, and pauses at every movement, turn or menu. The 2 s look at the sky is gone (the score never used it; the stored "empty sky" value is 0). If the view does not stand still for 15 s in 10 minutes, the check is dropped for that start and tried again at the next one. The score is the same (frame time plus a quarter of its p99), and so are `config/nyxel-driver.properties` and the choice of the lowest score. Log lines: `driver: measuring the … path in frames where your view stands still (15 s in all); nothing is held or changed`, then the result line without the sky value.

## nyxel_280

- **Driver check could never finish (DriverPath).** The saved signature was the GL renderer string, which differs between the paths
  themselves (Zink vs. radeonsi). Every start that switched path wiped the other paths' scores, so `gl.driver=auto` kept measuring and
  changed driver at every start. Each path now keeps its own signature; scores are only dropped when that path's driver changes
  (Mesa update, new GPU). A new Nyxel build no longer wipes the scores either (it only clears failures).
- **Driver check measured the frame cap, not the driver (DriverCheck, Pacer).** With the refresh lock every path showed ~13.3 ms
  at 75 Hz, so the pick was noise. `Pacer.waitedNs` totals the limiter/refresh-lock waits; the check subtracts them and scores the
  frame's own work. Old scores (format 1) are discarded once.
- **Hitchless turned the picture with the raw mouse when the mouse turned nothing (Hitchless).** A frame is only turnable when the
  camera is the player; another camera (276 driver check, /nyxelshot, bench, spectating) is shown as drawn. This was the ripple.
- **Random cubes missing / flickering (GpuMesher, Terrain.addTwin).** The GPU mesher's barrier ran only at the end of the upload
  pass, and a full batch (24 sections) triggered a second dispatch in the same pass that cleared the atomic face counters and
  overwrote the cell buffer while the first dispatch's writes were still in flight. Counters not at zero made the shader drop the
  faces past each facing's reserved count, in GPU order: random full cubes missing, different after every rebuild. Now the barrier
  follows the dispatch at once and there is one dispatch per pass (a 25th GPU section waits for the next frame).
- **GPU cubes refused (arena > 60 %)**: the section keeps its old mesh and is rebuilt on the CPU, instead of being shown without
  its cubes for a frame or more.
- **Cave culling toggling (Terrain.dirty).** Every change (the game reports light changes the same way) reset the section to
  "all ways open", which made the flood result stale: everything drawn, then culled again when the next flood finished
  (F3 304k/310k back and forth, tuples rebuilt each time). Opened ways are now detected when the new mesh is installed.
- **The real cause of the missing cubes (Terrain.addTwin).** Every GPU-meshed section kept a reference to the same scratch
  arrays (gpuFirst/gpuCount) as its draw ranges, so all of them drew with the counts of the section added last. Confirmed in game:
  turning GPU meshing off removed the holes at once. Each twin now gets its own copies.

## nyxel_281

From the 280 FastProf run in a Hypixel lobby (zink, Mesa GL thread on, 176 fps average, p99 37.7 ms, fps falling from 261 to 131):
- **28 % of the render thread: interpolated sprite animations.** `TextureAtlasSprite.animatePrismarine` (resource-pack animations
  with `interpolate`) blends on the CPU and uploads every tick; a glTexSubImage2D from client memory makes Mesa's GL thread drain.
  New `AnimUpload`: the pixels go into a persistent mapped ring (`PersistRing`, 16 MB) and the texture call reads them as a pixel
  unpack buffer (an offset, queued like a draw). Used for the interpolated path (new redirect in `AnimSpriteMixin`) and for the
  normal frame-change upload when the GPU frame copy cannot be used. Texture parameters set as TextureUtil sets them.
- **8.5 %: `glClearBufferData` in GpuMesher.flush** (not queued by the GL thread). Counters zeroed by a 576-byte glBufferSubData.
- **4.8 % glIsEnabled from GuiEngine.begin + the "state mirror differed" warning every second.** Oit put the blend state back with a
  fixed raw (770, 771, 1, 0); it now restores exactly the state the mirror held when the layer started (blend, factors, depth
  function and mask, active unit).
- **gl.driver=auto no longer switches drivers.** It keeps the driver the game was launched with; the three-start comparison is
  `gl.driver=measure` (Advanced page: Auto / Native / Zink / Measure).

## nyxel_282

281 run: 229 fps average (176 on 280), p99 27.5 ms (37.7), long "tick" frames 11 (268). What still made Mesa's GL thread drain:
- **22.5 %: `glClearBufferData` of the draw count in Terrain.cull**, every frame. Now a 64-byte glBufferSubData of zeros.
- **19 %: the lightmap's DynamicTexture upload** (`TextureUtil.uploadTexture`) and **6.5 %: the compass sprite** (its own
  `TextureUtil.upload`). Both go through `AnimUpload` (mapped unpack buffer) by HEAD injections on `TextureUtil.upload([[IIIIIZZ)V`
  and `uploadTexture(I[III)V` while a world is shown; resource loading keeps the vanilla path.
- **2.4 %: glGetError polls** (FrameLean.skipErrorPoll): every 1024th call instead of every 64th.

## nyxel_283

"300 fps but it looks like 15", the same with Hitchless off. The 282 profile had Legion waiting at 15 % of the render thread for
frame fences eight frames back: the game ran eight and more frames ahead of the GPU, so the picture lagged that far behind input.
- **At most two frames ahead** (`pacer.framesAhead2`, on): at the end of each frame the render thread waits until the GPU has finished
  the previous one (`FrameFence.awaitPreviousFrame`). Advanced page toggle.
- **Matrix mirror / site memo**: driver checks every 4096th/8192th answer (first 64), viewport memo keeps 16 uses per frame and asks
  every 256th frame (4 % + 2.6 % of the render thread were glGetFloatv/glGetIntegerv drains).
- **Hitchless timing line** every 10 s: frames handed over vs shown, and per shown frame the wait for the game's copy, draw + swap,
  GPU wait, and the work after (flow, voxel upload, checks).
- **`/nyxelab`**: the `/nyxelbench` path (6 s turn, 14 s line) once per variant, 8 runs, about 3 minutes: as configured; GPU culling off
  (CPU multi-draw); OIT off; distant terrain off; cave culling off; block-entity visibility culling off; frames-ahead cap off; as
  configured again (noise floor). Summary with fps change and p99 per variant in the log and `config/nyxel-bench.txt`; settings are
  put back afterwards.
- Code comparison with Celeritas (256 tree): Celeritas draws terrain with CPU graph culling and plain multi-draws, no compute.
  Nyxel's GPU path per frame: cull dispatch + barrier per layer (two for solid), a depth copy in the middle of the frame, the Hi-Z
  reduction (one dispatch + barrier per level), a visibility copy. Under Zink every compute dispatch ends the render pass, so the
  colour and depth targets are stored and loaded again each time; that matches a GPU at 46 % busy and 1 GHz that is still frames
  behind. The A/B run measures it.

## nyxel_284

The first `/nyxelab` gave 50 fps in every variant, even with 7k triangles: the bench, the overlay's fps and the driver check were fed
from `GameGui.render` TAIL, which the HUD hold cancels on paste frames, so they ran at the HUD's ~60 Hz and measured that (the
"52 fps" of the overlay too). `Overlay.tick()` now runs every frame (also from the HUD hold's paste path). Valid from that run: terrain
GPU time 3.2 ms with OIT, 2.3 ms with sorting (OIT costs ~0.9 ms); GPU culling off drew 2.4M instead of 0.55M triangles for +0.2 ms.
- **285**: `/nyxelab short`: 8 s per run, about 1.5 minutes (Hypixel moves idle players out of the lobby).

## nyxel_286

First valid `/nyxelab short` (285, Hypixel lobby, 229 fps as configured, noise 0 %): OIT off +25 %, GPU culling off +10 %, distant
terrain off +11 %, cave culling off +6 %, frames-ahead cap off -6 % fps and p99 30 ms (cap stays).
- **OIT limited to its screen area**: `Terrain.oitRect` projects the drawn translucent sections' boxes; `Oit.draw` runs the depth blit,
  clears, both passes and the composite under a scissor rectangle (full screen when a box reaches behind the camera; skipped when
  the area is empty).
- **Path tuner** (`Terrain.pathTune`): every 30 s GPU culling and the CPU multi-draw are timed 2 s each in the same scene and the
  faster is kept (logged on change); held while a bench runs.

## nyxel_287

- **Distant terrain, CPU** (`Store.any`): per-level counts of stored chunks under every tile of levels 1-7, so an empty tile answers
  with one lookup instead of scanning up to 256 chunks; the 261 and 282 profiles had `Lod.collect -> rebuildTiles -> Store.any` as the
  whole distant-terrain cost.
- **Still cache diagnosis**: the GL state slot that keeps a sign or a layer off its display list is logged once per slot (signs were
  25 % of the render thread in the Duels lobby, drawn normally after "state mismatch").

## nyxel_288

- **Signs (and every still-cache shape) keyed by the surrounding GL state** (`GlMirror.stateHash`): a sign met under a few different
  states gets one list per state instead of "state mismatch, drawn normally" every frame. A guard switches the state key off when
  it records more than half as often as it replays (a slot that changes every frame).

## nyxel_289

288 profile (Hypixel lobby): 218 fps, 1 % low 72 (42 on 282), p99 13.9 ms (23.8); render-thread work 2.1 ms. Half of the render
thread now waits in `FrameFence.awaitPreviousFrame`: the GPU is the limit (terrain 3.7 ms of GPU time in the bench). Hitchless shows
almost every frame again (timing line: 3.3-6 ms waiting for the game's copy, i.e. the GPU). The path tuner picks the CPU multi-draw here.
- **Solid and translucent layers drawn by a program without `discard`** (`Shaders.FRAGMENT_SOLID`, `Terrain.choose`): a shader that
  can discard forces late depth testing, so every hidden solid fragment was shaded. Cutout layers keep the discard program.

## nyxel_290

- **No order-independent passes when only sheets are in view** (`Mesh.sheet`, `Sect.transSheet`): a section whose translucent quads
  all face along one axis and lie within one block along it (water and ice surfaces) blends exactly in far-to-near section order
  with back faces culled. When every drawn translucent section is a sheet, the frame draws them sorted instead of through Oit
  (1.1 ms of GPU time in the lobby with water over most of the screen). Stained glass, water sides and the like keep OIT.
- **`/nyxelab` interleaved**: base, variant, base, variant, ..., base (13 runs; short: 6 s each, about 1.5 minutes). Each variant is
  compared with the two configured runs next to it, with the half-spread of those two as its error, so a lobby that changes
  over the minutes does not show up as a difference.

## nyxel_291

Interleaved `/nyxelab short` on 290 (lobby, 182 fps as configured, base runs 170-193): OIT off +22 % (+-0), cave culling off +21 %
(+-0), block-entity visibility culling off +26 % (+-3), GPU culling off +6 %, distant terrain off -3 %, frames-ahead cap off -5 % and
p99 24 ms. FastProf 290: 273 fps, 1 % low 88, p99 11.3 ms; the render thread waits for the GPU 57 % of the time.
- **Cave culling**: a camera section change no longer marks the flood result stale (it stays in use until the new one is applied),
  so moving does not draw everything for a frame or two and rebuild the GPU lists twice per section.
- **Block-entity culling with hysteresis**: a section's block entities are left out only after 20 frames hidden, back at once.
- **Sheets outside OIT**: water/ice sections are drawn plainly far to near first; only the other translucent sections go through Oit.

## nyxel_292

- **Indexed quads** (`Indexed`): one shared element buffer (0 1 2 0 2 3 per quad, bound to the terrain VAO, grown on demand); the CPU
  path draws with `nglMultiDrawElementsBaseVertex` (base vertex = first quad * 4), the GPU path's cull shader writes
  DrawElementsIndirect commands (20 bytes) for `glMultiDrawElementsIndirect(Count)`. The vertex shader reads `uIndexed`
  (q = id >> 2, c = id & 3); translucent and OIT draws stay on 6 vertices per quad. Entry points not declared by the LWJGL 2 API are
  looked up by name; without them nothing changes.
- **Lean GPU culling** (cull mode 3): frustum and facing in one pass per layer, no depth copy, no pyramid, no second pass; writes
  the visibility stamps like phase 1.
- **Path tuner with three paths**: pyramid GPU, lean GPU, CPU; the faster GPU path is kept, the CPU path only when >15 % faster than both.
- `/nyxelab` gains "lean GPU culling (no depth pyramid)".

## nyxel_293

292 bench (interleaved, lobby, 200 fps as configured): cave culling and block-entity culling now help (-5 % when off), distant terrain
helps (-13 % off), frames-ahead cap -24 % off; OIT still +19 % off; GPU culling off +10 %; lean +1 % over the pyramid. In play the tuner
measured pyramid 12.1 / lean 9.2 / CPU 6.3 ms and kept the CPU path. The state-keyed still cache recorded 4095 times, replayed 0.
- **`GpuPasses`**: GPU timestamps at the boundaries of the frame's parts (before the world, opaque terrain, translucent terrain, rest of
  the world, entities, particles, hand, GUI/hand-over), read four frames late from a mapped query buffer; logged every 10 s as
  "GPU per frame (...)". Part times include gaps in which the GPU waited for work.
- **Tuner without bias**: the fastest path is kept (the CPU path was faster and steadier in the lobby).
- **Still cache**: when the state key is given up, the mirror slots that changed between two draws of the same shape are logged.

## nyxel_294

293 lobby log: GPU per frame about 3.2 ms at about 300 fps (the GPU is close to busy the whole frame): before the world 0.9-1.3,
opaque terrain 0.5-0.6, translucent 0.0-0.5, rest of the world 0.9-1.3, entities 0.04, particles 0.00, hand 0.02, GUI/hand-over 0.5-0.6.
Terrain is a third of it; most of the time is outside the parts that were named. The still cache gave the state key up after
1471 recordings / 2624 replays; the slots that changed between two draws of the same sign were GlStateManager's colour r, g, b
(about 1430 times each in 4096 draws), the blend factor 37 times, a texture binding 3 times.
- **Colour-independent still lists**: `GlMirror` finds the colour slots (sets a known colour through GlStateManager, sees which
  slots take it, puts everything back) and leaves them out of `same`, `stateHash`, `firstDifference`. `StillCache.start` marks the
  colour unknown (NaN, so every color4f inside reaches the list); at the end a list without colour calls gives the mirror its colour
  back and writes no colour on replay, a list with colour calls writes its last colour (mirror, Legion's copy, the font batcher).
- **`GpuPasses` with the game's sections**: Profiler.swap on the render thread marks the GPU time (sky, clouds, terrain_setup,
  updatechunks, outline, destroyProgress, weather, gui, ...); the fixed parts (terrain layers, distant terrain, entities, particles,
  hand) are not split by sections inside them. The log lists the parts largest first.

## nyxel_295

- **Translucency into the right target**: with Hitchless's overscan the world is drawn into the larger overscan target, but `Oit`
  took the depth from the game's render target (stale, screen-sized), shared that target's depth renderbuffer for the far layers and
  composited onto it; the overscan centre copied into the game's target at the hand then overwrote the composite. The log showed it:
  overscan 1342x1086, translucency targets 1280x1024. `Oit.draw` now uses the overscan target (its fbo, depth renderbuffer and size)
  while overscan is active, the game's target otherwise. The OIT cost the GPU paid for nothing (+19 % with it off in the 292 bench)
  now produces the picture.
- **Uploads before the frame's first draw**: `Renderer.preFrame` at GameRenderer.render(IFJ) HEAD runs the terrain's upload pass
  (arena copies, the GPU mesher's dispatch) and the distant terrain's uploads before the clear. At the solid layer they came after the
  sky and clouds: on Zink every copy or dispatch inside a render pass stores and reloads the target. The solid layer still uploads
  when preFrame did not run this frame.

## nyxel_296

- **World pass straight into the hand-over slot**: `Overscan.begin` asks `Hitchless.directWorld` for this frame's slot world picture
  (RGBA8 colour texture + depth texture in the game's depth format, overscan size) and binds that instead of its own target. At the
  hand `capture` skips both full copies (colour and depth) into the slot; `Overscan.end` copies the centre into the game's target
  from it as before. Falls back to the own target when no slot is free, the size differs or there is no depth texture
  (frame.hitchlessDirectWorld, on).
- **OIT with a depth texture**: the far-layer target attaches the world target's depth as a renderbuffer or a texture; the slots rotate,
  so the attachment follows each frame and each depth is checked complete only once (no per-frame status query).
- **FrameHold**: its copy no longer is rebuilt when the target framebuffer changes (only on size or depth format).

## nyxel_297

Comparison with Celeritas (same scene, frame structure on Zink, where a compute dispatch, buffer copy, clear-by-copy or framebuffer
switch inside the drawing ends the render pass and stores/reloads colour and depth):
- Celeritas: opaque terrain = CPU-culled glMultiDrawElementsBaseVertex per region and pass, no compute, nothing between its draws;
  translucent sorted and drawn in the same pass.
- Nyxel 296 lean path: per opaque layer a counter zeroing (copy), a cull dispatch, a barrier; after the solid layer two copies
  (counters, visibility stamps); staging flush copies at the first layer: 8+ breaks inside the terrain alone (pyramid path 20+). The
  tuner measured lean 11.2 / CPU 7.7 ms per frame, consistent with that.
- **297**: `Terrain.preCull` runs the three opaque layers' culling at GameRenderer.render's frustum point (camera set up, nothing drawn,
  no render pass open): one zeroing of three counter blocks (256 bytes apart), three dispatches, one copy each for counters and
  stamps, the staging flush. The terrain frame step (`Renderer.setup`) moves there too (setupRender skips it), so culling sees this
  frame's sections and flood. The layers then only draw (glMultiDraw*IndirectCount with the count at layer * 256); they check
  that the view-projection and camera are bit-identical to the culled ones and otherwise cull as before (counted in the tuner line).
- The tuner chooses between the two GPU paths only; lean is the default. The bench variant is now "pyramid instead of lean".

## nyxel_298

Second comparison with Celeritas (render-pass ends inside the frame on Zink, lobby frame, lean GPU path):
| part | Celeritas | 297 | 298 |
|---|---|---|---|
| opaque terrain | 0 | 0 (culled before the frame) | 0 |
| translucent terrain | 0 (CPU-sorted, same pass) | 4 (OIT: 3 target switches, 1 depth copy) | 0 (GPU-sorted, same pass) |
| hand-over | 1 (present copy) | 3 (centre colour, centre depth, present copy) | 2 (centre colour, present copy) |
- **`Shaders.TSORT` / `Terrain.preSort`**: before the frame, the translucent sections in view (far to near on the CPU, as before)
  get their quads bitonic-sorted back to front on the GPU, one work group per section (centre distance, up to 2048 quads in shared
  memory; larger sections keep mesh order), written as indices of 4-vertex quads into one buffer. The translucent layer is one
  glDrawElements in the frame's pass. Used when the layer's camera and view-projection are the ones sorted with; otherwise the
  previous path (OIT or far to near). terrain.gpuSortTranslucent, on.
- **Overscan centre without depth**: at the depth clear before the hand only the colour is copied (the depth is cleared right after).

## nyxel_299

Reviewed against Sodium's 26.3 renderer (CaffeineMC/sodium, MC 26.3: DefaultChunkRenderer, RenderSectionManager, OcclusionCuller,
translucent_sorting). Holes found and closed:
- **Fog occlusion** (Sodium `useFogOcclusion`, on by default there): sections whose nearest point is past the distance at which the
  terrain fog is opaque are not drawn (linear: the end; exp: 5.55 / density; exp2: 2.36 / density; 2 blocks to spare). In the cull
  shader (`uFogCull2`) and for the translucent list. The fog is taken from the last frame's solid layer while the camera stays in the
  same medium and blindness has not changed; otherwise off for that frame. terrain.fogOcclusion.
- **Sorting on triggers, not every frame** (Sodium re-sorts only when GFNI triggers a section): sorted indices are kept per section at
  its own quads (quad q at q * 6 in one index buffer sized to the arena). A section is sorted when new, rebuilt, moved by compaction or
  the arena grew; re-sorted when the camera moved more than 0.1 + 2 % of its distance (0.5 for sheets) since, within 262 144 quads a
  frame. The layer draws with glMultiDrawElementsBaseVertex, one range per section, far to near.
- **Larger sections sorted**: one uint per quad in shared memory (20 bits of distance at 1/512 block, 12 bits of place): 4096 quads per
  section (was 2048).
- **Lean path only** (terrain.leanOnly): the depth pyramid's mid-frame copy and passes (about 20 render-pass ends) are no longer timed or
  chosen; it stays a bench variant.
Kept: the colour copy of the screen's centre at the hand (frame-turning needs the world picture without the hand; 166 showed that
swapping the game target's attachment loses frames).

## nyxel_300

Sodium 26.3 feature list (mixins and chunk renderer) set against Nyxel; what was missing:
| Sodium 26.3 | Nyxel before | 300 |
|---|---|---|
| one cutout pass (SOLID / CUTOUT / TRANSLUCENT) | CUTOUT_MIPPED and CUTOUT culled and drawn apart | merged: CUTOUT tuples go with CUTOUT_MIPPED, marked by the command's base instance (instanced attribute 0), sampled at level 0 (what pushFilter(false,false) gave) |
| sky not drawn while the camera is in a fluid (MC-152504, needed with fog occlusion) | sky drawn: would show through fog-culled sections | sky skipped in water, lava, blindness (with fog occlusion) |
| shadow fast path | one tessellator draw per entity shadow | `ShadowBatch`: vanilla's quads, alpha and UVs, one draw per entity pass |
| fog occlusion, trigger-based translucent sorting, shared quad index buffer, section-visibility entity and block-entity culling, animated-sprite visibility, fast font/particle/model vertex paths, cloud geometry cache | 299, 292, 273, Legion, FontBatch, ParticleEngine, CloudLists | present |
Not carried over: Sodium's BufferBuilder intrinsics (the 1.8.9 tessellator users left are GUI and a few overlays), animated-sprite tracking for every sprite (Nyxel gates water and lava; fire, portal and the rest can be on entities and items).
Settings: terrain.mergeCutout, entity.shadowBatch (on).

## nyxel_301

Nvidium (NVIDIA mesh-shader renderer) set against Nyxel. Its mesh and task shaders (GL_NV_mesh_shader) do not exist on AMD or under Zink
(no OpenGL mesh-shader extension there), so what is carried over is its culling design, done with draws and compute available here:
- **Temporal occlusion test** (`Shaders.OCC_VERTEX/OCC_FRAGMENT`, `Terrain.occlusionTest`): after the opaque terrain, every slot's box
  (grown by 0.25) is drawn instanced with depth test LEQUAL against the frame's depth, colour and depth writes off, early fragment
  tests; a passing fragment stamps the slot with the frame. The next frame's lean cull leaves out a section that was in the frustum
  last frame and got no stamp, unless its centre is within 24 blocks. Draws in the frame's own pass: no render-pass end (the depth
  pyramid needed about 20). A frame without the test (frame hold, beam) turns occlusion off for the frame after; the stamps buffer
  is cleared when the slots grow. Counted in the "Hi-Z culled" figure of the terrain cull log line. terrain.occlusionTest.
- **Entities and block entities** follow the test's stamps (behind walls too) when it ran the frame before; otherwise the frustum stamps.
Other renderers: Sodium 26.3 (299/300), Celeritas (297/298); VulkanMod's Vulkan backend has no counterpart in a GL mod (Zink is the
Vulkan path here); Distant Horizons / Voxy-style far terrain is `lod`.

## nyxel_302

301 run (FastProf, 180 s, fps limit 260): 257 fps average, p50 3.4 ms, p99 10.4 ms, 1 % low 96; render thread 43 % of a core, 59 % of
its samples waiting for the frame before (FrameFence), GPU 53 % busy at 824 MHz average. A SIGSEGV in libgallium about a second after a
world change.
- **Occlusion test reads only uploaded origins**: right after a world change the origins can lag the slots (staging ring full); 301 drew
  slotTop boxes and read past the end of the origin buffer. Now min(slotTop, slots of the last successful origin upload), and none while
  the origins are dirty. The counters' stats buffer starts zeroed (the lean path never writes its first word: 61934 "draw commands").
- **Diagnostics off by default** (debug.diagnostics): GPU timing per part (16+ timestamps and query copies a frame) and the built-frame
  check (a built frame, a compare and a read-back every 3 s on the present thread). The beam check runs every 3 s for its first six
  checks, then every 30 s.
- **Fewer driver round trips**: the terrain debug text at most 4 times a second (1.3 % of the render thread with F3 or the settings
  page open), glGetString on the settings page and in F3 asked once.

## nyxel_303

Compared with the Celeritas build (256, about 2000 fps in the user's runs): the frame loop differs by one wait. 283 added "at most two
frames ahead" (wait in afterPresent for the frame before the last). Two frames per submit-to-finish time (Mesa GL thread, Zink's
driver thread, GPU, fence: about 8 ms here) is 250 fps, which is what 301 ran at, with the game thread waiting in 59 % of its samples
and the GPU idle half the time (53 % busy, so it also stayed at 824 MHz). 256 had no limit.
- **`FrameFence.limitQueue`**: the ends of the last 16 frames with their times; the game waits only while the oldest unfinished frame
  ended more than 10 ms ago or more than 7 are unfinished (Legion's ring is 8 deep). Short frames overlap as before 283; the picture is
  still never more than 10 ms behind the input. Setting "Frame queue limit" (framesAhead2).

## nyxel_304

303's deeper frame queue reverted: the frame rate stayed at 200-300 and the screen looked like 30 fps (Hitchless's 6 hand-over slots:
frames finished in bursts, most were never shown). The two-frame wait was not what holds the in-house terrain engine below the Celeritas
build. Size check: the 256 build carried about 29 000 lines of Celeritas/Embeddium renderer code (282 files: region storage, section
graph occlusion, compile pipeline, sorting); the in-house engine is about 6 800 lines.

## nyxel_305

/nyxelab runs whole parts of the frame out first (bench only, restored after): terrain not drawn (terrain, distant terrain and their
culling), entities and block entities not drawn, HUD hidden; then distant terrain off, hidden-chunk test off, GPU translucent sort off,
frames-ahead cap off, GPU culling off, cave culling off. Each against the runs as configured on both sides of it.

## nyxel_306

305 bench before the crash: as configured 243 fps, terrain not drawn 749 fps: the terrain engine costs about two thirds of the frame.
The crash: libgallium at the same address as in 301, both times right after Mesa's "zink: PERF WARNING! > 100 copy boxes".
- **Cause found in Zink's source** (zink_resource.c, zink_resource_copy_box_add / copies_reset): the range of every buffer copy into a
  buffer is kept on that buffer until it is idle in no batch at all; a buffer drawn from every frame never is. Every section install
  (staging copy into the mesh buffer, sub-upload into the page buffer), every compaction move and every distant-terrain upload added
  ranges for the whole session, each new copy was compared with all of them (the driver's cost per upload kept growing), and the list
  grew without end.
- **Compute copies instead** (`GpuCopy`, `Arena.flushCopies`): mesh and page writes go into the upload ring without a copy and are moved by
  one dispatch per source and destination (job list in a buffer re-created each time); compaction moves likewise; distant-terrain uploads
  gathered into one fresh buffer per frame and moved the same way. Flushed at the end of the upload pass, before culling, before a
  compaction move, before the mesh buffer grows and at the frame tick. Falls back to buffer copies if the compute copy fails.

## nyxel_307

Code comparison with Celeritas (256's embeddium tree) for each terrain part, with the 305 log's numbers:
| part | Celeritas | Nyxel | 307 |
|---|---|---|---|
| occlusion | CPU section-graph search only | CPU flood + a box per section rasterized every frame (4953 boxes) | boxes within 48 blocks not rasterized (they covered most of the screen and are never culled) |
| translucent | CPU partition-tree sort, index upload, drawn in the pass, no fallback | GPU sort; 137 of 600 frames failed the bit-exact camera check and drew 687 sections through OIT (2 more passes, 4 render-pass ends) | camera check within float error |
| distant terrain | none | LOD meshes, its fog stretch (fog occlusion at 2050 blocks, so off) | unchanged; measured by the bench variant |
| culling | CPU frustum + cached per-region lists, multi-draw per region | CPU flood, tuples, 3 compute dispatches before the frame, indirect count draws | unchanged (counts of mid-frame re-culls now logged) |
| uploads | staging copies merged, per-region arenas | one arena, every copy tracked by Zink for the session | compute copies (306) |

## nyxel_308

- **Distant terrain off by default** (lod.enabled; configs from before are switched off once, configVersion 3). Celeritas has none: its
  draws, CPU culling, meshing and disk threads and the fog stretch (which kept fog occlusion from applying) are gone unless turned on.
- **Frame-turning pass-through** (frame.hitchlessPassThrough): after 2 s with every game frame shorter than half a refresh, the world copy
  at the hand and the overscan (with its centre copy) are skipped and the present thread shows each frame as it is: the one copy left is
  the hand-over a game without frame-turning makes too. Any frame longer than three quarters of a refresh ends it at once.

## nyxel_309 — the frame pipeline of builds 22-23 again

As nyxel_145 described it: the game thread draws and swaps itself, Mesa's GL thread and Zink's threaded context queue for the driver,
Cadence spreads the deferrable work. Defaults now: frame.hitchless false (no present thread, hand-over copies, world copy, overscan,
built frames), pacer.framesAhead2 false (the 283 wait), pacer.refreshLock false (151's pacing at an unlimited limit). Configs written
before are switched once (configVersion 4). Mailbox presentation stays (147: the default mode waits for the refresh on X11).
Everything else (terrain engine, Legion, caches, culling, budgets) unchanged; distant terrain stays off (308).

## nyxel_310

NPCs missing in 309: since 307 the occlusion test does not draw the boxes of sections within 48 blocks, so those sections never got a
stamp, and the entity visibility read from the occlusion stamps (301) culled everything in them. Entities and block entities follow the
frustum/cave stamps again (as before 301); the terrain's own occlusion culling is unchanged (it never culls within 48 blocks).

## nyxel_311

/nyxelab covers the parts only the in-house engine has, next to Celeritas (256): terrain/entities/HUD left out, hidden-chunk test off,
GPU translucent sort off, merged faces drawn plain (Terrain.benchPlain: the vertex shader skips the merge path and its two extra
fetches, the fragment shader the gradient lookup; the picture is wrong for that run), GPU mesher off, frames-ahead cap on, GPU culling
off, cave culling off.

## nyxel_312 — light engine stops re-meshing unchanged sections

The 311 Housing log showed 2000–4000 section rebuilds per 10 s while standing still, about 1 M GPU-meshed quads per 10 s, and
the light engine never idle (0 positions skipped as already right, backlog growing ~100 per 10 s). Causes and fixes:

- Every light write marked its section, including cells a round cleared and filled back to the same value. The engine now
  records each cell's value before the round's first write and, at the end of the round, marks only sections whose cells
  really differ.
- The "already right" test only ran while the engine was idle, and the game's random light checks kept it busy for good.
  Positions queued during a round are now tested when they move into the next round; repeats of a waiting position are dropped.
- Light hand-overs no longer take the "urgent nearby change" path (meshing on the render thread in the same frame).
- New log line "terrain rebuilds queued: … by block changes, … by light changes, … by chunks arriving, neighbours or detail
  changes"; the light engine line reports cell writes, cells different at the end and sections sent to re-mesh.

## nyxel_313 — the terrain's per-frame work, set against the Celeritas build (22)

Celeritas draws near sections first, walks its section graph only away from the camera, and does nothing per frame that is not a draw
while the view stands still. What 312 did on top, and what 313 changes (no switches, nothing turned off):

- **Near first** (`Shaders.cull`, `Terrain.drawIndirectAt`): the cull pass kept commands in the order the GPU happened to run it, so
  far sections were often drawn before the near ones in front of them and their pixels were shaded for nothing. Kept commands now go
  into eight distance bands (band = distance of the section's centre, 8 over the render distance); each layer is eight counted
  indirect draws, nearest band first. The command buffer is eight times as long (GPU-only memory).
- **Flood only away from the camera** (`Visibility.flood`): a step back towards the camera's section on an axis is not taken (a line
  of sight never turns round), with one section of slack for the third-person camera and for a result that is one section old.
  Checked against the old fill on random worlds: never reaches more, reaches about a fifth less, and misses no
  section a straight ray from the camera's section or an open neighbour passes through.
- **Box test at most every 4 ms** (`Terrain.occlusionTest`): below 250 fps it runs every frame as before; above, the frames between
  two tests use marks the cull pass keeps in the stamp buffer (a section the last test found hidden stays out while it stays in the
  frustum, and comes back with the first test that sees its box, or at once when it leaves the frustum or comes within 48 blocks).
- **Stamp read-back at most every 4 ms** (`Terrain.copyVisibility`): the copy for entity and block-entity culling, and with it the
  per-frame read of every slot from mapped GPU memory.
- **Tuples at most every third frame for plain installs** (`Terrain.gpuPrep`): a finished mesh used to rebuild and upload every
  layer's tuples in the same frame; released pages and slots stay untouched for four frames, so two frames' delay is safe. Urgent
  (next to the player) installs and flood changes still rebuild at once.
- **Compaction every 50 ms** instead of every eighth frame (250 passes a second at 2000 fps, each move a full tuple rebuild).
- **Translucent list from the sections that have translucent quads** (`Terrain.preSort0`), not a pass over every live section.
- **Column scan**: a sixteenth of the window per frame while frames are shorter than 4 ms (was a quarter: two world look-ups per
  column, about 300 a frame at 16 chunks).

Not measured here (no game in the build environment): the frame rate against 22.
