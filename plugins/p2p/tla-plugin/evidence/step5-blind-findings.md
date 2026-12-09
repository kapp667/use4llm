# Blind check of the production shape, round 1

A fresh agent that wrote no part of the shape checked `p2p/tla-plugin/shape.md` at commit 7ad7be2, per `briefs/step5-blind-check.md`. It returned its findings as text, and the lead saved them here unchanged in substance. Shape line numbers refer to that commit. USE paths are under `use-core/src/main/java/org/tzi/use/` of the fork's `TLA+` branch at a7888fc.

BLOCKING: 5

## Blocking findings

### B1. A class switch does not see the operation inside `ExpStdOp`

Question 3, section "Lowering". The contract dispatches with a `switch` over the concrete class and refuses only the `default` branch (shape line 242). `ExpStdOp` is one final class for every standard operation and carries the operation in `opname()` (read: `uml/ocl/expr/ExpStdOp.java` lines 46 and 235). No rule refuses an operation name the lowering does not know, for example `'a' < 'b'` on Strings. Fix: a second dispatch on `opname()` and the operand types, with a refusing `default` (`UNKNOWN_OPERATION`, naming the operation and its types).

### B2. Model features that are properties of a known class have no refusal

Question 3, sections "Lowering" and "The intermediate model". The `default` branch catches only an unknown Java class. Generalization (`uml/mm/MGeneralization.java`), derived attributes (`MAttribute.isDerived()`, line 79), association classes (`uml/mm/MAssociationClass.java`), qualifiers (`MAssociationEnd.hasQualifiers()`, line 481), aggregation and composition (`aggregationKind()`, line 190) and ordered ends (`isOrdered()`, line 197) sit on classes the lowering knows. No handover model uses any of them (measured: grep over `handover/models/`). Inventory 1.3 keeps every unproven construct an explicit refusal, and the shape's refusal list (line 241) names none. Inferred wrong specs: `Super.allInstances()` misses subclass objects, and a derived attribute reads a value the model never assigns. Fix: `StateLowering` accepts only an allow-list of model features and refuses each of these by name, with a test per feature.

### B3. `oclIsEnabled()` on a class with subclasses is not refused

Question 3, section "Lowering". Inventory row 2.20 refuses `oclIsEnabled()` outside an invariant, on a class with subclasses, and on a process with a refused step (read: `handover/inventory.md` line 71). Shape line 241 lists the first and third forms only. The B2 refusal of generalization would cover the second.

### B4. `PROPERTY Refines` sits outside `Exploration`

Question 4, sections "Program and exploration" and "CheckPlanner". `Viewed` has no property and `Liveness` has no reduction (lines 182 to 184), but the refinement map lives in `Ir.Model.refinement` (line 124) and the emitter writes `PROPERTY Refines` from the model, not the plan. So `Viewed`, or `Safety` with a constraint or symmetry, can stand next to `PROPERTY Refines`. The judge's `Refines == Abs!Spec` is temporal (read: `handover/judges/b/u9c/LockedRight.tla` line 5), and inventory 3.10 says a reduction makes such results unsound. Fix: the refinement property goes into `Exploration`, held only by `Liveness`, and `CheckPlanner` refuses a reduction next to it.

### B5. Three components have no contract

Question 1. `Naming`, the only maker of `TlaIdent`, raises refusal 2.5 (lines 67 and 253) but has no inputs, outputs, refusals or "never" line, and no owner. `TlaGenerator`, the public API (lines 340 to 347), has no contract: it is unclear whether `check` writes through `SpecWriter`, what `generate` refuses, and whether `Source.of` checks anything. `Prelude` answers nine claims (a-4, a-7, a-12, a-13, a-14, a-16, a-18, a-19, a-20), but only `UseDiv` and `UseMod` have a written meaning (lines 474 to 477). `Undef`, `MapGet`, `AnyOf`, the two size guards and each guard's error text have none.

## Minor findings

