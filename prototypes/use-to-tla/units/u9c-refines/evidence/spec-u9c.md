# Spec U9c: the refinement map `refines atomic` in USE

Base: the fork's branch `TLA+` at f8e9f7c, after U9b.
Goal: USE is right or explicitly wrong, and the transformed USE means what the generated TLA+ means. U9c gives USE a native refinement declaration, so that the generated `INSTANCE ... WITH` and `PROPERTY Refines` have a USE side to compare.
Decision and rejected forms: `triage.md`, class D4. Files below are in `claims/` and `probes/` next to this spec.
Run: `bash claims/runall.sh <tag> <use-gui.jar>` runs every claim with the USE 7.5.0 home, `-nogui -nr` and stdin closed. It writes `claims/out-<tag>-<model>-<cmd>.txt`. `bash probes/mk.sh` runs TLC on the probes.

## 1. Behavior today

- The settings form `@tla(refines="atomic")` is an annotation, and USE ignores it. `annot.use` (the U9a lock model with the annotation) and `plain.use` (the same model without it) give byte-identical transcripts on `right.cmd`, `out-base-annot-right.txt` and `out-base-plain-right.txt`. So USE accepts every step, and the hypothesis "the generated `PROPERTY Refines` means what USE does" has nothing to compare on the USE side.
- A native clause does not load: `locked.use:line 24:8 no viable alternative at input 'atomic'` (`out-base-locked-right.txt`). The same error appears for every refines model on the base.

## 2. The semantics, measured on TLA+

Declaration. After the classes, a model-level clause:

	refines atomic
	  map Counter::free = true

`refines` and `map` are keywords only at the start of this clause. Each `map C::a = e` gives the abstract value of attribute `a` of every object of class `C`. `e` is an OCL expression with `self : C`, read in the concrete state, and its type conforms to the type of `a`. An attribute without a map maps to itself. `a` must be an attribute that `C` owns.

Abstract spec, "the atomic reading". It has the same objects and attributes as the model. Its next-state relation is `\E q \in processes : Run(q)`. `Run(q)` runs the whole body of q's process operation as one step, labels ignored, as `!q.run()` would run a plain operation. `Run(q)` is disabled when an `await` in the body is false or the body fails. The atomic reading has no program counter and no process locals: they are the hidden variables of the map. A process may run its body any number of times in the atomic reading.

What USE checks, and when. USE checks only the steps of `step p`. Commands such as `!c.n := 5` build or change the state outside the spec and are not checked. After a step that succeeds, USE computes the mapped state before and after the step. The step is accepted when the two are equal, which is a stutter. The step is also accepted when some process q, tried in name order, gives the mapped state after the step through `Run(q)` from the mapped state before the step. Otherwise `step p` prints the error below, and the state, the program counter and the locals of p stay as they were before the step:

	Error: Step of p1 does not refine atomic: the mapped value of c.free goes from true to false, and no process body run atomically from the mapped state before the step gives the mapped state after it. The step of p1 is undone.

The value named is the first mapped value, in `object.attribute` order, that differs before and after the step.

Initial state. USE has no initial predicate, because commands build the state. The translator writes the abstract `Init` as the map of the concrete `Init`, so the initial conjunct of `Refines` holds by construction.

`write` and replay. The declaration is in the model, so `write` adds nothing. A refused step is undone and `write` does not print it (claim 2). A replay runs the same checks again.

Probes, in `probes/`, each run by `mk.sh`:
- `LockedAtomic.tla` is the atomic reading of `locked.use`: `Run(p) == free /\ n' = n + 1 /\ free' = TRUE`, with no `pc` and no `t`.
- `LockedRight.tla` extends the U9a probe `Locked.tla` with `Abs == INSTANCE LockedAtomic WITH Procs <- {"p1", "p2"}, n <- n, free <- TRUE` and `Refines == Abs!Spec`. TLC gives `No error has been found` and 17 distinct states (`LockedRight-tlc.txt`).
- `LockedWrong.tla` uses the identity map `free <- free`. TLC gives `Action property ... of module LockedAtomic is violated` after 2 states. The second state is `Acq("p1")` with `free = FALSE` (`LockedWrong-tlc.txt`). USE refuses the same step in claim 2.
- `RaceLast.tla` is the U9a race with `last := self` in `Write`, and `RaceRefines.tla` maps `n <- n, last <- last` onto `RaceAtomic.tla`, `Run(p) == n' = n + 1 /\ last' = p`. TLC reports the action property violated after 5 states: Read p1, Read p2, Write p1, then Write p2 with `n = 1` and `last = "p2"`. That last step is the lost update, and USE refuses the same step in claim 3.

