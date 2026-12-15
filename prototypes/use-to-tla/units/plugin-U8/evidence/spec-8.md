# U8 spec: procedure calls in processes

Goal: the TLA+ plugin is never wrong in silence. Inside a process step, a call of an operation whose body holds a label lowers to a PlusCal procedure call, with a stack of return points per process and one frame variable per procedure parameter and local (inventory 1.12). The forms the plugin does not translate are refused with an explicit message (2.9, 2.10, the call half of 2.11).

Files next to this spec: `models/` (USE inputs written for this unit), `judges/` (the PlusCal judge of #204), `runs/base/` and `runs/tried/` (transcripts, `-q` exit codes and TLC summaries), `fix-8.diff`, `fix-8-tests.diff`. The handover models are under `p2p/tla-plugin/handover/models/b/`.

Command of every claim, from a folder holding `model.use`: `script.cmd` holds the one line `tla -check -tlc <tla2tools.jar> out`, then `java -jar $USE_HOME/lib/use-gui.jar -H=$USE_HOME -nogui -nr -q model.use script.cmd < /dev/null` for the exit code, and the same without `-q` for the transcript. A check that passes prints no line after the command and exits 0. State counts come from TLC on the written files: `java -cp <tla2tools.jar> tlc2.TLC -workers 1 -config <M>.cfg <M>.tla` in `out/`.

## 1. Behavior today

Every call statement in a process step is refused, whatever the callee. Measured on the U7 head with the Bazel-built plugin:

| Model | `-q` exit | Transcript line |
| --- | --- | --- |
| `u9b-proc.use` | 2 | `Error: tla: UNKNOWN_STATEMENT Inc::run: statement MObjectOperationCallStatement is not supported.` |
| `refuse-recursive-procedure.use` | 2 | `Error: tla: UNKNOWN_STATEMENT Inc::run: statement MObjectOperationCallStatement is not supported.` |
| `refuse-procedure-result.use` | 2 | `Error: tla: UNKNOWN_STATEMENT Inc::run: statement value MRValueOperationCall is not supported.` |
| `models/nest.use`, `models/undef-receiver.use`, `models/refuse-call-forms.use` | 2 | `Error: tla: UNKNOWN_STATEMENT P::run: statement MObjectOperationCallStatement is not supported.` |

The refusal is explicit, so today is not wrong in silence. It refuses a construct that PlusCal translates (b-55), and names the wrong rule for b-57 and b-58.

## 2. Behavior required

Gate line after U8: `claims live=43 pending=33 failed=0 surviving-mutants=0` (U8 joins `closed-units.txt`; its three rows b-55, b-57 and b-58 go live).

| # | Input | Expected | `-q` exit | Judge | Mutant it kills |
| --- | --- | --- | --- | --- | --- |
| C1 (b-55) | `u9b-proc.use` | No line after the command. `out/Proc.tla` and `out/Proc.cfg` written. TLC: `No error has been found`, `39 distinct states found`. | 0 | `judges/b/u9b/Proc.tla` with `Judge.cfg`: 39 distinct states | A spec that inlines each labelled callee as one step (IR mutation: replace each `ProcCall` and its `Goto` by the callee's statements, then the `Goto`): fewer states, so the count and the projection differ |
| C2 (b-57) | `refuse-recursive-procedure.use` | `Error: tla: RECURSIVE_PROCEDURE Lock::rec: a recursive procedure, Lock::rec (a procedure that can call itself) is not supported.` No file under `out/`. | 2 | none (refusal) | `DisableRule(RECURSIVE_PROCEDURE)`: the refusal is absent |
| C3 (b-58) | `refuse-procedure-result.use` | `Error: tla: PROCEDURE_RESULT Lock::f: a labelled operation with a result type, Lock::f (a procedure returns no value) is not supported.` No file under `out/`. | 2 | none (refusal) | `DisableRule(PROCEDURE_RESULT)`: the refusal is absent |
| C4 (#204) | `models/nest.use`: nested calls (`outer` calls `inner`), a call that returns to the loop label `L`, a `goto Z` after a call | No line after the command. TLC: `No error has been found`, `196 distinct states found`. | 0 | `judges/Nest.tla` (PlusCal, translated with `pcal.trans`, `Nest.cfg`): 196 distinct states | A return that does not restore the callee's frame variables from the popped frame: the count differs (not measured) |
| C5 (1.13) | `models/undef-receiver.use`: the receiver `self.c` is undefined | `Error: tla: DEADLOCK after 0 steps`. The one state has the process at `S` and an empty stack: the call step is disabled, as USE fails the call and leaves the process at its label. | 2 | USE: the call on an undefined receiver fails and the process stays at `S` (inventory 1.13) | A call that does not guard its receiver: the process enters the procedure (not measured) |
| C6 (2.11, 2.10) | `models/refuse-call-forms.use` | `Error: tla: UNKNOWN_STATEMENT P::run: a statement after the call of C::inner in the same step (the statement after a procedure call needs a label) is not supported.` and `Error: tla: SETTING_TWO_ROLES C::rec: operation has two roles: calls and procedure` | 2 | none (refusal) | `DisableRule(UNKNOWN_STATEMENT)` drops the first line |
| C7 (2.9, tail call) | `models/refuse-tail-call.use` | `Error: tla: UNKNOWN_STATEMENT C::tail: a call that ends the body of the procedure C::tail (a tail call) is not supported.` | 2 | none (refusal) | `DisableRule(UNKNOWN_STATEMENT)` |
| C8 (keeps working) | Every U6 and U7 process claim (`u9a-race.use` 13, `u9a-locked.use` 17, `u4a-choice.use`) | Unchanged: `bazel test //plugins/TlaPlugin/...` passes | 0 | Their existing judges | none |

C1 projection, for the claim harness: one row per TLC state where `Lock` is not `{}`: `Lock_n`, `Lock_free`, then per process its pc, its stack as the list of return pcs, and the frame variables `k` and `t` of `add` with `Undef` read as the judge's initial value. The judge's rows come from the same projection of `Proc.tla`'s states (`pc`, `stack[self][i].pc`, `k`, `t`). Measured: both specs give 39 distinct states; the row-by-row equality is not measured yet.

Refusal sites: a refusal names the callee for 2.9 and 2.10 (`Lock::rec`, `Lock::f`, `C::tail`, `C::rec`) and the calling operation for 2.11 (`P::run`), as `ProcessClaims.refusals` reads them.

## 3. Where the change goes

Data shape first (`api/Ir.java`):

```
record Processes(OpRef op, Body body, List<Procedure> procedures) implements Action   // new field; old 2-arg constructor kept
record Procedure(OpRef op, List<String> params, Body body)   // cut as a process body; Goto(Done) returns
record ProcCall(OpRef callee, Expr receiver, List<Expr> args) implements Stmt   // always followed by Goto(return label)
Body.calls(): List<ProcCall>   // the calls at any depth of If, Either, With
```

State encoding (`core/Emitter.java`), for a process operation with base name `B` (`Inc_run`) and a procedure with base name `Q` (`Lock_add`):

| Variable | Initial value | Meaning |
| --- | --- | --- |
| `B_stack` | `[r \in pool |-> <<>>]` | Frames, head first, one record per pending return: `[pc |-> L, self |-> .., <param> |-> .., <local> |-> ..]` |
| `B_Q_self`, `B_Q_<param>`, `B_Q_<local>` | `[r \in pool |-> Undef]` | The callee's receiver, parameters and locals, per process |
| `B_pc` | first label | Takes the procedure's labels while it runs |

- Call (`ProcCall` then `Goto(L)`): guard `receiver # Undef` when the receiver can be undefined (1.13); push `[pc |-> "L", f |-> B_Q_f[r] for each frame variable f]`; set `B_Q_self[r]` to the receiver, each parameter to its argument, every other frame variable to `Undef`; set `B_pc[r]` to the callee's first label. One step.
- Return (`Goto(Done)` in a procedure body): `B_pc[r] := Head(B_stack[r]).pc`, each `B_Q_f[r] := Head(B_stack[r]).f`, `B_stack[r] := Tail(B_stack[r])`. Part of the step that reaches the end, as PlusCal's `return`.
- Each procedure step is an action `B_<label>(r)`, joined into `B(r)`, so fairness on `B` covers it.

Components (`shape.md`): the read stage (`BodyLowering.cut`, `BodyLowering.value`, `StateLowering.operation` and a new `StateLowering.procedures`) builds `ProcCall` and `Procedure`; core `ModelAnalysis` refuses recursion and the tail call over the IR; `Emitter` writes the encoding. No port signature changes. Root cause of today's refusal: `BodyLowering.statement`, `default -> unknown(s)` takes every `MObjectOperationCallStatement`; `BodyLowering.value` sends `MRValueOperationCall` to `UNKNOWN_STATEMENT`.

## 4. Smallest change

1. `BodyLowering.cut`: in a process body, `MObjectOperationCallStatement` lowers to `ProcCall`, then the continuation, which must be exactly one `Goto`; anything else refuses 2.11. A callee whose body holds no label is refused (`UNKNOWN_STATEMENT`), a labelled callee with a result type refuses `PROCEDURE_RESULT`. `BodyLowering.value` refuses `PROCEDURE_RESULT` for a labelled callee used as a value (b-58).
2. `StateLowering.procedures`: from the process body, lower each reachable callee once with `lowerProcess` (memoized by `OpRef`, so a recursive graph ends). A callee with a `calls` line refuses `SETTING_TWO_ROLES` (2.10).
3. `ModelAnalysis.recursion`: a procedure that reaches itself through `ProcCall` edges refuses `RECURSIVE_PROCEDURE`; otherwise a `ProcCall` followed by `Goto(Done)` in a procedure refuses the tail call. Late process creation also scans procedure bodies (2.1).
4. `Emitter`: the variables, initial values, procedure actions, call and return above. `Ctx` gains `frame` (the prefix of the body's locals) and `proc`.
5. `build/baseline/entries/TlaPlugin.jar.txt`: `Ir$ProcCall.class` and `Ir$Procedure.class`.

Tried diff: `fix-8.diff` (main code, 6 files, 295 insertions, 6 deletions with the entries file) and `fix-8-tests.diff` (the entries file). Both apply to the U7 head. Run on it, measured:

- `bazel build //use-assembly:use_home`: exit 0. Every claim C1 to C7 gives the output in section 2 (`runs/tried/`).
- `bazel test //plugins/TlaPlugin/... //use-assembly:release_entries_test`: 37 of 39 pass in one run; `release_entries_test` failed before the entries were added, and `it_ChoiceClaimsTest` timed out at 60 s under the parallel run. Rerun of both alone: both pass (ChoiceClaims in 18.5 s).
- `gate.sh` at `live=43`: not run. It needs the claim harness routing of b-55, b-57 and b-58, which `fix-8-tests.diff` does not hold.

Decisions the plan leaves to the unit:

| Decision | Chosen | Rejected |
| --- | --- | --- |
| Call encoding | PlusCal's: one `stack` per process set, frame variables per procedure (shape.md, emitter section) | Label expansion per call site: same state count for a non-recursive graph, but the pc values no longer match the judge's, so the projection needs a map |
| Procedure scope | Per process operation (`B_Q_*`): a procedure called by two process classes gets frames for each | One frame set per procedure over the union of pools |
| Unlabelled callee (`InlineCall`) | Refused with `UNKNOWN_STATEMENT` naming the callee | Inlining: no U8 claim proves it, and inlining needs a scoped substitution of `self` and the parameters in the emitter |
| Refusal codes for 2.10, 2.11 and the tail call | Existing codes: `SETTING_TWO_ROLES` (a calls line), `UNKNOWN_STATEMENT` with the rule in the message (after-call statement, tail call), as `inChoice` already does; `GENERALIZATION` already makes "a call that can run more than one operation" unreachable; class-qualified names make "two operations with a procedure's name" unable to clash | New codes in `model/tla-plugin.use`: a self-model change and regeneration for messages the user already reads |
| Stage of `PROCEDURE_RESULT` | Read stage (`BodyLowering`): the IR has no result type | `ModelAnalysis`, as `coverage.tsv` names: its component cell should read `BodyLowering` |
| Tail call | Refused (2.9): its return pc would be `Done`, which ends the process | PlusCal's tail-call frame reuse |

## 5. Found, not fixed

- Two procedures, or a procedure and its process, with the same label give two TLA+ definitions of one action name: TLC fails to parse. Loud, not silent; a `NAME_CLASH` check would refuse it earlier.
- `it_ChoiceClaimsTest` can exceed its 60 s timeout when `//plugins/TlaPlugin/...` runs in parallel (18.5 s alone). Not checked on the base.
- Perf binding 6.4 (39 and 19): the 19-state judge `ProcRace.tla` has no USE model run in this spec.
- `verify-tla-plugin-process` is not yet maintained with procedure calls (the plan's Formal line).
