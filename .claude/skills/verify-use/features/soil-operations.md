# SOIL statements and operation calls

A user changes the state with `!` statements and reads it with `?` queries. An operation call checks its preconditions before the body and its postconditions after it. `openter` and `opexit` let the user run the steps of an operation by hand and check its postconditions at `opexit`.

## Sub-features

- `soil-create` creates an object with `!a := new Account`.
- `soil-assign` sets an attribute with `!a.balance := 10`, shown by `?a.balance`.
- `op-call` runs an operation body with `!a.deposit(5)`.
- `op-pre-failed` refuses a call whose precondition is false and pauses evaluation.
- `op-enter-exit` checks a precondition at `!openter a withdraw(3)` and a postcondition at `!opexit`.

## How to get to it (user POV)

- Type `!<statement>` at the shell or in a command file.
- Type `?<expression>` to evaluate OCL in the current state.
- Type `!openter <object> <operation>(<arguments>)`, then statements on `self`, then `!opexit`.

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`.
- No journey exists yet. Write one, for example `journeys/operations`, with a model where `deposit` has `pre positive: x > 0` and `withdraw` has `post taken: self.balance = self.balance@pre - x`.

- **Call succeeds.** Run `!a.balance := 10`, `!a.deposit(5)` and `?a.balance`. The transcript shows `-> 15 : Integer`.
- **Precondition fails.** Run `!a.deposit(0)`, then `c`, then `?a.balance`. The transcript shows ``[Error] 1 precondition in operation call `Account::deposit(self:Account1, x:0)' does not hold:``, the paused-evaluation box and, after `c`, the unchanged balance.
- **Enter and exit.** Run `!openter a withdraw(3)` and `!opexit` with no statement between them. The transcript shows ``precondition `enough' is true``, then ``postcondition `taken' is false``, then `Error: postcondition false in operation call`.
- **Proof.** `drive.sh` prints `PASS` for the journey.

## Gotchas

- A failed precondition pauses evaluation. Until `c` is typed, every command except `?`, `:`, `help` and `info` prints the paused message, and `?a.balance` prints ``Undefined variable `a'``.
- Inside `openter`, the shell's variables are out of scope. `!a.balance := 12` prints ``Variable `a' in expression `a' is undefined``.
- A failed precondition or postcondition leaves the exit status at `0`. Only the transcript shows the failure.
