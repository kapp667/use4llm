---
name: verify-process
description: Check that the shell command `step p` runs PlusCal steps of `process` operations exactly as TLC does, by running every schedule of two processes (a race on a counter, the same with a lock taken by `await`, and both again with PlusCal procedures) through the real USE jar in one batch and comparing the set of states reached with TLC's states of the PlusCal probes Race.tla, Locked.tla, ProcRace.tla and Proc.tla. Use after any change to MProcessStep, MSystem.runProcessStep, holdProcess or inProcessStep, the yield in MLabelledStatement, MWhileStatement or MGotoStatement, the process refusal or the procedure calls in MObjectOperationCallStatement, or cmdStep in Shell. It also checks that under a `refines atomic` map USE accepts exactly the steps that TLC's refinement check of LockedRight.tla, LockedWrong.tla and RaceRefines.tla accepts. Use it as well after any change to brokenRefinement, atomicRun or MModel.refinement. It also checks that the PlusCal choices `either` and `with`, picked by the numbers of `step p c1 c2`, reach exactly TLC's states of Choice.tla. Use it as well after any change to MEitherStatement, MWithStatement, MSystem.choose or the choice numbers of MProcessStep. It also checks that `p.oclIsEnabled()` equals TLC's `ENABLED` of the process action in every reachable state of Lock.tla and of LockFail.tla, whose step Rel fails. Use it as well after any change to MSystem.isEnabled, tryStep or Op_oclIsEnabled, or to how a process step fails and is undone. It also checks that the postconditions of a procedure call and of the process call still hold after an earlier step of the process failed and was undone, or after an `oclIsEnabled()` trial, against a Python oracle. Use it as well after any change to the failed mark of an operation call (`setExecutionFailed`, `executionHasFailed`) or to `exitNonQueryOperation`.
---

# Verify process

The USE home is `bazel-bin/use-assembly/use_home`, built by `bazel build //use-assembly:use_home` (the `use-gui.jar` and the plugin jars of `lib/`).

## The property

For two processes that step in every order, the set of states USE reaches by `step p` equals the set of states TLC reaches on the matching PlusCal algorithm, projected onto the same variables. This holds as well when the processes call operations with labels, which run as PlusCal procedures. A step that USE refuses (a done process, a process still blocked) changes nothing.

The harm if it breaks: USE shows a run that no PlusCal interleaving has, or misses one that TLC finds, such as the lost update. The TLA+ translation maps each process operation to a PlusCal `process` and each USE label to a PlusCal label, and relies on the two giving the same steps.

Under `refines atomic`, USE accepts a step exactly when TLC's action property `[][Next]_vars` of the atomic reading holds on the mapped states of that step, and USE undoes a refused step. The harm if it breaks: USE reports a refinement that TLC refutes, or refuses a step that refines, and the generated `PROPERTY Refines` no longer means what USE checked.

No verifier runs on the USE Java code, so the check tests the real jar with every schedule up to a bound and takes TLC's reachable states as the oracle.

## Run it

1. Build the USE home from the repository root: `bazel build //use-assembly:use_home` (Bazel rebuilds what changed).
2. Set `USE_HOME` to a USE 7.5.0 release (the folder with `etc/use.properties`). `ci/journeys/use-home.sh` downloads one when `USE_HOME` is unset. Source it, or pass `--use-home`.
3. Run the check.

	```sh
	python3 -I .claude/skills/verify-process/process_check.py check
	```

	Use `--jar J` to test another build, and `--keep DIR` to keep `model.use`, `cmds.cmd` and `transcript.txt`. It takes about 40 seconds. `--keep DIR` puts the refinement run in `DIR/refines`, the choice run in `DIR/choice`, the two `oclIsEnabled` runs in `DIR/enabled` and `DIR/enabledfail` and the two postcondition runs in `DIR/postproc` and `DIR/postproc_bump`.

It prints one of three results and exits with the matching code.