- **M1.** `Refused(List<Refusal>)` can be empty (line 44). An empty `Refused` writes no file and no message, and a `-q` run exits 0 (read: `use-gui/.../shell/Shell.java` lines 700 to 709). `DropRefusal` on a one-code claim builds that value. Fix: `NonEmptyList<Refusal>`.
- **M2.** `NoError` holds two counts (line 197), but about twenty claims compare state sets or per-state values (a-10, a-14, a-15, a-18, b-3, b-12 to b-14, b-19, b-38, b-43, b-44, b-45, b-50, b-51, b-52, b-55, b-60). No output type carries the state dump of line 292. Fix: a typed `StateGraph` parsed by `TlcRunner`.
- **M3.** The harness gets `Names` from `TlaGenerator` (line 357), but `generate` returns `Outcome<GeneratedSpec>`, which holds a name and two strings (lines 194 and 343).
- **M4.** The `predicate` column is English prose, so `ClaimParser` cannot map it to the seven variants (line 353). Several predicates fit no variant: successors per state (b-12 to b-14), "SANY exits 0" (b-1), an error text naming a limit (a-13, a-20), a comparison of two runs (b-27, b-28), a model copy with one invariant negated (a-1 to a-12, a-19), weak fairness present (b-18), "both stop on the first call" (b-36). The variant must live in `coverage.tsv` or the test source.
- **M5.** `DropRefusal` fails by construction and never runs `SpecWriter`, so no broken variant tests b-7's "no file exists afterwards", nor the stated variants of b-7 and b-15 (inventory 4.7). Fix: the mutant turns off the refusing rule through a test hook on its stage, and the run must then write a spec the predicate rejects.
- **M6.** Two run paths: claims run in a USE subprocess with `tla -check`, mutants and b-5 run in process with an `MModel` the shape does not say how to build, and the subprocess verdict reaches the harness only as console text. Fix: run every claim in process through USE's API, and keep the subprocess for console and exit-code claims.
- **M7.** `Lowering` raises 2.16 and 2.6, which need the call graph that `ModelAnalysis` owns (line 255). Inlining callees in `Lowering` can loop on recursion before `ModelAnalysis` refuses it (inferred). Fix: build the call graph first, or inline after the analysis.
- **M8.** `GeneratedSpec(name, tla, cfg)` holds one module, but refinement instances a second one (read: `LockedRight.tla` line 4). `SpecWriter` and `clear` handle only `<Module>.tla` and `<Module>.cfg` (lines 284 and 288), so the second module is written outside `SpecWriter` or left stale.
- **M9.** `Stmt` has no `for` and no block variant (lines 159 to 161), yet `Lowering` refuses an `await` inside them (line 241). USE has `MIterationStatement` and `MBlockStatement`. Inventory 3.20 asks to refuse or guard a `for` whose source can be undefined, and a `declare` in a block can shadow an outer local. Fix: refuse both, or add the two variants with the 3.20 guard.
- **M10.** An `InternalError` writes no file (line 53) but does not call `clear`, so an earlier spec stays next to an error. No component makes `ModuleName`. A model named `Sequences`, `Integers`, `FiniteSets` or `TLC` shadows the standard module (inferred). Two moves out of a temporary folder are not atomic, so line 285 claims too much.
- **M11.** `TlcRunner` does not say what happens to a TLC warning line before "No error has been found", which counts as silent. A SANY error falls into `TLC_OUTPUT_UNKNOWN`. TLC writes `states/` and the dump to disk, but boundary 2 says `SpecWriter` owns every write (line 312). Fix: every TLC output line is a known line or a refusal, and the runner owns a working folder.
- **M12.** Only refusals and `EvaluationError` go through `Log.error` (line 303), so under `-q` a violation, a deadlock or a false assumption exits 0 (read: `Shell.java` lines 700 to 709). That is the trap of inventory 3.17. Fix: the `Reporter` contract states the exit status of each `TlcVerdict` variant.
- **M13.** Raw strings remain in `Map<String, InvariantSettings>`, `Invariant(String name, ...)`, `Site(String element, ...)`, `Map<String, FiniteDomain> params` and `Valued(Map<String, Value>)`. `ConcurrentCalls(int records, ...)` allows 0 or a negative count.
- **M14.** `TlaGenerator.generate(Source)` sits outside the read package although line 77 says `Source` never leaves it. The public `Source.of(MModel, ConstantValues)` accepts `NoConstants` for a model with constants and skips `CONSTANTS_UNSET`.
- **M15.** `Either` and `With` can stand in an action body: the narrower body list is a lowering check, not a type (line 166), and the `Emitter` contract does not throw on them outside a `Process` body.
- **M16.** `ModelSettings` and `Safety` can both name a state constraint (lines 88 to 90 and 179 to 181). The shape does not say which wins or whether both are refused.
- **M17.** The planner can choose `Viewed` and drop the model's invariants. The contract should say every association adds a multiplicity check, so a View on a model with an association, an invariant or a postcondition is refused (2.23), with a test per case.

## What holds

- Every claim id of `claims-a.tsv` and `claims-b.tsv` has one coverage row with the same status, and each claim falls in exactly one unit (measured: a diff of the id lists and a Python expansion of the unit ranges).
- The shape's USE facts hold (read): `MOperation.isProcess()` and `processFairness()`, `MModel.refinement()` returning `null`, `MSystem.constantValue`, the empty `processWithVisitor` bodies of `MEitherStatement` and `MWithStatement`, the visitor defaults for assert, await and goto, and the `-q` exit codes.
- No component can be removed with no loss. The only extra layer is the second run path of M6.
