# Load a model and check invariants

A user starts USE with a `.use` model. USE compiles it or prints each error and stops. With a model loaded, `check` evaluates every invariant in the current state and reports each one as `OK` or `FAILED`, with a count of failures.

## Sub-features

- `load-ok` loads a valid model and prints the version banner only.
- `load-error` prints the file, line and column of an error and exits with status `1`.
- `check-ok` reports every invariant `OK` and `0 failures`.
- `check-failed` reports a violated invariant as `FAILED` and counts it.

## How to get to it (user POV)

- Run `java -jar use-gui/target/use-gui.jar -H=$USE_HOME -nogui -nr model.use commands.cmd`.
- Type `check` at the shell.
- Type `info model` to read back the loaded model.

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`.
- No journey exists yet. Write one, for example `journeys/check`, with a model that has `context Account inv nonNegative: self.balance >= 0`.

- **Invariant holds.** Set `!a.balance := 10` and run `check`. The transcript shows ``checking invariant (1) `Account::nonNegative': OK.`` and `checked 1 invariant in <t>, 0 failures.`
- **Invariant fails.** Set `!a.balance := -1` and run `check`. The transcript shows `FAILED.`, then `-> false : Boolean`, then `1 failure.`
- **Load error.** Write a model with an error and set `exit-status` to `1`. The transcript shows the error with `model.use:<line>:<column>:` and no shell prompt.
- **Proof.** `drive.sh` prints `PASS` for the journey.

## Gotchas

- `check` prints timings such as `in 0ms` and `in 0.010s`. `drive.sh` replaces them with `in <t>`. A new timing format needs a new rule in `drive.sh`.
- `check` passes on an empty state. A journey must create the objects that the invariant constrains.
- A model that does not load ends the run before the command file is read.