- `PASS 3768 schedules (race 13 states over 16 schedules of length 4, locked 17 states over 256 schedules of length 8, procrace 17 states over 64 schedules of length 6, proc 39 states over 3432 schedules of length 14) in one USE run of 186009 commands, 13s; refines atomic: 528 schedules (lockright 16 steps accepted, 0 refused over 256 schedules of length 8, lockwrong 0 steps accepted, 2 refused over 256 schedules of length 8, racelast 12 steps accepted, 2 refused over 16 schedules of length 4) in one USE run of 17217 commands; either and with: 128 schedules (choice 7 states over 64 schedules of 2 steps, 72 steps refused, choiceone 3 states over 64 schedules of 2 steps, 100 steps refused) in one USE run of 2049 commands; oclIsEnabled: 4352 schedules (enabled 9 states over 4096 schedules of length 6, 13958 steps refused, enabledfail 5 states over 256 schedules of length 4, 564 steps refused) in two USE runs of 145922 commands; postconditions after an undone step: 2916 schedules (postproc 2187 schedules of length 7, 564 pauses, postproc_bump 729 schedules of length 6, 672 pauses) in two USE runs of 99146 commands`. A step counts once per state and process, and an accepted step counts only when it changes the state. Exit 0.
- `FAIL N findings ...`, then one line per finding that names the condition (`extra`, `missing`, `refused`) and the schedule. Exit 1.
- `missing input: <jar>` or `set USE_HOME or pass --use-home`. Exit 2. Build the jar, or point `--use-home` at a USE 7.5.0 release.
- `USE did not start`, `cannot read the transcript` or `cannot read the TLC states` or `cannot run the refinement scopes` or `cannot run the choice scopes` or `cannot run the enabled scope` or `cannot run the postcondition scopes`. Exit 2. The environment is wrong, not USE.

## What is checked

Four scopes run in one USE run, each with processes `p1` and `p2`. The first two share one counter `c`, and the last two share one lock `l`.

- `race`: `Inc.run()` is `label Read: t := self.c.n; label Write: self.c.n := t + 1`. Its probe is `Race.tla`, 13 TLC states, among them the lost update (`n = 1` with both done).
- `locked`: `Locked.run()` is `label Acq: await self.c.free; self.c.free := false; label Read: ...; label Write: ...; label Rel: self.c.free := true`. Its probe is `Locked.tla`, 17 TLC states, none with both done and `n = 1`.
- `procrace`: `Racer.run()` is `label Start: self.l.add(1)`, and `Lock::add(k)` is the procedure `declare t : Integer; label Read: t := self.n; label Write: self.n := t + k`. Its probe is `ProcRace.tla`, 19 TLC states, 17 after the projection below. The lost update is among them.
- `proc`: `Caller.run()` is `label Start: self.l.acquire(); label Crit: self.l.add(1); label Leave: self.l.release()`, with the procedures `acquire()` (`label Acq: await self.free; self.free := false`) and `release()` (`label Rel: self.free := true`). Its probe is `Proc.tla`, 39 TLC states. The only state with both done has `n = 2`, and in 10 states a process waits at `Acq` inside `acquire` while the lock is taken.

Each body copies its local `t` into the attribute `tCopy` at the end of each step, so the state shows each process's own frame. The setup sets `tCopy` to 0, as PlusCal initialises `t`. A schedule is every word over `{p1, p2}` of length 4 for `race`, 8 for `locked` and 6 for `procrace`, the most steps a run takes before both are done, so every interleaving of the steps is a schedule and every TLC state is in reach. For `proc`, each process takes 7 steps, and the 16384 words of length 14 would take minutes. The check runs the 3432 words with 7 steps of each process instead. Each path of TLC steps has at most 7 steps of each process, so it is a prefix of one of these words, and every TLC state is still in reach. A blocked process that is stepped again is refused inside these words, and a step of a done process is refused in the other scopes. Refused steps fall inside the same words. Each schedule runs `reset`, the setup, then each `step pX` followed by `step` (the listing) and a query of the shared attributes and, in `race` and `locked`, each `tCopy`. The state before the first step is read too, so shorter runs are covered as prefixes.

