---
name: verify-failed-call
description: Check that a USE call that fails leaves no call on the call stack, no variable frame and no effect, and that a query never reads the `self` of its callee, over every nest of at most three calls (query, SOIL operation, process step, blocked call) with one failure at every place or none, through the real USE jar, compared with a Python model. Use after any change to the call stack code of MSystem (evaluatePreConditions, enterQueryOperation, enterNonQueryOperation, exitQueryOperation, exitNonQueryOperation, evaluatePostConditions, execute, runProcessStep, runBlockedCall), to ExpObjOp.eval or to MObjectOperationCallStatement.runCall.
---

# Verify a failed call

## The property

A call that fails leaves nothing behind. After the failed command, the shell shows exactly the calls that `openter` left open, every attribute has the value it had before that command, names are still defined, and `oclIsEnabled()`, `step`, `resume` and a new blocking call answer as in a fresh session with the same state. A call that does not fail gives the value that the model below computes, with the `self` of each caller intact.

A break has one of three effects. A stale call makes USE refuse `oclIsEnabled()`, `step` and `resume` for the rest of the session. A half-applied statement stays in the state. A query answers with a wrong value and no message. The TLA+ plugin judges its specs against USE, so each effect can turn a wrong spec into a pass.

No verifier runs on the USE Java code, so the check tests the real jar with generated models. The Python side states the rule and predicts every output line.

## Run it

1. Build the jar from the repository root.

	```sh
	bazel build //use-assembly:use_home
	```

	The jar is `bazel-bin/use-assembly/use_home/lib/use-gui.jar`.

2. Set `USE_HOME` to a USE 7.5.0 release (the folder with `etc/use.properties`). `ci/journeys/use-home.sh` downloads and checks one when `USE_HOME` is unset. Source it, or pass `--use-home`.

3. Run the check.

	```sh
	python3 -I .claude/skills/verify-failed-call/failed_call_check.py check
	```

	Use `--jar J` to test another build, `--jobs N` to set the number of parallel runs (the default is 3, or the number of cores if lower), and `--keep DIR` to keep `model.use`, `cmds.cmd` and `transcript.txt` of each run. It takes about 10 seconds on 4 cores.

It prints one of these results and exits with the matching code.

- `PASS 530 cases (300 nests of at most 3 calls, with and without openter), 17040 commands in 6s`. Exit 0.
- `FAIL N findings ...`, then one line per case with the first command whose output differs, what USE printed and what the rule gives. Exit 1.
- `missing input: <jar>` or `set USE_HOME or pass --use-home`. Exit 2.
- `USE did not start on batch N`. Exit 2. The environment is wrong, not USE.

## What is checked

A nest is one to three calls. Each level is a query or a SOIL operation, and a query calls only queries. The first level is entered in one of four ways.

- `eval` is `?o1.f1(1)` on a nest of queries.
- `call` is `!o1.f1()`, or `!o1.r := o1.f1(1)` for a query.
- `step` makes the first level a `process`, run by `step o1`.
- `resume` makes the first level a SOIL operation that blocks at `await`, then runs `resume 1`.

A case has no failure, or one failure at one level: a false precondition, a precondition that cannot be evaluated, a body that fails (after the callee returned, or before the `await`), a false postcondition, a postcondition that cannot be evaluated, or a missing result. Each level takes the places that its kind has. A query that cannot be evaluated is `self.boom(0)`, whose precondition `z > 0` is false, so USE refuses it.

That gives 300 nests. Each runs with and without an enclosing `openter`, except that a `step` inside `openter` is refused before it starts and has one case per shape: 530 cases.

After the command of a case, probes read `info opstack`, the attributes `r` and `w` of every level, `oclIsEnabled()`, `step`, `resume` and a new call that blocks at `await` and is then resumed. Before a `step`, `?o1.oclIsEnabled()` must give `true` for a step that runs. For a step that runs into a refused query it must refuse with the reason, and for a missing result it must give `false`. The check does not ask where the tried step pauses the shell (see "Not covered"). For `eval` and `call`, `undo` must take back the statement before the failed one. At a pause, `info opstack` must list the calls of the nest up to the failing level. Each body that can write does so before it can fail, so a half-applied command shows. Level k runs on object `ok` with `n = k` and returns ten times the value of its callee plus its own `n`, read after the callee returned, so a `self` left behind changes a digit of the value.

The prediction holds these rules, from the fixes of #314, #329 and #330.

- A failed command changes no attribute. A failed step leaves the process at its label. A failed `resume` discards the call and keeps the statements run before the `await`.
- A query whose precondition does not hold or cannot be evaluated is refused. So is a query whose postcondition cannot be evaluated. The error names the operation call and the condition.
- `oclIsEnabled()` is refused with the same reason when the tried step refuses a query.
- A call that reaches its `await` inside `openter` is refused, and undone.

