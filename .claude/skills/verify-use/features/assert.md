# Assert statement

A user writes `assert cond` or `assert cond, 'message'` as a SOIL statement, in an operation body or at the shell. When the condition is true, the statement does nothing. When the condition is false or undefined, USE prints an error, pops the call, undoes the whole shell command and goes on with the next line of the command file. USE never reports success for a condition that was not shown to be true. `info model` prints each assert at the indent of its statement.

## Sub-features

- `assert-true` lets the run continue and leaves the state as it was.
- `assert-false` prints ``Error: Assertion `<cond>' is false.`` and the message on a second line, indented by two spaces.
- `assert-undefined` prints ``Error: Assertion `<cond>' is undefined.`` and no message line when there is none.
- `assert-undo` undoes every earlier statement of the same shell command, also those before the call.
- `assert-label` accepts `label L: assert cond` in a body and at the shell, and behaves as the bare assert.
- `assert-shell` runs `!assert cond` and `!assert cond, 'msg'` at the shell.
- `assert-print` makes `info model` print `assert (cond), 'msg';` with the parentheses USE puts around each binary operation.
- `assert-nonbool` refuses a non-Boolean condition, at the shell and in a model.
- `assert-name` keeps `assert` usable as a name when no expression follows it, as in `!assert := 3`.

## How to get to it (user POV)

- Write `assert cond` or `assert cond, 'message'` inside a `begin ... end` operation body in a `.use` model.
- Type `!assert cond` or `!assert cond, 'message'` at the USE shell or in a command file.
- Type `info model` to read the model back.

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`. Its last check proves that the jar knows asserts.

- **True assert.** Run `drive.sh .claude/skills/verify-use/journeys/assert <evidence>/assert`. `!c.okStep()` prints nothing, and `?c.n` gives `-> 2 : Integer`.
- **False assert with a message.** The same journey runs `!c.badStep()`, which sets `self.n := 100` before it asserts. USE prints ``Error: Assertion `(self.n < 0)' is false.`` and then `  n must be negative`. `?c.n` gives `-> 2 : Integer`, so the earlier assignment is undone. `info opstack` prints `no active operations.`
- **Whole command undone.** The same journey runs `!c.n := 5; c.badStep(); c.n := 7`. It prints the same two lines, and `?c.n` still gives `-> 2 : Integer`.
- **Undefined condition.** The same journey runs `!c.undefStep()`, which asserts `d.n > 0` with `d` never assigned. USE prints ``Error: Assertion `(d.n > 0)' is undefined.`` and no message line. `?c.n` gives `-> 2 : Integer`.
- **Shell assert.** The same journey runs `!assert c.n = 2`, which prints nothing, and `!assert c.n = 3, 'shell message'`, which prints the false error and `  shell message`.
- **Non-Boolean condition at the shell.** The same journey runs `!assert 3`. USE prints `<input>:1:0: Assertion condition must be of Boolean type, found Integer.`, and `?c.n` gives `-> 2 : Integer`.
- **Assert as a name.** The same journey runs `!assert := 3` and `?assert`, which gives `-> 3 : Integer`.
- **Non-Boolean condition in a model.** Run `drive.sh .claude/skills/verify-use/journeys/assert-nonbool <evidence>/assert-nonbool`. The model does not load. USE prints `model.use:7:2: `, then ``Could not compile soil defined operation `step()' due to the following error:``, then `model.use:9:4: Assertion condition must be of Boolean type, found Integer.`, and exits with status `1`.
- **Command file continues.** After each failure `?'command file continues'` gives `-> 'command file continues' : String`.
- **Printed asserts.** The same journey ends with `info model`. The output shows `assert (self.n >= 0), 'n is not negative';`, `assert (self.n < 0), 'n must be negative';` and `assert (d.n > 0);` at the indent of their statements.
- **Assert in a label.** Run `drive.sh .claude/skills/verify-use/journeys/assert-label <evidence>/assert-label`. `label M: assert self.n > 0` passes, `label L: assert self.n > 1000, 'label message'` fails with the message, and the shell forms `!label S: assert c.n = 2` and `!label T: assert c.n = 9, 'shell label'` pass and fail the same way. `info model` prints `label L:` on one line and the assert on the next.
- **Proof.** All three runs print `PASS`, and their `verdict` files hold `PASS`.

For the promise over generated models, run `verify-assert-transparency`.

## Gotchas

- The condition must be Boolean. A non-Boolean condition is refused at the shell and stops a model from loading, as the `assert` and `assert-nonbool` journeys show.
- The message must be a string literal. `assert true, 3` and `assert true, 'a' + 'b'` are parse errors.
- A failed assert gives exit status `0`, like every failed shell command. Read the error line and a `?` query after it. Never read the result from the exit status.
- `info model` prints a labelled assert as two lines, `label L:` and then the assert, where the source has one line.
- A failed assert does not pause USE as a failed precondition does. `c` after it prints ``Error: Unknown command `c'. Try `help'.``
- `assert (c.n = 5)` at the shell is an assert of a parenthesized condition, not a call.
