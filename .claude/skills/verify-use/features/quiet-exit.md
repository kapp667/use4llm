# Exit status of a quiet run

With `-q`, USE prints nothing for a clean run and exits with one status. The status is 2 when an error with no status was reported, else the largest status that a command reported, else 1 when the final check failed, else 0. The final check runs at the end of the script and at an explicit `exit`, `q` or `quit`. A `-q` run prints no transcript, so the exit status of a journey is its evidence.

## Sub-features

- `quiet-exit` ends a clean script with an explicit `exit` and exits 0. Before the fix of #232 it exited 1, because the final check had not run.
- `quiet-exit-only` runs a script that holds only `exit` on a model that loads and exits 0 (#224, item 1).
- `quiet-check-failed` leaves a state that violates an invariant, then `exit`, and exits 1.
- `quiet-error` reports an unknown shell command, then `exit`, and exits 2.

## How to get to it (user POV)

- Run `java -jar bazel-bin/use-assembly/use_home/lib/use-gui.jar -H=$USE_HOME -nogui -nr -q model.use commands.cmd` and read `$?`.
- A CI job reads the status of the TLA+ plugin's outcomes this way. The `verify-tla-plugin` journeys drive the plugin's own statuses (4, 5 and 10 to 14).

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`.
- Each journey has a `flags` file with `-q`, the model of the `check` journey and, when the expected status is not 0, an `exit-status` file.

- **Clean exit.** `drive.sh .claude/skills/verify-use/journeys/quiet-exit <evidence>/quiet-exit` prints `PASS`. The transcript is empty and the status is 0.
- **Only exit.** `drive.sh .claude/skills/verify-use/journeys/quiet-exit-only <evidence>/quiet-exit-only` prints `PASS` with status 0.
- **Failed check.** `quiet-check-failed` sets `balance` to -1 and exits with status 1.
- **Error.** `quiet-error` types `nosuchcommand` and exits with status 2.
- **Proof.** On the jar of the parent of the fix of #232, `quiet-exit` and `quiet-exit-only` fail with `exit status 1, expected 0`.

## Gotchas

- A quiet run prints no transcript. An empty `expected.txt` is correct, and the exit status is the only evidence. Never judge a `-q` journey by its transcript.
- `flags` holds the extra options on one line, split on spaces. `drive.sh` puts them before `model.use`.
- Statuses from 3 to 125 come from commands that call `Log.error(message, status)`. USE has no such command of its own, so the formal check `verify-exit-status` builds a helper plugin for them.
