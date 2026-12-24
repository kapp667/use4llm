# Spec of U5: labelled bodies and await

Goal: the TLA+ plugin is never wrong in silence. U5 makes the plugin cut the body of an operation run by call records (`@tla(calls="N")`) into TLA+ steps, with a program counter per call record. Every construct the cut does not handle is refused with a named code.

Models are under `p2p/tla-plugin/handover/models/b/`, judges under `p2p/tla-plugin/handover/judges/b/`. Every judge is PlusCal: run `pcal.trans -nocfg` on a copy, then TLC with `-workers 1` and the judge's `.cfg`.

## 0. Data shape

| Type | Where | Fields | Crosses |
| --- | --- | --- | --- |
| `Ir.CallRecords` (new `Ir.Action`) | `api/Ir.java` | `OpRef op, int records, List<Expr> pres, Map<String, Expr> params, Body body`. `params` maps each parameter to its domain, an `Ir.SetLit` of literals | read to core, in `LoweredModel` |
| `Ir.Invariant` | `api/Ir.java` | adds `boolean quiescent`, set by `at="quiescent"` | read to core |
| `Ir.Goto` (new `Ir.Stmt`) | `api/Ir.java` | `LabelRef target`. `Done` ends the call | read to core |
| `Ir.Body` | unchanged | `List<Step> steps`. `steps[0]` is labelled with the operation's name and runs when a record starts | |
| `Ir.Step` | unchanged | `LabelRef label, Optional<Expr> await, List<Stmt> stmts`. `await` is set only on the step an `await` opens. Every step of a `CallRecords` body ends each path with a `Goto` | |
| program counter | `Emitter` only | variable `<Cls>_<op>_pc : [1..N -> STRING]`, values `"Idle"`, a label, `"Done"`. Variable `<Cls>_<op>_self : [1..N -> Cls \cup {Undef}]` | not in the IR |
| frame | `Emitter` only | one variable `<Cls>_<op>_<x> : [1..N -> value \cup {Undef}]` per parameter and per assigned local `x`, Init `Undef`. A step reads `<Cls>_<op>_<x>[r]`. An `AssignLocal` writes entry `r`. The first step binds each parameter with `\E x \in <domain>` and stores it | not in the IR |
| end label | `read` | `Goto(Done)` ends a call. With `reuse`, the root ends with `Goto(Idle)`, so the record can start again | in the IR, a `LabelRef` |

`Ir.CallStep` (settings step) keeps one step and no `Goto`. `BodyLowering.lower` is unchanged for it.

## 1. Behavior today

Measured on `origin/TLA+` (97086d2e), Bazel-built plugin, `tla -check -tlc <jar> out`. Transcripts: `today/summary.txt`.

| Model | Output | `-q` exit |
| --- | --- | --- |
| `u8-loop.use` | `Error: tla: UNKNOWN_MODEL_ELEMENT Buf::consume: the ConcurrentCalls role of Buf::consume is not lowered yet` | 2 |
| `u8-busy.use` | same for `B::take` | 2 |
| `u8-block.use` | same for `Buf::blockwait` | 2 |
| `refuse-while-await.use` | same for `Buf::consume` | 2 |

Root cause: `StateLowering.operation` refuses every `ConcurrentCalls` role (`read/StateLowering.java`, the `role instanceof ConcurrentCalls || role instanceof ProcessBody` branch). `ModelAnalysis` also refuses it as `later(op, "calls")`. `BodyLowering` has no case for `MLabelledStatement`, `MGotoStatement` or `MAwaitStatement`. `Emitter` has no program counter.

## 2. Behavior required

Projection P(attrs): the set of tuples of the listed attributes of the one object, over the states of TLC's `-dump` where the object exists (`<Cls> # {}`). For a judge, the same tuple of its variables. The tool is `proj.py`.

