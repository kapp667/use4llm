---
name: verify-assert-transparency
description: Check the promise of the SOIL statement `assert cond [, 'msg']` in USE. A true assert changes nothing, and a false or undefined assert fails the call and leaves every object as it was. The check runs generated models through the real shell and compares the output. Use after any change to SoilBase.gpart, ASTAssertStatement, MAssertStatement, MStatementVisitor, or to how USE runs, fails or undoes a SOIL statement.
---

# Verify assert transparency

## The property

Two promises hold for every generated case in the scope below.

1. An assert whose condition is true does nothing. Put before any statement of an operation body, it leaves the shell output byte-identical to the model without it, after the positions in messages are normalized.
2. An assert whose condition is false or undefined stops the run with an error. Put before any statement that runs, it makes the call fail with ``Error: Assertion `<cond>' is false.`` or ``... is undefined.``, followed by the message on a line of its own when the assert has one. Every object has the state that it had before the failed shell command, and no operation stays on the stack.

The harm if it breaks: USE reports success for a run that violated a check, or a check changes a run that it should only observe. The TLA+ translator maps `assert` to TLC's `Assert(P, msg)` and assumes that USE agrees. A wrong answer here goes unseen, which is the failure this work exists to stop.

No verifier runs on the USE Java code, so the check tests the real jar with generated inputs. It does not use a hand model of the code.

## Run it

1. Build the jar from the repository root.

	```sh
	bazel build //use-assembly:use_home
	```

	If the build fails, check the target again. The jar is `bazel-bin/use-assembly/use_home/lib/use-gui.jar`. Without the jar or a USE home, the check prints a `missing input:` line and exits 2.

2. Get a USE 7.5.0 home, which supplies `etc/`. `verify-label-transparency` shows how to download and check the release. Set `USE_HOME` to its `use-7.5.0` folder or pass `--use-home`.

3. Run the check from the repository root.

	```sh
	python3 -I .claude/skills/verify-assert-transparency/assert_transparency.py check --use-home <home>
	```

	Use `--seeds N` and `--first S` to choose the seeds, and `--jar J` to test another build. The default of 100 seeds runs four models for each seed and takes about two minutes on 4 cores.

The check prints one of three results.

- `PASS 100 seeds from 1, 1068 true asserts, 292 false or undefined asserts, 786 calls, 577 calls failed on an assert (405 false, 172 undefined), 129s`. Every seed met both promises. The counts show how much ran. The check refuses to pass when no assert failed or no true assert was put in.
- `FAIL seed S; files in DIR`, then a unified diff or a list of broken state checks. `DIR` keeps `plain/`, `good/`, `bad/` and `probe/`, each with `model.use` and `scenario.cmd`.
- `GENERATOR ERROR seed S`: the plain or the probe model did not run. The generator is wrong, not USE.

To look at one seed without running USE, write its files.

```sh
python3 -I .claude/skills/verify-assert-transparency/assert_transparency.py generate 7 <dir>
```

## What is generated

`generate()` in `assert_transparency.py` takes its operations from the generator of `verify-label-transparency`. Each seed gives two to four operations `opN(x : Integer) : Integer` on a class `C`, with locals, `new D`, assignments, nested `if` and `while`, calls to earlier operations, and a pre- and a postcondition that sometimes fails. A scenario creates `c1` and `c2`, then calls operations six to ten times. Around each call it prints the state of `c1`, `c2` and every `D`. After each call it sends `c` and prints `info opstack`. Each seed gives four models of that one set of operations.

- `plain`: no assert.
- `good`: one to four places per operation get one or two asserts with a true condition and an optional message. The conditions hold also when an attribute or a local is undefined, for example `x = x` and `(t1.oclIsUndefined() or t1 - t1 = 0)`.
- `bad`: one assert per operation, before a random statement, also inside an `if` or a `while`. Its condition is false (`false`, `self.a <> self.a`, `x < x`, `x > x + 1`) or undefined (`uN.v > 0`, where `uN` is a local that the operation never assigns). It has a message in two of five cases, and one message holds a quote.
- `probe`: the `bad` model with `uN.v := 0` at the place of each bad assert. It fails with the existing error ``The value of expression `uN' is undefined.`` when the run reaches that place. It tells the check, without trusting the assert, which calls must fail.

The check then asks for four things.

- The `good` output equals the `plain` output.
- The `bad` output equals the `probe` output after each probe error is replaced by the assertion error of its operation. This also proves that an assert that is not reached changes nothing, and that the run after a failed call goes on from the undone state.
- For each call that fails on an assert, the state dump after the call equals the dump before it, `info opstack` prints `no active operations.`, and the call prints nothing but the assertion error and its message.
- The scenario shows that the run reaches asserts of both kinds.

The runner merges stdout and stderr in the order that USE writes them, and replaces each `:line:col` position with `:LINE:COL` first, because an assert moves the lines and columns of later tokens.

## Read a failure

A FAIL is a real bug when the plain model runs as you expect and only the model with asserts differs in the state, the value or the error. Rerun that one seed with `--first S --seeds 1` to confirm it. Then open `DIR/bad/model.use` and `DIR/probe/model.use`, and find the first differing call.

These causes are problems in the check, not in USE.

- A `good` condition that is not true in some state of the scenario. The diff then shows an assertion error in the `good` run. Fix `TRUE_CONDITIONS` so that the condition holds also for an undefined attribute or local.
- A `bad` condition whose kind differs from its label, for example `... is false.` where the check expects `undefined`. Fix `FALSE_CONDITIONS` or the undefined condition. Note that `u.v = 0` is false, not undefined, because `=` on an undefined value gives a Boolean.
- The diff shows only a position or a file name. Widen the normalization in `run_use()`.