A USE state maps to a TLC state as the spec of the process change says: `at label L` is pc `L`, `blocked at await self.c.free` is `Acq` (the label of that await's step), `is done` is `Done`. For `procrace` and `proc`, the state also holds the procedure on top of each process's stack: the innermost `in Lock::op` of the listing, or none when the listing names none, against PlusCal's `procedure` field of the head of `stack[p]`. The spec of the procedure change gives this rule. The parameter `k` and the local `t` of `add` are not projected, because PlusCal keeps them as global variables that `return` restores while USE drops the frame. They show through `n`: the lost update is reached only when each process keeps its own `t` between `Read` and `Write`. The TLC states are in `Race-states.txt`, `Locked-states.txt`, `ProcRace-states.txt` and `Proc-states.txt`, one per line, made from the probes with `pcal.trans`, then `tlc2.TLC -deadlock -dump` (`ProcRace.cfg` and `Proc.cfg` set `defaultInitValue`) and the conjuncts of each dumped state joined in one line. Rerun TLC on the probes when you change them, with the pinned `tla2tools.jar` of the `tla-reference` skill.

Three conditions:

1. `extra`: a state USE reaches is not a TLC state, or the listing or the query printed something else.
2. `missing`: a TLC state that no schedule reaches.
3. `refused`: a step that printed `Error: ...` changed the state.

## The refinement scopes

A second USE run loads a model with `refines atomic` and `map Counter::free = true`. Each scope creates only its own objects, so `Run(q)` tries only `p1` and `p2`. Every word over `{p1, p2}` of length 8 for the lock scopes and 4 for the race is a schedule. Each runs as above, with the query `?Tuple{n = c.n, free = c.free}` or `?Tuple{n = c.n, last = c.last}`.

- `lockright`: `LockR.run()` is the `locked` body without `tCopy`, on a `Counter`, whose `free` maps to `true`. Its probe is `LockedRight.tla`. TLC finds no error over 17 states.
- `lockwrong`: `LockW.run()` is the same body on a `Gate`, which has no map, so `free` maps to itself. Its probe is `LockedWrong.tla`. TLC reports the action property violated at `Acq` of `p1`, with `free` going to `FALSE`.
- `racelast`: `Inc.run()` is `label Read: t := self.c.n; label Write: self.c.n := t + 1; self.c.last := self` on a `Tally`, with no map. Its probe is `RaceRefines.tla`, on `RaceLast.tla`. TLC reports the action property violated at the second `Write` of the lost update.

The oracle is a Python interpreter in `process_check.py`. It runs each schedule on the concrete steps of `Locked.tla` and `RaceLast.tla` (`lock_step`, `race_step`) and maps each state with the scope's map. It accepts a step when the mapped state is unchanged, or when it equals `Run(q)` of `LockedAtomic.tla` or `RaceAtomic.tla` (`lock_run`, `race_run`) from the mapped state before the step, for some `q`. A refused step leaves the state as it was. For a refused step, the oracle builds the exact error line of the spec, which names the first mapped attribute, in name order, that changed. The oracle is tied to TLC twice. It must refuse exactly the last step of each TLC counterexample above. In `lockright`, where it refuses nothing, the states USE reaches must equal TLC's 17 states of `Locked.tla` projected onto `n`, `free` and both program counters. To rerun TLC, run `pcal.trans` on `Locked.tla` and `RaceLast.tla`, then `tlc2.TLC -config <M>.cfg <M>` for `LockedRight`, `LockedWrong` and `RaceRefines`, with the pinned `tla2tools.jar`.

Four more conditions:

4. `step`: the first `Error` line of `step pX` is not the oracle's. A step of a done process must print `Error: Process pX is done.`, and a still-blocked step counts as accepted.
5. `state`: after a step, the listing and the query differ from the oracle's state (n, free or last, pc1, pc2).
6. `lockright`: a refused step, or a set of reached states that differs from TLC's.
7. `oracle`: the interpreter disagrees with a TLC counterexample.

## The choice scopes

A third USE run loads a model where two processes `w1` and `w2` share a `Pool p` and run one step, the step `A` of `Choice.tla`:

	label A: either await self.p.x > 0; self.p.x := self.p.x - 1 | self.p.x := self.p.x + 2 end;
	with v in self.p.free - self.p.held do self.p.held := self.p.held->including(v) end

`choice` sets `p.free` to `Set{1, 2}`, and `choiceone` to `Set{1}`. A schedule is a word of two steps, each `step wX c1 c2` with `wX` in `{w1, w2}` and both choices in `{1, 2}`: 64 schedules per scope. These are every branch of the `either` and every element of a range of at most two elements, so every successor of every reachable state is tried. The other steps are refused and undone: a branch whose `await` is false, a choice past the end of the range, an empty range, and a step of a done process. Each step is followed by `step` and `?Tuple{x = p.x, held = p.held}`, and the state before the first step is read too. A USE state is `(x, held, pc1, pc2)`, with `held` sorted and pc `A` or `done`. The oracle is TLC's states of `Choice.tla` with `Choice.cfg` (`Free = {1, 2}`, 7 states) and `ChoiceOne.cfg` (`Free = {1}`, 3 states), in `Choice-states.txt` and `ChoiceOne-states.txt`, made with `tlc2.TLC -deadlock -dump` and the conjuncts of each dumped state joined in one line. The conditions are `extra`, `missing` and `refused`, as above.

## The enabled scope

A fourth USE run loads the toy of `Lock.tla`. Two processes `p1` and `p2` of class `W` share a `Lock l` with `free = true` and `n = 0`:

	label Acq: await self.l.free; self.l.free := false;
	label Crit: either await self.l.n = 0; with v in Set{5, 7, 9} do await v > 8; self.l.n := v end | await self.l.n = 1; self.l.n := 0 end;
	label Rel: self.l.free := true

A schedule is every word of length 6 over `step p1`, `step p1 1 3`, `step p2` and `step p2 1 3`: 4096 schedules. Six steps take both processes to the end, and `1 3` is the only choice list that runs `Crit` (`9` is the third element in USE's printed order of the range). The other steps are refused and undone. After each step, and before the first, the run prints `step`, then `?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled(), n = l.n, free = l.free}`, then `step` again. A USE state is `(pc1, pc2, n, free)`, with pc mapped as in the first four scopes. The oracle is `Lock-states.txt`, the 9 lines that the invariant `Show` of `Lock.tla` prints with `Lock.cfg`: each TLC state with `ENABLED W("p1")` and `ENABLED W("p2")`. To remake it, run `pcal.trans` on `Lock.tla`, then `tlc2.TLC -config Lock.cfg Lock` with the pinned `tla2tools.jar`, and keep the printed tuples.

A fifth USE run, the scope `enabledfail`, loads the same toy with one change. Class `W` has a second link `other : Lock`, which is never set, and step `Rel` is `self.other.free := true`. That step fails in USE and is undone, so `oclIsEnabled()` must be `false` at `Rel`. The judge is `LockFail.tla`, where `Rel` is `await other[self] \in Locks; free := TRUE` and `other` is `NoLock`: an action whose value is undefined is no transition. A schedule is every word of length 4 over the same four steps: 256 schedules. Three steps take a process to `Rel`, so the fourth tries every failing `Rel`. The oracle is `LockFail-states.txt`, the 5 tuples that `Show` prints with `LockFail.cfg`. Remake it as for `Lock.tla`. TLC may print the tuples in another order.

Five conditions:

8. `enabled`: in a TLC state, the two values of `oclIsEnabled()` differ from TLC's `ENABLED`.
9. `moved`: the listing after the query differs from the listing before it. The trial step left a process held, done or moved.
10. `extra`, `missing` and `refused`, as above. A trial that leaks its copy of the state shows as `extra`, because the query reads `n` and `free` after the two `oclIsEnabled()` calls.

## The postcondition scopes

A sixth and a seventh USE run, `postproc` and `postproc_bump`, check that a step that was undone leaves nothing behind that switches off a later postcondition. No PlusCal probe has postconditions, so the judge is a Python oracle (`post_fail`) that applies the rule directly: a step that fails is undone, and every later step checks the postconditions of the open calls as if the failed attempt never happened. One process `p` of class `Q` has the attributes `n`, `d` and `m`:

	bump()    label P: self.n := self.n + 5; assert self.d > 0; self.m := self.m + 1      post Small: self.n < 5
	process run()    label B: self.bump(); label C: self.m := self.m + 10; assert self.d > 0; label D: self.m := self.m + 100      post Few: self.m < 50

A schedule is a word over three actions: `step p`, `!p.d := 1 - p.d` and `?p.oclIsEnabled()`. After each action the run sends `c`, then `step` (the listing) and `?Tuple{n = p.n, d = p.d, m = p.m}`. A failed postcondition pauses the shell and prints the report, and `c` continues and prints the error line. When nothing paused, `c` prints `Error: Unknown command`, so the check also catches a pause that should not happen. The state before the first action is read too.

- `postproc` starts at `n = -10, d = 1`. The call of `bump` keeps `Small`, and the end of `run` breaks `Few`, so the process postcondition is checked after an assert failed and was undone at `C`, after a false `oclIsEnabled()` trial at `C` and after a trial that breaks `Few`. The bound is 7: the longest path is a step into `bump`, the step out of it, a toggle, a failed step, a toggle and two steps.
- `postproc_bump` starts at `n = 0, d = 0`. `bump` fails at its assert, and once `d` is 1 its return breaks `Small`, so the procedure postcondition is checked after a failed step and after a false trial. The bound is 6.

The oracle states for each action the exact lines: `Process p at label L.` or `... in Q::bump.` after a step that works, the assert error with `The step of p is undone.`, the first line of the paused report and the error line after `c` (`... in operation call `Q::bump(self:p)'. The step of p is undone.` for the procedure, without the last sentence for the process), `Error: Process p is done.`, and `-> true : Boolean` or `-> false : Boolean`, where a trial that would break a postcondition pauses too and `c` prints `-> false : Boolean`. Two conditions:

11. `post`: the output of an action or of the `c` after it differs from the oracle's, such as a step that is accepted where the oracle expects the pause.
12. `state`: the listing or the query after an action differs from the oracle's state, such as `Process p is done.` with `m=111` where the step of `run` must have been refused.

The two scopes add 7 seconds to the 27 seconds of the other scopes (measured, 99146 commands in two runs).

## Read a failure

Rerun with `--keep DIR` and find the schedule in `DIR/transcript.txt` after its `reset`.

- `missing` alone: a step runs past a label it should stop at. Suspect the yield in `MLabelledStatement.execute`, `MWhileStatement.yieldAtLabel` or `MGotoStatement.execute`, or `MProcessStep.active`.
- `extra` with a pc TLC never pairs with those values: a step stops too early, or a frame or a program counter belongs to the wrong process. Suspect `MSystem.runProcessStep` and `holdProcess`.
- `extra` where the query prints an error: a step left a call open. Suspect the restore of the held frame and call in `MSystem.runProcessStep`.
- `missing` in `procrace` or `proc` alone: a label, a loop turn or an await inside a procedure does not end the step. Suspect `MSystem.inProcessStep` and `MProcessStep.isProcedure`.
- `extra` in `procrace` or `proc` with a wrong `in Lock::op`, or a pc after a return: the stack of calls is held or restored wrongly. Suspect `holdProcess`, `runProcessStep` and the `resume` of `MObjectOperationCallStatement`.
- `refused`: a refusal ran part of the body. Suspect the done and still-blocked tests at the top of `MSystem.runProcessStep`.
- `step` where USE prints nothing and the oracle refuses, then `state`: the refinement check did not run or accepted a broken step. Suspect `brokenRefinement` and the test of `refinement()` in `runProcessStep`.
- `step` where USE refuses and the oracle accepts: `atomicRun` failed to run an enabled body, or a label ended it. Suspect `fAtomicRun` in `inProcessStep` and the swapped state in `atomicRun`.
- `missing` in `choice` alone, with `held = {2}`: a choice of `with` does not bind the element it names. Suspect `MWithStatement.execute` and `MSystem.choose`. With `x = 2` or `x = 4` missing, suspect the branch that `MEitherStatement.execute` runs.
- `refused` in `choice` or `choiceone`: a disabled choice, an empty range or a missing number left a change. Suspect the undo of a failed step in `MSystem.runProcessStep`.
- `state` after a refused step: the undo left a change, a held frame, or the process in the done set. Suspect the broken branch of `runProcessStep`.
- `enabled` with `false` where TLC has `TRUE`: the search of choice lists in `MSystem.isEnabled` misses a list, or `tryStep` counts a step that runs as disabled. With `true` where TLC has `FALSE`: `tryStep` counts a step that blocks at an await as enabled, or a done process is tried.
- `post` or `state` in `postproc` or `postproc_bump` alone, after a failed step or a trial: an undone step left a mark on a held call, so a later step skipped a postcondition. Suspect the failed mark of the held calls (`MOperationCall.setExecutionFailed`) in `MSystem.runProcessStep`, `tryStep` and `MObjectOperationCallStatement.runCall`, and the skip in `exitNonQueryOperation`.
- `moved`, or `extra` in `enabled` alone: the trial ran on the live state or kept a held or done process. Suspect the save and restore in `MSystem.tryStep` and the `fTrial` return in `runProcessStep`.

Do not weaken a condition or drop a TLC state to make a finding pass. Report the schedule and the transcript.

## Shown to fail

On copies of the checkout at 9e5f065 with one changed production file, built in a scratch directory and never committed:

- A label that does not end a step: `MLabelledStatement.execute` tests `false && MProcessStep.active(context)`. FAIL, 20 findings over 272 schedules, first `missing: race: TLC state ('0', '0', '0', 'read', 'write') is reached by no schedule`. Exit 1.
- A step that shares one frame between processes: `MSystem` keeps one `fSharedFrame`, written by `holdProcess` and restored by `runProcessStep` for every process. FAIL, 166 findings, first `extra: after locked step p1; step p1; step p1; step p2; step p1: unexpected output ['Process p1 at label Rel.', 'Process p2 blocked at await self.c.free.'] ["<input>:1:10: Undefined variable `c'."]`. p1's step ran in p2's frame, hit the unbound `t`, and left a call open. Exit 1.

On a copy of the checkout at 9ba7da7, built in a scratch directory and never committed:

- A label inside a procedure that does not end a step: `MLabelledStatement.execute` yields only when `context.getSystem().getCallStack().size() == 1`. FAIL, 34 findings over 3768 schedules, first `missing: procrace: TLC state ('0', 'read', 'read', 'add', 'add') is reached by no schedule`. Exit 1.

On a copy of the checkout at 1b0926f, built in a scratch directory and never committed:

- A step that skips the refinement check: `MSystem.runProcessStep` sets `String broken = null;` instead of calling `brokenRefinement`. FAIL, 1028 findings, first `step: after lockwrong step p1 USE printed [], the oracle 'Error: Step of p1 does not refine atomic: the mapped value of c.free goes from true to false, ...'`, then `state: after lockwrong step p1 USE is in ('0', 'false', 'read', 'acq'), the oracle in ('0', 'true', 'acq', 'acq')`. Exit 1.

On a copy of the jar at 0a8965c with one recompiled class, never committed:

- A `with` that always binds the first element: `MWithStatement.execute` assigns `elements.get(0)` instead of `elements.get(k)`. FAIL, 2 findings, `missing: choice: TLC state ('2', '2', 'a', 'done') is reached by no schedule` and the same with `('2', '2', 'done', 'a')`. Exit 1.

On a copy of the jar at 6a05336 with one recompiled class, never committed:

- An `oclIsEnabled()` that tries only the first option of each choice point: `MSystem.isEnabled` loops `for (int i = Math.min(needed, 1); i >= 1; i--)`. FAIL, 1932 findings, first `enabled: after enabled step p1 USE is in ('crit', 'acq', '0', 'false') with oclIsEnabled() ('false', 'false'), TLC's ENABLED is ('true', 'false')`. Exit 1.

On a jar built from b2e2bc0, the U7 code that rethrows a failure of the trial step as an error, never committed:

- FAIL, 132 findings, first ``extra: after enabledfail step p1; step p1; step p1; step p1 1 3: unexpected output ['Process p1 at label Rel.', 'Process p2 at label Acq.'] ["-> Could not evaluate. oclIsEnabled(): The value of expression `self.other' is undefined. The step of p1 is undone."]``. Exit 1.

On a jar built at 62ed937e with the two lines removed that clear the failed mark of the held calls in `MSystem.runProcessStep` (issues 38 and 39), never committed:

- A held call stays marked failed after an undone step, so its postcondition is skipped. FAIL, 138 findings, all in the two postcondition scopes, first `post: after postproc step p; step p; !p.d := 1 - p.d; step p; !p.d := 1 - p.d; step p; step p then step p USE printed ['Process p is done.'] then ["Error: Unknown command `c'. Try `help'."], the oracle expects the pause of Q::run then ["Error: postcondition false in operation call `Q::run(self:p)'."]`. Exit 1. The other nine scopes pass on that jar. The jar with the lines passes, exit 0.

The unbroken jar prints PASS and exits 0.

## Not covered

- A refinement check that tries only the stepping process as `q`. In these scopes, a step that refines always matches `Run` of its own process, so the check cannot tell it from a check that tries every process. Maps of non-Boolean attributes, more than one map, a map that reads other objects, and `Run(q)` with a procedure call are not driven either. The spec's claims cover the compile errors of maps.

- Labelled `while` turns and `goto` as step ends, inside a process body or a procedure, `fair` and `fair+`, more than two processes, and a process created after the first step. The spec's claims 7 and 8 measure them, and the `process` journey of `verify-use` drives none of them.
- Pre- and postconditions of a process operation beyond the two scopes above (a precondition, a postcondition on a query operation, a state-machine transition of a held call, more than one object, a step that fails other than at an assert), `write` and its replay, `undo` after a step, and the compile errors. The `process` and `process-bad` journeys of `verify-use` drive the refusals, `write` and one compile error.
- Nested procedures, a tail call, a procedure called from a callee with no label, the procedure refusals (no first label, a result type, recursion, a call that no label follows) and the values of a procedure's parameters and locals. The spec's claims 3 and 4 measure them, and the `process-procedure` journey of `verify-use` drives the first refusal.
- Nested `either` and `with`, an `either` of more than two branches, a range that is not a `Set`, `either` and `with` outside a process step, a label inside a branch, the text of the choice errors, and `write` of the choice numbers. The spec's claims 2 to 14 measure them, and the `process-choice` journey of `verify-use` drives the missing choice, the empty range and the printed order of the range.
- `oclIsEnabled()` in a SOIL body, a pre or postcondition, a query operation and an `await`, a step that fails other than through an undefined link, an `either` whose first branch fails, an undefined object, the invariant `check`, a step that breaks `refines atomic`, and a range order other than USE's printed one. The spec's claims 3 to 6 measure them, and the `process-enabled` journey of `verify-use` drives the query operation and the class without a process.
- Liveness: TLC's fairness properties are the translator's job. USE only records `fair`.

## Coverage record

| File | Covered part |
|---|---|
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MProcessStep.java` | `active`, `yieldAt`, `firstLabel`, `isProcedure` and the statement `step p` |
| `use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java` | `runProcessStep`, `holdProcess`, `describeProcesses`, `inProcessStep`: one step per process, its own stack of calls with a frame each, and its program counter. `brokenRefinement`, `atomicRun` and `abstractState`: the refinement check of a step and its undo |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MObjectOperationCallStatement.java` | the procedure call in a process step and `resume`: the call ends the step at the callee's first label, and the return runs the caller on |
| `use-core/src/main/java/org/tzi/use/uml/sys/MOperationCall.java` | `getCallerStatement`: the call statement a held procedure call returns to. `setExecutionFailed` and `executionHasFailed`: a held call never keeps a failed mark from an undone step |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MLabelledStatement.java` | `execute`: a label reached in a process step ends the step |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MWhileStatement.java` | `yieldAtLabel`: a labelled loop's turn ends the step |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MGotoStatement.java` | `execute` and `runBody`: a goto ends the step, a step runs on from its label or await |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MAwaitStatement.java` | `execute` and `resumeKey`: a false await stops the process |
| `use-gui/src/main/java/org/tzi/use/main/shell/Shell.java` | `step` and `step p` |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MEitherStatement.java` | `execute` and `runBranch`: the branch a choice names runs, and a false await in it disables the step |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MWithStatement.java` | `execute`: the element a choice names, in the printed order of the range, and the empty range |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MProcessStep.java` and `MSystem.java` | the choice numbers of `step p c1 c2`, `choose`, and the undo of a step that a choice disables |
| `use-core/src/main/java/org/tzi/use/uml/mm/MModel.java` | `refinement()`: the map of `refines atomic`, or none |
| `use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java` | `isEnabled`, `tryStep` with a failing trial as disabled, the count of missing options in `choose`, and the `fTrial` return of `runProcessStep`: `oclIsEnabled()` |
| `use-core/src/main/java/org/tzi/use/uml/ocl/expr/operations/StandardOperationsObject.java` | `Op_oclIsEnabled` |
| `use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java` | `exitNonQueryOperation`: the postconditions of a held call after an undone step or a trial |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MAwaitStatement.java` and `MWithStatement.java` | the disabled failures, a false await and an empty range: their messages, which a trial step treats as any failure |

Sync commit: `08f29669`. It merges the change of refused queries (#329, #330, #353) and the import change (#345). Neither changes what the other one describes. The check passed on the merged jar: PASS 3768 schedules. On the branch side of the merge, the sync commit was `bc683788`. The import change (#345) touches one covered file, `MModel.java`: the constants, the assumes and the types that imports bring in, and the lookup of an association. `refinement()` and the map of `refines atomic` are unchanged. This check's models import nothing and declare no constant, so the property and the mapping still describe the code. The thirteen scopes passed on that jar: PASS 3768 schedules. On the other side, it was `0500c553`. The refused-query change (#329, #330) makes `MSystem` refuse a query whose precondition does not hold, and a condition that cannot be evaluated, and lets `isEnabled` pass that refusal on. The pause change (#353) runs each command of the pause through `processLineSafely`. A step that runs into a refused query is undone, as every failed step is, and `verify-failed-call` checks that case. The check passed on their jar. The sync commit before it was `05450edc`. The failed-call change (#314) makes a step that fails with a `RuntimeException` undo its effects and leave no call open, as a step that fails with a message already did. `verify-failed-call` checks that case. The pause change (#302) leaves `step` and `step p` unchanged. The thirteen scopes passed on their jar: PASS 3768 schedules. The sync commit before it was `91ebaa76`. That commit only drops comments from the covered files, so the check was not rerun on it. The sync commit before it was `7b68a35d`. U15 changed `Shell.cmdExit` and the exit branch of `Shell.processLine` (`7b68a35d`): under `-q`, `exit`, `q` and `quit` run the final check, and the exit status comes from `Log.quietExitStatus`. This check never runs under `-q` and reads no exit status of its own, and the commands it drives are unchanged, so the change has no effect on what it describes. The check passed on the jar of that change: PASS 3768 schedules. Before it, the sync commit was `f8e27ac1`. At that commit the check gained the postcondition scopes of #38 and #39 and passed on this commit. The check was written for 9e5f065 and passed on its jar. The procedure change (9ba7da7) adds a stack of calls to each process, so the scopes `procrace` and `proc` were added from its spec's probes, and the four scopes passed on its jar. The refinement change (1b0926f) adds the check of `refines atomic` to `runProcessStep`, so the refinement scopes were added from its spec's probes, and the seven scopes passed on its jar. The choice change (c994c39 to 0a8965c) adds `either` and `with` to a process step, so the choice scopes were added from its spec's probe `Choice.tla`, and the nine scopes passed on its jar. The `oclIsEnabled()` change (e5201c3 to 6a05336) adds `MSystem.isEnabled`, which tries a step on a copy of the state, so the enabled scope was added from its spec's probe `Lock.tla`, and the ten scopes passed on its jar. The failing-step change (b636868) makes `tryStep` count a failing trial as disabled and deletes `MSystem.disabled`, whose callers in `MAwaitStatement` and `MWithStatement` now throw the same message. The scope `enabledfail` was added from its spec's probe `LockFail.tla`, and the eleven scopes passed on its jar. The undone-step change (issues 38 and 39) clears the failed mark of the held calls in `runProcessStep`. The scopes `postproc` and `postproc_bump` were added from its spec's Python oracle, and the thirteen scopes passed on its jar.
The U7 change adds two getters to `MWithStatement`, `getVarName` and `getRange`, which the plugin reads. `execute` and the messages are unchanged, so no scope changed, and the thirteen scopes passed on the U7 jar (`PASS 3768 schedules`, exit 0).

To see whether the covered code changed since then, run `git diff <sync commit> --` followed by the files of the table. When it shows a change, read it and confirm that the property and the mapping above still describe it, then run the check and see it pass. Move the sync commit forward only after both steps. `MSystem.java`, `Shell.java` and the statement classes also change for other reasons. When a diff leaves the process steps alone, rerun the check and move the sync commit.
