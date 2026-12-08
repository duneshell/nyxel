# P0.6, P0.7, P0.8: review request

Branch `claude/p0-6-8` from main (1e95a0a). `tools/gate.sh full`: ok (oracle included). **Not verified: nothing was run in game, and no GLSL compiler was available, so no changed shader was compiled or linked.** The tests are source and table checks.

## P0.6 (`terrain/Shaders.java`)
`const int CORNER[6]` and `const int IDX[36]` replaced by packed integer constants (`const uint CORNER = 3620u`, 2 bits per entry; `const uvec4 IDX`, 3 bits per entry, 10 per component) decoded with shifts. `ShaderSourceTest`: no `const` array in any `Shaders` string; the packed values decode to the original tables. Red-green: it fails on the parent (const arrays present).
Not changed: `terrain/GpuMesher.java` still has `const` arrays (`DIR`, `FACING`, `CORN`, `REMAP`). The fix-list row names only `Shaders.java`; whether Intel's failure applies to that compute shader is unknown. Open row P0.6.1 added.

## P0.7 (`misc/Legion.java`)
The bone index (1 byte @24) and the lightmap (2 bytes @25, unaligned) are now one 4-byte attribute at offset 24 (`aBL`: x = bone, yz = lightmap); the byte layout written to the buffer is unchanged. Attribute table `Legion.MESH_ATTRIBS` drives both the pointer setup and `LegionAttribTest` (offsets multiples of 4, inside the 32-byte vertex, no overlap, the vertex shader reads exactly these locations plus the instance index). Red-green: compile error on the parent (no table).
**Decision, not done as the row says:** the 2_10_10_10 normal at offset 20 (also `HitchShadow`) is kept. It is aligned, core since GL 3.3, and replacing it with bytes would change normals by up to 1/127, a visible lighting difference. If Zink misreads it, that is not addressed. Unverified on any driver.

## P0.8 (empty VAOs)
`Oit.java` no longer exists. Fixed: `Terrain` occlusion VAO (`Gpu.emptyVao()`), and the VAOs in `Hitchless`, `HitchTerrain`, `BeamGame` (`HitchVao.create()`): attribute 0 enabled on a 16-byte buffer, divisor `Integer.MAX_VALUE` so every draw reads element 0; the previous VAO and buffer bindings are restored. `Terrain`'s main VAO already had it. `EmptyVaoTest` scans every source file that creates a VAO for an attribute-0 enable (client-state vertex array and attribute loops accepted). It is a text scan, not a state query: no GL context exists in the test. Red-green: fails on the parent for `HitchTerrain`, `BeamGame`, `Hitchless`.
The 16-byte buffer of each placeholder VAO is never deleted (one per VAO).
The divisor-at-maximum choice is my reading of the GL spec (instance 0 / MAX = 0); a driver that rejects a divisor of 2^31-1 would be a new failure. Unverified.
