---
name: verify-label-transparency
description: Check that the SOIL statement `label L: stmt` changes nothing in USE, by running generated models with and without labels through the real shell and comparing the output. Use after any change to SoilBase.gpart, ASTLabelledStatement, MLabelledStatement, SymbolTable.addLabel, or to how SOIL statements compile or run.
---

# Verify label transparency

## The property

A label changes nothing in USE. An operation with labels ends in the same system state, with the same result value and the same error or success, as the same operation with the labels removed.

The harm if it breaks: the TLA+ translator splits operations at labels and assumes USE runs them unchanged. A label that changes behaviour makes USE and the translation disagree without any error.

No verifier runs on the USE Java code, so the check tests the real jar with generated inputs. It does not use a hand model of the code.

## Run it

1. Build the jar from the repository root.

	```sh
	./mvnw -q -B -o -pl use-core,use-gui -am package -DskipTests
	```

	If the offline build fails, run it again without `-o`. The jar is `use-gui/target/use-gui.jar`. Without the jar or a USE home, the check prints a `missing input:` line and exits 2.

2. Get a USE 7.5.0 home, which supplies `etc/`. If you do not have one, download the release and check it.

	```sh
	curl -fsSL -o use-7.5.0-use-bin.zip https://github.com/useocl/use/releases/download/v7.5.0/use-7.5.0-use-bin.zip
	echo "9b5a49d1d2345e65d1da8518008887e8bc12df388b6eef08228c5a1052618d10  use-7.5.0-use-bin.zip" | sha256sum --check
	unzip -q use-7.5.0-use-bin.zip -d use-home
	```

	The home is the `use-7.5.0` folder inside `use-home`. The same release and checksum are in `ci/lead-gate.sh`.

3. Run the check from the repository root.

	```sh
	python3 -I .claude/skills/verify-label-transparency/label_transparency.py check --use-home <home>
	```

	You can set `USE_HOME` instead of `--use-home`. Use `--seeds N` and `--first S` to choose the seeds, and `--jar J` to test another build. The default of 150 seeds takes about 90 seconds on 4 cores.

The check prints one of three results.

- `PASS 150 seeds from 1, 2341 labels, 647 of 894 calls returned a value, ...`: every seed gave the same output with and without labels. The counts show how much ran. About a quarter of the calls fail on a generated pre- or postcondition, and those failures must match too.
- `FAIL seed S (n labels); files in DIR`, then a unified diff of the plain output against the labelled output. `DIR` keeps `plain/model.use`, `labelled/model.use`, and a copy of `scenario.cmd` in each folder.
- `GENERATOR ERROR seed S`: the model without labels did not run. The generator is wrong, not USE.

To look at one seed without running USE, write its files.

```sh
python3 -I .claude/skills/verify-label-transparency/label_transparency.py generate 7 /tmp/seed7
```

## What is generated

For each seed, `generate()` in `label_transparency.py` writes these files.

- A model with a class `D` that has the attribute `v`, and a class `C` that has the attributes `a`, `b`, and `flag` and two to four operations `opN(x : Integer) : Integer`. Each body declares locals, creates a `D`, and then mixes assignments to attributes and locals, `result :=`, `d := new D`, `d.v :=`, nested `if` with and without `else`, `while` loops bounded by a counter that the body never writes, and calls `self.opM(...)` to earlier operations. Each operation has a precondition on `x` and a postcondition that sometimes fails.
- A copy of the model with `label Ln:` put before randomly chosen statements, including statements inside `if` and `while` bodies and the `while` statements themselves. Labels are unique per operation, never nested, and always followed by a statement.
- A scenario that creates `c1` and `c2`, sets their attributes, and calls operations. After each call it sends `c`, prints the result variable, and prints the state of every object. USE pauses the shell when a pre- or postcondition fails, and `c` unwinds that pause. When the shell is not paused, `c` prints `Unknown command` in both runs.

The runner compares all shell output. It replaces each `:line:col` position with `:LINE:COL` first, because a label moves the columns of the tokens after it.

## Read a failure

A FAIL is a real bug when the plain model runs as you expect and only the labelled run differs in state, result, or error. Rerun that one seed with `--first S --seeds 1` to confirm it. Then open `DIR/labelled/model.use` and find the label nearest to the first differing call.

These causes are problems in the check, not in USE.

- The labelled model fails to load with a message about a label. Look for a duplicate name, a nested label, or a label before `end`. The generator must not produce these, so fix `generate()`.
- The diff shows only a position or a file name. Widen the normalization in `run_use()`.

Do not weaken the comparison to make a real difference pass. Report the seed, the two model files, and the diff.

## Shown to fail

On a scratch copy of the code at the sync commit, these breaks of `MLabelledStatement.execute` were each caught on seed 1 or 2.

- The inner statement runs twice. A labelled `d := new D` made `D3` and `D4` where the plain run made `D1` and `D2`.
- The inner statement is skipped, so `execute` returns `null` at once. An argument stayed undefined, so the labelled run failed a precondition that the plain run passed.

## Not covered

- Labels in the shell (`!label L: ...`), in `info model` output, and in the compile errors for bad labels. `LabelledStatementTest` covers those.
- Statements that the generator never writes: `for`, `insert`, `delete`, `destroy`, link objects, collections, strings, and calls to other objects.
- Integers stay small and loops run at most three times, so a seed never runs long or overflows.
- Only the shell output is compared. State that the scenario does not print, such as local variables after a call, is not compared.

## Coverage record

| File | Covered part |
|---|---|
| `use-core/src/main/resources/grammars/base/SoilBase.gpart` | rules `stat` (the `labelledStat` choice), `keyLabel`, `labelledStat` |
| `use-core/src/main/java/org/tzi/use/parser/soil/ast/ASTLabelledStatement.java` | `generateStatement` |
| `use-core/src/main/java/org/tzi/use/uml/sys/soil/MLabelledStatement.java` | `execute` |
| `use-core/src/main/java/org/tzi/use/util/soil/SymbolTable.java` | `addLabel` |

Sync commit: `0a8965cbe1d20771cc36256ab15758cf1c0f16ed`. No covered part changed after it. The await change (9a393d2) adds the await rules to `SoilBase.gpart` and await bookkeeping to `SymbolTable`, and leaves `execute`, `addLabel` and the label rules unchanged; the check passed on that build. The process change (9e5f065) touched the covered files only with code that runs inside a `step` of a process operation (`MProcessStep.active`, the process maps of `MSystem`, the `step` command of `Shell`, the refusal of a direct call of a process operation). This check's models declare no process. The check passed on that build, so the sync commit moved there. The choice change (c994c39 to 0a8965c) adds the `either` and `with` rules to `SoilBase.gpart`. Each rule applies only when `either` is followed by a statement and `|`, or `with` by an identifier and `in`, and the label rules are unchanged. This check's models use neither. The check passed on that build.

To see whether the covered code changed since then, run this command.

```sh
git diff 0a8965cbe1d20771cc36256ab15758cf1c0f16ed -- use-core/src/main/resources/grammars/base/SoilBase.gpart use-core/src/main/java/org/tzi/use/parser/soil/ast/ASTLabelledStatement.java use-core/src/main/java/org/tzi/use/uml/sys/soil/MLabelledStatement.java use-core/src/main/java/org/tzi/use/util/soil/SymbolTable.java
```

When it shows a change, read the change and confirm that the generator and the comparison still describe it. Then run the check and see it pass. Move the sync commit forward only after both steps. If the change is meant to give labels a meaning in USE, the property no longer holds. Rewrite this skill before you run it again.
