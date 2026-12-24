# Pause after a refused call

When a precondition or a postcondition refuses an operation call, the shell pauses the evaluation. The user inspects the state inside the call and types `c` to unwind it. Until then USE takes only `?`, `:`, `help` and `info`. The pause reads from the input that gave the call, also when the call is the first one after an `open`.

## Sub-features

- `pause-first` pauses the first call after an `open`. Before the fix of #302 the pause ended at once and the next lines ran as shell commands.
- `pause-protects` refuses a state change inside the pause.
- `pause-end-of-file` ends the pause where the file of the call ends, and the outer file goes on with its next command.

## How to get to it (user POV)

- Type a refused call at the prompt, or put it in a command file that `open` or the command line runs.
- A failed `pre` pauses before the body. A failed `post` pauses after it, and the state is undone when the pause ends.

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`.
- The journey holds `setup.cmd`, `call.cmd` and `commands.cmd`. `drive.sh` copies every `.cmd` file of a journey.

- **First call after open.** `drive.sh .claude/skills/verify-use/journeys/pause-after-open <evidence>/pause-after-open` prints `PASS`. `? self.x` answers `-> 0 : Integer` inside `op()`.
- **State protected.** `!c1.x := 9` prints the help of the pause, and `? c1.x` answers 0 after `c`.
- **End of file.** `call.cmd` ends on the refused `po()`. The pause ends there, and the next line of `commands.cmd` answers 0.

The formal check is `verify-shell-pause`.

## Gotchas

- A line that a file gives is echoed with the file name as its prompt. A line that standard input gives is not echoed, so put every command of a journey in a file.
- #302 needs a call that is the first line read after an opened file ends. A journey with a command between the `open` and the call passes on the old jar too.
- A command of the pause that ends in an internal error does not end the pause (#353). Its report holds a stack trace, so no journey drives it. `verify-shell-pause` does.
