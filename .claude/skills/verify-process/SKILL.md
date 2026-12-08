---
name: verify-process
description: Check that the shell command `step p` runs PlusCal steps of `process` operations exactly as TLC does, by running every schedule of two processes (a race on a counter, the same with a lock taken by `await`, and both again with PlusCal procedures) through the real USE jar in one batch and comparing the set of states reached with TLC's states of the PlusCal probes Race.tla, Locked.tla, ProcRace.tla and Proc.tla. Use after any change to MProcessStep, MSystem.runProcessStep, holdProcess or inProcessStep, the yield in MLabelledStatement, MWhileStatement or MGotoStatement, the process refusal or the procedure calls in MObjectOperationCallStatement, or cmdStep in Shell.
---

# Verify process

## The property

For two processes that step in every order, the set of states USE reaches by `step p` equals the set of states TLC reaches on the matching PlusCal algorithm, projected onto the same variables. This holds as well when the processes call operations with labels, which run as PlusCal procedures. A step that USE refuses (a done process, a process still blocked) changes nothing.

The harm if it breaks: USE shows a run that no PlusCal interleaving has, or misses one that TLC finds, such as the lost update. The TLA+ translation maps each process operation to a PlusCal `process` and each USE label to a PlusCal label, and relies on the two giving the same steps.

No verifier runs on the USE Java code, so the check tests the real jar with every schedule up to a bound and takes TLC's reachable states as the oracle.

## Run it

1. Build the jar from the repository root: `mvn -q -B -o -pl use-core,use-gui -am package -DskipTests` (run it again without `-o` if the offline build fails).
2. Set `USE_HOME` to a USE 7.5.0 release (the folder with `etc/use.properties`). `ci/journeys/use-home.sh` downloads one when `USE_HOME` is unset. Source it, or pass `--use-home`.
3. Run the check.

	```sh
	python3 -I .claude/skills/verify-process/process_check.py check
	```

	Use `--jar J` to test another build, and `--keep DIR` to keep `model.use`, `cmds.cmd` and `transcript.txt`. It takes about 15 seconds.

It prints one of three results and exits with the matching code.

- `PASS 3768 schedules (race 13 states over 16 schedules of length 4, locked 17 states over 256 schedules of length 8, procrace 17 states over 64 schedules of length 6, proc 39 states over 3432 schedules of length 14) in one USE run of 186009 commands`. Exit 0.
- `FAIL N findings ...`, then one line per finding that names the condition (`extra`, `missing`, `refused`) and the schedule. Exit 1.
- `USE did not start`, `cannot read the transcript` or `cannot read the TLC states`. Exit 2. The environment is wrong, not USE.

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

## Read a failure

Rerun with `--keep DIR` and find the schedule in `DIR/transcript.txt` after its `reset`.

- `missing` alone: a step runs past a label it should stop at. Suspect the yield in `MLabelledStatement.execute`, `MWhileStatement.yieldAtLabel` or `MGotoStatement.execute`, or `MProcessStep.active`.
- `extra` with a pc TLC never pairs with those values: a step stops too early, or a frame or a program counter belongs to the wrong process. Suspect `MSystem.runProcessStep` and `holdProcess`.
- `extra` where the query prints an error: a step left a call open. Suspect the restore of the held frame and call in `MSystem.runProcessStep`.
- `missing` in `procrace` or `proc` alone: a label, a loop turn or an await inside a procedure does not end the step. Suspect `MSystem.inProcessStep` and `MProcessStep.isProcedure`.
- `extra` in `procrace` or `proc` with a wrong `in Lock::op`, or a pc after a return: the stack of calls is held or restored wrongly. Suspect `holdProcess`, `runProcessStep` and the `resume` of `MObjectOperationCallStatement`.
- `refused`: a refusal ran part of the body. Suspect the done and still-blocked tests at the top of `MSystem.runProcessStep`.

Do not weaken a condition or drop a TLC state to make a finding pass. Report the schedule and the transcript.

## Shown to fail

