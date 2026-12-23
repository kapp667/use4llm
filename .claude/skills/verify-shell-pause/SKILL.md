---
name: verify-shell-pause
description: Check that the pause after a refused operation call takes each input line exactly once, from the input that gave the call, and changes no state, by running a refused or accepted call at every place of a small scope of command files through the real USE jar and comparing the transcript with a Python model of the stack of inputs. Use after any change to Shell.readline, Shell.run, Shell.ppcShell, Shell.processLineSafely, the field Shell.fReadline, ReadlineStack, the `open` command or multi-line blocks.
---

# Verify the pause after a refused call

## The property

When a precondition or a postcondition refuses a call, the shell pauses inside the call. Then these hold.

1. The pause reads on from the input that gave the last line of the call, wherever the call stands: in the script of the command line, in a file that `open` runs, or after a file that has just ended.
2. Each line of each input is read exactly once, by the pause or by the shell.
3. The pause ends at `c`, or where its input ends. The outer input then goes on with its next line.
4. No line changes the state while the evaluation is paused.
5. A command of the pause that ends in an internal error is reported, and the pause goes on.

The harm if it breaks: USE says that the evaluation is paused and then runs the next lines as normal commands, so a `!` statement changes a state that the user believes is protected (#302, and #353 after an internal error). The script then reports values of another run, with no error.

No verifier runs on the USE Java code, so the check tests the real jar with generated command files.

## Run it

1. Build the jar from the repository root.

	```sh
	bazel build //use-assembly:use_home
	```

	The jar is `bazel-bin/use-assembly/use_home/lib/use-gui.jar`.

2. Set `USE_HOME` to a USE 7.5.0 release (the folder with `etc/use.properties`). `ci/journeys/use-home.sh` downloads and checks one when `USE_HOME` is unset. Source it, or pass `--use-home`.

3. Run the check.

	```sh
	python3 -I .claude/skills/verify-shell-pause/shell_pause_check.py check
	```

	Use `--jar J` to test another build, `--jobs N` to set the number of JVMs (the default is 3 or the number of cores) and `--keep DIR` to keep one folder per JVM with its scripts and transcript. It takes about 10 seconds on 4 cores.

It prints one of these results and exits with the matching code.

- `PASS 2268 scripts (...) in 5s`. Exit 0.
- `FAIL N findings ...`, then one line per case that names the case, the first line that differs and the line that the model expects. Exit 1.
- `missing input: <jar>` or `set USE_HOME or pass --use-home`. Exit 2.
- `USE did not run the script`. Exit 2. The environment is wrong, not the pause.

## What is checked

The model has one class `C` with `x : Integer init: 0` and three operations that would add 1 to `x`. `op()` has a false precondition, `po()` has a false postcondition and `ok()` is accepted. The query `rec` recurses without end, so it ends in an internal error.

A case is one call in a command file, with these choices.

| Dimension | Values |
|---|---|
| Depth of the file of the call below the script of the case | 0, 1 or 2 `open` commands |
| Before the call, in the same file | nothing, a query, `open` of a file that then ends, two nested files that end together, `open -q` |
| Form of the call | a line, a `\` block, or a block that starts in a file opened here and ends with `.` in this file |
| Call | `op()`, `po()`, `ok()` |
| After the call | at most 2 lines of `? self.x`, `? self.rec(0)`, `!c1.x := 9`, `c` |

The split block takes only the first two values of "before". That gives 3 depths, 12 pairs of form and "before", 3 calls and 21 sequences of following lines, so 2268 cases. Each outer file and the driver end with `? c1.x`, which shows that the outer input goes on and what state the case left.

The Python model keeps a stack of inputs, reads each line from the top one and lets the pause read on from the input of the last line. It predicts the whole transcript: every echoed line with the name of its file, every answer and every message. `? self.x` tells the two readers apart, because `self` is defined only inside the call. The check compares the two transcripts line by line. It cuts the report of an internal error to one line, so it does not compare the text of the error or the stack trace.

## Read a failure

Rerun with `--keep DIR`. A finding names a batch and a file, such as `batch0 k156.cmd`. `DIR/batch0` holds the model, the files and `transcript.txt`. Run `main.cmd` by hand with `java -jar <jar> -H=<USE_HOME> -nogui -nr model.use main.cmd`, or keep only the block of that case in `main.cmd`.

- A line of the file of the call is echoed, but the refusal ends before it, and `? self.x` answers "Undefined variable": the pause read from another input, or ended at once (#302).
- `-> 9 : Integer` after a case with `!c1.x := 9` in the pause: the pause let a statement run.
- The pause stops after `? self.rec(0)`: the internal error left the pause (#353). Suspect `Shell.ppcShell`, which runs each command through `processLineSafely`.
- A line of an outer file is missing: the pause read past the end of its input, so it took the outer file's command.
- A line appears twice or not at all elsewhere: `Shell.readline` pops a finished input at the wrong time.

A change to the text of the pause or of a refusal also fails the check. Change the constants in the script only after you confirm that the new text is intended.

## Shown to fail

`make-broken-jar.sh` builds a copy of the jar whose `Shell` chooses the input once, before it reads a command, as it did before the fix of #302. It compiles the one patched class in a scratch folder and leaves the checkout unchanged.

```sh
.claude/skills/verify-shell-pause/make-broken-jar.sh bazel-bin/use-assembly/use_home/lib/use-gui.jar <out>/use-gui.jar
python3 -I .claude/skills/verify-shell-pause/shell_pause_check.py check --jar <out>/use-gui.jar
```

The broken jar gives `FAIL 1008 findings over 2268 scripts`, exit 1. The unbroken jar prints PASS and exits 0. The journey `pause-after-open` of `verify-use` also fails on the broken jar: `? c1.x` answers 9. A jar built without the fix of #353 gives `FAIL 504 findings over 2268 scripts`.

## Not covered

- Lines from standard input, the console under the files. `ShellIT` drives the console cases of #302.
- A block that the end of all input leaves open, and runs with `-q`. `ShellIT` covers both.
- The protocol file that `USEWriter` saves.
- A refusal from `!openter` or `!opexit`, `undo` and `redo`, `.soil` files and the pause of the GUI.
- Lines in the pause other than `? self.x`, `? self.rec(0)`, one assignment and `c`, and calls nested inside another operation.

## Coverage record

| File | Covered part |
|---|---|
| `use-gui/src/main/java/org/tzi/use/main/shell/Shell.java` | `run`, `readline`, `ppcShell`, `cmdOpen` and `cmdRead`: which input each line is read from. `processLineSafely`: an internal error at the pause |
| `use-gui/src/main/java/org/tzi/use/main/shell/ReadlineStack.java` | The stack of inputs |

Sync commit: `0500c553`. The check passed on the jar built from it.

To see whether the covered code changed since then, run this command.

```sh
git diff 0500c553 -- use-gui/src/main/java/org/tzi/use/main/shell/Shell.java use-gui/src/main/java/org/tzi/use/main/shell/ReadlineStack.java
```

When it shows a change, read the change and confirm that the property above still describes it. Then run the check and see it pass. Move the sync commit forward only after both steps. `Shell.java` also changes for reasons unrelated to the pause. When a diff leaves `run`, `readline`, `ppcShell`, `processLineSafely`, `cmdOpen` and `cmdRead` alone, rerun the check and move the sync commit.