## 3. Behavior required (claims)

Setup in `claims/setup.cmd`: `c : Counter` with `n = 0` and `free = true`, and processes `p1, p2 : Inc` with `c`. `locked.use` is the U9a lock model with `refines atomic` and `map Counter::free = true`. `wrong.use` is the same model with `refines atomic` and no map. Each quoted line is a whole output line.

1. Right map (`locked.use` + `right.cmd`, `out-try-locked-right.txt`). The U9a lock schedule runs unchanged: `Process p1 at label Read.`, `Process p2 blocked at await self.c.free.`, and so on to `Process p2 is done.`, then `?c.n` gives `-> 2 : Integer`. After the first three lines, the transcript equals the try transcript of `plain.use` + `right.cmd`. Every step is checked, and the steps `Write` of p1 and of p2 match `Run`.
2. Wrong map (`wrong.use` + `wrong.cmd`, `out-try-wrong-wrong.txt`). `step p1` prints exactly the error of section 2 with `c.free goes from true to false`. Then `?Tuple{n = c.n, free = c.free}` gives `-> Tuple{n=0,free=true} : Tuple(n:Integer,free:Boolean)`. The listing `step` prints `Process p1 at label Acq.` and `Process p2 at label Acq.`. `write` prints the setup commands and no `step` line.
3. Lost update (`race.use` + `lost.cmd`, `out-try-race-lost.txt`). `race.use` is the U9a race with `refines atomic` and no map. `step p1`, `step p2` and `step p1` pass, and the tuple is `Tuple{n=1,last=p1}`. Then `step p2` prints `Error: Step of p2 does not refine atomic: the mapped value of c.last goes from p1 to p2, and no process body run atomically from the mapped state before the step gives the mapped state after it. The step of p2 is undone.` The tuple stays `Tuple{n=1,last=p1}`, the listing prints `Process p2 at label Write.`, and each later `step p2` prints the same error. `write` prints `step p1`, `step p2`, `step p1` and nothing after them.
4. Changes outside steps (`locked.use` + `env.cmd`). `!c.free := false` and `!c.n := 5` pass with no error, and `?c.n` gives `-> 5 : Integer`.
5. Compile errors on maps (`bad.use` + `info.cmd`, `out-try-bad-info.txt`), one line each:
	`bad.use:19:15: `refines atomic' maps `Counter::m', which is not an attribute of `Counter'.`
	`bad.use:20:6: `refines atomic' maps an attribute of `Nope', which is not a class.`
	`bad.use:21:15: The map of `Counter::n' has type `Boolean', which does not conform to the attribute's type `Integer'.`
	`bad.use:23:15: `refines atomic' maps `Counter::n' more than once.`
6. Refusals of the thinnest slice, compile errors:
	`noproc.use:13:8: `refines Other': only `refines atomic', the atomic reading of this model, is supported.`
	`noproc2.use:14:8: The model declares `refines' more than once.`
	`noproc2.use:13:8: `refines atomic' needs a process operation; the model has none.`
	`noproc2.use:13:8: `refines atomic' does not map links; the model has associations.`
	`prepost.use:19:8: `refines atomic' does not read pre- or postconditions; process operation `Inc::run' has one.`
7. Unit level: after compiling `locked.use`, `MModel.refinement()` holds one entry, the attribute `Counter::free` with an expression of type Boolean. After compiling `plain.use`, `MModel.refinement()` is null. After compiling `wrong.use`, it is an empty map.
8. Unchanged: `annot.use` + `right.cmd` and `plain.use` + `right.cmd` are byte-identical base against try. `names.use` + `names.cmd` (attributes `refines` and `map`, operation `atomic()`) gives `-> 3 : Integer` on both builds. The 15 U9a and U9b claim transcripts are byte-identical base against try (`prev-cmp.txt`). ShellIT 242/242 and `mvn -pl use-core test` 436/436 pass on the tried build.

## 4. Root of the change

- `use-core/src/main/resources/grammars/base/USEBase.gpart` (LF), rule `model` near line 62: no clause after the classes can declare a refinement.
- `use-core/src/main/java/org/tzi/use/uml/mm/MModel.java` (LF): no place to keep a refinement.
- `use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java` (LF), `runProcessStep` near line 266: a step is recorded with no check beyond the operation's own.

Smallest change, in plain words. The tried diff is `fix-1.diff`, 4 production files, 323 diff lines, LF kept. The generator is `patch.py`.
1. Grammar: a model-level alternative `refinesDefinition`, with soft keywords `keyRefines` and `keyMap` as `keyConstants` and `keyAssume` do. It calls `ASTModel.addRefines(token)` and `ASTModel.addRefinementMap(cls, attr, expr)`.
2. `ASTModel.genRefinement`, called after the pre- and postconditions are generated, reports every compile error of claims 5 and 6. It generates each map expression with `self` in scope, as `ASTInvariantClause` does, and calls `MModel.setRefinement(map)`.
3. `MModel.refinement()`: a map from `MAttribute` to `Expression`, or null when the model has no `refines`.
4. `MSystem.runProcessStep`: when `refinement()` is not null, copy the state before the step (`new MSystemState(name, fCurrentState)`). After the step, before it is recorded, call `brokenRefinement`. On a broken step, put back the held frame or remove it, remove p from the done set, and throw `EvaluationFailedException`. `execute` then undoes the state changes, as it does for any failed step.
5. `MSystem.atomicRun(q, pre, step)`: swap in a copy of the pre-step state with each mapped attribute set to its mapped value and a fresh `VariableEnvironment`. Set `fAtomicRun`, which makes `inProcessStep()` false so that labels do not end the step. Run the body with `enterNonQueryOperation`, `MGotoStatement.runBody` and `exitNonQueryOperation`, with `DoNothingPPCHandler`. Read every attribute, then restore the state, the variables and the call stack in `finally`. Any exception, `Blocked` included, means `Run(q)` is disabled.

Tests to copy: `use-core/src/test/java/org/tzi/use/parser/soil/AwaitStatementTest.java` for claims 5 to 7, and the ShellIT pairs from the U9a and U9b units, `use-gui/src/it/resources/testfiles/shell/t216` onward, for claims 1 to 4. Number new pairs after the last existing pair.

## 5. Expected result for the translator unit's judge

For `locked.use` the translator writes two modules and no settings line is needed:
- `<Name>.tla`, the U9a multiprocess spec as today, plus `Abs == INSTANCE <Name>Atomic WITH <each abstract variable> <- <its concrete variable, or the translated map expression>` and `Refines == Abs!Spec`. The cfg adds `PROPERTY Refines`.
- `<Name>Atomic.tla`, the atomic reading: the same attribute variables, no `pc` and no locals, `Init` equal to the map of the concrete `Init`, and `Next == \E q \in <process set> : Run(q)`, where `Run(q)` is the whole process body as one action.
The shape to match is the hand-written pair `probes/LockedAtomic.tla` and `probes/LockedRight.tla`. Verdicts: `locked.use` gives `No error has been found`. `wrong.use` gives `Action property ... violated` with a 2-state trace that ends in `Acq` of a process. `race.use` gives the same violation with the 5-state trace of `RaceRefines-tlc.txt`, which ends in the step that USE refuses in claim 3. A broken variant that drops the map `free <- TRUE` must turn the `locked.use` verdict into the `wrong.use` one.

## 6. Found, not fixed

- `info model` does not print the `refines` clause. The translator reads `MModel.refinement()`, so nothing depends on the print.
- The error names one differing value only. With several processes, the reader cannot see which `Run(q)` came closest.
