# Costs

Every GPU pass (`glDraw*`, `glMultiDraw*`, `glDispatch*`), buffer allocation (`glBufferStorage/Data`) and thread (`new Thread`, executors) must be justified here with a measured number (Rule 1). A file listed in the first column is exempt from the baseline check in `analysis/cost-baseline.txt`. Files not listed are unjustified: the baseline only stops the count from growing.

| file | cost | measured cost | measured gain | how measured |
|---|---|---|---|---|
| ornithe/src/main/java/dev/apex/terrain/GpuTimer.java | one `glBufferStorage` of 768,000 bytes (persistently mapped) and 48 query objects, created on the first `/nyxelbench`; 2 timestamp queries per terrain layer draw and 2 query-buffer copies per frame, only while a bench runs. Nothing is created or issued while idle (`Terrain.timing` is false: one boolean check per frame and per layer draw) | not measured | not measured (a measuring tool; it gives the terrain GPU time that the Bench gap table needs) | Idle check: `GpuTimer` is only constructed in `Terrain.timing(true)`. Active cost: not measured. |
| ornithe/src/main/java/dev/apex/misc/HitchVao.java | one 16-byte `glBufferData` per placeholder VAO (Hitchless, HitchTerrain, BeamGame), at link time, never per frame | not measured (3 allocations of 16 bytes per session) | not measured: removes the undefined draw with attribute 0 disabled on compatibility-profile drivers (P0.8), a correctness fix | Not measured. |
| ornithe/src/main/java/dev/apex/terrain/Gpu.java | one 16-byte `glBufferData` for the occlusion-test placeholder VAO, at init, never per frame | not measured | not measured: same correctness fix (P0.8) | Not measured. |
