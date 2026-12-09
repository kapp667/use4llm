# Spec U7b: a step that fails makes `p.oclIsEnabled()` false

Goal: USE never reports a value wrongly. Every answer is right, or an explicit error. A TLA+ spec generated from a USE model means what the transformed USE does, and a hand-written PlusCal probe judges both.

This spec amends spec U7 (`u7/evidence/spec-u7.md`). It states only what changes. Everything in spec U7 that this file does not name still holds.

The amended rule replaces the third bullet of "The USE form" in spec U7, section 2:

- A step is disabled, and `p.oclIsEnabled()` is `false` for it, when every list of choices either blocks at a false await or fails. A step that fails is undone, as `step p` undoes it, so it is no transition. The translator writes such a step as `Fail`, which TLA+ reads as no transition. A missing choice is not a failure. `oclIsEnabled()` tries each option of that choice point.

The decision record is `triage.md` (class D4). Its reversal criterion is a model where a step fails in USE but the generated step is a real transition in TLC, or a USE user who relies on the error.

Files of this spec are under `<evidence>`: `claims/` (models, command files, measured outputs, `run.sh`), `probes/` (the PlusCal judge and TLC's output), and `fix-1.diff` (the tried change, without tests).

Run a claim with `USE_RELEASE=<use-7.5.0 release> claims/run.sh <use-gui.jar> <model> <cmd>`. Base is the fork's `TLA+` at b2e2bc0. "Try" is base with `fix-1.diff` applied.

## 1. Behavior today

`claims/fail.use` is the U7 lock toy with one change. Step `Rel` assigns `self.other.free := true`, and `other` is never set. The model has three invariants: `SomeoneCanMove`, `EnP1` (p1 can move) and `NoStuck` (a tautology over `oclIsEnabled()`). The setup operation names the processes `W1` and `W2`.

With `claims/fail.cmd`, after `step W1` and `step W1 1 3`, process W1 stands at `Rel` (`claims/out-base-fail.txt`):

- `?W1.oclIsEnabled()` gives ``-> Could not evaluate. oclIsEnabled(): The value of expression `self.other' is undefined. The step of W1 is undone.``
- `check` gives `N/A` for all three invariants and ends with `checked 3 invariants in ..., 0 failures.`

The generated spec disagrees in silence. The reviewer measured TLC on it (`review-round-1.md`). With `NoStuck` alone TLC reports `No error has been found` over 5 states. With all three invariants TLC reports `EnP1` violated. USE reports `N/A` for both.

The order of the branches of an `either` changes the answer today. `claims/either.use` has a box `b` with `x = 0` and an undefined link `o`. Three processes have one step `A`, an `either` of two assignments. The assignment `self.b.o.x := 1` fails, and `self.b.x := 2` runs. With `claims/either.cmd` (`claims/out-base-either.txt`):

- `fr` (fails, then runs): ``-> Could not evaluate. oclIsEnabled(): The value of expression `self.b.o' is undefined. The step of fr is undone.``
- `rf` (runs, then fails): `-> true : Boolean`
- `ff` (fails, then fails): ``-> Could not evaluate. oclIsEnabled(): The value of expression `self.b.o' is undefined. The step of ff is undone.``

The cause is that the search over choice lists stops at the first failing list and raises an error.

## 2. Behavior required

Each expected line is exact and was measured on the tried change (`claims/out-try-*.txt`).

1. A failing step is `false`. With `claims/fail.use` and `claims/fail.cmd`, after `step W1` and `step W1 1 3`:
   - `?W1.oclIsEnabled()` gives `-> false : Boolean`.
   - `?Tuple{w1 = W1.oclIsEnabled(), w2 = W2.oclIsEnabled()}` gives `-> Tuple{w1=false,w2=false} : Tuple(w1:Boolean,w2:Boolean)`.
2. Invariants agree with TLC. In the same run, `check` gives these lines in this order:

		checking invariant (1) `Lock::EnP1': FAILED.
		  -> false : Boolean
		checking invariant (2) `Lock::NoStuck': OK.
		checking invariant (3) `Lock::SomeoneCanMove': FAILED.
		  -> false : Boolean
		checked 3 invariants in <time>, 2 failures.

3. The judge's 5 states. With `claims/fail.use` and `claims/states.cmd` (`claims/out-try-states.txt`), the command file prints `?Tuple{w1 = W1.oclIsEnabled(), w2 = W2.oclIsEnabled(), n = l.n, free = l.free}` in each reachable state. The 5 tuples are, in order:
   - start: `Tuple{w1=true,w2=true,n=0,free=true}`
   - after `step W1`: `Tuple{w1=true,w2=false,n=0,free=false}`
   - after `step W1 1 3`: `Tuple{w1=false,w2=false,n=9,free=false}`
   - after `reset`, the setup again and `step W2`: `Tuple{w1=false,w2=true,n=0,free=false}`
   - after `step W2 1 3`: `Tuple{w1=false,w2=false,n=9,free=false}`

   These are the 5 rows TLC prints for the judge `probes/LockFail.tla` (`probes/states.txt`), with `TRUE` read as `true`. Section 3 gives the judge.
4. The order of an `either` does not matter. With `claims/either.use` and `claims/either.cmd`:
   - `?fr.oclIsEnabled()` gives `-> true : Boolean`.
   - `?rf.oclIsEnabled()` gives `-> true : Boolean`.
   - `?ff.oclIsEnabled()` gives `-> false : Boolean`.
   - `?Tuple{fr = fr.oclIsEnabled(), rf = rf.oclIsEnabled(), ff = ff.oclIsEnabled()}` gives `-> Tuple{fr=true,rf=true,ff=false} : Tuple(fr:Boolean,rf:Boolean,ff:Boolean)`.
5. Nearby case, unchanged. In the same run, `?let u : FailRun = oclUndefined(FailRun) in u.oclIsEnabled()` gives `-> null : OclVoid` on base and on try.
6. Nothing moves after a failed trial. In `claims/fail.cmd`, these lines follow the `check` of claim 2:
   - `!l.n := 4`, then `?W1.oclIsEnabled()` gives `-> false : Boolean`.
   - `step` lists `Process W1 at label Rel.` and `Process W2 at label Acq.`
   - `?l.n` gives `-> 4 : Integer`. `undo` then undoes the assignment, and `?l.n` gives `-> 9 : Integer`. The trial did not touch the undo stack.
   - `step W1` gives ``Error: The value of expression `self.other' is undefined. The step of W1 is undone.``, as on base. `step` again lists W1 at `Rel` and W2 at `Acq`.
   - `write` ends with the two lines `step W1` and `step W1 1 3`. The trials wrote no history.
7. The refusal while an operation call or a step is open is unchanged. ShellIT pair `t246` keeps its lines 12, 17, 24 and 25 (measured: the only mismatch of `t246` on try is at line 31).
8. A process whose step evaluates `oclIsEnabled()` now counts as disabled. The step of `s` in `t246` is `label S: await self.w.oclIsEnabled()`. The step fails because `oclIsEnabled()` is refused inside a step, and `step s` still reports that error. So `?Tuple{p1 = p1.oclIsEnabled(), s = s.oclIsEnabled()}` gives `-> Tuple{p1=true,s=false} : Tuple(p1:Boolean,s:Boolean)` (measured on try, ShellIT diff).
9. Messages of `step` are unchanged. U4a's messages ``Await `...' is false: the chosen branch is disabled.`` and ``The range of `...' is empty: the step is disabled.`` keep their text. ShellIT pairs `t242` to `t245` and `t247` pass on try unchanged.

### ShellIT pairs whose expectation changes

Only `t246` changes. In `use-gui/src/it/resources/testfiles/shell/t246.in`, replace lines 31 and 32:

	*-> Could not evaluate. oclIsEnabled(): Evaluation of expression `self.w.oclIsEnabled' failed due to following reason:
	*  oclIsEnabled() is evaluated only when no operation call or process step is open. The step of s is undone.

with the single line:

	*-> Tuple{p1=true,s=false} : Tuple(p1:Boolean,s:Boolean)

Measured on try: ShellIT runs 259 tests, and the one failure is `t246` at that place (`shellit-try.txt`).

### Hidden checks for the test writer

Each breaks one claim:

- A fix that turns only the undefined-object failure into `false` and keeps the error for other failures. Add a step that fails another way, such as an `assert false`, and expect `false`.
- A fix that returns `false` at the first failing choice list, without trying the others. It gives `fr=false`, which breaks claim 4.
- A fix that also turns the refusal of `isEnabled` into `false`. It gives `false` for `?l.ask(p1)` in `t246`, which breaks claim 7.
- A trial that leaves the failed step's effects in place. It changes `?l.n` or the `step` list, which breaks claim 6.

## 3. The judge

`probes/LockFail.tla` is the U7 judge `Lock.tla` with one change. Each process has `other[self] = NoLock`, and step `Rel` is `await other[self] \in Locks; free := TRUE;`. USE fails an assignment through an undefined link and undoes the step. In TLA+, an action whose value is undefined in a state is no transition there, which the guard writes out.

Commands, with `TLA2TOOLS` set to the pinned jar:

	java -cp "$TLA2TOOLS" pcal.trans -nocfg LockFail.tla                          # exit 0
	java -cp "$TLA2TOOLS" tlc2.TLC -workers 1 -config Show.cfg LockFail           # exit 0
	java -cp "$TLA2TOOLS" tlc2.TLC -workers 1 -config LockFail.cfg LockFail       # exit 12

With `Show.cfg`, TLC finds 5 distinct states, and `Show` prints `<<pc["p1"], pc["p2"], n, free, ENABLED W("p1"), ENABLED W("p2")>>` once per state (`probes/states.txt`):

| pc p1 | pc p2 | n | free | ENABLED W("p1") | ENABLED W("p2") |
|---|---|---|---|---|---|
| Acq | Acq | 0 | TRUE | TRUE | TRUE |
| Crit | Acq | 0 | FALSE | TRUE | FALSE |
| Acq | Crit | 0 | FALSE | FALSE | TRUE |
| Rel | Acq | 9 | FALSE | FALSE | FALSE |
| Acq | Rel | 9 | FALSE | FALSE | FALSE |

With `LockFail.cfg`, TLC reports `Invariant SomeoneCanMove is violated.` in state (Rel, Acq), as `check` does in USE in claim 2. USE on try prints the same 5 rows in claim 3. USE on base gives an error in the two `Rel` rows (`claims/out-base-states.txt`).

## 4. Root cause and smallest fix

Root cause: `MSystem.tryStep` (`use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java`, lines 386 to 389 at b2e2bc0). When a trial step fails with no missing choice and the failure was not marked by `MSystem.disabled`, it throws a `MultiplicityViolationException` with the step's message. The exception leaves `isEnabled`, so the search over choice lists stops at the first failing list. This explains both findings. A failing step gives an error, and `either fails | runs` gives an error while `either runs | fails` gives `true`.

Smallest fix, as tried in `fix-1.diff` (3 files, 4 lines added, 16 removed):

- In `tryStep`, catch `EvaluationFailedException` and return `fNeeded`. The value is 0 for a failure and the number of options for a missing choice. The search then tries the other choice lists, and a step with no list that runs gives `false`.
- Delete the field `fDisabled` and the method `MSystem.disabled(String)`. Nothing reads them after the change. Their three callers throw `new EvaluationFailedException` with the same message again: `MAwaitStatement.execute`, `MWithStatement.execute`, and the "is still blocked" failure in `runProcessStep`. The messages do not change.
- `MSystem.java`, `MAwaitStatement.java` and `MWithStatement.java` have LF line endings. Keep them.

Measured on try: `mvn -q -B -o -pl use-core test` passes 449 tests (`core-try.txt`, surefire reports). ShellIT fails only `t246`, as section 2 states.

Tests to copy: the ShellIT pairs `t242` to `t247` in `use-gui/src/it/resources/testfiles/shell/`. Write new pairs from `claims/fail.use` with `claims/fail.cmd` and `claims/states.cmd`, and from `claims/either.use` with `claims/either.cmd`.

For the translator: no change. The translator already writes a failing step as `Fail`. The reviewer's generated spec for `fail.use` and USE on try both report `EnP1` violated and `NoStuck` holding.

## 5. Found, not fixed

- `step` clears the undo stack (spec U7, section 5). Claim 6 works around it by doing the assignment after the steps.
- Claim 8 turns a refused `oclIsEnabled()` inside an await into a disabled step. The translator refuses that model, so no TLA+ spec disagrees. A user reading `s=false` sees no hint that the step of `s` can never run. Only `step s` shows the error.
