# P1.24 closing: look-hash dependencies, non-humanoid pose oracle, old-cull comparison

Branch `claude/p1-24-final` from main (6245922). `tools/gate.sh full`: ok. **Not verified: nothing was run in game.** The hash additions were checked on null-world entities only.

## 1. Old cull code (before #10) against the P1.27 visibility property
Throwaway test, not committed. With tolerance 0 the old `CullEngine` test equals `Occlusion` (400,000 random cases, no difference). The old trust rule (`CullTrust.same`: bit-identical camera, same tick, box not compared) can also show an entity late, in the reverse direction: it **hides** an entity that moved while the camera stayed identical. Reachable with a stationary player and a walking mob: the snapshot box is taken at tick time, the draw position is interpolated. Counterexample: the result "hidden" at box z = 5.64 is reused after the box moved 0.01 in z, where a ray through a gap sees it. With a moving camera the old code never trusted a result, so no stale hide, but also no culling.

## 2a. Look-hash inputs
Audit: every `net.minecraft.entity` getter read by the 1.8.9 render classes and layers (javap of `net/minecraft/client/render/entity`) against what `playerLook`/`beginMob` hash. Fire, name tag, sneak, hurt tint and invisibility are handled outside the capture or force NONE; held item, armour, enchantment glint, baby, skin, cape, model type, model parts, sheep colour/shear, wolf, ocelot, rabbit, horse, skeleton type, slime size, creeper charge were already hashed.

Missing, fixed in `fix(entity)` with `LookHashTest` (red on the parent: `mobLook` is the seam, the extraction is its own `refactor` commit so the test fails on behaviour, not on compilation):
- pig saddle, villager profession, zombie villager, zombie converting
- arrows stuck in the entity (`getStuckArrows`)
- "Dinnerbone"/"Grumm" name (upside-down flip, formatting codes stripped as vanilla does)
Stuck arrows and the flip are in `extras`, used by both `playerLook` and `mobLook`. The player path is not run by the test (a player cannot be built without a world); it shares `extras` with the mob path.
Not covered: entity states hashed elsewhere were not re-tested; the audit is a read of the call graph, so a render input reached through a helper not named in the javap output could still be missed.

## 2b. Pose oracle, non-humanoid kinds
`PoseKindsOracleTest` (oracle set, `-Doracle.tries`, default 10,000): pig, cow, chicken, zombie, zombie villager, skeleton, adult and baby, random walk/head/swing/sneak/aim state. Reference: vanilla `setAngles` plus vanilla's baby transforms (quadruped offsets read from the model; chicken 5/2 and humanoid 16/0.75 from the decompiled `render`). Rotations within 2e-8, translations exact. Mutation check: pig baby head offset 4 -> 5 fails.
Seam: `EntityEngine.plant(Model)` registers a model's skeleton without meshes (those need mixin accessors); `build` is split into `skeleton` + mesh, no behaviour change.
No divergence found.
**Not covered:** sheep (pose needs the entity), creeper, spider and the other tree models, the sneak shift of zombie/skeleton (reads the entity), meshes, the `Legion` GPU path, the whole look.
