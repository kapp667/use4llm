# U4 spec: fairness and liveness in the TLA+ plugin

Goal: the TLA+ plugin is never wrong in silence. U4 lowers the fairness of settings steps (`WF`, `SF`), the angle form `<<A>>_vars` and the temporal properties always, eventually and leads-to, and `tla -check` reports `PropertyViolated` and `Deadlock`.

Paths are relative to the checkout. `$TLC` is the pinned `tla2tools.jar`. Every run is `tla -check -tlc $TLC out` then `exit`, in `java -jar $USE_HOME/lib/use-gui.jar -H=$USE_HOME -nogui -nr [-q] model.use script.cmd`. Evidence files sit next to this spec (`today/`, `fixed/`, `judges/`, `models/`).

## 1. Behavior today (measured on `origin/TLA+` 284fbaac)

| Model | Console | `-q` exit |
| --- | --- | --- |
| `p2p/tla-plugin/handover/models/b/e1-counter.use` | `Error: tla: UNKNOWN_MODEL_ELEMENT Counter: setting 'property' of Counter is not lowered yet` and `... Counter::inc: setting 'fair' of Counter::inc is not lowered yet` | 2 |
| `.../b/s5-s5.use` | `Error: tla: UNKNOWN_MODEL_ELEMENT C::tick: setting 'fair' of C::tick is not lowered yet` | 2 |
| `.../b/s5-flip.use` | the same refusal for `C::flip` and `C::noop` | 2 |

No file is left in `out/`. A spec that TLC accepts with `NoError` exits 1 under `-q` on base and prints nothing (measured on `u3a-assert-holds.use`). That stays.

Three more gaps sit behind the refusal (read): `TlcRunner.KNOWN` has no row for TLC messages 2114 (deadlock), 2116 (temporal property violated), 2264, 2192, 2212, 2267, 2122, 2218 and 2259, so each verdict would be `TLC_OUTPUT_UNKNOWN`; `Reporter.verdict` prints nothing for `PropertyViolated` and `Deadlock`; `Ir.Model` carries no query body, so a property has nothing to name.

## 2. Behavior required

Model copies are text edits of the handover models (`models/` next to this spec holds each one):
- `s5-flip-angle-flip.use`, `s5-flip-angle-noop.use`: `@tla(step="call", fair="weak")` of `flip` (or `noop`) becomes `@tla(step="call", fair="weak", angle="true")`.
- `s5-s5-angle.use`: the same on `tick`. `s5-s5-deadlock.use`: `@tla(init="C::setup")` becomes `@tla(init="C::setup", checkDeadlock="true")`.
- `e1-counter-three.use`: `@tla(property="eventually")` above `isThree()`.

Meaning of the keys (decided here; the handover gives none for `angle`): `fair="weak"|"strong"` on a settings step adds `WF_vars(A)` or `SF_vars(A)` to `Spec`. `angle="true"` on a settings step adds the property `[]<><<A>>_vars`: the step changes the state infinitely often. A class property ranges over the class's pool and holds for an object while it exists: always `[](\A self \in C : q(self))`; eventually `\A self \in PoolSet : [](self \in C => <>(self \in C /\ q(self)))`; leads-to `\A self \in PoolSet : ((self \in C /\ p(self)) ~> (self \in C /\ q(self)))`. These are the judges' formulas of `judges/b/e1/Counter.tla` with `born` read as `self \in C`.

| # | Claim | Input | Expected (verdict through `StepRun.verdict`; console of a `tla -check` run) | Judge (measured) | Broken variant (mutation) |
| --- | --- | --- | --- | --- | --- |
| C1 | b-21 | `s5-flip-angle-flip.use` | `NoError`, 2 distinct states; no `Error:` line | `JudgeFlip.tla` + `JudgeFlip.cfg`: No error, 2 distinct | `AngleDropped`: the `Angle` check leaves the plan |
| C2 | b-21 | `s5-flip-angle-noop.use` | `PropertyViolated("Angle_C_noop")`; `Error: tla: PROPERTY_VIOLATED Angle_C_noop after 1 steps`, `-q` exit 2 | `JudgeNoop.cfg`: `Temporal property PropNoop was violated.` | `AngleDropped`: NoError |
| C3 | b-22 | `s5-s5-angle.use` | `PropertyViolated("Angle_C_tick")`; `Error: tla: PROPERTY_VIOLATED Angle_C_tick after 4 steps`, exit 2 | `JudgeAngle.cfg`: violated, 9 distinct | `AngleDropped` |
| C4 | b-23 | `s5-s5.use` | `NoError`, 9 distinct states (deadlock checking off: only settings steps) | `JudgeBase.cfg`: No error, 9 distinct | `DeadlockOff` does not change C4; C5 kills it |
| C5 | b-23 | `s5-s5-deadlock.use` | `Deadlock`, last trace state `C_n = (C_1 :> 2)` and `C_k = (C_1 :> 2)`; `Error: tla: DEADLOCK after 4 steps`, exit 2 | `JudgeDL.cfg`: `Deadlock reached.` | `DeadlockOff`: `Safety.checkDeadlock` false, NoError |
| C6 | b-30 | `e1-counter.use` | `NoError`, 4 distinct states; cfg holds `PROPERTY Always_Counter_inRange`, `PROPERTY Eventually_Counter_isTwo`, `PROPERTY LeadsTo_Counter_isZero_isTwo`, `CHECK_DEADLOCK FALSE`; `Spec == Init /\ [][Next]_vars /\ WF_vars(Counter_inc)` | `FairEventually.cfg`, `FairLeadsTo.cfg`: No error, 4 distinct | `FairnessDropped`: fairness map empty, TLC reports both properties violated (`UnfairEventually.cfg` judge) |
| C7 | b-32 | `e1-counter-three.use` | `PropertyViolated("Eventually_Counter_isThree")`; `Error: tla: PROPERTY_VIOLATED Eventually_Counter_isThree after 3 steps`, exit 2 | `FairControl.cfg`: violated | `PreconditionWidened`: `n < 2` becomes `n < 3`, property holds |
| C8 | runner | TLC text with `Temporal properties A and B were violated.` (code 2116) | `PropertyViolated("A, B")`, never `TLC_OUTPUT_UNKNOWN` | measured: the unfair `e1-counter` gives this line | the old one-name regex: `TLC_OUTPUT_UNKNOWN` |
| C9 | keeps working | every U1 to U3 claim | unchanged verdicts | U3 harness | as in U3 |
| C10 | refusal | a query with `property="infinitelyOften"` | `UNKNOWN_MODEL_ELEMENT`, `setting 'property=infinitelyOften' of <model> is not lowered yet`, exit 2, no file | none: no claim judges it | delete the refusal |

