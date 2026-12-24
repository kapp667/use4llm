---
name: verify-constants
description: Check that USE accepts the values of a model's constants exactly when every `assume` holds, names the first false assume when it refuses, keeps nothing after a refusal or a `reset`, and prints the given values back, by running every case of a small scope through the real USE jar in one batch and comparing with Python. Use after any change to MSystem.setConstantValues, MSystem.reset, ExpConstant, MModel's constants or assumptions, or the shell command `constants`.
---

# Verify constants

## The property

A model declares `constants N : Integer, K : Set(Integer)` and `assume Name: expr`. The shell command `constants N = 3, K = Set{1,2}` gives all values at once. For every combination of values in scope, four conditions make the promise precise.

1. Accept. The command prints nothing exactly when every assumption is true for the values.
2. Name. When it refuses, it prints one `Error: Assumption `X' is false` line, and X is the first false assumption in declaration order.
3. Nothing kept. After a refusal, `?N` prints the "no values" error, so the model runs nothing.
4. Value. After an accepted command, `?N` and `?K` print exactly the given values, and the `reset` that starts the next case wipes them (a kept value makes the next `constants` fail with "already have values").

The harm if it breaks: USE runs a model on values that break its assumptions, or on stale values, and reports a verdict that holds for another model. The TLA+ translator maps `CONSTANT` and `ASSUME` to this feature and relies on it.

No verifier runs on the USE Java code, so the check tests the real jar with generated inputs. The Python side only evaluates the three assumptions on the integers and sets it generates.

## Run it

1. Build the jar from the repository root.

	```sh
	bazel build //use-assembly:use_home
	```

	If the build fails, check the target again. The jar is `bazel-bin/use-assembly/use_home/lib/use-gui.jar`.

2. Set `USE_HOME` to a USE 7.5.0 release (the folder with `etc/use.properties`). `ci/journeys/use-home.sh` downloads and checks one when `USE_HOME` is unset. Source it, or pass `--use-home`.

3. Run the check.

	```sh
	python3 -I .claude/skills/verify-constants/constants_check.py check
	```

	Use `--jar J` to test another build, and `--keep DIR` to keep `model.use`, `cmds.cmd` and `transcript.txt`. It takes about a second plus the JVM start.

It prints one of three results and exits with the matching code.

- `PASS 128 cases (N in -3..4, K every subset of 0..3; 73 accepted, 55 refused) in one USE run of 513 commands`. Exit 0.
- `FAIL N findings ...`, then one line per finding that names the condition (`accept`, `refuse`, `name`, `kept`, `value`, `reset`) and the case. Exit 1.
- `missing input: <jar>` or `set USE_HOME or pass --use-home`. Exit 2. Build the jar, or point `--use-home` at a USE 7.5.0 release.
- `USE did not start` or `cannot read the transcript`. Exit 2. The environment is wrong, not USE.

## What is checked

The scope is every N in -3..4 and every subset K of {0,1,2,3}: 128 cases. The model has three assumptions that mix both constants: `Lower: N > -2`, `Bound: K->forAll(x | x <= N + 2)`, `Size: K->size() <= N + 2`. 73 cases satisfy all three, and each of the three is the first false one in some of the 55 others. One USE run reads one command file of 513 commands: for each case `reset`, `constants N = n, K = Set{...}`, `?N`, `?K`. The check pairs each command with its echo in the transcript, so a missing or extra line is an exit 2, not a pass.

## Read a failure

Rerun with `--keep DIR` and read `DIR/transcript.txt` at the named case.

- `accept` or `refuse`: the assumption check is skipped, wrong or too strict.
- `name`: the error names another assumption. The order is declaration order, from `MModel.assumptions()`.
- `kept`: a refused command left values behind.
- `value`: a printed value differs from the given one, or a set lost or gained an element.
- `reset`: `reset` printed something.

Do not weaken a condition to make a finding pass. Report the case and the transcript. If USE changed the wording of the error, fix the pattern in `check` only after you read the transcript and the spec.

## Shown to fail

On copies of the checkout with a changed `MSystem`, built in a scratch directory and never committed, the check failed on each break.

- The assumptions are not checked: the test in `setConstantValues` is `if (false)`. FAIL, 110 findings (`refuse` and `kept` for each of the 55 refused cases), first `N=-3 K=Set{} accepted although assume Lower is false`, exit 1.
- `reset` keeps the values: the `fConstantValues.clear()` call in `reset` is removed. FAIL, 118 findings, first `N=-1 K=Set{0} refused with ["Error: The constants already have values. Use `reset' to give new values."] although every assume holds`, exit 1.

The unbroken jar prints PASS and exits 0.

## Not covered

- Other constant types: Boolean, String, `Set(String)`, `Set(Boolean)`. The `constants` journey of `verify-use` uses Integer and `Set(Integer)`.
- Type errors in a value, a missing or unknown constant name, an undefined value, and giving values in a non-empty state. The `constants` journey drives the non-empty and the repeated command.
- Assumptions that are undefined or cannot be evaluated.
- Reads of constants in invariants, pre- and postconditions, bodies and queries, and `check` after the values are given. The `constants` journey shows a read in a query only.
- The refusal of other commands before `constants`, and of an assignment to a constant. The `constants` journey of `verify-use` drives both.
- Model load errors (bad type, duplicate or clashing name, non-Boolean assumption). The use-core parser tests cover them.
- `info model` output.
- Constants and assumes that an import brings in. `verify-imports` checks which ones come in, that a false imported assume is refused and named, and that good values are accepted.

