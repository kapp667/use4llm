# The TLC run of tla -check

`tla -check -tlc <tla2tools.jar> <outDir>` runs TLC on the written spec and reports its verdict. TLC runs only after the command writes a spec, which is the spec of the slice when an element is refused. The pinned jar's sha256 is `df7cef5d37bcca879817424c001696e07fd094d68a72690449af3045fd972469`.

## Sub-features

- `tlc-slice` holds for a model with a refused element, such as the self-model. TLC runs on the rest, and a pass ends with `PARTIAL_PASS`, status 3.
- `tlc-passes` holds for a lowered model, such as `probe-constants.use` with its constants set. TLC finds no error and the shell prints the scope line.
- `tlc-property-violated` holds for a model whose temporal property fails, such as `e1-counter-three.use`. The shell prints `PROPERTY_VIOLATED <names> after <n> steps` and exits 13.
- `tlc-deadlock` holds for a model with `checkDeadlock="true"` whose steps all become disabled, such as `s5-s5-deadlock.use`. The shell prints `DEADLOCK after <n> steps` and exits 11.
- `tlc-scope` holds for every pass. The shell prints one `tla: scope` line that names the actions of `Next`, the invariants and properties of the cfg, and TLC's distinct-state and initial-state counts.
- `tlc-only-initial` holds for a run whose distinct states are its initial states, such as `Cars.use` with `objects="1"`. The shell prints the scope line, then `ONLY_INITIAL_STATES`, deletes the spec files and exits 4.
- `tlc-undefined` holds for a model whose invariant is not true because a value is undefined, as USE judges it. The shell prints `INVARIANT_VIOLATED <names> after <n> steps` and exits 12.
- `tlc-precondition` holds for a model whose init operation or query has a precondition that is not true where the spec evaluates the call. The shell prints `EVALUATION_ERROR` with the operation and the precondition, and exits 14.
- `tlc-procedure-rule` holds for a process that calls a procedure whose body breaks a labelling rule of USE. The process and the procedure leave the slice with `UNKNOWN_STATEMENT`.
- `tlc-unread` holds for a refused query that fills a local that nothing reads. The shell prints `EVALUATION_ERROR`, as USE refuses the call.
- `tlc-label` holds for a model whose label has the name of a value that the plugin gives, such as `Done`. The label stays the label.
- `tlc-constant` holds for a constant that TLC's configuration file cannot hold, such as a negative integer. The module defines it.
- `tlc-kinds` holds for an equality between two kinds of collection, which is false as in USE.
- `tlc-runner` covers the runner's refusals and verdicts: `VACUOUS_RUN`, `TLC_JAR_MISMATCH`, `OUTPUT_MIXED`, `TLC_WARNING`, `TLC_OUTPUT_UNKNOWN`, a passing run. JUnit drives them on hand-written specs. No shell path reaches them yet.

## How to get to it (user POV)

- Add `-check -tlc <jar>` to the `tla` command.

## Driving it with drive.sh

Preconditions: doctor passes with the `tla2tools.jar` argument.

- **A slice.** Run `scripts/drive.sh <USE home> <plugin jar> journeys/check-stops-before-tlc <evidence> <tla2tools.jar>`. `drive.sh` puts the jar path in place of `@TLC_JAR@` in `cmds`. The model is the self-model. The transcript holds the slice line, the scope line of TLC's run on the slice, and `PARTIAL_PASS`, and the run exits 3.
- **TLC passes.** Run the same command on `journeys/constants-check-passes`. The transcript has the scope line and no error line, and the exit status is 0. `files.txt` holds `ConstProbe.cfg` and `ConstProbe.tla`. Then run `scripts/reachable.sh` on the `out/` folder of that run. It prints the values of `Counter_n` in the states where the counter exists: `0,1,2,3`.

- **The scope of a pass.** Run `scripts/drive.sh ... journeys/scope-line-pass <evidence> <tla2tools.jar>`. The journey loads `u14-fire.use` from its `in/` folder, a counter with a `step="new"` class, one step and an operation `reset` with no `@tla` key. The transcript holds `tla: slice removed=none omitted=Counter::reset(not_run)`, the scope line with `actions=Counter_new,Counter_tick` and `distinct_states=5 initial_states=1`, then `PARTIAL_PASS the run did not cover Counter::reset`. The run exits 3, and `out/Fire.tla` and `out/Fire.cfg` stay.
- **A run that checked only the initial states.** Run it on `journeys/only-initial-refused`. The journey loads `u14-cars1.use` from its `in/` folder, `Cars.use` with `@tla(objects="1")`, whose `Next` is `FALSE`. The transcript holds the scope line with `actions=none` and `distinct_states=1 initial_states=1`, then `Error: tla: ONLY_INITIAL_STATES Cars: ...; Next declares no action` and two `tla: deleted` lines. The run exits 4 and `out/` is empty.
- **A violated property.** Run `scripts/drive.sh` on `journeys/property-violated`. The transcript holds one `PROPERTY_VIOLATED` line, the exit status is 13, and `out/` keeps `Counter.cfg` and `Counter.tla`.
- **A deadlock.** Run it on `journeys/deadlock`. The transcript holds `DEADLOCK after 4 steps` and the exit status is 11.