Do not weaken a comparison to make a real difference pass. Report the seed, the model files and the diff.

## Shown to fail

On a scratch copy of the code at the sync commit, each break of `MAssertStatement.execute` was caught on seed 1.

- The guard of the early return is `if (true)`, so an assert never throws. The `bad` run printed no assertion error where the expected output had one, and kept the changes of the failed call.
- The guard is `if (false)`, so an assert throws also when its condition is true. The `good` run printed an assertion error where the `plain` run printed none.

## Not covered

- The shell form `!assert cond` and the compile errors for a non-Boolean condition or a message that is not a string literal. `verify-use` journeys and the unit tests of `assert` cover the first, and `assert.md` lists the others.
- `label L: assert cond`. The `assert-label` journey of `verify-use` drives it.
- Asserts inside `for` loops, in operations called from OCL queries, and in constructs the generator never writes: `insert`, `delete`, `destroy`, link objects, collections and strings.
- Only the shell output is compared. State that the scenario does not print, such as local variables after a call, is not compared. A failed assert pops the call, which `info opstack` shows.
- Integers stay small and loops run at most three times, so a seed never runs long or overflows.
- The exit status. USE exits `0` after a failed shell command, so a script cannot tell a failed assert from a passed one by the exit status.

## Coverage record

| File | Covered part |
|---|---|
| `use-core/src/main/resources/grammars/base/SoilBase.gpart` | rules `singleStat` (the `assertStat` choice), `keyAssert`, `assertStat` |
| `use-core/src/main/java/org/tzi/use/parser/soil/ast/ASTAssertStatement.java` | `generateStatement` |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MAssertStatement.java` | `execute` |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MStatementVisitor.java` | `visit(MAssertStatement)` |
| `use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java` | the private `execute` that undoes a statement on `EvaluationFailedException` or a `RuntimeException` |

Sync commit: `0500c553`. The refused-query change (#329, #330) makes `MSystem` refuse a query whose precondition does not hold, and a condition that cannot be evaluated, and lets `isEnabled` pass that refusal on. It leaves `execute` and the undo of a failed assert unchanged. This check's models call no query with a precondition. The check passed on its jar. The sync commit before it was `05450edc`. The failed-call change (#314) makes the private `execute` of `MSystem` undo a statement on any `RuntimeException` too, and take the calls that the failed statement opened off the call stack. A false or undefined assert still throws `EvaluationFailedException`, so the undo that this check drives is unchanged. The check passed on its jar. The sync commit before it was `f12cb898`. The change at that commit resets the failed mark of held process calls, which this check does not model; the check passed on it unchanged. The await change (9a393d2) adds the await rules to `SoilBase.gpart`, a default `visit(MAwaitStatement)` to `MStatementVisitor` and the blocked calls to `MSystem`, and leaves the assert rules, `visit(MAssertStatement)` and the covered parts of `MSystem` unchanged; the check passed on that build. The nested await change (566da9c) adds the written history to `MSystem` (`init`, `runBlockedCall`, `writeSoilStatements`) and resumes a blocked call through `MGotoStatement.runBody`. It leaves the private `execute` unchanged; the check passed on that build. The process change (9e5f065) touched the covered files only with code that runs inside a `step` of a process operation (`MProcessStep.active`, the process maps of `MSystem`, the `step` command of `Shell`, the refusal of a direct call of a process operation). This check's models declare no process. The check passed on that build, so the sync commit moved there. The procedure change (9ba7da7) adds procedure calls to `MSystem` (the stack of calls of a process step, `inProcessStep`, `isCallOpen`) and to `MObjectOperationCallStatement` (the procedure refusals and the `resume` of a held call). Each new path runs only when `inProcessStep()` holds, which needs a process operation at the bottom of the call stack. This check's models declare no process. The check passed on that build, so the sync commit moved there. The refinement change (1b0926f) adds to `MSystem` a check that runs only in a `step` of a model that declares `refines atomic` (`brokenRefinement`, `atomicRun`, `fAtomicRun`), and leaves the covered parts unchanged. The check passed on that build. The choice change (c994c39 to 0a8965c) adds the `either` and `with` rules to `SoilBase.gpart` and the choice numbers and `choose` to `MSystem`. It leaves the assert rules and the covered parts of `MSystem` unchanged. Each new path runs only in a process step that names its choices, and this check's models declare no process. The check passed on that build. The `oclIsEnabled()` change (6a05336) touches `MSystem.java`. It adds `MSystem.isEnabled` and `tryStep`, which run a process step on a copy of the state, and it throws the failure of a false await in a step through `MSystem.disabled`, which keeps the message. Neither changes what this check drives, and the check passed on its jar. The failing-step change (b636868) deletes `MSystem.disabled` and makes `tryStep` count a failing trial step as disabled. It touches no step of this check's model: a false await still throws the same message from `MAwaitStatement.execute`, and the check passed on its jar.

To see whether the covered code changed since then, run this command.

```sh
git diff 9ba7da7d3a7296d7b9ca52dfeefdf0211840a51c -- use-core/src/main/resources/grammars/base/SoilBase.gpart use-core/src/main/java/org/tzi/use/parser/soil/ast/ASTAssertStatement.java use-core/src/main/java/org/tzi/use/uml/sys/soil/MAssertStatement.java use-core/src/main/java/org/tzi/use/uml/sys/soil/MStatementVisitor.java use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java
```

When it shows a change, read the change and confirm that the generator and the comparison still describe it. Then run the check and see it pass. Move the sync commit forward only after both steps. If the change is meant to give `assert` another meaning, such as a failure that does not undo the command, the promise no longer holds. Rewrite this skill before you run it again.
