# Printed expression

USE prints an expression in two places a user reads: the model (`info model`, `-cp`) and the failure message of a condition. Both show the expression that was written and evaluated, with `@pre`, the source role in brackets and the qualifier values.

## Sub-features

- `print-marks` keeps `@pre`, `[a1]` and `['k']` in the printed model and in the failure message.
- `print-collect` reads the state before the call for an operation called on a collection, `c.op@pre()`. Before the fix of #303 USE read the state after the call and accepted a false postcondition.

## How to get to it (user POV)

- Type `info model`, or run `use -cp model.use`.
- Call an operation that fails a postcondition, or close it with `!opexit`.

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`.

- **Printed model.** `drive.sh .claude/skills/verify-use/journeys/printed-at-pre <evidence>/printed-at-pre` prints `PASS`. `info model` shows `$e.twice@pre()`, `self.q['k']@pre` and `self.r[a1]@pre`.
- **Verdict and message.** `!a1.run()` adds 10 to `x`, and the call is refused: `twice@pre()` is 6 and `twice()` is 26. The three failure messages show the same marks as the model.
- **State undone.** Inside the pause `? self.x` answers 13, and after `c` `? a1.x` answers 3.

The formal check is `verify-printed-expression`.

## Gotchas

- `c.p` prints as `c->collect($e : T | $e.p)`. The `@pre` of `c.p@pre` stands on `p` inside the `collect`.
- A mark on a tuple part, such as `self.t.n@pre`, is printed, but the tuple is read after the call. Write `self.t@pre.n`.
