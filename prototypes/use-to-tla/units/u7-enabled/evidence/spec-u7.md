# Spec U7: TLA+'s `ENABLED` as `p.oclIsEnabled()` in USE

Goal: an invariant or query in USE can say "process `p` can take a step now", and USE's answer is TLC's `ENABLED W(p)` of the generated spec in every reachable state. USE never answers `false` for a step that fails for another reason. It raises an error there.

Files of this spec are under `<evidence>`: `claims/` (models, command files, measured outputs, `run.sh`), `probes/` (the PlusCal judge and TLC's output), `triage.md` (the decision record, D4) and `fix-1.diff` (the tried change, no tests).

Run a claim with `USE_HOME=<use-7.5.0 release> claims/run.sh <use-gui.jar> <model> <cmd>`. The script prepends `claims/setup.inc`, or the file that `SETUP` names, to the command file. `setup.inc` creates the lock `l` with `free = true` and `n = 0`, and the processes `p1` and `p2` of class `W`, both linked to `l`.

## 1. Behavior today

On the fork's `TLA+` (a3138cc), USE has no form for `ENABLED`. With `claims/today.use` (the toy without its invariant) and `claims/today.cmd` (`claims/out-base-today.txt`):

- `?p1.oclIsEnabled()` gives ``<input>:1:3: Undefined operation named `oclIsEnabled' in expression `W.oclIsEnabled()'.``
- `?enabled p1` gives `<input>:line 1:8 no viable alternative at input 'p1'`.
- Loading `claims/lock.use` fails with ``lock.use:28:64: Undefined operation named `oclIsEnabled' in expression `W.oclIsEnabled()'.`` (`claims/out-base-lock.txt`).

The nearest thing is the shell command `step` with no argument, which lists where each process is. It says "blocked at" for a process that ran into a false await, but says nothing about a process that has not tried its step, about an `either` whose branches are all disabled, or about an empty `with` range.

## 2. The semantics, settled by the PlusCal judge

Probe `probes/Lock.tla`: two processes `W \in {"p1", "p2"}` share `free = TRUE` and `n = 0`.

	Acq: await free; free := FALSE;
	Crit: either await n = 0; with v \in {5, 7, 9} do await v > 8; n := v end with
	      or await n = 1; n := 0
	      end either;
	Rel: free := TRUE;

The invariant `Show` prints `<<pc["p1"], pc["p2"], n, free, ENABLED W("p1"), ENABLED W("p2")>>` once per distinct state. TLC with `CHECK_DEADLOCK FALSE` finds 9 distinct states (`probes/Lock-tlc.txt`, `probes/states.txt`):

| pc p1 | pc p2 | n | free | ENABLED W("p1") | ENABLED W("p2") |
|---|---|---|---|---|---|
| Acq | Acq | 0 | TRUE | TRUE | TRUE |
| Crit | Acq | 0 | FALSE | TRUE | FALSE |
| Acq | Crit | 0 | FALSE | FALSE | TRUE |
| Rel | Acq | 9 | FALSE | TRUE | FALSE |
| Acq | Rel | 9 | FALSE | FALSE | TRUE |
| Done | Acq | 9 | TRUE | FALSE | TRUE |
| Acq | Done | 9 | TRUE | TRUE | FALSE |
| Done | Crit | 9 | FALSE | FALSE | FALSE |
| Crit | Done | 9 | FALSE | FALSE | FALSE |

This answers the questions of the brief:

- A process that is done: `FALSE`.
- A process at a label whose await is false, or a process that USE shows "blocked at" that await: the value of the await. `step p2` in state (Crit, Acq) blocks p2 and changes no TLA+ variable, so `ENABLED` stays `FALSE`. It turns `TRUE` once p1 releases the lock.
- A process whose `either` has every branch disabled: `FALSE` (the last two rows: `n = 9` makes both `await n = 0` and `await n = 1` false).
- A process whose step runs for only one choice list: `TRUE`. In (Crit, Acq) only branch 1 with element 9 runs, which is USE's choice list `1 3`, the last element of the range.

The USE form:

- `p.oclIsEnabled() : Boolean`, a standard operation on objects, as `oclIsNew` is. It type-checks only when the class of `p` has a `process` operation. On any other class it is a type error at parse time.
- Value: `true` when some list of choices runs one step of `p` from where `p` stands on a copy of the current state, with no failure and without blocking at an await. Otherwise `false`. A done process is `false`. The current state, the processes' positions, the session history and the undo stack are left as they were.
- A step is disabled, and counts as `false`, only for a false await at the head of the step, a false await inside an `either` branch or a `with` body, an empty `with` range, or a blocked process whose await is still false. A step that fails for any other reason (a runtime error, a refusal, an undefined `with` range) makes `oclIsEnabled()` an explicit error that carries the step's message. TLC reports an error in that case too.
- An undefined `p` gives undefined, as `oclIsNew` does.
- Where it stands: invariants (`check`), `?` queries and shell statements (`!x.b := p.oclIsEnabled()`). It is refused with an error while an operation call or a process step is open: in an `await`, in a SOIL operation body, in a pre or postcondition, and in a query operation. `ENABLED` inside an action is not needed by the thinnest slice.
- The `refines atomic` check of a step does not take part. `ENABLED` is of the action in `Next`, and the refinement is a separate `PROPERTY`.
- Out of the slice: `ENABLED` of one label (`p.oclIsEnabled('Crit')`), of an operation called with `!`, and of a conjunction of actions. These are not written by the tried change and stay type errors.

## 3. Behavior required

Expected lines are exact, measured on the tried change (`claims/out-try-*.txt`).

1. Every reachable state, `claims/lock.use` with `claims/states.cmd` (`claims/out-try-states.txt`). The command file prints `?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled(), n = l.n, free = l.free}` after each step, and the printed tuples give the 9 rows of the table above, `TRUE` read as `true`. In order:
   - start: `-> Tuple{p1=true,p2=true,n=0,free=true} : Tuple(p1:Boolean,p2:Boolean,n:Integer,free:Boolean)`.
   - after `step p1` (`Process p1 at label Crit.`): `Tuple{p1=true,p2=false,n=0,free=false}`.
   - after `step p2` (`Process p2 blocked at await self.l.free.`): `Tuple{p1=true,p2=false,n=0,free=false}`.
   - after `step p1 1 3` (`Process p1 at label Rel.`): `Tuple{p1=true,p2=false,n=9,free=false}`.
   - after `step p1` (`Process p1 is done.`): `Tuple{p1=false,p2=true,n=9,free=true}`.
   - after `step p2` (`Process p2 at label Crit.`): `Tuple{p1=false,p2=false,n=9,free=false}`.
   - after `step p2`, which fails with the U4a message ``Error: The step needs a choice at `either': ...``: the same tuple.
   - after `reset` and the setup again, `step p2`: `Tuple{p1=false,p2=true,n=0,free=false}`. Then `step p2 1 3`: `Tuple{p1=false,p2=true,n=9,free=false}`. Then `step p2`: `Tuple{p1=true,p2=false,n=9,free=true}`. Then `step p1`: `Tuple{p1=false,p2=false,n=9,free=false}`.
2. Nothing moves. In the same run, `step` after the queries lists `Process p1 is done.` and `Process p2 at label Crit.`, and `write` ends with exactly the five lines `step p1`, `step p2`, `step p1 1 3`, `step p1`, `step p2`.
3. Invariant, deadlock: `check` in the state (Done, Crit) and in (Crit, Done) gives ``checking invariant (1) `Lock::SomeoneCanMove': FAILED.`` then `  -> false : Boolean`.
4. Invariant, nearby case: `check` in the initial state (`claims/check.cmd`) gives ``checking invariant (1) `Lock::SomeoneCanMove': OK.``
5. Boundaries, `claims/misc.use` with `claims/misc.cmd` (`claims/out-try-misc.txt`):
   - `?l.oclIsEnabled()` (`Lock` has no process): ``<input>:1:2: Undefined operation `Lock.oclIsEnabled()'.``
   - `?let u : W = oclUndefined(W) in u.oclIsEnabled()`: `-> null : OclVoid`.
   - `?l.ask(p1)`, a query operation: `-> Could not evaluate. oclIsEnabled() is evaluated only when no operation call or process step is open.`
   - `!l.seen := p2.oclIsEnabled()` then `?l.seen`: `-> true : Boolean`.
   - `!l.probe(p1)`, a SOIL body: ``Error: Evaluation of expression `w.oclIsEnabled' failed due to following reason:`` then `  oclIsEnabled() is evaluated only when no operation call or process step is open.` Then `?l.seen` is still `-> true : Boolean`.
   - `step s`, where `s : Spy` is a process whose step is `label S: await self.w.oclIsEnabled()`: ``Error: Evaluation of expression `self.w.oclIsEnabled' failed due to following reason:`` then `  oclIsEnabled() is evaluated only when no operation call or process step is open. The step of s is undone.`
   - `?Tuple{p1 = p1.oclIsEnabled(), s = s.oclIsEnabled()}`: an error, not `false`: ``-> Could not evaluate. oclIsEnabled(): Evaluation of expression `self.w.oclIsEnabled' failed due to following reason:`` then `  oclIsEnabled() is evaluated only when no operation call or process step is open. The step of s is undone.`
6. Identifiers, nearby case: `claims/ident.use` has an attribute `enabled` and an operation `enable()`. With `SETUP=/dev/null` and `claims/ident.cmd`, the output on base and on the change is identical (`claims/out-base-ident.txt`, `claims/out-try-ident.txt`): `?a.enabled` gives `-> true : Boolean` and `?Lamp.allInstances()->select(enabled)` gives `-> Set{a} : Set(Lamp)`.
7. Unchanged step messages, nearby case: U4a's `claims/errors.cmd` and `claims/empty.cmd` on `claims/choice.use` (in the plugins repository, `prototypes/use-to-tla/units/u4a-either/evidence/claims/`) give byte-identical output on base and on the change, including ``Error: Await `(self.p.x > 0)' is false: the chosen branch is disabled. The step of w1 is undone.`` and ``Error: The range of `with v in (self.p.free - self.p.held)' is empty: the step is disabled. The step of w2 is undone.``

Hidden checks for the test writer. Each breaks one claim:

- A trial that tries only the first option of each choice point gives `p1=false` in (Crit, Acq), claim 1. Add a variant with `await v = 7` so that the middle element is the only one that runs. Measured with `claims/lock7.use` and `claims/mid.cmd` (`claims/out-try-mid.txt`): after `step p1`, `?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled()}` gives `-> Tuple{p1=true,p2=false} : Tuple(p1:Boolean,p2:Boolean)`, and `step p1 1 2` then gives `n = 7`. USE lists the options of `Set{5, 7, 9}` as `1 for 5, 2 for 7, 3 for 9`. Do not rely on that order: the test must pass for any order of the range.
- A trial that counts a step that blocks as enabled gives `p2=true` after `step p2` in (Crit, Acq), claim 1.
- A trial that runs on the live state, or keeps a held or done process, changes the tuple or the `step` list, claim 2.
- A trial that turns every failure into `false` gives `s=false`, claim 5.
- A trial that runs the refinement check would make a step that breaks `refines atomic` disabled. Not covered by this toy. Copy the U9c lock toy without its map if the test writer wants it.

## 4. Root cause and smallest change

USE has no operation that asks about a process step without taking it. `MSystem.runProcessStep` (`use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java`, at the javadoc "The body of the shell command step p") takes a step on the live state, writes history and prints. `MSystem.choose` fails a step that lacks a choice. `MAwaitStatement.execute` and `MWithStatement.execute` fail a disabled step with a plain `EvaluationFailedException`, which cannot be told apart from a runtime error.

Smallest change, as tried in `fix-1.diff` (4 files, 128 lines added, 4 changed):

- `StandardOperationsObject`: a new `Op_oclIsEnabled`, registered next to `Op_oclIsNew`. `matches` accepts one class type whose class has a process operation (`MSystem.processOperation`). `eval` gives undefined for an undefined object, refuses a state that is not the system's current state, and returns `system.isEnabled(obj)`. The file has CRLF line endings. Keep them.
- `MSystem.isEnabled(MObject)`: refuses when a trial, a step (`fChoices != null`) or a call (`fCallStack` not empty) is open. Returns `false` for a done process. Otherwise it searches choice lists depth first from the empty list. A run that lacks a choice with `k` options adds the `k` lists one longer.
- `MSystem.tryStep`: saves the current state, the variable environment, the held and done processes and the branch depth, puts a copy of the state in place (`new MSystemState("enabled#try", saved)`, as `atomicRun` does), pushes a fresh `StatementEvaluationResult` on `fCurrentlyEvaluatedStatements` (without it `enterNonQueryOperation` throws a NullPointerException), and calls `runProcessStep` with a flag `fTrial` set. The run is enabled when it ends with the process not held at an await. A failure returns the number of missing options, or 0 when the step is disabled, or raises a `MultiplicityViolationException` with the step's message. Everything is restored in `finally`.
- `runProcessStep` under `fTrial`: skips the refinement check and returns before the history, the redo stack and the `Log.println`.
- `MSystem.choose` records the number of options it lacked. A new `MSystem.disabled(String)` marks a failure as "disabled" and returns the exception with its message unchanged. `MAwaitStatement` (await false in a branch), `MWithStatement` (empty range, not the undefined range) and the "still blocked" failure of `runProcessStep` throw through it.

Tests to copy: the ShellIT pairs of U4a and U9a (`use-gui/src/it/resources/testfiles/shell/`, the last pairs are `t239` to `t241`) for claims 1 to 6, and the parser tests that pair a model with its expected errors (`use-core/src/test/resources/org/tzi/use/parser/t16.use` and `t16.fail`, which use `oclIsNew`) for the type rule. Measured on the tried diff: `mvn -pl use-core test` 449 tests pass, ShellIT 253 tests pass.

For the translator unit:

- Write `p.oclIsEnabled()` as `ENABLED W(p)`, where `W` is the process action of `p`'s class in the generated spec (the disjunction of its label actions, applied to the process identifier) and `p` is the identifier of the object. In an invariant `context C inv: e`, `ENABLED` stands in a state predicate, which TLC evaluates (tla-reference `tla.md` rule 18).
- Expected values: the table of section 2, in each of the 9 states. The judge is `probes/Lock.tla`: TLC on the generated spec with the same `Show` invariant must print the same 9 lines as `probes/states.txt`. The invariant `SomeoneCanMove` must fail in TLC in the two deadlock states, as `check` does in USE.
- Refuse with a message: `oclIsEnabled` inside an operation body, a pre or postcondition, a query operation or an `await`, since USE refuses them.

## 5. Found, not fixed

- `step` clears the undo stack, so `undo` right after a step says `Error: nothing to undo` (measured, pre-existing in `runProcessStep`).
- A let of a class type bound to `oclUndefined(W)` prints its value as `-> null : OclVoid`, not with type `W` (measured, pre-existing).
- `brokenRefinement` and `isEnabled` both run a process body on a state copy with their own save and restore code. A shared helper would remove the duplicate if a third caller appears.
