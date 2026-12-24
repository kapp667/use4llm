# Spec of U9: refinement

Goal: the TLA+ plugin is never wrong in silence. U9 lowers a `refines atomic` map to `PROPERTY Refines` against a generated atomic module, and refuses every shape it does not support.

## 1. Behavior today

Models: `models/u9c-locked.use`, `models/u9c-wrong.use`, `models/u9c-bump.use` (copies of the handover models) and `models/u9-self.use` (`u9c-locked.use` with `map Counter::free = self.n < 1`, model `SelfMap`). Script: `tla -check -tlc <tla2tools.jar> out`, then `exit`. Runner: `today.sh`.

| Model | Today | Exit (-q) |
| --- | --- | --- |
| u9c-locked | `UNKNOWN_MODEL_ELEMENT Locked: a refines clause is not lowered yet` | 2 |
| u9c-wrong | No refusal, no property: the spec checks no refinement and TLC finds no error. Wrong in silence. | 1 |
| u9c-bump | No refusal. The settings step `bump` is unbounded, so TLC never ends (stopped at 300 s). | none |

Root cause: `StateLowering.modelLevel` refuses a non-empty `MModel.refinement()` and ignores an empty one, `Ir.Model` has no refinement, and `CheckPlanner`, `Emitter` and `TlcRunner` know no refinement property.

## 2. Behavior required

Gate line: `claims live=46 pending=30 failed=0 surviving-mutants=0`.

