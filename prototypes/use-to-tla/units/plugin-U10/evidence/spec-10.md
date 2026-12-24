# Spec of U10: ENABLED

Goal: the TLA+ plugin is never wrong in silence. U10 lowers `p.oclIsEnabled()` to TLA+ `ENABLED` of the process action of `p` in an invariant, and refuses it everywhere else with refusal 2.20. The gate line after U10 is `claims live=48 pending=28 failed=0 surviving-mutants=0`.

## 1. Behavior today

Models: `p2p/tla-plugin/handover/models/b/u7-lock.use` (two workers, a lock, three invariants that read `w.oclIsEnabled()` under `W.allInstances()->exists`) and `refuse-enabled-body.use` (the same model whose step `Rel` assigns `self.oclIsEnabled()`). Command `tla out` without `-q` for the lines, with `-q` for the exit code.

| Model | Today | Exit (-q) |
| --- | --- | --- |
| refuse-enabled-body | 7 lines: `UNKNOWN_OPERATION W::run: operation oclIsEnabled(W) is not supported.`, then for each of `SomeoneCanMove`, `EnP1`, `EnP2` both `UNKNOWN_EXPRESSION Lock::<inv>: expression ExpAllInstances is not supported.` and `UNKNOWN_OPERATION Lock::<inv>: operation oclIsEnabled(W) is not supported.` | 2 |
| u7-lock | The same 6 invariant lines. No spec. | 2 |

Nothing is silent today, but the refusals name the wrong rule, and a model whose invariants read `ENABLED`, the U7 lock toy, cannot be checked at all. Under `-q` the shell prints no error line, so lines and exit codes are read in two runs.

## 2. Behavior required

| # | Input | Expected | Judge | Broken variant |
| --- | --- | --- | --- | --- |
| C1 (b-60) | `u7-lock.use`, the spec the plugin generates, with a probe operator `Row == PrintT(<<PcOf("p1"), PcOf("p2"), Lock_n[TheLock], Lock_free[TheLock], EnP1, EnP2>>)` appended, every `INVARIANT` line of the cfg replaced by `INVARIANT Row`, and `CHECK_DEADLOCK FALSE` | TLC: 9 distinct states. The 9 printed rows equal the judge's rows, listed under C1 below | `judges/b/u7/Lock.tla` with `Lock.cfg` (PlusCal, prints `ENABLED W("p1")` and `ENABLED W("p2")`): 9 states. USE's `p.oclIsEnabled()` equals it in each state (skill `verify-process`, scope `enabled`, read) | `EnabledFirstStepOnly`: `ENABLED W_run(` becomes `ENABLED W_run_Acq(`. Rows `<<"Acq","Crit",0,FALSE,FALSE,TRUE>>`, `<<"Acq","Rel",9,FALSE,FALSE,TRUE>>`, `<<"Crit","Acq",0,FALSE,TRUE,FALSE>>` and `<<"Rel","Acq",9,FALSE,TRUE,FALSE>>` differ (measured) |
| C2 (b-60) | `u7-lock.use`, `tla out` | No error line. `Lock.tla` holds `SomeoneCanMove == \A self \in Lock : (\E it__w \in W : (ENABLED W_run(it__w)))`, `EnP1 == \A self \in Lock : (\E it__w \in W : ((((W_id[it__w] = "p1")) = TRUE) /\ (ENABLED W_run(it__w))))` and the same `EnP2` with `"p2"`. `W_run(r) == W_run_Acq(r) \/ W_run_Crit(r) \/ W_run_Rel(r)`. `Lock.cfg` holds `INVARIANT SomeoneCanMove`, `INVARIANT EnP1`, `INVARIANT EnP2` | C1's judge | C1's mutant |
| C3 (b-60) | `u7-lock.use`, `tla -check -tlc <jar> out` | `Error: tla: INVARIANT_VIOLATED EnP2 after 1 steps`, exit 2 under `-q`. EnP2 is false in the state after `p1` takes `Acq`, where `p2` is blocked | Judge row `<<"Crit","Acq",0,FALSE,TRUE,FALSE>>` | a spec where ENABLED is always TRUE: no violation |
| C4 (failing lock) | `lock-fail.use` (u7-lock with `other : Lock` and `label Rel: self.other.free := true`; `other` is undefined, so USE fails and undoes `Rel`), C1's probe | TLC: 5 distinct states; the 5 rows equal the judge's | `judges/b/u7/LockFail.tla` with `LockFailShow.cfg`: 5 states. USE's values: `verify-process`, scope `enabledfail` (read) | C1's mutant gives different rows in the states where only `Crit` or `Rel` can move |
| C5 (b-62, 2.20) | `refuse-enabled-body.use`, `tla out` | Exactly these 4 lines, no file under `out/`, exit 2 under `-q`: `Error: tla: ENABLED_OUTSIDE_INVARIANT W::run: oclIsEnabled() is accepted in an invariant only, under and, or, not, implies, and exists or forAll over allInstances()` then, for `SomeoneCanMove`, `EnP1` and `EnP2` in that order, `Error: tla: ENABLED_OF_REFUSED_STEP Lock::<inv>: the invariant reads oclIsEnabled() of W::run, whose process is refused` | none (refusal). USE itself throws `oclIsEnabled() is evaluated only when no operation call or process step is open.` inside a step (`MSystem.isEnabled`, read) | `DisableEnabledOutsideInvariant`: the step's line disappears and the harness predicate fails |
| C6 (2.20) | `enabled-under-eq.use`: u7-lock with one invariant, `context Lock inv EqTrue: W.allInstances()->exists(w \| w.oclIsEnabled() = true)`, `tla out` | One line, `Error: tla: ENABLED_OUTSIDE_INVARIANT Lock::EqTrue: oclIsEnabled() is accepted in an invariant only, under and, or, not, implies, and exists or forAll over allInstances()`, no file, exit 2 under `-q` (measured) | none | `DisableEnabledOutsideInvariant`: no line, and `=` lowers with no operand |
| C7 | `enabled-not-variable.use`: u7-lock with `peer : W` and the one invariant `context W inv PeerEnabled: self.peer.oclIsEnabled()`, `tla out` | One line, `Error: tla: UNKNOWN_EXPRESSION W::PeerEnabled: expression oclIsEnabled() on a receiver that is not a variable is not supported.`, exit 2 under `-q` (measured) | none | a lowering that accepts any receiver: TLA+ gives FALSE where USE gives undefined |
| C8 (keep) | every model of U1 to U9, whose invariants hold no `oclIsEnabled()` | The same spec text as today: a part of an invariant without `oclIsEnabled()` lowers to `Holds`, and `and`, `or`, `not`, `implies` of two `Holds` collapse into one `Holds` | the U1 to U9 claims and `DriftTest` | none |