## Coverage record

| File | Covered part |
|---|---|
| `use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java` | `setConstantValues`, `reset`, `constantValue`, `hasConstantValues` |
| `use-core/src/main/java/org/tzi/use/uml/ocl/expr/ExpConstant.java` | evaluation of a constant read |
| `use-core/src/main/java/org/tzi/use/uml/mm/MModel.java` | `constants()` and `assumptions()`: declaration order of the assumptions |
| `use-gui/src/main/java/org/tzi/use/main/shell/Shell.java` | the command `constants`: parsing of the values and the error output |

Sync commit: `08f29669`. It merges the change of refused queries (#329, #330, #353) and the import change (#345). Neither changes what the other one describes. The check passed on the merged jar: PASS 128 cases. On the branch side of the merge, the sync commit was `bc683788`. The import change (#345) puts the constants and assumes of imported files in `MModel.constants()` and `MModel.assumptions()`, before those of the model itself. The names, the types and the order of the model's own ones stay the same, and `MSystem`, `ExpConstant` and `Shell` are unchanged. This check's model imports nothing, so the four conditions still describe it. The check passed on that jar: PASS 128 cases. On the other side, it was `0500c553`. The refused-query change (#329, #330) makes `MSystem` refuse a query whose precondition does not hold, and a condition that cannot be evaluated, and lets `isEnabled` pass that refusal on. The pause change (#353) runs each command of the pause through `processLineSafely`. Neither changes `setConstantValues`, `reset` or the command `constants`. The check passed on their jar. The sync commit before it was `05450edc`. The printing change (#303) makes `ExpConstant.toString` append `@pre`, and leaves the evaluation of a constant unchanged. The failed-call change (#314) and the pause change (#302) leave `setConstantValues`, `reset` and the command `constants` unchanged. The check passed on their jar: PASS 128 cases. The sync commit before it was `91ebaa76`. That commit only drops comments from the covered files, so the check was not rerun on it. The sync commit before it was `7b68a35d`. U15 changed `Shell.cmdExit` and the exit branch of `Shell.processLine` (`7b68a35d`): under `-q`, `exit`, `q` and `quit` run the final check, and the exit status comes from `Log.quietExitStatus`. This check never runs under `-q` and reads no exit status of its own, and the commands it drives are unchanged, so the change has no effect on what it describes. The check passed on the jar of that change: PASS 128 cases. Before it, the sync commit was `f12cb898`. The change at that earlier commit resets the failed mark of held process calls, which this check does not model; the check passed on it unchanged. The await change (9a393d2) adds the blocked calls and the undo and redo guard to `MSystem` and the command `resume` to `Shell`, and removes no line of either file; the check passed on that build. The nested await change (566da9c) changes `init`, the blocked calls, `runBlockedCall` and `writeSoilStatements` in `MSystem`, and leaves `setConstantValues`, `reset`, `constantValue` and `hasConstantValues` unchanged; the check passed on that build. The process change (9e5f065) touched the covered files only with code that runs inside a `step` of a process operation (`MProcessStep.active`, the process maps of `MSystem`, the `step` command of `Shell`, the refusal of a direct call of a process operation). This check's models declare no process. The check passed on that build, so the sync commit moved there. The procedure change (9ba7da7) adds procedure calls to `MSystem` (the stack of calls of a process step, `inProcessStep`, `isCallOpen`) and to `MObjectOperationCallStatement` (the procedure refusals and the `resume` of a held call). Each new path runs only when `inProcessStep()` holds, which needs a process operation at the bottom of the call stack. This check's models declare no process. The check passed on that build, so the sync commit moved there. The refinement change (1b0926f) adds `refinement()` and `setRefinement` to `MModel`, and to `MSystem` a check that runs only in a `step` of a model that declares `refines atomic`. It leaves the constants, the assumptions, `setConstantValues` and `reset` unchanged. The check passed on that build. The choice change (c994c39 to 0a8965c) adds the choice numbers and `choose` to `MSystem`, and leaves `setConstantValues`, `reset`, `constantValue` and `hasConstantValues` unchanged. The check passed on that build. The `oclIsEnabled()` change (6a05336) touches `MSystem.java`. It adds `MSystem.isEnabled` and `tryStep`, which run a process step on a copy of the state, and it throws the failure of a false await in a step through `MSystem.disabled`, which keeps the message. Neither changes what this check drives, and the check passed on its jar. The failing-step change (b636868) deletes `MSystem.disabled` and makes `tryStep` count a failing trial step as disabled. It touches no step of this check's model: a false await still throws the same message from `MAwaitStatement.execute`, and the check passed on its jar.

To see whether the covered code changed since then, run this command.

```sh
git diff 9ba7da7d3a7296d7b9ca52dfeefdf0211840a51c -- use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java use-core/src/main/java/org/tzi/use/uml/ocl/expr/ExpConstant.java use-core/src/main/java/org/tzi/use/uml/mm/MModel.java use-gui/src/main/java/org/tzi/use/main/shell/Shell.java
```

When it shows a change, read the change and confirm that the conditions above still describe it. Then run the check and see it pass. Move the sync commit forward only after both steps. If the change gives the command another meaning, such as values given one at a time or kept across `reset`, rewrite the conditions and the command sequence before you run the check again.
