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
- The `soil-ops` journey has `deposit` with a body, `pre positive: x > 0` and `post added`, and `withdraw` with no body, `pre enough` and `post taken: self.balance = self.balance@pre - x`.

- **Call succeeds.** Run `drive.sh .claude/skills/verify-use/journeys/soil-ops <evidence>/soil-ops`. `!a.balance := 10`, `!a.deposit(5)` and `?a.balance` show `-> 15 : Integer`.
- **Precondition fails.** `!a.deposit(0)` prints ``[Error] 1 precondition in operation call `Account::deposit(self:Account1, x:0)' does not hold:``, the evaluated condition, the call stack and the box `Evaluation is paused. You may inspect, but not modify the state.` `?a.balance` then prints ``<input>:1:0: Undefined variable `a'.`` `c` prints ``Error: precondition false in operation call `Account::deposit(self:Account1, x:0)'.`` and `?a.balance` gives `-> 15 : Integer` again.
- **Enter and exit.** `!openter a withdraw(3)` prints ``precondition `enough' is true``. `info opstack` lists the call. `!self.balance := 12` prints nothing. `!opexit` prints ``postcondition `taken' is true``, and `info opstack` prints `no active operations.`
- **Failed precondition at enter.** `!openter a withdraw(30)` prints ``precondition `enough' is false`` and the `Error: precondition false` line. The operation is not entered, and `!opexit` prints `Error: No current operation`.
- **Failed postcondition at exit.** `!openter a withdraw(2)`, `!self.balance := 0` and `!opexit` print ``postcondition `taken' is false``, the evaluated terms and the `Error: postcondition false` line. `info opstack` prints `no active operations.`
- **Proof.** `drive.sh` prints `PASS` for the journey.

## Gotchas

- A failed precondition of a call to an operation with a body pauses evaluation. Until `c` is typed, every command except `?`, `:`, `help` and `info` prints the paused message, and `?a.balance` prints ``<input>:1:0: Undefined variable `a'.`` A failed precondition at `openter` does not pause.
- `openter` works only on an operation that has no body. Entering an operation with a body prints ``Operation `Account::withdraw' is defined by a soil statement and cannot be entered with openter.``
- Inside `openter`, the shell's variables are out of scope. `!a.balance := 12` prints ``<input>:1:0: Variable `a' in expression `a' is undefined.`` Use `self`.
- A failed postcondition at `opexit` pops the operation but keeps the state that the statements made. The journey ends with `?a.balance` giving `-> 0 : Integer`.
- A failed precondition or postcondition leaves the exit status at `0`. With `-q`, USE exits with status `2` once an error was reported. `drive.sh` does not pass `-q`.