C1 rows (judge and plugin, measured, `judges/b60-rows.txt`):

```
<<"Acq", "Acq", 0, TRUE, TRUE, TRUE>>
<<"Acq", "Crit", 0, FALSE, FALSE, TRUE>>
<<"Acq", "Done", 9, TRUE, TRUE, FALSE>>
<<"Acq", "Rel", 9, FALSE, FALSE, TRUE>>
<<"Crit", "Acq", 0, FALSE, TRUE, FALSE>>
<<"Crit", "Done", 9, FALSE, FALSE, FALSE>>
<<"Done", "Acq", 9, TRUE, FALSE, TRUE>>
<<"Done", "Crit", 9, FALSE, FALSE, FALSE>>
<<"Rel", "Acq", 9, FALSE, TRUE, FALSE>>
```

C4 rows (`judges/lockfail-rows.txt`): `<<"Acq","Acq",0,TRUE,TRUE,TRUE>>`, `<<"Acq","Crit",0,FALSE,FALSE,TRUE>>`, `<<"Acq","Rel",9,FALSE,FALSE,FALSE>>`, `<<"Crit","Acq",0,FALSE,TRUE,FALSE>>`, `<<"Rel","Acq",9,FALSE,FALSE,FALSE>>`.

The harness runs C1 (b-60) and C5 (b-62). Every mutant run of C1 carries `StepRun.bounded` (`CONSTRAINT MutantBound`). A TLC run that does not print `9 distinct states found` throws with TLC's output, so a TLC failure or timeout fails the harness and is never counted as a kill. Gate line: `claims live=48 pending=28 failed=0 surviving-mutants=0`.

Live (hidden check): C5's four lines and exit 2; on `u7-lock.use`, no refusal and three `(ENABLED W_run(it__w))` in `Lock.tla`.

Formal: maintain `verify-tla-plugin-process`. Add two cases, `u7-lock.use` and `lock-fail.use`: for each state of USE's graph, the values of `p.oclIsEnabled()` that USE prints for each worker equal the values of `EnP1` and `EnP2` that TLC prints with C1's probe on the generated spec (9 and 5 states). Remove `oclIsEnabled` from the skill's "not covered" list.

Perf: binding 6.7, 9 states for `u7-lock.use` and 5 for `lock-fail.use`, both measured above.

## 3. Where the change goes

Data shape first (`shape.md`, "Expressions"): `ENABLED` is not an `Expr`. It is a variant of `Ir.Formula`, which only `Ir.Invariant.body` holds.

```
sealed interface Formula permits Holds, Not, And, Or, Implies, ForAllObj, ExistsObj, EnabledOf
record Holds(Expr expr)
record Not(Formula f)
record And(Formula a, Formula b)    // also Or, Implies
record ForAllObj(LocalRef v, ClassRef cls, Formula body)   // also ExistsObj
record EnabledOf(Expr receiver, OpRef process)
```

An action body takes `Expr`, so `ENABLED` in a step cannot be represented. The types cross one component boundary: `Lowering` (read) builds them, `Emitter` (core) writes them; both go through the port type `Ir` (api). No port signature changes.