On copies of the checkout at 9e5f065 with one changed production file, built in a scratch directory and never committed:

- A label that does not end a step: `MLabelledStatement.execute` tests `false && MProcessStep.active(context)`. FAIL, 20 findings over 272 schedules, first `missing: race: TLC state ('0', '0', '0', 'read', 'write') is reached by no schedule`. Exit 1.
- A step that shares one frame between processes: `MSystem` keeps one `fSharedFrame`, written by `holdProcess` and restored by `runProcessStep` for every process. FAIL, 166 findings, first `extra: after locked step p1; step p1; step p1; step p2; step p1: unexpected output ['Process p1 at label Rel.', 'Process p2 blocked at await self.c.free.'] ["<input>:1:10: Undefined variable `c'."]`. p1's step ran in p2's frame, hit the unbound `t`, and left a call open. Exit 1.

On a copy of the checkout at 9ba7da7, built in a scratch directory and never committed:

- A label inside a procedure that does not end a step: `MLabelledStatement.execute` yields only when `context.getSystem().getCallStack().size() == 1`. FAIL, 34 findings over 3768 schedules, first `missing: procrace: TLC state ('0', 'read', 'read', 'add', 'add') is reached by no schedule`. Exit 1.

The unbroken jar prints PASS and exits 0.

## Not covered

- Labelled `while` turns and `goto` as step ends, inside a process body or a procedure, `fair` and `fair+`, more than two processes, and a process created after the first step. The spec's claims 7 and 8 measure them, and the `process` journey of `verify-use` drives none of them.
- Pre- and postconditions of a process operation, a step that fails at run time, `write` and its replay, `undo` after a step, and the compile errors. The `process` and `process-bad` journeys of `verify-use` drive the refusals, `write` and one compile error.
- Nested procedures, a tail call, a procedure called from a callee with no label, the procedure refusals (no first label, a result type, recursion, a call that no label follows) and the values of a procedure's parameters and locals. The spec's claims 3 and 4 measure them, and the `process-procedure` journey of `verify-use` drives the first refusal.
- Liveness: TLC's fairness properties are the translator's job. USE only records `fair`.

## Coverage record

| File | Covered part |
|---|---|
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MProcessStep.java` | `active`, `yieldAt`, `firstLabel`, `isProcedure` and the statement `step p` |
| `use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java` | `runProcessStep`, `holdProcess`, `describeProcesses`, `inProcessStep`: one step per process, its own stack of calls with a frame each, and its program counter |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MObjectOperationCallStatement.java` | the procedure call in a process step and `resume`: the call ends the step at the callee's first label, and the return runs the caller on |
| `use-core/src/main/java/org/tzi/use/uml/sys/MOperationCall.java` | `getCallerStatement`: the call statement a held procedure call returns to |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MLabelledStatement.java` | `execute`: a label reached in a process step ends the step |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MWhileStatement.java` | `yieldAtLabel`: a labelled loop's turn ends the step |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MGotoStatement.java` | `execute` and `runBody`: a goto ends the step, a step runs on from its label or await |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MAwaitStatement.java` | `execute` and `resumeKey`: a false await stops the process |
| `use-gui/src/main/java/org/tzi/use/main/shell/Shell.java` | `step` and `step p` |

Sync commit: `9ba7da7d3a7296d7b9ca52dfeefdf0211840a51c`. The check was written for 9e5f065 and passed on its jar. The procedure change (9ba7da7) adds a stack of calls to each process, so the scopes `procrace` and `proc` were added from its spec's probes, and the four scopes passed on its jar.

To see whether the covered code changed since then, run `git diff 9ba7da7d3a7296d7b9ca52dfeefdf0211840a51c --` followed by the files of the table. When it shows a change, read it and confirm that the property and the mapping above still describe it, then run the check and see it pass. Move the sync commit forward only after both steps. `MSystem.java`, `Shell.java` and the statement classes also change for other reasons. When a diff leaves the process steps alone, rerun the check and move the sync commit.