| # | Claim | Input | Expected | Judge | Broken variant it kills |
| --- | --- | --- | --- | --- | --- |
| C1 | b-43 | `u8-loop.use` | No `Error:` line. `out/LoopToy.tla` and `.cfg` stay. TLC: `No error has been found`. P(n,got,puts,started) = the judge's 13 tuples (`proj/u8-loop.judge.txt`) | `u8/Loop.tla`, `Judge.cfg`: 29 distinct states | a step boundary at a holding await (lowering emits `Goto(await_k)` without the `If`) |
| C2 | b-44 | `u8-if.use` | TLC: no error. P(n,log,puts) = judge's 6 | `u8/If.tla`: 10 states | a spec that blocks at the await even when it holds |
| C3 | b-45 | `u8-busy.use` | TLC: no error, invariant `idle` holds. P(busy) = `{FALSE}` | `u8/Busy.tla`: 2 states | a cut at a holding await: `busy = TRUE` is reachable and `idle` is violated |
| C4 | b-38 | `i193-entry.use` | TLC: no error. P(n,k) = judge's 6 | `i193/Judge.tla`: 13 states | a jump back to the opening label that ends the call: 2 tuples |
| C5 | b-48 | `u3b-goto-holds.use` | TLC: no error. P(n) = `{0,1,2,3}`, so `n := 9` is never reached | `u3b/JudgeHolds.tla`: 7 states | a spec that drops the goto: n = 9 reached, invariant `below` violated |
| C6 | b-39 | `refuse-while-await.use` | `Error: tla: UNLABELLED_WHILE_AWAIT Buf::consume: a while that holds an await with no label (a while that holds an await must carry a label) is not supported.` No file in `out/`. Exit 2 | none | a generator that runs the loop through the await in one step |
| C7 | b-46 | `u8-block.use` | `Error: tla: AWAIT_IN_NESTED_BLOCK Buf::blockwait: an await inside a nested begin ... end block is not supported.` No file in `out/`. Exit 2 | none | a generator that ignores the nested await |
| C8 | b-20 | `g1-racy.use` | Shell: `Error: tla: INVARIANT_VIOLATED total after 7 steps`, `-q` exit 2. `out/Racy.tla` and `.cfg` stay. TLC on them: `Error: Invariant total is violated.` | `g1/TransferRacy.tla`, `racy.cfg`: `Error: Invariant Total is violated.` | each transfer run as one step (the model without its `label` lines). No `Error:` line, and TLC finds no error |
| C9 | b-19 | `g1-locked.use` | No `Error:` line. `out/Locked.tla` and `.cfg` stay. The cfg holds `INVARIANT total`, `INVARIANT atMostOne` and `PROPERTY LeadsTo_Bank_busy_idle`. TLC: `No error has been found`, 156 distinct states (the judge's 155 plus the state before the `Bank` exists). Q(a,b,holders,callers) = the judge's 15 tuples (`tried2/locked.judge.txt`) | `g1/Transfer.tla`, `fair.cfg`: 155 states, no error. `unfair.cfg`: `BusyLeadsToIdle` violated | a spec that drops the weak fairness (the model without `fair="weak"`). Output `Error: tla: PROPERTY_VIOLATED LeadsTo_Bank_busy_idle after 4 steps`, exit 2 |
| C10 | keep | `probe-soil.use` (`StepsIrTest.L11`) | all U3 refusals stay: `UNLABELLED_WHILE` on `C::op_while_unlabelled`, `FOR_LOOP`, `OUTPUT_STATEMENT`, `ENUM_TYPE`, `UNKNOWN_STATEMENT`. `op_while_labelled` and `op_label_only` are no longer refused | U3 claims | |
| C11 | keep | every U1 to U4 claim | unchanged output: `CallStep` lowering is untouched | `ClaimHarness` | |

Q is the projection of C9, computed by `proj2.py`. It is the tuple (a, b, holders, callers), where callers is the sorted multiset of (pc, amount) of the records that are not idle. Records are interchangeable and an idle record carries no data, so the judge's 155 states give 15 tuples. Plugin labels map to the judge's labels (`Idle` to `Entry`, `debit` to `Debit`). With the raw pc tuple in place of callers, both sides give 23 tuples, also equal.

C1 to C10 pass on the tried diff (measured in `tried2/`). The five projections of C1 to C5 are `EQUAL`, the Q of C9 is `EQUAL`, and the verdict of C8 equals the judge's.

Broken variants, measured on the tried diff (`tried2/mut/`):

| Variant | Claims run | Result |
| --- | --- | --- |
| M1: the await always cuts (`Goto(await_k)` without the `If`) | C1, C2, C3 | C3 fails with `Invariant idle is violated`. C1 and C2 pass, because the cut adds only states where the pc moved and P ignores the pc. Only C3 kills M1 |
| M2: the lowering drops the `goto` | C5, C4 | Both fail. C5 gives `Invariant below is violated`, and the projection of C4 differs |
| M3: `holdsAwait` always false | C6, C7 | Both fail. The refusal codes become `UNLABELLED_WHILE` and `NESTED_BLOCK` |
| C8 variant: `g1-racy.use` without labels | C8 | Fails. TLC finds no violation |
| C9 variant: `g1-locked.use` without `fair="weak"` | C9 | Fails with `PROPERTY_VIOLATED` |

The base refuses C1 (`hidden/base-live.txt`).

New gate line, with U5 in `closed-units.txt` and the nine rows of `coverage.tsv` live: `claims live=28 pending=48 failed=0 surviving-mutants=0`.

## 3. Where the change goes

- `api/Ir.java`: `Action` permits `CallRecords`. `Stmt` permits `Goto`.
- `read/StateLowering.operation`: a `ConcurrentCalls` role with a body and no parameter lowers to `Ir.CallRecords(op, records, pres, BodyLowering.lowerSteps(...))`. The return type becomes `Optional<Ir.Action>`.
- `read/BodyLowering.lowerSteps` (new): the step cut. `cut(nodes, cont)` walks a flat statement list. A label starts a step and ends the current one with `Goto(label)`. A labelled `while` is the step `If(cond, cut(body, [Goto L]), cut(after, cont))`. An `await g` becomes `If(g, rest, [Goto(await_k)])` plus the step `await_k` with `await = g` and `stmts = rest`. An `if` carries its continuation inside both branches. A `goto` ends the path. The root body ends with `Goto(Done)`. Labels of the root list that only a `goto` reaches still get their step. Refusals: unlabelled `while` (`UNLABELLED_WHILE`, or `UNLABELLED_WHILE_AWAIT` when it holds an await), any block other than the root (`NESTED_BLOCK`, or `AWAIT_IN_NESTED_BLOCK`, #242 N5), a local variable (`UNKNOWN_STATEMENT`).
- `read/StateLowering.operation`: a parameter of a `ConcurrentCalls` role takes its domain from `param_<x>`. With no domain, it is refused as `UNKNOWN_MODEL_ELEMENT`. With `reuse`, the end label is `Idle`. `invariants()` sets `quiescent` from the invariant's settings.
- `read/BodyLowering.cut`: a local assignment lowers as in a settings step.
- `core/ModelAnalysis`: no `ConcurrentCalls` refusal. `at="quiescent"` is refused only in a model with no `ConcurrentCalls` role.
- `core/CheckPlanner.plan`: the fairness of a `ConcurrentCalls` role goes into `CheckPlan.fairness`, as for a settings step.
- `core/Emitter`: the frame variables. The first step binds the parameters. An `AssignLocal` in a call record writes its frame entry. The fairness of a call record is `\A r \in 1..N : WF_vars(<Cls>_<op>(r))`, as PlusCal writes `fair process`. A quiescent invariant is `(\A r \in 1..N : <Cls>_<op>_pc[r] \in {"Idle", "Done"}) => <body>`, as the judge's `Total` is `(\A i : pc[i] = "Entry") => ...`.
- `core/Emitter`: the variables `_pc` and `_self` (Init: `"Idle"` and `Undef`), one action `<Cls>_<op>_<label>(r)` per step, `<Cls>_<op>(r)` as their disjunction, `\E r \in 1..N : <Cls>_<op>(r)` in `Next`, and `Terminating` (every record `Done`, `UNCHANGED vars`), as PlusCal writes it, so that a finished run is no deadlock. The first step checks the preconditions, binds `self` and runs from `"Idle"`. `run` handles `Goto` by writing the `_pc` entry and stopping the path.
- `build/baseline/entries/TlaPlugin.jar.txt`: `Ir$CallRecords.class`, `Ir$Goto.class`.

## 4. Smallest change and the tried diff

`fix-5.diff` has 544 lines, `src/main` only: 6 files, 332 lines added, 14 removed. `fix-5-tests.diff` has 40 lines: the entries file and `StepsIrTest.L11`.

| Command on the tried diff | Exit |
| --- | --- |
| `bazel build //use-assembly:use_home` | 0 |
| `bazel test //plugins/TlaPlugin/... //use-assembly:release_entries_test` | 0, 34 of 34 tests pass (`tried2/bazel-test.log`) |
| `hidden/live-check.sh` | 0 (`tried2/live.txt`). 1 on the base |
| `run.sh` on the nine claim models, TLC on `out/`, projections | every claim passes (section 2) |
| broken variants | each fails its claim, except that M1 survives C1 and C2 (section 2) |
| `gate.sh` at `live=28` | not run |

The diff holds the five parts that C8 and C9 need: parameters, frame locals, `reuse`, weak fairness per record, and `at="quiescent"`. None of them needed a refusal.

## 5. Decisions the plan leaves to the unit

| Decision | Chosen | Rejected |
| --- | --- | --- |
| Author label right before an `await` (#198): `label L: await g; s` | Step `L` is `If(g, s..., Goto(await_k))`, and `await_k` opens with `g`. The author label always starts its own step, and the await adds a step only where it blocks. One code path for every await | Merging `g` into step `L` as its opening `await`. It removes one pc-only transition but needs a second path. Projected states are equal in both (inferred, from C3) |
| Reading of protocol log row 86 (issue 239 item 11) | Log a D1 row: row 86's decision cell covers only its two runs, an await in a labelled `while` (13 states) and in an `if` branch (6 states). An await in a nested block stays refused (`AWAIT_IN_NESTED_BLOCK`), as `shape.md` "An await inside a nested block: refuse" says | Reading "await at any depth" literally: no judge checks a block local across an await |
| Run that ends with every call `Done` | `Terminating` stutter, as PlusCal | `CHECK_DEADLOCK FALSE` for every calls model: it hides real deadlocks |
| Name of the step an await opens | `await_<k>` in body order | a user-facing name: none exists in SOIL |
| Where a local of a call record lives | A frame variable per local and per record, for every assigned local, as PlusCal's process variables | Only the locals read in a later step than their write. It saves states only in models with step-local temporaries, and it needs a liveness pass |
| `reuse` | The root ends with `Goto(Idle)`. The record starts again from the first step with new parameters. Frames keep their last values, as the judge's process variables do | Frames reset to `Undef` at `Idle`. It adds states that the judge does not have |
| Fairness of call records | `\A r \in 1..N : WF_vars(<Cls>_<op>(r))`, one conjunct per record, as `fair process` | `WF_vars(\E r : ...)`. It is weaker, and a starving record is not forced to run |
| `at="quiescent"` | The invariant holds where every record is `Idle` or `Done` | The invariant checked only in `Terminating`. With `reuse`, no state is terminal |

## 6. Found, not fixed

- A user label named `await_1` clashes with the implicit await label. The tried diff does not check it (inferred, read in the diff).
- A `goto` to a label nested in a `while` or `if` after an earlier `goto` gets no step and the record stalls at that pc. The tried diff does not refuse it (inferred).
- With `reuse`, the generated `Terminating` disjunct can never hold, because no record reaches `Done`. It is dead text in the spec (measured in `tried2/g1-locked/out/Locked.tla`).
- A parameter or a local named `self` or `r` clashes with the names bound in the first step. The diff does not check it (inferred).
- Claims C1 and C2 do not kill M1, the cut at a holding await, because P ignores the pc. C3 kills M1 (measured).
- `tla -check` prints nothing on a `NoError` verdict, and the `-q` run then exits 1 (measured on `origin/TLA+` with `e1-counter.use` and on the tried diff with `u8-loop.use`). A base problem, so the claims check TLC on the files left in `out/`.