| Component, file | Today | Change |
| --- | --- | --- |
| api, `Ir.java` | `Formula permits Holds` | the 7 variants above |
| read, `ExprLowering.stdOp` | `oclIsEnabled` falls to `unknownOperation` (UNKNOWN_OPERATION) | refuse `ENABLED_OUTSIDE_INVARIANT` with argument `oclIsEnabled()`. Every Expr position (step bodies, awaits, preconditions, queries, and invariant parts that are not formula positions) reaches it |
| read, `ExprLowering.formula` (new method) | none | `oclIsEnabled()` on a variable gives `EnabledOf(VarRead, processOperation(class))`; `and`, `or`, `implies`, `not` give the connectives, collapsed into one `Holds` when both sides are `Holds`; `exists` or `forAll` with one variable over `C.allInstances()` gives `ExistsObj` or `ForAllObj`; anything else is `Holds(lower(e))` |
| read, `StateLowering.invariants` | `new Ir.Holds(lower(body))` | `formula(body)`; for each process an `EnabledOf` reads, refuse `ENABLED_OF_REFUSED_STEP` when `Refusals.refused("C::op")`. Actions are lowered before invariants (`StateLowering.lower`, the `Ir.Model` constructor arguments), so the process refusal is already recorded |
| read, `Refusals.refused(String element)` (new) | none | true when a refusal names that element |
| core, `Emitter.actionsAndChecks` | throws `PluginError("an invariant formula lands in a later unit")` for any formula but `Holds` | `formula(f, st)`: `EnabledOf` writes `(ENABLED <C>_<op>(<receiver>))`, the disjunction of the process's steps; `ExistsObj`/`ForAllObj` bind `it__<v>` over the class variable, as `Quant` does |
| self-model `model/tla-plugin.use`, generated `RefusalCode.java` | `ENABLED_OUTSIDE_INVARIANT("{} is not supported.")` | template `{} is accepted in an invariant only, under and, or, not, implies, and exists or forAll over allInstances()`; new `ENABLED_OF_REFUSED_STEP("the invariant reads oclIsEnabled() of {}, whose process is refused")`. Edit the model, then regenerate with `SelfModelGenerator`; `DriftTest` fails until both agree |

Root cause of b-60 and b-62: `ExprLowering.lower` has no case for `ExpAllInstances` and `stdOp` none for `oclIsEnabled`, and `Ir.Formula` has only `Holds`, so nothing can carry `ENABLED` to the emitter.

## 4. Decisions

- `EnabledOf.process` is an `OpRef`, not a new `ProcessRef`: `Ir.Processes.op` already names a process by its `OpRef`, and `Emitter.base(OpRef)` gives its action name. Rejected: a `ProcessRef` record that wraps the same pair.
- `allInstances()` is read only as the range of `ExistsObj`/`ForAllObj` in a formula, not as an `Expr`. Rejected: `allInstances()` as a general expression, which belongs to U11.
- The receiver of `oclIsEnabled()` must be a variable (a bound object or `self`). USE gives undefined for an undefined receiver, and `ENABLED` of a non-object is FALSE, so any other receiver is refused (C7). Rejected: an undefined guard around `ENABLED`.
- An invariant that reads `ENABLED` of a refused process gets its own code, `ENABLED_OF_REFUSED_STEP`, as `coverage.tsv` names it. Rejected: dropping the invariant without a line (silent), and reusing `ENABLED_OUTSIDE_INVARIANT` (wrong rule).
- `ENABLED` of the whole process action, not of the current step: matches USE's `isEnabled`, which tries any step of the process from its current label, and PlusCal's `ENABLED W(self)`.
- b-60 reads the enabled values through the plugin's own `EnP1`/`EnP2` operators printed by a probe `Row`, not through the `-dump` state graph, which holds no `ENABLED` value.

## 5. Tried diff

`fix-10.diff` (main code, self-model) and `fix-10-tests.diff` (harness: `EnabledClaims`, `AllClaims` case 10, mutations `EnabledFirstStepOnly` and `DisableEnabledOutsideInvariant`, `closed-units.txt` with `U10`, `coverage.tsv` mutation cells, H12's line, judges `Lock.tla` and `Lock.cfg` copied into `src/test/resources/judges/`). `build/baseline/entries/TlaPlugin.jar.txt` gains 8 entries: `Ir$And`, `Ir$EnabledOf`, `Ir$ExistsObj`, `Ir$ForAllObj`, `Ir$Implies`, `Ir$Not`, `Ir$Or` and `ExprLowering$1`. `CoverageTest` expects 28 pending rows. The skill `verify-tla-plugin-model` counts 67 refusals in the self-model, in case `init` of `cases.tsv` and in its SKILL.md. The `verify-tla-plugin` journeys `check-stops-before-tlc` and `self-model-refused` keep their expected text, because `formula()` stops at the first refused operand of `and`, `or` and `implies`, as `lower()` does. Runs on the tried diff are listed in the report that goes with this spec.

## 6. Found, not fixed

- `ChoiceJudges.tlc` reads TLC's whole output before `waitFor(180 s)`, so its timeout never fires on a TLC that hangs; only `StepRun.bounded` bounds mutant runs.
- `Ir.Invariant` carries two Javadoc comments, and Error Prone warns `NotJavadoc` on it and on `Emitter` line 71 (no build failure).