- **A labelled body that the plugin lowers.** Run `scripts/drive.sh ... journeys/labelled-body-lowered <evidence> <tla2tools.jar>`. The journey loads `u8-loop.use` from `p2p/tla-plugin/handover/models/b/`, a `calls="1"` operation with a labelled `while` that holds an await. The transcript has no `Error:` line and the shell prints only the scope line after TLC finds no error. The run exits 0, and `out/LoopToy.tla` and `out/LoopToy.cfg` stay.

- **A process model that the plugin lowers.** Run `scripts/drive.sh ... journeys/process-lowered <evidence> <tla2tools.jar>`. The journey loads `u9a-locked.use` from `p2p/tla-plugin/handover/models/b/`. Two processes take a lock with `await`, read the counter, write it back and release the lock. The transcript has no `Error:` line and the shell prints only the scope line after TLC finds no error. The run exits 0, and `out/Locked.tla` and `out/Locked.cfg` stay, with `CHECK_DEADLOCK TRUE` in the cfg. Then run TLC on that `out/` folder with the same jar and cfg. TLC reports `No error has been found` and `17 distinct states found`.

- **A choice model that the plugin lowers.** Run `scripts/drive.sh ... journeys/choice-lowered <evidence> <tla2tools.jar>`. The journey loads `pick.use` from `p2p/tla-plugin/handover/models/a/`. A process adds elements to a set with `with`, one per step, and picks one with `any`. The transcript has no `Error:` line, and the shell prints only the scope line once TLC reports no error. The run exits 0, and `out/Pick.tla` and `out/Pick.cfg` stay, with `CHECK_DEADLOCK TRUE` in the cfg. Then run TLC on that `out/` folder with the same jar and cfg. TLC reports `No error has been found` and `8 distinct states found`.

- **A procedure model that the plugin lowers.** Run `scripts/drive.sh ... journeys/procedure-lowered <evidence> <tla2tools.jar>`. The journey loads `u9b-proc.use` from `p2p/tla-plugin/handover/models/b/`. Two processes take a lock through the procedure `acquire`, add through `add` and release through `release`. The transcript has no `Error:` line and the shell prints only the scope line once TLC reports no error. The run exits 0, and `out/Proc.tla` and `out/Proc.cfg` stay. Then run TLC on that `out/` folder with the same jar and cfg. TLC reports `No error has been found` and `39 distinct states found`.

- **An invariant with two named variables.** Run it on `journeys/two-variables-violated`. The journey loads `two-variables.use` from its `in/` folder, two counters with `context a, b : Counter inv Close: a.n - b.n < 2`. No single object can break it, so a verdict here needs both variables bound. The transcript has the single line `Error: tla: INVARIANT_VIOLATED Close after 4 steps`, as USE's `check` fails it with one counter at 2 and the other at 0. The run exits 12, and `out/Pair.tla` and `out/Pair.cfg` stay.
- **An invariant that reads `oclIsEnabled()`.** Run `scripts/drive.sh ... journeys/enabled-invariant-violated <evidence> <tla2tools.jar>`. The journey loads `u7-lock.use` from `p2p/tla-plugin/handover/models/b/`. Two workers share a lock, and the invariants `SomeoneCanMove`, `EnP1` and `EnP2` read `oclIsEnabled()` under `exists` over `W.allInstances()`. The transcript has the single line `Error: tla: INVARIANT_VIOLATED EnP2 after 1 steps`. The run exits 12, and `out/Lock.tla` and `out/Lock.cfg` stay.

- **A model with a Map attribute.** Run `scripts/drive.sh ... journeys/map-checked <evidence> <tla2tools.jar>`. The journey loads `map.use` from `p2p/tla-plugin/handover/models/a/`, where the step `step(k, v)` puts a key of `1..2` into `pc`. The transcript has no `Error:` line and the `-q` run exits 0. `MapAttr.tla` and `MapAttr.cfg` stay, and the sha256 sums show it. TLC finds no error in 12 distinct states (measured).
- **A query past a limit.** Run it on `journeys/powerset-limit`. The journey loads `powerset-limit.use` from the same folder, whose invariant calls `powerset()` on a set of 17 elements. The transcript has the single line `Error: tla: EVALUATION_ERROR powerset() of a set with 17 elements would have 2^17 elements; the limit is 16 elements.` The run exits 14, and `out/U1Limit.tla` and `out/U1Limit.cfg` stay.

