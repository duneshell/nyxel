# Tableau replay oracle (FIX P1.24, replay half): review request

Branch `claude/replay-oracle` from main (1749bd8). `tools/gate.sh full`: ok. **Not verified: nothing was run in game** (no display or GPU here).

## 1. When Tableau reuses a record (read from main)
- **Geometry record** (`Rec.lg`, a captured `Legion.Cached`): reused until `lgUntil` = capture time + 8 s + 0-4 s (spread by the record's identity hash), `Tableau.instanced` (`now < r.lgUntil`). Dropped earlier when: the look hash changes (`lgLook`), the entity is hurt, the tick counter jumps back or by more than 200 (`livingPose`), or a pose check fails.
- **Posed record** (every mob, and players while not `strict`): the matrices are **not** reused. Each frame `livingPose` builds a fresh `Legion.Pose` from the entity (limb phase relative to the capture, swing amount, age, head yaw/pitch, swing progress) and `Legion.poseInto` calls `EntityEngine.bonesPure` with it. Only the captured vertices are reused.
- **Pose-less record** (players while `strict`, 3 s after a failed `checkPose`): the capture frame's picture itself is replayed while the player is not hurt, moving, swinging or turning.
- `ReplayGame.skip` (Hitchless window) draws nothing for a frame and keeps the previous picture; not a pose question.

## 2. Oracle
`TableauReplayOracleTest` (oracle source set): one zombie driven through a jqwik random walk of up to 40 frames (body and head turns, pitch, walking up and stopping, attack swings, sneak toggles, 0-3 ticks between frames, with 1 in 21 jumps of 4-300 ticks, partial tick 0-0.999). Frame 0 is the capture; every later frame the matrices Tableau would draw (`Tableau.livingPose` + `Tableau.walkOk` + the `checkPose` assignments, then `bonesPure` as `Legion.poseInto` calls it) are compared to vanilla `HumanoidModel.setAngles` fed the arguments vanilla's renderer computes from the entity's real state that frame. Tolerance 2e-8 (translations exact), as `PoseOracleTest`. The test was shown able to fail (age argument off by 0.01 gives a failure at frame 1).

**Result: no divergence for posed records.** 10,000 tries (CI default) and a local run of 200,000 tries, each property: all frames match. `PoseOracleTest` also 200,000 tries, no failure. Tries come from `-Doracle.tries=N` (default 10000) for both.

## 3. The divergence found: pose-less records
A pose-less record is exact for no frame but its capture frame: the arms sway with the entity's age (`sin(age*0.067)*0.05`, `cos(age*0.09)*0.05+0.05`), so vanilla's output changes every frame, even for a player standing still. `StillRecordOracleTest` shows the captured matrices off by more than 2e-8 within one tick of age. Fix: `Tableau.stillRecordExact()` (false) gates the path; `beginPlayer` now forgets the record and lets vanilla draw whenever the player is `strict`. No time-based shortcut was added. Reachable only after a failed `checkPose`, so it concerns players whose model the pose check rejects.

Red-green: `StillRecordTest` (src/test) fails on the parent (the method does not exist; compile failure) and passes on the fix. This is weak: `beginPlayer` needs the mixin `Holder` interface and cannot run in plain JUnit, so the test pins the switch, and the oracle test carries the argument.

## 4. Not verified
- The captured **vertex data and its look hash**: whether any appearance input (armor, held item, skin layers, enchant glint, sleeves, cape) is missing from the hash so a stale record survives a change. Not tested; needs real entities and the mixins.
- The **GPU shader pose**, the whole-model **body-yaw turn** (`bodyDelta`), hurt tint, `ReplayGame.skip` frame skipping.
- `checkPose`'s accept/reject decision from real captured draw arguments (the oracle feeds vanilla's own and always accepts), and `Tableau`'s player and mob entry points (`beginPlayer/beginMob`), which cannot run without mixins. Sneak and aim flags are passed straight to both sides, not derived from entity state.
- Non-humanoid kinds (quadruped, chicken, tree models), baby, armor stands, minecarts.
- **P1.24 is therefore not closed**: the pose half is shown equal to vanilla for humanoids; the record-validity half (hash, lifetime) is open.
