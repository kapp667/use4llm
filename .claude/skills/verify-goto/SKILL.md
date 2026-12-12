---
name: verify-goto
description: Check that an operation body written with labels and `goto` ends in the same state as the same control flow written with `while` and `if`, by running every body of a small grammar through the real USE jar in one batch and comparing with a Python interpreter. Use after any change to ASTGotoStatement, MGotoStatement, a `resume` method of the SOIL statements, SymbolTable labels, or the goto rules of SoilBase.gpart.
---

# Verify goto

## The property

`goto L` in an operation body moves control to `label L: stmt` of the same body. For every body in scope, three conditions make the promise precise.

1. Value. The final `n` after the body with labels and gotos equals the `n` that a Python interpreter computes from the same control flow.
2. Twin. The same control flow written as a state machine of `while` and `if` ends with the same `n`. The two forms are separate operations of one class.
3. No error. The calls print nothing and the query prints one `-> v : Integer` line.

The harm if it breaks: a jump lands after its label, or not at all, and USE reports a final state that no execution of the body reaches. The TLA+ translator maps each label to a `pc` value and relies on this meaning.

No verifier runs on the USE Java code, so the check tests the real jar with generated inputs. The Python side only interprets the generated bodies.

## Run it

1. Build the jar from the repository root.

	```sh
	./mvnw -q -B -o -pl use-core,use-gui -am package -DskipTests
	```

	If the offline build fails, run it again without `-o`. The jar is `use-gui/target/use-gui.jar`.

2. Set `USE_HOME` to a USE 7.5.0 release (the folder with `etc/use.properties`). `ci/journeys/use-home.sh` downloads and checks one when `USE_HOME` is unset. Source it, or pass `--use-home`.

3. Run the check.

	```sh
	python3 -I .claude/skills/verify-goto/goto_check.py check
	```

	Use `--jar J` to test another build, and `--keep DIR` to keep `model.use`, `cmds.cmd` and `transcript.txt`. It takes about 5 seconds plus the JVM start.

It prints one of three results and exits with the matching code.

- `PASS 7352 cases (2487 bodies ...; 211 runaway cases left out) in one USE run of 29410 commands`. Exit 0.
- `FAIL N findings ...`, then one line per finding that names the condition (`value`, `twin`, `error`) and the body. Exit 1. It also prints `FAIL USE did not finish in 120s` when a body runs without end. A goto that resumes at the wrong place can loop for ever, and the check treats that as a failure.
- `missing input: <jar>` or `set USE_HOME or pass --use-home`. Exit 2. Build the jar, or point `--use-home` at a USE 7.5.0 release.
- `USE did not start` or `cannot read the transcript`. Exit 2. The environment is wrong, not USE.

## What is checked

A body is 2 or 3 labelled assignments `label Li: self.n := self.n + d_i`. Each assignment is optionally followed by `if self.n < k then goto Lj end`, with k in 0..3 and j any label of the body, so a jump goes forward, backward or to its own label. The body starts with `self.n := s`, and s is 0, 1 or 2.

- 324 bodies of 2 statements with d_i in {0,1}. A case that the interpreter cannot finish in 40 assignments is a runaway. The check leaves it out of the USE run, because USE would not end either (211 cases).
- 2197 bodies of 3 statements with d_i = 1. Every one ends, because n grows at each step.

That gives 7352 cases. Every body is written twice, as `gN` with labels and as `wN` with a local `pc` and a `while` over `if pc = i then ... end`. One USE run reads one command file with `!c.gN(s)`, `?c.n`, `!c.wN(s)`, `?c.n` for each case. The check pairs each command with its echo in the transcript, so a missing or extra line is an exit 2, not a pass.

## Read a failure

Rerun with `--keep DIR`, then find `gN` in `DIR/model.use` and the case in `DIR/transcript.txt`.

- `value`: the goto body ends with another `n` than the interpreter. Suspect `resume` or `runBody`.
- `twin`: the goto body and the while body disagree. Decide from the interpreter which one is wrong.
- `error`: a call printed something, or the query printed no integer.

Do not weaken a condition to make a finding pass. Report the case and the transcript.

## Shown to fail

On copies of the checkout with a changed production file, built in a scratch directory and never committed, the check failed on each break.

- A backward goto resumes after its label: `MLabelledStatement.resume` returns `true` without running the labelled statement. FAIL: USE did not finish in 120s, because a backward loop never reaches its end. Exit 1.
- A goto ignores its jump: `MGotoStatement.execute` returns `null` instead of throwing `Jump`. FAIL, 2698 findings over 7352 cases, first `body g86 start 0 ends with n = 1, the interpreter says 2`, exit 1.

The unbroken jar prints PASS and exits 0.

## Not covered

- Bodies that mix `goto` with `for`, nested `declare` blocks, operation calls, `result` or pre- and postconditions. The `goto` journey of `verify-use` drives `while`, `if`, `result`, a postcondition with `@pre`, and a skipped local.
- Labels inside a `while` body or an `if` branch. The bodies here keep all labels at the top level. The `goto` journey drives a jump into each.
- The compile errors for an unknown label, a label of another operation, a jump into a `for` or a block with declarations, and a `goto` outside a body. The `goto-unknown`, `goto-otherop` and `goto-intofor` journeys and the `goto` journey drive them.
- `info model` printing of a `goto`.
- Bodies longer than 3 statements and values of n beyond 0..2 at the start.

## Coverage record

| File | Covered part |
|---|---|
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MGotoStatement.java` | `execute` and `runBody`: the jump and the restart from a label |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MLabelledStatement.java` | `resume`: execution starts at the labelled statement |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MSequenceStatement.java` | `resume`: the statements after the label run |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MWhileStatement.java` | `resume`: the loop re-tests its condition |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MConditionalExecutionStatement.java` | `resume`: a jump into a branch |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MBlockStatement.java` | `resume`: a jump into a block |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MStatement.java` | the default `resume` |

Sync commit: `9e5f065abbd2cfe4c3eff4c9f445c52fcd8f1b77`. No covered part changed after it. The await change (9a393d2) adds an overload of `MGotoStatement.runBody` that starts from a label, and the old `runBody` now calls it with no label; the check passed on that build. The process change (9e5f065) touched the covered files only with code that runs inside a `step` of a process operation (`MProcessStep.active`, the process maps of `MSystem`, the `step` command of `Shell`, the refusal of a direct call of a process operation). This check's models declare no process. The check passed on that build, so the sync commit moved there.

To see whether the covered code changed since then, run this command.

```sh
git diff 9e5f065abbd2cfe4c3eff4c9f445c52fcd8f1b77 -- use-core/src/main/java/org/tzi/use/uml/sys/soil/MGotoStatement.java use-core/src/main/java/org/tzi/use/uml/sys/soil/MLabelledStatement.java use-core/src/main/java/org/tzi/use/uml/sys/soil/MSequenceStatement.java use-core/src/main/java/org/tzi/use/uml/sys/soil/MWhileStatement.java use-core/src/main/java/org/tzi/use/uml/sys/soil/MConditionalExecutionStatement.java use-core/src/main/java/org/tzi/use/uml/sys/soil/MBlockStatement.java use-core/src/main/java/org/tzi/use/uml/sys/soil/MStatement.java
```

When it shows a change, read the change and confirm that the conditions above still describe it. Then run the check and see it pass. Move the sync commit forward only after both steps. If a change gives `goto` another meaning, such as a jump to a label of another body, rewrite the conditions and the grammar before you run the check again.
