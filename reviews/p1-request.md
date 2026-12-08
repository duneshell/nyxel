# P1.1-P1.6 + shader-failure ordering: review request

Branch `claude/p1-fixes`. Verified per commit: `./gradlew :ornithe:1.8.9:test` green; `tools/gate.sh full` ok (red-green: each `fix(` test fails on its parent, passes on the commit). **Not verified:** nothing was launched in game (no harness, no GPU here).

| Item | Result |
|---|---|
| P1.1 stained glass forced to cutout | **Not reproduced.** No glass/`toString()` layer override exists in `McHost` or `BlockMesh` (already gone since min23-29). Skipped. |
| P1.2 `glassBehindGlass` | **Not reproduced.** The method does not exist. Skipped. |
| P1.3 `SectionLod` | Fixed: class deleted, its three call sites and `ApexConfig.sectionLodBlocks` removed. `Terrain.rebuild(int,int,int)` is now unused (left in place). Test is a guard that the class does not exist; it is the only thing that can fail on the parent here. |
| P1.4 name-tagged entities culled | Fixed: `NameTag.drawn` (custom name and name visible) exempts them in `CullEngine`. |
| P1.5 Hi-Z mask same gap | Fixed in `Renderer.entityVisible` via `EntityMask.hidden`. |
| P1.6 64 block-entity cap | Fixed: `PosList` grows without limit. |
| P0.4 follow-up | `TerrainMixin.render` returns first thing when `Renderer.nyxelOwnsLayer()` is false (no `Lighting`/lightmap/`FrameHold` work). The post-draw check stays for the frame on which the failure happens. |

## Risks / not done
- P1.4: exemption rule is "has custom name and name visible". Vanilla also shows the name of a looked-at entity; an occluded entity cannot be looked at, so it is not covered. Unconfirmed against vanilla in game (`H` check needs the harness).
- P1.6: the per-block-entity lookup in `WorldSnapshot` is still a linear scan; a section with thousands of block entities is slower than before (previously capped at 64). Not measured.
- P1.3: removing SectionLod makes far sections mesh more blocks, so rebuild cost rises; not measured. The FIX-LIST says to measure and find a lossless saving if it matters.
- Tests cover the extracted pure decisions, not the call sites.
- The P1.6 commit alone raised the suppression count (one `@SuppressWarnings`); the next commit removes it. Gate is green at the branch head, not at that intermediate commit.
- No new threads, GL passes or buffers.