The check compares the values, the refusal messages and the listed calls. It does not compare the lines of the precondition and postcondition reports, their warning headers or the stack traces.

## Read a failure

Rerun with `--keep DIR`. A finding names the run folder and the class of the case, then the entry, the shape (`Q` query, `S` SOIL operation, `P` process, `R` blocking operation), the failing level and the place. The class is in `DIR/runs/<n>/model.use`. Its commands and their output are in `DIR/runs/<n>/transcript.txt`.

- `info opstack` lists a call, or `oclIsEnabled()` cannot be evaluated: a call was not popped. Suspect the `finally` of `MSystem.enterQueryOperation` or `enterNonQueryOperation`, or the loop of `MSystem.execute` that drops the calls of a failed statement.
- A `Sequence` with the right values but a non-zero `w` after a failure: the command was not undone. Suspect `MSystem.execute`.
- A value with a wrong digit and no message: a caller read the `self` of its callee. Suspect `MSystem.evaluatePostConditions`.
- `Undefined variable`: a variable frame stayed. Suspect `MObjectOperationCallStatement.runCall`.
- `!sp.waits()` is refused as inside another call: a running statement stayed on the statement stack.

Do not weaken a rule to make a finding pass. Report the case and the transcript.

## Shown to fail

`make-broken-jar.sh` builds a copy of the jar whose `MSystem.enterQueryOperation` keeps a refused call on the call stack. It compiles the one patched class in a scratch folder and leaves the checkout unchanged.

```sh
.claude/skills/verify-failed-call/make-broken-jar.sh bazel-bin/use-assembly/use_home/lib/use-gui.jar <out>/use-gui.jar
python3 -I .claude/skills/verify-failed-call/failed_call_check.py check --jar <out>/use-gui.jar
```

The broken jar gives `FAIL 128 findings over 530 cases`, the first being ``runs/0 K1 eval Q prefalse at level 1: `info opstack` gave 1. K1::f1, the rule gives no active operations.``, exit 1. The unbroken jar prints PASS and exits 0. The journey `failed-call` of `verify-use` fails on the same broken jar. A jar built without the fixes of #329 and #330 gives `FAIL 298 findings over 530 cases`.

## Not covered

- #331: arguments of a data type constructor read the earlier parameters. No case calls a constructor.
- #332: a failed operation leaves a protocol state machine marked as executing. No model has a state machine.
- #333: a SOIL operation that calls itself without end hangs the shell. No nest recurses.
- `check` with more than one thread shares one call stack.
- #342: a `resume` or a `step` that ends in an internal error, such as a recursion without end, does not say that the call was discarded or the step undone, as a refusal does. No case ends in an internal error.
- `oclIsEnabled()` of a process whose tried step meets a false condition of a SOIL operation or of the process, or a postcondition of one that cannot be evaluated. USE pauses the shell inside the tried step, and the check does not ask there.
- A failure of `openter` or `opexit` itself, a query's false postcondition (a warning only), calls through `collect`, a stack overflow, a process whose procedure has labels, nests deeper than 3 and two failures in one nest. `FailedCallStackTest`, `t270`, `t271` and the `verify-process` check cover some of these.

## Coverage record

| File | Covered part |
|---|---|
| `use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java` | `evaluatePreConditions`, `refusal`, the refusal in the trial step of `isEnabled`, `enterQueryOperation`, `enterNonQueryOperation`, `removeFromCallStack`, `exitQueryOperation`, `exitNonQueryOperation`, `evaluatePostConditions`, the failure path of `execute`, and `runProcessStep` and `runBlockedCall` when their call fails |
| `use-core/src/main/java/org/tzi/use/uml/ocl/expr/ExpObjOp.java` | `eval`: enter, exit and the bindings of a query call |
| `use-core/src/main/java/org/tzi/use/uml/ocl/expr/RefusedQueryException.java` | The exception that a refused query raises |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MObjectOperationCallStatement.java` | `execute` and `runCall`: the exit of a failed SOIL call |

Sync commit: `0500c553`. The check passed on the jar built from it.

To see whether the covered code changed since then, run this command.

```sh
git diff 0500c553 -- use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java use-core/src/main/java/org/tzi/use/uml/ocl/expr/ExpObjOp.java use-core/src/main/java/org/tzi/use/uml/ocl/expr/RefusedQueryException.java use-core/src/main/java/org/tzi/use/uml/sys/soil/MObjectOperationCallStatement.java
```

When it shows a change, read the change and confirm that the rules above still describe it. Then run the check and see it pass. Move the sync commit forward only after both steps. `MSystem.java` also changes for reasons unrelated to failed calls. When a diff leaves the functions above alone, rerun the check and move the sync commit.
