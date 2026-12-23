---
name: verify-await
description: Check that the SOIL statement `await cond` and the shell command `resume N` block, refuse and finish calls exactly as the await semantics says, by running every schedule of a small producer and consumer system through the real USE jar in one batch and comparing each output line and state with a Python interpreter. Use after any change to MAwaitStatement, the blocked calls of MSystem, the resume methods of the SOIL statements, MGotoStatement.runBody, the Blocked catch of MObjectOperationCallStatement, or cmdResume in Shell.
---

# Verify await

## The property

`await cond` stops an operation call while `cond` is false, wherever it stands in the body except in a `for` body. `resume N` continues blocked call N only when its condition holds. The body then runs on from just after the await, through the rest of each enclosing statement, so an enclosing `while` re-tests its condition. For every schedule in scope, three conditions make the promise precise.

1. Output. Each command prints exactly the lines a Python interpreter of the semantics predicts. A call prints nothing when it runs to its end, and `Call N <command> blocked at await (self.n > 0).` when it blocks. `resume N` prints `Call N <command> finished.`, the same block line when the call blocks again, ``Error: Call N <command> is still blocked: `(self.n > 0)' is false.`` when the condition is false, or `Error: No blocked call N.`.
2. State. After each command, `?Tuple{n = s.n, got = s.got}` prints the interpreter's `n` and `got`.
3. List. `resume` at the end of the schedule lists the interpreter's blocked calls, in blocking order. A call that blocks again after a resume moves to the end of the list.

The harm if it breaks: a call runs past an await whose condition is false, or a refused resume changes the state. USE then reports a state that no interleaving of the calls reaches. The TLA+ translation maps each await to a PlusCal `await` and relies on this meaning.

No verifier runs on the USE Java code, so the check tests the real jar with generated schedules. The Python side only interprets the schedules.

## Run it

1. Build the jar from the repository root.

	```sh
	bazel build //use-assembly:use_home
	```

	If the build fails, check the target again. The jar is `bazel-bin/use-assembly/use_home/lib/use-gui.jar`.

2. Set `USE_HOME` to a USE 7.5.0 release (the folder with `etc/use.properties`). `ci/journeys/use-home.sh` downloads and checks one when `USE_HOME` is unset. Source it, or pass `--use-home`.

3. Run the check.

	```sh
	python3 -I .claude/skills/verify-await/await_check.py check
	```

	Use `--jar J` to test another build, and `--keep DIR` to keep `model.use`, `cmds.cmd` and `transcript.txt`. It takes about 11 seconds.

It prints one of three results and exits with the matching code.

- `PASS 10551 schedules (52755 commands of length 5, at most 3 calls of put, take, twice or put, guard, loop1, loop2, start n in 0..2) in one USE run of 158266 commands`. Exit 0.
- `FAIL N findings ...`, then one line per finding that names the condition (`output`, `state`, `list`) and the schedule. Exit 1.
- `missing input: <jar>` or `set USE_HOME or pass --use-home`. Exit 2. Build the jar, or point `--use-home` at a USE 7.5.0 release.
- `USE did not start` or `cannot read the transcript`. Exit 2. The environment is wrong, not USE.

## What is checked

One object `s : S` has a counter `n` and a sum `got`, and three operations.

- `put()` runs `self.n := self.n + 1`.
- `take(w)` runs `await self.n > 0; self.n := self.n - 1; self.got := self.got + w`.
- `twice(w)` runs `await self.n > 0; self.n := self.n - 1; label Again: await self.n > 0; self.n := self.n - 1; self.got := self.got + w`.
- `guard(w)` runs `self.got := self.got + w; if self.n < 2 then await self.n > 0; self.n := self.n - 1 end; self.got := self.got + w`. The first addition shows that the statement before a blocked await keeps its effect. With `n >= 2` the branch is not taken.
- `loop(w, k)` runs `declare c : Integer; c := k; while c > 0 do await self.n > 0; self.n := self.n - 1; c := c - 1 end; self.got := self.got + w`. The check calls it with `k = 1` (`loop1`) and `k = 2` (`loop2`). With `k = 2` the call can block on each turn, and the local `c` must survive each block.

A schedule starts with `reset`, creates `s` with `n` in 0..2 and `got = 0`, and runs 5 commands. Two scopes run in the same USE run. In the slice scope, each command starts a call of `put`, `take` or `twice`. In the nested scope, each command starts a call of `put`, `guard`, `loop1` or `loop2`. A schedule makes at most 3 calls, and any other command is `resume k`. The number k goes from 1 to one past the last number given to a blocked call, at most 3, so finished and unknown numbers are tried too. The j-th call of a schedule passes `w = 10^j`, so `got` shows which calls finished. Every schedule of length 5 is generated: 3279 schedules in the slice scope and 7272 in the nested scope. The interpreter runs each body as a Python generator that stops at each await whose condition is false, so a resume runs on from just after that await. A shorter schedule is a prefix of a longer one, and the state is checked after each command, so the shorter ones are covered.

## Read a failure

Rerun with `--keep DIR`, then find the schedule in `DIR/transcript.txt` after its `reset`.

- `output` on a start: the call blocked when it should run on, or ran on when it should block. Suspect `MAwaitStatement.execute` or `MObjectOperationCallStatement.execute`.
- `output` on a resume: the resume ran a call whose condition is false, refused one whose condition holds, or gave the wrong number. Suspect `MSystem.runBlockedCall` or `Shell.cmdResume`.
- `state` alone: a segment ran the wrong statements or was not undone. Suspect `MSystem.runBlockedCall`, `MGotoStatement.runBody`, or the `resume` method of the statement that encloses the await (`MAwaitStatement`, `MSequenceStatement`, `MConditionalExecutionStatement`, `MWhileStatement`, `MBlockStatement`).
- `list`: the order or the content of the blocked calls differs. Suspect `MSystem.hold`.

Do not weaken a condition to make a finding pass. Report the schedule and the transcript.

## Shown to fail

On copies of the checkout with a changed production file, built in a scratch directory and never committed, the check failed on each break.

- An await that never blocks: `MAwaitStatement.execute` tests `false && !holds(context)`. FAIL, 23431 findings over 3279 schedules, first `!s.put(); !s.take(10); !s.take(100) printed [], the interpreter says ['Call 1 !s.take(100) blocked at await (self.n > 0).']`, exit 1.
- A resume that runs the call when the condition is false: `MSystem.runBlockedCall` tests `false && !holds`. FAIL, 9515 findings, first `...; resume 1 printed ['Call 1 !s.take(100) finished.'], the interpreter says ["Error: Call 1 !s.take(100) is still blocked: ..."]`, and the state shows `n=-1`. Exit 1.

The two breaks above were shown on the slice (9a393d2). The two below were shown on 566da9c, with the nested scope.

- A resume that restarts the body: `MSystem.runBlockedCall` passes `null` instead of `blocked.fAwait.resumeKey()` to `MGotoStatement.runBody`. FAIL, 1022 findings over 10551 schedules, first `!s.put(); !s.twice(10); !s.put(); resume 1 printed ['Call 1 !s.twice(10) blocked at await (self.n > 0).'], the interpreter says ['Call 1 !s.twice(10) finished.']`. Exit 1.
- A resume that leaves the enclosing `while`: `MWhileStatement.resume` returns after the resumed turn without `execute(context, result)`. FAIL, 578 findings, first `!s.guard(1); !s.loop(10, 2); !s.put(); resume 2 printed ['Call 2 !s.loop(10, 2) finished.'], the interpreter says ['Call 2 !s.loop(10, 2) blocked at await (self.n > 0).']`. Exit 1.

The unbroken jar prints PASS and exits 0.

## Not covered

- A call that blocks inside another call or a `begin ... end` block, an undefined condition, and errors or postconditions that fail after a resume. The spec's claims 10 to 13 measure them. No journey drives them.
- `undo` and `redo` while a call is blocked. The `await` journey of `verify-use` drives the refusal of `undo`.
- `await` under `goto`, an await in a nested block or under a label inside an `if` or a `while`, compile errors such as the refusal of an await in a `for` body, `info model` printing, `write` and its replay, and `await` in the shell. The `await` journey drives the shell refusal, and the `await-nested` and `await-for` journeys drive `write` and the `for` refusal.
- Conditions other than `self.n > 0`, parameters in conditions, more than 3 calls, and schedules longer than 5 commands.

## Coverage record

| File | Covered part |
|---|---|
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MAwaitStatement.java` | `holds`, `execute`, `resumeKey` and `resume`: block on a false condition, run on from just after the await |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MGotoStatement.java` | `runBody(body, label, ...)`: run a body on from a label or an await key |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MSequenceStatement.java` | `resume`: run the rest of the sequence after the await |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MConditionalExecutionStatement.java` | `resume`: run on after an await in a branch |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MWhileStatement.java` | `resume`: finish the turn, then re-test the condition |
| `use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java` | `blockCall`, `hold`, `resumeBlockedCall`, `runBlockedCall`: the blocked calls, their numbers and the resume through `MGotoStatement.runBody` |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MObjectOperationCallStatement.java` | `execute`: the catch of `Blocked` that keeps the call open |
| `use-gui/src/main/java/org/tzi/use/main/shell/Shell.java` | `cmdResume`: `resume` and `resume N` |

Sync commit: `0500c553`. The refused-query change (#329, #330) makes `MSystem` refuse a query whose precondition does not hold, and a condition that cannot be evaluated, and lets `isEnabled` pass that refusal on. The pause change (#353) runs each command of the pause through `processLineSafely`. Neither changes `blockCall`, `hold`, `runBlockedCall` or `cmdResume`. The check passed on their jar. The sync commit before it was `05450edc`. The failed-call change (#314) takes a failed call off the call stack in `MSystem` and `MObjectOperationCallStatement`, and leaves `blockCall`, `hold` and `runBlockedCall` unchanged. The pause change (#302) records the input of the shell at each read, and leaves `cmdResume` unchanged. No call of this check's models fails with an exception. The check passed on their jar: PASS 10551 schedules. The sync commit before it was `91ebaa76`. That commit only drops comments from the covered files, so the check was not rerun on it. The sync commit before it was `7b68a35d`. U15 changed `Shell.cmdExit` and the exit branch of `Shell.processLine` (`7b68a35d`): under `-q`, `exit`, `q` and `quit` run the final check, and the exit status comes from `Log.quietExitStatus`. This check never runs under `-q` and reads no exit status of its own, and the commands it drives are unchanged, so the change has no effect on what it describes. The check passed on the jar of that change: PASS 10551 schedules. Before it, the sync commit was `f12cb898`. The change at that earlier commit resets the failed mark of held process calls, which this check does not model; the check passed on it unchanged. The nested await change (566da9c) replaced the top-level program counter with a resume key that the enclosing statements' `resume` methods follow. The interpreter, the model and the scope were rewritten for it, and the check passed on that build. The process change (9e5f065) touched the covered files only with code that runs inside a `step` of a process operation (`MProcessStep.active`, the process maps of `MSystem`, the `step` command of `Shell`, the refusal of a direct call of a process operation). This check's models declare no process. The check passed on that build, so the sync commit moved there. The procedure change (9ba7da7) adds procedure calls to `MSystem` (the stack of calls of a process step, `inProcessStep`, `isCallOpen`) and to `MObjectOperationCallStatement` (the procedure refusals and the `resume` of a held call). Each new path runs only when `inProcessStep()` holds, which needs a process operation at the bottom of the call stack. This check's models declare no process. The check passed on that build, so the sync commit moved there. The refinement change (1b0926f) adds to `MSystem` a check that runs only in a `step` of a model that declares `refines atomic` (`brokenRefinement`, `atomicRun`, `fAtomicRun` in `inProcessStep`), and leaves the blocked calls and `runBlockedCall` unchanged. The check passed on that build. The choice change (c994c39 to 0a8965c) adds the choice numbers and `choose` to `MSystem`, and to `MAwaitStatement` an error that runs only when `inBranch()` holds, inside a branch of `either` or the body of `with`. Each new path runs only in a process step that names its choices, and this check's models declare no process. The blocked calls and `runBlockedCall` are unchanged. The check passed on that build. The `oclIsEnabled()` change (6a05336) touches `MSystem.java` and `MAwaitStatement.java`. It adds `MSystem.isEnabled` and `tryStep`, which run a process step on a copy of the state, and it throws the failure of a false await in a step through `MSystem.disabled`, which keeps the message. Neither changes what this check drives, and the check passed on its jar. The failing-step change (b636868) deletes `MSystem.disabled` and makes `tryStep` count a failing trial step as disabled. It touches no step of this check's model: a false await still throws the same message from `MAwaitStatement.execute`, and the check passed on its jar.

To see whether the covered code changed since then, run this command.

```sh
git diff 9ba7da7d3a7296d7b9ca52dfeefdf0211840a51c -- use-core/src/main/java/org/tzi/use/uml/sys/soil/MAwaitStatement.java use-core/src/main/java/org/tzi/use/uml/sys/soil/MGotoStatement.java use-core/src/main/java/org/tzi/use/uml/sys/soil/MSequenceStatement.java use-core/src/main/java/org/tzi/use/uml/sys/soil/MConditionalExecutionStatement.java use-core/src/main/java/org/tzi/use/uml/sys/soil/MWhileStatement.java use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java use-core/src/main/java/org/tzi/use/uml/sys/soil/MObjectOperationCallStatement.java use-gui/src/main/java/org/tzi/use/main/shell/Shell.java
```

When it shows a change, read the change and confirm that the conditions above still describe it. Then run the check and see it pass. Move the sync commit forward only after both steps. `MSystem.java` and `Shell.java` also change for reasons unrelated to await. When a diff leaves the blocked calls and `cmdResume` alone, rerun the check and move the sync commit. If a change gives `await` another meaning, such as an await in a `for` body or a fair scheduler, rewrite the conditions and the interpreter before you run the check again.