- **A violation on an undefined value.** Run it on `journeys/undefined-violated`. The journey loads `undefined-iterator.use` from its `in/` folder. The invariant iterates over `Set{self.b}`, and `self.b` is never set. USE's `check` fails it. The transcript has the single line `Error: tla: INVARIANT_VIOLATED Lt after 0 steps`, the run exits 12, and the spec files stay.
- **A query precondition that stops the run.** Run it on `journeys/query-precondition`. The journey loads `query-precondition.use` from its `in/` folder, whose invariant calls a query with `pre never: self.x > 5`. USE's `check` answers `N/A`. The transcript has the single line `Error: tla: EVALUATION_ERROR C::f: precondition never failed`, and the run exits 14.
- **An init precondition that stops the run.** Run it on `journeys/init-precondition`. The journey loads `init-precondition.use` from its `in/` folder, whose init operation has `pre never: self.x = 9` while `x` starts at 0. USE refuses the call. The transcript has the single line `Error: tla: EVALUATION_ERROR C::setup: assertion 'precondition never' failed`, and the run exits 14.
- **A refused query in a local that nothing reads.** Run it on `journeys/unread-query-refused`. The journey loads `unread-query.use` from its `in/` folder, whose `bump` assigns `self.f(7)` to a local under `pre small: n < 3`. USE refuses the call. The transcript has `Error: tla: EVALUATION_ERROR C::f: precondition small failed`, and the run exits 14.
- **A refused query in the key of a sort of one element.** Run it on `journeys/sorted-key-refused`. The invariant sorts `Sequence{7}` by `self.f(e)` under `pre small: n < 3`. USE has no verdict for it. The transcript has `Error: tla: EVALUATION_ERROR C::f: precondition small failed`, and the run exits 14.
- **A label of the model named `Done`.** Run it on `journeys/label-done`. The process of `label-done.use` waits at `label Done: await self.z = 5`, where USE's `step` stays blocked. The transcript has `Error: tla: DEADLOCK after 1 steps`, and the run exits 11.
- **A constant with a negative value.** Run it on `journeys/constant-negative`, which runs `constants N = -3` first. The invariant `self.x < N` fails in the initial state, as USE's `check` says. The transcript has `Error: tla: INVARIANT_VIOLATED Lt after 0 steps`, the run exits 12, and `N` is defined in the module, not in the cfg.
- **Two kinds of collection compared.** Run it on `journeys/collection-kinds-compared`, whose invariant is `Bag{1} = Sequence{1}`. USE warns that it can never be true and its `check` fails it. The transcript has `Error: tla: INVARIANT_VIOLATED Lt after 0 steps`, and the run exits 12.
- **A procedure with no first label.** Run it on `journeys/procedure-unlabelled-refused`. The journey loads `unlabelled-procedure.use` from its `in/` folder. USE refuses the call at `step` with `the body of a procedure must start with a label`. The transcript holds `tla: slice removed=P::run(depends P::go),P::go(UNKNOWN_STATEMENT) omitted=none`, a scope line with `actions=none`, `Error: tla: ONLY_INITIAL_STATES ...` and two `tla: deleted` lines. The run exits 4.

## Gotchas

- Keep `check-stops-before-tlc` on a model with a refused element. The self-model has some while it declares `Set(String)` attributes.
- `PROPERTY_VIOLATED` names the properties that one TLC counterexample breaks, not every property that fails. Another failing property can show up after you fix the first. `verify-tla-plugin-liveness` removes each reported property and reruns until TLC reports none.
- Without `-tlc`, `-check` on a written spec refuses with `TLC_JAR_MISMATCH`.
- **A model of standard OCL expressions.** Run `scripts/drive.sh ... journeys/expr-core-checked <evidence> <tla2tools.jar>`. The journey loads `core.use` from `p2p/tla-plugin/handover/models/a/`, whose 27 invariants use `if`, `let`, `select`, `reject`, `collect->asSet`, ranges, `div`, `mod`, `xor` and a recursive query. The transcript has no `Error:` line and the `-q` run exits 0. `Core.tla` and `Core.cfg` stay, and the sha256 sums show it. TLC finds no error in 4 distinct states (measured).
