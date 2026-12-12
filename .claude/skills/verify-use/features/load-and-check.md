# Load a model and check invariants

A user starts USE with a `.use` model. USE compiles it or prints each error and stops. With a model loaded, `check` evaluates every invariant in the current state and reports each one as `OK` or `FAILED`, with a count of failures.

## Sub-features

- `load-ok` loads a valid model and prints the version banner only. The shell then echoes each command after its prompt `commands.cmd> `.
- `load-error` prints the file, line and column of an error and exits with status `1`.
- `check-ok` reports every invariant `OK` and `0 failures`.
- `check-failed` reports a violated invariant as `FAILED` and counts it.

## How to get to it (user POV)

- Run `java -jar bazel-bin/use-assembly/use_home/lib/use-gui.jar -H=$USE_HOME -nogui -nr model.use commands.cmd`.
- Type `check` at the shell.
- Type `info model` to read back the loaded model.

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`.
- The `check` journey has a model with `context Account inv nonNegative: self.balance >= 0`. The `load-error` journey has a model without its closing `end`.

- **Every check prints a frame.** Run `drive.sh .claude/skills/verify-use/journeys/check <evidence>/check`. Each `check` prints `checking structure...`, `checked structure in <t>.` and `checking invariants...` before the invariant lines.
- **Empty state.** The first `check` runs before any object exists. It shows the invariant `OK` and `0 failures`.
- **Invariant holds.** After `!a.balance := 10`, `check` shows ``checking invariant (1) `Account::nonNegative': OK.`` and `checked 1 invariant in <t>, 0 failures.`
- **Invariant fails.** After `!a.balance := -1`, `check` shows ``checking invariant (1) `Account::nonNegative': FAILED.``, then `  -> false : Boolean`, then `checked 1 invariant in <t>, 1 failure.` `?a.balance` still gives `-> -1 : Integer`, because `check` changes nothing.
- **Load error.** Run `drive.sh .claude/skills/verify-use/journeys/load-error <evidence>/load-error`. The transcript is the banner and `model.use:line 6:0 mismatched input '<EOF>' expecting 'end'`. USE exits with status `1` and never reads the command file.
- **Proof.** `drive.sh` prints `PASS` for both journeys.

## Gotchas

- `check` prints timings such as `in 0.010s` for the invariants and `in 1,234ms.` for the structure. The structure time uses `%,d`, so the separator depends on the locale. `drive.sh` replaces them with `in <t>`. A new timing format needs a new rule in `drive.sh`.
- The summary can end with `, N structure violations.` With more than one evaluation thread, the frame reads `checking invariants (using N concurrent threads)...`. No journey drives these.
- `check` has the options `-v`, `-d` and `-a`, and prints `N/A` for an invariant it cannot evaluate. This feature does not cover them.
- A parse error prints `model.use:line L:C <message>`. Errors from the model compiler use `model.use:L:C: `, as the `label-duplicate` and `assert-nonbool` journeys show.
- `check` passes on an empty state. A journey must create the objects that the invariant constrains.
- A model that does not load ends the run before the command file is read.
