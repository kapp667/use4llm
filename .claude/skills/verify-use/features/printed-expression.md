# Printed expression

USE prints an expression in two places a user reads: the model (`info model`, `-cp`) and the failure message of a condition. Both show the expression that was written and evaluated, with `@pre`, the source role in brackets and the qualifier values. A property of an object that does not exist in the state read is undefined, for example the `@pre` value of an object that the call created.

## Sub-features

- `print-marks` keeps `@pre`, `[a1]` and `['k']` in the printed model and in the failure message.
- `pre-missing` gives undefined for the end of a new link object, and for a derived attribute and an end `*` of a new object. Before the fix of #344 USE answered the end, the derived value and `Set{}`.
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
- **Missing object.** `!openter a1 grow()` creates the object `a2` and the link object `l1`. `!opexit` prints ``postcondition `NewLinkEnd' is true`` (`k.lb@pre = null`) and ``postcondition `NewDerived' is true`` (`a.c@pre = null`). ``postcondition `NewToMany' is false``, with `a.lb@pre : OclVoid = null`.
- **Control.** ``postcondition `Control' is true``: `self.c@pre` of the existing `a1` is 5.

The formal check is `verify-printed-expression`.

## Gotchas

- `c.p` prints as `c->collect($e : T | $e.p)`. The `@pre` of `c.p@pre` stands on `p` inside the `collect`.
- A mark on a tuple part, such as `self.t.n@pre`, is printed, but the tuple is read after the call. Write `self.t@pre.n`.
