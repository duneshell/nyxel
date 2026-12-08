# P1.27 conservative cull margin: review request

Branch `claude/p1-27` from main (1749bd8). `tools/gate.sh full`: ok. **Not verified: nothing was run in game**, so how much culling is gained while moving, and how much is lost to the conservative test, is not measured.

## Before
`CullTrust.same` trusted a "hidden" result only for a bit-identical camera in the same tick, so entity and block-entity culling did nothing while the camera moved.

## What the plan's design does (and why it was not shipped)
The fix-list row says: test the box enlarged by a margin and trust the result while the camera stays within that margin. I implemented that first and wrote the property test (random voxel worlds, random box, random camera and box moves within the tolerance; "hidden" from the tested position must imply "hidden" for the plain test at the moved position). **It fails.** Smallest case (jqwik, shrunk): camera (11.6, 4.08, 4.08), box (2.28, 4.94, 5.64) size 0.3 x 1.01 x 1.36, density 2/10 voxels solid, camera moved by (0, 0, 0.095), box by (0.0125, 0, 0.15): hidden at the tested position with the box enlarged, visible after the move (a ray through a gap between solid voxels; the 15 sample points of the enlarged box are different points from those of the real box). So "never hides a visible entity" does not hold for an enlarged box.

## What is shipped
`Occlusion` (the existing sampled voxel raycast, moved out of `CullEngine` so it can run without Minecraft) takes a tolerance T = `CullTrust.TOLERANCE` = 0.25. With T > 0 a result "hidden" means hidden for every camera and box position within T of the tested ones (camera shift plus box corner shift, per coordinate):
- the same 15 sample points of the real box (not an enlarged one), so a moved box moves every sample point by at most T;
- an opaque voxel blocks only where the ray passes through its core (the voxel shrunk by T), so a ray moved by up to T is still inside the voxel;
- the box's own voxels are exempt up to 1 + 2T around it (a moved ray cannot reach the box before the blocker), and a camera within 0.5 + 2T of the box, or within T of any opaque voxel, sees everything.
T = 0 is the original test. `CullTrust.within` trusts a result in the same tick while camera shift + box shift <= T; entities store the tested box (`Cullable.apex$testedBox`), block entities do not move.

## Verification
- `OcclusionMarginTest` (unit tests): 10,000 tries by default; run once at 200,000 tries with no failure; about 5 % of the generated cases were hidden at test time (9,000 of 188,456 counted), so the property is exercised, not vacuous. The counterexample of the margin design is pinned as `@Example`.
- `CullTrustTest`: tolerance edges, box shift using up the tolerance, newer tick.
- Red-green: both test files fail to compile on the parent (`within`, `Occlusion` do not exist) and pass on the commit.

## Cost, not measured
The test is deliberately more cautious than before: voxels next to the entity (within 1.5 blocks) never count as occluders, ray grazes of a voxel's outer 0.25 do not count, and a camera next to a wall sees everything. Entities behind a thin wall edge or close behind a block are culled less often than before while standing still. The plan's goal (cull while moving) is met by construction; the net frame effect needs a `/nyxelbench` comparison in game.

## Not covered
The worker still re-tests on its own schedule; stale results are only bounded by the same-tick rule and the tolerance. `OpacityCache` (what counts as opaque) and the snapshot's boxes are taken as given.
