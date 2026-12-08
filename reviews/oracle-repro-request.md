# Oracle CI failure: review request

Branch `claude/oracle-repro` from main (4fe1fae). Not verified in game.

**Counterexample** (jqwik, 100000 tries, shrunk): limb swing 0, swing amount 0, age 6.6, head yaw 0, head pitch -29.68, attack swing 0, item 0, sneak, ride, aim. Part 2 (right arm) element 5: expected -0.029153166, got -0.029153142 (2.4e-8 over the 2e-8 bound). It failed after about 16,700 tries; the CI run uses a different seed, so the default 2000 tries sometimes pass and sometimes fail.

**Cause: a real, small pose difference, not trig rounding.** `EntityEngine.DEG` was `(float) (180.0F / Math.PI)` = 57.29578f; vanilla `HumanoidModel.setAngles` divides by the float constant 57.295776f (bytecode: `ldc 57.295776f; fdiv`). One ulp apart, so every head yaw/pitch fed to the replayed pose differed by about 7e-8 relative, and it carries into the arms on the aim path. Fix: `DEG = 180.0F / (float) Math.PI`. Red-green test: `PoseAngleConstantTest` (src/test, plain JUnit) fails on the parent and passes on the fix.

**Not bit-exact.** Translations are bit-exact. Rotation elements are still compared to 2e-8 absolute (unchanged, not raised): vanilla leaves sin/cos and the Rz*Ry*Rx product to the GL driver's `glRotatef`, so there is no vanilla float operation order to copy; the reference stays double-precision.

**Also:** the oracle task now prints failures (`testLogging`, failed events, full exceptions, standard streams) so the shrunk sample and seed reach the CI log; the counterexample is pinned as `@Example`; `tries = 100000` kept; the test shared one model per run (100000 tries built 100000 models into `EntityEngine`'s static map and ran out of memory).
