# Spec of U6: processes

Goal: the TLA+ plugin is never wrong in silence. U6 makes the plugin lower a USE `process` operation into a PlusCal-style process set, one process per object of its class in the initial state, and refuse with a named code every process shape it does not lower.

Models are under `p2p/tla-plugin/handover/models/b/`, judges under `p2p/tla-plugin/handover/judges/b/u9a/`. `Await.tla` and `Goto.tla` hold only PlusCal: run `pcal.trans -nocfg` on a copy first. Every TLC run uses `-workers 1`. The shell command is `tla -check -tlc <jar> out`, run with `java -jar use-gui.jar -H=<home> -nogui -nr model.use script.cmd`, and again with `-q` for the exit code. Evidence files named below sit next to this spec.

## 0. Data shape

| Type | Where | Fields | Crosses |
| --- | --- | --- | --- |
| `Ir.Processes` (new `Ir.Action`) | `api/Ir.java` | `OpRef op, Body body`. The process class is `op.cls()`. `body.steps().get(0).label()` is the first program counter of every process | read to core, in `LoweredModel` |
| `Ir.Step` | unchanged | In a process, `await` is set exactly when the step's first statement is an `await`; the step is then enabled only where it holds. Every path of every step ends with a `Goto` | read to core |
| `ProcessBody` | `api/ProcessBody.java`, unchanged | `Fairness fair`, from `fair process` (`SettingsDraft` already reads `MOperation.isProcess()` and `processFairness()`) | `Settings`, read to core |
| program counter | `Emitter` only | `<Cls>_<op>_pc : [PoolSet(Cls) -> STRING]`. Init: every pool value maps to the first label. Values: a label or `"Done"`. Keyed by the object, as PlusCal keys `pc` by `self` | not in the IR (#242 N6: the `pc` key of `State` is the pool value of the process's object) |
| frame | `Emitter` only | `<Cls>_<op>_<x> : [PoolSet(Cls) -> value \cup {Undef}]`, Init `Undef`, one per assigned local `x` | not in the IR |
| step action | `Emitter` only | `<Cls>_<op>_<L>(r) == (r \in Cls) /\ (<pc>[r] = "L") /\ (<await> /\ <body>)`, with `self` read as `r`. `<Cls>_<op>(r)` is their disjunction. `Next` holds `(\E r \in Cls : <Cls>_<op>(r))` | |
| end | `Emitter` | `Terminating` gains `(\A r \in Cls : <pc>[r] = "Done")`, shared with the call records of U5 | |
| fairness | `CheckPlan.fairness` | `ProcessBody.fair` when not `NONE`. Emitted as `(\A r \in PoolSet(Cls) : WF_vars(<Cls>_<op>(r)))`, or `SF_vars` | core |

The process set is fixed: `ModelAnalysis` refuses any creation of a process-class object outside the `init` operation (2.1, 2.2). A pool value that is no object of the class in the initial state stays at its first label and never steps, because each step action requires `r \in Cls`.

## 1. Behavior today

Measured on the worktree head (289ee1df), Bazel-built plugin. Transcripts: `today/<model>/transcript.txt`, summary `today/summary.txt`.

| Model | Output | `-q` exit |
| --- | --- | --- |
| `u9a-locked.use`, `u9a-loop.use`, `u9a-race.use`, `u9a-await.use`, `u9a-goto.use`, `refuse-late-await.use`, `refuse-spawn.use`, `refuse-noinit.use` | `Error: tla: UNKNOWN_MODEL_ELEMENT Inc::run: the ProcessBody role of Inc::run is not lowered yet` | 2 |

Root cause: `read/StateLowering.operation` refuses every `ProcessBody` role (the branch `role instanceof ConcurrentCalls || role instanceof ProcessBody`). `core/ModelAnalysis.check` also refuses it as `later(op, "process")`. `Ir.Action` has no process variant, `BodyLowering` has no process cut, and `Emitter` has no process set.

## 2. Behavior required

P(...) is the set of tuples of the listed variables over TLC's `-dump` states where the objects exist. Plugin names map to judge names: `Counter_n[Counter_1]` to `n`, `Counter_free[Counter_1]` to `free`, `Inc_run_pc[Inc_i]` to `pc["p<i>"]`, `Inc_run_t[Inc_i]` to `t["p<i>"]`, with `Undef` read as the judge's initial `0`. Tool: `proj.py`.

| # | Claim | Input | Expected | Judge | Broken variant it kills (measured, `mut/`, `mut-summary.txt`) |
| --- | --- | --- | --- | --- | --- |
| C1 | b-51 | `u9a-locked.use` | No `Error:` line. `out/Locked.tla` and `out/Locked.cfg` stay, cfg has `CHECK_DEADLOCK TRUE`. TLC on them: `No error has been found`, `17 distinct states found`. P(n, free, pc, t) equals the judge's 17 tuples (`tried/locked-proj.txt`: `generated 17 judge 17 EQUAL`) | `Locked.tla`, `Judge.cfg`: 17 states | `AwaitDropped`, the step `Acq` without its await: 43 states, the lost update n = 1 is reached |
| C2 | b-50 | `u9a-goto.use` | No `Error:` line. TLC: no error, `10 distinct states found` | `Goto.tla`, `Judge.cfg`: 10 states | `GotoEndsProcess`, the `goto Start` writes `"Done"`: 5 states |
| C3 | b-52 and the deadlock half of b-24 | `u9a-await.use` | Shell: `Error: tla: DEADLOCK after 1 steps`, `-q` exit 2. `out/Aw.tla` and `out/Aw.cfg` stay. TLC on them: `Deadlock reached`, `2 distinct states found`. The deadlock state has n = 1 and pc `"W"` | `Await.tla`, `Judge.cfg`: 2 states | `AwaitIgnored`, the step `W` without its await: 3 states, n = 2 reached |
| C4 | b-24 | `u9a-race.use` | No `Error:` line. cfg `CHECK_DEADLOCK TRUE`. TLC: no error, `13 distinct states found` | `Race.tla`, `Judge.cfg`: 13 states | `TerminatingDropped`, `Next` without `Terminating`: `Deadlock reached` |
| C5 | b-18 | `u9a-loop-done.use` (section 5, decision 7) | No `Error:` line. cfg holds `PROPERTY Eventually_Counter_allDone`. `Spec` holds `(\A r \in {Inc_Pool[i] : i \in 1..Len(Inc_Pool)} : WF_vars(Inc_run(r)))`. TLC: no error, `25 distinct states found` | `Loop.tla`, `AllDone.cfg`: no error, 25 states | `ProcessFairnessDropped`: `Temporal property Eventually_Counter_allDone was violated` |
| C6 | b-17 | `u9a-loop-done-unfair.use` (`fair process` made `process`) | Shell: `Error: tla: PROPERTY_VIOLATED Eventually_Counter_allDone after 6 steps`, `-q` exit 2. `Spec == Init /\ [][Next]_vars`. TLC: property violated, 25 distinct states | `LoopUnfair.tla`, `AllDone.cfg`: `AllDone was violated`, 25 states | `ProcessFairnessAdded`, the weak fairness of C5 added: no error |
| C7 | b-47 | `refuse-late-await.use` | `Error: tla: AWAIT_NOT_FIRST Inc::run: an await that does not open its step (an await of a process must be the first statement of its step) is not supported.` `-q` exit 2. No file in `out/` | none | `DisableAwaitNotFirst` (the code in the disabled set): the code becomes `UNKNOWN_STATEMENT` |
| C8 | b-53 | `refuse-spawn.use` | `Error: tla: LATE_PROCESS_CREATION Counter::spawn: a step that can create an instance of the process class Inc (the process set is fixed in the initial state) is not supported.` exit 2, no file | none | `DisableLateProcessCreation`: generation goes on and writes the spawn |
| C9 | b-54 | `refuse-noinit.use` | `Error: tla: PROCESS_WITHOUT_INIT Inc::run: a process operation in a model with no init operation (the process set is the instances of Inc in the initial state, so the model needs an init operation) is not supported.` exit 2, no file | none | `DisableProcessWithoutInit`: generation goes on and writes an empty process set |
| C10 | keep | `u9a-loop.use` unchanged | No `Error:` line. TLC: no error, 25 distinct states (`tried/summary.txt`, TLC run in section 4) | `Loop.tla` | |
| C11 | keep | every U1 to U5 claim | Unchanged: `bazel test //plugins/TlaPlugin/...` passes on the tried diff | `ClaimHarness` | |
| C12 | 2.4 | `u9a-race-pre.use`: `u9a-race.use` with `pre ok: true` after the body of `Inc::run` | `Error: tla: UNKNOWN_MODEL_ELEMENT Inc::run: a precondition or a parameter of the process operation Inc::run (no caller binds or checks them) is not lowered yet` (the code's own template), `-q` exit 2, no file (`tried/u9a-race-pre/`) | none | a generator that drops the precondition: the model runs with no error |

The USE half of b-50 to b-52 (USE's `step p` reaches the judge's states, and refuses a step of a process blocked at `await`) is the reference semantics of `.claude/skills/verify-process`, which proves it against the same probes (read, not rerun here).

`DisableLateProcessCreation` and `DisableProcessWithoutInit` need `CheckPlanner.plan` to drop a `ModelAnalysis` refusal whose code is in its `disabled` set, as `Refusals.isDisabled` does for `Lowering`. Today `plan(in, disabled)` ignores `disabled` for `ModelAnalysis` (read: `core/CheckPlanner.java`, line 33). This is a test seam; the tried diff adds it (section 4).

Mutants run bounded: each TLC run of a claim or a mutant goes through `StepRun.bounded`, and a timeout or a TLC failure (exit code other than a verdict) is never counted as a kill.

New gate line, with U6 in `closed-units.txt` and the nine U6 rows of `coverage.tsv` given their `mutation` names above: `claims live=37 pending=39 failed=0 surviving-mutants=0`.

## 3. Where the change goes

- `api/Ir.java`: `Action` permits `Processes`. New `record Processes(OpRef op, Body body)`.
- `read/StateLowering.operation`: a `ProcessBody` role with a body lowers to `Ir.Processes(ref, BodyLowering.lowerProcess(...))`. A precondition or a parameter is refused (`UNKNOWN_MODEL_ELEMENT`, 2.4). A postcondition is already refused for every operation (`POSTCONDITION`).
- `read/BodyLowering.lowerProcess` (new): the U5 cut with a `process` flag. A body whose first statement is a label starts at that label; otherwise the first step carries the operation's name. `head(label, from, cont)` builds each step: in a process, an `await` that heads the step becomes the step's `await` and is not cut. `cut` refuses any other `await` of a process with `AWAIT_NOT_FIRST` (2.6). The call-record path is unchanged (`process` is false).
- `core/ModelAnalysis.check`: no `later(op, "process")`. `PROCESS_WITHOUT_INIT` on each process operation of a model with no `init` (2.3). `lateCreation`: `LATE_PROCESS_CREATION` on every `CallStep`, `CallRecords` or `Processes` whose body holds an `Ir.Create` of a process class, and on a `CreateStep` of a process class (2.1, 2.2). The `init` body is not checked: it is where the process set is made.
- `core/CheckPlanner.plan`: `ProcessBody.fair` goes into `CheckPlan.fairness`. `plan(in, disabled)` filters `ModelAnalysis` refusals by `disabled` (test seam).
- `core/Emitter`: variables, Init, step actions, `Terminating` and fairness as section 0 states. `run` already writes a `Goto` as `[<rec>_pc EXCEPT ![r] = L]` and a local as a frame entry; the process actions reuse both by passing `Ctx(false, op, base)`.
- `build/baseline/entries/TlaPlugin.jar.txt`: `org/tzi/use/tla/api/Ir$Processes.class`.
- `p2p/tla-plugin/handover/models/b/u9a-loop-done.use` and `u9a-loop-done-unfair.use`: the model copies of decision 7 (`models/` next to this spec), with their claim rows pointing at them.

## 4. Smallest change and the tried diff

`fix-6.diff`: 310 lines, `src/main` only, 6 files. `fix-6-tests.diff`: 12 lines, the entries line. Together 7 files, 169 lines added, 5 removed. Both apply to the worktree head. `patch.py` and `patch2.py` rebuild them on a fresh checkout.

| Command on the tried diff | Exit |
| --- | --- |
| `bazel build //use-assembly:use_home` | 0 |
| `bazel test //plugins/TlaPlugin/... //use-assembly:release_entries_test` | 0, 35 of 35 tests pass (`bazel-test2.log`, on the final diff) |
| `hidden/live-check.sh` | 0 on the tried diff, 1 on the base (`hidden/live-tried.txt`, `hidden/live-base.txt`) |
| `run.sh` on the eight models and the two model copies, TLC on `out/`, `proj.py` | every claim C1 to C10 as section 2 states (`tried/summary.txt`, `judge/summary.txt`) |
| the six broken variants of C1 to C6 | each fails its claim (`mut-summary.txt`) |
| `gate.sh` at `live=37` | not run: the harness rows, mutation classes and model copies are the test writer's |

## 5. Decisions the plan leaves to the unit

| # | Decision | Chosen | Rejected |
| --- | --- | --- | --- |
| 1 | Key of a process's `pc` and frames | The pool value of its object, over the whole pool; a step requires `r \in Cls` | `1..N` as call records (needs a `self` variable PlusCal does not have). Only the objects of the initial state (the emitter would need the value of `Cls` after the `init` call as text) |
| 2 | First program counter | The first label when the body opens with one, as PlusCal; else the operation's name | Always an operation-named first step that jumps to the first label: one more pc value, more states than the judge (inferred) |
| 3 | An `await` in a process | It heads its step and guards it, so a blocked process keeps its pc, as PlusCal and USE's `step p`. Any other place is `AWAIT_NOT_FIRST` | U5's `If(g, rest, Goto(await_k))` cut: a blocked process would move to `await_k`, a pc the judge does not have |
| 4 | Process fairness | `\A r \in PoolSet(Cls) : WF_vars(<Cls>_<op>(r))`, one conjunct per process, as `fair process`; the bound is constant | `\A r \in Cls` (a state-level bound in a temporal formula). `WF_vars(\E r : ...)`, which is weaker |
| 5 | 2.4, a contract on a process | Precondition or parameter refused as `UNKNOWN_MODEL_ELEMENT`; postcondition stays `POSTCONDITION` | A new refusal code: the codes are generated from the self-model, so it changes U2's model for one message |
| 6 | Class 4.3, a refusal reached through a call chain, the `init` operation and a helper | No operation call lowers before U8, so a chain or a helper is refused at the call statement by `BodyLowering`'s default branch, naming the caller. A creation inside `init` is accepted: it builds the process set. #202 stays with U8, where calls lower | Lowering calls now: the scope of U8 |
| 7 | b-17 and b-18 property | Model copies `u9a-loop-done.use` and `u9a-loop-done-unfair.use`: `Counter` gains `@tla(property="eventually") allDone() : Boolean = self.n = 4` | A property on the pc: USE cannot name a program counter |
| 8 | Deadlock in a process model | Checked (default on), with `Terminating` | `CHECK_DEADLOCK FALSE` as the judges' `Judge.cfg`: it would hide C3 |

Log row for decision 7 (protocol log, class D1):

`U6	oracle-gap	b-17 and b-18 run on model copies of u9a-loop.use (u9a-loop-done.use, fair; u9a-loop-done-unfair.use, unfair) whose Counter query allDone() is n = 4, standing for the judge's AllDone (every process at Done). Both reach the judge's verdict on 25 states. The copies are an oracle gap: the property reads n, not pc, so a spec that reaches n = 4 and then stops before Done would pass.`

## 6. Found, not fixed

- `tla -check` prints nothing on a `NoError` verdict, and its `-q` run exits 1 (measured on C1, C2, C4, C5). A base problem, noted in U5 too; the claims check TLC on `out/`.
- An `await` of a process reads `Counter_free[Inc_c[r]]` with no undefined guard: a process whose `c` is `Undef` makes TLC fail on a function application rather than block (read in `tried/u9a-locked/out/Locked.tla`, line 16). U5's await has the same shape.
- A user label named `Done` in a process clashes with the end value of its pc. Not checked (inferred).
- `ModelAnalysis.lateCreation` cannot see a creation through an operation call. No body can hold a call before U8, so it is safe today (inferred). U8 must walk the call graph.
- The base build prints two `NotJavadoc` warnings, a double Javadoc on `Ir.Invariant` and on `Emitter.Ctx` (measured in `build1.log`). The tried diff adds none.
- An environment `CreateStep` of a process class (`objects` with environment creation) is refused by the tried diff but no claim covers it (read in `fix-6.diff`).
