# Proof tools and vanilla oracle: review request

Branch `claude/proof-tools`, from `main` at 659c6d9. `tools/gate.sh full`: ok on every commit. **Not verified: nothing here was launched in game** (no display or GPU in this container). Every tool below compiles and passes the gate; none has been run against a live world.

## 1. gl.thread default (from the attached v22_1)
`gl/GlThread.java:775` reads `"true".equalsIgnoreCase(p.getProperty("gl.thread", "false").trim())`, inside the block at 764-776. The comment at 764 says `-Dnyxel.glthread=true`, `gl.thread=true` or `frame.pipeline=glthread` turn it **on**. Default is **false**, so the GL thread was off unless enabled. The javadoc at lines 40 and 755 ("On by default") is stale and contradicts the code.

## 2. Tools restored (one commit each; each behind a chat command, no cost when idle)
All commands are handled in `BenchChatMixin` (`LocalClientPlayerEntity.sendChat`, never sent to the server) via `ui/Bench.command`. Per-frame hooks are in `MinecraftMixin.updateDisplay` (before swap for picture capture, after present for timing).

| Command | Class | Idle cost | Written new, not copied |
|---|---|---|---|
| `/nyxelbench` | `ui/Bench`, `mixin/BenchChatMixin`, `terrain/GpuTimer` + `Terrain` hooks | one boolean test per frame; `Terrain.draw` tests one boolean | 406 -> ~150 lines: 30 s fixed path, fps, frame p50/p99/worst, terrain GPU ms, appended to `config/nyxel-bench.txt`. Dropped `/nyxelab` A/B (its toggles are removed features) and cull statistics (`drawnStats`, `cullAverages` no longer exist). |
| `/nyxelstats` | `terrain/TerrainStats` | one boolean test per indirect draw and per frame | counts draws, commands, triangle-index upper bound; line every 10 s |
| `/nyxelhitch` | `misc/HitchLog` | one boolean test per frame and tick | frame > 2.5x average and >= 20 ms: tick part, GC part, rest. Dropped the stack-sampling watchdog thread, Hitchless/BeamGame/LoadGovernor columns. |
| `/nyxeljoin` | `misc/JoinProbe` | one int test per frame | 15 s of per-thread CPU share and JIT ms, driven from the frame hook. The original used a thread. |
| `/nyxelshot` | `ui/Shot` | none | holds the camera, one `glReadPixels`, PNG in `config/nyxel-shots` |
| `/nyxeldiff <key>` | `ui/Diff` | none | any `ApexConfig` toggle on/off/on at the held view; noise floor from picture 1 vs 3; PNGs |
| `/nyxelparity` | `ui/Parity` | none | `entityLegion` on vs off through `Diff` (vanilla entity renderers are the reference), whole picture |
| `/nyxelscene crowd [n] \| particles \| clear` | `misc/Scene` | one emptiness test per frame | fixed seed `/summon` crowd; trimmed |

New GL objects: `GpuTimer` only (listed in `docs/COSTS.md`: 48 query objects, one 768,000-byte persistently mapped buffer, created on first `/nyxelbench`; 2 timestamp queries per terrain layer draw and 2 query-buffer copies per frame while a bench runs; none exist or are issued when idle). `Shot`/`Diff` call `glReadPixels` (waits for the GPU), only for the frames of a command run; they create no GL objects and match no cost pattern.

## 3. Not restored
- **GameSampler**: needs a sampler thread (`new Thread`). `R7-thread` baseline is 31 and the count would be 32; baselines may only fall and are protected. A frame-driven sampler cannot see inside a frame. Not restored.
- **GpuPasses**: per-part GPU timestamps need pass-boundary hooks in `Renderer`/`LazyState` that main does not have; adding them puts a call on the hot draw path and a second query set. Not restored. `/nyxelbench` reports terrain GPU ms only.
- **Stage**: CPU section timers called from ~12 sites in the render, swap and entity paths (including `Tableau.lane`, which no longer exists after the P1.24 revert). Not restored.
- **NyxelTest**: a self-report of nine features whose texts describe code that is not in main (terrain CPU path reuse, worker recording, ...). Restoring it would print false statements. Not restored.
- Per-entity-class isolation in Parity (`skip/passed/allowed` hooks into the entity render path): not restored; only whole-picture.
- Per Rule: GL thread stack, `lod/`, OIT, SectionLod, light-engine mixins, mouse/camera smoothing, settings UI were not touched.

## 4. Oracle (`ornithe/src/oracle`, task `:ornithe:1.8.9:oracle`)
Own source set, own Gradle task, vanilla 1.8.9 from the game jar, `net.minecraft.Bootstrap.init()` headless (no window, no GL), jqwik inputs.

First test `PoseOracleTest` (FIX P1.24): `EntityEngine.bonesPure` (the humanoid bone matrices Tableau/Legion replay) vs vanilla `HumanoidModel.setAngles` for random limb swing, swing amount, age, head yaw/pitch, attack swing, held item, sneak, ride, aim; 2000 tries per run. The vanilla bone matrix is built as `ModelPart.render` does (translate to pivot, rotate Z, Y, X) in double, rounded once to float.

**Result: pass** - translations (pivot * scale + offset, sneak shift) are bit-exact; rotation elements agree to 2e-8 absolute.
**Exact comparison of the rotation elements fails.** Smallest case (jqwik-shrunk): all numeric inputs 0, item 0, sneak, ride and aim true; part 2 (right arm) element 0: expected `0.06187708`, got `0.061877083` (1 ulp). Cause: Nyxel evaluates sin/cos in float, the reference in double; vanilla leaves this to the GL driver's `glRotatef`, which is not reproducible bit for bit. Near cancellation the elements differ by a few dozen ulps while the absolute difference stays below 1e-8. So Tableau's humanoid pose maths is the same as vanilla's to float precision for these inputs; it is not proof for everything.

What it does not cover: baby models, non-humanoid kinds (quadruped, chicken, tree models), armor stands, player sleeves/pants, entity-dependent branches (`entity` is null), and the replay timing (8-12 s) that P1.24 was about. Those are the next oracle tests. **Tableau was not changed.**

Test access: `EntityEngine` needs mixin accessors (`ModelBoxAccessor`) in `build()`, which cannot run in plain JUnit. The test reaches the pose maths by planting a `Skel` (reflection on `EntityEngine$Skel` and `SKELS`) with no vertices; the cost is that the test depends on those private names.

## 5. Gate line needed (protected `tools/gate.sh`)
The gate does not run the oracle. To run it, add to `tools/gate.sh`:

```
c_oracle() { gr :ornithe:1.8.9:oracle || echo "FAIL oracle: vanilla oracle tests failed"; }
```
and `oracle` to the `CHECKS` list. I did not edit `tools/`.

## 6. Housekeeping
`.gitignore`: `ornithe/versions/` (test run output). No licence or build files copied from the reference trees.
