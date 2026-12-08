# Revert P1.24, plan and fix-list update: review request

Branch `claude/p1-24-revert`, from `main` at a8e5efd. `tools/gate.sh full`: ok at the branch head. **Not verified:** nothing was launched in game.

| Commit | What |
|---|---|
| `Revert "fix(entity): vanilla renders every live entity every frame ... (FIX P1.24)"` | Plain `git revert` of 307ce15. Restores `Tableau.lane/begin/beginPlayer/beginMob/beginCart`, their mixin hooks and the `TerrainMixin` lane call; removes `TableauNoReplayTest`. Applied without conflicts; compiles. |
| `docs: plan and fix list` | `docs/PLAN.md` replaced by the attached NYXEL-5-TO-9-PROMPT (both attachments are byte-identical). `docs/FIX-LIST.md`: status lines, P1.24 deferred, PR.1 rewritten. |

- P1.23 effect kept: the revert does not touch it. `Tableau.admit`, `Tableau.admitPlayer`, `Tableau.SKIP` and `FirstSight.admit` stay removed (grep finds none), so nothing is withheld from drawing.
- P1.25 and P1.26 are unaffected (the revert only touched the P1.24 hunks; the `TerrainMixin` tag-only branch is intact).
- PR.1: rewritten as asked. I could not check the v22_1 claim (`GlThread.java:765-776`, `gl.thread` default false): v22_1 is not in this repo. `docs/APEX-ornithe.md` still says "GL thread ... on by default"; left unchanged, it contradicts the new PR.1.

## Not done
- The attachments contain only the plan, not FIX-LIST rows. Rows P1.27, P1.28 and P1.29 were therefore **not added**; the P1.24 row got a "Deferred (plan, Rule 2)" note written from the plan's text. Send the rows and I add them.
- The plan names P1.27 and P1.28 only; P1.29 appears nowhere in the attachments.
- Reverting P1.24 also brings back the unaudited replay behaviour listed in `reviews/p1-entities-request.md` (8-12 s replay, own yaw/scale/pose maths). That is the plan's intent (keep until the oracle proves or fails it).
