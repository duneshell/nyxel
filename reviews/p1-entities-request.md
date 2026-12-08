# P1.22-P1.26: entity picture fixes, review request

Branch `claude/p1-entities`, from `main` at 5dce568. One commit per item. `tools/gate.sh full` was ok before each commit (compile, tests, red-green). **Not verified:** nothing was launched in game (no harness, no GPU); every claim about the picture below is from reading code.

| Item | Result |
|---|---|
| P1.22 entity LODs | Reproduced, fixed. Removed: Legion part zeroing beyond 40 blocks (both sites), player layers beyond 48, overlay beyond 14, and the whole `PlayerLod.tier` crowd/NPC tier system (it dropped layers and drew a rest pose for far or crowded players). `RestPose`, `PlayerRendererMixin`, `PlayerModelMixin`, `OverlayHider` and the 7 `ApexConfig` LOD settings are gone. |
| P1.23 withheld new entities | Reproduced, fixed. `FirstSight.admit` and its budget are gone; `FirstSight` only remembers which entities were drawn (`NpcTickMixin` reads it). The same withholding also lived in `Tableau.admit`/`admitPlayer` (per-frame caps of 16 and 3); removed too. |
| P1.24 pose-and-replay | Reproduced (8-12 s replay window, own yaw/scale/pose maths). Fixed at the entry points: `Tableau.lane`, `begin`, `beginPlayer`, `beginMob`, `beginCart` and their mixin hooks are removed, so vanilla renders every live entity every frame. |
| P1.25 stale occluded result | Reproduced, fixed. A culled flag is trusted only if the camera is bit-identical and the tick is the one the snapshot was taken in (`CullTrust`). Applies to entities and block entities. |
| P1.26 named entities | Reproduced, fixed. The "never cull named entities" exemption (`CullEngine`, `Renderer.entityVisible`) is gone. A model hidden by occlusion inside the frustum is skipped and vanilla's own `renderNameTag` is called for it (`Visibility.tagOnly`, `TerrainMixin`). |

## Risks / not done
- Tests: P1.22-P1.24 tests are guards that the removed settings, methods and hooks do not exist (the only thing testable without the game). P1.25 and P1.26 test the extracted pure decisions (`CullTrust.same`, `EntityMask.verdict`), not the call sites.
- P1.24 is incomplete. Unreachable now but still in the tree: the body of `Tableau` (about 1.4k lines), `Legion.capture/requeue`, `Legion.Pose`. Still live and not audited against the rule: `StillCache`/`NpcPose` (record and replay of still NPCs, signs, skulls), `Hitchless`/`HitchShadow`/`ReplayGame` (entity replay during hitch frames, uses `Tableau.Shadow` and Nyxel's own poses), `NpcTickMixin` (skips client ticks of unseen entities). Deleting the dead code and auditing these needs the parity harness.
- P1.26: vanilla decides whether the tag shows; coordinates are interpolated as vanilla's dispatcher does. Not compared with vanilla in game. Tags of a look-at entity are not special-cased.
- Speed: P1.24 and P1.25 remove caching that Nyxel used to skip work. Expect slower entity rendering and no occlusion culling of entities or block entities while the camera moves (zero tolerance). Not measured; PR.x items should restore speed with exact methods.
- `PlayerLod` keeps its name but now only holds the frame counter. `Legion.meshLod` is still computed (read in one batching condition); its zeroing use is gone.
- No new threads, GL passes or buffers.
