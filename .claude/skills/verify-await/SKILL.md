---
name: verify-await
description: Check that the SOIL statement `await cond` and the shell command `resume N` block, refuse and finish calls exactly as the await semantics says, by running every schedule of a small producer and consumer system through the real USE jar in one batch and comparing each output line and state with a Python interpreter. Use after any change to MAwaitStatement, the blocked calls of MSystem, the Blocked catch of MObjectOperationCallStatement, or cmdResume in Shell.
---

# Verify await

## The property

`await cond` stops an operation call while `cond` is false, and `resume N` continues blocked call N only when its condition holds. For every schedule in scope, three conditions make the promise precise.

1. Output. Each command prints exactly the lines a Python interpreter of the semantics predicts. A call prints nothing when it runs to its end, and `Call N <command> blocked at await (self.n > 0).` when it blocks. `resume N` prints `Call N <command> finished.`, the same block line when the call blocks again, ``Error: Call N <command> is still blocked: `(self.n > 0)' is false.`` when the condition is false, or `Error: No blocked call N.`.
2. State. After each command, `?Tuple{n = s.n, got = s.got}` prints the interpreter's `n` and `got`.
3. List. `resume` at the end of the schedule lists the interpreter's blocked calls, in blocking order. A call that blocks again after a resume moves to the end of the list.

The harm if it breaks: a call runs past an await whose condition is false, or a refused resume changes the state. USE then reports a state that no interleaving of the calls reaches. The TLA+ translation maps each await to a PlusCal `await` and relies on this meaning.

No verifier runs on the USE Java code, so the check tests the real jar with generated schedules. The Python side only interprets the schedules.

## Run it

1. Build the jar from the repository root.

	```sh
	mvn -q -B -o -pl use-core,use-gui -am package -DskipTests
	```

	If the offline build fails, run it again without `-o`. The jar is `use-gui/target/use-gui.jar`.

2. Set `USE_HOME` to a USE 7.5.0 release (the folder with `etc/use.properties`). `ci/journeys/use-home.sh` downloads and checks one when `USE_HOME` is unset. Source it, or pass `--use-home`.

3. Run the check.

	```sh
	python3 -I .claude/skills/verify-await/await_check.py check
	```

	Use `--jar J` to test another build, and `--keep DIR` to keep `model.use`, `cmds.cmd` and `transcript.txt`. It takes about 6 seconds.

It prints one of three results and exits with the matching code.

- `PASS 3279 schedules (16395 commands of length 5, at most 3 calls of put, take and twice, start n in 0..2) in one USE run of 49186 commands`. Exit 0.
- `FAIL N findings ...`, then one line per finding that names the condition (`output`, `state`, `list`) and the schedule. Exit 1.
- `USE did not start` or `cannot read the transcript`. Exit 2. The environment is wrong, not USE.

## What is checked

One object `s : S` has a counter `n` and a sum `got`, and three operations.

- `put()` runs `self.n := self.n + 1`.
- `take(w)` runs `await self.n > 0; self.n := self.n - 1; self.got := self.got + w`.
- `twice(w)` runs `await self.n > 0; self.n := self.n - 1; label Again: await self.n > 0; self.n := self.n - 1; self.got := self.got + w`.

A schedule starts with `reset`, creates `s` with `n` in 0..2 and `got = 0`, and runs 5 commands. Each command starts a call of `put`, `take` or `twice`, at most 3 calls in a schedule, or is `resume k`. The number k goes from 1 to one past the last number given to a blocked call, at most 3, so finished and unknown numbers are tried too. The j-th call of a schedule passes `w = 10^j`, so `got` shows which calls finished. Every schedule of length 5 is generated: 3279 schedules. A shorter schedule is a prefix of a longer one, and the state is checked after each command, so the shorter ones are covered.

## Read a failure

Rerun with `--keep DIR`, then find the schedule in `DIR/transcript.txt` after its `reset`.

- `output` on a start: the call blocked when it should run on, or ran on when it should block. Suspect `MAwaitStatement.execute` or `MObjectOperationCallStatement.execute`.
- `output` on a resume: the resume ran a call whose condition is false, refused one whose condition holds, or gave the wrong number. Suspect `MSystem.runBlockedCall` or `Shell.cmdResume`.
- `state` alone: a segment ran the wrong statements or was not undone. Suspect `MAwaitStatement.runBody` or `MSystem.runBlockedCall`.
- `list`: the order or the content of the blocked calls differs. Suspect `MSystem.hold`.

Do not weaken a condition to make a finding pass. Report the schedule and the transcript.

## Shown to fail

On copies of the checkout with a changed production file, built in a scratch directory and never committed, the check failed on each break.

- An await that never blocks: `MAwaitStatement.execute` tests `false && !holds(context)`. FAIL, 23431 findings over 3279 schedules, first `!s.put(); !s.take(10); !s.take(100) printed [], the interpreter says ['Call 1 !s.take(100) blocked at await (self.n > 0).']`, exit 1.
- A resume that runs the call when the condition is false: `MSystem.runBlockedCall` tests `false && !holds`. FAIL, 9515 findings, first `...; resume 1 printed ['Call 1 !s.take(100) finished.'], the interpreter says ["Error: Call 1 !s.take(100) is still blocked: ..."]`, and the state shows `n=-1`. Exit 1.

The unbroken jar prints PASS and exits 0.

## Not covered

- A call that blocks inside another call or a `begin ... end` block, an undefined condition, and errors or postconditions that fail after a resume. The spec's claims 10 to 13 measure them. No journey drives them.
- `undo` and `redo` while a call is blocked. The `await` journey of `verify-use` drives the refusal of `undo`.
- `await` under `goto`, compile errors, `info model` printing, and `await` in the shell. The `await` journey drives the shell refusal.
- Conditions other than `self.n > 0`, parameters in conditions, more than 3 calls, and schedules longer than 5 commands.

## Coverage record

| File | Covered part |
|---|---|
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MAwaitStatement.java` | `holds`, `execute` and `runBody`: block on a false condition, run on from the await |
| `use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java` | `blockCall`, `hold`, `resumeBlockedCall`, `runBlockedCall`: the blocked calls, their numbers and the resume |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MObjectOperationCallStatement.java` | `execute`: the catch of `Blocked` that keeps the call open |
| `use-gui/src/main/java/org/tzi/use/main/shell/Shell.java` | `cmdResume`: `resume` and `resume N` |

Sync commit: `9a393d2d940be5cef8f103ee5ac4a60be4d7771a`. No covered file changed after it when this skill was written.

To see whether the covered code changed since then, run this command.

```sh
git diff 9a393d2d940be5cef8f103ee5ac4a60be4d7771a -- use-core/src/main/java/org/tzi/use/uml/sys/soil/MAwaitStatement.java use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java use-core/src/main/java/org/tzi/use/uml/sys/soil/MObjectOperationCallStatement.java use-gui/src/main/java/org/tzi/use/main/shell/Shell.java
```

When it shows a change, read the change and confirm that the conditions above still describe it. Then run the check and see it pass. Move the sync commit forward only after both steps. `MSystem.java` and `Shell.java` also change for reasons unrelated to await. When a diff leaves the blocked calls and `cmdResume` alone, rerun the check and move the sync commit. If a change gives `await` another meaning, such as nested awaits or a fair scheduler, rewrite the conditions and the interpreter before you run the check again.
