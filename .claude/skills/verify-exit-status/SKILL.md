---
name: verify-exit-status
description: Check that the exit status of a `use -q` run follows USE's rule, for every script of at most three events (a state that passes or fails the final check, an error with no status, a statused error, `exit`, `q`, `quit`), by running each script through the real USE jar and comparing its status with a Python model of the rule. Use after any change to Log.error(String, int), Log.quietExitStatus, Shell.cmdExit, the exit branch of Shell.processLine or the final check of a quiet run.
---

# Verify the exit status of a quiet run

## The property

A `use -q` run exits with one status that a CI job can read. The rule has four steps, in this order.

1. 2 when an error with no status was reported, such as a USE error or an unknown shell command.
2. Else the largest status that a command reported with `Log.error(message, status)`. The TLA+ plugin reports 4, 5 and 10 to 14.
3. Else 1 when the final check failed.
4. Else 0.

The final check runs where the script leaves the shell: at its first `exit`, `q` or `quit`, or at its end. Events after the first of those three never run. A run without `-q` keeps exit 0, and this check does not cover it.

The harm if it breaks: a CI job reads a pass for a run that reported a violation, or reads a violation as an ordinary USE error, or a clean run that ends with an explicit `exit` fails (#232). The exit status is then wrong in silence.

No verifier runs on the USE Java code, so the check tests the real jar with generated scripts. The Python side only applies the rule.

## Run it

1. Build the jar from the repository root.

	```sh
	bazel build //use-assembly:use_home
	```

	The jar is `bazel-bin/use-assembly/use_home/lib/use-gui.jar`.

2. Set `USE_HOME` to a USE 7.5.0 release (the folder with `etc/use.properties`). `ci/journeys/use-home.sh` downloads and checks one when `USE_HOME` is unset. Source it, or pass `--use-home`.

3. Run the check. It needs `javac` and `jar` on `PATH`.

	```sh
	python3 -I .claude/skills/verify-exit-status/exit_status_check.py check
	```

	Use `--jar J` to test another build, `--jobs N` to set the number of parallel runs (the default is 8 or the number of cores), and `--keep DIR` to keep the helper plugin, its home and one folder per script. It starts one JVM per script and takes about 2 minutes on 4 cores.

It prints one of these results and exits with the matching code.

- `PASS 585 scripts (at most 3 events of good, bad, err, rep4, rep12, exit, q, quit, statuses 4, 12, each run under -q) in 129s`. Exit 0.
- `FAIL N findings ...`, then one line per script that names the events, the status USE gave and the status the rule gives. Exit 1.
- `missing input: <jar>` or `set USE_HOME or pass --use-home`. Exit 2.
- `cannot build the helper plugin` or `USE did not start on <script>`. Exit 2. The environment is wrong, not USE.

## What is checked

The check writes a model with one class `C`, an attribute `x` and the invariant `Small: self.x < 3`. It builds a helper plugin with `javac`, in a USE home of its own, that adds the shell command `report S`. The command calls `Log.error("status S", S)`, as the `tla` command does. The release's own `etc` folder is linked in, and the release is never changed.

A script is a prelude (`!create c : C`, `!c.x := 0`) and at most three events from this set.

- `good` is `!c.x := 0`. The state passes the invariant.
- `bad` is `!c.x := 5`. The state fails the invariant, so the final check fails.
- `err` is an unknown shell command, an error with no status.
- `rep4` and `rep12` are `report 4` and `report 12`. A script that holds both in one order or the other tells the largest status from the last one.
- `exit`, `q` and `quit` leave the shell.

The scope is every sequence of 0 to 3 events: 585 scripts. Each runs in its own JVM under `-q`. The check compares the exit status with the rule. It does not read the transcript, which a quiet run leaves empty.

## Read a failure

Rerun with `--keep DIR`. The folder `DIR/runs/<n>` holds `model.use` and `cmds.cmd` of the script, and `DIR/home` is the home the run used. Run the script by hand with `java -jar <jar> -H=DIR/home -nogui -nr -q model.use cmds.cmd`.

- A status lower than the rule on a script with `rep4` and `rep12`: `Log.error(String, int)` keeps the last status, not the largest.
- 1 on a script that ends with `exit`, `q` or `quit` after a state that passes: the exit branch of `Shell.processLine` does not run the final check (#232).
- 0 or 1 on a script that holds `err`: `Log.error(String)` no longer sets the flag that `quietExitStatus` reads.
- A status that depends on the order of `bad` and `good`: the final check reads a state other than the last one.

Do not weaken the rule to make a finding pass. Report the script and its status.

## Shown to fail

`make-broken-jar.sh` builds a copy of the jar whose `Log` keeps the last status reported (`fLargestStatus = status`, where the source has `Math.max(fLargestStatus, status)`). It compiles the one patched class in a scratch folder and leaves the checkout unchanged.

```sh
.claude/skills/verify-exit-status/make-broken-jar.sh bazel-bin/use-assembly/use_home/lib/use-gui.jar <out>/use-gui.jar
python3 -I .claude/skills/verify-exit-status/exit_status_check.py check --jar <out>/use-gui.jar
```

On the head of U15, the broken jar gives `FAIL 13 findings over 585 scripts`, the first being `rep12 ; rep4 exited 4, the rule gives 12`, exit 1. The unbroken jar prints PASS and exits 0.

The journeys `quiet-exit` and `quiet-exit-only` of `verify-use` fail on the jar of the parent of the fix (exit 1, expected 0) and pass on the head. They show the #232 case on the real shell.

## Not covered

- Statuses other than 4 and 12. The rule treats every status from 3 to 125 alike. The outcome table of the TLA+ plugin is judged by `verify-tla-plugin-pipeline`.
- A model that does not load (exit 1), a failed `opexit`, a test suite that ends in error and the other exit cases of `ShellIT`. `//use-gui:it_ShellIT` drives them.
- Runs without `-q`, and `Log.error(String, int)` with a status outside 3 to 125, which throws. `LogTest` covers the second.
- Scripts of more than three events, and the command `check` typed by hand in the script.

## Coverage record

| File | Covered part |
|---|---|
| `use-core/src/main/java/org/tzi/use/util/Log.java` | `error(String, int)`, `quietExitStatus` and the flag of `error(String)`: the rule |
| `use-gui/src/main/java/org/tzi/use/main/shell/Shell.java` | `cmdExit` and the exit branch of `processLine`: the final check at `exit`, `q` and `quit` under `-q`, and the status that it passes to `System.exit` |

Sync commit: `0500c553`. The refused-query change (#329) makes `?` on a refused query count as an error, and `processLineSafely` report a value that cannot be evaluated in one line. The pause change (#353) is in `ppcShell`. `cmdExit` and the exit branch of `processLine` are unchanged. The check passed on their jar. The sync commit before it was `05450edc`. The pause change (#302) makes the loop of `Shell.run` end on an empty input stack with or without `-q`, and leaves the final check to `-q`. It does not change `cmdExit` or the exit branch of `processLine`. The check passed on its jar: PASS 585 scripts. The sync commit before it was `91ebaa76`. That commit only drops comments from the covered files, so the check was not rerun on it. The sync commit before it was `7b68a35d`. The check passed on the head of U15 at `7b68a35d`.

To see whether the covered code changed since then, run this command.

```sh
git diff 0500c553 -- use-core/src/main/java/org/tzi/use/util/Log.java use-gui/src/main/java/org/tzi/use/main/shell/Shell.java
```

When it shows a change, read the change and confirm that the rule above still describes it. Then run the check and see it pass. Move the sync commit forward only after both steps. `Shell.java` also changes for reasons unrelated to the exit status. When a diff leaves `cmdExit` and the exit branch alone, rerun the check and move the sync commit. If a change gives the exit status another meaning, rewrite the rule and the Python model before you run the check again.