| # | Input | Expected | Judge | Broken variant |
| --- | --- | --- | --- | --- |
| C1 (b-8) | u9c-locked, `tla -check out` | No error line, exit 0 under -q with a script that has no `exit` line (measured, `qexit.txt`). Files `Locked.tla`, `LockedAtomic.tla`, `Locked.cfg`. TLC: `NoError`, 17 distinct states. The cfg holds `PROPERTY Refines`. `Locked.tla` holds `Abs == INSTANCE LockedAtomic WITH Counter_free <- [self \in DOMAIN Counter_free \|-> IF self \in Counter THEN TRUE ELSE Counter_free[self]]` and `Refines == Abs!Spec` | `judges/LockedRight.tla`: no error, 17 distinct states (`LockedRight-tlc.txt`) | `RefinementMapDropped`: the `WITH` clause is removed, TLC reports `Refines` violated |
| C2 (b-9) | u9c-wrong, `tla -check out` | `Error: tla: PROPERTY_VIOLATED Refines after 1 steps` (a trace of 2 states), exit 2 under -q. `Abs == INSTANCE WrongAtomic` with no `WITH` | `judges/LockedWrong.tla`: violated at `Acq("p1")`, 2 states. USE refuses the same first acquire (verify-process, scope lockwrong) | `AtomicAnyChange`: `Next == TRUE` in the atomic module, no violation |
| C3 (b-11) | u9c-bump, `tla out` | `Error: tla: REFINES_NON_PROCESS_STEP Counter::bump: the settings step Counter::bump under refines atomic (the atomic reading covers process steps only) is not supported.` Exit 2, no file | none (refusal) | `DisableRefinesNonProcessStep` |
| C4 (#208) | u9-self, `tla -check out` | `Error: tla: PROPERTY_VIOLATED Refines after 3 steps` (Acq, Read, Write), exit 2 | `judges/LockedSelf.tla` (`free <- (n < 1)`): violated after Acq, Read, Write, 4 states (`LockedSelf-tlc.txt`). USE refuses the third `step` of the same process (issue text of #208) | a map lowered with `self` bound to the process instead of the Counter, or read in the primed state |
| C5 (2.13) | refines atomic with a creation step (`@tla(objects)` with `envCreates`, no init) | `REFINES_NON_PROCESS_STEP C: the creation step of class C under refines atomic (...) is not supported.` from the plan stage | none | `DisableRefinesNonProcessStep` |
| C6 (2.15) | refines atomic with a labelled settings operation (call records) | `REFINES_NON_PROCESS_STEP C::op: the settings step C::op under refines atomic (...)` | none | same |
| C7 (2.12) | refines atomic with a procedure call, `either`, `with`, a goto other than to the next label, or an await after the first label in a process body | `UNKNOWN_STATEMENT Inc::run: the atomic reading of Inc::run under refines atomic (a procedure call, either, with, a goto other than to the next label, or an await after the first label) is not supported.` | none | a straight-body check that accepts a goto |
| C8 (2.14) | a map of a local, of a program counter, or of an association end | USE's compiler refuses the model; the plugin never runs | USE's compiler | none |
| C9 (keep) | `@tla(refines="atomic")` on the model | `SETTING_UNSUPPORTED` as today (SettingsParserTest) | existing test | none |
| C10 (keep) | every process model of U6 to U8 without `refines` | Same spec text and verdicts as today: no `Abs`, no `PROPERTY Refines`, no atomic module | the U6 to U8 claims | none |

A mutant run stays bounded by `StepRun.bounded` (`CONSTRAINT MutantBound`), and a TLC failure or timeout is no kill: the claim predicates match only `NoError` or `PropertyViolated`. `ClaimHarnessTest` passed on the tried diff with the gate line above, so the three mutants are killed.

## 3. Where the change goes

Data shape first:

```
record Ir.Refinement(List<Mapped> maps)          // empty: every attribute maps to itself
record Ir.Mapped(AttrRef attr, Expr value)       // value: an Expr over self, the object that holds attr
record Ir.Model(..., List<Query> queries, Optional<Refinement> refinement)
record PropertyCheck.Refines()                    // PROPERTY Refines; Refines == Abs!Spec
GeneratedSpec.atomic: present exactly when Ir.Model.refinement is present
```

- USE adapter, `StateLowering.refinement()`: `null` becomes `Optional.empty()`. Each map line lowers through `ExprLowering`, ordered by class and attribute name. The refusal of `modelLevel` goes.
- Core, `ModelAnalysis.refinement()`: under a refinement, every `CallStep`, `CallRecords` and `CreateStep` is `REFINES_NON_PROCESS_STEP` (2.13, 2.15), and a process body that is not straight is `UNKNOWN_STATEMENT` (2.12). A straight body: no await after the first step, each step ends at most in a goto to the next label (`Done` after the last), and no goto, `either`, `with` or procedure call anywhere else.
- Core, `CheckPlanner.plan`: adds `PropertyCheck.Refines` when the refinement is present.
- Core, `Emitter`: a second emitter, in atomic mode, whose variables are the pools, attributes and associations only. The atomic module `<Model>Atomic` holds the constants, pools and prelude of the main module, one operator `C_op(self)` per process class (the first step's await, then every step's statements without the gotos, from the state before the step, locals as `LET`), `Next == \E self \in C : C_op(self) \/ ...` and `Spec == [][Next]_vars`. The main module gets `Abs == INSTANCE <Model>Atomic WITH <var> <- [self \in DOMAIN <var> |-> IF self \in C THEN <map> ELSE <var>[self]]` for each map line, and `Refines == Abs!Spec`. The digest covers the atomic module.
- TLC adapter, `TlcRunner`: message 2112 (`Action property Abs!Spec is violated.`) becomes `PropertyViolated("Refines", trace)`.
- Spec store, `SpecWriter`: no change. It already writes and clears the atomic module.

These follow `shape.md`'s contracts: the adapter is the only reader of `MModel.refinement()`, and the core stays pure.

## 4. Decisions

- Atomic `Spec` has no `Init` conjunct. USE checks the steps of a run, not its initial state (`MSystem.brokenRefinement`). Rejected: the main `Init` mapped, which would refute a map such as `self.n < 1` on an initial state that USE never checks.
- Unmapped attributes are not listed in `WITH`, so TLA+ substitutes them by name. Rejected: listing every variable, which adds text and no meaning.
- A map applies only to existing objects. A pool value that is not an object keeps its concrete value, because USE's abstract state covers existing objects only.
- No new refusal code. 2.13 and 2.15 reuse `REFINES_NON_PROCESS_STEP`, and 2.12 uses `UNKNOWN_STATEMENT`, as U8 did for its unsupported call forms. A new code would change the self-model and its generated `RefusalCode`.
- `Abs!Spec` is reported as `Refines`, the name of the cfg's property.
- Formal skill `verify-tla-plugin-refines`: maps constant (`true`), identity (no map), through self (`self.n < 1`) and a sum (`self.n + 1` on an Integer attribute), over the two-process lock models `u9c-locked.use` and `u9c-wrong.use` and the race of `u9c-race.use`. Broken variant: an atomic module that also holds the settings steps.

## 5. Tried diff

`fix-9.diff` (11 files under `src/main`, 182 insertions, 23 deletions) and `fix-9-tests.diff`: the coverage rows with their mutants, `closed-units.txt` with U9, `ClaimHarnessTest` at `live=46 pending=30`, `CoverageTest` with b-8, b-9 and b-11 live and 30 pending, `AllClaims` case 9, `RefinesClaims`, the three mutation classes, the new R33 of `StepsRefusalTest`, and the classes `Ir$Mapped`, `Ir$Refinement` and `PropertyCheck$Refines` in `build/baseline/entries/TlaPlugin.jar.txt`. `patch.py` and `patch_tests.py` apply them.

R33 moves from the read stage to the plan stage. The read stage now lowers a refines clause into `Ir.Model.refinement` and refuses nothing. R33's model has a pooled class and no process, so its only step is the creation step of `C`, and `ModelAnalysis` refuses it with `REFINES_NON_PROCESS_STEP` on element `C`. The new R33 asserts the lowered map (`C::n` to `1`) and that refusal.

Ran on both diffs: `bazel test //plugins/TlaPlugin/... //use-assembly:release_entries_test` passes 41 of 41 targets, `it_ClaimHarnessTest` (the gate line above) and `gate_test` included.

## 6. Found, not fixed

- `TlcRunner` compares the digests of the main module and the cfg only, not the atomic module, so a stale atomic file from an earlier run is not caught by `OUTPUT_MIXED`.
- A local read before its first assignment in the atomic reading is not defined by the emitter's `LET` threading. No model of the claims does it.
- A model class named `Abs` or `Refines` clashes with the generated names; SANY refuses the spec, so the error is explicit.
- USE's shell, not the plugin: under `-q`, a script that ends with `exit` exits 1 after a clean run, because `cmdExit` reports `lastCheckResult()`, which starts false, and only the end of the script runs the final `check`. Measured on u9c-locked: exit 1 with an `exit` line, 0 without. `exit` should run the same final check or not count a check that never ran. The claims of this spec state exit codes for scripts with no `exit` line, as U8 did.
