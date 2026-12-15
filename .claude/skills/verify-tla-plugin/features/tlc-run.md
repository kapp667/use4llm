# The TLC run of tla -check

`tla -check -tlc <tla2tools.jar> <outDir>` runs TLC on the written spec and reports its verdict. TLC runs only after the command writes a spec. The pinned jar's sha256 is `df7cef5d37bcca879817424c001696e07fd094d68a72690449af3045fd972469`.

## Sub-features

- `tlc-not-reached` holds for a model that `Lowering` refuses, such as the self-model. `-check` then never starts TLC.
- `tlc-passes` holds for a lowered model, such as `probe-constants.use` with its constants set. TLC finds no error and the shell prints nothing.
- `tlc-property-violated` holds for a model whose temporal property fails, such as `e1-counter-three.use`. The shell prints `PROPERTY_VIOLATED <names> after <n> steps` and exits 2.
- `tlc-deadlock` holds for a model with `checkDeadlock="true"` whose steps all become disabled, such as `s5-s5-deadlock.use`. The shell prints `DEADLOCK after <n> steps` and exits 2.
- `tlc-runner` covers the runner's refusals and verdicts: `VACUOUS_RUN`, `TLC_JAR_MISMATCH`, `OUTPUT_MIXED`, `TLC_WARNING`, `TLC_OUTPUT_UNKNOWN`, a passing run, and an invariant violation. JUnit drives them on hand-written specs. No shell path reaches them yet.

## How to get to it (user POV)

- Add `-check -tlc <jar>` to the `tla` command.

## Driving it with drive.sh

Preconditions: doctor passes with the `tla2tools.jar` argument.

- **Stops before TLC.** Run `scripts/drive.sh <USE home> <plugin jar> journeys/check-stops-before-tlc <evidence> <tla2tools.jar>`. `drive.sh` puts the jar path in place of `@TLC_JAR@` in `cmds`. The model is the self-model. The transcript holds the `Lowering` refusals and no TLC message. `files.txt` is empty, so the command wrote no spec and no `states` folder.
- **TLC passes.** Run the same command on `journeys/constants-check-passes`. The transcript has no error line and the exit status is 0. `files.txt` holds `ConstProbe.cfg` and `ConstProbe.tla`. Then run `scripts/reachable.sh` on the `out/` folder of that run. It prints the values of `Counter_n` in the states where the counter exists: `0,1,2,3`.

- **A violated property.** Run `scripts/drive.sh` on `journeys/property-violated`. The transcript holds one `PROPERTY_VIOLATED` line, the exit status is 2, and `out/` keeps `Counter.cfg` and `Counter.tla`.
- **A deadlock.** Run it on `journeys/deadlock`. The transcript holds `DEADLOCK after 4 steps` and the exit status is 2.

- **A labelled body that the plugin lowers.** Run `scripts/drive.sh ... journeys/labelled-body-lowered <evidence> <tla2tools.jar>`. The journey loads `u8-loop.use` from `p2p/tla-plugin/handover/models/b/`, a `calls="1"` operation with a labelled `while` that holds an await. The transcript has no `Error:` line and the shell prints nothing after TLC finds no error. The run exits 0, and `out/LoopToy.tla` and `out/LoopToy.cfg` stay.

- **A process model that the plugin lowers.** Run `scripts/drive.sh ... journeys/process-lowered <evidence> <tla2tools.jar>`. The journey loads `u9a-locked.use` from `p2p/tla-plugin/handover/models/b/`. Two processes take a lock with `await`, read the counter, write it back and release the lock. The transcript has no `Error:` line and the shell prints nothing after TLC finds no error. The run exits 0, and `out/Locked.tla` and `out/Locked.cfg` stay, with `CHECK_DEADLOCK TRUE` in the cfg. Then run TLC on that `out/` folder with the same jar and cfg. TLC reports `No error has been found` and `17 distinct states found`.

- **A choice model that the plugin lowers.** Run `scripts/drive.sh ... journeys/choice-lowered <evidence> <tla2tools.jar>`. The journey loads `pick.use` from `p2p/tla-plugin/handover/models/a/`. A process adds elements to a set with `with`, one per step, and picks one with `any`. The transcript has no `Error:` line, and the shell prints nothing once TLC reports no error. The run exits 0, and `out/Pick.tla` and `out/Pick.cfg` stay, with `CHECK_DEADLOCK TRUE` in the cfg. Then run TLC on that `out/` folder with the same jar and cfg. TLC reports `No error has been found` and `8 distinct states found`.

- **A procedure model that the plugin lowers.** Run `scripts/drive.sh ... journeys/procedure-lowered <evidence> <tla2tools.jar>`. The journey loads `u9b-proc.use` from `p2p/tla-plugin/handover/models/b/`. Two processes take a lock through the procedure `acquire`, add through `add` and release through `release`. The transcript has no `Error:` line and the shell prints nothing once TLC reports no error. The run exits 0, and `out/Proc.tla` and `out/Proc.cfg` stay. Then run TLC on that `out/` folder with the same jar and cfg. TLC reports `No error has been found` and `39 distinct states found`.

- **An invariant that reads `oclIsEnabled()`.** Run `scripts/drive.sh ... journeys/enabled-invariant-violated <evidence> <tla2tools.jar>`. The journey loads `u7-lock.use` from `p2p/tla-plugin/handover/models/b/`. Two workers share a lock, and the invariants `SomeoneCanMove`, `EnP1` and `EnP2` read `oclIsEnabled()` under `exists` over `W.allInstances()`. The transcript has the single line `Error: tla: INVARIANT_VIOLATED EnP2 after 1 steps`. The run exits 2, and `out/Lock.tla` and `out/Lock.cfg` stay.

- **A model with a Map attribute.** Run `scripts/drive.sh ... journeys/map-checked <evidence> <tla2tools.jar>`. The journey loads `map.use` from `p2p/tla-plugin/handover/models/a/`, where the step `step(k, v)` puts a key of `1..2` into `pc`. The transcript has no `Error:` line and the `-q` run exits 0. `MapAttr.tla` and `MapAttr.cfg` stay, and the sha256 sums show it. TLC finds no error in 12 distinct states (measured).
- **A query past a limit.** Run it on `journeys/powerset-limit`. The journey loads `powerset-limit.use` from the same folder, whose invariant calls `powerset()` on a set of 17 elements. The transcript has the single line `Error: tla: EVALUATION_ERROR powerset() of a set with 17 elements would have 2^17 elements; the limit is 16 elements.` The run exits 2, and `out/U1Limit.tla` and `out/U1Limit.cfg` stay.

## Gotchas

- Keep `check-stops-before-tlc` on a model that `Lowering` still refuses. The self-model refuses while it uses `Set(String)`, `allInstances` and navigation.
- `PROPERTY_VIOLATED` names the properties that one TLC counterexample breaks, not every property that fails. Another failing property can show up after you fix the first. `verify-tla-plugin-liveness` removes each reported property and reruns until TLC reports none.
- Without `-tlc`, `-check` on a written spec refuses with `TLC_JAR_MISMATCH`.
- **A model of standard OCL expressions.** Run `scripts/drive.sh ... journeys/expr-core-checked <evidence> <tla2tools.jar>`. The journey loads `core.use` from `p2p/tla-plugin/handover/models/a/`, whose 27 invariants use `if`, `let`, `select`, `reject`, `collect->asSet`, ranges, `div`, `mod`, `xor` and a recursive query. The transcript has no `Error:` line and the `-q` run exits 0. `Core.tla` and `Core.cfg` stay, and the sha256 sums show it. TLC finds no error in 4 distinct states (measured).