Every verdict above was measured on the tried diff (`fixed/*.log`), except C8: `fixed/e1-counter-unfair.log` shows the one-name regex's `TLC_OUTPUT_UNKNOWN` on the plural line; the plural regex in `fix-4.diff` was compiled and passed the targets, but no shell run was repeated after it (inferred). The test writer adds a `TlcRunner.parse` test on that text. The judge logs are in `judges/`. TLC's message codes for a violated property are 2116 (level 1), 2264, 2217 trace states, then 2122 (loop back) or 2218 (stutter), both at level 4; an unfair spec adds 2259 at level 3 (a hint, not a warning about the run).

Gate line: `claims live=19 pending=57 failed=0 surviving-mutants=0` (`closed-units.txt` gains `U4`; the five U4 rows of `coverage.tsv` get the mutations above).

## 3. Where the change goes (shape.md components)

Data shape first:
- `Ir.Query(OpRef op, Expr body)` and `Ir.Model.queries: List<Query>`: the Boolean queries that a property names, each once. It crosses the USE adapter to core boundary in `LoweredModel` (shape.md's `List<Operator> queries`, reduced to the queries U4 needs).
- `core.CheckPlan(Map<OpRef, Fairness> fairness, Safety safety, List<PropertyCheck> properties)`. `core.PropertyCheck` is sealed: `Temporal(TemporalProperty)` and `Angle(OpRef step)`. Deviation from shape.md: `Exploration` (`Safety | Liveness | Viewed`) stays flat until U13 brings `Viewed` and the reductions, which are the only reason for the split; `Angle` is new, because shape.md has no variant for `<<A>>_v`.

| Component | File | Change |
| --- | --- | --- |
| USE adapter | `read/StateLowering.run` | lower `op.expression()` of each queried `OpRef` with `ExprLowering` into `Ir.Query` |
| Core | `core/ModelAnalysis.check` | root cause of the refusal: drop the `later` rows for `property`, `fair`, `angle`; keep one for `infinitelyOften` |
| Core | `core/CheckPlanner.plan` | build the fairness map and the property list from `Settings` |
| Core | `core/Emitter.cfg`, `module` | `PROPERTY` lines; `WF_vars`/`SF_vars` conjuncts in `Spec`; one operator `C_q(self)` per query; one definition per property |
| Model checker | `tlc/TlcRunner.parse` | rows 2114, 2116, 2264, 2192, 2212, 2267, 2122, 2218, 2259; `PropertyViolated` and `Deadlock` verdicts |
| Shell | `shell/Reporter.verdict` | `tla: PROPERTY_VIOLATED <name> after <n> steps`, `tla: DEADLOCK after <n> steps`, both through `Log.error` |

## 4. Smallest change and the tried diff

`fix-4.diff` (in this folder). Main code: the table above. Tests: `LivenessClaims` (C1 to C7 through `StepRun.verdict`), `AllClaims` routes unit 4 to it, four mutation classes, `closed-units.txt`, `coverage.tsv` and the H12 line. Run on it: `bazel build //use-assembly:use_home` exit 0; the shell runs of section 2 (`fixed/`); `bazel test //plugins/TlaPlugin/...` exit 0, 30 tests pass, `gate_test` included; `it_ClaimHarnessTest` H12 asserts the gate line above; `bazel run //tools/buildgen -- check` exit 0. Two U3 tests change with the behavior: `StepsCoreTest` C8 drops the `fair` case and turns `property` into `property=infinitelyOften`, and `CoverageTest` H2 counts 19 live and 57 pending.

## 5. Found, not fixed

- Property names (`Always_C_q`, `Eventually_C_q`, `LeadsTo_C_p_q`, `Angle_C_op`) are not registered in `Names`, so a model element with the same TLA+ name would clash without `NAME_CLASH`. TLC's SANY would then fail, which `TlcRunner` raises as `PluginError`: loud, not silent.
- A NoError run prints nothing on the console and exits 1 under `-q` (base behavior). The Live line's "4 distinct states" is only visible by running TLC on `out/`.
