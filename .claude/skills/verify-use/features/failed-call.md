# A call that fails

A call that fails leaves nothing behind. It is not on the call stack, its variables are gone, and the statements of the failed command are undone. `oclIsEnabled()`, `step` and `resume` then answer as they did before. A call that `openter` left open stays open.

## Sub-features

- `failed-result` refuses an operation whose body ends without its result, and undoes the body.
- `failed-nested` undoes the whole command when a nested call is refused.
- `failed-query` refuses a query whose precondition does not hold, and one whose postcondition calls such a query.
- `failed-self` keeps the caller's `self` after a query called inside has a false postcondition.
- `failed-openter` keeps the call of `openter` open when a statement inside it fails.
- `failed-resume` discards a blocked call that fails at `resume`, and keeps the statements it ran before the `await`.
- `failed-step` leaves a process at its label when its step fails.

## How to get to it (user POV)

- Call an operation with `!o.op()` or `?o.query()` that fails at a precondition, in its body, at a postcondition or for a missing result.
- Type `step o` or `resume N` for a call that fails.
- Type `info opstack` to see the open calls.

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`.

- **Run.** `drive.sh .claude/skills/verify-use/journeys/failed-call <evidence>/failed-call` must print `PASS`.
- **Refused query.** `?b.safe(0)` answers ``-> Could not evaluate. Precondition `positive' of operation call `C::safe(self:b, k:0)' does not hold: (k > 0).`` `?a.mix(b)` answers ``-> Could not evaluate. Postcondition `nested' of operation call `C::loose(self:b)' cannot be evaluated:`` and then the same refusal. `info opstack` prints `no active operations.` after each.
- **Caller's self.** With `a.n = 1` and `b.n = 2`, `?a.keep(b)` prints a warning for the postcondition of `low` and then `-> 1 : Integer`. `info opstack` prints `no active operations.` and `?a.oclIsEnabled()` gives `true`.
- **Missing result.** `!a.noResult()` prints ``Error: Result value of type `Integer' required on exit of operation `C::noResult'.`` The body sets `n` to 9, and `?a.n` still gives `1`.
- **Nested refusal.** `!a.outer(b)` pauses at the precondition of `refused`, and `info opstack` lists both calls. After `c`, the stack is empty and `?Sequence{a.n, b.n}` gives `Sequence{1,2}`, so the assignment in `outer` is undone.
- **Inside openter.** After `!openter a legacy()`, `!self.n := self.noResult()` fails. `info opstack` lists `legacy` only.
- **Resume.** `resume 1` on `lateNoResult` prints the message of the missing result and ``Call 1 !a.lateNoResult() is discarded; the commands it ran before stay.`` `resume` then prints `No blocked calls.` and `?a.n` gives `5`, the value before the `resume`.
- **Step.** The second `step b` fails and ends its message with `The step of b is undone.` `step` lists `b` at label `B`.
- **Proof.** The run prints `PASS` and `verdict` holds `PASS`.

For the promise over every nest of at most three calls, run `verify-failed-call`.

## Gotchas

- A call that ends in an internal error, such as a recursion without end, prints a stack trace with line numbers of USE's sources, so no journey drives it.
- A false precondition of a SOIL operation pauses the shell. Until `c` is typed, the failed call is still on the stack, by design.
- A failed postcondition at `opexit` keeps the state that the statements made. See `soil-operations.md`.
